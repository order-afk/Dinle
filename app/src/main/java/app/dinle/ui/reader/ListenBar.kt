package app.dinle.ui.reader

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.dinle.core.tts.EngineKind
import app.dinle.core.tts.PlaybackStatus

/**
 * Bottom bar for one-handed listening (PLAN Phase 4): a 72 dp Play/Pause in the middle, 48 dp previous/next
 * sentence either side, the engine chip and a buffering indicator.
 */
@Composable
fun ListenBar(
    listen: ListenState,
    engine: EngineKind,
    onPlayPause: () -> Unit,
    onSkip: (Int) -> Unit,
    onToggleEngine: () -> Unit,
) {
    Surface(tonalElevation = 3.dp) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp)) {
            if (listen.status == PlaybackStatus.ERROR) {
                Text(
                    "Playback stopped: ${listen.error ?: "unknown error"}",
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                )
            } else if (listen.error != null) {
                Text("Engine switch failed (${listen.error}); kept the previous engine.", style = MaterialTheme.typography.bodySmall)
            }
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                // Equal side weights keep the Play button in the true centre, under the thumb.
                Box(Modifier.weight(1f)) {
                    FilterChip(
                        selected = engine == EngineKind.QUALITY,
                        onClick = onToggleEngine,
                        label = { Text(if (engine == EngineKind.QUALITY) "Quality" else "Eco") },
                    )
                }
                Row(horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = { onSkip(-1) },
                        enabled = listen.engaged,
                        modifier = Modifier.size(48.dp).semantics { contentDescription = "Previous sentence" },
                    ) { Text("⏮", fontSize = 20.sp) }
                    FilledIconButton(
                        onClick = onPlayPause,
                        modifier = Modifier.padding(horizontal = 12.dp).size(72.dp)
                            .semantics { contentDescription = if (listen.active) "Pause" else "Play" },
                    ) { Text(if (listen.active) "❚❚" else "▶", fontSize = 28.sp) }
                    IconButton(
                        onClick = { onSkip(+1) },
                        enabled = listen.engaged,
                        modifier = Modifier.size(48.dp).semantics { contentDescription = "Next sentence" },
                    ) { Text("⏭", fontSize = 20.sp) }
                }
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                    if (listen.status == PlaybackStatus.PREPARING || listen.status == PlaybackStatus.BUFFERING) {
                        CircularProgressIndicator(Modifier.size(24.dp).semantics { contentDescription = "Buffering" }, strokeWidth = 3.dp)
                    }
                }
            }
        }
    }
}
