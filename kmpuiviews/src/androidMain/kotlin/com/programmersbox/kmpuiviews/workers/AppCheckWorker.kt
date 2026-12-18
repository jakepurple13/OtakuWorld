package com.programmersbox.kmpuiviews.workers

import android.app.NotificationManager
import com.programmersbox.kmpuiviews.telemetry.koinCrashReporter
import android.content.Context
import androidx.core.content.getSystemService
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.programmersbox.kmpuiviews.PlatformGenericInfo
import com.programmersbox.kmpuiviews.domain.AppUpdateRepository
import com.programmersbox.kmpuiviews.utils.NotificationChannels
import com.programmersbox.kmpuiviews.utils.NotificationDslBuilder
import com.programmersbox.kmpuiviews.utils.NotificationLogo
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import org.jetbrains.compose.resources.getString
import otakuworld.kmpuiviews.generated.resources.Res
import otakuworld.kmpuiviews.generated.resources.update_notification_download
import otakuworld.kmpuiviews.generated.resources.update_notification_text
import otakuworld.kmpuiviews.generated.resources.update_notification_title

class AppCheckWorker(
    context: Context,
    workerParams: WorkerParameters,
    private val logo: NotificationLogo,
    private val repository: AppUpdateRepository,
    private val info: PlatformGenericInfo,
) : CoroutineWorker(context, workerParams) {

    override suspend fun doWork(): Result {
        // Literal name: class names are renamed by R8 in release builds
        koinCrashReporter().setKey("last_worker", "AppCheckWorker")
        return try {
            withTimeoutOrNull(60000) { repository.check() }
            val update = repository.promptedUpdate.first()
            koinCrashReporter().log("Current Version: ${update?.updateRealVersion}")
            if (update != null) {
                val appName = applicationContext.applicationInfo
                    .loadLabel(applicationContext.packageManager)
                    .toString()
                val titleText = getString(
                    Res.string.update_notification_title,
                    appName,
                    update.updateRealVersion.orEmpty()
                )
                val bodyText = getString(Res.string.update_notification_text)
                val downloadText = getString(Res.string.update_notification_download)
                val n = NotificationDslBuilder.builder(
                    applicationContext,
                    NotificationChannels.AppUpdate.id,
                    logo.notificationId
                ) {
                    title = titleText
                    message = bodyText
                    autoCancel = true
                    pendingIntent { context -> info.deepLink(context, info.deepLinkAppUpdateUri(false), NOTIFICATION_ID) }
                    addAction {
                        actionTitle = downloadText
                        actionIcon = logo.notificationId
                        pendingActionIntent { context -> info.deepLink(context, info.deepLinkAppUpdateUri(true), NOTIFICATION_ID) }
                    }
                }
                applicationContext.getSystemService<NotificationManager>()?.notify(NOTIFICATION_ID, n)
            }
            Result.success()
        } catch (e: Exception) {
            koinCrashReporter().recordException(e)
            reportRunFailure(e)
            Result.success()
        }
    }

    private companion object {
        const val NOTIFICATION_ID = 12
    }
}
