package app.dinle.ui.models

import androidx.annotation.DrawableRes
import androidx.compose.foundation.clickable
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import app.dinle.R
import app.dinle.ui.common.DinleSheet

/** Spec §10.8: a voice package comes as an archive file or as its unpacked folder. */
@Composable
fun AddVoiceSheet(onFile: () -> Unit, onFolder: () -> Unit, onDismiss: () -> Unit) {
    DinleSheet(title = stringResource(R.string.voices_add), onDismiss = onDismiss) {
        Choice(R.drawable.ic_file, stringResource(R.string.voices_add_file), stringResource(R.string.voices_add_file_help), onFile)
        Choice(R.drawable.ic_folder, stringResource(R.string.voices_add_folder), stringResource(R.string.voices_add_folder_help), onFolder)
    }
}

@Composable
private fun Choice(@DrawableRes icon: Int, title: String, help: String, onClick: () -> Unit) {
    ListItem(
        leadingContent = { Icon(painterResource(icon), contentDescription = null) },
        headlineContent = { Text(title) },
        supportingContent = { Text(help) },
        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = Modifier.clickable(onClick = onClick),
    )
}
