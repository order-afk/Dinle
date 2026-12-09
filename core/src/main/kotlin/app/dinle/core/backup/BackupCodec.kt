package app.dinle.core.backup

import java.math.BigDecimal

/** Why a file cannot be restored. Each maps to one user-facing message in :app. */
enum class BackupRejection { MALFORMED, NOT_A_BACKUP, SCHEMA_TOO_NEW, INTEGRITY_FAILED }

sealed interface BackupDecodeResult {
    data class Ok(val envelope: BackupEnvelope) : BackupDecodeResult
    data class Rejected(val reason: BackupRejection, val detail: String) : BackupDecodeResult
}

/**
 * Envelope <-> JSON text. JSON keys are the Kotlin property names in BackupModels.kt; a null field keeps its key so
 * the output is deterministic. Unknown fields are ignored on read (forward compatibility, spec §5.3).
 */
object BackupCodec {

    fun dataToJson(data: BackupData): JsonObject = obj(
        "books" to JsonArray(data.books.map(::bookToJson)),
        "shelves" to JsonArray(
            data.shelves.map {
                obj("name" to str(it.name), "sortOrder" to num(it.sortOrder), "createdAtEpochMs" to num(it.createdAtEpochMs))
            },
        ),
        "bookShelves" to JsonArray(
            data.bookShelves.map { obj("bookContentHash" to str(it.bookContentHash), "shelfName" to str(it.shelfName)) },
        ),
        "bookmarks" to JsonArray(data.bookmarks.map(::bookmarkToJson)),
        "readingSessions" to JsonArray(
            data.readingSessions.map {
                obj(
                    "bookContentHash" to str(it.bookContentHash),
                    "mode" to str(it.mode),
                    "startedAtEpochMs" to num(it.startedAtEpochMs),
                    "durationSeconds" to num(it.durationSeconds),
                    "localDate" to str(it.localDate),
                    "bookLanguage" to str(it.bookLanguage),
                )
            },
        ),
        "pronunciationRules" to JsonArray(
            data.pronunciationRules.map {
                obj(
                    "bookContentHash" to str(it.bookContentHash),
                    "language" to str(it.language),
                    "source" to str(it.source),
                    "replacement" to str(it.replacement),
                    "caseSensitive" to JsonBool(it.caseSensitive),
                    "enabled" to JsonBool(it.enabled),
                    "updatedAtEpochMs" to num(it.updatedAtEpochMs),
                )
            },
        ),
        "preferences" to (data.preferences?.let(::preferencesToJson) ?: JsonNull),
    )

    fun payloadSha256(data: BackupData): String = Sha256.hex(BackupJson.write(dataToJson(data)))

    fun encode(envelope: BackupEnvelope): String {
        val data: JsonObject = dataToJson(envelope.data)
        return BackupJson.write(
            obj(
                "format" to str(envelope.format),
                "schemaVersion" to num(envelope.schemaVersion),
                "appVersion" to str(envelope.appVersion),
                "dbSchemaVersion" to num(envelope.dbSchemaVersion),
                "exportedAt" to str(envelope.exportedAt),
                "exportedAtEpochMs" to num(envelope.exportedAtEpochMs),
                "includesEpubs" to JsonBool(envelope.includesEpubs),
                "payloadSha256" to str(Sha256.hex(BackupJson.write(data))),
                "data" to data,
            ),
        )
    }

    fun decode(text: String): BackupDecodeResult {
        val root: JsonValue = try {
            BackupJson.parse(text)
        } catch (e: BackupJsonException) {
            return BackupDecodeResult.Rejected(BackupRejection.MALFORMED, "not valid JSON: ${e.message}")
        }
        if (root !is JsonObject) return BackupDecodeResult.Rejected(BackupRejection.NOT_A_BACKUP, "top level is not an object")

        // Format and version come first, so a newer file with a different shape is reported as "too new".
        val format: JsonValue? = root.fields["format"]
        if (format !is JsonString || format.value != BackupFormat.FORMAT) {
            return BackupDecodeResult.Rejected(BackupRejection.NOT_A_BACKUP, "format is not ${BackupFormat.FORMAT}")
        }
        val schema: JsonValue? = root.fields["schemaVersion"]
        if (schema !is JsonNumber) return malformed("schemaVersion is missing or not a number")
        val schemaValue: BigDecimal = try {
            schema.toBigDecimal()
        } catch (e: BackupJsonException) {
            return malformed("schemaVersion ${schema.raw} is not a number")
        }
        if (schemaValue > BigDecimal(BackupFormat.SCHEMA_VERSION)) {
            return BackupDecodeResult.Rejected(
                BackupRejection.SCHEMA_TOO_NEW,
                "schemaVersion ${schema.raw} is newer than ${BackupFormat.SCHEMA_VERSION}",
            )
        }

        // The hash covers the data object exactly as parsed, unknown fields included.
        val data: JsonValue = root.fields["data"] ?: return malformed("data is missing")
        val declared: JsonValue? = root.fields["payloadSha256"]
        if (declared !is JsonString || declared.value.isBlank()) {
            return BackupDecodeResult.Rejected(BackupRejection.INTEGRITY_FAILED, "payloadSha256 is missing")
        }
        val actual: String = Sha256.hex(BackupJson.write(data))
        if (declared.value != actual) {
            return BackupDecodeResult.Rejected(BackupRejection.INTEGRITY_FAILED, "payloadSha256 does not match data")
        }

        return try {
            BackupDecodeResult.Ok(envelopeFromJson(root, schema))
        } catch (e: BackupJsonException) {
            malformed(e.message ?: "invalid backup")
        }
    }

    private fun malformed(detail: String): BackupDecodeResult.Rejected =
        BackupDecodeResult.Rejected(BackupRejection.MALFORMED, detail)

    // ---- writing helpers ----

    private fun obj(vararg pairs: Pair<String, JsonValue>): JsonObject = JsonObject(mapOf(*pairs))

    private fun str(value: String?): JsonValue = if (value == null) JsonNull else JsonString(value)

    private fun num(value: Long?): JsonValue = if (value == null) JsonNull else BackupJson.number(value)

    private fun num(value: Int?): JsonValue = if (value == null) JsonNull else BackupJson.number(value)

    private fun num(value: Double?): JsonValue = if (value == null) JsonNull else BackupJson.number(value)

    private fun bool(value: Boolean?): JsonValue = if (value == null) JsonNull else JsonBool(value)

    private fun bookToJson(b: BackupBook): JsonObject = obj(
        "contentHash" to str(b.contentHash),
        "title" to str(b.title),
        "author" to str(b.author),
        "language" to str(b.language),
        "textVersion" to num(b.textVersion),
        "shelfStatus" to str(b.shelfStatus),
        "finishedAtEpochMs" to num(b.finishedAtEpochMs),
        "addedAtEpochMs" to num(b.addedAtEpochMs),
        "estimatedChars" to num(b.estimatedChars),
        "chapterIndex" to num(b.chapterIndex),
        "charOffset" to num(b.charOffset),
        "positionSource" to str(b.positionSource),
        "progressFraction" to num(b.progressFraction),
        "updatedAtEpochMs" to num(b.updatedAtEpochMs),
        "chapters" to JsonArray(
            b.chapters.map {
                obj(
                    "index" to num(it.index),
                    "href" to str(it.href),
                    "title" to str(it.title),
                    "charCount" to num(it.charCount),
                    "startCharInBook" to num(it.startCharInBook),
                )
            },
        ),
    )

    private fun bookmarkToJson(b: BackupBookmark): JsonObject = obj(
        "bookContentHash" to str(b.bookContentHash),
        "bookTitleSnapshot" to str(b.bookTitleSnapshot),
        "chapterTitleSnapshot" to str(b.chapterTitleSnapshot),
        "chapterIndex" to num(b.chapterIndex),
        "sentenceIndex" to num(b.sentenceIndex),
        "charOffset" to num(b.charOffset),
        "quoteText" to str(b.quoteText),
        "noteText" to str(b.noteText),
        "isQuote" to JsonBool(b.isQuote),
        "createdAtEpochMs" to num(b.createdAtEpochMs),
        "updatedAtEpochMs" to num(b.updatedAtEpochMs),
    )

    private fun preferencesToJson(p: BackupPreferences): JsonObject = obj(
        "readerTheme" to str(p.readerTheme),
        "fontScale" to num(p.fontScale),
        "lineHeight" to num(p.lineHeight),
        "speechRate" to num(p.speechRate),
        "pauseScale" to num(p.pauseScale),
        "followAudio" to bool(p.followAudio),
        "autoEco" to bool(p.autoEco),
        "saveBatteryByLoweringQuality" to bool(p.saveBatteryByLoweringQuality),
        "dailyGoalMinutes" to num(p.dailyGoalMinutes),
        "libraryViewMode" to str(p.libraryViewMode),
        "engine" to str(p.engine),
        "voices" to JsonObject(
            p.voices.mapValues { (_, byLanguage) -> JsonObject(byLanguage.mapValues { (_, id) -> BackupJson.number(id) }) },
        ),
    )

    // ---- reading: each accessor throws BackupJsonException naming the path, which becomes the MALFORMED detail ----

    private fun envelopeFromJson(root: JsonObject, schema: JsonNumber): BackupEnvelope {
        val r = Reader(root, "")
        return BackupEnvelope(
            format = r.string("format"),
            schemaVersion = schema.toInt(),
            appVersion = r.string("appVersion"),
            dbSchemaVersion = r.int("dbSchemaVersion"),
            exportedAt = r.string("exportedAt"),
            exportedAtEpochMs = r.long("exportedAtEpochMs"),
            includesEpubs = r.bool("includesEpubs"),
            payloadSha256 = r.string("payloadSha256"),
            data = dataFromJson(r.obj("data")),
        )
    }

    private fun dataFromJson(d: Reader): BackupData = BackupData(
        books = d.list("books") { book(it) },
        shelves = d.list("shelves") {
            BackupShelf(name = it.string("name"), sortOrder = it.int("sortOrder"), createdAtEpochMs = it.long("createdAtEpochMs"))
        },
        bookShelves = d.list("bookShelves") {
            BackupBookShelf(bookContentHash = it.contentHash("bookContentHash"), shelfName = it.string("shelfName"))
        },
        bookmarks = d.list("bookmarks") {
            BackupBookmark(
                bookContentHash = it.contentHashOrNull("bookContentHash"),
                bookTitleSnapshot = it.string("bookTitleSnapshot"),
                chapterTitleSnapshot = it.stringOrNull("chapterTitleSnapshot"),
                chapterIndex = it.int("chapterIndex"),
                sentenceIndex = it.int("sentenceIndex"),
                charOffset = it.int("charOffset"),
                quoteText = it.string("quoteText"),
                noteText = it.stringOrNull("noteText"),
                isQuote = it.bool("isQuote"),
                createdAtEpochMs = it.long("createdAtEpochMs"),
                updatedAtEpochMs = it.long("updatedAtEpochMs"),
            )
        },
        readingSessions = d.list("readingSessions") {
            BackupReadingSession(
                bookContentHash = it.contentHashOrNull("bookContentHash"),
                mode = it.string("mode"),
                startedAtEpochMs = it.long("startedAtEpochMs"),
                durationSeconds = it.int("durationSeconds"),
                localDate = it.string("localDate"),
                bookLanguage = it.stringOrNull("bookLanguage"),
            )
        },
        pronunciationRules = d.list("pronunciationRules") {
            BackupPronunciationRule(
                bookContentHash = it.contentHashOrNull("bookContentHash"),
                language = it.string("language"),
                source = it.string("source"),
                replacement = it.string("replacement"),
                caseSensitive = it.bool("caseSensitive"),
                enabled = it.bool("enabled"),
                updatedAtEpochMs = it.long("updatedAtEpochMs"),
            )
        },
        preferences = d.objOrNull("preferences")?.let(::preferences),
    )

    private fun book(b: Reader): BackupBook = BackupBook(
        contentHash = b.contentHash("contentHash"),
        title = b.string("title"),
        author = b.stringOrNull("author"),
        language = b.string("language"),
        textVersion = b.int("textVersion"),
        shelfStatus = b.string("shelfStatus"),
        finishedAtEpochMs = b.longOrNull("finishedAtEpochMs"),
        addedAtEpochMs = b.long("addedAtEpochMs"),
        estimatedChars = b.long("estimatedChars"),
        chapterIndex = b.intOrNull("chapterIndex"),
        charOffset = b.intOrNull("charOffset"),
        positionSource = b.stringOrNull("positionSource"),
        progressFraction = b.double("progressFraction"),
        updatedAtEpochMs = b.long("updatedAtEpochMs"),
        chapters = b.list("chapters") {
            BackupChapter(
                index = it.int("index"),
                href = it.string("href"),
                title = it.string("title"),
                charCount = it.int("charCount"),
                startCharInBook = it.int("startCharInBook"),
            )
        },
    )

    private fun preferences(p: Reader): BackupPreferences = BackupPreferences(
        readerTheme = p.stringOrNull("readerTheme"),
        fontScale = p.doubleOrNull("fontScale"),
        lineHeight = p.doubleOrNull("lineHeight"),
        speechRate = p.doubleOrNull("speechRate"),
        pauseScale = p.doubleOrNull("pauseScale"),
        followAudio = p.boolOrNull("followAudio"),
        autoEco = p.boolOrNull("autoEco"),
        saveBatteryByLoweringQuality = p.boolOrNull("saveBatteryByLoweringQuality"),
        dailyGoalMinutes = p.intOrNull("dailyGoalMinutes"),
        libraryViewMode = p.stringOrNull("libraryViewMode"),
        engine = p.stringOrNull("engine"),
        voices = p.objOrNull("voices")?.let { engines ->
            engines.json.fields.keys.associateWith { engine ->
                val byLanguage: Reader = engines.obj(engine)
                byLanguage.json.fields.keys.associateWith { language -> byLanguage.int(language) }
            }
        } ?: emptyMap(),
    )

    /** Typed access to one JSON object; [path] makes error details point at the offending field. */
    private class Reader(val json: JsonObject, val path: String) {

        private fun where(key: String): String = if (path.isEmpty()) key else "$path.$key"

        private fun fail(key: String, expected: String): Nothing =
            throw BackupJsonException("${where(key)}: expected $expected")

        /** Null for absent or JSON null. */
        private fun opt(key: String): JsonValue? = json.fields[key]?.takeUnless { it == JsonNull }

        private fun numberOrNull(key: String, expected: String): JsonNumber? = when (val v = opt(key)) {
            null -> null
            is JsonNumber -> v
            else -> fail(key, expected)
        }

        private inline fun <T> convert(key: String, block: () -> T): T = try {
            block()
        } catch (e: BackupJsonException) {
            throw BackupJsonException("${where(key)}: ${e.message}")
        }

        fun stringOrNull(key: String): String? = when (val v = opt(key)) {
            null -> null
            is JsonString -> v.value
            else -> fail(key, "a string")
        }

        fun string(key: String): String = stringOrNull(key) ?: fail(key, "a string")

        fun boolOrNull(key: String): Boolean? = when (val v = opt(key)) {
            null -> null
            is JsonBool -> v.value
            else -> fail(key, "true or false")
        }

        fun bool(key: String): Boolean = boolOrNull(key) ?: fail(key, "true or false")

        fun longOrNull(key: String): Long? = numberOrNull(key, "an integer")?.let { convert(key) { it.toLong() } }

        fun long(key: String): Long = longOrNull(key) ?: fail(key, "an integer")

        fun intOrNull(key: String): Int? = numberOrNull(key, "an integer")?.let { convert(key) { it.toInt() } }

        fun int(key: String): Int = intOrNull(key) ?: fail(key, "an integer")

        fun doubleOrNull(key: String): Double? = numberOrNull(key, "a number")?.let { convert(key) { it.toDouble() } }

        fun double(key: String): Double = doubleOrNull(key) ?: fail(key, "a number")

        fun objOrNull(key: String): Reader? = when (val v = opt(key)) {
            null -> null
            is JsonObject -> Reader(v, where(key))
            else -> fail(key, "an object")
        }

        fun obj(key: String): Reader = objOrNull(key) ?: fail(key, "an object")

        fun contentHashOrNull(key: String): String? = stringOrNull(key)?.also {
            if (!BackupFormat.CONTENT_HASH.matches(it)) fail(key, "64 lowercase hex characters")
        }

        fun contentHash(key: String): String = contentHashOrNull(key) ?: fail(key, "a content hash")

        /** An absent or null list reads as empty, so an older or trimmed file still restores. */
        fun <T> list(key: String, item: (Reader) -> T): List<T> = when (val v = opt(key)) {
            null -> emptyList()
            is JsonArray -> v.items.mapIndexed { i, element ->
                if (element !is JsonObject) throw BackupJsonException("${where(key)}[$i]: expected an object")
                item(Reader(element, "${where(key)}[$i]"))
            }
            else -> fail(key, "an array")
        }
    }
}
