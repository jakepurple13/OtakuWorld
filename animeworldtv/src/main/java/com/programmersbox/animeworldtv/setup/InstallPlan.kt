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
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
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
import kotlinx.coroutines.withContext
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

/** Why nothing is known about an extension although all repos have answered. */
internal const val NOT_IN_ANY_REPO = "In none of the TV's repos"

/** [Confirm]: the user has to answer Android. */
enum class InstallStatus { Waiting, Installing, Confirm, Installed, Skipped, Failed, Missing }

data class ExtensionInstall(
    val packageName: String,
    val name: String,
    val status: InstallStatus = InstallStatus.Waiting,
    val detail: String? = null,
) {
    val canTryAgain get() = status == InstallStatus.Skipped || status == InstallStatus.Failed

    /** Still something to come for this one. */
    val isOpen get() = status == InstallStatus.Waiting || status == InstallStatus.Installing || status == InstallStatus.Confirm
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

    /** What the repos offer of [rows]. Null until they have been asked. */
    private var remotes: Map<String, KmpRemoteSources>? = null
    private val asking = Mutex()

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

    private val _isSkipped = MutableStateFlow(false)

    /** The user doesn't want this setup's extensions. It can be so before [setUp]. */
    val isSkipped: StateFlow<Boolean> = _isSkipped.asStateFlow()

    /**
     * Returns when nothing is left to do or to ask, or after [skip].
     *
     * @param beforePrompts Android's pages end the link to the phone, so what needs it can come first
     */
    suspend fun setUp(wanted: List<LinkExtension>, beforePrompts: suspend () -> Unit = {}) {
        stop()
        _rows.value = wanted.map { ExtensionInstall(it.packageName, it.name) }
        // Lazy: a skip that doesn't find it yet is seen here
        val installing = prompts.async(start = CoroutineStart.LAZY) { installAll(beforePrompts) }
        if (_isSkipped.value) installing.cancel()
        try {
            installing.await()
            // Those that the user tries again meanwhile
            while (true) (prompts.coroutineContext.job.children.firstOrNull() ?: break).join()
        } catch (_: CancellationException) {
            // It was skipped, if this one goes on
            coroutineContext.ensureActive()
        } finally {
            withContext(NonCancellable) { installing.cancelAndJoin() }
            _asks.value = false
            skipOpen()
        }
    }

    private suspend fun installAll(beforePrompts: suspend () -> Unit) {
        val plan = asking.withLock { plan() }
        // Now, because one that somebody else installs before its turn is left out
        val confirm = plan.confirm.map { it to installer.install(it) }
        // If one hangs, so will the next
        for (remote in plan.automatic) if (!install(remote)) break
        beforePrompts()
        _asks.value = confirm.isNotEmpty()
        // If nobody has answered one, nobody will answer the next
        for ((remote, install) in confirm) if (!confirm(remote, install)) break
    }

    /** Asks the repos, and shows what there is nothing to do for. */
    private suspend fun plan(): InstallPlan {
        installer.refresh()
        val catalogs = withTimeoutOrNull(repoTime) { installer.catalogs.first { it.values.none { catalog -> catalog is CatalogUi.Loading } } }
            ?: installer.catalogs.first()
        val plan = installPlan(_rows.value.map { LinkExtension(it.packageName, it.name) }, catalogs.values, installer.installed())
        remotes = (plan.automatic + plan.confirm).associateBy { it.packageName }
        val silent = catalogs.filterValues { it !is CatalogUi.Loaded }.keys
        plan.installed.forEach { show(it.packageName, InstallStatus.Installed) }
        plan.missing.forEach {
            show(it.packageName, InstallStatus.Missing, if (silent.isEmpty()) NOT_IN_ANY_REPO else "Couldn't load ${silent.joinToString()}")
        }
        return plan
    }

    /** Stops at any time, also before it has started. What isn't installed yet can still be tried again. */
    fun skip() {
        _isSkipped.value = true
        prompts.coroutineContext.cancelChildren()
    }

    /** Before the next setup. */
    suspend fun forget() {
        stop()
        _isSkipped.value = false
        _rows.value = emptyList()
    }

    private suspend fun stop() {
        prompts.coroutineContext.job.children.toList().forEach { it.cancelAndJoin() }
        remotes = null
    }

    fun tryAgain(packageName: String) {
        // Not if it was pressed before
        val before = _rows.value
        if (before.none { it.packageName == packageName && it.canTryAgain }) return
        show(packageName, InstallStatus.Waiting)
        prompts.launch {
            try {
                val remote = asking.withLock {
                    // It was skipped before the repos had answered, or they couldn't be asked
                    if (remotes == null) plan()
                    remotes?.get(packageName)
                } ?: return@launch
                // Meanwhile, on the Extensions page for example
                if (packageName in installer.installed()) return@launch show(packageName, InstallStatus.Installed)
                if (remote.isApk) confirm(remote) else install(remote)
            } finally {
                skipOpen(packageName)
            }
        }
    }

    private fun skipOpen(packageName: String? = null) = _rows.update { rows ->
        rows.map {
            if (it.isOpen && (packageName == null || it.packageName == packageName)) it.copy(status = InstallStatus.Skipped, detail = SKIPPED) else it
        }
    }

    /** False if nobody has answered. */
    private suspend fun confirm(
        remote: KmpRemoteSources,
        install: Flow<DownloadAndInstallStatus> = installer.install(remote),
    ): Boolean = oneAtATime.withLock {
        // Not part of the time to answer, because a video can take longer
        installer.awaitFront() && awaitPermission(remote) && install(remote, install)
    }

    /** False if the user hasn't allowed it. */
    private suspend fun awaitPermission(remote: KmpRemoteSources): Boolean {
        if (installer.canInstallApks()) return true
        show(remote.packageName, InstallStatus.Confirm, "Allow this app to install others first")
        _needsPermission.value = true
        try {
            withTimeoutOrNull(waiting) { while (!installer.canInstallApks()) delay(askAgain) } ?: return false
            // The settings are still open
            return installer.awaitFront()
        } finally {
            _needsPermission.value = false
        }
    }

    /** False if nothing happened for too long. */
    @OptIn(FlowPreview::class)
    private suspend fun install(
        remote: KmpRemoteSources,
        install: Flow<DownloadAndInstallStatus> = installer.install(remote),
    ): Boolean {
        val id = remote.packageName
        show(id, InstallStatus.Installing)
        try {
            install.timeout(waiting).collect {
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
        } catch (e: Throwable) { // Errors too: a catalog can be made for another version of this app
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
