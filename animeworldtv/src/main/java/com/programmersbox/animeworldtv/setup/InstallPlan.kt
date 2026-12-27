package com.programmersbox.animeworldtv.setup

import android.util.Log
import com.programmersbox.anime.shared.link.LinkExtension
import com.programmersbox.animeworldtv.extensions.isApk
import com.programmersbox.kmpmodels.KmpRemoteSources
import com.programmersbox.kmpuiviews.presentation.settings.extensions.CatalogUi
import com.programmersbox.kmpuiviews.presentation.settings.extensions.statusText
import com.programmersbox.kmpuiviews.utils.DownloadAndInstallStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.timeout
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.coroutineContext
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private const val TAG = "ExtensionSetup"

/**
 * What to do for each extension the phone has.
 *
 * @param automatic the app installs these itself
 * @param confirm Android asks the user about each of these
 * @param missing no repo of this TV has them
 */
class InstallPlan(
    val installed: List<LinkExtension>,
    val automatic: List<KmpRemoteSources>,
    val confirm: List<KmpRemoteSources>,
    val missing: List<LinkExtension>,
)

/** Only [catalogs] say where something is installed from. If more than one has it, the first one wins, which is the top one on the Extensions page. */
fun installPlan(wanted: List<LinkExtension>, catalogs: Collection<CatalogUi>, installed: Set<String>): InstallPlan {
    val (here, others) = wanted.partition { it.packageName in installed }
    val offered = catalogs.filterIsInstance<CatalogUi.Loaded>()
        .flatMap { it.items }
        .map { it.remote }
        .filter { it.downloadLink.isNotBlank() }
        .asReversed()
        .associateBy { it.packageName }
    val (confirm, automatic) = others.mapNotNull { offered[it.packageName] }.partition { it.isApk }
    return InstallPlan(here, automatic, confirm, missing = others.filter { it.packageName !in offered })
}

/** [Confirm]: the user has to answer Android. */
enum class InstallStatus { Waiting, Installing, Confirm, Installed, Skipped, Failed, Missing }

data class ExtensionInstall(
    val packageName: String,
    val name: String,
    val status: InstallStatus = InstallStatus.Waiting,
    val detail: String? = null,
) {
    val canTryAgain get() = status == InstallStatus.Skipped || status == InstallStatus.Failed
}

/**
 * Installs what the phone has, as far as this TV's repos offer it. Not bound to a page: Android's install page covers the
 * app, and the pages below it can be gone afterwards.
 *
 * @param repoTime how long the repos may take to say what they have
 * @param waiting how long nothing may happen until the rest is skipped. Shorter than the ten minutes after which Android ends
 * the worker behind an install, and starts it again.
 * @param askAgain how often to look whether the user has allowed installs, which Android doesn't tell
 */
class ExtensionSetup(
    private val installer: ExtensionInstaller,
    private val repoTime: Duration = 60.seconds,
    private val waiting: Duration = 9.minutes,
    private val askAgain: Duration = 1.seconds,
) {
    private val quietly = CoroutineExceptionHandler { _, e -> Log.e(TAG, "Failed: ${e::class.simpleName}") }
    private val prompts = CoroutineScope(SupervisorJob() + Dispatchers.Default + quietly)
    private val oneAtATime = Mutex()

    @Volatile
    private var remotes = emptyMap<String, KmpRemoteSources>()

    private val _rows = MutableStateFlow(emptyList<ExtensionInstall>())

    /** All that the phone has, in its order. Empty before the first setup. */
    val rows: StateFlow<List<ExtensionInstall>> = _rows.asStateFlow()

    private val _asks = MutableStateFlow(false)

    /**
     * The setup has got to those that Android asks about. Earlier than [InstallStatus.Confirm], because Android's page comes
     * without a warning and ends the link to the phone.
     */
    val asks: StateFlow<Boolean> = _asks.asStateFlow()

    private val _needsPermission = MutableStateFlow(false)

    /** It waits until the user has allowed this app to install others. */
    val needsPermission: StateFlow<Boolean> = _needsPermission.asStateFlow()

    /**
     * Returns when nothing is left to do or to ask.
     *
     * @param beforePrompts Android's pages end the link to the phone, so what needs it can come first
     */
    suspend fun setUp(wanted: List<LinkExtension>, beforePrompts: suspend () -> Unit = {}) {
        forget()
        _rows.value = wanted.map { ExtensionInstall(it.packageName, it.name) }
        try {
            installAll(wanted, beforePrompts)
        } finally {
            _asks.value = false
            skipOpen()
        }
    }

    private suspend fun installAll(wanted: List<LinkExtension>, beforePrompts: suspend () -> Unit) {
        installer.refresh()
        val catalogs = withTimeoutOrNull(repoTime) { installer.catalogs.first { it.values.none { catalog -> catalog is CatalogUi.Loading } } }
            ?: installer.catalogs.first()
        val plan = installPlan(wanted, catalogs.values, installer.installed())
        remotes = (plan.automatic + plan.confirm).associateBy { it.packageName }
        val silent = catalogs.filterValues { it !is CatalogUi.Loaded }.keys
        plan.installed.forEach { show(it.packageName, InstallStatus.Installed) }
        plan.missing.forEach {
            show(it.packageName, InstallStatus.Missing, if (silent.isEmpty()) "In none of the TV's repos" else "Couldn't load ${silent.joinToString()}")
        }

        // If one hangs, so will the next
        for (remote in plan.automatic) if (!install(remote)) break
        prompts.launch {
            beforePrompts()
            _asks.value = plan.confirm.isNotEmpty()
            // If nobody has answered one, nobody will answer the next
            for (remote in plan.confirm) if (!confirm(remote)) break
        }
        // With those that the user tries again meanwhile
        while (true) (prompts.coroutineContext.job.children.firstOrNull() ?: break).join()
    }

    /** Stops asking. What isn't installed yet can still be tried again. */
    fun skip() = prompts.coroutineContext.cancelChildren()

    /** Before the next setup. */
    suspend fun forget() {
        prompts.coroutineContext.job.children.toList().forEach { it.cancelAndJoin() }
        remotes = emptyMap()
        _rows.value = emptyList()
    }

    fun tryAgain(packageName: String) {
        val remote = remotes[packageName] ?: return
        // Not if it was pressed before
        val before = _rows.value
        if (before.none { it.packageName == packageName && it.canTryAgain }) return
        show(packageName, InstallStatus.Waiting)
        prompts.launch {
            try {
                if (remote.isApk) confirm(remote) else install(remote)
            } finally {
                skipOpen(packageName)
            }
        }
    }

    private fun skipOpen(packageName: String? = null) = _rows.update { rows ->
        rows.map {
            val isOpen = it.status == InstallStatus.Waiting || it.status == InstallStatus.Installing || it.status == InstallStatus.Confirm
            if (isOpen && (packageName == null || it.packageName == packageName)) it.copy(status = InstallStatus.Skipped, detail = SKIPPED) else it
        }
    }

    /** False if nobody has answered. */
    private suspend fun confirm(remote: KmpRemoteSources): Boolean = oneAtATime.withLock {
        val isReady = try {
            withTimeoutOrNull(waiting) {
                // Android shows its page only over an app that is in front
                installer.awaitFront()
                if (!installer.canInstallApks()) {
                    show(remote.packageName, InstallStatus.Confirm, "Allow this app to install others first")
                    _needsPermission.value = true
                    while (!installer.canInstallApks()) delay(askAgain)
                    installer.awaitFront()
                }
            } != null
        } finally {
            _needsPermission.value = false
        }
        isReady && install(remote)
    }

    /** False if nothing happened for too long. */
    @OptIn(FlowPreview::class)
    private suspend fun install(remote: KmpRemoteSources): Boolean {
        val id = remote.packageName
        show(id, InstallStatus.Installing)
        try {
            installer.install(remote).timeout(waiting).collect {
                when (it) {
                    DownloadAndInstallStatus.Installed -> show(id, InstallStatus.Installed)
                    DownloadAndInstallStatus.Cancelled, DownloadAndInstallStatus.PermissionRequired -> show(id, InstallStatus.Skipped, SKIPPED)
                    DownloadAndInstallStatus.PendingUserAction -> show(id, InstallStatus.Confirm)
                    is DownloadAndInstallStatus.Error -> show(id, InstallStatus.Failed, statusText(it))
                    is DownloadAndInstallStatus.Downloading, DownloadAndInstallStatus.Downloaded, DownloadAndInstallStatus.Installing ->
                        show(id, InstallStatus.Installing)
                }
            }
        } catch (_: TimeoutCancellationException) {
            coroutineContext.ensureActive()
            show(id, InstallStatus.Skipped, SKIPPED)
            return false
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "An install failed: ${e::class.simpleName}")
            show(id, InstallStatus.Failed, "Couldn't be installed")
        }
        return true
    }

    private fun show(packageName: String, status: InstallStatus, detail: String? = null) = _rows.update { rows ->
        rows.map { if (it.packageName == packageName) it.copy(status = status, detail = detail) else it }
    }

    private companion object {
        const val SKIPPED = "Skipped"
    }
}
