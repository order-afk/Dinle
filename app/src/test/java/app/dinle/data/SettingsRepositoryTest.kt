package app.dinle.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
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

    private fun <T> withRepository(file: File, block: suspend (SettingsRepository) -> T): T = withStore(file) { block(SettingsRepository(it)) }

    private fun <T> withStore(file: File, block: suspend (DataStore<Preferences>) -> T): T = runBlocking {
        val job = SupervisorJob()
        val store = PreferenceDataStoreFactory.create(scope = CoroutineScope(Dispatchers.IO + job)) { file }
        try {
            block(store)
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

    // ---- Governor v2 §2.6 ----

    @Test
    fun governorModeDefaultsToPreferQuality() { // S1: also what an install from before the key reads
        val file = File(tmp.root, "settings.preferences_pb")
        val s = withRepository(file) { it.settings.first() }
        assertEquals(GovernorMode.PREFER_QUALITY, s.governorMode)
    }

    @Test
    fun adaptiveSurvivesANewDataStore() { // S2
        val file = File(tmp.root, "settings.preferences_pb")
        withRepository(file) { repo -> repo.update { it.copy(governorMode = GovernorMode.ADAPTIVE) } }
        val s = withRepository(file) { it.settings.first() }
        assertEquals(GovernorMode.ADAPTIVE, s.governorMode)
    }

    @Test
    fun anUnknownModeFallsBackToTheDefault() { // S3
        val file = File(tmp.root, "settings.preferences_pb")
        withStore(file) { store -> store.edit { it[stringPreferencesKey("governor_mode")] = "TURBO" } }
        val s = withRepository(file) { it.settings.first() }
        assertEquals(GovernorMode.PREFER_QUALITY, s.governorMode)
    }

    // ---- UI polish v1 §12.1: reader theme ----

    @Test
    fun readerThemeRoundTrips() {
        val file = File(tmp.root, "settings.preferences_pb")
        withRepository(file) { repo -> repo.update { it.copy(readerTheme = ReaderTheme.SEPIA) } }
        assertEquals(ReaderTheme.SEPIA, withRepository(file) { it.settings.first() }.readerTheme)
        withRepository(file) { repo -> repo.update { it.copy(readerTheme = ReaderTheme.BLACK) } }
        assertEquals(ReaderTheme.BLACK, withRepository(file) { it.settings.first() }.readerTheme)
    }

    @Test
    fun aMissingReaderThemeIsAuto() {
        val file = File(tmp.root, "settings.preferences_pb")
        assertEquals(ReaderTheme.AUTO, withRepository(file) { it.settings.first() }.readerTheme)
    }

    @Test
    fun anUnknownReaderThemeIsAuto() {
        val file = File(tmp.root, "settings.preferences_pb")
        withStore(file) { store -> store.edit { it[stringPreferencesKey("reader_theme")] = "SPACE" } }
        assertEquals(ReaderTheme.AUTO, withRepository(file) { it.settings.first() }.readerTheme)
    }

    @Test
    fun appLanguageRoundTrips() {
        val file = File(tmp.root, "settings.preferences_pb")
        assertEquals(AppLanguage.SYSTEM, withRepository(file) { it.settings.first() }.appLanguage) // a missing key
        withRepository(file) { repo -> repo.update { it.copy(appLanguage = AppLanguage.TR) } }
        assertEquals(AppLanguage.TR, withRepository(file) { it.settings.first() }.appLanguage)
        withRepository(file) { repo -> repo.update { it.copy(appLanguage = AppLanguage.EN) } }
        assertEquals(AppLanguage.EN, withRepository(file) { it.settings.first() }.appLanguage)
        withRepository(file) { repo -> repo.update { it.copy(appLanguage = AppLanguage.SYSTEM) } }
        assertEquals(AppLanguage.SYSTEM, withRepository(file) { it.settings.first() }.appLanguage)
    }

    @Test
    fun anUnknownAppLanguageIsSystem() {
        val file = File(tmp.root, "settings.preferences_pb")
        withStore(file) { store -> store.edit { it[stringPreferencesKey("app_language")] = "KLINGON" } }
        assertEquals(AppLanguage.SYSTEM, withRepository(file) { it.settings.first() }.appLanguage)
    }

    @Test
    fun dailyGoalIsClampedAndViewModeIsPersisted() {
        val file = File(tmp.root, "settings.preferences_pb")
        assertEquals(20, withRepository(file) { it.settings.first() }.dailyGoalMinutes) // default for old installs
        withRepository(file) { repo -> repo.update { it.copy(dailyGoalMinutes = 1, libraryViewMode = LibraryViewMode.SPINES) } }
        val low = withRepository(file) { it.settings.first() }
        assertEquals(5, low.dailyGoalMinutes)
        assertEquals(LibraryViewMode.SPINES, low.libraryViewMode)
        withRepository(file) { repo -> repo.update { it.copy(dailyGoalMinutes = 999) } }
        assertEquals(180, withRepository(file) { it.settings.first() }.dailyGoalMinutes)
    }
}
