package com.programmersbox.kmpuiviews.presentation.settings.notifications

import com.programmersbox.kmpuiviews.domain.updatecheck.FailureKind
import com.programmersbox.kmpuiviews.domain.updatecheck.UpdateCheckReport
import kotlinx.datetime.LocalDateTime

/** One line of the Activity log on the notification settings screen. */
sealed interface ActivityEntry {
    data class Summary(val finishedAt: Long, val updated: Int, val checked: Int, val failed: Int) : ActivityEntry
    data class SourceFailed(val finishedAt: Long, val source: String, val kind: FailureKind, val httpCode: Int?) : ActivityEntry
    data class Stopped(val finishedAt: Long) : ActivityEntry
    data class NextCheck(val at: LocalDateTime) : ActivityEntry
    data object NoReport : ActivityEntry
}

private const val MaxSourceEntries = 3

fun activityEntries(report: UpdateCheckReport?, nextCheck: LocalDateTime?, checksOn: Boolean): List<ActivityEntry> = buildList {
    if (report == null) {
        add(ActivityEntry.NoReport)
    } else {
        add(ActivityEntry.Summary(report.finishedAt, report.updatedCount, report.checkedCount, report.itemFailures.size))
        val sources = report.sourceFailures.map { ActivityEntry.SourceFailed(report.finishedAt, it.source, it.kind, it.httpCode) } +
            report.itemFailures.map { ActivityEntry.SourceFailed(report.finishedAt, it.source, it.kind, it.httpCode) }
        addAll(sources.distinctBy { it.source }.take(MaxSourceEntries))
        if (report.stoppedEarly != null) add(ActivityEntry.Stopped(report.finishedAt))
    }
    if (checksOn && nextCheck != null) add(ActivityEntry.NextCheck(nextCheck))
}

/** Distinct sources that failed outright or had an item fail. */
fun UpdateCheckReport.failedSourceCount(): Int =
    (sourceFailures.map { it.source } + itemFailures.map { it.source }).distinct().size
