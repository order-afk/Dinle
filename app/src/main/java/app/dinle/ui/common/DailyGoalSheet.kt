package app.dinle.ui.common

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.dinle.R
import app.dinle.domain.stats.StreakCalculator

/** Minutes change in steps of five. */
private const val GOAL_STEP = 5

/**
 * v1.1 T3: the daily goal, 5–180 minutes, shared by Now and Journal. [onChange] gets the new, already clamped value;
 * the caller stores it (SettingsRepository.update { it.copy(dailyGoalMinutes = …) }).
 */
@Composable
fun DailyGoalSheet(minutes: Int, onChange: (Int) -> Unit, onDismiss: () -> Unit) {
    val current = StreakCalculator.clampGoal(minutes)
    DinleSheet(title = stringResource(R.string.goal_title), onDismiss = onDismiss) {
        Stepper(
            label = stringResource(R.string.goal_label),
            value = minutesText(current),
            onMinus = { onChange(StreakCalculator.clampGoal(current - GOAL_STEP)) },
            onPlus = { onChange(StreakCalculator.clampGoal(current + GOAL_STEP)) },
            minusDescription = stringResource(R.string.cd_goal_less),
            plusDescription = stringResource(R.string.cd_goal_more),
            minusEnabled = current > StreakCalculator.MIN_GOAL_MINUTES,
            plusEnabled = current < StreakCalculator.MAX_GOAL_MINUTES,
        )
        Text(
            stringResource(R.string.goal_help),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
}
