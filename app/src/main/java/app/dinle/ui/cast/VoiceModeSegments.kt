package app.dinle.ui.cast

import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import app.dinle.R
import app.dinle.core.cast.VoiceCastMode

/**
 * Multi-voice | Single voice (| Use default). The Listening sheet and Settings show two; Voice cast adds the third,
 * which hands the book back to the default in Settings. Labels wrap rather than clip at large font sizes, and every
 * segment takes the row's height ([equalHeight]), so a label on two lines never pushes one segment above the others.
 */
@Composable
fun VoiceModeSegments(
    selected: VoiceCastMode,
    onPick: (VoiceCastMode) -> Unit,
    modifier: Modifier = Modifier,
    includeDefault: Boolean = false,
) {
    val options = buildList {
        add(VoiceCastMode.MULTI_VOICE to R.string.cast_mode_multi)
        add(VoiceCastMode.SINGLE_VOICE to R.string.cast_mode_single)
        if (includeDefault) add(VoiceCastMode.INHERIT to R.string.cast_mode_default)
    }
    SingleChoiceSegmentedButtonRow(modifier.equalHeight()) {
        options.forEachIndexed { i, (mode, label) ->
            SegmentedButton(
                selected = selected == mode,
                onClick = { onPick(mode) },
                shape = SegmentedButtonDefaults.itemShape(i, options.size),
                modifier = Modifier.fillMaxHeight(),
                label = { Text(stringResource(label), textAlign = TextAlign.Center) },
            )
        }
    }
}

/**
 * A full-width segmented row as tall as its tallest segment: each segment adds `Modifier.fillMaxHeight()`. Without it
 * the Turkish "Varsayılanı kullan" wrapped and stood taller than its neighbours, so the top border stepped.
 */
fun Modifier.equalHeight(): Modifier = fillMaxWidth().height(IntrinsicSize.Min)

@Composable
internal fun modeName(mode: VoiceCastMode): String = stringResource(
    when (mode) {
        VoiceCastMode.SINGLE_VOICE -> R.string.cast_mode_single
        VoiceCastMode.INHERIT -> R.string.cast_mode_default
        VoiceCastMode.MULTI_VOICE -> R.string.cast_mode_multi
    },
)
