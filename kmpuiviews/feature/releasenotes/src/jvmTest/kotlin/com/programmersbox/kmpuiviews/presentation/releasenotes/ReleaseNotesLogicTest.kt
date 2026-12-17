package com.programmersbox.kmpuiviews.presentation.releasenotes

import com.programmersbox.kmpuiviews.releasenotes.ChangeKind
import com.programmersbox.kmpuiviews.releasenotes.ChangelogApp
import com.programmersbox.kmpuiviews.releasenotes.ChangelogEntry
import com.programmersbox.kmpuiviews.releasenotes.ChangelogPlatform
import com.programmersbox.kmpuiviews.releasenotes.ChangelogText
import com.programmersbox.kmpuiviews.releasenotes.ChangelogVersion
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ReleaseNotesLogicTest {

    private fun entry(app: ChangelogApp, kind: ChangeKind = ChangeKind.New) =
        ChangelogEntry(ChangelogText("x", emptyList(), emptyList()), app, ChangelogPlatform.All, kind)

    private fun version(name: String) = ChangelogVersion(name, null, emptyList(), emptyList(), emptyList())

    @Test
    fun forAppKeepsSharedAndOwnApp() {
        val entries = listOf(
            entry(ChangelogApp.Shared), entry(ChangelogApp.MangaWorld), entry(ChangelogApp.AnimeWorld),
        )
        assertEquals(
            listOf(ChangelogApp.Shared, ChangelogApp.MangaWorld),
            entries.forApp(ChangelogApp.MangaWorld).map { it.app },
        )
    }

    @Test
    fun unknownAppShowsSharedOnly() {
        val entries = listOf(entry(ChangelogApp.Shared), entry(ChangelogApp.MangaWorld))
        assertEquals(listOf(ChangelogApp.Shared), entries.forApp(null).map { it.app })
    }

    @Test
    fun installedIgnoresSuffix() {
        val versions = listOf(version("Unreleased"), version("33.1.0"))
        assertEquals("33.1.0", installedVersionName(versions, "33.1.0-noFirebase", false))
    }

    @Test
    fun installedPrereleaseIsUnreleased() {
        val versions = listOf(version("Unreleased"), version("33.1.0"))
        assertEquals("Unreleased", installedVersionName(versions, "33.1.0", true))
    }

    @Test
    fun installedNoneWhenMissing() {
        assertNull(installedVersionName(listOf(version("33.1.0")), "40.0.0", false))
    }

    @Test
    fun kindCountsSkipOtherAndZero() {
        val entries = listOf(
            entry(ChangelogApp.Shared, ChangeKind.New),
            entry(ChangelogApp.Shared, ChangeKind.New),
            entry(ChangelogApp.Shared, ChangeKind.Other),
        )
        assertEquals(mapOf(ChangeKind.New to 2), kindCounts(entries))
    }

    @Test
    fun checkedLabelBuckets() {
        val now = 10L * 24 * 60 * 60_000
        assertEquals(CheckedLabel.Never, checkedLabel(null, now, false))
        assertEquals(CheckedLabel.Checking, checkedLabel(now, now, true))
        assertEquals(CheckedLabel.JustNow, checkedLabel(now - 30_000, now, false))
        assertEquals(CheckedLabel.Minutes(5), checkedLabel(now - 5 * 60_000, now, false))
        assertEquals(CheckedLabel.Hours(3), checkedLabel(now - 3 * 60 * 60_000, now, false))
        assertEquals(CheckedLabel.Days(2), checkedLabel(now - 2 * 24 * 60 * 60_000, now, false))
    }
}
