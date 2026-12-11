package app.dinle.ui.models

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * One-shot player for voice previews (the Voice Test panel, pronunciation "Listen", Voice cast previews); real
 * playback is AudioTrackSink.
 *
 * v1.5.0 fix (spec §0): this used to stop the track after the clip's duration + 100 ms. Output start latency is often
 * longer than that (100–300 ms), so `stop()` cut the last syllable: Turkish "vardı." was heard as "var". Now the clip
 * gets [TAIL_PAD_MS] of silence, and the track is stopped only once its play head has passed every frame (or a
 * generous deadline is reached), the way AudioTrackSink drains with PcmFeeder.padTail.
 */
object PcmPreview {
    suspend fun play(pcm: ShortArray, sampleRate: Int) {
        if (pcm.isEmpty()) return
        val padded = padTail(pcm, sampleRate)
        withContext(Dispatchers.IO) {
            val track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build(),
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build(),
                )
                .setTransferMode(AudioTrack.MODE_STATIC)
                .setBufferSizeInBytes(padded.size * 2)
                .build()
            try {
                track.write(padded, 0, padded.size)
                track.play()
                val deadline = System.nanoTime() + deadlineMs(padded.size, sampleRate) * 1_000_000L
                // A static track's head stops at the last frame; reaching it means the padding is playing, the speech is out.
                while (track.playbackHeadPosition < padded.size && System.nanoTime() < deadline) delay(POLL_MS)
                track.stop()
            } finally {
                track.release()
            }
        }
    }

    /** [pcm] followed by [TAIL_PAD_MS] of silence. */
    internal fun padTail(pcm: ShortArray, sampleRate: Int): ShortArray = pcm.copyOf(pcm.size + (sampleRate * TAIL_PAD_MS / 1000).toInt())

    /** How long to wait at most for [frames] to play: their duration plus room for a slow audio path. */
    internal fun deadlineMs(frames: Int, sampleRate: Int): Long = frames * 1000L / sampleRate + DEADLINE_SLACK_MS

    internal const val TAIL_PAD_MS: Long = 250
    private const val DEADLINE_SLACK_MS: Long = 2_000
    private const val POLL_MS: Long = 20
}
