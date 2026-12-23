package com.programmersbox.kmpuiviews.workers

import android.content.Context
import androidx.work.ListenableWorker
import com.programmersbox.jsextensionloader.JsExtensionUpdateWorker
import com.programmersbox.kmpuiviews.R
import com.programmersbox.supabaseintegration.backup.FullSyncWorker
import org.koin.core.module.Module
import org.koin.core.qualifier.named

/**
 * Adds a [WorkerDisplay] keyed by the worker's class name, which is also the tag WorkManager
 * puts on every request (both stay in step under R8 renaming).
 */
fun Module.workerDisplay(
    workerClass: Class<out ListenableWorker>,
    title: String,
    description: String,
    icon: WorkerIcon,
    allowRunNow: Boolean = false,
) {
    val key = workerClass.name
    single(named(key)) { WorkerDisplay(key, title, description, icon, allowRunNow) }
}

fun Module.kmpWorkerDisplays() {
    workerDisplay(
        UpdateFlowWorker::class.java,
        "Check favorites for updates",
        "Looks for new chapters and episodes on your favorites.",
        WorkerIcon.Update,
        allowRunNow = true,
    )
    workerDisplay(
        SourceUpdateChecker::class.java,
        "Check extensions",
        "Looks for newer versions of installed sources.",
        WorkerIcon.Extension,
        allowRunNow = true,
    )
    workerDisplay(
        AppCheckWorker::class.java,
        "Check for app updates",
        "Looks for a new OtakuWorld release.",
        WorkerIcon.AppUpdate,
        allowRunNow = true,
    )
    workerDisplay(
        ReleaseNotesWorker::class.java,
        "Check release notes",
        "Downloads the latest release notes from GitHub.",
        WorkerIcon.ReleaseNotes,
        allowRunNow = true,
    )
    workerDisplay(
        AppCleanupWorker::class.java,
        "Clean up cache",
        "Removes old images and temp files.",
        WorkerIcon.Cleanup,
        allowRunNow = true,
    )
    workerDisplay(
        LocalToCloudSyncWorker::class.java,
        "Back up to cloud",
        "Pushes favorites and lists to your account.",
        WorkerIcon.CloudUp,
    )
    workerDisplay(
        CloudToLocalSyncWorker::class.java,
        "Restore from cloud",
        "Pulls favorites from your account.",
        WorkerIcon.CloudDown,
    )
    workerDisplay(
        FullSyncWorker::class.java,
        "Full account sync",
        "Reconciles everything with your Supabase account.",
        WorkerIcon.Sync,
        allowRunNow = true,
    )
    workerDisplay(
        DailyOverviewWorker::class.java,
        "Daily overview",
        "Builds yesterday's reading and watching summary.",
        WorkerIcon.Overview,
        allowRunNow = true,
    )
    workerDisplay(
        JsExtensionUpdateWorker::class.java,
        "Check JS extensions",
        "Looks for updates to JavaScript-based sources.",
        WorkerIcon.Extension,
        allowRunNow = true,
    )
    workerDisplay(
        NotifySingleWorker::class.java,
        "Reminder",
        "A notification you scheduled from Notifications.",
        WorkerIcon.Reminder,
    )
    workerDisplay(
        BackupWorker::class.java,
        "Backup to file",
        "Writes your favorites and lists to a file.",
        WorkerIcon.Backup,
    )
    workerDisplay(
        RestoreWorker::class.java,
        "Restore from file",
        "Reads favorites and lists from a backup file.",
        WorkerIcon.Restore,
    )
    workerDisplay(
        DownloadAndInstallWorker::class.java,
        "Download and install",
        "Downloads an update and installs it.",
        WorkerIcon.Install,
    )
    workerDisplay(
        DownloadWorker::class.java,
        "Download update",
        "Downloads an update file.",
        WorkerIcon.Download,
    )
    workerDisplay(
        InstallWorker::class.java,
        "Install update",
        "Installs a downloaded update.",
        WorkerIcon.Install,
    )
    val modelDownload = ModelDownloadWorker::class.java.name
    single(named(modelDownload)) {
        val context = get<Context>()
        WorkerDisplay(
            key = modelDownload,
            title = context.getString(R.string.worker_model_download),
            description = context.getString(R.string.worker_model_download_desc),
            icon = WorkerIcon.Download,
        )
    }
}
