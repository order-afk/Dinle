package app.dinle.data.db

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * v1.5.0 spec §3.1: MIGRATION_4_5 must turn a v4 database into exactly what Room expects at version 5: five `books`
 * columns appended, two new tables with their indices, nothing else touched. Compared with Room's exported schema (the
 * unit-test working directory is app/); the on-device check with real rows is MigrationTest (androidTest).
 */
class DinleMigrations45Test {
    private val v4: String = File("schemas/app.dinle.data.db.DinleDatabase/4.json").readText()
    private val v5: String = File("schemas/app.dinle.data.db.DinleDatabase/5.json").readText()

    private fun createStatements(schema: String): List<String> =
        Regex("\"createSql\":\\s*\"((?:[^\"\\\\]|\\\\.)*)\"").findAll(schema).map { match ->
            match.groupValues[1].replace("\\\"", "\"").replace("\\\\", "\\")
        }.toList()

    private fun booksCreate(schema: String): String =
        createStatements(schema).single { it.startsWith("CREATE TABLE IF NOT EXISTS `\${TABLE_NAME}` (`id` TEXT NOT NULL, `title`") }

    /** Room's statements name the table `${TABLE_NAME}`; a migration names it. */
    private fun templated(sql: String, table: String): String = sql.replace("`$table`", "`\${TABLE_NAME}`")

    private val alters: List<String> = MIGRATION_4_5_SQL.filter { it.startsWith("ALTER TABLE `books` ADD COLUMN ") }

    @Test
    fun schemaVersionIsFive() {
        assertTrue(Regex("\"version\":\\s*5").containsMatchIn(v5))
        assertEquals(4, MIGRATION_4_5.startVersion)
        assertEquals(5, MIGRATION_4_5.endVersion)
    }

    @Test
    fun everyV4TableOtherThanBooksIsUnchanged() {
        val v4Books = booksCreate(v4)
        val v5Creates = createStatements(v5)
        createStatements(v4).filter { it != v4Books }.forEach { sql -> assertTrue("changed in v5: $sql", sql in v5Creates) }
    }

    @Test
    fun booksGainsExactlyTheFiveColumnsAtTheEnd() {
        val definitions = alters.map { it.removePrefix("ALTER TABLE `books` ADD COLUMN ") }
        assertEquals(5, definitions.size)
        assertEquals(
            booksCreate(v4).removeSuffix(", PRIMARY KEY(`id`))") + definitions.joinToString("") { ", $it" } + ", PRIMARY KEY(`id`))",
            booksCreate(v5),
        )
    }

    @Test
    fun newTablesAndIndicesAreRoomsOwn() {
        val created = MIGRATION_4_5_SQL.filterNot { it.startsWith("ALTER TABLE") }
        assertEquals(4, created.size)
        val expected = createStatements(v5).filter { it !in createStatements(v4) && it != booksCreate(v5) }
        val actual = created.map { sql ->
            val table = Regex("(?:TABLE IF NOT EXISTS|ON) `(book_[a-z_]+)`").find(sql)!!.groupValues[1]
            templated(sql, table)
        }
        assertEquals(expected.toSet(), actual.toSet())
    }

    @Test
    fun theMigrationOnlyAddsNeverDrops() {
        MIGRATION_4_5_SQL.forEach { sql ->
            assertTrue(sql, sql.startsWith("ALTER TABLE `books` ADD COLUMN ") || sql.startsWith("CREATE "))
            // (ON DELETE CASCADE / ON UPDATE NO ACTION are foreign-key clauses, not statements.)
            assertTrue(sql, "DROP " !in sql && !sql.startsWith("DELETE") && !sql.startsWith("UPDATE"))
        }
    }

    @Test
    fun entityDefaultsMatchTheAlterDefaults() {
        val book = BookEntity("id", "t", null, "en", null, 1, "f", 0L)
        assertEquals("INHERIT", book.voiceCastMode)
        assertEquals(null, book.castStyle)
        assertEquals(null, book.skipDramaSpeakerCues)
        assertEquals(null, book.castAnalyzedAt)
        assertEquals(0, book.castAnalyzerVersion)
        assertTrue(alters[0].endsWith("DEFAULT 'INHERIT'") && alters[4].endsWith("NOT NULL DEFAULT 0"))
    }

    @Test
    fun everyMigrationChainsToFive() {
        val chain = listOf(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5)
        chain.zipWithNext().forEach { (a, b) -> assertEquals(a.endVersion, b.startVersion) }
        assertEquals(1, chain.first().startVersion)
        assertEquals(5, chain.last().endVersion)
    }
}
