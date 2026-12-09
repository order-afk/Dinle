package app.dinle.playback

import app.dinle.core.model.BookId
import app.dinle.core.model.SegmentRef
import app.dinle.core.tts.EngineKind
import app.dinle.core.tts.PlaybackController
import app.dinle.core.tts.PlaybackState
import app.dinle.core.tts.PlaybackStatus
import app.dinle.core.tts.SleepTimer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Audit regression: deleting the book being listened to left the engine speaking (and saving places for) a book whose
 * row was gone, and the next place write failed the foreign key in appScope (a crash). A restore that replaced a
 * loaded book's place left Resume able to write the old place back. Both now end that book's session first.
 */
class SessionEndTest {

    private class FakeController(initial: PlaybackState, private val settles: Boolean = true) : PlaybackController {
        private val _state = MutableStateFlow(initial)
        override val state: StateFlow<PlaybackState> = _state
        var stops = 0

        override fun stop() {
            stops++
            if (settles) _state.value = _state.value.copy(status = PlaybackStatus.IDLE, bufferedMs = 0)
        }

        override fun play(bookId: BookId, from: SegmentRef) = Unit
        override fun pause() = Unit
        override fun resume() = Unit
        override fun skip(deltaSegments: Int) = Unit
        override fun switchEngine(kind: EngineKind) = Unit
        override fun setSpeed(speed: Float) = Unit
        override fun setSleepTimer(timer: SleepTimer?) = Unit
    }

    private val book = BookId("0123456789abcdef")
    private val other = BookId("fedcba9876543210")

    private fun loaded(status: PlaybackStatus, id: BookId = book) =
        PlaybackState(status = status, bookId = id, current = SegmentRef(2, 7))

    @Test
    fun `a playing session of the book is stopped and settles to IDLE`() = runTest {
        val controller = FakeController(loaded(PlaybackStatus.PLAYING))
        assertTrue(controller.endSessionFor(book))
        assertEquals(1, controller.stops)
        assertEquals(PlaybackStatus.IDLE, controller.state.value.status)
    }

    @Test
    fun `paused, ended and failed sessions of the book are stopped too`() = runTest {
        for (status in listOf(PlaybackStatus.PAUSED, PlaybackStatus.ENDED, PlaybackStatus.ERROR, PlaybackStatus.BUFFERING)) {
            val controller = FakeController(loaded(status))
            assertTrue(status.name, controller.endSessionFor(book))
            assertEquals(status.name, 1, controller.stops)
        }
    }

    @Test
    fun `another book's session is left alone`() = runTest {
        val controller = FakeController(loaded(PlaybackStatus.PLAYING, id = other))
        assertFalse(controller.endSessionFor(book))
        assertEquals(0, controller.stops)
        assertEquals(PlaybackStatus.PLAYING, controller.state.value.status)
    }

    @Test
    fun `an idle controller is not stopped again`() = runTest {
        val controller = FakeController(loaded(PlaybackStatus.IDLE))
        assertFalse(controller.endSessionFor(book))
        assertEquals(0, controller.stops)
    }

    @Test
    fun `a controller that never settles is waited for only until the timeout`() = runTest {
        val controller = FakeController(loaded(PlaybackStatus.PLAYING), settles = false)
        assertTrue(controller.endSessionFor(book, timeoutMs = 1_500))
        assertEquals(1_500L, currentTime)
    }
}
