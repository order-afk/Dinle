package app.dinle.core.backup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupCodecTest {

    private val hashA: String = "a".repeat(64)
    private val hashB: String = "0123456789abcdef".repeat(4)

    private val envelope: BackupEnvelope = BackupEnvelope(
        appVersion = "1.3.0",
        exportedAt = "2026-12-09T12:57:00Z",
        exportedAtEpochMs = 1_765_285_020_000L,
        includesEpubs = false,
        data = BackupData(
            books = listOf(
                BackupBook(
                    contentHash = hashA,
                    title = "Hamlet",
                    author = "William Shakespeare",
                    language = "en",
                    textVersion = 3,
                    shelfStatus = "READING",
                    finishedAtEpochMs = null,
                    addedAtEpochMs = 1_760_000_000_000L,
                    estimatedChars = 180_000L,
                    chapterIndex = 3,
                    charOffset = 420,
                    positionSource = "LISTEN",
                    progressFraction = 0.37,
                    updatedAtEpochMs = 1_765_200_000_000L,
                    chapters = listOf(
                        BackupChapter(0, "ch0.xhtml", "Act I", 1000, 0),
                        BackupChapter(1, "ch1.xhtml", "Act II", 2000, 1000),
                    ),
                ),
                BackupBook(
                    contentHash = hashB,
                    title = "Kürk Mantolu Madonna — Işık",
                    author = null,
                    language = "tr",
                    textVersion = 3,
                    shelfStatus = "FINISHED",
                    finishedAtEpochMs = 1_765_000_000_000L,
                    addedAtEpochMs = 1_760_000_000_001L,
                    estimatedChars = 0L,
                    chapterIndex = null,
                    charOffset = null,
                    positionSource = null,
                    progressFraction = 1.0,
                    updatedAtEpochMs = 1_760_000_000_001L,
                ),
            ),
            shelves = listOf(BackupShelf("Classics", 0, 1_760_000_100_000L), BackupShelf("Şiir", 1, 1_760_000_200_000L)),
            bookShelves = listOf(BackupBookShelf(hashA, "Classics")),
            bookmarks = listOf(
                BackupBookmark(
                    bookContentHash = hashA,
                    bookTitleSnapshot = "Hamlet",
                    chapterTitleSnapshot = "Act III, Scene I",
                    chapterIndex = 3,
                    sentenceIndex = 14,
                    charOffset = 420,
                    quoteText = "To be, or not to be...\n\"that\" is 😀",
                    noteText = "Main soliloquy",
                    isQuote = true,
                    createdAtEpochMs = 1_765_100_000_000L,
                    updatedAtEpochMs = 1_765_100_500_000L,
                ),
                BackupBookmark(null, "Deleted", null, 0, 0, 0, "x", null, false, 1L, 2L),
            ),
            readingSessions = listOf(
                BackupReadingSession(hashA, "LISTEN", 1_765_150_000_000L, 1840, "2026-12-08", "en"),
                BackupReadingSession(null, "READ", 1_765_150_100_000L, 60, "2026-12-08", null),
            ),
            pronunciationRules = listOf(
                BackupPronunciationRule(null, "tr", "Hamlet", "Hemlıt", false, true, 1_765_160_000_000L),
                BackupPronunciationRule(hashB, "tr", "İzmir", "izmir", true, false, 1_765_160_000_001L),
            ),
            preferences = BackupPreferences(
                readerTheme = "PAPER",
                fontScale = 1.0,
                lineHeight = 1.5,
                speechRate = 1.25,
                pauseScale = null,
                followAudio = true,
                autoEco = false,
                saveBatteryByLoweringQuality = false,
                dailyGoalMinutes = 30,
                libraryViewMode = "GRID",
                engine = "QUALITY",
                voices = mapOf("QUALITY" to mapOf("en" to 1, "tr" to 0), "ECO" to mapOf("tr" to 2)),
            ),
        ),
    )

    private fun ok(text: String): BackupEnvelope {
        val result = BackupCodec.decode(text)
        assertTrue("expected Ok, got $result", result is BackupDecodeResult.Ok)
        return (result as BackupDecodeResult.Ok).envelope
    }

    private fun rejected(text: String): BackupDecodeResult.Rejected {
        val result = BackupCodec.decode(text)
        assertTrue("expected Rejected, got $result", result is BackupDecodeResult.Rejected)
        return result as BackupDecodeResult.Rejected
    }

    /** Builds an envelope by hand around [data], with a correct hash over the data exactly as given. */
    private fun handMade(data: JsonObject, vararg extra: Pair<String, JsonValue>): String = BackupJson.write(
        JsonObject(
            mapOf(
                "format" to JsonString(BackupFormat.FORMAT),
                "schemaVersion" to BackupJson.number(1),
                "appVersion" to JsonString("1.3.0"),
                "dbSchemaVersion" to BackupJson.number(4),
                "exportedAt" to JsonString("2026-12-09T12:57:00Z"),
                "exportedAtEpochMs" to BackupJson.number(1L),
                "includesEpubs" to JsonBool(false),
                "payloadSha256" to JsonString(Sha256.hex(BackupJson.write(data))),
                "data" to data,
            ) + extra,
        ),
    )

    private fun dataJson(): JsonObject = BackupCodec.dataToJson(envelope.data)

    private fun withField(o: JsonObject, key: String, value: JsonValue): JsonObject = JsonObject(o.fields + (key to value))

    @Test
    fun roundTripYieldsEqualEnvelope() {
        val text = BackupCodec.encode(envelope)
        val decoded = ok(text)
        assertEquals(BackupCodec.payloadSha256(envelope.data), decoded.payloadSha256)
        assertEquals(64, decoded.payloadSha256.length)
        assertEquals(envelope.copy(payloadSha256 = decoded.payloadSha256), decoded)
        assertTrue(text.contains("Hemlıt"))
        assertTrue(text.contains("\"author\":null"))
    }

    /**
     * Pinned from the v1.3 encoder before the v1.4 schema additions (readerPreferences, customFonts): data without
     * them must keep serializing byte-identically, so a v1.3 export and its hash never move.
     */
    @Test
    fun v13ShapedDataKeepsItsPayloadHash() {
        assertEquals(V13_PAYLOAD_SHA256, BackupCodec.payloadSha256(envelope.data))
    }

    @Test
    fun encodeIsStableAndIgnoresGivenHash() {
        val first = BackupCodec.encode(envelope)
        assertEquals(first, BackupCodec.encode(envelope.copy(payloadSha256 = "bogus")))
        assertEquals(first, BackupCodec.encode(ok(first)))
        assertEquals(BackupCodec.payloadSha256(envelope.data), ok(first).payloadSha256)
    }

    @Test
    fun tamperedDataFailsIntegrity() {
        val text = BackupCodec.encode(envelope)
        val tampered = text.replace("Main soliloquy", "Main soliloqux")
        assertEquals(BackupRejection.INTEGRITY_FAILED, rejected(tampered).reason)
    }

    @Test
    fun missingOrBlankHashFailsIntegrity() {
        val data = dataJson()
        assertEquals(BackupRejection.INTEGRITY_FAILED, rejected(handMade(data, "payloadSha256" to JsonString(""))).reason)
        assertEquals(BackupRejection.INTEGRITY_FAILED, rejected(handMade(data, "payloadSha256" to JsonNull)).reason)
    }

    @Test
    fun newerSchemaIsTooNewEvenWithAnotherShape() {
        val text = BackupJson.write(
            JsonObject(
                mapOf(
                    "format" to JsonString(BackupFormat.FORMAT),
                    "schemaVersion" to BackupJson.number(2),
                    "payload" to JsonString("something else"),
                ),
            ),
        )
        assertEquals(BackupRejection.SCHEMA_TOO_NEW, rejected(text).reason)
        val huge = text.replace("\"schemaVersion\":2", "\"schemaVersion\":99999999999999999999")
        assertEquals(BackupRejection.SCHEMA_TOO_NEW, rejected(huge).reason)
    }

    @Test
    fun otherFormatIsNotABackup() {
        assertEquals(BackupRejection.NOT_A_BACKUP, rejected(handMade(dataJson(), "format" to JsonString("x"))).reason)
        assertEquals(BackupRejection.NOT_A_BACKUP, rejected("""{"schemaVersion":1}""").reason)
        assertEquals(BackupRejection.NOT_A_BACKUP, rejected("[1,2]").reason)
    }

    @Test
    fun notJsonIsMalformed() {
        assertEquals(BackupRejection.MALFORMED, rejected("PK\u0003\u0004 not json").reason)
        assertEquals(BackupRejection.MALFORMED, rejected("").reason)
    }

    @Test
    fun unknownFieldsAreIgnored() {
        val data = dataJson()
        val books = (data.fields.getValue("books") as JsonArray).items
        val firstBook = withField(books[0] as JsonObject, "coverColor", JsonString("#fff"))
        val patched = withField(
            withField(data, "books", JsonArray(listOf(firstBook) + books.drop(1))),
            "futureTable",
            JsonArray(listOf(JsonObject(mapOf("k" to BackupJson.number(1))))),
        )
        val decoded = ok(handMade(patched, "futureTopLevel" to JsonObject(mapOf("x" to JsonNull))))
        assertEquals(envelope.data, decoded.data)
        assertEquals(Sha256.hex(BackupJson.write(patched)), decoded.payloadSha256)
    }

    @Test
    fun badContentHashIsMalformed() {
        val data = dataJson()
        val books = (data.fields.getValue("books") as JsonArray).items
        val bad = withField(books[0] as JsonObject, "contentHash", JsonString("A".repeat(64)))
        val result = rejected(handMade(withField(data, "books", JsonArray(listOf(bad)))))
        assertEquals(BackupRejection.MALFORMED, result.reason)
        assertTrue(result.detail, result.detail.contains("data.books[0].contentHash"))

        val badLink = JsonArray(listOf(JsonObject(mapOf("bookContentHash" to JsonString("abc"), "shelfName" to JsonString("s")))))
        assertEquals(BackupRejection.MALFORMED, rejected(handMade(withField(data, "bookShelves", badLink))).reason)
    }

    @Test
    fun missingRequiredFieldOrWrongTypeIsMalformed() {
        val data = dataJson()
        val books = (data.fields.getValue("books") as JsonArray).items
        val noTitle = JsonObject((books[0] as JsonObject).fields - "title")
        val result = rejected(handMade(withField(data, "books", JsonArray(listOf(noTitle)))))
        assertEquals(BackupRejection.MALFORMED, result.reason)
        assertTrue(result.detail, result.detail.contains("title"))

        val wrongType = withField(books[0] as JsonObject, "textVersion", JsonString("3"))
        assertEquals(BackupRejection.MALFORMED, rejected(handMade(withField(data, "books", JsonArray(listOf(wrongType))))).reason)

        val overflow = withField(books[0] as JsonObject, "charOffset", JsonNumber("3000000000"))
        assertEquals(BackupRejection.MALFORMED, rejected(handMade(withField(data, "books", JsonArray(listOf(overflow))))).reason)
    }

    @Test
    fun absentPreferencesAndListsDecodeAsDefaults() {
        val decoded = ok(handMade(JsonObject(mapOf("books" to JsonArray(emptyList())))))
        assertNull(decoded.data.preferences)
        assertEquals(BackupData(), decoded.data)

        val nullPrefs = ok(handMade(withField(dataJson(), "preferences", JsonNull)))
        assertNull(nullPrefs.data.preferences)

        val emptyPrefs = ok(handMade(JsonObject(mapOf("preferences" to JsonObject(emptyMap())))))
        assertEquals(BackupPreferences(), emptyPrefs.data.preferences)
        assertNull(emptyPrefs.data.readerPreferences)
        assertTrue(emptyPrefs.data.customFonts.isEmpty())
    }

    @Test
    fun v13ShapedDataWritesNoV14Keys() {
        val text = BackupCodec.encode(envelope)
        assertFalse(text.contains("readerPreferences"))
        assertFalse(text.contains("customFonts"))
    }

    private companion object {
        /** payloadSha256 of [envelope]'s data as the v1.3 encoder (commit 005e75f) wrote it. */
        const val V13_PAYLOAD_SHA256: String = "7280901856df1a8fb96626e163569385617dd5145c04d40147952ee5b3494abb"
    }
}
