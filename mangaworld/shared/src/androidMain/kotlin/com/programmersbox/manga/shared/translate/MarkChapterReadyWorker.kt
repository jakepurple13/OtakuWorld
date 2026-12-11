package com.programmersbox.manga.shared.translate

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.OneTimeWorkRequest
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import org.koin.core.component.KoinComponent
import org.koin.core.component.get

/**
 * Runs in the chapter's download queue after its download: moves the request to the ready part
 * of the FIFO and starts the runner unless one is draining it. A failed download fails this
 * work, so the chapter never becomes ready.
 */
class MarkChapterReadyWorker(
    context: Context,
    workerParams: WorkerParameters,
) : CoroutineWorker(context, workerParams), KoinComponent {

    override suspend fun doWork(): Result {
        val runId = inputData.getString(KEY_RUN_ID) ?: return Result.failure()
        val start = get<ChapterTranslateStore>().edit {
            // A cancelled request is gone from the FIFO: nothing to do.
            val entry = entries.find { it.runId == runId } ?: return@edit false
            if (entry.phase == QueuePhase.Downloading) update(runId) { copy(phase = QueuePhase.Queued) }
            // Already Queued when a previous attempt died before starting the runner: start it now (idempotent).
            !runnerActive
        }
        if (start) TranslateChapterWorker.enqueueRunner(applicationContext, unmetered = false, requiresCharging = inputData.getBoolean(KEY_CHARGING, false))
        return Result.success()
    }

    companion object {
        private const val KEY_RUN_ID = "runId"
        private const val KEY_CHARGING = "requiresCharging"

        fun request(runId: String, requiresCharging: Boolean, tags: List<String>): OneTimeWorkRequest =
            OneTimeWorkRequestBuilder<MarkChapterReadyWorker>()
                .setInputData(workDataOf(KEY_RUN_ID to runId, KEY_CHARGING to requiresCharging))
                .apply { tags.forEach(::addTag) }
                .build()
    }
}
