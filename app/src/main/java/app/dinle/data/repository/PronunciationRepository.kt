package app.dinle.data.repository

import app.dinle.core.model.BookId
import app.dinle.core.model.BookLanguage
import app.dinle.core.text.PronunciationReplacer
import app.dinle.core.text.PronunciationRule
import app.dinle.core.text.StarterPack
import app.dinle.data.db.PronunciationRuleDao
import app.dinle.data.db.PronunciationRuleEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.text.Normalizer
import java.util.Locale

/** What the rule editor saves. [id] null = a new rule; [bookId] null = global for [language]. */
data class RuleDraft(
    val id: Long? = null,
    val bookId: BookId?,
    val language: BookLanguage,
    val source: String,
    val replacement: String,
    val caseSensitive: Boolean = false,
    val enabled: Boolean = true,
)

/** v1.4.1 §3.3: what importing a starter pack did. [skippedCount]: pack rules a global rule already covered. */
data class StarterPackImportResult(val addedCount: Int, val skippedCount: Int)

sealed interface RuleSaveResult {
    /** [merged]: an equal rule existed (same scope, language, source and case setting) and was updated instead. */
    data class Saved(val id: Long, val merged: Boolean) : RuleSaveResult
    data object BlankSource : RuleSaveResult
    data object BlankReplacement : RuleSaveResult
}

/**
 * Global and per-book pronunciation rules (v1.2 spec §2.1–§2.2). The table is small, so every rule is kept in memory
 * ([rules]) and the pre-synthesis seam builds a [PronunciationReplacer] from that snapshot: an edit takes effect at
 * the next synthesized sentence without restarting playback.
 */
class PronunciationRepository(
    private val dao: PronunciationRuleDao,
    scope: CoroutineScope,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val lock = Mutex()

    /** Every rule; null until the first read from the database. */
    private val snapshot: StateFlow<List<PronunciationRuleEntity>?> =
        dao.observeAll().stateIn(scope, SharingStarted.Eagerly, null)

    /** Every rule, enabled or not, oldest first. */
    val rules: Flow<List<PronunciationRuleEntity>> = snapshot.filterNotNull()

    /** The rules that apply to [bookId] (global ones for its [language], then its own), enabled or not. */
    fun observeForBook(bookId: BookId, language: BookLanguage): Flow<List<PronunciationRuleEntity>> =
        rules.map { all -> all.filter { appliesTo(it, bookId, language) } }

    @Volatile
    private var cached: Cached? = null

    private class Cached(val source: List<PronunciationRuleEntity>, val bookId: BookId, val language: BookLanguage, val replacer: PronunciationReplacer)

    /**
     * The seam's replacer for [bookId] in [language]: enabled global rules of that language plus the book's own.
     * Suspends only until the table has been read once, so the first sentence of the first play is never missed.
     */
    suspend fun replacerFor(bookId: BookId, language: BookLanguage): PronunciationReplacer {
        val all = snapshot.filterNotNull().first()
        cached?.let { if (it.source === all && it.bookId == bookId && it.language == language) return it.replacer }
        val replacer = PronunciationReplacer(all.filter { it.enabled && appliesTo(it, bookId, language) }.map { it.toRule() }, language)
        cached = Cached(all, bookId, language, replacer)
        return replacer
    }

    /**
     * Inserts or updates. Unique per (scope, language, source, case setting): the source is compared trimmed and NFC,
     * folded with the language's case rules when the rule ignores case. A clash updates the existing rule (and an
     * edited rule that now equals another one is merged into it).
     */
    suspend fun save(draft: RuleDraft): RuleSaveResult = lock.withLock {
        val source = Normalizer.normalize(draft.source.trim(), Normalizer.Form.NFC)
        val replacement = draft.replacement.trim()
        if (source.isEmpty()) return@withLock RuleSaveResult.BlankSource
        if (replacement.isEmpty()) return@withLock RuleSaveResult.BlankReplacement
        val language = draft.language.tag
        val key = sourceKey(source, draft.caseSensitive, draft.language)
        val all = dao.all()
        val twin = all.firstOrNull {
            it.id != draft.id && it.bookId == draft.bookId?.value && it.language == language &&
                it.caseSensitive == draft.caseSensitive &&
                sourceKey(it.sourceText, it.caseSensitive, BookLanguage.fromTag(it.language) ?: draft.language) == key
        }
        val editing = draft.id?.let { id -> all.firstOrNull { it.id == id } }
        when {
            twin != null -> {
                dao.update(twin.copy(sourceText = source, replacementText = replacement, enabled = draft.enabled))
                if (editing != null) dao.delete(editing.id)
                RuleSaveResult.Saved(twin.id, merged = true)
            }
            editing != null -> {
                dao.update(
                    editing.copy(
                        bookId = draft.bookId?.value, language = language, sourceText = source,
                        replacementText = replacement, caseSensitive = draft.caseSensitive, enabled = draft.enabled,
                    ),
                )
                RuleSaveResult.Saved(editing.id, merged = false)
            }
            else -> RuleSaveResult.Saved(
                dao.insert(
                    PronunciationRuleEntity(
                        bookId = draft.bookId?.value, language = language, sourceText = source, replacementText = replacement,
                        caseSensitive = draft.caseSensitive, enabled = draft.enabled, createdAtEpochMs = clock(),
                    ),
                ),
                merged = false,
            )
        }
    }

    /**
     * v1.4.1 §3.3: adds the [pack]'s rules as global rules of its language, skipping every one whose source a global
     * rule of that language already has (compared trimmed, NFC and case-folded, whatever either rule's case setting;
     * a disabled rule counts). Existing rules are never changed; the inserts run in one transaction.
     */
    suspend fun importStarterPack(pack: StarterPack): StarterPackImportResult = lock.withLock {
        val now = clock()
        val candidates = pack.rules.map {
            PronunciationRuleEntity(
                bookId = null, language = pack.language.tag,
                sourceText = Normalizer.normalize(it.source.trim(), Normalizer.Form.NFC), replacementText = it.replacement.trim(),
                caseSensitive = it.caseSensitive, enabled = true, createdAtEpochMs = now,
            )
        }
        val added = dao.insertMissingGlobal(pack.language.tag, candidates) { starterKey(it, pack.language) }
        StarterPackImportResult(addedCount = added, skippedCount = candidates.size - added)
    }

    suspend fun setEnabled(id: Long, enabled: Boolean) = lock.withLock { dao.setEnabled(id, enabled) }

    suspend fun delete(id: Long) = lock.withLock { dao.delete(id) }

    companion object {
        /** Global rules of the book's language, and the book's own rules whatever language they were saved with. */
        fun appliesTo(rule: PronunciationRuleEntity, bookId: BookId, language: BookLanguage): Boolean =
            if (rule.bookId == null) rule.language == language.tag else rule.bookId == bookId.value

        fun PronunciationRuleEntity.toRule(): PronunciationRule =
            PronunciationRule(sourceText, replacementText, caseSensitive, isBookScoped = bookId != null)

        /** How many of the [pack]'s rules no global rule of its language in [rules] covers yet (keys as [importStarterPack]). */
        fun missingCount(pack: StarterPack, rules: List<PronunciationRuleEntity>): Int {
            val present = rules.filter { it.bookId == null && it.language == pack.language.tag }
                .mapTo(HashSet()) { starterKey(it.sourceText, pack.language) }
            return pack.rules.map { starterKey(it.source, pack.language) }.distinct().count { it !in present }
        }

        private fun starterKey(source: String, language: BookLanguage): String = sourceKey(source, caseSensitive = false, language)

        private fun sourceKey(source: String, caseSensitive: Boolean, language: BookLanguage): String {
            val nfc = Normalizer.normalize(source.trim(), Normalizer.Form.NFC)
            return if (caseSensitive) nfc else nfc.lowercase(if (language == BookLanguage.TR) language.locale else Locale.ROOT)
        }
    }
}
