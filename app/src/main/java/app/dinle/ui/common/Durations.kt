package app.dinle.ui.common

import android.content.res.Resources
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalResources
import app.dinle.R

/** "12 min", "2 h", "1 h 5 min" (TR "12 dk", "2 sa", "1 sa 5 dk"). For time left, today's minutes and totals. */
fun minutesText(resources: Resources, minutes: Int): String {
    val m = minutes.coerceAtLeast(0)
    val hours = m / 60
    val rest = m % 60
    return when {
        hours == 0 -> resources.getString(R.string.duration_min, rest)
        rest == 0 -> resources.getString(R.string.duration_h, hours)
        else -> resources.getString(R.string.duration_h_min, hours, rest)
    }
}

/** Seconds shown as whole minutes (rounded down, so 59 s is "0 min"). */
fun durationText(resources: Resources, seconds: Long): String = minutesText(resources, (seconds.coerceAtLeast(0) / 60).toInt())

@Composable
fun minutesText(minutes: Int): String = minutesText(LocalResources.current, minutes)

@Composable
fun durationText(seconds: Long): String = durationText(LocalResources.current, seconds)
