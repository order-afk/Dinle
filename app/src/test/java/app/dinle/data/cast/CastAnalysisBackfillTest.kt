package app.dinle.data.cast

import app.dinle.core.epub.BookIndexer
import app.dinle.core.epub.RawBlock
import app.dinle.core.model.BlockKind
import app.dinle.core.model.Book
import app.dinle.core.model.BookId
import app.dinle.core.model.BookLanguage
import app.dinle.core.model.Chapter
import app.dinle.core.model.ChapterText
import app.dinle.core.cast.CastStyle
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CastAnalysisBackfillTest {
    private val dao = FakeCastDao()
    private val repo = CastRepository(dao)

    private val dialogue = listOf(
        "“I cannot stay,” said Elizabeth.",
        "“Then go,” said Darcy.",
        "“You are unkind,” said Elizabeth.",
        "“And you are proud,” said Darcy.",
    )

    private fun chapter(i: Int): ChapterText =
        BookIndexer.assemble(i, dialogue.map { RawBlock(BlockKind.PARAGRAPH, it) }, BookLanguage.EN)

    private fun book(id: String, chapters: Int = 2) =
        Book(BookId(id), id, null, BookLanguage.EN, (0 until chapters).map { Chapter(it, "c$it", "C", 100, 100 * it) }, null, 1)

    private val books = mutableMapOf<String, Book>()
    private val read = mutableListOf<Pair<String, Int>>()
    private var busy = false
    private var failOn: String? = null

    private fun backfill(scheduler: kotlinx.coroutines.test.TestCoroutineScheduler) = CastAnalysisBackfill(
        cast = repo,
        findBook = { books[it.value] },
        chapterText = { b, i ->
            if (b.id.value == failOn) error("broken EPUB")
            read += b.id.value to i
            chapter(i)
        },
        defaultVoice = { 1 },
        busy = { busy },
        dispatcher = StandardTestDispatcher(scheduler),
        busyPollMs = 1_000,
    )

    private fun add(id: String, epubMissing: Boolean = false) {
        dao.addBook(id, epubMissing = epubMissing)
        books[id] = book(id)
    }

    @Test
    fun everyStaleLinkedBookIsAnalysedOnce() = runTest {
        add("a")
        add("b")
        add("p", epubMissing = true)
        val backfill = backfill(testScheduler)
        assertEquals(2, backfill.run())
        assertEquals(CastStyle.PROSE, repo.cast(BookId("a"))!!.style)
        assertEquals(setOf("Elizabeth", "Darcy"), repo.cast(BookId("b"))!!.characters.map { it.name }.toSet())
        assertFalse(repo.cast(BookId("p"))!!.analyzed)
        assertEquals(0, backfill.run()) // nothing left
    }

    @Test
    fun itWaitsBetweenChaptersWhilePlaybackIsBusy() = runTest {
        add("a")
        busy = true
        val backfill = backfill(testScheduler)
        val job = async { backfill.run() }
        advanceTimeBy(5_000)
        runCurrent()
        assertTrue(read.isEmpty())
        busy = false
        advanceTimeBy(1_001)
        assertEquals(1, job.await())
        assertEquals(listOf("a" to 0, "a" to 1), read)
    }

    @Test
    fun analyzeNowDoesNotWaitForPlayback() = runTest {
        add("a")
        busy = true
        assertTrue(backfill(testScheduler).analyzeNow(BookId("a")))
        assertTrue(repo.cast(BookId("a"))!!.analyzed)
    }

    @Test
    fun analyzeNowSkipsAnUpToDateBook() = runTest {
        add("a")
        val backfill = backfill(testScheduler)
        assertTrue(backfill.analyzeNow(BookId("a")))
        assertFalse(backfill.analyzeNow(BookId("a")))
    }

    @Test
    fun aFailingBookIsSkippedAndTheRestGoOn() = runTest {
        add("a")
        add("bad")
        failOn = "bad"
        assertEquals(1, backfill(testScheduler).run())
        assertTrue(repo.cast(BookId("a"))!!.analyzed)
        assertFalse(repo.cast(BookId("bad"))!!.analyzed)
    }

    @Test
    fun theNarratorLockIsTheVoiceAutoCastAvoids() = runTest {
        add("a")
        repo.setNarratorVoice(BookId("a"), 4)
        backfill(testScheduler).run()
        val voices = repo.cast(BookId("a"))!!.characters.map { it.voiceId }
        assertEquals(2, voices.size)
        assertFalse("the narrator's voice is left out of auto-casting: $voices", 4 in voices)
    }
}
