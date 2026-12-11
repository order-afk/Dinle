package app.dinle.core.backup

import app.dinle.core.model.BookLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** v1.5 `bookCasts` (spec v1.5.0 §3.4): codec round trip, hash stability, validation and the merge-first rules. */
class BackupCastTest {
    private val hashA: String = "a".repeat(64)
    private val hashB: String = "0123456789abcdef".repeat(4)

    private val hamletCast = BackupBookCast(
        contentHash = hashA,
        voiceCastMode = "MULTI_VOICE",
        skipDramaSpeakerCues = true,
        characters = listOf(
            BackupCastCharacter("", "NARRATOR", 6, emptyList()),
            BackupCastCharacter("Hamlet", "CHARACTER", 9, listOf("Prince Hamlet")),
            BackupCastCharacter("Ophelia", "CHARACTER", 1, emptyList()),
        ),
    )
    private val turkishCast = BackupBookCast(hashB, "SINGLE_VOICE", null, listOf(BackupCastCharacter("İsmail Bey", "CHARACTER", 8, emptyList())))

    private fun envelope(data: BackupData) = BackupEnvelope(
        appVersion = "1.5.0",
        exportedAt = "2026-12-11T10:00:00Z",
        exportedAtEpochMs = 1_765_447_200_000L,
        includesEpubs = false,
        data = data,
    )

    private fun ok(text: String): BackupEnvelope {
        val result = BackupCodec.decode(text)
        assertTrue("expected Ok, got $result", result is BackupDecodeResult.Ok)
        return (result as BackupDecodeResult.Ok).envelope
    }

    private fun handMade(data: JsonObject): String = BackupJson.write(
        JsonObject(
            mapOf(
                "format" to JsonString(BackupFormat.FORMAT),
                "schemaVersion" to BackupJson.number(1),
                "appVersion" to JsonString("1.5.0"),
                "dbSchemaVersion" to BackupJson.number(5),
                "exportedAt" to JsonString("2026-12-11T10:00:00Z"),
                "exportedAtEpochMs" to BackupJson.number(1L),
                "includesEpubs" to JsonBool(false),
                "payloadSha256" to JsonString(Sha256.hex(BackupJson.write(data))),
                "data" to data,
            ),
        ),
    )

    private fun castJson(vararg pairs: Pair<String, JsonValue>): JsonObject {
        val base = linkedMapOf<String, JsonValue>(
            "contentHash" to JsonString(hashA),
            "voiceCastMode" to JsonString("MULTI_VOICE"),
            "skipDramaSpeakerCues" to JsonNull,
            "characters" to JsonArray(emptyList()),
        )
        pairs.forEach { (k, v) -> base[k] = v }
        return JsonObject(mapOf("bookCasts" to JsonArray(listOf(JsonObject(base)))))
    }

    private fun character(role: String = "CHARACTER", voice: Long = 3, name: String = "Anne"): JsonObject = JsonObject(
        mapOf(
            "canonicalName" to JsonString(name),
            "role" to JsonString(role),
            "assignedVoiceId" to BackupJson.number(voice),
            "mergedAliases" to JsonArray(emptyList()),
        ),
    )

    private fun rejected(text: String): Boolean = BackupCodec.decode(text).let {
        it is BackupDecodeResult.Rejected && it.reason == BackupRejection.MALFORMED
    }

    @Test
    fun theSchemaVersionOfTheDatabaseIsFive() {
        assertEquals(5, BackupFormat.DB_SCHEMA_VERSION)
        assertEquals(1, BackupFormat.SCHEMA_VERSION)
    }

    @Test
    fun castsRoundTripExactly() {
        val env = envelope(BackupData(bookCasts = listOf(hamletCast, turkishCast)))
        val text = BackupCodec.encode(env)
        val decoded = ok(text)
        assertEquals(listOf(hamletCast, turkishCast), decoded.data.bookCasts)
        assertEquals(text, BackupCodec.encode(decoded))
    }

    @Test
    fun noCastsKeepsTheOlderPayloadBytesAndHash() {
        val data = BackupData(shelves = listOf(BackupShelf("Şiir", 0, 1L)))
        assertEquals(BackupCodec.payloadSha256(data), BackupCodec.payloadSha256(data.copy(bookCasts = emptyList())))
        assertFalse(BackupJson.write(BackupCodec.dataToJson(data)).contains("bookCasts"))
    }

    @Test
    fun aFileWithoutCastsDecodesWithNone() {
        assertTrue(ok(handMade(JsonObject(emptyMap()))).data.bookCasts.isEmpty())
    }

    @Test
    fun exactJsonShapeOfACast() {
        val json = BackupCodec.dataToJson(BackupData(bookCasts = listOf(turkishCast)))
        assertEquals(
            """[{"characters":[{"assignedVoiceId":8,"canonicalName":"İsmail Bey","mergedAliases":[],"role":"CHARACTER"}],""" +
                """"contentHash":"$hashB","skipDramaSpeakerCues":null,"voiceCastMode":"SINGLE_VOICE"}]""",
            BackupJson.write(json.fields.getValue("bookCasts")),
        )
    }

    @Test
    fun oneCastPerBookTheFirstWins() {
        val second = hamletCast.copy(voiceCastMode = "SINGLE_VOICE")
        val text = BackupCodec.encode(envelope(BackupData(bookCasts = listOf(hamletCast, second))))
        assertEquals(listOf(hamletCast), ok(text).data.bookCasts)
    }

    @Test
    fun badCastValuesAreMalformed() {
        assertTrue(rejected(handMade(castJson("contentHash" to JsonString("abc")))))
        assertTrue(rejected(handMade(castJson("voiceCastMode" to JsonString("CHORUS")))))
        assertTrue(rejected(handMade(castJson("skipDramaSpeakerCues" to JsonString("yes")))))
        assertTrue(rejected(handMade(castJson("characters" to JsonArray(listOf(character(voice = 10)))))))
        assertTrue(rejected(handMade(castJson("characters" to JsonArray(listOf(character(role = "VILLAIN")))))))
        assertTrue(rejected(handMade(castJson("characters" to JsonArray(listOf(character(name = " ")))))))
    }

    @Test
    fun unknownFieldsInACastAreIgnored() {
        val decoded = ok(handMade(castJson("future" to JsonString("x"), "characters" to JsonArray(listOf(character())))))
        assertEquals(listOf(BackupCastCharacter("Anne", "CHARACTER", 3, emptyList())), decoded.data.bookCasts.single().characters)
    }

    // ---- merge plan ----

    private fun book(hash: String) = BackupBook(
        contentHash = hash, title = "T", author = null, language = "en", textVersion = 1, shelfStatus = "UNREAD",
        finishedAtEpochMs = null, addedAtEpochMs = 1L, estimatedChars = 0L, chapterIndex = null, charOffset = null,
        positionSource = null, progressFraction = 0.0, updatedAtEpochMs = 1L, chapters = emptyList(),
    )

    @Test
    fun thePlanPassesOnlyCastsOfBooksThatWillExist() {
        val local = LocalSnapshot(listOf(book(hashA)), emptyList(), emptyList(), emptyList(), emptyList(), emptyList())
        val orphan = hamletCast.copy(contentHash = "f".repeat(64))
        val plan = BackupMerge.plan(local, BackupData(books = listOf(book(hashB)), bookCasts = listOf(hamletCast, turkishCast, orphan)))
        assertEquals(listOf(hamletCast, turkishCast), plan.bookCasts)
    }

    // ---- merge-first ----

    private val emptyLocal = LocalBookCast("INHERIT", null, emptyList(), hasNarratorLock = false)

    @Test
    fun incomingSettingsFillLocalDefaultsOnly() {
        val restore = BackupCastMerge.merge(emptyLocal, hamletCast, BookLanguage.EN)
        assertEquals("MULTI_VOICE", restore.voiceCastMode)
        assertEquals(true, restore.skipDramaSpeakerCues)
        val chosen = LocalBookCast("SINGLE_VOICE", false, emptyList(), hasNarratorLock = false)
        val kept = BackupCastMerge.merge(chosen, hamletCast, BookLanguage.EN)
        assertEquals(null, kept.voiceCastMode)
        assertEquals(null, kept.skipDramaSpeakerCues)
    }

    @Test
    fun incomingInheritChangesNothing() {
        val restore = BackupCastMerge.merge(emptyLocal, hamletCast.copy(voiceCastMode = "INHERIT", skipDramaSpeakerCues = null, characters = emptyList()), BookLanguage.EN)
        assertTrue(restore.isEmpty)
    }

    @Test
    fun aLocalLockWinsOverAnIncomingOneWithTheSameName() {
        val local = LocalBookCast("INHERIT", null, listOf("HAMLET"), hasNarratorLock = true)
        val restore = BackupCastMerge.merge(local, hamletCast, BookLanguage.EN)
        assertEquals(listOf("Ophelia"), restore.locksToAdd.map { it.canonicalName })
    }

    @Test
    fun anAliasMatchCountsAsTheSameCharacter() {
        val local = LocalBookCast("INHERIT", null, listOf("Prince Hamlet"), hasNarratorLock = false)
        val restore = BackupCastMerge.merge(local, hamletCast, BookLanguage.EN)
        assertEquals(listOf("NARRATOR", "CHARACTER"), restore.locksToAdd.map { it.role })
        assertEquals("Ophelia", restore.locksToAdd.last().canonicalName)
    }

    @Test
    fun turkishNamesMatchWithTheBookLocale() {
        val local = LocalBookCast("INHERIT", null, listOf("İSMAİL BEY"), hasNarratorLock = false)
        assertTrue(BackupCastMerge.merge(local, turkishCast.copy(voiceCastMode = "INHERIT"), BookLanguage.TR).isEmpty)
    }

    @Test
    fun restoringTheSameCastTwiceAddsNothing() {
        val first = BackupCastMerge.merge(emptyLocal, hamletCast, BookLanguage.EN)
        val applied = LocalBookCast(
            voiceCastMode = first.voiceCastMode ?: emptyLocal.voiceCastMode,
            skipDramaSpeakerCues = first.skipDramaSpeakerCues,
            lockedNames = first.locksToAdd.filter { it.role == "CHARACTER" }.flatMap { it.mergedAliases + it.canonicalName },
            hasNarratorLock = first.locksToAdd.any { it.role == "NARRATOR" },
        )
        assertTrue(BackupCastMerge.merge(applied, hamletCast, BookLanguage.EN).isEmpty)
    }

    @Test
    fun duplicateIncomingLocksAreAddedOnce() {
        val twice = hamletCast.copy(characters = hamletCast.characters + BackupCastCharacter("hamlet", "CHARACTER", 5, emptyList()))
        val restore = BackupCastMerge.merge(emptyLocal, twice, BookLanguage.EN)
        assertEquals(listOf("", "Hamlet", "Ophelia"), restore.locksToAdd.map { it.canonicalName })
    }
}
