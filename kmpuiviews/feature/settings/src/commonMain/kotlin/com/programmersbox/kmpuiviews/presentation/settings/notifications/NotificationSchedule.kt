package com.programmersbox.kmpuiviews.presentation.settings.notifications

import com.programmersbox.datastore.MediaCheckerNetworkType
import com.programmersbox.kmpuiviews.repository.WorkInfoKmp
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

/** Hours the stepper moves between. The old slider allowed any 1–24, so stored values can sit between steps. */
val IntervalSteps: List<Long> = listOf(1, 2, 3, 4, 6, 8, 12, 24)

/** Next higher (or lower) step from [current], clamped to the first and last step. */
fun stepInterval(current: Long, up: Boolean): Long =
    if (up) IntervalSteps.firstOrNull { it > current } ?: IntervalSteps.last()
    else IntervalSteps.lastOrNull { it < current } ?: IntervalSteps.first()

fun checksPerDay(intervalHours: Long): Int = (24 / intervalHours.coerceAtLeast(1)).toInt().coerceAtLeast(1)

/** Hour of day (0 until 24) for each check in the next 24 hours, starting at [firstHour]. */
fun dialHours(firstHour: Float, intervalHours: Long): List<Float> =
    List(checksPerDay(intervalHours)) { k -> (firstHour + k * intervalHours) % 24f }

/** Any → Wi‑Fi → Mobile → Any. */
fun MediaCheckerNetworkType.nextInCycle(): MediaCheckerNetworkType = when (this) {
    MediaCheckerNetworkType.Connected -> MediaCheckerNetworkType.Unmetered
    MediaCheckerNetworkType.Unmetered -> MediaCheckerNetworkType.Metered
    MediaCheckerNetworkType.Metered -> MediaCheckerNetworkType.Connected
}

/**
 * The next periodic check: the scheduled (ENQUEUED) work's time, else the last start plus the interval.
 * Null when neither is after [now]. A [lastStartMillis] of 0 or less means no check has started yet.
 */
fun nextCheckAt(
    scheduled: List<WorkInfoKmp>,
    lastStartMillis: Long,
    intervalHours: Long,
    now: Instant,
    zone: TimeZone,
): LocalDateTime? {
    scheduled
        .firstOrNull { it.state == "ENQUEUED" }
        ?.nextScheduleTimeMillis
        ?.takeIf { it.toInstant(zone) > now }
        ?.let { return it }

    if (lastStartMillis <= 0) return null
    val fromLast = Instant.fromEpochMilliseconds(lastStartMillis) + intervalHours.hours
    return fromLast.takeIf { it > now }?.toLocalDateTime(zone)
}

data class CheckProgress(val label: String, val progress: Int?, val max: Int?)

/** The running check, preferring a manual one over the periodic one. */
fun runningProgress(manual: List<WorkInfoKmp>, periodic: List<WorkInfoKmp>): CheckProgress? =
    (manual + periodic)
        .firstOrNull { it.state == "RUNNING" }
        ?.let { CheckProgress(it.source, it.progress, it.max) }
