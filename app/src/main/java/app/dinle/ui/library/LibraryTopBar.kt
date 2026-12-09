package app.dinle.ui.library

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarColors
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import app.dinle.R
import app.dinle.data.LibraryViewMode
import app.dinle.ui.common.AppBarActions

/**
 * The Library's top bar. Idle: a large title with search, the Covers/Spines toggle, Voices and Settings. Searching:
 * a single-row bar whose title is the search field (a large bar would draw its title twice, so two fields).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryTopBar(
    searching: Boolean,
    searchText: String,
    viewMode: LibraryViewMode,
    scrollBehavior: TopAppBarScrollBehavior,
    onOpenSearch: () -> Unit,
    onSearchText: (String) -> Unit,
    onCloseSearch: () -> Unit,
    onToggleView: () -> Unit,
    onVoices: () -> Unit,
    onSettings: () -> Unit,
) {
    val colors: TopAppBarColors = TopAppBarDefaults.topAppBarColors(
        containerColor = MaterialTheme.colorScheme.surface,
        scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    )
    if (searching) {
        TopAppBar(
            title = { SearchField(searchText, onSearchText) },
            navigationIcon = {
                IconButton(onClick = onCloseSearch) {
                    Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = stringResource(R.string.cd_search_close))
                }
            },
            actions = { AppBarActions(onVoices = onVoices, onSettings = onSettings) },
            colors = colors,
        )
    } else {
        LargeTopAppBar(
            title = { Text(stringResource(R.string.library_title), maxLines = 1, overflow = TextOverflow.Ellipsis) },
            actions = {
                IconButton(onClick = onOpenSearch) {
                    Icon(painterResource(R.drawable.ic_search), contentDescription = stringResource(R.string.library_search))
                }
                val spines = viewMode == LibraryViewMode.SPINES
                IconButton(onClick = onToggleView) {
                    Icon(
                        painterResource(if (spines) R.drawable.ic_view_covers else R.drawable.ic_view_spines),
                        contentDescription = stringResource(if (spines) R.string.library_show_covers else R.string.library_show_spines),
                    )
                }
                AppBarActions(onVoices = onVoices, onSettings = onSettings)
            },
            colors = colors,
            scrollBehavior = scrollBehavior,
        )
    }
}

@Composable
private fun SearchField(text: String, onText: (String) -> Unit) {
    val focus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    TextField(
        value = text,
        onValueChange = onText,
        singleLine = true,
        placeholder = { Text(stringResource(R.string.library_search_hint), maxLines = 1, overflow = TextOverflow.Ellipsis) },
        trailingIcon = if (text.isNotEmpty()) {
            {
                IconButton(onClick = { onText("") }) {
                    Icon(painterResource(R.drawable.ic_close), contentDescription = stringResource(R.string.cd_search_clear))
                }
            }
        } else {
            null
        },
        // Results update as you type; the search key only hides the keyboard.
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
        colors = TextFieldDefaults.colors(
            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        ),
        modifier = Modifier.fillMaxWidth().focusRequester(focus),
    )
    // Opening search puts the cursor in the field straight away.
    LaunchedEffect(Unit) { focus.requestFocus() }
}
