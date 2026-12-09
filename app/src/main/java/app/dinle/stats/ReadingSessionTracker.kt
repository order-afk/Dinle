package app.dinle.stats

import app.dinle.core.model.Book
import app.dinle.core.model.BookId
import app.dinle.core.model.ReadingPosition
import app.dinle.core.tts.PlaybackState
import app.dinle.core.tts.PlaybackStatus
import app.dinle.data.BookRepository
import app.dinle.data.repository.ReadingStatsRepository
import app.dinle.domain.library.ShelfStatus
import app.dinle.domain.stats.SessionAccumulator
import app.dinle.domain.stats.SessionKey
import app.dinle.domain.stats.SessionMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.atomic.AtomicLong

/**
 * v1.1 spec §3.6: counts reading and listening time from the outside. It only observes the PlaybackController's
 * state and what the UI reports about the reader, and never calls into PlaybackEngine.
 *
 * - LISTEN while the player is PLAYING a book (not while preparing, buffering or paused).
 * - READ while the reader is on screen and the player is not playing; [SessionAccumulator] stops counting 60 s after
 *   the last touch.
 * - Rows are written every [FLUSH_MS], at every change (pause, stop, book switch, reader closed), at local midnight,
 *   and when the app goes to the background ([flush]).
 *
 * It also keeps the shelf status moving: counted time on an Up Next book makes it Reading, and reaching the end
 * (the player's ENDED, or a saved place in the last stretch of the last chapter) makes it Finished.
 */
class ReadingSessionTracker(
    private val scope: CoroutineScope,
    private val playback: StateFlow<PlaybackState>,
    private val books: BookRepository,
    private val positions: Flow<Map<BookId, ReadingPosition>>,
    private val stats: ReadingStatsRepository,
    private val clock: () -> Long = System::currentTimeMillis,
    private val zone: ZoneId = ZoneId.systemDefault(),
) {
    private val accumulator = SessionAccumulator(zone)
    private val mutex = Mutex()
    private val readerBook = MutableStateFlow<BookId?>(null)
    private val foreground = MutableStateFlow(false)
    private val lastInteraction = AtomicLong(0L)
    private val languages = HashMap<BookId, String?>()
    private var lastFlushMs = 0L
    private var lastFlushDate: LocalDate? = null

    /** Starts observing. Called once, by AppContainer. */
    fun start() {
        scope.launch {
            combine(playback, readerBook, foreground) { player, reader, visible -> desired(player, reader, visible) }
                .distinctUntilChanged()
                .collect { target -> mutex.withLock { apply(target) } }
        }
        scope.launch {
            while (true) {
                delay(TICK_MS)
                mutex.withLock {
                    val now = clock()
                    accumulator.tick(now)
                    if (now - lastFlushMs >= FLUSH_MS || dateOf(now) != lastFlushDate) flushLocked(now)
                }
            }
        }
        scope.launch {
            playback.map { it.status to it.bookId }.distinctUntilChanged().collect { (status, bookId) ->
                if (status == PlaybackStatus.ENDED && bookId != null) markFinished(bookId)
            }
        }
        scope.launch {
            var previous: Map<BookId, ReadingPosition> = emptyMap()
            positions.collect { all ->
                all.forEach { (id, position) -> if (previous[id] != position) checkEnd(id, position) }
                previous = all
            }
        }
    }

    /** The reader for [bookId] is on screen (null: it left). */
    fun setReaderBook(bookId: BookId?) {
        readerBook.value = bookId
    }

    /** The Activity is started (visible). The reader only counts while it is. */
    fun setForeground(visible: Boolean) {
        foreground.value = visible
    }

    /** A touch in the reader. Cheap to call on every pointer event: at most one is passed on per second. */
    fun onReaderInteraction() {
        val now = clock()
        val last = lastInteraction.get()
        if (now - last < INTERACTION_THROTTLE_MS || !lastInteraction.compareAndSet(last, now)) return
        scope.launch { mutex.withLock { accumulator.interaction(now) } }
    }

    /** Writes everything counted so far (the Activity calls it from onStop). */
    suspend fun flush() = mutex.withLock {
        val now = clock()
        accumulator.tick(now)
        flushLocked(now)
    }

    private data class Target(val bookId: BookId, val mode: SessionMode)

    private fun desired(player: PlaybackState, reader: BookId?, visible: Boolean): Target? = when {
        player.status == PlaybackStatus.PLAYING && player.bookId != null -> Target(player.bookId!!, SessionMode.LISTEN)
        visible && reader != null -> Target(reader, SessionMode.READ)
        else -> null
    }

    private suspend fun apply(target: Target?) {
        val now = clock()
        if (target == null) {
            accumulator.stop(now)
        } else {
            accumulator.start(SessionKey(target.bookId.value, target.mode, language(target.bookId)), now)
        }
        flushLocked(now)
    }

    private suspend fun flushLocked(now: Long) {
        lastFlushMs = now
        lastFlushDate = dateOf(now)
        val sessions = accumulator.drain()
        if (sessions.isEmpty()) return
        withContext(NonCancellable) {
            stats.record(sessions)
            sessions.mapNotNull { it.key.bookId }.toSet().forEach { id ->
                val bookId = BookId(id)
                if (books.status(bookId) == ShelfStatus.UNREAD) books.setStatus(bookId, ShelfStatus.READING, now)
            }
        }
    }

    private suspend fun language(id: BookId): String? =
        languages.getOrPut(id) { books.book(id)?.language?.tag }

    private suspend fun markFinished(id: BookId) {
        if (books.status(id) != ShelfStatus.FINISHED) books.setStatus(id, ShelfStatus.FINISHED, clock())
    }

    /** A saved place in the last [END_FRACTION] of the last chapter counts as reaching the end. */
    private suspend fun checkEnd(id: BookId, position: ReadingPosition) {
        val book: Book = books.book(id) ?: return
        val last = book.chapters.lastOrNull() ?: return
        if (position.chapterIndex != last.index || last.charCount <= 0) return
        if (position.charOffset >= last.charCount * END_FRACTION) markFinished(id)
    }

    private fun dateOf(ms: Long): LocalDate = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()

    companion object {
        const val TICK_MS: Long = 15_000
        const val FLUSH_MS: Long = 45_000
        const val INTERACTION_THROTTLE_MS: Long = 1_000
        const val END_FRACTION: Double = 0.9
    }
}
