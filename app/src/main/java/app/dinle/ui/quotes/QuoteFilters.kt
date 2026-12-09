package app.dinle.ui.quotes

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.dinle.R

private val KIND_CHIPS = listOf(
    QuoteKindFilter.ALL to R.string.quotes_filter_all,
    QuoteKindFilter.QUOTES to R.string.quotes_filter_quotes,
    QuoteKindFilter.BOOKMARKS to R.string.quotes_filter_bookmarks,
)

@Composable
fun QuoteSearchField(query: String, onQuery: (String) -> Unit, margin: Dp, modifier: Modifier = Modifier) {
    OutlinedTextField(
        value = query,
        onValueChange = onQuery,
        singleLine = true,
        placeholder = { Text(stringResource(R.string.quotes_search_hint)) },
        leadingIcon = { Icon(painterResource(R.drawable.ic_search), contentDescription = null) },
        trailingIcon = if (query.isEmpty()) {
            null
        } else {
            {
                IconButton(onClick = { onQuery("") }) {
                    Icon(painterResource(R.drawable.ic_close), contentDescription = stringResource(R.string.quotes_search_clear))
                }
            }
        },
        modifier = modifier.fillMaxWidth().padding(horizontal = margin),
    )
}

/** Kind chips, then (when there is more than one book to choose from) a scrolling row of book chips. */
@Composable
fun QuoteFilterChips(
    kind: QuoteKindFilter,
    books: List<QuoteBookChip>,
    selectedBook: String?,
    onKind: (QuoteKindFilter) -> Unit,
    onBook: (String?) -> Unit,
    margin: Dp,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth()) {
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = margin),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            items(KIND_CHIPS, key = { "kind-${it.first.name}" }) { (option, label) ->
                FilterChip(
                    selected = kind == option,
                    onClick = { onKind(option) },
                    label = { ChipLabel(stringResource(label)) },
                )
            }
        }
        if (books.size > 1) {
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = margin),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                item(key = "all-books") {
                    FilterChip(
                        selected = selectedBook == null,
                        onClick = { onBook(null) },
                        label = { ChipLabel(stringResource(R.string.quotes_filter_all_books)) },
                    )
                }
                items(books, key = { "book-${it.key}" }) { chip ->
                    val selected = selectedBook == chip.key
                    FilterChip(
                        selected = selected,
                        // Tapping the chosen book again goes back to every book.
                        onClick = { onBook(if (selected) null else chip.key) },
                        label = {
                            ChipLabel(if (chip.removed) stringResource(R.string.quotes_removed_book, chip.title) else chip.title)
                        },
                    )
                }
            }
        }
    }
}

@Composable
fun QuoteNoResults(modifier: Modifier = Modifier) {
    Text(
        stringResource(R.string.quotes_no_results),
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = modifier.fillMaxWidth().padding(top = 32.dp),
    )
}

/** Book titles are user data of any length: cap the chip and ellipsize. */
@Composable
private fun ChipLabel(text: String) {
    Text(text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 200.dp))
}
