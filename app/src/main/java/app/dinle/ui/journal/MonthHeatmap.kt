package app.dinle.ui.journal

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.dinle.R
import app.dinle.domain.stats.StreakCalculator
import app.dinle.ui.common.SectionTitle
import app.dinle.ui.common.durationText
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.time.temporal.WeekFields
import java.util.Locale

private val CELL_GAP = 4.dp
private val CELL_SHAPE = RoundedCornerShape(4.dp)

/** How warm a day's square is; thresholds are relative to the daily goal so a 5-minute goal still fills the map. */
private enum class Tier { NONE, LIGHT, HALF, GOAL, DOUBLE }

private fun tierOf(seconds: Long, goalMinutes: Int): Tier {
    val goal = goalMinutes * 60L
    return when {
        seconds < StreakCalculator.QUALIFYING_SECONDS -> Tier.NONE
        seconds >= goal * 2 -> Tier.DOUBLE
        seconds >= goal -> Tier.GOAL
        seconds >= goal / 2 -> Tier.HALF
        else -> Tier.LIGHT
    }
}

/** One calendar month as a grid of squares; no numbers in the cells so 200% font cannot break it. */
@Composable
fun MonthHeatmap(
    month: YearMonth,
    today: LocalDate,
    dailySeconds: Map<LocalDate, Long>,
    goalMinutes: Int,
    canGoNext: Boolean,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // The UI language, not the book's: month and weekday names follow the app.
    val locale: Locale = LocalResources.current.configuration.locales[0]
    val monthTitle = remember(month, locale) {
        DateTimeFormatter.ofPattern("LLLL yyyy", locale).format(month).replaceFirstChar { it.titlecase(locale) }
    }
    val firstDay: DayOfWeek = remember(locale) { WeekFields.of(locale).firstDayOfWeek }
    val activeDays = (1..month.lengthOfMonth()).count { day ->
        (dailySeconds[month.atDay(day)] ?: 0L) >= StreakCalculator.QUALIFYING_SECONDS
    }

    Column(modifier.fillMaxWidth()) {
        SectionTitle(stringResource(R.string.journal_activity))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onPrevious, modifier = Modifier.size(48.dp)) {
                Icon(painterResource(R.drawable.ic_chevron_left), contentDescription = stringResource(R.string.journal_month_previous))
            }
            Text(
                monthTitle,
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
                // Announced when the month changes, so TalkBack users hear where the arrows took them.
                modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
            )
            IconButton(onClick = onNext, enabled = canGoNext, modifier = Modifier.size(48.dp)) {
                Icon(painterResource(R.drawable.ic_chevron_right), contentDescription = stringResource(R.string.journal_month_next))
            }
        }
        WeekdayHeader(firstDay, locale, Modifier.padding(top = 8.dp, bottom = CELL_GAP))
        MonthGrid(
            month = month,
            firstDay = firstDay,
            today = today,
            dailySeconds = dailySeconds,
            goalMinutes = goalMinutes,
            locale = locale,
            summary = pluralStringResource(R.plurals.journal_active_days, activeDays, activeDays, monthTitle),
        )
    }
}

/** Narrow weekday letters; decorative because each cell already speaks its full date. */
@Composable
private fun WeekdayHeader(firstDay: DayOfWeek, locale: Locale, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().clearAndSetSemantics {}, horizontalArrangement = Arrangement.spacedBy(CELL_GAP)) {
        repeat(7) { i ->
            Text(
                firstDay.plus(i.toLong()).getDisplayName(TextStyle.NARROW, locale),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 1,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun MonthGrid(
    month: YearMonth,
    firstDay: DayOfWeek,
    today: LocalDate,
    dailySeconds: Map<LocalDate, Long>,
    goalMinutes: Int,
    locale: Locale,
    summary: String,
) {
    val dateFormat = remember(locale) { DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(locale) }
    val weeks: List<List<LocalDate?>> = remember(month, firstDay) {
        val leading = Math.floorMod(month.atDay(1).dayOfWeek.value - firstDay.value, 7)
        val days: List<LocalDate?> = List(leading) { null } + (1..month.lengthOfMonth()).map { month.atDay(it) }
        days.chunked(7).map { week -> week + List(7 - week.size) { null } }
    }
    Column(
        Modifier.fillMaxWidth().semantics { contentDescription = summary },
        verticalArrangement = Arrangement.spacedBy(CELL_GAP),
    ) {
        weeks.forEach { week ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(CELL_GAP)) {
                week.forEach { date ->
                    when {
                        date == null -> BlankCell()
                        date.isAfter(today) -> FutureCell()
                        else -> DayCell(
                            seconds = dailySeconds[date] ?: 0L,
                            goalMinutes = goalMinutes,
                            isToday = date == today,
                            dateText = dateFormat.format(date),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RowScope.BlankCell() {
    Box(Modifier.weight(1f).aspectRatio(1f).clearAndSetSemantics {})
}

@Composable
private fun RowScope.FutureCell() {
    Box(
        Modifier
            .weight(1f)
            .aspectRatio(1f)
            .clearAndSetSemantics {}
            .background(MaterialTheme.colorScheme.surface, CELL_SHAPE)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CELL_SHAPE),
    )
}

@Composable
private fun RowScope.DayCell(seconds: Long, goalMinutes: Int, isToday: Boolean, dateText: String) {
    val amount = if (seconds < StreakCalculator.QUALIFYING_SECONDS) {
        stringResource(R.string.journal_day_none)
    } else {
        durationText(seconds)
    }
    val description = stringResource(R.string.journal_day_cd, dateText, amount)
    val base = Modifier
        .weight(1f)
        .aspectRatio(1f)
        .clearAndSetSemantics { contentDescription = description }
        .background(tierColor(tierOf(seconds, goalMinutes)), CELL_SHAPE)
    Box(if (isToday) base.border(1.5.dp, MaterialTheme.colorScheme.onSurface, CELL_SHAPE) else base)
}

/** Muted ember on paper: one hue, stepped by alpha, so it reads in every palette including Night. */
@Composable
private fun tierColor(tier: Tier): Color {
    val primary = MaterialTheme.colorScheme.primary
    return when (tier) {
        Tier.NONE -> MaterialTheme.colorScheme.surfaceContainerHigh
        Tier.LIGHT -> primary.copy(alpha = 0.22f)
        Tier.HALF -> primary.copy(alpha = 0.45f)
        Tier.GOAL -> primary.copy(alpha = 0.72f)
        Tier.DOUBLE -> primary
    }
}
