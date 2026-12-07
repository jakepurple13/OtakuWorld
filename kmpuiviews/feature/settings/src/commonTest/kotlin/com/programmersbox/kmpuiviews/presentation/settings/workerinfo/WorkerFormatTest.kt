package com.programmersbox.kmpuiviews.presentation.settings.workerinfo

import kotlinx.datetime.LocalDateTime
import otakuworld.kmpuiviews.generated.resources.Res
import otakuworld.kmpuiviews.generated.resources.worker_one_time
import otakuworld.kmpuiviews.generated.resources.worker_repeats_daily
import otakuworld.kmpuiviews.generated.resources.worker_repeats_every_days
import otakuworld.kmpuiviews.generated.resources.worker_repeats_every_hour
import otakuworld.kmpuiviews.generated.resources.worker_repeats_every_hours
import kotlin.test.Test
import kotlin.test.assertEquals
import com.programmersbox.kmpuiviews.workers.WorkerInfoModel

class WorkerFormatTest {
    private val minute = 60_000L
    private val hour = 60 * minute
    private val day = 24 * hour

    private fun model(interval: Long?, periodic: Boolean = true) = WorkerInfoModel(
        id = "1",
        progress = emptyMap(),
        status = "ENQUEUED",
        nextScheduleTimeMillis = LocalDateTime(2026, 1, 1, 0, 0),
        tags = emptySet(),
        isPeriodic = periodic,
        workerName = "w",
        repeatIntervalMillis = interval,
    )

    @Test
    fun `duration under an hour shows minutes and seconds`() {
        assertEquals("5m 03s", formatDuration(5 * minute + 3_000))
    }

    @Test
    fun `duration under a day shows hours and minutes`() {
        assertEquals("2h 14m", formatDuration(2 * hour + 14 * minute))
    }

    @Test
    fun `duration of a day or more shows days and hours`() {
        assertEquals("6d 23h", formatDuration(6 * day + 23 * hour + 59 * minute))
        assertEquals("1d 0h", formatDuration(day))
    }

    @Test
    fun `one time work`() {
        assertEquals(ScheduleLabel(Res.string.worker_one_time), scheduleLabel(model(null)))
        assertEquals(ScheduleLabel(Res.string.worker_one_time), scheduleLabel(model(hour, periodic = false)))
    }

    @Test
    fun `hour intervals use singular for one hour`() {
        assertEquals(ScheduleLabel(Res.string.worker_repeats_every_hour), scheduleLabel(model(hour)))
        assertEquals(ScheduleLabel(Res.string.worker_repeats_every_hours, 6), scheduleLabel(model(6 * hour)))
    }

    @Test
    fun `whole days use day wording`() {
        assertEquals(ScheduleLabel(Res.string.worker_repeats_daily), scheduleLabel(model(day)))
        assertEquals(ScheduleLabel(Res.string.worker_repeats_every_days, 7), scheduleLabel(model(7 * day)))
    }

    @Test
    fun `non whole days fall back to hours`() {
        assertEquals(ScheduleLabel(Res.string.worker_repeats_every_hours, 36), scheduleLabel(model(36 * hour)))
    }
}
