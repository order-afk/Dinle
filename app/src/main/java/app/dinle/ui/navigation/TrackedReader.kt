package app.dinle.ui.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import app.dinle.core.model.BookId
import app.dinle.stats.ReadingSessionTracker

/**
 * v1.1 §3.6: tells the tracker which book's reader is on screen and when it is touched. Wraps ReaderScreen from the
 * outside, so ReaderScreen.kt stays untouched. Touches are observed in the Initial pass and never consumed.
 */
@Composable
fun TrackedReader(tracker: ReadingSessionTracker, bookId: BookId, content: @Composable () -> Unit) {
    DisposableEffect(bookId) {
        tracker.setReaderBook(bookId)
        onDispose { tracker.setReaderBook(null) }
    }
    Box(
        Modifier.pointerInput(tracker) {
            awaitPointerEventScope {
                while (true) {
                    awaitPointerEvent(PointerEventPass.Initial)
                    tracker.onReaderInteraction()
                }
            }
        },
    ) {
        content()
    }
}
