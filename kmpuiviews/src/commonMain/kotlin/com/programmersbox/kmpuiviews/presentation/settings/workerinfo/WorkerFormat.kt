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

@Composable
internal fun scheduleText(model: WorkerInfoModel): String {
    val interval = model.repeatIntervalMillis
    return when {
        interval == null || !model.isPeriodic -> stringResource(Res.string.worker_one_time)
        interval >= 24 * HOUR -> stringResource(Res.string.worker_repeats_daily)
        else -> stringResource(Res.string.worker_repeats_every_hours, (interval / HOUR).toInt().coerceAtLeast(1))
    }
}
