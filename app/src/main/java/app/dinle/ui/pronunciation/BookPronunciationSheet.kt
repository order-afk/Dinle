package app.dinle.ui.pronunciation

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.dinle.AppContainer
import app.dinle.R
import app.dinle.core.model.Book
import app.dinle.data.db.PronunciationRuleEntity
import app.dinle.ui.common.DinleSheet
import app.dinle.ui.theme.CardShape

/** From the reader: this book's rules and the same editor, scoped to [book]. [sampleText] is the sentence the reader long-pressed (pre-fills the live preview), or null. */
@Composable
fun BookPronunciationSheet(container: AppContainer, book: Book, sampleText: String?, onDismiss: () -> Unit) {
    val vm: BookPronunciationViewModel = viewModel(
        key = "pronunciation-" + book.id.value,
        factory = viewModelFactory {
            initializer {
                BookPronunciationViewModel(container.pronunciationRepository, container.speechPreview, book.id, book.language)
            }
        },
    )
    val rules by vm.state.collectAsStateWithLifecycle()
    val allRules by vm.allRules.collectAsStateWithLifecycle()
    val notice by vm.notice.collectAsStateWithLifecycle()
    var editorOpen by rememberSaveable { mutableStateOf(false) }
    var editingId by rememberSaveable { mutableStateOf<Long?>(null) }

    val openEditor = { id: Long? ->
        notice?.let(vm::noticeShown)
        editingId = id
        editorOpen = true
    }
    val close = {
        editorOpen = false
        editingId = null
    }
    val title = when {
        !editorOpen -> R.string.pron_book_sheet_title
        editingId == null -> R.string.pron_add_title
        else -> R.string.pron_edit_title
    }

    // The view model outlives the sheet (it belongs to the reader), so a stale "saved" line must not greet the next open.
    val dismiss = {
        notice?.let(vm::noticeShown)
        onDismiss()
    }

    DinleSheet(title = stringResource(title), onDismiss = dismiss) {
        if (editorOpen) {
            val editing = editingId?.let { id -> allRules.firstOrNull { it.id == id } }
            val draft = rememberSaveable(editingId, saver = RuleDraftState.Saver) {
                RuleDraftState.create(editing, RuleScope(book.id, book.language), sampleText)
            }
            RuleEditor(
                draft = draft,
                picker = ScopePicker.ForBook(book),
                vm = vm,
                rules = allRules,
                onSaved = close,
                onCancel = close,
            )
        } else {
            notice?.let { shown ->
                Text(
                    shown.text.resolve(LocalResources.current),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
            OutlinedButton(onClick = { openEditor(null) }, modifier = Modifier.padding(top = 16.dp)) {
                Icon(painterResource(R.drawable.ic_add), contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.pron_add))
            }
            if (rules.isEmpty()) {
                EmptyText(stringResource(R.string.pron_empty_books))
            } else {
                RuleCard(
                    rules,
                    row = { rule ->
                        RuleRow(
                            rule,
                            showScope = true,
                            onEdit = { openEditor(rule.id) },
                            onToggle = { vm.setEnabled(rule.id, it) },
                            onDelete = { vm.delete(rule.id) },
                        )
                    },
                )
            }
        }
    }
}

/**
 * The sheet is already surfaceContainerLow (the SettingsGroup tone), so its card sits one step up to stay visible.
 */
@Composable
private fun RuleCard(rules: List<PronunciationRuleEntity>, row: @Composable (PronunciationRuleEntity) -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = CardShape,
        modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
    ) {
        Column {
            rules.forEachIndexed { i, rule ->
                if (i > 0) {
                    HorizontalDivider(
                        thickness = 1.dp,
                        color = MaterialTheme.colorScheme.outlineVariant,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                }
                row(rule)
            }
        }
    }
}
