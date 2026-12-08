package app.dinle.playback

import android.app.PendingIntent
import android.content.Intent
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import app.dinle.DinleApp
import app.dinle.MainActivity
import app.dinle.core.tts.PlaybackStatus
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
        session = MediaSession.Builder(this, player.forSession()).setSessionActivity(openApp).build()
        focus = AudioFocusController(this, controller)
        wakeLock = WakeLockHolder(this)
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

    companion object {
        private const val STOP_TIMEOUT_MS = 5_000L
    }
}
