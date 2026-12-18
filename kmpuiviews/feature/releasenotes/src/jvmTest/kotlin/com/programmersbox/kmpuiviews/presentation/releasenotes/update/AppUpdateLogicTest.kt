package com.programmersbox.kmpuiviews.presentation.releasenotes.update

import com.programmersbox.kmpuiviews.releasenotes.ChangeKind
import com.programmersbox.kmpuiviews.releasenotes.ChangelogApp
import com.programmersbox.kmpuiviews.releasenotes.ChangelogEntry
import com.programmersbox.kmpuiviews.releasenotes.ChangelogPlatform
import com.programmersbox.kmpuiviews.releasenotes.ChangelogText
import com.programmersbox.kmpuiviews.releasenotes.ChangelogVersion
import com.programmersbox.kmpuiviews.utils.DownloadAndInstallStatus
import com.programmersbox.kmpuiviews.utils.InstallErrorReason
import kotlin.test.Test
import kotlin.test.assertEquals

class AppUpdateLogicTest {

    private fun entry(
        text: String,
        kind: ChangeKind = ChangeKind.New,
        app: ChangelogApp = ChangelogApp.Shared,
        platform: ChangelogPlatform = ChangelogPlatform.All,
    ) = ChangelogEntry(ChangelogText(text, emptyList(), emptyList()), app, platform, kind)

    private fun version(name: String, vararg entries: ChangelogEntry) =
        ChangelogVersion(name, null, emptyList(), emptyList(), entries.toList())

    private val versions = listOf(
        version("Unreleased", entry("u")),
        version("34.0.0", entry("a")),
        version("33.1.0", entry("b")),
        version("33.0.0", entry("c")),
        version("32.1.0", entry("d")),
    )

    @Test
    fun updateNotesSkipsUnreleasedAndOutOfRange() {
        assertEquals(
            listOf("34.0.0", "33.1.0", "33.0.0"),
            updateNotes(versions, "32.1.0", "34.0.0", ChangelogApp.MangaWorld).map { it.name },
        )
    }

    @Test
    fun updateNotesFiltersAppAndDesktop() {
        val v = listOf(
            version(
                "34.0.0",
                entry("shared"),
                entry("manga", app = ChangelogApp.MangaWorld),
                entry("anime", app = ChangelogApp.AnimeWorld),
                entry("desktop", platform = ChangelogPlatform.Desktop),
            ),
        )
        val texts = updateNotes(v, "33.0.0", "34.0.0", ChangelogApp.MangaWorld)
            .single().groups.flatMap { it.second }.map { it.body.text }
        assertEquals(listOf("shared", "manga"), texts)
    }

    @Test
    fun updateNotesGroupsInKindOrder() {
        val v = listOf(version("34.0.0", entry("f", ChangeKind.Fixed), entry("n", ChangeKind.New)))
        assertEquals(
            listOf(ChangeKind.New, ChangeKind.Fixed),
            updateNotes(v, "33.0.0", "34.0.0", null).single().groups.map { it.first },
        )
    }

    @Test
    fun updateNotesHandlesSuffixedInstalled() {
        assertEquals(
            listOf("34.0.0"),
            updateNotes(versions, "33.1.0-noFirebase", "34.0.0", null).map { it.name },
        )
    }

    @Test
    fun updateNotesDropsVersionsWithNoVisibleEntries() {
        val v = listOf(
            version("34.0.0", entry("desktop", platform = ChangelogPlatform.Desktop)),
            version("33.1.0", entry("anime", app = ChangelogApp.AnimeWorld)),
            version("33.0.0", entry("kept")),
        )
        assertEquals(listOf("33.0.0"), updateNotes(v, "32.0.0", "34.0.0", ChangelogApp.MangaWorld).map { it.name })
    }

    @Test
    fun noOfferWhileCheckingIsChecking() = assertEquals(
        UpdatePhase.Checking,
        phaseFor(null, hasFile = false, upToDate = true, userCancelled = false, checking = true),
    )

    @Test
    fun noOfferAfterFailedCheckIsCheckFailed() = assertEquals(
        UpdatePhase.CheckFailed,
        phaseFor(null, hasFile = false, upToDate = true, userCancelled = false, checking = false, checkFailed = true),
    )

    @Test
    fun downloadingPermissionAndCancelledStatusesMap() {
        assertEquals(UpdatePhase.Downloading(.3f), phaseFor(DownloadAndInstallStatus.Downloading(.3f), false, false, false))
        assertEquals(UpdatePhase.PermissionRequired, phaseFor(DownloadAndInstallStatus.PermissionRequired, false, false, false))
        assertEquals(UpdatePhase.Cancelled, phaseFor(DownloadAndInstallStatus.Cancelled, true, false, false))
    }

    @Test
    fun updateNotesNullVersionsIsEmpty() = assertEquals(emptyList(), updateNotes(null, "1.0.0", "2.0.0", null))

    @Test
    fun userCancelShowsIdleNotError() = assertEquals(
        UpdatePhase.Idle,
        phaseFor(DownloadAndInstallStatus.Error(InstallErrorReason.UNKNOWN, "x"), false, false, userCancelled = true),
    )

    @Test
    fun fileOnDiskWithNoStatusIsCancelled() =
        assertEquals(UpdatePhase.Cancelled, phaseFor(null, hasFile = true, upToDate = false, userCancelled = false))

    @Test
    fun storeCancelledWithoutFileIsIdle() =
        assertEquals(UpdatePhase.Idle, phaseFor(DownloadAndInstallStatus.Cancelled, hasFile = false, upToDate = false, userCancelled = false))

    @Test
    fun noStatusNoFileIsIdle() =
        assertEquals(UpdatePhase.Idle, phaseFor(null, hasFile = false, upToDate = false, userCancelled = false))

    @Test
    fun upToDateWins() =
        assertEquals(UpdatePhase.UpToDate, phaseFor(DownloadAndInstallStatus.Downloading(.5f), true, true, false))

    @Test
    fun pendingIsWaiting() = assertEquals(
        UpdatePhase.WaitingForConfirmation,
        phaseFor(DownloadAndInstallStatus.PendingUserAction, false, false, false),
    )

    @Test
    fun genericErrorWithoutFileIsDownloadFailed() = assertEquals(
        UpdatePhase.DownloadFailed("boom"),
        phaseFor(DownloadAndInstallStatus.Error(InstallErrorReason.GENERIC, "boom"), false, false, false),
    )

    @Test
    fun genericErrorWithFileIsInstallFailed() = assertEquals(
        UpdatePhase.InstallFailed(InstallErrorReason.GENERIC, "boom"),
        phaseFor(DownloadAndInstallStatus.Error(InstallErrorReason.GENERIC, "boom"), true, false, false),
    )

    @Test
    fun conflictIsInstallFailed() = assertEquals(
        UpdatePhase.InstallFailed(InstallErrorReason.CONFLICT, "sig"),
        phaseFor(DownloadAndInstallStatus.Error(InstallErrorReason.CONFLICT, "sig"), false, false, false),
    )

    @Test
    fun downloadedAndInstalledMapToInstalling() {
        assertEquals(UpdatePhase.Installing, phaseFor(DownloadAndInstallStatus.Downloaded, false, false, false))
        assertEquals(UpdatePhase.Installing, phaseFor(DownloadAndInstallStatus.Installed, false, false, false))
    }
}
