package com.programmersbox.kmpuiviews.presentation.settings.notifications

import com.programmersbox.datastore.MediaCheckerNetworkType.Connected
import com.programmersbox.datastore.MediaCheckerNetworkType.Metered
import com.programmersbox.datastore.MediaCheckerNetworkType.Unmetered
import com.programmersbox.kmpuiviews.repository.WorkInfoKmp
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

class NotificationScheduleTest {

    private val now = Instant.fromEpochMilliseconds(1_764_700_000_000)
    private val zone = TimeZone.UTC

    private fun at(offset: Duration): LocalDateTime = (now + offset).toLocalDateTime(zone)

    private fun work(state: String, next: LocalDateTime = at(0.hours), source: String = "src", progress: Int? = null, max: Int? = null) =
        WorkInfoKmp(state = state, source = source, progress = progress, max = max, nextScheduleTimeMillis = next)

    @Test fun `stepInterval moves between steps`() {
        assertEquals(8, stepInterval(6, up = true))
        assertEquals(4, stepInterval(6, up = false))
    }

    @Test fun `stepInterval clamps at ends`() {
        assertEquals(1, stepInterval(1, up = false))
        assertEquals(24, stepInterval(24, up = true))
    }

    @Test fun `stepInterval snaps off-step values`() {
        assertEquals(6, stepInterval(5, up = true))
        assertEquals(4, stepInterval(5, up = false))
    }

    @Test fun `checksPerDay`() {
        assertEquals(4, checksPerDay(6))
        assertEquals(4, checksPerDay(5))
        assertEquals(1, checksPerDay(24))
    }

    @Test fun `dialHours wraps past midnight`() {
        assertEquals(listOf(20f, 2f, 8f, 14f), dialHours(20f, 6))
    }

    @Test fun `network cycles any wifi mobile`() {
        assertEquals(Unmetered, Connected.nextInCycle())
        assertEquals(Metered, Unmetered.nextInCycle())
        assertEquals(Connected, Metered.nextInCycle())
    }

    @Test fun `nextCheckAt prefers enqueued work`() {
        val result = nextCheckAt(
            scheduled = listOf(work("ENQUEUED", next = at(2.hours))),
            lastStartMillis = (now - 1.hours).toEpochMilliseconds(),
            intervalHours = 6,
            now = now,
            zone = zone,
        )
        assertEquals(at(2.hours), result)
    }

    @Test fun `nextCheckAt falls back to last start plus interval`() {
        val result = nextCheckAt(emptyList(), (now - 1.hours).toEpochMilliseconds(), 6, now, zone)
        assertEquals(at(5.hours), result)
    }

    @Test fun `nextCheckAt ignores past times`() {
        val result = nextCheckAt(
            scheduled = listOf(work("ENQUEUED", next = at((-1).hours))),
            lastStartMillis = (now - 10.hours).toEpochMilliseconds(),
            intervalHours = 6,
            now = now,
            zone = zone,
        )
        assertNull(result)
    }

    @Test fun `nextCheckAt with no start and no work is null`() {
        assertNull(nextCheckAt(emptyList(), 0, 6, now, zone))
    }

    @Test fun `runningProgress prefers manual`() {
        val result = runningProgress(
            manual = listOf(work("RUNNING", source = "manual", progress = 3, max = 12)),
            periodic = listOf(work("RUNNING", source = "periodic", progress = 1, max = 5)),
        )
        assertEquals(CheckProgress("manual", 3, 12), result)
    }

    @Test fun `runningProgress null when nothing runs`() {
        assertNull(runningProgress(listOf(work("ENQUEUED")), listOf(work("SUCCEEDED"))))
    }
}
