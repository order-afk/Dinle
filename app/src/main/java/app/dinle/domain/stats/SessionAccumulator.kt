package app.dinle.domain.stats

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Stored by [name] in `reading_sessions.mode`. */
enum class SessionMode { LISTEN, READ }

/** What is being counted right now: one book, one mode. [bookLanguage] is "tr", "en" or null. */
data class SessionKey(val bookId: String?, val mode: SessionMode, val bookLanguage: String?)

/** One row to write to `reading_sessions`. [durationSec] is always > 0. */
data class PendingSession(
    val key: SessionKey,
    val localDate: LocalDate,
    val startedAtEpochMs: Long,
    val durationSec: Int,
)

/**
 * Pure state machine behind ReadingSessionTracker (v1.1 spec §3.6). Time is only ever counted between calls, from
 * the last mark to now, so the caller decides when to [tick]:
 * - LISTEN counts everything while started (the tracker starts it only while the player is PLAYING).
 * - READ counts only up to [readIdleCapMs] after the last [interaction]; idle time past that is dropped, not deferred.
 * - Every counted interval is split at local midnight, so each day gets its own seconds.
 * - A gap longer than [maxGapMs] between two calls (a wall-clock jump, a frozen process) counts as [maxGapMs].
 * Not thread-safe: the tracker calls it from one coroutine.
 */
class SessionAccumulator(
    private val zone: ZoneId,
    private val readIdleCapMs: Long = READ_IDLE_CAP_MS,
    private val maxGapMs: Long = MAX_GAP_MS,
) {
    private class Active(val key: SessionKey, var markMs: Long, var lastInteractionMs: Long)
    private class Bucket(val startedAtMs: Long, var ms: Long)

    private var active: Active? = null
    private val buckets = LinkedHashMap<Pair<SessionKey, LocalDate>, Bucket>()

    val activeKey: SessionKey? get() = active?.key

    /** Starts counting [key] (an interaction at [nowMs] too). Starting another key closes the current one first. */
    fun start(key: SessionKey, nowMs: Long) {
        val current = active
        if (current != null && current.key == key) {
            interaction(nowMs)
            return
        }
        stop(nowMs)
        active = Active(key, nowMs, nowMs)
    }

    /** A scroll, tap or page turn in the reader: READ counting continues for another [readIdleCapMs]. */
    fun interaction(nowMs: Long) {
        val current = active ?: return
        advance(nowMs)
        current.lastInteractionMs = nowMs
    }

    /** Counts time up to [nowMs]. Call it periodically and before [drain]. */
    fun tick(nowMs: Long) = advance(nowMs)

    /** Counts up to [nowMs] and stops. */
    fun stop(nowMs: Long) {
        advance(nowMs)
        active = null
    }

    /**
     * Whole seconds counted so far, one row per (key, date). Sub-second remainders stay for the next drain, so
     * nothing is lost to rounding across many flushes.
     */
    fun drain(): List<PendingSession> {
        val out = ArrayList<PendingSession>()
        val iterator = buckets.entries.iterator()
        while (iterator.hasNext()) {
            val (id, bucket) = iterator.next()
            val seconds = bucket.ms / 1000
            if (seconds > 0) {
                out += PendingSession(id.first, id.second, bucket.startedAtMs, seconds.toInt())
                bucket.ms -= seconds * 1000
            }
            if (bucket.ms == 0L) iterator.remove()
        }
        return out
    }

    private fun advance(nowMs: Long) {
        val current = active ?: return
        var end = nowMs
        if (current.key.mode == SessionMode.READ) end = minOf(end, current.lastInteractionMs + readIdleCapMs)
        var start = current.markMs
        if (end - start > maxGapMs) start = end - maxGapMs
        if (end > start) add(current.key, start, end)
        // Past the idle cap, or backwards in wall-clock time: either way the next interval starts now.
        current.markMs = nowMs
    }

    private fun add(key: SessionKey, fromMs: Long, toMs: Long) {
        var from = fromMs
        while (from < toMs) {
            val date = Instant.ofEpochMilli(from).atZone(zone).toLocalDate()
            val nextMidnight = date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
            val until = minOf(toMs, nextMidnight)
            val bucket = buckets.getOrPut(key to date) { Bucket(from, 0L) }
            bucket.ms += until - from
            from = until
        }
    }

    companion object {
        const val READ_IDLE_CAP_MS: Long = 60_000
        const val MAX_GAP_MS: Long = 5 * 60_000
    }
}
