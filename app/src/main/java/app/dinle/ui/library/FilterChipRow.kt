package app.dinle.ui.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.dinle.R
import app.dinle.data.repository.Shelf
import app.dinle.domain.library.ShelfQuery
import app.dinle.domain.library.StatusFilter
import app.dinle.ui.common.screenMargin

private val STATUS_CHIPS = listOf(
    StatusFilter.READING to R.string.status_reading,
    StatusFilter.UNREAD to R.string.status_unread,
    StatusFilter.FINISHED to R.string.status_finished,
)

/**
 * Status chips (single choice), then one chip per custom shelf (one at a time), then shortcuts to make and manage
 * shelves. "All" clears both, so it is the one way back to the whole library.
 */
@Composable
fun FilterChipRow(
    query: ShelfQuery,
    shelves: List<Shelf>,
    onAll: () -> Unit,
    onStatus: (StatusFilter) -> Unit,
    onShelf: (Long) -> Unit,
    onNewShelf: () -> Unit,
    onManageShelves: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val margin = screenMargin()
    LazyRow(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = margin),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        item(key = "all") {
            FilterChip(
                selected = query.status == StatusFilter.ALL && query.shelfId == null,
                onClick = onAll,
                label = { ChipLabel(stringResource(R.string.filter_all)) },
            )
        }
        items(STATUS_CHIPS, key = { "status-${it.first.name}" }) { (status, label) ->
            val selected = query.status == status
            FilterChip(
                selected = selected,
                // Tapping the chosen status again goes back to every status.
                onClick = { onStatus(if (selected) StatusFilter.ALL else status) },
                label = { ChipLabel(stringResource(label)) },
            )
        }
        items(shelves, key = { "shelf-${it.id}" }) { shelf ->
            FilterChip(
                selected = query.shelfId == shelf.id,
                onClick = { onShelf(shelf.id) },
                label = { ChipLabel(shelf.name) },
            )
        }
        item(key = "new-shelf") {
            AssistChip(
                onClick = onNewShelf,
                label = { ChipLabel(stringResource(R.string.library_new_shelf)) },
                leadingIcon = {
                    Icon(painterResource(R.drawable.ic_add), contentDescription = null, modifier = Modifier.size(AssistChipDefaults.IconSize))
                },
            )
        }
        if (shelves.isNotEmpty()) {
            item(key = "manage-shelves") {
                AssistChip(
                    onClick = onManageShelves,
                    label = { ChipLabel(stringResource(R.string.library_manage_shelves)) },
                    leadingIcon = {
                        Icon(painterResource(R.drawable.ic_edit), contentDescription = null, modifier = Modifier.size(AssistChipDefaults.IconSize))
                    },
                )
            }
        }
    }
}

/** Shelf names are user data of any length: cap the chip and ellipsize. */
@Composable
private fun ChipLabel(text: String) {
    Text(text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 200.dp))
}
