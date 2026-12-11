package app.dinle.ui.reader.paging

/**
 * §14.2 / §14.3: what the band under the HORIZONTAL pager shows. Pages here are 1-based, as the reader sees them.
 *
 * - [interactive]: the compact row is composed (chrome visible). When false, nothing in the band takes a touch or is
 *   a control for TalkBack: only the passive counter shows.
 * - [backLinkPage]: the `‹ X` link's page, or null for no link (never while the chrome is hidden).
 * - [scrubber]: the scrubber shows (chrome visible and somewhere to scrub to).
 * - [page] / [pageCount]: the counter, which always shows: tappable in the row, passive otherwise.
 */
data class PageRowContent(
    val interactive: Boolean,
    val backLinkPage: Int?,
    val scrubber: Boolean,
    val page: Int,
    val pageCount: Int,
)

/**
 * The band's content for the shown slice [currentSlice] (0-based) of [pageCount] slices. A [pageReturn] whose page is
 * not in this pagination shows no link (the caller keys it on the slices, so this is only a guard).
 */
fun pageRowContent(chromeVisible: Boolean, currentSlice: Int, pageCount: Int, pageReturn: PageReturn?): PageRowContent {
    val back = pageReturn?.fromPage?.takeIf { chromeVisible && it in 0 until pageCount }
    return PageRowContent(
        interactive = chromeVisible,
        backLinkPage = back?.plus(1),
        scrubber = PagerOverlayLayout.scrubberShown(chromeVisible, pageCount),
        page = currentSlice + 1,
        pageCount = pageCount,
    )
}

/** Everything the band draws, for the colour-role mapping below. */
enum class PageRowPart { BACK_LINK, TRACK_INACTIVE, TRACK_ACTIVE, THUMB, COUNTER, PASSIVE_COUNTER, DRAG_BUBBLE, DRAG_BUBBLE_TEXT }

/**
 * The colour-scheme roles the band may use: neutral ink only. There is deliberately no primary (Ember) and no
 * container role here: the row reads as part of the page, the audio bar below owns Ember and `surfaceContainerLow`.
 */
enum class PageRowInk { ON_SURFACE_VARIANT, OUTLINE_VARIANT, INVERSE_SURFACE, INVERSE_ON_SURFACE }

/** §14.3: the role each part is drawn in. */
fun PageRowPart.ink(): PageRowInk = when (this) {
    PageRowPart.BACK_LINK, PageRowPart.TRACK_ACTIVE, PageRowPart.THUMB, PageRowPart.COUNTER, PageRowPart.PASSIVE_COUNTER ->
        PageRowInk.ON_SURFACE_VARIANT
    PageRowPart.TRACK_INACTIVE -> PageRowInk.OUTLINE_VARIANT
    // The bubble is a tooltip over the page text, so it inverts the page's ink rather than borrowing an accent.
    PageRowPart.DRAG_BUBBLE -> PageRowInk.INVERSE_SURFACE
    PageRowPart.DRAG_BUBBLE_TEXT -> PageRowInk.INVERSE_ON_SURFACE
}
