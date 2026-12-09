package app.dinle.domain.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShelfFilterTest {
    private data class Item(
        val title: String,
        val author: String?,
        val status: ShelfStatus,
        val shelves: Set<Long> = emptySet(),
    )

    private val items = listOf(
        Item("İSTANBUL HATIRASI", "Ahmet Ümit", ShelfStatus.READING, setOf(1L)),
        Item("Kürk Mantolu Madonna", "Sabahattin Ali", ShelfStatus.UNREAD, setOf(1L, 2L)),
        Item("Dune", "Frank Herbert", ShelfStatus.FINISHED, setOf(2L)),
        Item("Irmak", null, ShelfStatus.UNREAD),
    )

    private fun run(q: ShelfQuery): List<Item> =
        ShelfFilter.apply(items, q, { it.title }, { it.author }, { it.status }, { it.shelves })

    @Test
    fun `turkish dotted capital matches plain query`() {
        assertTrue(ShelfFilter.matchesText("istanbul", "İSTANBUL HATIRASI", null))
        assertTrue(ShelfFilter.matchesText("İstanbul", "istanbul", null))
    }

    @Test
    fun `dotless i matches both ways`() {
        assertTrue(ShelfFilter.matchesText("ırmak", "IRMAK", null))
        assertTrue(ShelfFilter.matchesText("IRMAK", "ırmak", null))
    }

    @Test
    fun `english capital I still matches`() {
        assertTrue(ShelfFilter.matchesText("index", "INDEX", null))
        assertTrue(ShelfFilter.matchesText("İndex", "INDEX", null))
    }

    @Test
    fun `decomposed dotted I folds like the precomposed one`() {
        assertEquals(ShelfFilter.fold("İstanbul"), ShelfFilter.fold("İstanbul"))
        assertTrue(ShelfFilter.matchesText("istanbul", "İSTANBUL", null))
    }

    @Test
    fun `NFC and NFD u-umlaut match`() {
        assertTrue(ShelfFilter.matchesText("kürk", "Kürk", null))
        assertTrue(ShelfFilter.matchesText("kürk", "KÜRK", null))
    }

    @Test
    fun `author is searched`() {
        assertEquals(listOf(items[2]), run(ShelfQuery(text = "herbert")))
        assertTrue(ShelfFilter.matchesText("ümit", "Başka", "Ahmet ÜMİT"))
    }

    @Test
    fun `all words are needed in any order`() {
        assertTrue(ShelfFilter.matchesText("madonna kürk", "Kürk Mantolu Madonna", null))
        assertTrue(ShelfFilter.matchesText("ali madonna", "Kürk Mantolu Madonna", "Sabahattin Ali"))
        assertFalse(ShelfFilter.matchesText("madonna dune", "Kürk Mantolu Madonna", null))
    }

    @Test
    fun `blank query matches everything`() {
        assertEquals(items, run(ShelfQuery(text = "")))
        assertEquals(items, run(ShelfQuery(text = "  \t ")))
    }

    @Test
    fun `status filters`() {
        assertEquals(items, run(ShelfQuery(status = StatusFilter.ALL)))
        assertEquals(listOf(items[0]), run(ShelfQuery(status = StatusFilter.READING)))
        assertEquals(listOf(items[1], items[3]), run(ShelfQuery(status = StatusFilter.UNREAD)))
        assertEquals(listOf(items[2]), run(ShelfQuery(status = StatusFilter.FINISHED)))
    }

    @Test
    fun `shelf filter keeps only books on that shelf`() {
        assertEquals(listOf(items[0], items[1]), run(ShelfQuery(shelfId = 1L)))
        assertEquals(listOf(items[1], items[2]), run(ShelfQuery(shelfId = 2L)))
        assertTrue(run(ShelfQuery(shelfId = 99L)).isEmpty())
    }

    @Test
    fun `status shelf and text intersect`() {
        assertEquals(listOf(items[1]), run(ShelfQuery(text = "madonna", status = StatusFilter.UNREAD, shelfId = 2L)))
        assertTrue(run(ShelfQuery(text = "dune", status = StatusFilter.UNREAD, shelfId = 2L)).isEmpty())
        assertTrue(run(ShelfQuery(text = "dune", status = StatusFilter.FINISHED, shelfId = 1L)).isEmpty())
    }

    @Test
    fun `apply preserves input order`() {
        val reversed = items.reversed()
        val out = ShelfFilter.apply(reversed, ShelfQuery(), { it.title }, { it.author }, { it.status }, { it.shelves })
        assertEquals(reversed, out)
    }

    @Test
    fun `unknown stored status reads as unread`() {
        assertEquals(ShelfStatus.UNREAD, ShelfStatus.fromStored(null))
        assertEquals(ShelfStatus.UNREAD, ShelfStatus.fromStored("garbage"))
        assertEquals(ShelfStatus.FINISHED, ShelfStatus.fromStored("FINISHED"))
    }
}
