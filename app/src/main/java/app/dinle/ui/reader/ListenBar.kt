package app.dinle.ui.reader

import android.text.format.DateFormat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import app.dinle.core.tts.EngineKind
import app.dinle.core.tts.PlaybackStatus
import app.dinle.core.tts.SleepTimer
import java.util.Date
import java.util.Locale

/**
 * Bottom bar for one-handed listening (PLAN Phase 4): a 72 dp Play/Pause in the middle, 48 dp previous/next
 * sentence either side and a buffering indicator. Phase 5 adds a row of chips above it: the engine (marked
 * when the governor lowered quality), the voice (multi-speaker models only), speed, and the sleep timer; the
 * last three open sheets.
 */
@Composable
fun ListenBar(
    listen: ListenState,
    engine: EngineKind,
    speed: Float,
    onPlayPause: () -> Unit,
    onSkip: (Int) -> Unit,
    onToggleEngine: () -> Unit,
    onSpeed: () -> Unit,
    onSleep: () -> Unit,
    /** The speaker in use, when the active model has more than one; null hides the voice chip. */
    voice: Int? = null,
    onVoice: () -> Unit = {},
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
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                FilterChip(
                    selected = engine == EngineKind.QUALITY,
                    onClick = onToggleEngine,
                    label = { Text(engineLabel(engine, listen.degraded)) },
                    modifier = Modifier.semantics {
                        contentDescription = if (listen.degraded) "Engine: Quality, lowered to keep playback smooth" else "Engine: ${engineLabel(engine, false)}"
                    },
                )
                if (voice != null) AssistChip(onClick = onVoice, label = { Text(voiceLabel(voice)) })
                AssistChip(onClick = onSpeed, label = { Text(speedLabel(speed)) })
                AssistChip(onClick = onSleep, label = { Text(sleepLabel(listen)) })
            }
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                // Equal side weights keep the Play button in the true centre, under the thumb.
                Box(Modifier.weight(1f))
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

/** PLAN Phase 5: speed steps 0.8–1.5. */
val SPEED_STEPS: List<Float> = listOf(0.8f, 0.9f, 1.0f, 1.1f, 1.2f, 1.3f, 1.4f, 1.5f)

/** Speed sheet body: one row per step, the current one selected. */
@Composable
fun SpeedSheet(current: Float, onPick: (Float) -> Unit) {
    LazyColumn(Modifier.padding(bottom = 16.dp)) {
        items(SPEED_STEPS) { step ->
            val selected = kotlin.math.abs(step - current) < 0.01f
            ListItem(
                headlineContent = { Text(speedLabel(step)) },
                leadingContent = { RadioButton(selected = selected, onClick = { onPick(step) }) },
                modifier = Modifier.fillMaxWidth().clickable { onPick(step) },
            )
        }
    }
}

/** "Voice 0" … "Voice N-1": the sherpa speaker id as is, so it matches the model card's numbering. */
fun voiceLabel(voiceId: Int): String = "Voice $voiceId"

/** Voice sheet/dialog body: one row per speaker of a multi-speaker model, the current one selected. */
@Composable
fun VoiceList(count: Int, current: Int, onPick: (Int) -> Unit) {
    LazyColumn(Modifier.padding(bottom = 16.dp)) {
        items((0 until count).toList()) { id ->
            ListItem(
                headlineContent = { Text(voiceLabel(id)) },
                leadingContent = { RadioButton(selected = id == current, onClick = { onPick(id) }) },
                modifier = Modifier.fillMaxWidth().clickable { onPick(id) },
            )
        }
    }
}

private val SLEEP_CHOICES: List<Pair<String, SleepTimer?>> = listOf(
    "Off" to null,
    "5 minutes" to SleepTimer.Minutes(5),
    "15 minutes" to SleepTimer.Minutes(15),
    "30 minutes" to SleepTimer.Minutes(30),
    "45 minutes" to SleepTimer.Minutes(45),
    "60 minutes" to SleepTimer.Minutes(60),
    "End of chapter" to SleepTimer.EndOfChapter,
)

/** Sleep sheet body: off, a few durations, or the end of the current chapter. */
@Composable
fun SleepSheet(current: SleepTimer?, onPick: (SleepTimer?) -> Unit) {
    LazyColumn(Modifier.padding(bottom = 16.dp)) {
        items(SLEEP_CHOICES) { (label, timer) ->
            ListItem(
                headlineContent = { Text(label) },
                leadingContent = { RadioButton(selected = timer == current, onClick = { onPick(timer) }) },
                modifier = Modifier.fillMaxWidth().clickable { onPick(timer) },
            )
        }
    }
}

private fun engineLabel(engine: EngineKind, degraded: Boolean): String = when {
    engine == EngineKind.ECO -> "Eco"
    degraded -> "Quality ↓" // the governor lowered the flow steps (§3.5); flips when that audio is heard
    else -> "Quality"
}

// Locale.ROOT: a machine-formatted number, never "1,2×" (CLAUDE.md code style).
private fun speedLabel(speed: Float): String = String.format(Locale.ROOT, "%.1f×", speed)

@Composable
private fun sleepLabel(listen: ListenState): String {
    val context = LocalContext.current
    return when {
        listen.sleepAtMillis != null -> "Sleep " + DateFormat.getTimeFormat(context).format(Date(listen.sleepAtMillis))
        listen.sleepTimer == SleepTimer.EndOfChapter -> "Sleep: chapter end"
        else -> "Sleep"
    }
}
