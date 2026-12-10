package app.dinle.ui.reader.paging

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PagerPagesTest {
    @Test
    fun firstChapterHasOnlyTheNextSentinel() {
        val pages = PagerPages(hasPrevious = false, sliceCount = 3)
        assertEquals(4, pages.pageCount)
        assertEquals(0, pages.pagerPageOf(0))
        assertEquals(2, pages.sliceIndexOf(2))
        assertFalse(pages.isPreviousSentinel(0))
        assertTrue(pages.isNextSentinel(3))
        assertNull(pages.sliceIndexOf(3))
    }

    @Test
    fun laterChapterHasBothSentinels() {
        val pages = PagerPages(hasPrevious = true, sliceCount = 3)
        assertEquals(5, pages.pageCount)
        assertTrue(pages.isPreviousSentinel(0))
        assertNull(pages.sliceIndexOf(0))
        assertEquals(1, pages.pagerPageOf(0))
        assertEquals(0, pages.sliceIndexOf(1))
        assertEquals(3, pages.pagerPageOf(2))
        assertTrue(pages.isNextSentinel(4))
        assertFalse(pages.isNextSentinel(3))
    }

    @Test
    fun pagerPageOfClampsToTheChapter() {
        val pages = PagerPages(hasPrevious = true, sliceCount = 2)
        assertEquals(1, pages.pagerPageOf(-5))
        assertEquals(2, pages.pagerPageOf(99))
    }
}
