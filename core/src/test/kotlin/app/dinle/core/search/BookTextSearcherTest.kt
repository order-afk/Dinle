package app.dinle.core.search

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class BookTextSearcherTest {
    private val searcher = BookTextSearcher()

    private fun search(query: String, vararg texts: String, s: BookTextSearcher = searcher): SearchResult =
        runBlocking {
            s.search(query, texts.size) { i -> SearchChapter(i, "Chapter ${i + 1}", texts[i]) }
        }

    /** Every hit's offsets point at text that folds to the query, and its snippet highlight does too. */
    private fun assertConsistent(query: String, text: String, hit: SearchHit) {
        val needle = searcher.normalizeQuery(query)
        val original = text.substring(hit.charOffset, hit.charOffset + hit.matchLength)
        assertEquals(needle, TurkishFold.fold(original))
        val highlighted = hit.snippet.substring(hit.snippetMatchStart, hit.snippetMatchStart + hit.snippetMatchLength)
        assertEquals(needle, TurkishFold.fold(highlighted))
    }

    // ---- fold ----

    @Test fun foldIsOneToOneForTurkishLetters() {
        assertEquals("iiii", TurkishFold.fold("İIıi"))
        assertEquals("ssggccoouuaaiiuu", TurkishFold.fold("ŞşĞğÇçÖöÜüÂâÎîÛû"))
        assertEquals("abc xyz", TurkishFold.fold("AbC\nXyZ"))
        assertEquals("a b c d", TurkishFold.fold("a\tb c\rd"))
        val s = "İSTANBUL'da ışık, Çağrı. Ünlü Ömer!"
        assertEquals(s.length, TurkishFold.fold(s).length)
    }

    @Test fun normalizeQueryTrimsCollapsesAndFolds() {
        assertEquals("ışık".let(TurkishFold::fold), searcher.normalizeQuery("  IŞIK "))
        assertEquals("kara deniz", searcher.normalizeQuery("\tKara \n  Deniz\n"))
        assertEquals("", searcher.normalizeQuery(" \n\t "))
    }

    // ---- matching ----

    @Test fun istanbulMatchesEveryCasing() {
        val text = "Bu sabah İstanbul uyandı."
        for (q in listOf("istanbul", "İstanbul", "ISTANBUL", "İSTANBUL", "Istanbul")) {
            val hits = search(q, text).hits
            assertEquals(q, 1, hits.size)
            assertEquals(text.indexOf("İstanbul"), hits[0].charOffset)
            assertEquals(8, hits[0].matchLength)
            assertConsistent(q, text, hits[0])
        }
    }

    @Test fun dotlessAndDottedIMatchEachOther() {
        val text = "Uzakta bir IŞIK yandı, sonra bir ışık daha, ve bir isik."
        for (q in listOf("isik", "ışık", "IŞIK", "Işık")) {
            val hits = search(q, text).hits
            assertEquals(q, listOf("IŞIK", "ışık", "isik").map { text.indexOf(it) }, hits.map { it.charOffset })
            hits.forEach { assertConsistent(q, text, it) }
        }
    }

    @Test fun turkishDiacriticsFold() {
        val text = "Dağ başında çok güzel bir köy, ÖĞRETMEN Şükrü."
        assertEquals(text.indexOf("Dağ"), search("dag", text).hits.single().charOffset)
        assertEquals(text.indexOf("başında"), search("basinda", text).hits.single().charOffset)
        assertEquals(text.indexOf("çok"), search("COK", text).hits.single().charOffset)
        assertEquals(text.indexOf("güzel"), search("guzel", text).hits.single().charOffset)
        assertEquals(text.indexOf("köy"), search("köy", text).hits.single().charOffset)
        assertEquals(text.indexOf("ÖĞRETMEN"), search("öğretmen", text).hits.single().charOffset)
        assertEquals(text.indexOf("Şükrü"), search("sukru", text).hits.single().charOffset)
        assertEquals(text.indexOf("Şükrü"), search("ŞÜKRÜ", text).hits.single().charOffset)
    }

    @Test fun circumflexLettersFold() {
        val text = "Hâlâ kâğıt ve Îmân, Ûmit."
        assertEquals(text.indexOf("Hâlâ"), search("hala", text).hits.single().charOffset)
        assertEquals(text.indexOf("kâğıt"), search("kagit", text).hits.single().charOffset)
        assertEquals(text.indexOf("Îmân"), search("iman", text).hits.single().charOffset)
        assertEquals(text.indexOf("Ûmit"), search("umit", text).hits.single().charOffset)
    }

    @Test fun offsetsAreOriginalOffsets() {
        val text = "İİİ ŞŞŞ\nĞĞĞ abc ÇÇÇ abc"
        val hits = search("abc", text).hits
        assertEquals(listOf(12, 20), hits.map { it.charOffset })
        hits.forEach { assertEquals("abc", text.substring(it.charOffset, it.charOffset + it.matchLength)) }
    }

    @Test fun matchesDoNotOverlap() {
        assertEquals(listOf(0, 2), search("aa", "aaaaa").hits.map { it.charOffset })
    }

    @Test fun spaceInQueryMatchesNewlineInText() {
        val text = "Kara\nDeniz kıyısında, kara deniz."
        val hits = search("kara  deniz", text).hits
        assertEquals(listOf(0, 22), hits.map { it.charOffset })
        assertEquals(10, hits[0].matchLength)
        hits.forEach { assertConsistent("kara deniz", text, it) }
        assertEquals("Kara Deniz", hits[0].snippet.substring(0, 10)) // the newline shows as a space
    }

    @Test fun multipleChaptersInOrderWithTitles() {
        val texts = arrayOf("Bir kedi.", "Kedi yok.", "Köpek ve KEDİ ve kedi.")
        val hits = search("kedi", *texts).hits
        assertEquals(listOf(0, 1, 2, 2), hits.map { it.chapterIndex })
        assertEquals(listOf("Chapter 1", "Chapter 2", "Chapter 3", "Chapter 3"), hits.map { it.chapterTitle })
        assertEquals(listOf(4, 0, 9, 17), hits.map { it.charOffset })
    }

    @Test fun nullChapterIsSkipped() = runBlocking {
        val texts = listOf("ada", null, "ada ada")
        val result = searcher.search("ada", 3) { i -> texts[i]?.let { SearchChapter(i, "C$i", it) } }
        assertEquals(listOf(0, 2, 2), result.hits.map { it.chapterIndex })
        assertFalse(result.capped)
    }

    @Test fun tooShortQueryFindsNothingWithoutLoading() = runBlocking {
        for (q in listOf("", " ", "a", "  İ  ")) {
            val result = searcher.search(q, 3) { fail("must not load for '$q'"); null }
            assertTrue(result.hits.isEmpty())
            assertFalse(result.capped)
        }
        assertEquals(1, search("ab", "xx ab").hits.size) // exactly MIN_QUERY_CHARS works
    }

    @Test fun capsAt200AndFlagsCappedOnlyWhenMoreExist() {
        val exactly = "kar ".repeat(BookTextSearcher.MAX_HITS)
        val full = search("kar", exactly)
        assertEquals(200, full.hits.size)
        assertFalse(full.capped)

        val more = search("kar", "kar ".repeat(150), "kar ".repeat(150))
        assertEquals(200, more.hits.size)
        assertTrue(more.capped)
        assertEquals(150, more.hits.count { it.chapterIndex == 0 })
        assertEquals(50, more.hits.count { it.chapterIndex == 1 })

        // A further match in a later chapter also counts.
        val later = search("kar", exactly, "hiç yok", "bir kar")
        assertEquals(200, later.hits.size)
        assertTrue(later.capped)
    }

    @Test fun customMaxHits() {
        val small = BookTextSearcher(maxHits = 2)
        val r = search("ab", "ab ab ab", s = small)
        assertEquals(2, r.hits.size)
        assertTrue(r.capped)
    }

    // ---- snippets ----

    @Test fun shortTextHasNoEllipsis() {
        val text = "Bir İstanbul sabahı."
        val hit = search("istanbul", text).hits.single()
        assertEquals("Bir İstanbul sabahı.", hit.snippet)
        assertEquals(4, hit.snippetMatchStart)
        assertEquals(8, hit.snippetMatchLength)
    }

    @Test fun longTextIsCutAtWordBoundariesWithEllipses() {
        val before = "Lorem ipsum dolor sit amet consectetur adipiscing elit sed do eiusmod tempor"
        val after = "incididunt ut labore et dolore magna aliqua ut enim ad minim veniam quis nostrud"
        val text = "$before İSTANBUL $after"
        val hit = search("istanbul", text).hits.single()
        assertTrue(hit.snippet, hit.snippet.startsWith("…"))
        assertTrue(hit.snippet, hit.snippet.endsWith("…"))
        assertConsistent("istanbul", text, hit)
        // Whole words only: each word in the snippet is a whole word of the text.
        val words = (before.split(' ') + "İSTANBUL" + after.split(' ')).toSet()
        hit.snippet.removePrefix("…").removeSuffix("…").split(' ').forEach { assertTrue(it, it in words) }
        // About 40 chars each side, never more.
        assertTrue(hit.snippetMatchStart - 1 <= 40)
        assertTrue(hit.snippet.length - 1 - (hit.snippetMatchStart + hit.snippetMatchLength) <= 40)
        assertTrue(hit.snippetMatchStart > 20)
    }

    @Test fun snippetCollapsesNewlinesAndKeepsHighlightIndices() {
        val text = "Birinci satır.\n\n\nİkinci   satırda\tŞEHİR\n\n  var.\nSon."
        val hit = search("şehir", text).hits.single()
        assertEquals("Birinci satır. İkinci satırda ŞEHİR var. Son.", hit.snippet)
        assertEquals("ŞEHİR", hit.snippet.substring(hit.snippetMatchStart, hit.snippetMatchStart + hit.snippetMatchLength))
        assertEquals(text.indexOf("ŞEHİR"), hit.charOffset)
    }

    @Test fun matchAtTextEdgesAndOneLongWord() {
        val text = "kelime " + "x".repeat(100) + " kelime"
        val hits = search("kelime", text).hits
        assertEquals(2, hits.size)
        hits.forEach { assertConsistent("kelime", text, it) }
        assertFalse(hits[0].snippet.startsWith("…"))
        assertTrue(hits[0].snippet.endsWith("…"))
        assertTrue(hits[1].snippet.startsWith("…"))
        assertFalse(hits[1].snippet.endsWith("…"))
        // A window inside one long word has no boundary to cut at, so it cuts hard rather than losing all context.
        val word = "a".repeat(100) + "ZZ" + "b".repeat(100)
        val hit = search("zz", word).hits.single()
        assertEquals("…" + "a".repeat(40) + "ZZ" + "b".repeat(40) + "…", hit.snippet)
        assertConsistent("zz", word, hit)
    }

    @Test fun highlightIsRightForEveryHitInALongChapter() {
        val text = (1..60).joinToString("\n") { "Satır $it: ırmak kıyısında  IŞIK ve gölge." }
        val hits = search("isik ve", text).hits
        assertEquals(60, hits.size)
        hits.forEach { assertConsistent("isik ve", text, it) }
    }

    // ---- cancellation ----

    @Test fun cancellingMidSearchThrowsCancellationException() = runBlocking {
        val secondLoaded = CompletableDeferred<Unit>()
        var loads = 0
        val job = async {
            searcher.search("kedi", 5) { i ->
                loads++
                if (i == 1) {
                    secondLoaded.complete(Unit)
                    awaitCancellation()
                }
                SearchChapter(i, "C$i", "kedi")
            }
        }
        secondLoaded.await()
        job.cancel()
        try {
            job.await()
            fail("expected cancellation")
        } catch (e: CancellationException) {
            // expected
        }
        assertEquals(2, loads)
    }

    @Test fun cancellationIsCheckedBetweenChapters() = runBlocking {
        var loads = 0
        val job = async {
            searcher.search("kedi", 5) { i ->
                loads++
                // The loader itself never suspends, so only the searcher's ensureActive can stop it.
                if (i == 1) currentJobCancel()
                SearchChapter(i, "C$i", "kedi")
            }
        }
        try {
            job.await()
            fail("expected cancellation")
        } catch (e: CancellationException) {
            // expected
        }
        assertEquals(2, loads)
    }

    private suspend fun currentJobCancel() {
        currentCoroutineContext().job.cancel()
    }
}
