package app.dinle.ui.library

import androidx.annotation.StringRes
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.dinle.R
import app.dinle.core.model.BookLanguage
import app.dinle.ui.common.BookCover
import app.dinle.ui.theme.TABULAR_NUMS

/** One book in the grid (spec §10.1.2): cover, title, author, progress and language; options open a sheet. */
@Composable
fun BookCard(item: LibraryItem, onOpen: () -> Unit, onOptions: () -> Unit) {
    val book = item.book
    val author = book.author.orEmpty().trim()
    val progressLabel = if (item.started) stringResource(R.string.percent_value, item.progressPercent) else stringResource(R.string.library_new)
    val description = bookDescription(item)
    val optionsLabel = stringResource(R.string.cd_book_options, book.title)

    Column {
        Column(
            Modifier
                .semantics(mergeDescendants = true) { contentDescription = description }
                .combinedClickable(
                    onClickLabel = stringResource(R.string.action_open_book),
                    onLongClick = onOptions,
                    onLongClickLabel = optionsLabel,
                    onClick = onOpen,
                ),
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
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                // Language tags are data ("EN", "TR"), not a case transform of display text.
                "$progressLabel · ${book.language.tag.uppercase()}",
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = TABULAR_NUMS),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = onOptions, modifier = Modifier.size(48.dp)) {
                Icon(painterResource(R.drawable.ic_more_vert), contentDescription = optionsLabel, modifier = Modifier.size(20.dp))
            }
        }
    }
}

/** What TalkBack reads for a book, in the grid and on the shelf alike: title, author and how far along it is. */
@Composable
fun bookDescription(item: LibraryItem): String {
    val author = item.book.author.orEmpty().trim()
    val progressPhrase = if (item.started) {
        stringResource(R.string.library_read_percent, item.progressPercent)
    } else {
        stringResource(R.string.library_new)
    }
    return if (author.isNotEmpty()) {
        stringResource(R.string.cd_book_with_author, item.book.title, author, progressPhrase)
    } else {
        stringResource(R.string.cd_book, item.book.title, progressPhrase)
    }
}

/** Endonyms, never `enum.name`. */
@StringRes
fun languageName(language: BookLanguage): Int = when (language) {
    BookLanguage.EN -> R.string.language_en
    BookLanguage.TR -> R.string.language_tr
}
