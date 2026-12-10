package app.dinle.ui.reader

import app.dinle.data.db.BookmarkEntity
import app.dinle.data.db.BookmarkKind

/** §13.5: the Contents sheet's Bookmarks and Quotes tabs, each in reading order. */
data class ContentsEntries(val bookmarks: List<BookmarkEntity>, val quotes: List<BookmarkEntity>)

/**
 * Splits a book's saved sentences by [BookmarkEntity.kind], the v1.2 rule the Journal uses too, so no query changes
 * and Room stays at v4. The input already comes in reading order (`observeForBook`: chapterIndex, charOffset) and a
 * stable filter keeps it. A kind this version does not know (a newer backup) is dropped rather than shown in the
 * wrong tab.
 */
fun contentsEntries(saved: List<BookmarkEntity>): ContentsEntries = ContentsEntries(
    bookmarks = saved.filter { it.kind == BookmarkKind.BOOKMARK },
    quotes = saved.filter { it.kind == BookmarkKind.QUOTE },
)

/**
 * §13.5's narrow-screen check for the Contents tab labels. A `SingleChoiceSegmentedButtonRow` gives every button an
 * equal share of [totalWidthPx], so the labels fit only if the widest label plus its button's horizontal padding (both
 * sides together, [horizontalPaddingPerItemPx]) fits in one share. All values are in the same unit (px at the
 * measured density and font scale). No labels trivially fit; a non-positive width fits nothing.
 */
fun segmentedLabelsFit(labelWidthsPx: List<Float>, totalWidthPx: Float, horizontalPaddingPerItemPx: Float): Boolean {
    if (labelWidthsPx.isEmpty()) return true
    if (totalWidthPx <= 0f) return false
    val share = totalWidthPx / labelWidthsPx.size
    return labelWidthsPx.all { it + horizontalPaddingPerItemPx <= share }
}
