package app.dinle.ui.reader

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.dinle.R
import app.dinle.ui.theme.DurationMedium
import app.dinle.ui.theme.DurationShort
import app.dinle.ui.theme.EmphasizedEasing
import app.dinle.ui.theme.LocalPalette

/**
 * v1.4 rc2 §13.3: "Back to page X" after a scrubber or "Go to page" jump. [page] is the 1-based page to return to, or
 * null while hidden. Styled as "Return to audio"'s sibling (the two share one row), so both read as the same kind of
 * temporary way back over the text.
 */
@Composable
fun BackToPageChip(page: Int?, onClick: () -> Unit, modifier: Modifier = Modifier) {
    // The exit fade still needs a number to show after the caller cleared it.
    var shownPage by remember { mutableIntStateOf(page ?: 1) }
    if (page != null) shownPage = page
    AnimatedVisibility(
        visible = page != null,
        modifier = modifier,
        enter = fadeIn(tween(DurationMedium, easing = EmphasizedEasing)) + slideInVertically(tween(DurationMedium)) { it / 2 },
        exit = fadeOut(tween(DurationShort)),
    ) {
        Surface(
            onClick = onClick,
            shape = CircleShape,
            color = MaterialTheme.colorScheme.inverseSurface,
            contentColor = MaterialTheme.colorScheme.inverseOnSurface,
            shadowElevation = if (LocalPalette.current.isLight) 3.dp else 0.dp,
            modifier = Modifier.minimumInteractiveComponentSize(),
        ) {
            Box(Modifier.height(40.dp).padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
                Text(stringResource(R.string.reader_back_to_page, shownPage), style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}
