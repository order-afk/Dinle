package app.dinle.playback

import android.app.PendingIntent
import android.content.Intent
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import app.dinle.AppContainer
import app.dinle.DinleApp
import app.dinle.MainActivity
import app.dinle.core.model.BookId
import app.dinle.core.model.SegmentRef
import app.dinle.core.tts.PlaybackStatus
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Owns the MediaSession over [TtsPlayer] (§3.3). Media3 runs the media notification, the foreground-service
 * start/stop and media-button routing; this class adds the audio focus, the noisy receiver and the wake lock,
 * all driven by the one PlaybackController's state.
 */
class PlaybackService : MediaSessionService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var session: MediaSession? = null
    private lateinit var focus: AudioFocusController
    private lateinit var wakeLock: WakeLockHolder

    override fun onCreate() {
        super.onCreate()
        val container = (application as DinleApp).container
        val controller = container.playback
        val player = TtsPlayer(controller, container.bookRepository::book)
        val openApp = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        session = MediaSession.Builder(this, player.forSession())
            .setSessionActivity(openApp)
            .setCallback(ResumptionCallback(container, player))
            .build()
        focus = AudioFocusController(this, controller)
        wakeLock = WakeLockHolder(this)
        container.deviceSignals.start()
        scope.launch {
            controller.state.collect { s ->
                wakeLock.update(s)
                focus.update(s)
            }
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onDestroy() {
        val container = (application as DinleApp).container
        scope.cancel()
        session?.run {
            player.release()
            release()
        }
        session = null
        focus.release()
        wakeLock.release()
        container.deviceSignals.stop()
        // §3.4 release trigger: stop, flush the position, then free the native model once nothing synthesizes.
        container.playback.stop()
        container.appScope.launch {
            withTimeoutOrNull(STOP_TIMEOUT_MS) {
                container.playback.state.first { it.status == PlaybackStatus.IDLE || it.status == PlaybackStatus.ERROR }
            }
            container.positionRepository.flush()
            container.engineManager.release()
        }
        super.onDestroy()
    }

    /**
     * Phase 5: a headset Play with the app swiped away (the MediaButtonReceiver starts this service) resumes the
     * last book at its saved sentence. Media3 asks only when the player has no current item.
     */
    // MediaItemsWithStartPosition is @UnstableApi in Media3 1.11; the version is pinned (as for TtsPlayer).
    @OptIn(UnstableApi::class)
    private inner class ResumptionCallback(private val container: AppContainer, private val player: TtsPlayer) :
        MediaSession.Callback {
        override fun onPlaybackResumption(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            isForPlayback: Boolean,
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            val result = SettableFuture.create<MediaSession.MediaItemsWithStartPosition>()
            scope.launch {
                try {
                    val target = lastListened(container)
                    if (target == null) {
                        result.setException(UnsupportedOperationException("nothing to resume"))
                        return@launch
                    }
                    val (bookId, title, ref) = target
                    if (isForPlayback) player.resumeTarget = bookId to ref
                    // One item: the player offers only COMMAND_SET_MEDIA_ITEM, not a whole playlist change.
                    val item = MediaItem.Builder()
                        .setMediaId("${bookId.value}/${ref.chapterIndex}")
                        .setMediaMetadata(MediaMetadata.Builder().setTitle(title).build())
                        .build()
                    result.set(MediaSession.MediaItemsWithStartPosition(listOf(item), 0, 0))
                } catch (e: Exception) {
                    Log.w(TAG, "playback resumption failed", e)
                    result.setException(e)
                }
            }
            return result
        }
    }

    private data class ResumeTarget(val bookId: BookId, val title: String, val ref: SegmentRef)

    /** The most recently written position of a book that still exists, as the segment it falls in. */
    private suspend fun lastListened(container: AppContainer): ResumeTarget? {
        container.positionRepository.flush()
        val positions = container.positionRepository.observeAll().first().values.sortedByDescending { it.updatedAtMillis }
        for (p in positions) {
            // v1.3 spec §4.3: a pending book has no EPUB to speak from.
            if (container.bookRepository.isEpubMissing(p.bookId) != false) continue
            val book = container.bookRepository.book(p.bookId)?.takeIf { it.chapters.isNotEmpty() } ?: continue
            val chapter = p.chapterIndex.coerceIn(0, book.chapters.lastIndex)
            val text = container.chapterTextCache.get(book, chapter)
            val segment = text.segmentIndexAt(if (chapter == p.chapterIndex) p.charOffset else 0).coerceAtLeast(0)
            return ResumeTarget(book.id, book.title, SegmentRef(chapter, segment))
        }
        return null
    }

    companion object {
        private const val TAG = "PlaybackService"
        private const val STOP_TIMEOUT_MS = 5_000L
    }
}
