package com.programmersbox.kmpuiviews.presentation.settings.notifications

import com.programmersbox.kmpuiviews.domain.updatecheck.FailureKind
import com.programmersbox.kmpuiviews.domain.updatecheck.ItemFailure
import com.programmersbox.kmpuiviews.domain.updatecheck.SourceFailure
import com.programmersbox.kmpuiviews.domain.updatecheck.UpdateCheckReport
import kotlinx.datetime.LocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals

class NotificationActivityTest {

    private val next = LocalDateTime(2026, 12, 2, 15, 12)

    private fun report(
        sources: List<SourceFailure> = emptyList(),
        items: List<ItemFailure> = emptyList(),
        stopped: String? = null,
    ) = UpdateCheckReport(
        startedAt = 100, finishedAt = 200, favoriteCount = 12, checkedCount = 12, updatedCount = 5,
        sourceFailures = sources, itemFailures = items, stoppedEarly = stopped,
    )

    private fun sourceFailure(name: String) = SourceFailure(name, FailureKind.TimedOut, null, "")
    private fun itemFailure(source: String, url: String) =
        ItemFailure(url, "t", "", source, FailureKind.Http, 503, "", false)

    @Test fun `no report gives single no-report entry`() {
        assertEquals(listOf(ActivityEntry.NoReport), activityEntries(null, null, checksOn = true))
    }

    @Test fun `summary then failures then next`() {
        val entries = activityEntries(report(sources = listOf(sourceFailure("A"))), next, checksOn = true)
        assertEquals(
            listOf(
                ActivityEntry.Summary(finishedAt = 200, updated = 5, checked = 12, failed = 0),
                ActivityEntry.SourceFailed(finishedAt = 200, source = "A", kind = FailureKind.TimedOut, httpCode = null),
                ActivityEntry.NextCheck(next),
            ),
            entries,
        )
    }

    @Test fun `source entries capped at three`() {
        val entries = activityEntries(report(sources = listOf("A", "B", "C", "D", "E").map(::sourceFailure)), null, checksOn = true)
        assertEquals(3, entries.count { it is ActivityEntry.SourceFailed })
    }

    @Test fun `item failure sources are listed once`() {
        val entries = activityEntries(report(items = List(3) { itemFailure("S", "u$it") }), null, checksOn = true)
        assertEquals(
            listOf(ActivityEntry.SourceFailed(200, "S", FailureKind.Http, 503)),
            entries.filterIsInstance<ActivityEntry.SourceFailed>(),
        )
    }

    @Test fun `stopped early adds stopped entry`() {
        val entries = activityEntries(report(stopped = "network"), null, checksOn = true)
        assertEquals(ActivityEntry.Stopped(200), entries.last())
    }

    @Test fun `no next entry when checks off`() {
        val entries = activityEntries(report(), next, checksOn = false)
        assertEquals(listOf(ActivityEntry.Summary(200, 5, 12, 0)), entries)
    }

    @Test fun `failedSourceCount merges both lists`() {
        val r = report(sources = listOf(sourceFailure("A")), items = listOf(itemFailure("A", "u1"), itemFailure("B", "u2")))
        assertEquals(2, r.failedSourceCount())
    }
}
