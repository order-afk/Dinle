package app.dinle.ui.reader

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.dinle.R
import app.dinle.core.model.Book
import app.dinle.core.search.SearchHit
import app.dinle.ui.common.DinleSheet

/** v1.4 rc2 §13.4: the in-book search sheet. CONTRACT STUB: Wave 2B builds the field, states and result list. */
@Composable
fun SearchSheet(search: BookSearch, book: Book, onOpen: (SearchHit) -> Unit, onDismiss: () -> Unit) {
    DinleSheet(title = stringResource(R.string.reader_search), onDismiss = onDismiss, scrollable = false) {}
}
