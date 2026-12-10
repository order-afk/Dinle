package app.dinle.ui.reader.paging

import app.dinle.core.model.SegmentRef
import app.dinle.core.tts.PlaybackStatus

/*
 * §13.1 wiring decisions for ReaderPager, kept pure so the gating, the wait and the follow/turn hand-off are JVM-tested.
 * The estimates themselves come from SplitSentenceTurnScheduler (turns) and SentenceClock (elapsed audible time).
 */

/** The next mid-sentence turn: animate to slice [pageIndex] after waiting [delayMs]. */
data class PendingTurn(val pageIndex: Int, val delayMs: Long)

/**
 * Whether the split-sentence turn may be scheduled at all. Only `PLAYING` advances the voice (BUFFERING and PREPARING
 * are active but silent, so waiting through them would turn early); follow must be on and no restore pending (the
 * pager is not where the voice is yet); and the audible sentence must be in the displayed chapter.
 */
fun splitTurnArmed(
    status: PlaybackStatus,
    follow: Boolean,
    restorePending: Boolean,
    audible: SegmentRef?,
    chapterIndex: Int,
): Boolean = status == PlaybackStatus.PLAYING && follow && !restorePending && audible?.chapterIndex == chapterIndex

/**
 * The first of [turns] to a page after [currentPage], with the wait left at [elapsedMs] of audible time. A turn whose
 * time has passed (a resume after a pause, a re-pagination mid-sentence) waits 0, so it fires at once.
 */
fun pendingSplitTurn(turns: List<PageTurn>, currentPage: Int, elapsedMs: Long): PendingTurn? =
    turns.firstOrNull { it.pageIndex > currentPage }?.let { PendingTurn(it.pageIndex, (it.atAudibleMs - elapsedMs).coerceAtLeast(0L)) }

/**
 * The page follow shows (spec §3.1 plus §13.1): the audible sentence's start page, advanced past every turn already
 * due at [elapsedMs]. Null when that page is shown already (or nothing is audible here).
 *
 * This is what keeps follow and the split turn from fighting: once the turn moved the pager to N+1 mid-sentence, a
 * re-run of follow (resume after a pause, Return to audio, a fresh pager after re-pagination) finds the voice
 * estimated on N+1 and leaves it there. A restarted sentence (clock back at 0) correctly goes back to N.
 */
fun followVoiceTarget(slices: List<PageSlice>, audibleStart: Int?, turns: List<PageTurn>, elapsedMs: Long, currentPage: Int): Int? {
    if (audibleStart == null || slices.isEmpty()) return null
    val due = turns.lastOrNull { it.atAudibleMs <= elapsedMs }?.pageIndex
    val target = due ?: slices.pageIndexFor(audibleStart)
    return target.takeIf { it != currentPage }
}
