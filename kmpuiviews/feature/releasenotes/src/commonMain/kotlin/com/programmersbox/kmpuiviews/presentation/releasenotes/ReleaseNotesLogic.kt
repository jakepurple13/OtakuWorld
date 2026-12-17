package com.programmersbox.kmpuiviews.presentation.releasenotes

import com.programmersbox.kmpuiviews.releasenotes.ChangeKind
import com.programmersbox.kmpuiviews.releasenotes.ChangelogApp
import com.programmersbox.kmpuiviews.releasenotes.ChangelogEntry
import com.programmersbox.kmpuiviews.releasenotes.ChangelogVersion
import kotlinx.datetime.LocalDate

/** Shared entries plus the ones for [app]; an unknown app (null) sees Shared only. */
fun List<ChangelogEntry>.forApp(app: ChangelogApp?): List<ChangelogEntry> =
    filter { it.app == ChangelogApp.Shared || it.app == app }

fun installedVersionName(versions: List<ChangelogVersion>, appVersion: String, isPrerelease: Boolean): String? =
    if (isPrerelease) {
        versions.firstOrNull { it.isUnreleased }?.name
    } else {
        val name = appVersion.substringBefore('-')
        versions.firstOrNull { it.name == name }?.name
    }

fun kindCounts(entries: List<ChangelogEntry>): Map<ChangeKind, Int> {
    val byKind = entries.groupingBy { it.kind }.eachCount()
    return ChangeKind.entries
        .filter { it != ChangeKind.Other }
        .mapNotNull { kind -> byKind[kind]?.takeIf { it > 0 }?.let { kind to it } }
        .toMap()
}

data class VersionCard(
    val name: String,
    val date: LocalDate?,
    val isUnreleased: Boolean,
    val isInstalled: Boolean,
    val total: Int,
    val counts: Map<ChangeKind, Int>,
)

sealed interface CheckedLabel {
    data object Checking : CheckedLabel
    data object Never : CheckedLabel
    data object JustNow : CheckedLabel
    data class Minutes(val n: Int) : CheckedLabel
    data class Hours(val n: Int) : CheckedLabel
    data class Days(val n: Int) : CheckedLabel
}

fun checkedLabel(fetchedAtMillis: Long?, nowMillis: Long, isRefreshing: Boolean): CheckedLabel {
    if (isRefreshing) return CheckedLabel.Checking
    if (fetchedAtMillis == null) return CheckedLabel.Never
    val minutes = ((nowMillis - fetchedAtMillis) / 60_000L).coerceAtLeast(0).toInt()
    return when {
        minutes < 1 -> CheckedLabel.JustNow
        minutes < 60 -> CheckedLabel.Minutes(minutes)
        minutes < 24 * 60 -> CheckedLabel.Hours(minutes / 60)
        else -> CheckedLabel.Days(minutes / (24 * 60))
    }
}

data class DetailTab(val kind: ChangeKind?, val count: Int)

data class VersionDetail(
    val version: ChangelogVersion,
    val entries: List<ChangelogEntry>,
    val tabs: List<DetailTab>,
    val isInstalled: Boolean,
    val counts: Map<ChangeKind, Int>,
)
