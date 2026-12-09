package app.dinle.backup

import app.dinle.core.backup.BackupPreferences
import app.dinle.core.model.BookLanguage
import app.dinle.core.tts.EngineKind
import app.dinle.data.AppLanguage
import app.dinle.data.GovernorMode
import app.dinle.data.LibraryViewMode
import app.dinle.data.ReaderTheme
import app.dinle.data.Settings
import org.junit.Assert.assertEquals
import org.junit.Test

class PreferencesBackupTest {
    private val custom = Settings(
        engine = EngineKind.ECO,
        qualityModelIds = mapOf(BookLanguage.EN to "supertonic"),
        ecoModelIds = mapOf(BookLanguage.TR to "piper-tr"),
        qualityVoiceIds = mapOf(BookLanguage.EN to 3),
        ecoVoiceIds = mapOf(BookLanguage.TR to 1),
        speed = 1.25f,
        pauseScale = 1.5f,
        fontScale = 1.1f,
        lineHeight = 1.8f,
        followAudio = false,
        autoEco = false,
        governorMode = GovernorMode.ADAPTIVE,
        readerTheme = ReaderTheme.SEPIA,
        appLanguage = AppLanguage.entries.last(),
        dailyGoalMinutes = 45,
        libraryViewMode = LibraryViewMode.SPINES,
    )

    @Test
    fun settingsToBackup() {
        val p = PreferencesBackup.toBackup(custom)
        assertEquals("SEPIA", p.readerTheme)
        assertEquals(1.1f, p.fontScale!!.toFloat())
        assertEquals(1.8f, p.lineHeight!!.toFloat())
        assertEquals(1.25, p.speechRate!!, 0.0)
        assertEquals(1.5, p.pauseScale!!, 0.0)
        assertEquals(false, p.followAudio)
        assertEquals(false, p.autoEco)
        assertEquals(true, p.saveBatteryByLoweringQuality)
        assertEquals(45, p.dailyGoalMinutes)
        assertEquals("SPINES", p.libraryViewMode)
        assertEquals("ECO", p.engine)
        assertEquals(mapOf("QUALITY" to mapOf("en" to 3), "ECO" to mapOf("tr" to 1)), p.voices)
    }

    @Test
    fun roundTripRestoresEverythingButDeviceFields() {
        val restored = PreferencesBackup.applyPreferences(Settings(), PreferencesBackup.toBackup(custom))
        // Model ids and the app language never travel.
        assertEquals(custom.copy(qualityModelIds = emptyMap(), ecoModelIds = emptyMap(), appLanguage = Settings().appLanguage), restored)
    }

    @Test
    fun nullFieldsLeaveSettingsAlone() {
        assertEquals(custom, PreferencesBackup.applyPreferences(custom, BackupPreferences()))
    }

    @Test
    fun unknownEnumNamesAreIgnored() {
        val p = BackupPreferences(readerTheme = "NEON", libraryViewMode = "SHELVES", engine = "TURBO", fontScale = 1.3)
        val restored = PreferencesBackup.applyPreferences(custom, p)
        assertEquals(custom.copy(fontScale = 1.3f), restored)
    }

    @Test
    fun outOfRangeNumbersAreIgnoredAndGoalIsClamped() {
        val p = BackupPreferences(
            fontScale = 9.0, lineHeight = 0.2, speechRate = Double.NaN, pauseScale = -1.0, dailyGoalMinutes = 10_000,
        )
        val restored = PreferencesBackup.applyPreferences(custom, p)
        assertEquals(custom.copy(dailyGoalMinutes = 180), restored)
        assertEquals(5, PreferencesBackup.applyPreferences(custom, BackupPreferences(dailyGoalMinutes = 0)).dailyGoalMinutes)
    }

    @Test
    fun saveBatteryMapsToGovernorMode() {
        assertEquals(
            GovernorMode.PREFER_QUALITY,
            PreferencesBackup.applyPreferences(custom, BackupPreferences(saveBatteryByLoweringQuality = false)).governorMode,
        )
    }

    @Test
    fun voicesMergePerKindAndKnownLanguageOnly() {
        val p = BackupPreferences(voices = mapOf("QUALITY" to mapOf("tr" to 2, "de" to 5), "ECO" to mapOf("tr" to -1), "TURBO" to mapOf("en" to 9)))
        val restored = PreferencesBackup.applyPreferences(custom, p)
        assertEquals(mapOf(BookLanguage.EN to 3, BookLanguage.TR to 2), restored.qualityVoiceIds)
        assertEquals(mapOf(BookLanguage.TR to 1), restored.ecoVoiceIds)
    }
}
