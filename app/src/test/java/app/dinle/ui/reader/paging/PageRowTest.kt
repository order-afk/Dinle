package app.dinle.ui.reader.paging

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** §14.2 / §14.3: what the band shows for chrome × page count × way back, and in which ink. */
class PageRowTest {
    private val back = PageReturn(fromPage = 4)

    @Test fun chromeVisibleShowsLinkScrubberAndTappableCounter() {
        val c = pageRowContent(chromeVisible = true, currentSlice = 83, pageCount = 158, pageReturn = back)
        assertTrue(c.interactive)
        assertEquals(5, c.backLinkPage)
        assertTrue(c.scrubber)
        assertEquals(84, c.page)
        assertEquals(158, c.pageCount)
    }

    @Test fun noWayBackMeansNoLink() {
        val c = pageRowContent(chromeVisible = true, currentSlice = 0, pageCount = 158, pageReturn = null)
        assertTrue(c.interactive)
        assertNull(c.backLinkPage)
        assertTrue(c.scrubber)
    }

    @Test fun chromeHiddenComposesNoRowOnlyThePassiveCounter() {
        for (pageReturn in listOf(back, null)) {
            for (count in listOf(1, 2, 158)) {
                val c = pageRowContent(chromeVisible = false, currentSlice = 0, pageCount = count, pageReturn = pageReturn)
                assertFalse(c.interactive)
                assertNull(c.backLinkPage)
                assertFalse(c.scrubber)
                assertEquals(1, c.page)
                assertEquals(count, c.pageCount)
            }
        }
    }

    @Test fun onePageChapterHidesTheScrubberButKeepsTheCounter() {
        val c = pageRowContent(chromeVisible = true, currentSlice = 0, pageCount = 1, pageReturn = null)
        assertTrue(c.interactive)
        assertFalse(c.scrubber)
        assertEquals(1, c.page)
        assertEquals(1, c.pageCount)
    }

    @Test fun theLinkLabelIsTheOneBasedPageJumpedFrom() {
        // A jump from slice 4 (page 5) to slice 83 reads `‹ 5`.
        val from = requireNotNull(PageReturn.after(from = 4, to = 83))
        assertEquals(5, pageRowContent(true, 83, 158, from).backLinkPage)
        // The first page is page 1, not 0; the last is the page count.
        assertEquals(1, pageRowContent(true, 83, 158, PageReturn(0)).backLinkPage)
        assertEquals(158, pageRowContent(true, 0, 158, PageReturn(157)).backLinkPage)
    }

    @Test fun aWayBackOutsideThisPaginationShowsNoLink() {
        assertNull(pageRowContent(true, 0, 10, PageReturn(10)).backLinkPage)
        assertNull(pageRowContent(true, 0, 10, PageReturn(-1)).backLinkPage)
    }

    @Test fun everyPartIsNeutralInkNeverPrimaryOrAContainer() {
        for (part in PageRowPart.entries) {
            val role = part.ink().name
            assertFalse("$part uses $role", "PRIMARY" in role)
            assertFalse("$part uses $role", "CONTAINER" in role)
        }
    }

    @Test fun inkFollowsTheSpec() {
        assertEquals(PageRowInk.ON_SURFACE_VARIANT, PageRowPart.BACK_LINK.ink())
        assertEquals(PageRowInk.OUTLINE_VARIANT, PageRowPart.TRACK_INACTIVE.ink())
        assertEquals(PageRowInk.ON_SURFACE_VARIANT, PageRowPart.TRACK_ACTIVE.ink())
        assertEquals(PageRowInk.ON_SURFACE_VARIANT, PageRowPart.THUMB.ink())
        assertEquals(PageRowInk.ON_SURFACE_VARIANT, PageRowPart.COUNTER.ink())
        assertEquals(PageRowInk.ON_SURFACE_VARIANT, PageRowPart.PASSIVE_COUNTER.ink())
    }
}
