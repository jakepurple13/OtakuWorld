package com.programmersbox.kmpuiviews.utils

import android.content.Context
import com.programmersbox.kmpuiviews.telemetry.koinCrashReporter
import android.content.Intent
import androidx.core.net.toUri
import com.google.firebase.perf.trace
import com.programmersbox.kmpuiviews.repository.InstallStatusRepository
import io.github.vinceglb.filekit.AndroidFile
import io.github.vinceglb.filekit.PlatformFile
import io.ktor.client.HttpClient
import io.ktor.client.plugins.onDownload
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsChannel
import io.ktor.util.cio.writeChannel
import io.ktor.utils.io.copyAndClose
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.ProducerScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.transformWhile
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

actual open class DownloadAndInstaller(
    private val context: Context,
    private val packageInstallEngine: PackageInstallEngine,
    private val installStatusRepository: InstallStatusRepository,
) {
    private val client = HttpClient()

    actual suspend fun uninstall(packageName: String) {
        context.startActivity(
            Intent(Intent.ACTION_UNINSTALL_PACKAGE, "package:$packageName".toUri())
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }

    actual fun downloadAndInstall(
        url: String,
        destinationPath: String,
        confirmationType: ConfirmationType,
    ): Flow<DownloadAndInstallStatus> {
        val file = File(context.cacheDir, "${url.toUri().lastPathSegment}.apk")

        return channelFlow<DownloadAndInstallStatus> {
            trace("download_and_install") {
                downloadTo(url, file)

                printLogs { "Starting Install Session" }

                install(PlatformFile(file), confirmationType)
                    .onEach { send(it) }
                    .launchIn(this@channelFlow)
            }
        }
            .catch {
                it.printStackTrace()
                emit(DownloadAndInstallStatus.Error(InstallErrorReason.GENERIC, it.message ?: "Unknown error"))
            }
            .onEach {
                printLogs { it }
                if (it !is DownloadAndInstallStatus.Downloading) koinCrashReporter().log("app update: ${it::class.simpleName}")
            }
            .onCompletion { cause -> if (cause != null) file.delete() }
    }

    actual fun download(
        url: String,
        destinationPath: String,
    ): Flow<DownloadAndInstallStatus> {
        val file = File(context.cacheDir, "${url.toUri().lastPathSegment}.apk")

        return channelFlow<DownloadAndInstallStatus> {
            trace("download") {
                downloadTo(url, file)
            }
        }
            .catch {
                it.printStackTrace()
                emit(DownloadAndInstallStatus.Error(InstallErrorReason.GENERIC, it.message ?: "Unknown error"))
            }
            .onEach {
                printLogs { it }
                if (it !is DownloadAndInstallStatus.Downloading) koinCrashReporter().log("app update: ${it::class.simpleName}")
            }
            .onCompletion { cause -> if (cause != null) file.delete() }
    }

    /** Writes to a .part file and only renames it to [file] once the whole body is on disk. */
    private suspend fun ProducerScope<DownloadAndInstallStatus>.downloadTo(url: String, file: File) {
        val part = File(file.path + ".part")
        // Each status fans out to a notification, WorkManager progress and the status store.
        // Sending one per network chunk slowed the download itself to a crawl, so send one per whole percent.
        var lastPercent = -1
        try {
            client.prepareGet(url) {
                onDownload { bytesSentTotal, contentLength ->
                    val fraction = bytesSentTotal.toFloat() / (contentLength ?: 1L)
                    val percent = (fraction * 100).toInt()
                    if (percent != lastPercent) {
                        lastPercent = percent
                        send(DownloadAndInstallStatus.Downloading(fraction))
                    }
                }
            }.execute {
                it.bodyAsChannel().copyAndClose(part.writeChannel())
            }
            file.delete()
            if (!part.renameTo(file)) throw IOException("Unable to save ${file.name}")
        } finally {
            part.delete()
        }
        send(DownloadAndInstallStatus.Downloaded)
    }

    actual fun install(
        file: PlatformFile,
        confirmationType: ConfirmationType,
    ): Flow<DownloadAndInstallStatus> = flow {
        var sessionId: Int? = null
        var terminalReached = false

        try {
            if (!packageInstallEngine.canRequestPackageInstalls()) {
                emit(DownloadAndInstallStatus.PermissionRequired)
                return@flow
            }

            val localFile = withContext(Dispatchers.IO) { resolveLocalFile(file) }

            if (!withContext(Dispatchers.IO) { mayInstall(localFile) }) {
                emit(DownloadAndInstallStatus.Cancelled)
                return@flow
            }

            sessionId = withContext(Dispatchers.IO) {
                runCatching { packageInstallEngine.commit(localFile) }
            }
                .onFailure {
                    emit(DownloadAndInstallStatus.Error(InstallErrorReason.GENERIC, it.message ?: "Unable to start install"))
                }
                .getOrNull()
            val id = sessionId ?: return@flow

            installStatusRepository.registerTempFile(id, localFile)
            emit(DownloadAndInstallStatus.Installing)

            emitAll(
                installStatusRepository.flowFor(id).transformWhile { status ->
                    emit(status)
                    val terminal = status is DownloadAndInstallStatus.Installed ||
                        status is DownloadAndInstallStatus.Cancelled ||
                        status is DownloadAndInstallStatus.Error
                    if (terminal) terminalReached = true
                    !terminal
                }
            )
        } finally {
            val id = sessionId
            if (id != null) {
                installStatusRepository.clear(id)
                if (!terminalReached) {
                    packageInstallEngine.abandon(id)
                    installStatusRepository.consumeTempFile(id)?.delete()
                }
            }
        }
    }

    /**
     * Whether [file] may be installed now. Asked before the install begins, and again before Android's prompt opens. If not, the
     * install counts as cancelled, and the file stays.
     */
    open fun mayInstall(file: File): Boolean = true

    /** How long the install of an extension waits for an answer to Android's prompt. The ones queued behind it wait as long. */
    open val unansweredAfter: Duration = 3.minutes

    /** Opens Android's prompt for the install from [url] again, for example after the user left it with the home button. */
    fun showPrompt(url: String) {
        val prompt = installStatusRepository.prompt("${url.toUri().lastPathSegment}.apk") ?: return
        runCatching { context.startActivity(prompt) }.onFailure { it.printStackTrace() }
    }

    private fun resolveLocalFile(file: PlatformFile): File =
        when (val androidFile = file.androidFile) {
            is AndroidFile.FileWrapper -> androidFile.file
            is AndroidFile.UriWrapper -> File(context.cacheDir, "install_${androidFile.uri.hashCode()}.apk").also { copy ->
                context.contentResolver.openInputStream(androidFile.uri)?.use { input ->
                    copy.outputStream().use { input.copyTo(it) }
                }
            }
        }
}
