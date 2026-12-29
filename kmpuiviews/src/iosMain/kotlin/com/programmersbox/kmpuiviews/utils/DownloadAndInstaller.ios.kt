package com.programmersbox.kmpuiviews.utils

import io.github.vinceglb.filekit.PlatformFile
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/** iOS can't install apps or packages. The entry points are hidden by `PlatformFeatures.selfUpdate` and `packageCatalogs`. */
actual class DownloadAndInstaller {
    actual suspend fun uninstall(packageName: String) {
    }

    actual fun downloadAndInstall(
        url: String,
        destinationPath: String,
        confirmationType: ConfirmationType,
    ): Flow<DownloadAndInstallStatus> = unsupported()

    actual fun download(
        url: String,
        destinationPath: String,
    ): Flow<DownloadAndInstallStatus> = unsupported()

    actual fun install(
        file: PlatformFile,
        confirmationType: ConfirmationType,
    ): Flow<DownloadAndInstallStatus> = unsupported()

    private fun unsupported() = flowOf<DownloadAndInstallStatus>(
        DownloadAndInstallStatus.Error(InstallErrorReason.INCOMPATIBLE, "iOS can't install packages")
    )
}
