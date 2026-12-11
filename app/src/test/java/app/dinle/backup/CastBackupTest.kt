package app.dinle.backup

import app.dinle.backup.BackupFixtures.HASH_A
import app.dinle.backup.BackupFixtures.HASH_B
import app.dinle.backup.BackupFixtures.ID_A
import app.dinle.backup.BackupFixtures.ID_B
import app.dinle.backup.BackupFixtures.book
import app.dinle.backup.BackupFixtures.chapters
import app.dinle.core.backup.BackupBookCast
import app.dinle.core.backup.BackupCastCharacter
import app.dinle.core.backup.BackupCodec
import app.dinle.core.backup.BackupData
import app.dinle.core.backup.BackupDecodeResult
import app.dinle.core.backup.BackupEnvelope
import app.dinle.core.backup.BackupMerge
import app.dinle.data.db.BookCharacterEntity
import app.dinle.data.db.CastRole
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** v1.5.0 spec §3.4 in :app: Room rows → bookCasts on export, and the merge-first restore through a RestoreWriter. */
class CastBackupTest {
    private fun character(
        bookId: String,
        name: String,
        voice: Int,
        locked: Boolean = true,
        role: String = CastRole.CHARACTER,
        aliases: String = "[]",
        id: Long = 0,
    ) = BookCharacterEntity(id, bookId, name, aliases, role, "MALE", "ADULT", voice, 5, locked)

    /** Phone B: book A in multi-voice with Turkish locks and a narrator lock; book B untouched. */
    private val source = RoomRows(
        books = listOf(
            book(HASH_A).copy(voiceCastMode = "MULTI_VOICE", skipDramaSpeakerCues = true, castAnalyzerVersion = 1),
            book(HASH_B),
        ),
        chapters = chapters(ID_A) + chapters(ID_B),
        lockedCharacters = listOf(
            character(ID_A, "İsmail Bey", 8, aliases = "[\"İsmail\"]", id = 1),
            character(ID_A, "", 6, role = CastRole.NARRATOR, id = 2),
            character(ID_A, "Ayşe", 1, id = 3),
        ),
    )

    private fun exported(rows: RoomRows = source): BackupData = BackupSnapshot.toBackupData(rows, null).data

    @Test
    fun onlyBooksWithUserChoicesExportACast() {
        val casts = exported().bookCasts
        assertEquals(listOf(HASH_A), casts.map { it.contentHash })
        val a = casts.single()
        assertEquals("MULTI_VOICE", a.voiceCastMode)
        assertEquals(true, a.skipDramaSpeakerCues)
        assertEquals(
            listOf(
                BackupCastCharacter("İsmail Bey", "CHARACTER", 8, listOf("İsmail")),
                BackupCastCharacter("", "NARRATOR", 6, emptyList()),
                BackupCastCharacter("Ayşe", "CHARACTER", 1, emptyList()),
            ),
            a.characters,
        )
    }

    @Test
    fun aLibraryWithNoCastChoicesExportsTheV14Payload() {
        val plain = source.copy(books = listOf(book(HASH_A), book(HASH_B)), lockedCharacters = emptyList())
        val data = exported(plain)
        assertTrue(data.bookCasts.isEmpty())
        assertEquals(BackupCodec.payloadSha256(data.copy(bookCasts = emptyList())), BackupCodec.payloadSha256(data))
    }

    @Test
    fun theCastSurvivesTheFileRoundTrip() {
        val envelope = BackupEnvelope(appVersion = "1.5.0", exportedAt = "2026-12-11T10:00:00Z", exportedAtEpochMs = 1L, includesEpubs = false, data = exported())
        val decoded = BackupCodec.decode(BackupCodec.encode(envelope)) as BackupDecodeResult.Ok
        assertEquals(exported().bookCasts, decoded.envelope.data.bookCasts)
    }

    private suspend fun restore(writer: FakeRestoreWriter, data: BackupData = exported()): AppliedCounts {
        val plan = BackupMerge.plan(BackupSnapshot.toLocalSnapshot(writer.rows()), data)
        return PlanApplier.apply(plan, writer)
    }

    @Test
    fun aRestoreOntoAFreshPhoneBringsTheChoicesToThePendingBook() = runTest {
        val writer = FakeRestoreWriter()
        val counts = restore(writer)
        assertEquals(1, counts.castsChanged)
        val a = writer.books.single { it.id == ID_A }
        assertEquals("MULTI_VOICE", a.voiceCastMode)
        assertEquals(true, a.skipDramaSpeakerCues)
        assertEquals(0, a.castAnalyzerVersion)
        val locks = writer.characters.filter { it.bookId == ID_A }
        assertEquals(listOf("İsmail Bey", "", "Ayşe"), locks.map { it.canonicalName })
        assertTrue(locks.all { it.isUserLocked && it.utteranceCount == 0 })
        assertEquals(listOf(8, 6, 1), locks.map { it.assignedVoiceId })
        assertEquals("[\"İsmail\"]", locks.first().aliasesJson)
        assertEquals("MALE", locks.first().gender) // "Bey" in the name
        assertEquals("FEMALE", locks.last().gender)
        assertEquals(CastRole.NARRATOR, locks[1].role)
        assertEquals("INHERIT", writer.books.single { it.id == ID_B }.voiceCastMode)
    }

    @Test
    fun restoringTheSameFileTwiceChangesNothingTheSecondTime() = runTest {
        val writer = FakeRestoreWriter()
        restore(writer)
        val after = writer.rows()
        assertEquals(0, restore(writer).castsChanged)
        assertEquals(after, writer.rows())
    }

    @Test
    fun localChoicesWinAndOnlyMissingLocksAreAdded() = runTest {
        val local = RoomRows(
            books = listOf(book(HASH_A).copy(voiceCastMode = "SINGLE_VOICE", skipDramaSpeakerCues = false, castAnalyzerVersion = 1)),
            chapters = chapters(ID_A),
            lockedCharacters = listOf(character(ID_A, "İSMAİL BEY", 3, id = 7)),
        )
        val writer = FakeRestoreWriter(local)
        restore(writer)
        val a = writer.books.single { it.id == ID_A }
        assertEquals("SINGLE_VOICE", a.voiceCastMode)
        assertEquals(false, a.skipDramaSpeakerCues)
        val locks = writer.characters.filter { it.bookId == ID_A }
        assertEquals(3, locks.single { it.canonicalName == "İSMAİL BEY" }.assignedVoiceId) // the local lock wins
        assertEquals(setOf("İSMAİL BEY", "", "Ayşe"), locks.map { it.canonicalName }.toSet())
        assertEquals(0, a.castAnalyzerVersion) // gained locks: analysed again
    }

    @Test
    fun aCastWithNoNewLocksDoesNotForceReanalysis() = runTest {
        val local = RoomRows(books = listOf(book(HASH_A).copy(castAnalyzerVersion = 1)), chapters = chapters(ID_A))
        val writer = FakeRestoreWriter(local)
        val data = BackupData(books = exported().books, bookCasts = listOf(BackupBookCast(HASH_A, "SINGLE_VOICE", null, emptyList())))
        restore(writer, data)
        val a = writer.books.single { it.id == ID_A }
        assertEquals("SINGLE_VOICE", a.voiceCastMode)
        assertEquals(1, a.castAnalyzerVersion)
    }

    @Test
    fun aCastForABookThatIsNotRestoredIsDropped() = runTest {
        val writer = FakeRestoreWriter()
        val stray = BackupBookCast("f".repeat(64), "MULTI_VOICE", null, emptyList())
        assertEquals(0, restore(writer, BackupData(bookCasts = listOf(stray))).castsChanged)
    }
}
