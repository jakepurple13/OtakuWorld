package com.programmersbox.kmpuiviews.utils

import io.github.vinceglb.filekit.PlatformFile
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.flow.transformWhile
import kotlinx.serialization.Serializable
import kotlin.time.Duration

expect class DownloadAndInstaller {
    suspend fun uninstall(packageName: String)

    fun downloadAndInstall(
        url: String,
        destinationPath: String = "",
        confirmationType: ConfirmationType = ConfirmationType.DEFERRED,
    ): Flow<DownloadAndInstallStatus>

    fun download(
        url: String,
        destinationPath: String = "",
    ): Flow<DownloadAndInstallStatus>

    fun install(
        file: PlatformFile,
        confirmationType: ConfirmationType = ConfirmationType.DEFERRED,
    ): Flow<DownloadAndInstallStatus>
}

/** Ends with [DownloadAndInstallStatus.Cancelled] if the user hasn't answered [after] being asked. */
@OptIn(ExperimentalCoroutinesApi::class)
fun Flow<DownloadAndInstallStatus>.cancelUnanswered(after: Duration): Flow<DownloadAndInstallStatus> =
    transformLatest {
        emit(it)
        if (it == DownloadAndInstallStatus.PendingUserAction) {
            delay(after)
            emit(DownloadAndInstallStatus.Cancelled)
        }
    }.transformWhile {
        emit(it)
        it != DownloadAndInstallStatus.Cancelled
    }

@Serializable
sealed class DownloadAndInstallStatus {
    @Serializable
    data class Downloading(val progress: Float) : DownloadAndInstallStatus()

    @Serializable
    data object Downloaded : DownloadAndInstallStatus()

    @Serializable
    data object Installing : DownloadAndInstallStatus()

    @Serializable
    data object PendingUserAction : DownloadAndInstallStatus()

    @Serializable
    data object PermissionRequired : DownloadAndInstallStatus()

    @Serializable
    data object Installed : DownloadAndInstallStatus()

    @Serializable
    data object Cancelled : DownloadAndInstallStatus()

    @Serializable
    data class Error(val reason: InstallErrorReason, val message: String) : DownloadAndInstallStatus()
}

@Serializable
enum class InstallErrorReason {
    BLOCKED, CONFLICT, INCOMPATIBLE, INVALID, STORAGE, GENERIC, UNKNOWN,
}

enum class ConfirmationType {
    IMMEDIATE,
    DEFERRED
}