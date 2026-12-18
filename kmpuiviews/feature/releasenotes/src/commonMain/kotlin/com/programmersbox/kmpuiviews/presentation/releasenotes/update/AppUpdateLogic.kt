package com.programmersbox.kmpuiviews.presentation.releasenotes.update

import com.programmersbox.kmpuiviews.domain.AppUpdate
import com.programmersbox.kmpuiviews.presentation.releasenotes.forApp
import com.programmersbox.kmpuiviews.releasenotes.ChangeKind
import com.programmersbox.kmpuiviews.releasenotes.ChangelogApp
import com.programmersbox.kmpuiviews.releasenotes.ChangelogEntry
import com.programmersbox.kmpuiviews.releasenotes.ChangelogPlatform
import com.programmersbox.kmpuiviews.releasenotes.ChangelogVersion
import com.programmersbox.kmpuiviews.utils.DownloadAndInstallStatus
import com.programmersbox.kmpuiviews.utils.InstallErrorReason
import kotlinx.datetime.LocalDate

data class UpdateNotesVersion(
    val name: String,
    val date: LocalDate?,
    val groups: List<Pair<ChangeKind, List<ChangelogEntry>>>,
)

sealed interface UpdatePhase {
    /** No offer yet and a check is running or has not finished. */
    data object Checking : UpdatePhase

    /** No offer, nothing running, and the last check could not reach the server. */
    data object CheckFailed : UpdatePhase

    /** A completed check found nothing newer. */
    data object UpToDate : UpdatePhase
    data object Idle : UpdatePhase
    data class Downloading(val fraction: Float) : UpdatePhase
    data class DownloadFailed(val message: String) : UpdatePhase
    data object PermissionRequired : UpdatePhase
    data object WaitingForConfirmation : UpdatePhase
    data object Installing : UpdatePhase

    /** The APK is kept, so the screen offers "Install · already downloaded". */
    data object Cancelled : UpdatePhase
    data class InstallFailed(val reason: InstallErrorReason, val message: String) : UpdatePhase
}

data class AppUpdateUiState(
    val installedVersion: String,
    val offeredVersion: String?,
    val releaseDate: LocalDate?,
    val sizeBytes: Long?,
    val isChecking: Boolean,
    val lastCheckedMillis: Long?,
    val skipped: Boolean,
    val notes: List<UpdateNotesVersion>,
    val notesAvailable: Boolean,
    val phase: UpdatePhase,
)

/** Versions newer than [installed], up to and including [offered]; never Unreleased. */
fun updateNotes(
    versions: List<ChangelogVersion>?,
    installed: String,
    offered: String,
    app: ChangelogApp?,
): List<UpdateNotesVersion> {
    val from = installed.substringBefore('-')
    val to = offered.substringBefore('-')
    return versions.orEmpty()
        .filter { !it.isUnreleased }
        .filter {
            AppUpdate.checkForUpdate(from, it.name) && (it.name == to || AppUpdate.checkForUpdate(it.name, to))
        }
        .map { version ->
            val entries = version.entries.forApp(app).filter { it.platform != ChangelogPlatform.Desktop }
            val byKind = entries.groupBy { it.kind }
            UpdateNotesVersion(
                name = version.name,
                date = version.date,
                groups = ChangeKind.entries.mapNotNull { kind -> byKind[kind]?.let { kind to it } },
            )
        }
        .filter { it.groups.isNotEmpty() }
}

private val installFailureReasons = setOf(
    InstallErrorReason.BLOCKED,
    InstallErrorReason.CONFLICT,
    InstallErrorReason.INCOMPATIBLE,
    InstallErrorReason.INVALID,
    InstallErrorReason.STORAGE,
)

fun phaseFor(
    status: DownloadAndInstallStatus?,
    hasFile: Boolean,
    upToDate: Boolean,
    userCancelled: Boolean,
    /** Only matters with no offer ([upToDate]): a check is running or never finished. */
    checking: Boolean = false,
    checkFailed: Boolean = false,
): UpdatePhase = when {
    upToDate && checking -> UpdatePhase.Checking
    upToDate && checkFailed -> UpdatePhase.CheckFailed
    upToDate -> UpdatePhase.UpToDate
    userCancelled && (status is DownloadAndInstallStatus.Error || status is DownloadAndInstallStatus.Downloading) ->
        UpdatePhase.Idle

    status == null -> if (hasFile) UpdatePhase.Cancelled else UpdatePhase.Idle
    else -> when (status) {
        is DownloadAndInstallStatus.Downloading -> UpdatePhase.Downloading(status.progress)
        DownloadAndInstallStatus.Downloaded, DownloadAndInstallStatus.Installing -> UpdatePhase.Installing
        DownloadAndInstallStatus.PendingUserAction -> UpdatePhase.WaitingForConfirmation
        DownloadAndInstallStatus.PermissionRequired -> UpdatePhase.PermissionRequired
        DownloadAndInstallStatus.Installed -> UpdatePhase.Installing
        DownloadAndInstallStatus.Cancelled -> if (hasFile) UpdatePhase.Cancelled else UpdatePhase.Idle
        is DownloadAndInstallStatus.Error -> when {
            status.reason in installFailureReasons || hasFile -> UpdatePhase.InstallFailed(status.reason, status.message)
            else -> UpdatePhase.DownloadFailed(status.message)
        }
    }
}
