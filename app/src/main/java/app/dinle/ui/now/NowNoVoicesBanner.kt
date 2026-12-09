package app.dinle.ui.now

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.dinle.R
import app.dinle.ui.theme.CardShape

/** Nothing can be listened to until a voice is installed; this points to the Voices screen. */
@Composable
fun NowNoVoicesBanner(onGetVoices: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = CardShape, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text(stringResource(R.string.library_no_voices_title), style = MaterialTheme.typography.titleMedium)
            Text(
                stringResource(R.string.library_no_voices_body),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(top = 4.dp),
            )
            TextButton(onClick = onGetVoices, modifier = Modifier.align(Alignment.End)) {
                Text(stringResource(R.string.action_get_voices))
            }
        }
    }
}
