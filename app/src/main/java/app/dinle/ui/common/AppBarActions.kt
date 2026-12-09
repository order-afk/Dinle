package app.dinle.ui.common

import androidx.compose.foundation.layout.RowScope
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import app.dinle.R

/** v1.1 T1: Voices and Settings stay one tap away on every tab's top bar. */
@Composable
fun RowScope.AppBarActions(onVoices: () -> Unit, onSettings: () -> Unit) {
    IconButton(onClick = onVoices) {
        Icon(painterResource(R.drawable.ic_graphic_eq), contentDescription = stringResource(R.string.cd_voices))
    }
    IconButton(onClick = onSettings) {
        Icon(painterResource(R.drawable.ic_settings), contentDescription = stringResource(R.string.cd_settings))
    }
}
