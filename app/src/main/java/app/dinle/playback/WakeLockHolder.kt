package app.dinle.playback

import android.content.Context
import android.os.PowerManager
import app.dinle.core.model.SegmentRef
import app.dinle.core.tts.PlaybackState

/**
 * §3.3: one PARTIAL wake lock, held only while PREPARING, PLAYING or BUFFERING. It is taken with a 15 min
 * timeout and re-taken on every new segment, so a stuck pipeline cannot hold the CPU forever.
 */
class WakeLockHolder(context: Context) {
    private val lock: PowerManager.WakeLock = context.getSystemService(PowerManager::class.java)
        .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, TAG)
        .apply { setReferenceCounted(false) }
    private var lastSegment: SegmentRef? = null

    fun update(state: PlaybackState) {
        if (state.status in PlaybackEngine.ACTIVE) {
            if (!lock.isHeld || state.current != lastSegment) {
                lock.acquire(TIMEOUT_MS) // non-reference-counted: re-acquiring just restarts the timeout
                lastSegment = state.current
            }
        } else {
            release()
        }
    }

    fun release() {
        if (lock.isHeld) lock.release()
        lastSegment = null
    }

    companion object {
        const val TAG: String = "dinle:tts"
        private const val TIMEOUT_MS = 15 * 60 * 1000L
    }
}
