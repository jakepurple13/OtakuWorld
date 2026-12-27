package com.programmersbox.animeworldtv.setup

import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.ViewModelStore
import com.programmersbox.animeworldtv.extensions.isApk
import com.programmersbox.kmpmodels.KmpRemoteSources
import com.programmersbox.kmpuiviews.presentation.settings.extensions.CatalogUi
import com.programmersbox.kmpuiviews.presentation.settings.extensions.ExtensionListViewModel
import com.programmersbox.kmpuiviews.repository.DownloadAndInstallState
import com.programmersbox.kmpuiviews.repository.DownloadStateInterface
import com.programmersbox.kmpuiviews.utils.DownloadAndInstallStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.transformWhile
import kotlinx.coroutines.withContext

/** How [ExtensionSetup] installs. */
interface ExtensionInstaller {
    /** Asks the repos anew. Before everything else. */
    suspend fun refresh()

    /** What the repos have, by the name of the catalog, in the order of the Extensions page. */
    val catalogs: Flow<Map<String, CatalogUi>>

    /** The packages that this TV has. */
    suspend fun installed(): Set<String>

    /** Ends when the install has ended, however that was. If nobody collects it anymore, the install is given up. */
    fun install(remote: KmpRemoteSources): Flow<DownloadAndInstallStatus>
    fun canInstallApks(): Boolean

    /** Returns when this app is in front. */
    suspend fun awaitFront()
}

/**
 * The one behind the Extensions page, but its own instance, because that page can close.
 *
 * @param reload finds out again which extensions are installed
 * @param isPackage whether Android has an app with this package name
 */
class ViewModelInstaller(
    private val newViewModel: () -> ExtensionListViewModel,
    private val downloads: DownloadStateInterface,
    private val reload: suspend () -> Unit,
    private val isPackage: (String) -> Boolean,
    private val canInstall: () -> Boolean,
    private val isInFront: suspend () -> Unit,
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
        viewModel.installedPackages + offered.filter(isPackage)
    }

    override fun install(remote: KmpRemoteSources): Flow<DownloadAndInstallStatus> = flow {
        val link = remote.downloadLink
        val before = downloads.downloadList.first().mapTo(HashSet()) { it.id }

        // A catalog that installs it itself. It has nothing to do with an APK.
        viewModel.install(remote)
        emit(DownloadAndInstallStatus.Installing)
        val status = snapshotFlow { viewModel.catalogInstalls[link] }.first { it != DownloadAndInstallStatus.Installing }
        if (status != null || !remote.isApk) return@flow emit(status ?: DownloadAndInstallStatus.Installed)

        var id: String? = null
        var isOver = false
        fun List<DownloadAndInstallState>.status(): DownloadAndInstallStatus? {
            val mine = lastOrNull { it.id !in before && it.url == link }
            if (mine != null) id = mine.id
            // A download that was cancelled doesn't know its link anymore
            return mine?.status ?: DownloadAndInstallStatus.Cancelled.takeIf { id != null }
        }
        try {
            emitAll(
                downloads.downloadList
                    .mapNotNull { it.status() }
                    .distinctUntilChanged()
                    .onEach { isOver = it.isEnd }
                    .transformWhile {
                        emit(it)
                        !it.isEnd
                    }
            )
        } finally {
            // Or Android's page would come up at some later time
            if (!isOver) withContext(NonCancellable) {
                // One that hasn't started yet doesn't say what it is
                downloads.downloadList.first().filter { it.id !in before && (it.url == link || it.url.isEmpty()) }
                    .forEach { downloads.cancelDownload(it.id) }
            }
        }
    }.flowOn(Dispatchers.Main)

    private val DownloadAndInstallStatus.isEnd
        get() = this == DownloadAndInstallStatus.Installed || this == DownloadAndInstallStatus.Cancelled ||
            this == DownloadAndInstallStatus.PermissionRequired || this is DownloadAndInstallStatus.Error

    override fun canInstallApks() = canInstall()
    override suspend fun awaitFront() = isInFront()
}
