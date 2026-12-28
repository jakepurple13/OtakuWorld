package com.programmersbox.animeworldtv.extensions

import android.util.Log
import com.programmersbox.animeworldtv.setup.ExtensionInstaller
import com.programmersbox.kmpmodels.KmpRemoteSources
import com.programmersbox.kmpuiviews.utils.DownloadAndInstallStatus
import com.programmersbox.kmpuiviews.utils.InstallErrorReason
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.timeout
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

private const val TAG = "ExtensionInstalls"

/** For one that waits until the ones before it are done. */
internal val WaitingToInstall: DownloadAndInstallStatus = DownloadAndInstallStatus.Downloading(0f)

/** Whether nothing is being installed, or only something that has stopped. */
internal val DownloadAndInstallStatus?.canStartAgain
    get() = this == null || this is DownloadAndInstallStatus.Error ||
        this == DownloadAndInstallStatus.PermissionRequired || this == DownloadAndInstallStatus.Cancelled

/**
 * What the user installs on the Extensions page, one after the other. Not bound to that page, so that leaving it doesn't lose
 * the rest.
 *
 * @param waiting how long nothing may happen until the rest is given up, as in the setup
 */
class ExtensionInstalls(private val installer: ExtensionInstaller, private val waiting: Duration = 9.minutes) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** Only the APKs wait for the user. */
    private val apks = Mutex()
    private val plugins = Mutex()

    private val _states = MutableStateFlow(emptyMap<String, DownloadAndInstallStatus>())

    /** By download link: what is under way, and what wasn't installed until it is tried again. */
    val states: StateFlow<Map<String, DownloadAndInstallStatus>> = _states.asStateFlow()

    /** Skips what is under way. Only for the main thread. */
    fun start(remotes: List<KmpRemoteSources>) {
        val new = remotes.filter { it.downloadLink.isNotBlank() && _states.value[it.downloadLink].canStartAgain }
        _states.update { states -> states + new.associate { it.downloadLink to WaitingToInstall } }
        val (apks, plugins) = new.partition { it.isApk }
        installAll(apks, this.apks) { installer.awaitFront() }
        installAll(plugins, this.plugins) { true }
    }

    private fun installAll(remotes: List<KmpRemoteSources>, turn: Mutex, mayAsk: suspend () -> Boolean) {
        if (remotes.isEmpty()) return
        // Now, because one that somebody else installs before its turn is left out
        val installs = remotes.map { it to installer.install(it) }
        scope.launch {
            turn.withLock {
                // If nobody has answered one, nobody will answer the next
                val asked = installs.takeWhile { (remote, install) -> mayAsk() && install(remote, install) }
                remotes.drop(asked.size).forEach { show(it, DownloadAndInstallStatus.Cancelled) }
            }
        }
    }

    /** False if nothing happened for too long. */
    @OptIn(FlowPreview::class)
    private suspend fun install(remote: KmpRemoteSources, install: Flow<DownloadAndInstallStatus>): Boolean {
        try {
            install.timeout(waiting).collect { show(remote, it) }
        } catch (_: TimeoutCancellationException) {
            return false
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) { // Errors too: a catalog can be made for another version of this app
            // Without its message, which can have a link in it
            Log.w(TAG, "An install failed: ${e::class.simpleName}")
            show(remote, DownloadAndInstallStatus.Error(InstallErrorReason.GENERIC, "Couldn't be installed"))
        }
        return true
    }

    private fun show(remote: KmpRemoteSources, status: DownloadAndInstallStatus) = _states.update {
        // An installed one can have an update with the same link later
        if (status == DownloadAndInstallStatus.Installed) it - remote.downloadLink else it + (remote.downloadLink to status)
    }
}
