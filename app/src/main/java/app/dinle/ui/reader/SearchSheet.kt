package app.dinle.ui.reader

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.dinle.R
import app.dinle.core.model.Book
import app.dinle.core.search.BookTextSearcher
import app.dinle.core.search.SearchHit
import app.dinle.ui.common.DinleSheet

/**
 * v1.4 rc2 §13.4: the in-book search sheet. The query and the results live in [search] (the reader's ViewModel), so
 * closing and reopening the sheet shows them again; only the field's cursor is the sheet's own.
 */
@Composable
fun SearchSheet(search: BookSearch, book: Book, onOpen: (SearchHit) -> Unit, onDismiss: () -> Unit) {
    val state by search.state.collectAsStateWithLifecycle()
    DinleSheet(title = stringResource(R.string.reader_search), onDismiss = onDismiss, scrollable = false) {
        SearchField(
            initial = state.query,
            onQuery = search::setQuery,
            onClear = search::clear,
            modifier = Modifier.padding(top = 16.dp),
        )
        SearchStatus(state, Modifier.padding(vertical = 12.dp))
        val shaping = rememberReaderTextShaping(book.language)
        val titleStyle = shaping.applyTo(MaterialTheme.typography.labelMedium)
        val snippetStyle = shaping.applyTo(MaterialTheme.typography.bodyMedium)
        val highlight = SpanStyle(color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Medium)
        // Weighted, so the sheet takes the full height even before there are results (no jump on the first hit).
        LazyColumn(Modifier.fillMaxWidth().weight(1f)) {
            items(state.hits, key = { "${it.chapterIndex}:${it.charOffset}" }) { hit ->
                ResultRow(hit, ReadableChapters.displayNumber(book.chapters, hit.chapterIndex), titleStyle, snippetStyle, highlight, onClick = { onOpen(hit) })
            }
        }
    }
}

/**
 * The field keeps its own [TextFieldValue] (text plus cursor) and reports every edit to [onQuery]. Driving it from the
 * StateFlow instead would round-trip each key through a later frame, which IMEs answer with lost or doubled chars.
 * [initial] seeds it on (re)open, cursor at the end, so a reopened sheet continues the previous query.
 */
@Composable
private fun SearchField(
    initial: String,
    onQuery: (String) -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var field by rememberSaveable(stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(initial, TextRange(initial.length)))
    }
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    OutlinedTextField(
        value = field,
        onValueChange = { value ->
            val changed = value.text != field.text
            field = value
            if (changed) onQuery(value.text)
        },
        singleLine = true,
        placeholder = { Text(stringResource(R.string.search_field_hint)) },
        leadingIcon = { Icon(painterResource(R.drawable.ic_search), contentDescription = null) },
        trailingIcon = if (field.text.isEmpty()) {
            null
        } else {
            {
                IconButton(onClick = { field = TextFieldValue(""); onClear() }) {
                    Icon(
                        painterResource(R.drawable.ic_close),
                        contentDescription = stringResource(R.string.search_clear),
                    )
                }
            }
        },
        // Results are already live; the IME's search key only gets the keyboard out of the way of the list.
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
        modifier = modifier.fillMaxWidth().focusRequester(focus),
    )
    // Inside the sheet's own composition, so the field is attached when focus is asked for (as ShelfManagerSheet).
    LaunchedEffect(Unit) {
        focus.requestFocus()
        keyboard?.show()
    }
}

/** One line under the field: the counter, or why there is none. Polite live region, so TalkBack hears the outcome. */
@Composable
private fun SearchStatus(state: BookSearchState, modifier: Modifier = Modifier) {
    val text = when {
        state.query.isBlank() -> null
        state.tooShort -> stringResource(R.string.search_too_short)
        state.searching -> stringResource(R.string.search_searching)
        state.hits.isEmpty() -> stringResource(R.string.search_empty)
        state.capped -> stringResource(R.string.search_results_capped, BookTextSearcher.MAX_HITS)
        else -> pluralStringResource(R.plurals.search_results, state.hits.size, state.hits.size)
    } ?: return
    Row(
        modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (state.searching && !state.tooShort) {
            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
        }
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ResultRow(
    hit: SearchHit,
    /** The chapter's displayed number (over chapters with text), for a hit in a chapter without a title. */
    number: Int,
    titleStyle: TextStyle,
    snippetStyle: TextStyle,
    highlight: SpanStyle,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    // clickable merges the title and the snippet into one TalkBack node ("Chapter 3, … snippet …").
    Column(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
    ) {
        Text(
            hit.chapterTitle.ifBlank { stringResource(R.string.chapter_number, number) },
            style = titleStyle,
            color = colors.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            remember(hit, highlight) { highlightedSnippet(hit, highlight) },
            style = snippetStyle,
            color = colors.onSurface,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 2.dp),
        )
    }
}
