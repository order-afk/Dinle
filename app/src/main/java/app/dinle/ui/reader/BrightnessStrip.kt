package app.dinle.ui.reader

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.dinle.R
import app.dinle.data.Settings

/**
 * v1.4 spec §5: the brightness strip under the reader's top bar: the auto toggle (v1.5.1: the vector sun button,
 * [SunToggle], in place of the `(A)`), an ember slider over [ReaderBrightness.MIN]..[ReaderBrightness.MAX]
 * ([BrightnessSlider]), and a collapse/expand chevron. An overlay: it never moves the text.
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
        // v1.5.1 §2: the sun button replaces the (A): it shows the mode and one tap flips it. A slider touch that turns
        // auto off holds its manual face from the first frame (the write lands asynchronously).
        val hold = remember { ManualHold() }
        LaunchedEffect(settings) { hold.awaiting = false }
        SunToggle(
            auto = settings.brightnessAuto,
            face = SunIcon.face(settings.brightnessAuto, hold.held),
            onToggle = { onUpdate(SunIcon::onTap) },
        )
        BrightnessSlider(settings, onUpdate, hold, Modifier.weight(1f).padding(horizontal = 8.dp))
        IconButton(onClick = { onUpdate { it.copy(brightnessStripExpanded = false) } }) {
            Icon(
                painterResource(R.drawable.ic_expand_less),
                contentDescription = stringResource(R.string.cd_brightness_collapse),
                tint = colors.onSurfaceVariant,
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
