package com.programmersbox.kmpuiviews.presentation.settings.extensions

import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.programmersbox.datastore.NewSettingsHandling
import com.programmersbox.kmpextensionloader.SourceLoader
import com.programmersbox.kmpmodels.KmpExternalApiServicesCatalog
import com.programmersbox.kmpmodels.KmpExternalCustomApiServicesCatalog
import com.programmersbox.kmpmodels.KmpRemoteSources
import com.programmersbox.kmpmodels.KmpSourceInformation
import com.programmersbox.kmpmodels.KmpUntrustedApiService
import com.programmersbox.kmpmodels.NativeCatalogs
import com.programmersbox.kmpmodels.SourceRepository
import com.programmersbox.kmpuiviews.OtakuWorldCatalog
import com.programmersbox.kmpuiviews.repository.DownloadAndInstallState
import com.programmersbox.kmpuiviews.repository.DownloadStateInterface
import com.programmersbox.kmpuiviews.repository.SourceInfoRepository
import com.programmersbox.kmpuiviews.utils.DownloadAndInstallStatus
import com.programmersbox.kmpuiviews.utils.DownloadAndInstaller
import com.programmersbox.kmpuiviews.utils.InstallErrorReason
import io.github.vinceglb.filekit.PlatformFile
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlin.coroutines.cancellation.CancellationException

class ExtensionListViewModel(
    private val sourceRepository: SourceRepository,
    private val sourceLoader: SourceLoader,
    otakuWorldCatalog: OtakuWorldCatalog,
    private val settingsHandling: NewSettingsHandling,
    val downloadAndInstaller: DownloadAndInstaller,
    private val downloadStateRepository: DownloadStateInterface,
    private val extensionShareHandler: ExtensionShareHandler,
    private val nativeCatalogs: NativeCatalogs,
    private val sourceInfoRepository: SourceInfoRepository,
) : ViewModel() {
    private val installedSources = mutableStateListOf<KmpSourceInformation>()
    private val downloads = mutableStateListOf<DownloadAndInstallState>()
    private val remoteCatalogs = RemoteCatalogs()

    val customCatalogs: List<KmpExternalCustomApiServicesCatalog>
        get() = orderCustomCatalogs(
            native = nativeCatalogs.catalogs,
            installed = installedSources.map { it.catalog }.filterIsInstance<KmpExternalCustomApiServicesCatalog>(),
        )

    val customRepos = CustomRepoChecker({ customCatalogs }, viewModelScope)

    val installedPackages by derivedStateOf { installedSources.mapTo(HashSet()) { it.packageName } }
    private var loadedCustomUrls: List<String>? = null

    /** Links sent to the downloader that haven't reported a terminal status; queued jobs carry no url. */
    private var requested by mutableStateOf(emptySet<String>())

    private var refused = emptySet<String>()

    /** Installed versions, looked up once per source list change instead of on every progress update. */
    private val installedVersions by derivedStateOf {
        installedSources.associate { it.packageName to sourceInfoRepository.versionName(it) }
    }
    private val versionOf: (KmpSourceInformation) -> String = { installedVersions[it.packageName].orEmpty() }

    private val allRemote by derivedStateOf {
        remoteCatalogs.states.values.filterIsInstance<RemoteViewState>().flatMap { it.sources }
    }

    val installedItems by derivedStateOf { installedItems(installedSources, allRemote, versionOf, downloads, requested) }

    val summary by derivedStateOf { installedItems.summary() }

    var filter by mutableStateOf(InstalledFilter.None)

    val visibleInstalled by derivedStateOf { installedItems.filteredBy(filter).byCatalog() }

    /** User expand/collapse choices per catalog; absent = default (expanded when it needs attention). */
    val expanded = mutableStateMapOf<String?, Boolean>()

    val catalogs by derivedStateOf { catalogUi(remoteCatalogs.states, installedSources, versionOf, downloads, requested) }

    fun item(key: String): RemoteItem? = catalogs.values
        .filterIsInstance<CatalogUi.Loaded>()
        .firstNotNullOfOrNull { c -> c.items.find { it.key == key } }

    /**
     * Installs that a catalog does itself, by download link: running, or failed until the next try. They never reach the
     * downloader, so [installedItems] and [catalogs] don't know about them.
     */
    var catalogInstalls by mutableStateOf(emptyMap<String, DownloadAndInstallStatus>())
        private set

    val hasCustomBridge by derivedStateOf { supportsCustomRepos(nativeCatalogs, installedSources) }

    fun install(remote: KmpRemoteSources) = installAll(listOf(remote))

    fun updateAll() = installAll(installedItems.updateRemotes())

    /** Catalog installs all finish before a single reload; the rest go to the APK downloader. */
    fun installAll(remotes: List<KmpRemoteSources>) {
        // What this call still has to finish. A newer try of a link that failed here is not its to end.
        val running = remotes.mapTo(mutableSetOf()) { it.downloadLink }
        catalogInstalls = catalogInstalls + running.associateWith { DownloadAndInstallStatus.Installing }
        viewModelScope.launch {
            try {
                val claimed = installAllViaCatalogs(
                    catalogs = nativeCatalogs.catalogs,
                    remotes = remotes,
                    onFailure = { remote, e ->
                        running -= remote.downloadLink
                        val error = DownloadAndInstallStatus.Error(InstallErrorReason.GENERIC, e.message ?: "Unknown error")
                        catalogInstalls = catalogInstalls + (remote.downloadLink to error)
                    },
                ) {
                    running -= it.downloadLink
                    catalogInstalls = catalogInstalls - it.downloadLink
                    request(it.downloadLink)
                }
                if (claimed) logFailures { sourceLoader.blockingLoad() }
            } finally {
                catalogInstalls = catalogInstalls - running
            }
        }
    }

    private fun request(link: String) {
        if (link.isBlank()) return
        requested = requested + link
        refused = refused - link
        downloadStateRepository.downloadAndInstall(link)
    }

    /** Goes on with what Android refused, once this app may install others. */
    fun installRefused() = refused.forEach(::request)

    fun showInstallPrompt(link: String) = downloadStateRepository.showInstallPrompt(link)

    fun retry(catalog: String) {
        viewModelScope.launch { remoteCatalogs.retry(catalog) }
    }

    fun uninstall(source: KmpSourceInformation) {
        viewModelScope.launch {
            val catalogUninstalled = try {
                (source.catalog as? KmpExternalCustomApiServicesCatalog)?.uninstall(source) == true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // The catalog owns this source; a failed uninstall must not fall through to the APK path.
                e.printStackTrace()
                return@launch
            }
            logFailures {
                if (catalogUninstalled) {
                    sourceLoader.blockingLoad()
                } else {
                    sourceInfoRepository.uninstall(source)
                }
            }
        }
    }

    init {
        downloadStateRepository.downloadList
            .onEach {
                downloads.clear()
                refused = refusedAfter(refused, it)
                downloads.addAll(it + refused.map { link -> DownloadAndInstallState(link, "", "", DownloadAndInstallStatus.PermissionRequired) })
                requested = pendingAfter(requested, it)
            }
            .launchIn(viewModelScope)

        sourceRepository.sources
            .onEach {
                installedSources.clear()
                installedSources.addAll(it)
            }
            // Each catalog is fetched once, in parallel; source changes only add new catalogs.
            .onEach { sources ->
                launchLoad("${otakuWorldCatalog.name}World") { otakuWorldCatalog.getRemoteSources() }
                sources
                    .asSequence()
                    .map { it.catalog }
                    .filterIsInstance<KmpExternalApiServicesCatalog>()
                    .filter { it.hasRemoteSources }
                    .distinct()
                    .toList()
                    .forEach { c -> launchLoad(c.name) { c.getRemoteSources() } }
            }
            .combine(settingsHandling.customUrls) { _, urls ->
                // Custom catalogs depend on the urls, so a url change refetches them.
                val urlsChanged = loadedCustomUrls != null && loadedCustomUrls != urls
                loadedCustomUrls = urls
                customRepos.sync(urls)
                customCatalogs.forEach { c -> launchLoad(c.name, reload = urlsChanged) { c.getRemoteSources(urls) } }
            }
            .launchIn(viewModelScope)
    }

    private fun launchLoad(name: String, reload: Boolean = false, fetch: suspend () -> List<KmpRemoteSources>) {
        viewModelScope.launch {
            if (reload) remoteCatalogs.load(name, fetch) else remoteCatalogs.loadIfAbsent(name, fetch)
        }
    }

    fun trust(source: KmpSourceInformation) {
        viewModelScope.launch {
            logFailures {
                (source.apiService as? KmpUntrustedApiService)?.trust()
                sourceLoader.blockingLoad()
            }
        }
    }

    fun addCustomUrl(url: String) {
        viewModelScope.launch { settingsHandling.addCustomUrl(url) }
    }

    fun removeCustomUrl(url: String) {
        viewModelScope.launch { settingsHandling.removeCustomUrl(url) }
    }

    fun refreshExtensions() {
        viewModelScope.launch { logFailures { sourceLoader.blockingLoad() } }
    }

    var extensionSharing by mutableStateOf(false)

    fun shareExtensions(platformFile: PlatformFile) {
        viewModelScope.launch {
            extensionSharing = true
            extensionShareHandler.shareExtensions(
                platformFile,
                installedSources.distinctBy { it.packageName }
            )
            extensionSharing = false
        }
    }
}

/** True when something can read custom repo links: a catalog built into the app or the installed bridge. */
fun supportsCustomRepos(nativeCatalogs: NativeCatalogs, installed: List<KmpSourceInformation>): Boolean =
    nativeCatalogs.catalogs.isNotEmpty() ||
        installed.any { it.catalog is KmpExternalCustomApiServicesCatalog && it.name == "Custom Tachiyomi Bridge" }

/**
 * Native catalogs then installed ones, keeping those with remote sources, one per name. The legacy bridge wraps
 * each installed source in its own catalog object, so names (not instances) identify a catalog.
 */
internal fun orderCustomCatalogs(
    native: List<KmpExternalCustomApiServicesCatalog>,
    installed: List<KmpExternalCustomApiServicesCatalog>,
): List<KmpExternalCustomApiServicesCatalog> = (native + installed)
    .filter { it.hasRemoteSources }
    .distinctBy { it.name }
