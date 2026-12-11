package app.dinle.core.cast

import app.dinle.core.model.BookLanguage
import org.junit.Assert.assertEquals
import org.junit.Test

class CharacterTraitInferrerTest {
    private fun traits(name: String, language: BookLanguage = BookLanguage.EN, evidence: TraitEvidence = TraitEvidence()) =
        CharacterTraitInferrer.infer(name, language, evidence)

    @Test
    fun englishHonorificsDecideGender() {
        assertEquals(VoiceGender.MALE, traits("Mr. Darcy").gender)
        assertEquals(VoiceGender.FEMALE, traits("Mrs. Bennet").gender)
        assertEquals(VoiceGender.FEMALE, traits("Lady Macbeth").gender)
    }

    @Test
    fun turkishPostNameTitlesDecideGender() {
        assertEquals(VoiceGender.MALE, traits("Ali Bey", BookLanguage.TR).gender)
        assertEquals(VoiceGender.FEMALE, traits("Ayşe Hanım", BookLanguage.TR).gender)
        assertEquals(VoiceGender.MALE, traits("Hasan Paşa", BookLanguage.TR).gender)
    }

    @Test
    fun givenNamesDecideGender() {
        assertEquals(VoiceGender.FEMALE, traits("Elizabeth").gender)
        assertEquals(VoiceGender.MALE, traits("Hamlet").gender)
        assertEquals(VoiceGender.FEMALE, traits("Zeynep", BookLanguage.TR).gender)
        assertEquals(VoiceGender.MALE, traits("Mehmet", BookLanguage.TR).gender)
    }

    @Test
    fun theOtherLanguageListIsAFallback() {
        assertEquals(VoiceGender.FEMALE, traits("Ophelia", BookLanguage.TR).gender)
        assertEquals(VoiceGender.MALE, traits("Mustafa", BookLanguage.EN).gender)
    }

    @Test
    fun turkishDottedCapitalIIsLoweredWithTheBookLocale() {
        assertEquals(VoiceGender.MALE, traits("İSMAİL", BookLanguage.TR).gender)
        assertEquals(VoiceGender.FEMALE, traits("İPEK", BookLanguage.TR).gender)
    }

    @Test
    fun aTitleOutweighsPronounVotes() {
        assertEquals(VoiceGender.FEMALE, traits("Mrs. Smith", evidence = TraitEvidence(maleVotes = 9)).gender)
    }

    @Test
    fun pronounVotesDecideOnlyWithTheRequiredMargin() {
        assertEquals(VoiceGender.MALE, traits("Barnardo", evidence = TraitEvidence(maleVotes = 2)).gender)
        assertEquals(VoiceGender.UNKNOWN, traits("Barnardo", evidence = TraitEvidence(maleVotes = 1)).gender)
        assertEquals(VoiceGender.UNKNOWN, traits("Barnardo", evidence = TraitEvidence(maleVotes = 3, femaleVotes = 2)).gender)
        assertEquals(VoiceGender.FEMALE, traits("Barnardo", evidence = TraitEvidence(maleVotes = 1, femaleVotes = 3)).gender)
    }

    @Test
    fun anUnknownNameWithNoEvidenceIsUnknownAndAdult() {
        assertEquals(CharacterTraits(VoiceGender.UNKNOWN, VoiceAgeTone.ADULT), traits("Zorblax"))
    }

    @Test
    fun ageWordsInTheNameDecideAgeTone() {
        assertEquals(CharacterTraits(VoiceGender.MALE, VoiceAgeTone.MATURE), traits("King Claudius"))
        assertEquals(VoiceAgeTone.MATURE, traits("Ghost").ageTone)
        assertEquals(VoiceAgeTone.YOUNG, traits("Little Nell").ageTone)
        assertEquals(VoiceAgeTone.MATURE, traits("İhtiyar Hasan", BookLanguage.TR).ageTone)
    }

    @Test
    fun anAgeWordIsNotTakenForAGivenName() {
        assertEquals(VoiceGender.UNKNOWN, traits("Old Stoker").gender)
    }

    @Test
    fun ageHintsDecideWhenTheNameSaysNothing() {
        assertEquals(VoiceAgeTone.YOUNG, traits("Pip", evidence = TraitEvidence(youngHints = 2, matureHints = 1)).ageTone)
        assertEquals(VoiceAgeTone.MATURE, traits("Jolyon", evidence = TraitEvidence(matureHints = 1)).ageTone)
        assertEquals(VoiceAgeTone.ADULT, traits("Jolyon", evidence = TraitEvidence(youngHints = 1, matureHints = 1)).ageTone)
    }

    @Test
    fun evidenceAddsUp() {
        assertEquals(TraitEvidence(3, 1, 2, 0), TraitEvidence(maleVotes = 1, youngHints = 2) + TraitEvidence(maleVotes = 2, femaleVotes = 1))
    }
}
