package com.programmersbox.animeworldtv.setup

import android.content.Context
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.ViewModelStore
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.programmersbox.animeworldtv.extensions.WaitingToInstall
import com.programmersbox.animeworldtv.extensions.isApk
import com.programmersbox.kmpmodels.KmpExternalCustomApiServicesCatalog
import com.programmersbox.kmpmodels.KmpRemoteSources
import com.programmersbox.kmpuiviews.presentation.settings.extensions.CatalogUi
import com.programmersbox.kmpuiviews.presentation.settings.extensions.ExtensionListViewModel
import com.programmersbox.kmpuiviews.presentation.settings.extensions.installViaCatalogs
import com.programmersbox.kmpuiviews.presentation.settings.extensions.logFailures
import com.programmersbox.kmpuiviews.repository.DownloadAndInstallState
import com.programmersbox.kmpuiviews.repository.DownloadStateInterface
import com.programmersbox.kmpuiviews.utils.DownloadAndInstallStatus
import com.programmersbox.kmpuiviews.utils.InstallErrorReason
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.transformWhile
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/** How the Extensions page and [ExtensionSetup] install. */
interface ExtensionInstaller {
    /** Asks the repos anew. Before [catalogs] and [installed]. */
    suspend fun refresh()

    /** What the repos have, by the name of the catalog, in the order of the Extensions page. */
    val catalogs: Flow<Map<String, CatalogUi>>

    /** The packages that this TV has. */
    suspend fun installed(): Set<String>

    /**
     * Ends when the install has ended, however that was. If nobody collects it anymore, the install is given up. While it waits
     * for others or for the user to be there, it says so again and again, so that only silence means that nobody answers.
     *
     * What somebody else installs between this call and the start is left out.
     */
    fun install(remote: KmpRemoteSources): Flow<DownloadAndInstallStatus>
    fun canInstallApks(): Boolean

    /**
     * Returns when a prompt of Android may open. False if this app stays away. The prompt itself only comes after the download,
     * from shared code that doesn't ask, so what starts during the download is still covered.
     */
    suspend fun awaitFront(): Boolean
}

/** The name that `DownloadAndInstallWorker` gives the chain of extension installs. */
private const val INSTALL_CHAIN = "downloadAndInstall"

/** For the [ViewModelInstaller]. */
fun installQueue(context: Context): Flow<Map<String, WorkInfo.State>> = WorkManager.getInstance(context)
    .getWorkInfosForUniqueWorkFlow(INSTALL_CHAIN)
    .map { work -> work.associate { it.id.toString() to it.state } }

/**
 * The one behind the Extensions page, but its own instance, because that page can close.
 *
 * @param queue the installs that run one after the other, by the ID that they have in [downloads]
 * @param ownInstallers the catalogs that may install an extension themselves
 * @param reload finds out again which extensions are installed
 * @param installedVersion the version of the app that Android has with this package name, or null if it has none
 * @param sayAgain how often an install says that it still waits. Shorter than what the callers have patience for.
 */
class ViewModelInstaller(
    private val newViewModel: () -> ExtensionListViewModel,
    private val downloads: DownloadStateInterface,
    private val queue: Flow<Map<String, WorkInfo.State>>,
    private val ownInstallers: () -> List<KmpExternalCustomApiServicesCatalog>,
    private val reload: suspend () -> Unit,
    private val installedVersion: (String) -> String?,
    private val canInstall: () -> Boolean,
    private val isInFront: suspend () -> Boolean,
    private val sayAgain: Duration = 1.minutes,
) : ExtensionInstaller {
    private val store = ViewModelStore()
    private lateinit var viewModel: ExtensionListViewModel

    override suspend fun refresh() {
        reload()
        withContext(Dispatchers.Main) {
            store.clear()
            viewModel = newViewModel()
            store.put("extensions", viewModel)
        }
    }

    override val catalogs: Flow<Map<String, CatalogUi>>
        get() = snapshotFlow {
            // The view model adds them one after the other
            val missing = viewModel.customCatalogs.map { it.name }.filter { it !in viewModel.catalogs }
            viewModel.catalogs.ifEmpty { mapOf("the repos" to CatalogUi.Loading) } + missing.associateWith { CatalogUi.Loading }
        }.flowOn(Dispatchers.Main)

    override suspend fun installed(): Set<String> = withContext(Dispatchers.Main) {
        // Android knows more than the list of extensions, for example one that doesn't load
        val offered = viewModel.catalogs.values.filterIsInstance<CatalogUi.Loaded>().flatMap { it.items }.map { it.remote.packageName }
        viewModel.installedPackages + offered.filter { installedVersion(it) != null }
    }

    /** For the APKs of everybody who installs, or Android would ask about two at once. */
    private val turn = Mutex()

    override fun install(remote: KmpRemoteSources): Flow<DownloadAndInstallStatus> {
        if (!remote.isApk) return flow { installNow(remote) }.flowOn(Dispatchers.Main)
        val versionBefore = installedVersion(remote.packageName)
        return channelFlow {
            val waits = launch(Dispatchers.Default) {
                while (true) {
                    delay(sayAgain)
                    send(WaitingToInstall)
                }
            }
            turn.withLock {
                val version = installedVersion(remote.packageName)
                // One that had this version before is broken, or nobody would install it
                val isDone = version != versionBefore && version == remote.version
                // Waiting can have taken long, and the user can be busy with something else now
                val mayAsk = isDone || isInFront()
                waits.cancelAndJoin()
                when {
                    isDone -> send(DownloadAndInstallStatus.Installed)
                    !mayAsk -> send(DownloadAndInstallStatus.Cancelled)
                    else -> flow { installNow(remote) }.collect(::send)
                }
            }
        }.flowOn(Dispatchers.Main)
    }

    private suspend fun FlowCollector<DownloadAndInstallStatus>.installNow(remote: KmpRemoteSources) {
        val link = remote.downloadLink
        // What waits in the chain fails without a try when the one before it fails, and that one ends a while after it said so
        val before = if (remote.isApk) queue.first { work -> work.values.all { it.isFinished } }.keys else emptySet()

        emit(DownloadAndInstallStatus.Installing)
        var failure: Exception? = null
        if (installViaCatalogs(ownInstallers(), remote) { failure = it }) {
            if (failure == null) logFailures(reload)
            return emit(
                failure?.let { DownloadAndInstallStatus.Error(InstallErrorReason.GENERIC, it.message ?: "Unknown error") }
                    ?: DownloadAndInstallStatus.Installed
            )
        }

        val install = Install(link, before)
        var isOver = false
        try {
            downloads.downloadAndInstall(link)
            emitAll(
                combine(downloads.downloadList, queue, install::status)
                    .filterNotNull()
                    .distinctUntilChanged()
                    .onEach { isOver = it.isEnd }
                    .transformWhile {
                        emit(it)
                        !it.isEnd
                    }
            )
        } finally {
            // Or Android's page would come up at some later time
            if (!isOver) withContext(NonCancellable) { giveUp(install) }
        }
    }

    /** @param before the work that was there already */
    private class Install(private val link: String, private val before: Set<String>) {
        private var known: String? = null

        fun status(list: List<DownloadAndInstallState>, work: Map<String, WorkInfo.State>): DownloadAndInstallStatus? {
            val mine = list.lastOrNull { it.url == link && it.id in work && it.id !in before }
            if (mine != null) known = mine.id
            // It says nothing before it runs, nor after its end
            return mine?.status ?: when (work[id(list, work)]) {
                WorkInfo.State.FAILED -> DownloadAndInstallStatus.Error(InstallErrorReason.UNKNOWN, "Unknown error")
                WorkInfo.State.CANCELLED, WorkInfo.State.SUCCEEDED -> DownloadAndInstallStatus.Cancelled
                else -> null
            }
        }

        /** Null if it isn't there yet, or if it can't be told from what the user has queued. */
        fun id(list: List<DownloadAndInstallState>, work: Map<String, WorkInfo.State>): String? {
            val others = list.filter { it.url.isNotEmpty() && it.url != link }.map { it.id }
            return known ?: (work.keys - before - others.toSet()).singleOrNull()
        }

        /** What the user has queued since, on the Extensions page for example. */
        fun hasOthers(id: String, work: Map<String, WorkInfo.State>) = work.any { it.key != id && it.key !in before && !it.value.isFinished }
    }

    private suspend fun giveUp(install: Install) {
        // It can take a moment until it is there
        withTimeoutOrNull(5.seconds) {
            combine(downloads.downloadList, queue) { list, work -> install.id(list, work)?.let { it to install.hasOthers(it, work) } }
                .filterNotNull()
                .first()
        }?.let { (id, hasOthers) ->
            // Android cancels all that comes after it too
            if (!hasOthers) downloads.cancelDownload(id)
        }
    }

    private val DownloadAndInstallStatus.isEnd
        get() = this == DownloadAndInstallStatus.Installed || this == DownloadAndInstallStatus.Cancelled ||
            this == DownloadAndInstallStatus.PermissionRequired || this is DownloadAndInstallStatus.Error

    override fun canInstallApks() = canInstall()
    override suspend fun awaitFront() = isInFront()
}
