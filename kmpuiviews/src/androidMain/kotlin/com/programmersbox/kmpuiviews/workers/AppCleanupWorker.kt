package com.programmersbox.kmpuiviews.workers

import android.content.Context
import com.programmersbox.kmpuiviews.telemetry.koinCrashReporter
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.google.firebase.perf.trace
import com.programmersbox.kmpuiviews.repository.WorkRunHistory
import kotlinx.coroutines.CancellationException
import org.koin.core.context.GlobalContext
import java.util.concurrent.TimeUnit

class AppCleanupWorker(
    context: Context,
    workerParams: WorkerParameters,
) : CoroutineWorker(context, workerParams) {
    override suspend fun doWork(): Result = trace("app_cleanup") {
        // Literal name: class names are renamed by R8 in release builds
        koinCrashReporter().setKey("last_worker", "AppCleanupWorker")
        koinCrashReporter().log("Starting App Cleanup")
        var count = 0
        runCatching {
            applicationContext
                .cacheDir
                ?.listFiles { file -> file.extension == "apk" }
                ?.forEach {
                    count++
                    incrementMetric("appCleaning", 1)
                    it.delete()
                }
        }
            .also { koinCrashReporter().log("Deleted $count files") }
            .onFailure { reportRunFailure(it) }
            .also { pruneRunHistory() }
            .workerReturn()
    }

    private suspend fun pruneRunHistory() {
        try {
            GlobalContext.get().get<WorkRunHistory>().pruneIfDue(System.currentTimeMillis())
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
        }
    }

    companion object {
        fun setupWorker(workManager: WorkManager) {
            workManager.enqueueUniquePeriodicWork(
                "appCleanup",
                ExistingPeriodicWorkPolicy.UPDATE,
                PeriodicWorkRequestBuilder<AppCleanupWorker>(
                    repeatInterval = 1,
                    repeatIntervalTimeUnit = TimeUnit.DAYS
                ).build()
            )
        }
    }
}