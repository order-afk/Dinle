package app.dinle

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/** D2: English and Turkish ship the same keys with the same placeholders (the unit-test working directory is app/). */
class StringResourcesTest {
    private class Entry(val translatable: Boolean, val values: List<String>)

    private fun read(path: String): Map<String, Entry> {
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(File(path))
        val out = linkedMapOf<String, Entry>()
        val root = doc.documentElement
        for (tag in listOf("string", "plurals")) {
            val nodes = root.getElementsByTagName(tag)
            for (i in 0 until nodes.length) {
                val e = nodes.item(i) as Element
                val values = if (tag == "string") {
                    listOf(e.textContent)
                } else {
                    val items = e.getElementsByTagName("item")
                    (0 until items.length).map { items.item(it).textContent }
                }
                out[e.getAttribute("name")] = Entry(e.getAttribute("translatable") != "false", values)
            }
        }
        return out
    }

    private val en = read("src/main/res/values/strings.xml")
    private val tr = read("src/main/res/values-tr/strings.xml")

    private fun placeholders(values: List<String>): Set<String> =
        values.flatMap { v -> Regex("%(\\d+)\\$[a-z]").findAll(v.replace("%%", "")).map { it.value } }.toSet()

    @Test fun translatableKeysMatch() {
        assertEquals(en.filterValues { it.translatable }.keys, tr.keys)
    }

    @Test fun placeholdersMatch() {
        tr.forEach { (key, entry) ->
            assertEquals(key, placeholders(en.getValue(key).values), placeholders(entry.values))
        }
    }

    @Test fun noThreeDotEllipsis() {
        (en.values + tr.values).flatMap { it.values }.forEach { assertTrue(it, "..." !in it) }
    }

    @Test fun untranslatableKeysStayInEnglishOnly() {
        en.filterValues { !it.translatable }.keys.forEach { assertTrue(it, it !in tr) }
    }

    /** English writes "37%", Turkish writes "%37". */
    @Test fun percentSignSidesFollowTheLanguage() {
        en.filterValues { e -> e.values.any { "%1\$d%%" in it } }.keys.forEach { key ->
            val trValues = tr.getValue(key).values
            assertTrue(key, trValues.all { "%%%1\$d" in it })
            assertTrue(key, trValues.none { "%1\$d%%" in it })
        }
    }

    /** The third Voice cast segment stays one short word in Turkish, so it sits on one line beside its neighbours. */
    @Test fun voiceModeLabelsAreShortInTurkish() {
        assertEquals(listOf("Varsayılan"), tr.getValue("cast_mode_default").values)
        listOf("cast_mode_multi", "cast_mode_single", "cast_mode_default").forEach { key ->
            assertTrue(key, tr.getValue(key).values.single().length <= 10)
        }
        assertTrue(tr.getValue("cast_mode_default_help").values.single().contains("Ayarlar")) // the help text is unchanged
    }

    @Test fun v15NarratorHintExistsInBothLanguages() {
        assertEquals(listOf("Not recommended for this language — tap to change"), en.getValue("cast_narrator_not_recommended").values)
        assertEquals(listOf("Bu dil için önerilmez — değiştirmek için dokunun"), tr.getValue("cast_narrator_not_recommended").values)
    }

    @Test fun v12KeysExistInBothLanguages() {
        listOf(
            "sentence_sheet_title", "contents_tab_bookmarks", "journal_quotes_title", "quotes_export", "pron_title",
            "pron_rule_count", "listening_pronunciation_count", "journal_quotes_count", "quotes_export_count",
        ).forEach { key ->
            assertTrue(key, key in en)
            assertTrue(key, key in tr)
        }
        listOf("quote_note_counter", "quotes_export_file_name", "pron_rule_arrow").forEach { key ->
            assertTrue(key, key in en)
            assertEquals(key, false, en.getValue(key).translatable)
            assertTrue(key, key !in tr)
        }
    }
}
