package app.dinle.tts

import android.app.ActivityManager
import android.os.Process
import android.util.Log
import app.dinle.core.tts.EngineKind
import app.dinle.core.tts.EngineProfile
import app.dinle.core.tts.PlaybackError
import app.dinle.core.tts.SynthesisParams
import app.dinle.core.tts.TtsEngine
import app.dinle.data.InstalledModel
import app.dinle.importer.ManifestResult
import app.dinle.importer.ModelManifest
import app.dinle.playback.EngineHost
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.Executors

/** A load that failed for a reason the UI (and later the playback actor) can act on. */
class EngineLoadException(val error: PlaybackError, message: String, cause: Throwable? = null) :
    Exception(message, cause)

/**
 * The only owner of native TTS engines (PLAN §3.4): at most one resident engine, and every construct, generate and
 * release runs on the single "tts-synth" thread, so a close can never overlap a generate.
 */
class EngineManager(
    private val findModel: suspend (id: String) -> InstalledModel?,
    private val activityManager: ActivityManager,
    private val phonemizer: EspeakPhonemizer,
    /** Called on the tts-synth thread when a loaded engine reports a speaker count the stored model lacks. */
    private val onVoiceCount: suspend (modelId: String, voiceCount: Int) -> Unit = { _, _ -> },
) : EngineHost {
    private val dispatcher: CoroutineDispatcher = Executors.newSingleThreadExecutor { r -> Thread(r, THREAD_NAME) }
        .asCoroutineDispatcher()

    // Confined to the tts-synth thread. The mutex also covers the suspension in findModel(), where another
    // acquire/release could otherwise interleave on the same thread and load a second engine.
    private var current: TtsEngine? = null
    private val mutex = Mutex()

    /**
     * Returns the resident engine if [profile] matches; otherwise closes it first, checks memory, then loads.
     * The result is for reading properties only: synthesis goes through [withEngine], on the tts-synth thread.
     */
    override suspend fun acquire(profile: EngineProfile): TtsEngine = mutex.withLock { withContext(dispatcher) { load(profile) } }

    private suspend fun load(profile: EngineProfile): TtsEngine {
        current?.let { if (it.profile == profile) return it }
        closeCurrent()

        val model = findModel(profile.modelId)
            ?: throw EngineLoadException(PlaybackError.NO_MODEL, "model ${profile.modelId} is not installed")
        val manifest = when (val r = ModelManifest.detect(File(model.dirPath))) {
            is ManifestResult.Valid -> r.manifest
            is ManifestResult.Rejected -> throw EngineLoadException(PlaybackError.MODEL_LOAD_FAILED, r.reason.message())
        }
        if (manifest.kind != profile.kind) {
            throw EngineLoadException(PlaybackError.MODEL_LOAD_FAILED, "${model.id} is ${manifest.kind}, not ${profile.kind}")
        }
        preflightMemory(manifest.dir)

        // §3.5: QUALITY competes for the big cores; ECO should stay out of the foreground's way.
        Process.setThreadPriority(
            if (profile.kind == EngineKind.ECO) Process.THREAD_PRIORITY_BACKGROUND else Process.THREAD_PRIORITY_DEFAULT,
        )
        val engine = try {
            when (manifest) {
                is ModelManifest.Quality -> SherpaSupertonicEngine(profile, manifest)
                is ModelManifest.Eco -> SherpaPiperEngine(profile, manifest, phonemizer)
            }
        } catch (e: Exception) {
            // OfflineTts throws when the native pointer is 0 (bad model); UnsatisfiedLinkError is not caught on purpose.
            throw EngineLoadException(PlaybackError.MODEL_LOAD_FAILED, e.message ?: e.javaClass.simpleName, e)
        }
        current = engine
        // Governor v2 device proof: quality steps never construct an engine, so this line only follows Play, an
        // engine switch, an idle or trim release, or Auto-Eco.
        Log.i("EngineManager", "load ${profile.kind} ${profile.modelId} threads=${profile.numThreads}")
        if (model.voiceCount != engine.voiceCount) onVoiceCount(model.id, engine.voiceCount)
        return engine
    }

    /**
     * Playback's synthesis call. Loading inside the same lock means a release in between (trim memory, service
     * death) costs a reload rather than a NO_MODEL error, and a close still can never overlap the generate.
     */
    override suspend fun synthesize(
        profile: EngineProfile,
        text: String,
        params: SynthesisParams,
        isCancelled: () -> Boolean,
    ): ShortArray? = mutex.withLock { withContext(dispatcher) { load(profile).synthesize(text, params, isCancelled) } }

    /** Runs [block] on the tts-synth thread with the resident engine. */
    suspend fun <T> withEngine(block: (TtsEngine) -> T): T = mutex.withLock {
        withContext(dispatcher) { block(current ?: throw EngineLoadException(PlaybackError.NO_MODEL, "no engine loaded")) }
    }

    /** The profile of the resident engine, if any. */
    suspend fun loadedProfile(): EngineProfile? = mutex.withLock { withContext(dispatcher) { current?.profile } }

    /** Frees native memory. Safe to call when nothing is loaded. */
    override suspend fun release(): Unit = mutex.withLock { withContext(dispatcher) { closeCurrent() } }

    private fun closeCurrent() {
        val engine = current ?: return
        current = null
        engine.close()
    }

    /** §3.4: estimate = 2.5 × size on disk; refuse if the system is low or the load would leave < 300 MB. */
    private fun preflightMemory(dir: File) {
        val estimate = (dir.walkTopDown().filter { it.isFile }.sumOf { it.length() } * 2.5).toLong()
        val info = ActivityManager.MemoryInfo().also(activityManager::getMemoryInfo)
        if (info.lowMemory || info.availMem - estimate < MIN_HEADROOM_BYTES) {
            throw EngineLoadException(
                PlaybackError.LOW_MEMORY,
                "not enough memory: need ~${estimate / MB} MB + ${MIN_HEADROOM_BYTES / MB} MB, available ${info.availMem / MB} MB",
            )
        }
    }

    companion object {
        const val THREAD_NAME: String = "tts-synth"
        private const val MB = 1024L * 1024L
        private const val MIN_HEADROOM_BYTES = 300L * MB
    }
}
