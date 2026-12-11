package app.dinle.ui.reader

import android.text.format.DateFormat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.dinle.R
import app.dinle.core.cast.VoiceCastMode
import app.dinle.core.tts.EngineKind
import app.dinle.core.tts.SleepTimer
import app.dinle.ui.cast.VoiceCastUi
import app.dinle.ui.cast.VoiceModeSegments
import app.dinle.ui.cast.ecoHintVisible
import app.dinle.ui.cast.equalHeight
import app.dinle.ui.common.DinleSheet
import app.dinle.ui.common.SectionTitle
import app.dinle.ui.common.Stepper
import app.dinle.ui.theme.CardShape
import app.dinle.ui.theme.TABULAR_NUMS
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** Chips up to this many speakers; past it (some Piper voices have hundreds) a stepper. */
private const val MAX_VOICE_CHIPS = 12

/** The old SPEED_STEPS 0.8 … 1.5: the slider's 6 inner steps give the same eight speeds. */
private val SPEED_RANGE = 0.8f..1.5f
private const val SPEED_INNER_STEPS = 6

private val SLEEP_MINUTES = listOf(5, 15, 30, 45, 60)

/**
 * Spec §10.4: everything about listening in one place, the engine switch included (D5). It stays open after a
 * choice; engine, voice and sleep go through the existing ReaderViewModel paths, speed only when the slider is let go.
 */
@Composable
fun ListeningSheet(
    listen: ListenState,
    engine: EngineKind,
    speed: Float,
    voice: VoiceChoice?,
    vm: ReaderViewModel,
    pronunciationRuleCount: Int,
    onOpenPronunciation: () -> Unit,
    onDismiss: () -> Unit,
    cast: VoiceCastUi? = null,
    onVoiceMode: (VoiceCastMode) -> Unit = {},
    onOpenVoiceCast: () -> Unit = {},
) {
    DinleSheet(title = stringResource(R.string.listening_title), onDismiss = onDismiss) {
        EngineSection(engine, listen.degraded, vm::useEngine)
        if (voice != null && voice.count > 1) VoiceSection(voice, vm::setVoice)
        if (cast?.cast != null) CastSection(cast, engine, onVoiceMode, onOpenVoiceCast)
        SpeedSection(speed, vm::setSpeed)
        SleepSection(listen, vm::setSleepTimer)
        PronunciationSection(pronunciationRuleCount, onOpenPronunciation)
    }
}

@Composable
private fun EngineSection(engine: EngineKind, degraded: Boolean, onPick: (EngineKind) -> Unit) {
    SectionTitle(stringResource(R.string.listening_engine))
    EngineSegments(engine, onPick)
    Text(
        stringResource(
            when {
                engine == EngineKind.QUALITY && degraded -> R.string.listening_lowered_help
                engine == EngineKind.QUALITY -> R.string.listening_quality_help
                else -> R.string.listening_eco_help
            },
        ),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 8.dp),
    )
}

/** Quality | Eco, each with its own icon in place of the check mark. Shared with Settings. */
@Composable
fun EngineSegments(selected: EngineKind, onPick: (EngineKind) -> Unit, modifier: Modifier = Modifier) {
    val options = listOf(
        Triple(EngineKind.QUALITY, R.drawable.ic_spark, R.string.engine_quality),
        Triple(EngineKind.ECO, R.drawable.ic_eco, R.string.engine_eco),
    )
    SingleChoiceSegmentedButtonRow(modifier.equalHeight()) {
        options.forEachIndexed { i, (kind, icon, label) ->
            SegmentedButton(
                selected = selected == kind,
                onClick = { onPick(kind) },
                shape = SegmentedButtonDefaults.itemShape(i, options.size),
                modifier = Modifier.fillMaxHeight(),
                icon = { Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(18.dp)) },
                label = { Text(stringResource(label), textAlign = TextAlign.Center) },
            )
        }
    }
}

@Composable
private fun VoiceSection(voice: VoiceChoice, onPick: (Int) -> Unit) {
    SectionTitle(stringResource(R.string.listening_voice))
    if (voice.count <= MAX_VOICE_CHIPS) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            repeat(voice.count) { id ->
                FilterChip(
                    selected = id == voice.current,
                    onClick = { onPick(id) },
                    label = { Text(stringResource(R.string.voice_number, id)) },
                )
            }
        }
    } else {
        Stepper(
            label = stringResource(R.string.voice_number, voice.current),
            value = "",
            onMinus = { onPick((voice.current - 1).coerceIn(0, voice.count - 1)) },
            onPlus = { onPick((voice.current + 1).coerceIn(0, voice.count - 1)) },
            minusDescription = stringResource(R.string.cd_previous_voice),
            plusDescription = stringResource(R.string.cd_next_voice),
            minusEnabled = voice.current > 0,
            plusEnabled = voice.current < voice.count - 1,
        )
    }
}

/** v1.5.0 spec §4: this book's voice mode and the way into its voice cast. */
@Composable
private fun CastSection(cast: VoiceCastUi, engine: EngineKind, onMode: (VoiceCastMode) -> Unit, onOpen: () -> Unit) {
    SectionTitle(stringResource(R.string.listening_voice_mode))
    VoiceModeSegments(cast.effectiveMode, onMode)
    // The reader's live engine (playback's, else the saved choice): the same engine the Quality | Eco row shows.
    if (ecoHintVisible(engine, cast.effectiveMode)) {
        Text(
            stringResource(R.string.cast_eco_hint),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
    val count = cast.characters.size
    LinkCard(
        icon = R.drawable.ic_graphic_eq,
        title = stringResource(R.string.listening_voice_cast),
        detail = when {
            cast.analyzing -> stringResource(R.string.cast_analyzing)
            count == 0 -> stringResource(R.string.cast_none_found)
            else -> pluralStringResource(R.plurals.cast_character_count, count, count)
        },
        onClick = onOpen,
        modifier = Modifier.padding(top = 12.dp),
    )
}

/** A tonal card row that opens something: icon, title and detail (both wrap), chevron. */
@Composable
private fun LinkCard(icon: Int, title: String, detail: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Surface(onClick = onClick, shape = CardShape, color = MaterialTheme.colorScheme.surfaceContainer, modifier = modifier.fillMaxWidth()) {
        Row(
            Modifier.heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(painterResource(icon), contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
            Column(Modifier.weight(1f).padding(horizontal = 16.dp)) {
                Text(title, style = MaterialTheme.typography.bodyLarge)
                Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(
                painterResource(R.drawable.ic_chevron_right),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(24.dp),
            )
        }
    }
}

@Composable
private fun SpeedSection(speed: Float, onCommit: (Float) -> Unit) {
    // A local draft while dragging: only the release commits, so the sentence restarts once (I3).
    var draft by remember(speed) { mutableFloatStateOf(speed) }
    val label = speedLabel(draft)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        SectionTitle(stringResource(R.string.listening_speed), Modifier.weight(1f))
        Text(label, style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = TABULAR_NUMS), modifier = Modifier.padding(top = 16.dp))
    }
    Slider(
        value = draft,
        onValueChange = { draft = it },
        valueRange = SPEED_RANGE,
        steps = SPEED_INNER_STEPS,
        onValueChangeFinished = {
            val v = (draft * 10).roundToInt() / 10f
            if (abs(v - speed) > 0.001f) onCommit(v)
        },
        modifier = Modifier.semantics { stateDescription = label },
    )
    Row(Modifier.fillMaxWidth()) {
        val small = MaterialTheme.typography.labelSmall
        val muted = MaterialTheme.colorScheme.onSurfaceVariant
        Text(speedLabel(SPEED_RANGE.start), style = small, color = muted, modifier = Modifier.weight(1f))
        Text(speedLabel(SPEED_RANGE.endInclusive), style = small, color = muted)
    }
}

@Composable
private fun SleepSection(listen: ListenState, onPick: (SleepTimer?) -> Unit) {
    SectionTitle(stringResource(R.string.listening_sleep))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SleepChip(stringResource(R.string.sleep_off), null, listen.sleepTimer, onPick)
        SLEEP_MINUTES.forEach { m ->
            SleepChip(pluralStringResource(R.plurals.sleep_minutes, m, m), SleepTimer.Minutes(m), listen.sleepTimer, onPick)
        }
        SleepChip(stringResource(R.string.sleep_end_of_chapter), SleepTimer.EndOfChapter, listen.sleepTimer, onPick)
    }
    listen.sleepAtMillis?.let { at ->
        val time = DateFormat.getTimeFormat(LocalContext.current).format(Date(at))
        Text(
            stringResource(R.string.sleep_stops_at, time),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
}

@Composable
private fun PronunciationSection(count: Int, onOpen: () -> Unit) {
    SectionTitle(stringResource(R.string.listening_pronunciation))
    Surface(
        onClick = onOpen,
        shape = CardShape,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            Modifier.heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                painterResource(R.drawable.ic_pronunciation),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(24.dp),
            )
            Text(
                if (count > 0) {
                    pluralStringResource(R.plurals.listening_pronunciation_count, count, count)
                } else {
                    stringResource(R.string.listening_pronunciation_none)
                },
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f).padding(horizontal = 16.dp),
            )
            Icon(
                painterResource(R.drawable.ic_chevron_right),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(24.dp),
            )
        }
    }
}

@Composable
private fun SleepChip(label: String, timer: SleepTimer?, current: SleepTimer?, onPick: (SleepTimer?) -> Unit) {
    FilterChip(selected = current == timer, onClick = { onPick(timer) }, label = { Text(label) })
}

// Locale.ROOT: a machine-formatted number, never "1,2×" (CLAUDE.md code style).
private fun speedLabel(speed: Float): String = String.format(Locale.ROOT, "%.1f×", speed)
