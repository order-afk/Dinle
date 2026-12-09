package app.dinle.data.db

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * v1.2 spec §2.1: MIGRATION_2_3 must create exactly the tables and indices Room expects at version 3 (Room refuses to
 * open an upgraded v1.1 database otherwise), and must leave every v2 table alone. The statements are compared with
 * Room's exported schema (the unit-test working directory is app/); the on-device check with real rows is
 * MigrationTest (androidTest).
 */
class DinleMigrations23Test {
    private val v2: String = File("schemas/app.dinle.data.db.DinleDatabase/2.json").readText()
    private val v3: String = File("schemas/app.dinle.data.db.DinleDatabase/3.json").readText()

    private fun createStatements(schema: String): List<String> =
        Regex("\"createSql\":\\s*\"((?:[^\"\\\\]|\\\\.)*)\"").findAll(schema).map { match ->
            match.groupValues[1].replace("\\\"", "\"").replace("\\\\", "\\")
        }.toList()

    private val newTables = listOf("bookmarks", "pronunciation_rules")

    private fun templated(sql: String): String {
        val table = newTables.firstOrNull { sql.startsWith("CREATE TABLE IF NOT EXISTS `$it`") || sql.contains(" ON `$it` ") }
            ?: return sql
        return sql.replace("EXISTS `$table`", "EXISTS `\${TABLE_NAME}`").replace(" ON `$table` ", " ON `\${TABLE_NAME}` ")
    }

    @Test
    fun schemaVersionIsThree() {
        assertTrue(Regex("\"version\":\\s*3").containsMatchIn(v3))
        assertEquals(2, MIGRATION_2_3.startVersion)
        assertEquals(3, MIGRATION_2_3.endVersion)
    }

    @Test
    fun everyStatementIsRoomsOwnAndEveryNewIndexIsCreated() {
        val creates = createStatements(v3).toSet()
        MIGRATION_2_3_SQL.forEach { sql -> assertTrue("not in Room's schema: $sql", templated(sql) in creates) }
        // bookmarks: bookId, createdAtEpochMs, (bookId, chapterIndex, sentenceIndex); rules: bookId, language.
        val roomIndices = creates.count { sql -> newTables.any { "`index_${it}_" in sql } }
        assertEquals(5, roomIndices)
        assertEquals(newTables.size + roomIndices, MIGRATION_2_3_SQL.size)
    }

    @Test
    fun v2TablesAreUnchangedAndNothingIsDropped() {
        // Every v2 CREATE statement is still in v3 word for word: the migration has nothing to alter.
        createStatements(v2).forEach { sql -> assertTrue("changed in v3: $sql", sql in createStatements(v3)) }
        MIGRATION_2_3_SQL.forEach { sql ->
            assertTrue(sql, sql.startsWith("CREATE"))
            assertTrue(sql, !sql.contains("DROP", ignoreCase = true) && !sql.contains("DELETE FROM", ignoreCase = true))
        }
    }

    @Test
    fun foreignKeysKeepQuotesAndDropBookRules() {
        val bookmarks = MIGRATION_2_3_SQL.first { it.startsWith("CREATE TABLE IF NOT EXISTS `bookmarks`") }
        val rules = MIGRATION_2_3_SQL.first { it.startsWith("CREATE TABLE IF NOT EXISTS `pronunciation_rules`") }
        assertTrue(bookmarks, "`bookId` TEXT," in bookmarks && "ON DELETE SET NULL" in bookmarks)
        assertTrue(rules, "`bookId` TEXT," in rules && "ON DELETE CASCADE" in rules)
        assertTrue(rules, "`caseSensitive` INTEGER NOT NULL DEFAULT 0" in rules)
        assertTrue(rules, "`enabled` INTEGER NOT NULL DEFAULT 1" in rules)
    }
}
