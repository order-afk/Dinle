package app.dinle.ui.reader

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.dinle.R
import app.dinle.data.Settings

/**
 * v1.4 spec §5: the brightness strip under the reader's top bar: `(A)` auto toggle, an ember slider over
 * [ReaderBrightness.MIN]..[ReaderBrightness.MAX] (v1.5.1: with the sun thumb, [SunBrightnessSlider]), and a
 * collapse/expand chevron. An overlay: it never moves the text.
 * Reads the palette from `LocalPalette`; every change goes through [onUpdate] (ReaderViewModel.updateSettings).
 */
@Composable
fun BrightnessStrip(settings: Settings, onUpdate: ((Settings) -> Settings) -> Unit, modifier: Modifier = Modifier) {
    if (settings.brightnessStripExpanded) {
        ExpandedStrip(settings, onUpdate, modifier)
    } else {
        CollapsedHandle(onExpand = { onUpdate { it.copy(brightnessStripExpanded = true) } }, modifier)
    }
}

@Composable
private fun ExpandedStrip(settings: Settings, onUpdate: ((Settings) -> Settings) -> Unit, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    // Same surface and hairline as the top bar, so the strip reads as its lower half and the text never shows through.
    Row(
        modifier
            .fillMaxWidth()
            .height(StripHeight)
            .background(colors.surface)
            .drawBehind {
                val y = size.height - 0.5.dp.toPx()
                drawLine(colors.outlineVariant, Offset(0f, y), Offset(size.width, y), strokeWidth = 1.dp.toPx())
            }
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AutoToggle(auto = settings.brightnessAuto, onToggle = { onUpdate(BrightnessControls::withAutoToggled) })
        // v1.5.1 §2: the sun slider sits between the kept (A) toggle and the chevron; its own 12 dp end inset keeps
        // the rays clear of both.
        SunBrightnessSlider(settings, onUpdate, Modifier.weight(1f))
        IconButton(onClick = { onUpdate { it.copy(brightnessStripExpanded = false) } }) {
            Icon(
                painterResource(R.drawable.ic_expand_less),
                contentDescription = stringResource(R.string.cd_brightness_collapse),
                tint = colors.onSurfaceVariant,
            )
        }
    }
}

/** The `(A)`: ember-filled when on, an outlined ring when off. 48 dp touch target around a 32 dp circle. */
@Composable
private fun AutoToggle(auto: Boolean, onToggle: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val description = stringResource(if (auto) R.string.cd_brightness_auto_on else R.string.cd_brightness_auto_off)
    Box(
        Modifier
            .size(48.dp)
            .clip(CircleShape)
            .toggleable(value = auto, role = Role.Switch, onValueChange = { onToggle() })
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        val circle = Modifier.size(32.dp).clip(CircleShape)
        Box(
            if (auto) circle.background(colors.primary) else circle.border(1.5.dp, colors.onSurfaceVariant, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                stringResource(R.string.brightness_auto),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = if (auto) colors.onPrimary else colors.onSurfaceVariant,
                // The description above already says it: TalkBack must not also read "A".
                modifier = Modifier.clearAndSetSemantics { },
            )
        }
    }
}

/** Collapsed: a small tab hanging from the top bar's end, with a 64 × 48 dp touch area. */
@Composable
private fun CollapsedHandle(onExpand: () -> Unit, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    val description = stringResource(R.string.cd_brightness_expand)
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.TopEnd) {
        Box(
            Modifier
                .padding(end = 8.dp)
                .size(width = 64.dp, height = 48.dp)
                .clip(HandleShape)
                .clickable(role = Role.Button, onClick = onExpand)
                .semantics { contentDescription = description },
            contentAlignment = Alignment.TopCenter,
        ) {
            Surface(
                shape = HandleShape,
                color = colors.surface,
                border = BorderStroke(1.dp, colors.outlineVariant),
            ) {
                Icon(
                    painterResource(R.drawable.ic_expand_more),
                    contentDescription = null,
                    tint = colors.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp).size(24.dp),
                )
            }
        }
    }
}

private val StripHeight = 48.dp
private val HandleShape = RoundedCornerShape(bottomStart = 12.dp, bottomEnd = 12.dp)
