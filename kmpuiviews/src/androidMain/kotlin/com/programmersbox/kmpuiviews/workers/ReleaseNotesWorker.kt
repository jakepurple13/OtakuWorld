package com.programmersbox.kmpuiviews.workers

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.programmersbox.kmpuiviews.releasenotes.ReleaseNotesRepository
import com.programmersbox.kmpuiviews.telemetry.koinCrashReporter

class ReleaseNotesWorker(
    context: Context,
    workerParams: WorkerParameters,
    private val repository: ReleaseNotesRepository,
) : CoroutineWorker(context, workerParams) {

    override suspend fun doWork(): Result {
        // Literal name: class names are renamed by R8 in release builds
        koinCrashReporter().setKey("last_worker", "ReleaseNotesWorker")
        return when {
            repository.refresh() -> Result.success()
            runAttemptCount < MAX_ATTEMPTS -> Result.retry()
            else -> Result.failure()
        }
    }

    private companion object {
        const val MAX_ATTEMPTS = 3
    }
}
