package com.programmersbox.kmpuiviews.workers

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.content.Context
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequest
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.programmersbox.kmpuiviews.domain.aimodel.AiModelId
import com.programmersbox.kmpuiviews.domain.aimodel.DownloadError
import com.programmersbox.kmpuiviews.domain.aimodel.DownloadJob
import com.programmersbox.kmpuiviews.domain.aimodel.DownloadState
import com.programmersbox.kmpuiviews.domain.aimodel.ModelCatalog
import com.programmersbox.kmpuiviews.domain.aimodel.ModelDownloader
import com.programmersbox.kmpuiviews.domain.aimodel.ModelSpec
import com.programmersbox.kmpuiviews.telemetry.koinAnalytics
import com.programmersbox.kmpuiviews.telemetry.koinCrashReporter
import com.programmersbox.kmpuiviews.utils.NotificationChannels
import com.programmersbox.kmpuiviews.utils.NotificationLogo
import com.programmersbox.telemetry.events.AiModelInstalled
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.getString
import otakuworld.kmpuiviews.generated.resources.Res
import otakuworld.kmpuiviews.generated.resources.ai_download_title
import otakuworld.kmpuiviews.generated.resources.ai_import_cancel
import otakuworld.kmpuiviews.generated.resources.ai_import_checking
import otakuworld.kmpuiviews.generated.resources.ai_model_qwen3
import otakuworld.kmpuiviews.generated.resources.ai_model_qwen3_light
import java.text.NumberFormat
import java.util.concurrent.TimeUnit

/** Runs one [ModelDownloader.install]. A restarted job goes on from what is on disk. */
class ModelDownloadWorker(
    context: Context,
    workerParams: WorkerParameters,
    private val downloader: ModelDownloader,
    private val logo: NotificationLogo,
) : CoroutineWorker(context, workerParams) {

    private val spec: ModelSpec? = AiModelId.entries
        .firstOrNull { it.name == inputData.getString(KEY_MODEL) }
        ?.let(ModelCatalog::spec)
    private val notificationId = NOTIFICATION_ID + (spec?.id?.ordinal ?: 0)

    override suspend fun doWork(): Result {
        // Literal name: class names are renamed by R8 in release builds
        koinCrashReporter().setKey("last_worker", "ModelDownloadWorker")
        val spec = spec ?: return Result.failure()
        return try {
            val foreground = runCatching { setForeground(getForegroundInfo()) }.exceptionOrNull()
            if (foreground is CancellationException) throw foreground
            // Android then stops the job after about 10 minutes, and the next run goes on from there.
            if (foreground != null) Log.w(TAG, "Could not start foreground download", foreground)

            download(spec)
        } catch (e: CancellationException) {
            withContext(NonCancellable) { if (wasCancelled()) downloader.discard(spec) }
            throw e
        } catch (e: Exception) {
            koinCrashReporter().recordException(e)
            if (runAttemptCount < MAX_RETRIES) Result.retry()
            else Result.failure(workDataOf(KEY_ERROR to DownloadError.Unavailable.name))
        } finally {
            NotificationManagerCompat.from(applicationContext).cancel(notificationId)
        }
    }

    private suspend fun download(spec: ModelSpec): Result {
        val texts = texts(spec)
        var last: DownloadState? = null
        val installed = downloader.install(spec) { state ->
            last = state
            when (state) {
                is DownloadState.Running -> {
                    setProgressAsync(workDataOf(KEY_DONE to state.done))
                    notify(texts.progress(state))
                }

                DownloadState.Checking -> {
                    setProgressAsync(workDataOf(KEY_CHECKING to true))
                    notify(texts.checking())
                }

                is DownloadState.Failed, DownloadState.WaitingForWifi -> Unit
            }
        }
        val error = (last as? DownloadState.Failed)?.reason
        return when {
            installed -> {
                runCatching { koinAnalytics().log(AiModelInstalled(engine = "local", via = AiModelInstalled.DOWNLOAD)) }
                Result.success()
            }

            error == DownloadError.Network -> Result.retry()
            error != null -> Result.failure(workDataOf(KEY_ERROR to error.name))
            // Waits for the user, or the model was removed
            else -> Result.success()
        }
    }

    /** By the user, also from the notification. Any other stop is followed by another run. */
    private suspend fun wasCancelled(): Boolean =
        WorkManager.getInstance(applicationContext).getWorkInfoByIdFlow(id).first()?.state == WorkInfo.State.CANCELLED

    override suspend fun getForegroundInfo(): ForegroundInfo {
        val notification = texts(spec ?: ModelCatalog.qwen3).progress(null)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(notificationId, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(notificationId, notification)
        }
    }

    private suspend fun texts(spec: ModelSpec): Texts {
        val name = getString(if (spec.id == AiModelId.Qwen3Light) Res.string.ai_model_qwen3_light else Res.string.ai_model_qwen3)
        return Texts(
            title = getString(Res.string.ai_download_title, name),
            checking = getString(Res.string.ai_import_checking),
            cancel = getString(Res.string.ai_import_cancel),
        )
    }

    /** Read up front, because progress arrives where nothing can suspend. */
    private inner class Texts(private val title: String, private val checking: String, private val cancel: String) {
        fun progress(state: DownloadState.Running?): Notification {
            val percent = state?.run { (done * 100 / total).toInt() } ?: 0
            return build(NumberFormat.getPercentInstance().format(percent / 100.0), percent, indeterminate = state == null)
        }

        fun checking() = build(checking, 0, indeterminate = true)

        private fun build(text: String, percent: Int, indeterminate: Boolean): Notification =
            NotificationCompat.Builder(applicationContext, NotificationChannels.Download.id)
                .setSmallIcon(logo.notificationId)
                .setContentTitle(title)
                .setContentText(text)
                .setProgress(100, percent, indeterminate)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .addAction(
                    android.R.drawable.ic_delete,
                    cancel,
                    WorkManager.getInstance(applicationContext).createCancelPendingIntent(id),
                )
                .build()
    }

    @SuppressLint("MissingPermission")
    private fun notify(notification: Notification) {
        if (
            ContextCompat.checkSelfPermission(applicationContext, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) return
        NotificationManagerCompat.from(applicationContext).notify(notificationId, notification)
    }

    companion object {
        private const val TAG = "ModelDownloadWorker"
        private const val NOTIFICATION_ID = 480_020

        /** After this many runs, an error nobody expected is final. Runs that lost their connection count too, but are always retried. */
        private const val MAX_RETRIES = 5
        private const val KEY_MODEL = "model"
        private const val KEY_DONE = "done"
        private const val KEY_CHECKING = "checking"
        private const val KEY_ERROR = "error"

        fun workName(id: AiModelId) = "ai-model-$id"

        fun request(id: AiModelId, allowMetered: Boolean): OneTimeWorkRequest =
            OneTimeWorkRequestBuilder<ModelDownloadWorker>()
                .setInputData(workDataOf(KEY_MODEL to id.name))
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(if (allowMetered) NetworkType.CONNECTED else NetworkType.UNMETERED)
                        .build()
                )
                .build()

        fun jobOf(info: WorkInfo) = DownloadJob(
            status = when (info.state) {
                WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED -> DownloadJob.Status.Waiting
                WorkInfo.State.RUNNING -> DownloadJob.Status.Running
                WorkInfo.State.FAILED -> DownloadJob.Status.Failed
                WorkInfo.State.SUCCEEDED, WorkInfo.State.CANCELLED -> DownloadJob.Status.Ended
            },
            wifiOnly = info.constraints.requiredNetworkType == NetworkType.UNMETERED,
            // A job Android stopped has a reason. One that asked for another try has none.
            retrying = info.runAttemptCount > 0 && info.stopReason == WorkInfo.STOP_REASON_NOT_STOPPED,
            checking = info.progress.getBoolean(KEY_CHECKING, false),
            done = info.progress.getLong(KEY_DONE, -1).takeIf { it >= 0 },
            error = info.outputData.getString(KEY_ERROR)?.let { name -> DownloadError.entries.firstOrNull { it.name == name } },
        )
    }
}
