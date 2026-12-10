package com.programmersbox.kmpuiviews.workers

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.programmersbox.kmpuiviews.downloads.DownloadSidecarRoots
import com.programmersbox.kmpuiviews.downloads.DownloadSidecars
import com.programmersbox.kmpuiviews.telemetry.koinCrashReporter
import org.koin.core.component.KoinComponent
import java.io.File

/** Deletes download sidecars whose chapter pages or video are gone. */
class OrphanSidecarWorker(
    context: Context,
    workerParams: WorkerParameters,
) : CoroutineWorker(context, workerParams), KoinComponent {
    override suspend fun doWork(): Result {
        // Literal name: class names are renamed by R8 in release builds
        koinCrashReporter().setKey("last_worker", "OrphanSidecarWorker")
        val roots = getKoin().getOrNull<DownloadSidecarRoots>() ?: return Result.success()
        // Unreadable roots (no storage access) are skipped by the sweep
        runCatching { DownloadSidecars.sweep(roots.roots().map(::File), roots.companions()) }
        return Result.success()
    }
}
