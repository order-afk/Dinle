package app.dinle

import android.app.ActivityManager
import android.content.Context
import androidx.room.Room
import app.dinle.core.tts.PlaybackController
import app.dinle.data.BookRepository
import app.dinle.data.ChapterTextCache
import app.dinle.data.ModelRepository
import app.dinle.data.PositionRepository
import app.dinle.data.SettingsRepository
import app.dinle.data.db.DinleDatabase
import app.dinle.importer.EpubImporter
import app.dinle.importer.ModelImporter
import app.dinle.playback.AudioTrackSink
import app.dinle.playback.PlaybackEngine
import app.dinle.tts.EngineManager
import app.dinle.tts.EspeakPhonemizer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import java.io.File

/** Manual DI (PLAN A3): every app-wide singleton is created lazily here, and every edge is explicit. */
class AppContainer(context: Context) {
    private val appContext: Context = context.applicationContext

    /** Outlives screens, so debounced writes (positions) are not lost on navigation. */
    val appScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val database: DinleDatabase by lazy {
        Room.databaseBuilder(appContext, DinleDatabase::class.java, DinleDatabase.NAME).build()
    }

    val bookRepository: BookRepository by lazy { BookRepository(database.bookDao()) }
    val positionRepository: PositionRepository by lazy { PositionRepository(database.positionDao(), appScope) }
    val settingsRepository: SettingsRepository by lazy { SettingsRepository(appContext) }
    val modelRepository: ModelRepository by lazy { ModelRepository(database.modelDao()) }
    val chapterTextCache: ChapterTextCache by lazy { ChapterTextCache(bookRepository) }
    val epubImporter: EpubImporter by lazy {
        EpubImporter(
            contentResolver = appContext.contentResolver,
            booksDir = File(appContext.filesDir, "books"),
            coversDir = File(appContext.filesDir, "covers"),
            books = bookRepository,
            positions = positionRepository,
            cache = chapterTextCache,
        )
    }

    /** Native models live as plain files here (PLAN §3.4): sherpa needs real paths, not SAF URIs. */
    val modelsDir: File get() = File(appContext.filesDir, "models")

    val modelImporter: ModelImporter by lazy { ModelImporter(appContext.contentResolver, modelsDir, modelRepository) }

    val engineManager: EngineManager by lazy {
        EngineManager(
            findModel = modelRepository::get,
            activityManager = appContext.getSystemService(ActivityManager::class.java),
            // Outside models/, so it survives deleting the voice it was copied from.
            phonemizer = EspeakPhonemizer(File(appContext.filesDir, "espeak-ng-data")),
        )
    }

    /**
     * The one PlaybackController (§3.3), app-scoped so the UI and the MediaSession share it. Its actor runs on
     * Main.immediate: commands from the UI and from media buttons are handled in order on one thread.
     */
    val playback: PlaybackController by lazy {
        PlaybackEngine(
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
            host = engineManager,
            sink = AudioTrackSink(),
            findBook = bookRepository::book,
            chapterText = chapterTextCache::get,
            settings = { settingsRepository.settings.first() },
            installedModels = { modelRepository.observeModels().first() },
            positions = positionRepository,
            saveEngineChoice = { kind -> settingsRepository.update { it.copy(engine = kind) } },
        )
    }
}
