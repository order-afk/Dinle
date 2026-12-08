package app.dinle.ui.reader

import app.dinle.R
import app.dinle.core.tts.PlaybackError
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class PlaybackErrorTextTest {
    @Test fun everyErrorHasItsOwnMessage() {
        val ids = PlaybackError.entries.map(::playbackErrorMessage)
        ids.forEach { assertNotEquals(0, it) }
        assertEquals(ids.size, ids.toSet().size)
        assertEquals(false, R.string.error_unknown in ids)
    }

    @Test fun nullIsUnknown() {
        assertEquals(R.string.error_unknown, playbackErrorMessage(null))
    }

    @Test fun namesMapBack() {
        PlaybackError.entries.forEach { assertEquals(it, playbackErrorOf(it.name)) }
        assertEquals(null, playbackErrorOf("SOMETHING_ELSE"))
        assertEquals(null, playbackErrorOf(null))
    }
}
