package app.dinle.ui.journal

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.dinle.R
import app.dinle.ui.common.durationText
import app.dinle.ui.theme.CardShape
import app.dinle.ui.theme.TABULAR_NUMS

/** Streaks, all-time totals and the daily goal in one quiet card. */
@Composable
fun SummaryHeader(state: JournalUiState, onEditGoal: () -> Unit, modifier: Modifier = Modifier) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, shape = CardShape, modifier = modifier.fillMaxWidth()) {
        Column(Modifier.padding(vertical = 8.dp)) {
            // Tiles have a minimum width, so phones get two per row and tablets four; at 200% font the text wraps.
            FlowRow(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                val tile = Modifier.widthIn(min = 120.dp).weight(1f)
                StatTile(
                    stringResource(R.string.journal_streak_current),
                    pluralStringResource(R.plurals.days_count, state.currentStreakDays, state.currentStreakDays),
                    tile,
                )
                StatTile(
                    stringResource(R.string.journal_streak_longest),
                    pluralStringResource(R.plurals.days_count, state.longestStreakDays, state.longestStreakDays),
                    tile,
                )
                StatTile(stringResource(R.string.journal_listening), durationText(state.allTime.listenSeconds), tile)
                StatTile(stringResource(R.string.journal_reading), durationText(state.allTime.readSeconds), tile)
            }
            HorizontalDivider(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                color = MaterialTheme.colorScheme.outlineVariant,
            )
            GoalRow(state.goalMinutes, onEditGoal)
        }
    }
}

/** One label + value pair, read by TalkBack as a single node. */
@Composable
private fun StatTile(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier.semantics(mergeDescendants = true) {}) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            value,
            style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = TABULAR_NUMS),
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun GoalRow(goalMinutes: Int, onEditGoal: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp)
            .clip(MaterialTheme.shapes.small)
            .clickable(onClickLabel = stringResource(R.string.goal_edit), role = Role.Button, onClick = onEditGoal)
            .heightIn(min = 48.dp)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                stringResource(R.string.goal_title),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                pluralStringResource(R.plurals.goal_minutes_per_day, goalMinutes, goalMinutes),
                style = MaterialTheme.typography.bodyLarge,
            )
        }
        Icon(
            painterResource(R.drawable.ic_edit),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 12.dp),
        )
    }
}
