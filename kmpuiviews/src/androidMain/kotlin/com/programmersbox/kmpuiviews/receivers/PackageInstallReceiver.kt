package com.programmersbox.kmpuiviews.receivers

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import com.programmersbox.kmpextensionloader.SourceLoader
import com.programmersbox.kmpuiviews.repository.InstallStatusRepository
import com.programmersbox.kmpuiviews.telemetry.koinAnalytics
import com.programmersbox.kmpuiviews.utils.DownloadAndInstaller
import com.programmersbox.kmpuiviews.utils.PackageInstallEngine
import com.programmersbox.telemetry.events.ExtensionInstallFailed
import com.programmersbox.kmpuiviews.utils.DownloadAndInstallStatus
import com.programmersbox.kmpuiviews.utils.InstallErrorReason
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.launch
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

class PackageInstallReceiver : BroadcastReceiver(), KoinComponent {

    private val installStatusRepository: InstallStatusRepository by inject()
    private val sourceLoader: SourceLoader by inject()
    private val downloadAndInstaller: DownloadAndInstaller by inject()

    override fun onReceive(context: Context, intent: Intent) {
        val sessionId = intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1)
        if (sessionId == -1) return

        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                // Asked again, because copying the file took a while
                if (installStatusRepository.tempFile(sessionId)?.let(downloadAndInstaller::mayInstall) == false) {
                    PackageInstallEngine(context).abandon(sessionId)
                    installStatusRepository.update(sessionId, DownloadAndInstallStatus.Cancelled)
                    installStatusRepository.consumeTempFile(sessionId)
                    return
                }
                installStatusRepository.update(sessionId, DownloadAndInstallStatus.PendingUserAction)
                val confirmation = confirmationIntent(intent)
                val shown = confirmation != null && runCatching {
                    // An unanswered prompt of an install that is over can still be open. Without the clear, Android shows that one
                    context.startActivity(
                        Intent(confirmation).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                    )
                }.isSuccess
                if (shown) installStatusRepository.registerPrompt(sessionId, confirmation.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                if (!shown) {
                    installStatusRepository.update(
                        sessionId,
                        DownloadAndInstallStatus.Error(InstallErrorReason.GENERIC, "Could not show install confirmation")
                    )
                    installStatusRepository.consumeTempFile(sessionId)
                }
            }

            PackageInstaller.STATUS_SUCCESS -> {
                installStatusRepository.update(sessionId, DownloadAndInstallStatus.Installed)
                installStatusRepository.consumeTempFile(sessionId)?.delete()
                @OptIn(DelicateCoroutinesApi::class)
                GlobalScope.launch { sourceLoader.blockingLoad() }
            }

            PackageInstaller.STATUS_FAILURE_ABORTED -> {
                installStatusRepository.update(sessionId, DownloadAndInstallStatus.Cancelled)
                installStatusRepository.consumeTempFile(sessionId)
            }

            PackageInstaller.STATUS_FAILURE_BLOCKED ->
                fail(sessionId, InstallErrorReason.BLOCKED, intent)

            PackageInstaller.STATUS_FAILURE_CONFLICT ->
                fail(sessionId, InstallErrorReason.CONFLICT, intent)

            PackageInstaller.STATUS_FAILURE_INCOMPATIBLE ->
                fail(sessionId, InstallErrorReason.INCOMPATIBLE, intent)

            PackageInstaller.STATUS_FAILURE_INVALID ->
                fail(sessionId, InstallErrorReason.INVALID, intent)

            PackageInstaller.STATUS_FAILURE_STORAGE ->
                fail(sessionId, InstallErrorReason.STORAGE, intent)

            else -> fail(sessionId, InstallErrorReason.GENERIC, intent)
        }
    }

    private fun fail(sessionId: Int, reason: InstallErrorReason, intent: Intent) {
        // Reason enum only; the installer message can name files and packages
        runCatching { koinAnalytics().log(ExtensionInstallFailed(catalog = "apk", reason = reason.name.lowercase())) }
        val detail = when (reason) {
            InstallErrorReason.BLOCKED ->
                intent.getStringExtra(PackageInstaller.EXTRA_OTHER_PACKAGE_NAME)?.let { "Blocked by $it" }

            InstallErrorReason.CONFLICT ->
                intent.getStringExtra(PackageInstaller.EXTRA_OTHER_PACKAGE_NAME)?.let { "Conflicts with $it" }

            InstallErrorReason.STORAGE ->
                intent.getStringExtra(PackageInstaller.EXTRA_STORAGE_PATH)?.let { "Not enough storage at $it" }

            else -> null
        } ?: intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: reason.name

        installStatusRepository.update(sessionId, DownloadAndInstallStatus.Error(reason, detail))
        installStatusRepository.consumeTempFile(sessionId)
    }

    @Suppress("DEPRECATION")
    private fun confirmationIntent(intent: Intent): Intent? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
        } else {
            intent.getParcelableExtra(Intent.EXTRA_INTENT)
        }
}
