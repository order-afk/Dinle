package app.dinle.data.db

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * v1.3 spec §3.1: MIGRATION_3_4 must turn a v3 `books` table into exactly what Room expects at version 4 (Room refuses
 * to open an upgraded v1.2 database otherwise) and leave every other table alone. Compared with Room's exported schema
 * (the unit-test working directory is app/); the on-device check with real rows is MigrationTest (androidTest).
 */
class DinleMigrations34Test {
    private val v3: String = File("schemas/app.dinle.data.db.DinleDatabase/3.json").readText()
    private val v4: String = File("schemas/app.dinle.data.db.DinleDatabase/4.json").readText()

    private fun createStatements(schema: String): List<String> =
        Regex("\"createSql\":\\s*\"((?:[^\"\\\\]|\\\\.)*)\"").findAll(schema).map { match ->
            match.groupValues[1].replace("\\\"", "\"").replace("\\\\", "\\")
        }.toList()

    private fun booksCreate(schema: String): String =
        createStatements(schema).single { it.startsWith("CREATE TABLE IF NOT EXISTS `\${TABLE_NAME}` (`id` TEXT NOT NULL, `title`") }

    /** The `books` field entry in 4.json for [column], as one JSON object string. */
    private fun field(column: String): String =
        Regex("\\{[^{}]*\"columnName\":\\s*\"$column\"[^{}]*\\}").find(v4)?.value ?: error("no field $column in 4.json")

    private val alters: List<String> = MIGRATION_3_4_SQL.filter { it.startsWith("ALTER TABLE `books` ADD COLUMN ") }

    @Test
    fun schemaVersionIsFour() {
        assertTrue(Regex("\"version\":\\s*4").containsMatchIn(v4))
        assertEquals(3, MIGRATION_3_4.startVersion)
        assertEquals(4, MIGRATION_3_4.endVersion)
    }

    @Test
    fun everyV3TableOtherThanBooksIsUnchanged() {
        val v3Books = booksCreate(v3)
        val v4Creates = createStatements(v4)
        createStatements(v3).filter { it != v3Books }.forEach { sql -> assertTrue("changed in v4: $sql", sql in v4Creates) }
        // books gained exactly the two columns, appended at the end.
        assertEquals(
            v3Books.removeSuffix(", PRIMARY KEY(`id`))") +
                ", `contentHash` TEXT DEFAULT NULL, `epubMissing` INTEGER NOT NULL DEFAULT 0, PRIMARY KEY(`id`))",
            booksCreate(v4),
        )
        // The only new statement in v4 is the books index.
        assertEquals(listOf("CREATE INDEX IF NOT EXISTS `index_books_contentHash` ON `\${TABLE_NAME}` (`contentHash`)"),
            v4Creates.filter { it !in createStatements(v3) && it != booksCreate(v4) })
    }

    @Test
    fun alterStatementsAddExactlyRoomsColumnDefinitions() {
        assertEquals(2, alters.size)
        val v4Books = booksCreate(v4)
        alters.forEach { sql ->
            val definition = sql.removePrefix("ALTER TABLE `books` ADD COLUMN ")
            assertTrue("not in Room's books table: $definition", "$definition," in v4Books)
        }
    }

    @Test
    fun alterStatementsMatchFieldAffinityNullabilityAndDefault() {
        val hash = field("contentHash")
        assertTrue(hash, "\"affinity\": \"TEXT\"" in hash && "\"notNull\"" !in hash && "\"defaultValue\": \"NULL\"" in hash)
        assertTrue(alters[0], alters[0] == "ALTER TABLE `books` ADD COLUMN `contentHash` TEXT DEFAULT NULL")

        val missing = field("epubMissing")
        assertTrue(missing, "\"affinity\": \"INTEGER\"" in missing && "\"notNull\": true" in missing && "\"defaultValue\": \"0\"" in missing)
        assertTrue(alters[1], alters[1] == "ALTER TABLE `books` ADD COLUMN `epubMissing` INTEGER NOT NULL DEFAULT 0")
    }

    @Test
    fun indexIsRoomsOwnAndNothingIsDropped() {
        val index = MIGRATION_3_4_SQL.single { it.startsWith("CREATE INDEX") }
        val templated = index.replace(" ON `books` ", " ON `\${TABLE_NAME}` ")
        assertTrue("not in Room's schema: $index", templated in createStatements(v4))
        assertTrue(Regex("\"name\":\\s*\"index_books_contentHash\"").containsMatchIn(v4))
        assertEquals(3, MIGRATION_3_4_SQL.size)
        MIGRATION_3_4_SQL.forEach { sql ->
            assertTrue(sql, !sql.contains("DROP", ignoreCase = true) && !sql.contains("DELETE", ignoreCase = true))
            assertTrue(sql, !sql.contains("UPDATE", ignoreCase = true))
        }
    }
}
