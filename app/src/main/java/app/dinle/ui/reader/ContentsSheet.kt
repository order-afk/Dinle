package app.dinle.ui.reader

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.dinle.R
import app.dinle.core.model.Book
import app.dinle.data.db.BookmarkEntity
import app.dinle.ui.common.DinleSheet
import app.dinle.ui.theme.TABULAR_NUMS
import kotlin.math.max

private const val TAB_CHAPTERS = 0
private const val TAB_BOOKMARKS = 1

/**
 * Spec §10.6: every chapter, the current one marked, the one being read aloud with a wave. v1.2 adds a second tab
 * with this book's bookmarks and quotes, in reading order.
 */
@Composable
fun ContentsSheet(
    book: Book,
    current: Int,
    listen: ListenState,
    bookmarks: List<BookmarkEntity>,
    onPick: (Int) -> Unit,
    onOpenBookmark: (BookmarkEntity) -> Unit,
    onDeleteBookmark: (BookmarkEntity) -> Unit,
    onDismiss: () -> Unit,
) {
    DinleSheet(title = stringResource(R.string.reader_contents), onDismiss = onDismiss, scrollable = false) {
        var tab by rememberSaveable { mutableIntStateOf(TAB_CHAPTERS) }
        val tabs = listOf(R.string.contents_tab_chapters, R.string.contents_tab_bookmarks)
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 8.dp)) {
            tabs.forEachIndexed { i, label ->
                SegmentedButton(
                    selected = tab == i,
                    onClick = { tab = i },
                    shape = SegmentedButtonDefaults.itemShape(i, tabs.size),
                    label = { Text(stringResource(label)) },
                )
            }
        }
        when (tab) {
            TAB_BOOKMARKS -> BookmarkList(book, bookmarks, onOpenBookmark, onDeleteBookmark)
            else -> ChapterList(book, current, listen, onPick)
        }
    }
}

@Composable
private fun ChapterList(book: Book, current: Int, listen: ListenState, onPick: (Int) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val currentLabel = stringResource(R.string.contents_current)
    LazyColumn(state = rememberLazyListState(initialFirstVisibleItemIndex = max(0, current - 2))) {
        itemsIndexed(book.chapters) { i, ch ->
            val isCurrent = i == current
            ListItem(
                leadingContent = {
                    Text(
                        "${i + 1}",
                        style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = TABULAR_NUMS),
                        color = colors.onSurfaceVariant,
                        modifier = Modifier.width(32.dp),
                    )
                },
                headlineContent = {
                    Text(
                        ch.title.ifBlank { stringResource(R.string.chapter_number, i + 1) },
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = if (isCurrent) FontWeight.Medium else null,
                        color = if (isCurrent) colors.primary else colors.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                trailingContent = if (listen.engaged && listen.current?.chapterIndex == i) {
                    {
                        Icon(
                            painterResource(R.drawable.ic_graphic_eq),
                            contentDescription = stringResource(R.string.contents_playing),
                            tint = colors.primary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                } else {
                    null
                },
                colors = ListItemDefaults.colors(containerColor = colors.surfaceContainerLow),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onPick(i) }
                    .semantics { if (isCurrent) stateDescription = currentLabel },
            )
        }
    }
}

@Composable
private fun BookmarkList(
    book: Book,
    bookmarks: List<BookmarkEntity>,
    onOpen: (BookmarkEntity) -> Unit,
    onDelete: (BookmarkEntity) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    if (bookmarks.isEmpty()) {
        Text(
            stringResource(R.string.contents_bookmarks_empty),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurfaceVariant,
            modifier = Modifier.padding(vertical = 24.dp),
        )
        return
    }
    val quoteLabel = stringResource(R.string.bookmark_kind_quote)
    val bookmarkLabel = stringResource(R.string.bookmark_kind_bookmark)
    val noteLabel = stringResource(R.string.bookmark_note)
    val deleteLabel = stringResource(R.string.action_delete)
    LazyColumn {
        items(bookmarks, key = { it.id }) { item ->
            // The book's live title wins; the snapshot covers a chapter list that changed since saving.
            val chapter = book.chapters.getOrNull(item.chapterIndex)?.title?.takeIf { it.isNotBlank() }
                ?: item.chapterTitleSnapshot?.takeIf { it.isNotBlank() }
                ?: stringResource(R.string.chapter_number, item.chapterIndex + 1)
            val kind = if (item.isQuote) quoteLabel else bookmarkLabel
            // A plain row: the deprecated ListItem overload is kept only for the unchanged chapter list.
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .clickable { onOpen(item) }
                    .padding(start = 16.dp, top = 12.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Labelled with the kind; the clickable row merges it with the sentence ("Quote, <sentence>, …").
                Icon(
                    painterResource(if (item.isQuote) R.drawable.ic_format_quote else R.drawable.ic_bookmark_filled),
                    contentDescription = kind,
                    tint = colors.primary,
                )
                Column(Modifier.weight(1f).padding(start = 16.dp)) {
                    Text(
                        item.sentenceText,
                        style = MaterialTheme.typography.bodyLarge,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(chapter, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                    val note = item.note
                    if (!note.isNullOrBlank()) {
                        Text(
                            noteLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.primary,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                        Text(
                            note,
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                IconButton(onClick = { onDelete(item) }) {
                    Icon(painterResource(R.drawable.ic_delete), contentDescription = deleteLabel, tint = colors.onSurfaceVariant)
                }
            }
        }
    }
}
