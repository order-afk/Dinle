package app.dinle.playback

import app.dinle.core.model.BookId
import app.dinle.core.tts.PlaybackController
import app.dinle.core.tts.PlaybackStatus
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/** How long [endSessionFor] waits for the actor to report IDLE before carrying on. */
const val END_SESSION_WAIT_MS: Long = 2_000L

/**
 * Ends the controller's session if it holds [bookId] (playing, paused, ended or failed) and waits, bounded, for IDLE.
 * For changes made to a book's rows under the engine: a delete (the engine would go on saving places for a row that
 * is gone, and that write fails its foreign key) and a restore that replaced the book's saved place (Resume would
 * write the engine's older place back). Uses the public controller only; stop() is thread-safe. True if it stopped.
 */
suspend fun PlaybackController.endSessionFor(bookId: BookId, timeoutMs: Long = END_SESSION_WAIT_MS): Boolean {
    val s = state.value
    if (s.bookId != bookId || s.status == PlaybackStatus.IDLE) return false
    stop()
    withTimeoutOrNull(timeoutMs) { state.first { it.status == PlaybackStatus.IDLE } }
    return true
}
