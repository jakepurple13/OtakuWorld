package com.programmersbox.kmpuiviews.presentation.settings.workerinfo

import androidx.compose.runtime.Composable
import com.programmersbox.kmpuiviews.utils.LocalSystemDateTimeFormat
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.format.DayOfWeekNames
import kotlinx.datetime.format.DateTimeFormat
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.stringResource
import otakuworld.kmpuiviews.generated.resources.Res
import otakuworld.kmpuiviews.generated.resources.worker_one_time
import org.jetbrains.compose.resources.StringResource
import otakuworld.kmpuiviews.generated.resources.worker_repeats_daily
import otakuworld.kmpuiviews.generated.resources.worker_repeats_every_days
import otakuworld.kmpuiviews.generated.resources.worker_repeats_every_hour
import otakuworld.kmpuiviews.generated.resources.worker_repeats_every_hours
import kotlin.time.ExperimentalTime
import kotlin.time.Instant
import com.programmersbox.kmpuiviews.workers.WorkerState
import com.programmersbox.kmpuiviews.workers.WorkerInfoModel

private const val SECOND = 1_000L
private const val MINUTE = 60 * SECOND
internal const val HOUR = 60 * MINUTE
private const val DAY = 24 * HOUR

/** "6d 23h" at a day or more, "2h 14m" at an hour or more, otherwise "4m 05s" (mockup `dur`). */
internal fun formatDuration(millis: Long): String {
    val ms = millis.coerceAtLeast(0)
    val d = ms / DAY
    val h = ms % DAY / HOUR
    val m = ms % HOUR / MINUTE
    val s = ms % MINUTE / SECOND
    return when {
        d > 0 -> "${d}d ${h}h"
        h > 0 -> "${h}h ${m.toString().padStart(2, '0')}m"
        else -> "${m}m ${s.toString().padStart(2, '0')}s"
    }
}

@OptIn(ExperimentalTime::class)
private fun Long.local(): LocalDateTime =
    Instant.fromEpochMilliseconds(this).toLocalDateTime(TimeZone.currentSystemDefault())

/** Full date and time in the user's 12/24-hour setting ([LocalSystemDateTimeFormat]), for the details list. */
internal fun formatDateTime(millis: Long, format: DateTimeFormat<LocalDateTime>): String = format.format(millis.local())

/**
 * Time only, in the user's 12/24-hour setting. The app's format is "<date>, <time>"
 * (`DateTimeFormatItem`), so this keeps the part after the first ", ".
 */
internal fun formatClock(millis: Long, format: DateTimeFormat<LocalDateTime>): String =
    formatDateTime(millis, format).substringAfter(", ")

/** "Mon 3:05 PM" (or "Mon 15:05"), for the run-strip snackbar. */
fun formatWeekdayClock(millis: Long, format: DateTimeFormat<LocalDateTime>): String =
    DayOfWeekNames.ENGLISH_ABBREVIATED.names[millis.local().dayOfWeek.ordinal] + " " + formatClock(millis, format)

/** Workers that have not finished yet; the only ones that can be cancelled or drawn on the timeline. */
internal val WorkerInfoModel.isLive: Boolean
    get() = state == WorkerState.Scheduled || state == WorkerState.Waiting || state == WorkerState.Running

/** A schedule string and its count argument, if it takes one. */
internal data class ScheduleLabel(val resource: StringResource, val count: Int? = null)

/** "One time", "Repeats every hour/N hours", or, for whole days, "Repeats every day/N days". */
internal fun scheduleLabel(model: WorkerInfoModel): ScheduleLabel {
    val interval = model.repeatIntervalMillis
    if (interval == null || !model.isPeriodic) return ScheduleLabel(Res.string.worker_one_time)
    if (interval >= DAY && interval % DAY == 0L) {
        val days = (interval / DAY).toInt()
        return if (days == 1) ScheduleLabel(Res.string.worker_repeats_daily)
        else ScheduleLabel(Res.string.worker_repeats_every_days, days)
    }
    val hours = (interval / HOUR).toInt().coerceAtLeast(1)
    return if (hours == 1) ScheduleLabel(Res.string.worker_repeats_every_hour)
    else ScheduleLabel(Res.string.worker_repeats_every_hours, hours)
}

@Composable
internal fun scheduleText(model: WorkerInfoModel): String {
    val label = scheduleLabel(model)
    return label.count?.let { stringResource(label.resource, it) } ?: stringResource(label.resource)
}
