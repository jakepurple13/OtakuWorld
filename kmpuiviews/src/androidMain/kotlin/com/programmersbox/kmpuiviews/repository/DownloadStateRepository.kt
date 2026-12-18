package com.programmersbox.kmpuiviews.repository

import android.content.Context
import androidx.core.net.toUri
import androidx.work.WorkManager
import com.programmersbox.kmpuiviews.appVersion
import com.programmersbox.kmpuiviews.domain.AppUpdateStatusStore
import com.programmersbox.kmpuiviews.domain.isCachedApkUsable
import com.programmersbox.kmpuiviews.utils.DownloadAndInstallStatus
import com.programmersbox.kmpuiviews.utils.DownloadAndInstaller
import com.programmersbox.kmpuiviews.workers.DownloadAndInstallWorker
import com.programmersbox.kmpuiviews.workers.DownloadWorker
import com.programmersbox.kmpuiviews.workers.InstallWorker
import com.programmersbox.kmpuiviews.workers.appUpdateTag
import io.github.vinceglb.filekit.PlatformFile
import java.io.File
import java.util.UUID

class DownloadStateRepository(
    private val context: Context,
    private val downloadAndInstaller: DownloadAndInstaller,
    private val statusStore: AppUpdateStatusStore,
) : DownloadStateInterface {
    private val workManager = WorkManager.getInstance(context)
    override val downloadList = DownloadAndInstallWorker.listToDownloads(context)

    override fun cancelDownload(id: String) {
        workManager.cancelWorkById(UUID.fromString(id))
    }

    override fun install(url: String) = downloadAndInstaller.install(
        PlatformFile(File(context.cacheDir, "${url.toUri().lastPathSegment}.apk"))
    )

    override fun downloadAndInstall(url: String) {
        DownloadAndInstallWorker.downloadAndInstall(context, url)
    }

    override fun downloadThenInstall(url: String) {
        DownloadWorker.downloadThenInstall(context, url)
    }

    override fun downloadAndInstallAppUpdate(url: String, targetVersion: String) {
        DownloadAndInstallWorker.downloadAndInstall(context, url, targetVersion)
    }

    override fun installAppUpdate(url: String, targetVersion: String) {
        InstallWorker.install(context, url, targetVersion)
    }

    override fun cancelAppUpdate(url: String) {
        workManager.cancelAllWorkByTag(appUpdateTag(url))
        statusStore.update(url, DownloadAndInstallStatus.Cancelled)
    }

    // Every release is cached under the same name, so a file left from an older update must not count
    override fun hasDownloadedFile(url: String): Boolean {
        val file = File(context.cacheDir, "${url.toUri().lastPathSegment}.apk")
        if (!file.exists()) return false
        val archiveVersion = context.packageManager.getPackageArchiveInfo(file.path, 0)?.versionName
        return isCachedApkUsable(archiveVersion, context.appVersion).also { usable -> if (!usable) file.delete() }
    }
}