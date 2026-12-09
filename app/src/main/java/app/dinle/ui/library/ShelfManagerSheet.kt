package app.dinle.ui.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import app.dinle.R
import app.dinle.data.repository.Shelf
import app.dinle.ui.common.ConfirmRemoveDialog
import app.dinle.ui.common.DinleSheet

/**
 * Create, rename and delete custom shelves. Name errors come typed from the ViewModel ([error]); a field is emptied
 * or closed only once the repository accepted the name.
 */
@Composable
fun ShelfManagerSheet(
    shelves: List<Shelf>,
    counts: Map<Long, Int>,
    error: ShelfEditError?,
    focusCreate: Boolean,
    onDismiss: () -> Unit,
    onCreate: (name: String, onDone: () -> Unit) -> Unit,
    onRename: (id: Long, name: String, onDone: () -> Unit) -> Unit,
    onDelete: (Long) -> Unit,
    onEditStarted: () -> Unit,
) {
    var newName by rememberSaveable { mutableStateOf("") }
    var editingId by rememberSaveable { mutableStateOf<Long?>(null) }
    var confirmDelete by remember { mutableStateOf<Shelf?>(null) }
    val focus = remember { FocusRequester() }

    DinleSheet(title = stringResource(R.string.library_manage_shelves), onDismiss = onDismiss) {
        val createError = error?.takeIf { it.shelfId == null }?.error
        NameField(
            value = newName,
            onValue = { newName = it; if (createError != null) onEditStarted() },
            error = createError,
            actionLabel = stringResource(R.string.action_create),
            onSubmit = { onCreate(newName) { newName = "" } },
            focusRequester = focus,
            modifier = Modifier.padding(top = 16.dp),
        )
        if (focusCreate) {
            // Here, inside the sheet's own composition, so the field is attached when focus is asked for.
            LaunchedEffect(Unit) { focus.requestFocus() }
        }

        Column(Modifier.padding(top = 16.dp)) {
            shelves.forEach { shelf ->
                if (editingId == shelf.id) {
                    RenameRow(
                        shelf = shelf,
                        error = error?.takeIf { it.shelfId == shelf.id }?.error,
                        onEditStarted = onEditStarted,
                        onSave = { name -> onRename(shelf.id, name) { editingId = null } },
                    )
                } else {
                    ShelfRow(
                        shelf = shelf,
                        count = counts[shelf.id] ?: 0,
                        onRename = { onEditStarted(); editingId = shelf.id },
                        onDelete = { confirmDelete = shelf },
                    )
                }
            }
        }
    }

    confirmDelete?.let { shelf ->
        ConfirmRemoveDialog(
            title = stringResource(R.string.dialog_remove_title, shelf.name),
            body = stringResource(R.string.shelf_delete_body),
            onConfirm = {
                confirmDelete = null
                if (editingId == shelf.id) editingId = null
                onDelete(shelf.id)
            },
            onDismiss = { confirmDelete = null },
        )
    }
}

@Composable
private fun ShelfRow(shelf: Shelf, count: Int, onRename: () -> Unit, onDelete: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
            Text(shelf.name, style = MaterialTheme.typography.bodyLarge)
            Text(
                pluralStringResource(R.plurals.shelf_book_count, count, count),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        IconButton(onClick = onRename) {
            Icon(painterResource(R.drawable.ic_edit), contentDescription = stringResource(R.string.cd_rename_shelf, shelf.name))
        }
        IconButton(onClick = onDelete) {
            Icon(painterResource(R.drawable.ic_delete), contentDescription = stringResource(R.string.cd_delete_shelf, shelf.name))
        }
    }
}

@Composable
private fun RenameRow(shelf: Shelf, error: ShelfNameError?, onEditStarted: () -> Unit, onSave: (String) -> Unit) {
    var name by rememberSaveable(shelf.id) { mutableStateOf(shelf.name) }
    val focus = remember { FocusRequester() }
    NameField(
        value = name,
        onValue = { name = it; if (error != null) onEditStarted() },
        error = error,
        actionLabel = stringResource(R.string.action_save),
        onSubmit = { onSave(name) },
        focusRequester = focus,
        modifier = Modifier.padding(vertical = 8.dp),
    )
    LaunchedEffect(Unit) { focus.requestFocus() }
}

/** A shelf-name field with its confirm button beside it; the error shows under the field. */
@Composable
private fun NameField(
    value: String,
    onValue: (String) -> Unit,
    error: ShelfNameError?,
    actionLabel: String,
    onSubmit: () -> Unit,
    focusRequester: FocusRequester,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        OutlinedTextField(
            value = value,
            onValueChange = onValue,
            label = { Text(stringResource(R.string.shelf_name)) },
            singleLine = true,
            isError = error != null,
            supportingText = if (error != null) {
                {
                    Text(
                        stringResource(
                            when (error) {
                                ShelfNameError.BLANK -> R.string.shelf_error_blank
                                ShelfNameError.DUPLICATE -> R.string.shelf_error_duplicate
                            },
                        ),
                    )
                }
            } else {
                null
            },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { onSubmit() }),
            modifier = Modifier.weight(1f).focusRequester(focusRequester),
        )
        TextButton(onClick = onSubmit, modifier = Modifier.padding(top = 12.dp).heightIn(min = 48.dp)) {
            Text(actionLabel)
        }
    }
}
