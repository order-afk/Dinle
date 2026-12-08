package app.dinle.ui.library

import androidx.annotation.StringRes
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.dinle.R
import app.dinle.core.model.BookLanguage
import app.dinle.ui.common.BookCover
import app.dinle.ui.common.ConfirmRemoveDialog
import app.dinle.ui.theme.TABULAR_NUMS

/** One book in the grid (spec §10.1.2): cover, title, author, progress and language, and a menu. */
@Composable
fun BookCard(item: LibraryItem, onOpen: () -> Unit, onDelete: () -> Unit, onLanguage: (BookLanguage) -> Unit) {
    val book = item.book
    var menu by remember { mutableStateOf(false) }
    var confirm by rememberSaveable { mutableStateOf(false) }
    val author = book.author.orEmpty().trim()
    val progressLabel = if (item.started) stringResource(R.string.percent_value, item.progressPercent) else stringResource(R.string.library_new)
    val progressPhrase = if (item.started) stringResource(R.string.library_read_percent, item.progressPercent) else stringResource(R.string.library_new)
    val description = if (author.isNotEmpty()) {
        stringResource(R.string.cd_book_with_author, book.title, author, progressPhrase)
    } else {
        stringResource(R.string.cd_book, book.title, progressPhrase)
    }
    val optionsLabel = stringResource(R.string.cd_book_options, book.title)

    Column {
        Column(
            Modifier
                .semantics(mergeDescendants = true) { contentDescription = description }
                .combinedClickable(onClick = onOpen, onLongClick = { menu = true }, onLongClickLabel = optionsLabel),
        ) {
            BookCover(book, Modifier.fillMaxWidth().aspectRatio(2f / 3f))
            Text(
                book.title,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 8.dp),
            )
            if (author.isNotEmpty()) {
                Text(
                    author,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                // Language tags are data ("EN", "TR"), not a case transform of display text.
                "$progressLabel · ${book.language.tag.uppercase()}",
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = TABULAR_NUMS),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Box {
                IconButton(onClick = { menu = true }, modifier = Modifier.size(48.dp)) {
                    Icon(painterResource(R.drawable.ic_more_vert), contentDescription = optionsLabel, modifier = Modifier.size(20.dp))
                }
                BookMenu(
                    expanded = menu,
                    current = book.language,
                    onDismiss = { menu = false },
                    onLanguage = { menu = false; onLanguage(it) },
                    onRemove = { menu = false; confirm = true },
                )
            }
        }
    }

    if (confirm) {
        ConfirmRemoveDialog(
            title = stringResource(R.string.dialog_remove_title, book.title),
            body = stringResource(R.string.library_remove_body),
            onConfirm = { confirm = false; onDelete() },
            onDismiss = { confirm = false },
        )
    }
}

@Composable
private fun BookMenu(
    expanded: Boolean,
    current: BookLanguage,
    onDismiss: () -> Unit,
    onLanguage: (BookLanguage) -> Unit,
    onRemove: () -> Unit,
) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        Text(
            stringResource(R.string.library_book_language),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
        )
        BookLanguage.entries.forEach { language ->
            val selected = language == current
            DropdownMenuItem(
                text = { Text(stringResource(languageName(language))) },
                onClick = { onLanguage(language) },
                leadingIcon = {
                    // The slot stays the same width when empty, so both names line up.
                    Box(Modifier.size(24.dp)) {
                        if (selected) Icon(painterResource(R.drawable.ic_check), contentDescription = null)
                    }
                },
                modifier = Modifier.semantics { this.selected = selected },
            )
        }
        HorizontalDivider()
        DropdownMenuItem(
            text = { Text(stringResource(R.string.library_remove_book)) },
            onClick = onRemove,
            leadingIcon = { Icon(painterResource(R.drawable.ic_delete), contentDescription = null) },
        )
    }
}

/** Endonyms, never `enum.name`. */
@StringRes
fun languageName(language: BookLanguage): Int = when (language) {
    BookLanguage.EN -> R.string.language_en
    BookLanguage.TR -> R.string.language_tr
}
