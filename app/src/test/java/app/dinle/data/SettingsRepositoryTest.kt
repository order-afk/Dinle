package app.dinle.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import app.dinle.core.model.BookLanguage
import app.dinle.core.tts.EngineKind
import app.dinle.playback.ProfileResolver
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** The Quality speaker is stored per language (EN and TR apart) and survives a new DataStore on the same file. */
class SettingsRepositoryTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private fun <T> withRepository(file: File, block: suspend (SettingsRepository) -> T): T = runBlocking {
        val job = SupervisorJob()
        val store = PreferenceDataStoreFactory.create(scope = CoroutineScope(Dispatchers.IO + job)) { file }
        try {
            block(SettingsRepository(store))
        } finally {
            job.cancelAndJoin() // one active DataStore per file: close before the next instance opens it
        }
    }

    @Test
    fun qualitySpeakerIsPersistedPerLanguage() {
        val file = File(tmp.root, "settings.preferences_pb")
        withRepository(file) { repo ->
            repo.update { it.withVoice(EngineKind.QUALITY, BookLanguage.EN, 7) }
            repo.update { it.withVoice(EngineKind.QUALITY, BookLanguage.TR, 3) }
            repo.update { it.withVoice(EngineKind.ECO, BookLanguage.EN, 1) }
        }
        val s = withRepository(file) { it.settings.first() } // a fresh process reading the same file
        assertEquals(7, s.voiceFor(EngineKind.QUALITY, BookLanguage.EN))
        assertEquals(3, s.voiceFor(EngineKind.QUALITY, BookLanguage.TR))
        assertEquals(1, s.voiceFor(EngineKind.ECO, BookLanguage.EN))
        assertEquals(0, s.voiceFor(EngineKind.ECO, BookLanguage.TR)) // never picked
    }

    @Test
    fun changingOneLanguageLeavesTheOtherAlone() {
        val file = File(tmp.root, "settings.preferences_pb")
        val s = withRepository(file) { repo ->
            repo.update { it.withVoice(EngineKind.QUALITY, BookLanguage.EN, 5).withVoice(EngineKind.QUALITY, BookLanguage.TR, 9) }
            repo.update { it.withVoice(EngineKind.QUALITY, BookLanguage.EN, 2) }
            repo.settings.first()
        }
        assertEquals(2, s.voiceFor(EngineKind.QUALITY, BookLanguage.EN))
        assertEquals(9, s.voiceFor(EngineKind.QUALITY, BookLanguage.TR))
    }

    @Test
    fun synthesisParamsCarryThePersistedSpeakerOfTheBooksLanguage() {
        val file = File(tmp.root, "settings.preferences_pb")
        val s = withRepository(file) { repo ->
            repo.update { it.withVoice(EngineKind.QUALITY, BookLanguage.EN, 6).withVoice(EngineKind.QUALITY, BookLanguage.TR, 8) }
            repo.settings.first()
        }
        assertEquals(6, ProfileResolver.params(EngineKind.QUALITY, BookLanguage.EN, s, speed = 1.0f).voiceId)
        assertEquals(8, ProfileResolver.params(EngineKind.QUALITY, BookLanguage.TR, s, speed = 1.0f).voiceId)
        assertEquals(BookLanguage.TR, ProfileResolver.params(EngineKind.QUALITY, BookLanguage.TR, s, speed = 1.0f).language)
        assertEquals(0, ProfileResolver.params(EngineKind.QUALITY, BookLanguage.EN, Settings(), speed = 1.0f).voiceId)
    }
}
