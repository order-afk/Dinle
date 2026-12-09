package app.dinle.data.db

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * v1.1 spec §3.3: MIGRATION_1_2 must build exactly the tables and indices Room expects at version 2, or Room refuses
 * to open an upgraded v1.0.0 database. Room's exported schema (app/schemas/, the unit-test working directory is app/)
 * holds its own CREATE statements; every one of them for a new table has to appear verbatim in the migration, and the
 * added `books` columns have to carry the defaults the entity declares. The on-device check with real v1 rows is
 * MigrationTest (androidTest).
 */
class DinleMigrationsTest {
    private val schema: String = File("schemas/app.dinle.data.db.DinleDatabase/2.json").readText()

    /** "createSql" values from the exported schema, with Room's table-name placeholder filled in. */
    private fun createStatements(): List<String> =
        Regex("\"createSql\":\\s*\"((?:[^\"\\\\]|\\\\.)*)\"").findAll(schema).map { match ->
            match.groupValues[1].replace("\\\"", "\"").replace("\\\\", "\\")
        }.toList()

    private val newTables = listOf("reading_sessions", "shelves", "book_shelf_cross_ref")

    /** A migration statement written back in Room's placeholder form, so it can be looked up in the schema. */
    private fun templated(sql: String): String {
        val table = newTables.firstOrNull { sql.startsWith("CREATE TABLE IF NOT EXISTS `$it`") || sql.contains(" ON `$it` ") }
            ?: return sql
        return sql.replace("EXISTS `$table`", "EXISTS `\${TABLE_NAME}`").replace(" ON `$table` ", " ON `\${TABLE_NAME}` ")
    }

    @Test
    fun schemaVersionIsTwo() {
        assertTrue(Regex("\"version\":\\s*2").containsMatchIn(schema))
    }

    @Test
    fun newTablesAndIndicesMatchRoom() {
        val creates = createStatements().toSet()
        val migrationCreates = MIGRATION_1_2_SQL.filter { it.startsWith("CREATE") }
        migrationCreates.forEach { sql -> assertTrue("not in Room's schema: $sql", templated(sql) in creates) }
        // Every index Room wants on the new tables is created: 2 + 1 + 1.
        val roomIndices = creates.count { sql -> newTables.any { "`index_${it}_" in sql } }
        assertEquals(4, roomIndices)
        assertEquals(3 + roomIndices, migrationCreates.size)
    }

    @Test
    fun booksColumnsMatchRoom() {
        val booksCreate = createStatements().first { it.startsWith("CREATE TABLE") && "`filePath`" in it }
        assertTrue(booksCreate, "`estimatedChars` INTEGER NOT NULL DEFAULT 0" in booksCreate)
        assertTrue(booksCreate, "`finishedAtEpochMs` INTEGER," in booksCreate)
        assertTrue(booksCreate, "`shelfStatus` TEXT NOT NULL DEFAULT 'UNREAD'" in booksCreate)
        assertTrue("ALTER TABLE `books` ADD COLUMN `estimatedChars` INTEGER NOT NULL DEFAULT 0" in MIGRATION_1_2_SQL)
        assertTrue("ALTER TABLE `books` ADD COLUMN `finishedAtEpochMs` INTEGER" in MIGRATION_1_2_SQL)
        assertTrue("ALTER TABLE `books` ADD COLUMN `shelfStatus` TEXT NOT NULL DEFAULT 'UNREAD'" in MIGRATION_1_2_SQL)
    }

    @Test
    fun columnsComeBeforeBackfillsAndNothingIsDropped() {
        val alters = MIGRATION_1_2_SQL.indexOfLast { it.startsWith("ALTER TABLE") }
        val updates = MIGRATION_1_2_SQL.indexOfFirst { it.startsWith("UPDATE") }
        assertTrue(alters < updates)
        MIGRATION_1_2_SQL.forEach { sql ->
            assertTrue(sql, !sql.contains("DROP", ignoreCase = true) && !sql.startsWith("DELETE", ignoreCase = true))
        }
        assertEquals(1, MIGRATION_1_2.startVersion)
        assertEquals(2, MIGRATION_1_2.endVersion)
    }
}
