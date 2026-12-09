package app.dinle.ui.now

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.dinle.R
import app.dinle.ui.theme.CardShape
import app.dinle.ui.theme.TABULAR_NUMS

private val RING_SIZE = 80.dp
private val RING_STROKE = 8.dp

/** Today's minutes against the goal, and the streak. One button: tapping it edits the goal. */
@Composable
fun GoalCard(goal: GoalState, onEdit: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val ringDescription = pluralStringResource(R.plurals.cd_goal_ring, goal.goalMinutes, goal.todayMinutes, goal.goalMinutes)
    val metText = stringResource(R.string.now_goal_met)
    Surface(color = colors.surfaceContainerLow, shape = CardShape, modifier = Modifier.fillMaxWidth()) {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .semantics(mergeDescendants = true) {
                    contentDescription = ringDescription
                    if (goal.goalMet) stateDescription = metText
                }
                .clickable(onClickLabel = stringResource(R.string.goal_edit), role = Role.Button, onClick = onEdit)
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GoalRing(goal.progress, goal.todayMinutes)
            Column(Modifier.weight(1f).padding(start = 16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(R.string.now_today),
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (goal.goalMet) {
                        Icon(
                            painterResource(R.drawable.ic_spark),
                            contentDescription = null,
                            tint = colors.tertiary,
                            modifier = Modifier.padding(start = 6.dp).size(18.dp),
                        )
                    }
                }
                Text(
                    stringResource(R.string.now_goal_progress, goal.todayMinutes, goal.goalMinutes),
                    style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = TABULAR_NUMS),
                    color = colors.onSurfaceVariant,
                )
                if (goal.goalMet) {
                    Text(metText, style = MaterialTheme.typography.labelLarge, color = colors.tertiary)
                }
                Text(
                    streakLine(goal),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun streakLine(goal: GoalState): String {
    if (goal.streakDays <= 0) return stringResource(R.string.now_streak_none)
    val days = pluralStringResource(R.plurals.streak_days, goal.streakDays, goal.streakDays)
    val tail = stringResource(if (goal.streakQualifiedToday) R.string.now_streak_kept else R.string.now_streak_pending)
    return "$days · $tail"
}

/** The ring is decoration: the card's description and the text beside it carry the numbers. */
@Composable
private fun GoalRing(progress: Float, todayMinutes: Int) {
    val colors = MaterialTheme.colorScheme
    Box(Modifier.size(RING_SIZE), contentAlignment = Alignment.Center) {
        Canvas(Modifier.matchParentSize().clearAndSetSemantics {}) {
            val stroke = RING_STROKE.toPx()
            val inset = stroke / 2f
            val arcSize = Size(size.width - stroke, size.height - stroke)
            val topLeft = Offset(inset, inset)
            drawArc(
                color = colors.surfaceContainerHighest,
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = stroke),
            )
            val sweep = 360f * progress.coerceIn(0f, 1f)
            if (sweep > 0f) {
                drawArc(
                    color = colors.primary,
                    startAngle = -90f,
                    sweepAngle = sweep,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = stroke, cap = StrokeCap.Round),
                )
            }
        }
        Text(
            todayMinutes.toString(),
            style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = TABULAR_NUMS),
            maxLines = 1,
        )
    }
}
