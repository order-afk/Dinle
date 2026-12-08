package app.dinle.playback

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import app.dinle.core.tts.PlaybackController
import app.dinle.core.tts.PlaybackState
import app.dinle.core.tts.PlaybackStatus

/**
 * §3.3 audio focus for speech: a transient loss pauses and resumes on regain if it lasted under 5 min; a
 * permanent loss pauses. Ducking is refused (speech under a notification is unintelligible), so it pauses too.
 * Also owns the "becoming noisy" receiver (headphones unplugged → pause), registered only while active.
 */
class AudioFocusController(
    private val context: Context,
    private val controller: PlaybackController,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val audioManager: AudioManager = context.getSystemService(AudioManager::class.java)
    private val request: AudioFocusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build(),
        )
        .setWillPauseWhenDucked(true)
        .setOnAudioFocusChangeListener(::onFocusChange, Handler(Looper.getMainLooper()))
        .build()

    private var held = false
    private var transientLossAt: Long? = null
    private var noisyRegistered = false

    private val noisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) controller.pause()
        }
    }

    /** Called on the main thread with every playback state. */
    fun update(state: PlaybackState) {
        val active = state.status in PlaybackEngine.ACTIVE
        when {
            active -> if (!held) {
                if (audioManager.requestAudioFocus(request) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
                    held = true
                } else {
                    controller.pause() // a call is in progress: do not talk over it
                }
            }
            // Paused by a transient loss: keep the request so the regain can resume us.
            state.status == PlaybackStatus.PAUSED && transientLossAt != null -> Unit
            else -> abandon()
        }
        setNoisyReceiver(active)
    }

    fun release() {
        abandon()
        setNoisyReceiver(false)
    }

    private fun onFocusChange(change: Int) {
        when (change) {
            AudioManager.AUDIOFOCUS_GAIN -> {
                val lostAt = transientLossAt ?: return
                transientLossAt = null
                if (clock() - lostAt < AUTO_RESUME_WINDOW_MS) controller.resume()
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT, AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                if (controller.state.value.status in PlaybackEngine.ACTIVE) {
                    transientLossAt = clock()
                    controller.pause()
                }
            }
            AudioManager.AUDIOFOCUS_LOSS -> {
                transientLossAt = null
                controller.pause()
                abandon()
            }
        }
    }

    private fun abandon() {
        if (held) audioManager.abandonAudioFocusRequest(request)
        held = false
        transientLossAt = null
    }

    private fun setNoisyReceiver(register: Boolean) {
        if (register == noisyRegistered) return
        if (register) {
            // A protected system broadcast still reaches a not-exported receiver.
            ContextCompat.registerReceiver(
                context, noisyReceiver, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY), ContextCompat.RECEIVER_NOT_EXPORTED,
            )
        } else {
            context.unregisterReceiver(noisyReceiver)
        }
        noisyRegistered = register
    }

    companion object {
        private const val AUTO_RESUME_WINDOW_MS = 5 * 60 * 1000L
    }
}
