package app.dinle.data.repository

import app.dinle.data.db.PronunciationRuleDao
import app.dinle.data.db.PronunciationRuleEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * An in-memory pronunciation_rules table. [insertMissingGlobal] is the interface's own body (Room wraps it in a
 * transaction), so tests exercise the real dedup; [writes] records every write, to show that nothing existing changed.
 */
internal class FakePronunciationRuleDao(initial: List<PronunciationRuleEntity> = emptyList()) : PronunciationRuleDao {
    private var nextId: Long = 1
    val rows = MutableStateFlow(initial.map { it.copy(id = nextId++) })
    val writes = ArrayList<String>()

    override fun observeAll(): Flow<List<PronunciationRuleEntity>> = rows
    override suspend fun all(): List<PronunciationRuleEntity> = rows.value

    override suspend fun insert(rule: PronunciationRuleEntity): Long {
        writes += "insert"
        val id = nextId++
        rows.value = rows.value + rule.copy(id = id)
        return id
    }

    override suspend fun update(rule: PronunciationRuleEntity) {
        writes += "update"
        rows.value = rows.value.map { if (it.id == rule.id) rule else it }
    }

    override suspend fun setEnabled(id: Long, enabled: Boolean) {
        writes += "setEnabled"
        rows.value = rows.value.map { if (it.id == id) it.copy(enabled = enabled) else it }
    }

    override suspend fun delete(id: Long) {
        writes += "delete"
        rows.value = rows.value.filterNot { it.id == id }
    }

    override suspend fun globalRules(language: String): List<PronunciationRuleEntity> =
        rows.value.filter { it.bookId == null && it.language == language }

    override suspend fun insertAll(rules: List<PronunciationRuleEntity>): List<Long> {
        writes += "insertAll(${rules.size})"
        val added = rules.map { it.copy(id = nextId++) }
        rows.value = rows.value + added
        return added.map { it.id }
    }
}
