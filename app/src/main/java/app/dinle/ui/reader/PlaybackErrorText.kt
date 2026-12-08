package app.dinle.ui.reader

import androidx.annotation.StringRes
import app.dinle.R
import app.dinle.core.tts.PlaybackError

/** The dock's message for a playback error; null (an error the state did not name) reads as "Playback stopped." */
@StringRes
fun playbackErrorMessage(error: PlaybackError?): Int = when (error) {
    PlaybackError.NO_MODEL -> R.string.error_no_model
    PlaybackError.MODEL_LOAD_FAILED -> R.string.error_model_load
    PlaybackError.LOW_MEMORY -> R.string.error_low_memory
    PlaybackError.SYNTHESIS_FAILED -> R.string.error_synthesis
    PlaybackError.AUDIO_OUTPUT_FAILED -> R.string.error_audio_output
    null -> R.string.error_unknown
}

/** ListenState keeps the error as its enum name (a String); map it back without touching ListenState. */
fun playbackErrorOf(name: String?): PlaybackError? = name?.let { n -> PlaybackError.entries.firstOrNull { it.name == n } }
