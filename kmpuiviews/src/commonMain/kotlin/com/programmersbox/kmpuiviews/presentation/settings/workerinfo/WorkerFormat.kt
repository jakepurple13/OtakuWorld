package com.programmersbox.kmpuiviews.presentation.settings.workerinfo

import androidx.compose.runtime.Composable
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.format.DayOfWeekNames
import kotlinx.datetime.format.Padding
import kotlinx.datetime.format.char
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.stringResource
import otakuworld.kmpuiviews.generated.resources.Res
import otakuworld.kmpuiviews.generated.resources.worker_one_time
import otakuworld.kmpuiviews.generated.resources.worker_repeats_daily
import otakuworld.kmpuiviews.generated.resources.worker_repeats_every_hours
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

private const val SECOND = 1_000L
private const val MINUTE = 60 * SECOND
internal const val HOUR = 60 * MINUTE

/** "2h 14m" at an hour or more, otherwise "4m 05s" (mockup `dur`). */
internal fun formatDuration(millis: Long): String {
    val ms = millis.coerceAtLeast(0)
    val h = ms / HOUR
    val m = ms % HOUR / MINUTE
    val s = ms % MINUTE / SECOND
    return if (h > 0) "${h}h ${m.toString().padStart(2, '0')}m" else "${m}m ${s.toString().padStart(2, '0')}s"
}

private val ClockFormat = LocalDateTime.Format {
    amPmHour(padding = Padding.NONE)
    char(':')
    minute()
    char(' ')
    amPmMarker("AM", "PM")
}

private val WeekdayClockFormat = LocalDateTime.Format {
    dayOfWeek(DayOfWeekNames.ENGLISH_ABBREVIATED)
    char(' ')
    amPmHour(padding = Padding.NONE)
    char(':')
    minute()
    char(' ')
    amPmMarker("AM", "PM")
}

private val DateTimeFormat = LocalDateTime.Format {
    monthNumber()
    char('/')
    day()
    char('/')
    year()
    char(' ')
    amPmHour(padding = Padding.NONE)
    char(':')
    minute()
    char(' ')
    amPmMarker("AM", "PM")
}

@OptIn(ExperimentalTime::class)
private fun Long.local(): LocalDateTime =
    Instant.fromEpochMilliseconds(this).toLocalDateTime(TimeZone.currentSystemDefault())

/** "3:05 PM". */
internal fun formatClock(millis: Long): String = ClockFormat.format(millis.local())

/** "Mon 3:05 PM", for the run-strip snackbar. */
fun formatWeekdayClock(millis: Long): String = WeekdayClockFormat.format(millis.local())

/** "11/30/2026 3:05 PM", for the details list. */
internal fun formatDateTime(millis: Long): String = DateTimeFormat.format(millis.local())

/** Workers that have not finished yet; the only ones that can be cancelled or drawn on the timeline. */
internal val WorkerInfoModel.isLive: Boolean
    get() = state == WorkerState.Scheduled || state == WorkerState.Waiting || state == WorkerState.Running

@Composable
internal fun scheduleText(model: WorkerInfoModel): String {
    val interval = model.repeatIntervalMillis
    return when {
        interval == null || !model.isPeriodic -> stringResource(Res.string.worker_one_time)
        interval >= 24 * HOUR -> stringResource(Res.string.worker_repeats_daily)
        else -> stringResource(Res.string.worker_repeats_every_hours, (interval / HOUR).toInt().coerceAtLeast(1))
    }
}
