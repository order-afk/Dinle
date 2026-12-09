package app.dinle.ui.reader

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Audit regression (v1.3 spec §4): the quotes archive learns which books are pending from a flow that starts empty,
 * so a quick tap could route a pending book (no EPUB on this phone) to the reader, which then tried to read a file
 * that is not there. The reader itself now refuses anything but a present book.
 */
class ReaderOpenableTest {
    @Test
    fun `a book whose EPUB is here opens`() {
        assertTrue(opensInReader(epubMissing = false))
    }

    @Test
    fun `a pending book does not open`() {
        assertFalse(opensInReader(epubMissing = true))
    }

    @Test
    fun `a book with no row does not open`() {
        assertFalse(opensInReader(epubMissing = null))
    }
}
