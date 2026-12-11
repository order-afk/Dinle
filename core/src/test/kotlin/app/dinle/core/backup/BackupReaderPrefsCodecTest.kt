package app.dinle.core.backup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** v1.4 additions to the backup schema (spec §7.1): optional readerPreferences and customFonts inside data. */
class BackupReaderPrefsCodecTest {

    private val fontA: String = "a".repeat(64)
    private val fontB: String = "0123456789abcdef".repeat(4)

    /** v1.3-shaped data: none of the v1.4 fields. */
    private val v13Envelope: BackupEnvelope = BackupEnvelope(
        appVersion = "1.3.0",
        dbSchemaVersion = 4, // written by v1.3/v1.4; the current default is 5
        exportedAt = "2026-12-09T12:57:00Z",
        exportedAtEpochMs = 1_765_285_020_000L,
        includesEpubs = false,
        data = BackupData(
            shelves = listOf(BackupShelf("Şiir", 0, 1_760_000_100_000L)),
            readingSessions = listOf(BackupReadingSession(null, "READ", 1_765_150_100_000L, 60, "2026-12-08", "tr")),
            preferences = BackupPreferences(readerTheme = "PAPER", fontScale = 1.0, followAudio = true),
        ),
    )

    private val fullPrefs: BackupReaderPreferences = BackupReaderPreferences(
        pageFlipMode = "HORIZONTAL",
        fontId = "custom:$fontA",
        brightnessAuto = false,
        lightBrightness = 0.6,
        darkBrightness = 0.25,
    )

    private val fonts: List<BackupCustomFont> = listOf(
        BackupCustomFont(sha256 = fontA, displayName = "Gentium Ünlü", ext = "ttf", byteSize = 512_000L),
        BackupCustomFont(sha256 = fontB, displayName = "Fira \"Code\"", ext = "otf", byteSize = 0L),
    )

    private fun ok(text: String): BackupEnvelope {
        val result = BackupCodec.decode(text)
        assertTrue("expected Ok, got $result", result is BackupDecodeResult.Ok)
        return (result as BackupDecodeResult.Ok).envelope
    }

    private fun malformed(text: String): BackupDecodeResult.Rejected {
        val result = BackupCodec.decode(text)
        assertTrue("expected Rejected, got $result", result is BackupDecodeResult.Rejected)
        val rejected = result as BackupDecodeResult.Rejected
        assertEquals(rejected.detail, BackupRejection.MALFORMED, rejected.reason)
        return rejected
    }

    /** An envelope around [data] with a correct hash over the data exactly as given. */
    private fun handMade(data: JsonObject): String = BackupJson.write(
        JsonObject(
            mapOf(
                "format" to JsonString(BackupFormat.FORMAT),
                "schemaVersion" to BackupJson.number(1),
                "appVersion" to JsonString("1.4.0"),
                "dbSchemaVersion" to BackupJson.number(4),
                "exportedAt" to JsonString("2026-12-09T12:57:00Z"),
                "exportedAtEpochMs" to BackupJson.number(1L),
                "includesEpubs" to JsonBool(false),
                "payloadSha256" to JsonString(Sha256.hex(BackupJson.write(data))),
                "data" to data,
            ),
        ),
    )

    private fun fontJson(
        sha256: JsonValue = JsonString(fontA),
        displayName: JsonValue = JsonString("Gentium"),
        ext: JsonValue = JsonString("ttf"),
        byteSize: JsonValue = BackupJson.number(1024L),
    ): JsonObject = JsonObject(mapOf("sha256" to sha256, "displayName" to displayName, "ext" to ext, "byteSize" to byteSize))

    private fun withFonts(vararg entries: JsonValue): JsonObject = JsonObject(mapOf("customFonts" to JsonArray(entries.toList())))

    private fun withReaderPrefs(prefs: JsonObject): JsonObject = JsonObject(mapOf("readerPreferences" to prefs))

    // ---- v1.3 compatibility ----

    @Test
    fun v13FileDecodesWithoutV14Fields() {
        val decoded = ok(V13_ENVELOPE)
        assertNull(decoded.data.readerPreferences)
        assertTrue(decoded.data.customFonts.isEmpty())
        assertEquals(v13Envelope.copy(payloadSha256 = V13_PAYLOAD_SHA256), decoded)
    }

    @Test
    fun v13ShapedDataEncodesByteIdentically() {
        assertEquals(V13_ENVELOPE, BackupCodec.encode(v13Envelope))
        assertEquals(V13_PAYLOAD_SHA256, BackupCodec.payloadSha256(v13Envelope.data))
        assertEquals(EMPTY_DATA_SHA256, BackupCodec.payloadSha256(BackupData()))
    }

    @Test
    fun explicitNullAndEmptyAreWrittenLikeV13() {
        val data = v13Envelope.data.copy(readerPreferences = null, customFonts = emptyList())
        assertEquals(V13_ENVELOPE, BackupCodec.encode(v13Envelope.copy(data = data)))
    }

    // ---- round trips ----

    @Test
    fun allFieldsRoundTrip() {
        val envelope = v13Envelope.copy(data = v13Envelope.data.copy(readerPreferences = fullPrefs, customFonts = fonts))
        val text = BackupCodec.encode(envelope)
        val decoded = ok(text)
        assertEquals(envelope.copy(payloadSha256 = decoded.payloadSha256), decoded)
        assertEquals(BackupCodec.payloadSha256(envelope.data), decoded.payloadSha256)
        assertEquals(text, BackupCodec.encode(decoded))
        assertTrue(text.contains("\"readerPreferences\":{"))
        assertTrue(text.contains("\"customFonts\":[{"))
    }

    @Test
    fun exactJsonShapeOfTheNewObjects() {
        val data = BackupData(readerPreferences = fullPrefs, customFonts = fonts.take(1))
        val json = BackupCodec.dataToJson(data)
        assertEquals(
            """{"brightnessAuto":false,"darkBrightness":0.25,"fontId":"custom:$fontA","lightBrightness":0.6,""" +
                """"pageFlipMode":"HORIZONTAL"}""",
            BackupJson.write(json.fields.getValue("readerPreferences")),
        )
        assertEquals(
            """[{"byteSize":512000,"displayName":"Gentium Ünlü","ext":"ttf","sha256":"$fontA"}]""",
            BackupJson.write(json.fields.getValue("customFonts")),
        )
    }

    @Test
    fun nullReaderPreferenceFieldsKeepTheirKeysAndRoundTrip() {
        val prefs = BackupReaderPreferences(fontId = "builtin:literata", lightBrightness = 0.01)
        val data = v13Envelope.data.copy(readerPreferences = prefs)
        val text = BackupCodec.encode(v13Envelope.copy(data = data))
        assertTrue(text.contains("\"pageFlipMode\":null"))
        assertTrue(text.contains("\"brightnessAuto\":null"))
        assertTrue(text.contains("\"darkBrightness\":null"))
        assertEquals(prefs, ok(text).data.readerPreferences)
        assertTrue(ok(text).data.customFonts.isEmpty())
    }

    @Test
    fun allNullReaderPreferencesStayAnObject() {
        val data = BackupData(readerPreferences = BackupReaderPreferences())
        val decoded = ok(BackupCodec.encode(v13Envelope.copy(data = data)))
        assertEquals(BackupReaderPreferences(), decoded.data.readerPreferences)
    }

    @Test
    fun fontsWithoutReaderPreferencesRoundTrip() {
        val data = BackupData(customFonts = fonts)
        val text = BackupCodec.encode(v13Envelope.copy(data = data))
        assertFalse(text.contains("readerPreferences"))
        val decoded = ok(text)
        assertNull(decoded.data.readerPreferences)
        assertEquals(fonts, decoded.data.customFonts)
    }

    @Test
    fun absentNullOrEmptyNewFieldsDecodeAsDefaults() {
        val nulls = ok(handMade(JsonObject(mapOf("readerPreferences" to JsonNull, "customFonts" to JsonNull))))
        assertNull(nulls.data.readerPreferences)
        assertTrue(nulls.data.customFonts.isEmpty())

        val empty = ok(handMade(withReaderPrefs(JsonObject(emptyMap()))))
        assertEquals(BackupReaderPreferences(), empty.data.readerPreferences)
        assertTrue(ok(handMade(withFonts())).data.customFonts.isEmpty())
    }

    @Test
    fun brightnessAcceptsIntegerTextAndOutOfRangeValues() {
        // Range checks belong to PreferencesBackup in :app; the codec only checks that it is a number.
        val prefs = JsonObject(
            mapOf("lightBrightness" to JsonNumber("1"), "darkBrightness" to JsonNumber("7.5")),
        )
        val decoded = ok(handMade(withReaderPrefs(prefs))).data.readerPreferences!!
        assertEquals(1.0, decoded.lightBrightness!!, 0.0)
        assertEquals(7.5, decoded.darkBrightness!!, 0.0)
    }

    @Test
    fun maxSizeFontIsAccepted() {
        val decoded = ok(handMade(withFonts(fontJson(byteSize = BackupJson.number(BackupFormat.FONT_MAX_BYTES)))))
        assertEquals(BackupFormat.FONT_MAX_BYTES, decoded.data.customFonts.single().byteSize)
        assertEquals(15L * 1024 * 1024, BackupFormat.FONT_MAX_BYTES)
        assertEquals(setOf("ttf", "otf"), BackupFormat.FONT_EXTENSIONS)
    }

    // ---- unknown fields ----

    @Test
    fun unknownFieldsInsideNewObjectsAreIgnoredAndHashStillVerifies() {
        val prefs = JsonObject(
            mapOf(
                "fontId" to JsonString("builtin:alice"),
                "pageTurnAnimation" to JsonString("CURL"),
                "nested" to JsonObject(mapOf("x" to JsonArray(listOf(JsonNull)))),
            ),
        )
        val font = JsonObject(fontJson().fields + ("addedAt" to BackupJson.number(1_765_000_000_000L)))
        val data = JsonObject(withReaderPrefs(prefs).fields + withFonts(font).fields)
        val decoded = ok(handMade(data))
        assertEquals(BackupReaderPreferences(fontId = "builtin:alice"), decoded.data.readerPreferences)
        assertEquals(listOf(BackupCustomFont(fontA, "Gentium", "ttf", 1024L)), decoded.data.customFonts)
        // The hash covers data as parsed, unknown fields included.
        assertEquals(Sha256.hex(BackupJson.write(data)), decoded.payloadSha256)
    }

    // ---- malformed ----

    @Test
    fun badFontSha256IsMalformed() {
        val short = malformed(handMade(withFonts(fontJson(sha256 = JsonString("abc")))))
        assertTrue(short.detail, short.detail.contains("data.customFonts[0].sha256"))
        malformed(handMade(withFonts(fontJson(sha256 = JsonString("A".repeat(64))))))
        malformed(handMade(withFonts(fontJson(sha256 = JsonString("g".repeat(64))))))
        malformed(handMade(withFonts(fontJson(sha256 = JsonNull))))
        malformed(handMade(withFonts(fontJson(sha256 = BackupJson.number(1)))))
    }

    @Test
    fun badFontExtIsMalformed() {
        val woff = malformed(handMade(withFonts(fontJson(ext = JsonString("woff")))))
        assertTrue(woff.detail, woff.detail.contains("data.customFonts[0].ext"))
        malformed(handMade(withFonts(fontJson(ext = JsonString("TTF")))))
        malformed(handMade(withFonts(fontJson(ext = JsonString(".ttf")))))
        malformed(handMade(withFonts(fontJson(ext = JsonString("ttc")))))
    }

    @Test
    fun badFontByteSizeIsMalformed() {
        val negative = malformed(handMade(withFonts(fontJson(byteSize = BackupJson.number(-1L)))))
        assertTrue(negative.detail, negative.detail.contains("data.customFonts[0].byteSize"))
        malformed(handMade(withFonts(fontJson(byteSize = BackupJson.number(BackupFormat.FONT_MAX_BYTES + 1)))))
        malformed(handMade(withFonts(fontJson(byteSize = JsonNumber("1.5")))))
        malformed(handMade(withFonts(fontJson(byteSize = JsonString("1024")))))
    }

    @Test
    fun badFontDisplayNameOrEntryShapeIsMalformed() {
        malformed(handMade(withFonts(fontJson(displayName = JsonNull))))
        malformed(handMade(withFonts(fontJson(displayName = BackupJson.number(3)))))
        malformed(handMade(withFonts(JsonString(fontA))))
        malformed(handMade(JsonObject(mapOf("customFonts" to fontJson()))))
    }

    @Test
    fun wrongReaderPreferenceTypesAreMalformed() {
        val auto = malformed(handMade(withReaderPrefs(JsonObject(mapOf("brightnessAuto" to JsonString("true"))))))
        assertTrue(auto.detail, auto.detail.contains("data.readerPreferences.brightnessAuto"))
        malformed(handMade(withReaderPrefs(JsonObject(mapOf("lightBrightness" to JsonString("0.5"))))))
        malformed(handMade(withReaderPrefs(JsonObject(mapOf("darkBrightness" to JsonBool(true))))))
        malformed(handMade(withReaderPrefs(JsonObject(mapOf("fontId" to BackupJson.number(1))))))
        malformed(handMade(withReaderPrefs(JsonObject(mapOf("pageFlipMode" to JsonArray(emptyList()))))))
        malformed(handMade(JsonObject(mapOf("readerPreferences" to JsonString("HORIZONTAL")))))
    }

    // ---- duplicates ----

    @Test
    fun duplicateFontShaCollapsesToTheFirstOnDecode() {
        val first = fontJson(displayName = JsonString("First"), byteSize = BackupJson.number(10L))
        val other = fontJson(sha256 = JsonString(fontB), displayName = JsonString("Other"), ext = JsonString("otf"))
        val dup = fontJson(displayName = JsonString("Second"), ext = JsonString("otf"), byteSize = BackupJson.number(20L))
        val decoded = ok(handMade(withFonts(first, other, dup)))
        assertEquals(
            listOf(BackupCustomFont(fontA, "First", "ttf", 10L), BackupCustomFont(fontB, "Other", "otf", 1024L)),
            decoded.data.customFonts,
        )
    }

    @Test
    fun duplicateFontShaCollapsesToTheFirstOnEncode() {
        val withDup = fonts + BackupCustomFont(sha256 = fontA, displayName = "Copy", ext = "otf", byteSize = 1L)
        val text = BackupCodec.encode(v13Envelope.copy(data = BackupData(customFonts = withDup)))
        assertFalse(text.contains("Copy"))
        assertEquals(BackupCodec.encode(v13Envelope.copy(data = BackupData(customFonts = fonts))), text)
        assertEquals(fonts, ok(text).data.customFonts)
    }

    private companion object {
        /** [v13Envelope] exactly as the v1.3 encoder (commit 005e75f) wrote it. */
        const val V13_ENVELOPE: String =
            """{"appVersion":"1.3.0","data":{"bookShelves":[],"bookmarks":[],"books":[],"preferences":{"autoEco":null,""" +
                """"dailyGoalMinutes":null,"engine":null,"followAudio":true,"fontScale":1.0,"libraryViewMode":null,""" +
                """"lineHeight":null,"pauseScale":null,"readerTheme":"PAPER","saveBatteryByLoweringQuality":null,""" +
                """"speechRate":null,"voices":{}},"pronunciationRules":[],"readingSessions":[{"bookContentHash":null,""" +
                """"bookLanguage":"tr","durationSeconds":60,"localDate":"2026-12-08","mode":"READ",""" +
                """"startedAtEpochMs":1765150100000}],"shelves":[{"createdAtEpochMs":1760000100000,"name":"Şiir",""" +
                """"sortOrder":0}]},"dbSchemaVersion":4,"exportedAt":"2026-12-09T12:57:00Z",""" +
                """"exportedAtEpochMs":1765285020000,"format":"app.dinle.backup","includesEpubs":false,""" +
                """"payloadSha256":"b7b49326f5bfaccbc3a866c955c09b3095d6e8d038355a4082e9c567d39a4824",""" +
                """"schemaVersion":1}"""

        const val V13_PAYLOAD_SHA256: String = "b7b49326f5bfaccbc3a866c955c09b3095d6e8d038355a4082e9c567d39a4824"

        /** payloadSha256 of an empty BackupData under v1.3. */
        const val EMPTY_DATA_SHA256: String = "c28324d8f1853d585756952440abc69dbc2bae4d87d4cdac7f6117c97cf2ba0a"
    }
}
