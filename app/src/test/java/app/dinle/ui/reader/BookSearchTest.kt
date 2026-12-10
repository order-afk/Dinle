package app.dinle.ui.reader

import app.dinle.core.model.Book
import app.dinle.core.model.BookId
import app.dinle.core.model.BookLanguage
import app.dinle.core.model.Chapter
import app.dinle.core.model.ChapterText
import app.dinle.core.search.TurkishFold
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class BookSearchTest {
    private val texts = listOf(
        "Kedi bahçede uyudu. Köpek havladı.",
        "İstanbul'da bir kedi daha vardı.",
        "Son bölümde kedi yok, köpek var.",
    )

    private val book = Book(
        id = BookId("b1"),
        title = "Kitap",
        author = null,
        language = BookLanguage.TR,
        chapters = texts.mapIndexed { i, t ->
            Chapter(i, "c$i.xhtml", if (i == 1) "" else "Bölüm başlığı $i", t.length, 0)
        },
        coverPath = null,
        textVersion = 1,
    )

    /** Counts loads per chapter; [failing] throws, [gates] suspend a chapter's load until completed. */
    private class FakeLoader(private val texts: List<String>) {
        val loads: IntArray = IntArray(texts.size)
        var failing: Int = -1
        val gates: MutableMap<Int, CompletableDeferred<Unit>> = mutableMapOf()
        var cancelled: Int = 0

        suspend fun load(book: Book, index: Int): ChapterText {
            loads[index]++
            try {
                gates[index]?.await()
            } catch (e: CancellationException) {
                cancelled++
                throw e
            }
            if (index == failing) throw IOException("broken spine item")
            return ChapterText(index, texts[index], emptyList(), emptyList())
        }
    }

    private fun TestScope.newSearch(loader: FakeLoader): BookSearch = BookSearch(
        scope = backgroundScope,
        book = { book },
        load = loader::load,
        searchDispatcher = StandardTestDispatcher(testScheduler),
    )

    /**
     * Lets the debounce elapse and the search finish. The collector lives in `backgroundScope`, whose delays
     * `advanceUntilIdle` does not wait for, so time is advanced explicitly.
     */
    private fun TestScope.settle() {
        advanceTimeBy(BookSearch.DEBOUNCE_MS + 1)
        runCurrent()
    }

    @Test
    fun debounceCoalescesFastTypingIntoOneSearch() = runTest {
        val loader = FakeLoader(texts)
        val search = newSearch(loader)
        // Keys 150 ms apart: each restarts the 200 ms wait, so nothing loads while typing.
        for (q in listOf("k", "ke", "ked", "kedi")) {
            search.setQuery(q)
            advanceTimeBy(150)
        }
        assertEquals(listOf(0, 0, 0), loader.loads.toList())
        assertTrue(search.state.value.searching)
        assertEquals("kedi", search.state.value.query)

        advanceTimeBy(BookSearch.DEBOUNCE_MS)
        runCurrent()
        assertEquals(listOf(1, 1, 1), loader.loads.toList())
        val state = search.state.value
        assertFalse(state.searching)
        assertEquals(listOf(0, 1, 2), state.hits.map { it.chapterIndex })
        assertFalse(state.capped)
    }

    @Test
    fun aQueryShorterThanTwoCharactersSearchesNothing() = runTest {
        val loader = FakeLoader(texts)
        val search = newSearch(loader)
        search.setQuery("  k ")
        settle()
        assertEquals(BookSearchState(query = "  k ", tooShort = true), search.state.value)
        assertEquals(listOf(0, 0, 0), loader.loads.toList())
    }

    @Test
    fun goingBackBelowTwoCharactersDropsTheResults() = runTest {
        val search = newSearch(FakeLoader(texts))
        search.setQuery("kedi")
        settle()
        assertEquals(3, search.state.value.hits.size)
        search.setQuery("k")
        assertEquals(BookSearchState(query = "k", tooShort = true), search.state.value)
    }

    @Test
    fun theLatestQueryCancelsTheRunningSearch() = runTest {
        val loader = FakeLoader(texts)
        val gate = CompletableDeferred<Unit>()
        loader.gates[1] = gate
        val search = newSearch(loader)
        search.setQuery("kedi")
        advanceTimeBy(BookSearch.DEBOUNCE_MS + 1)
        runCurrent()
        // The "kedi" scan is now parked inside chapter 1's load.
        assertEquals(listOf(1, 1, 0), loader.loads.toList())

        search.setQuery("köpek")
        runCurrent()
        assertEquals(1, loader.cancelled)
        assertTrue(search.state.value.searching)
        gate.complete(Unit)
        settle()

        val state = search.state.value
        assertEquals("köpek", state.query)
        assertFalse(state.searching)
        // Only "köpek" hits ever reach the state: chapters 0 and 2.
        assertEquals(listOf(0, 2), state.hits.map { it.chapterIndex })
        for (hit in state.hits) {
            val match = hit.snippet.substring(hit.snippetMatchStart, hit.snippetMatchStart + hit.snippetMatchLength)
            assertEquals("kopek", TurkishFold.fold(match))
        }
    }

    @Test
    fun theMemoLoadsEachChapterOnceAcrossQueries() = runTest {
        val loader = FakeLoader(texts)
        val search = newSearch(loader)
        search.setQuery("kedi")
        settle()
        assertEquals(3, search.state.value.hits.size)
        search.setQuery("istanbul")
        settle()
        val hits = search.state.value.hits
        assertEquals(listOf(1), hits.map { it.chapterIndex })
        assertEquals(0, hits.single().charOffset)
        assertEquals(listOf(1, 1, 1), loader.loads.toList())
    }

    @Test
    fun titlesComeFromTheBookAndABlankOneStaysBlank() = runTest {
        val search = newSearch(FakeLoader(texts))
        search.setQuery("kedi")
        settle()
        val titles = search.state.value.hits.map { it.chapterTitle }
        assertEquals(listOf("Bölüm başlığı 0", "", "Bölüm başlığı 2"), titles)
    }

    @Test
    fun anUnreadableChapterIsSkipped() = runTest {
        val loader = FakeLoader(texts)
        loader.failing = 1
        val search = newSearch(loader)
        search.setQuery("kedi")
        settle()
        val state = search.state.value
        assertFalse(state.searching)
        assertEquals(listOf(0, 2), state.hits.map { it.chapterIndex })
    }

    @Test
    fun anEquivalentQueryStartsNoNewSearch() = runTest {
        val search = newSearch(FakeLoader(texts))
        search.setQuery("kedi")
        settle()
        val hits = search.state.value.hits
        // Same folded needle: the shown results already answer it.
        search.setQuery("KEDİ ")
        assertFalse(search.state.value.searching)
        assertEquals("KEDİ ", search.state.value.query)
        assertEquals(hits, search.state.value.hits)
    }

    @Test
    fun clearResetsTheStateAndCancelsAPendingSearch() = runTest {
        val loader = FakeLoader(texts)
        val search = newSearch(loader)
        search.setQuery("kedi")
        settle()
        search.clear()
        assertEquals(BookSearchState(), search.state.value)

        search.setQuery("köpek")
        advanceTimeBy(100)
        search.clear()
        settle()
        assertEquals(BookSearchState(), search.state.value)

        // After clear the same query searches again, served from the memo.
        search.setQuery("kedi")
        settle()
        assertEquals(3, search.state.value.hits.size)
        assertEquals(listOf(1, 1, 1), loader.loads.toList())
    }

    @Test
    fun noBookGivesAnEmptyResult() = runTest {
        val search = BookSearch(
            scope = backgroundScope,
            book = { null },
            load = { _, _ -> error("not called") },
            searchDispatcher = StandardTestDispatcher(testScheduler),
        )
        search.setQuery("kedi")
        settle()
        assertFalse(search.state.value.searching)
        assertEquals(emptyList<Any>(), search.state.value.hits)
    }
}
