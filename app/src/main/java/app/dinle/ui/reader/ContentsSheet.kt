package app.dinle.ui.reader

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import app.dinle.ui.common.DinleSheet
import app.dinle.ui.theme.TABULAR_NUMS
import kotlin.math.max

/** Spec §10.6: every chapter, the current one marked, the one being read aloud with a wave. */
@Composable
fun ContentsSheet(book: Book, current: Int, listen: ListenState, onPick: (Int) -> Unit, onDismiss: () -> Unit) {
    DinleSheet(title = stringResource(R.string.reader_contents), onDismiss = onDismiss, scrollable = false) {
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
}
