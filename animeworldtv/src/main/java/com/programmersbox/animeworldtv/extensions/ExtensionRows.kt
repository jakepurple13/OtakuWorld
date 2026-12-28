package com.programmersbox.animeworldtv.extensions

import com.programmersbox.kmpextensionloader.ANIYOMI_BRIDGE
import com.programmersbox.kmpmodels.KmpRemoteSources
import com.programmersbox.kmpmodels.KmpSourceInformation
import com.programmersbox.kmpmodels.KmpUntrustedApiService
import com.programmersbox.kmpuiviews.presentation.settings.extensions.CatalogUi
import com.programmersbox.kmpuiviews.presentation.settings.extensions.InstalledItem
import com.programmersbox.kmpuiviews.presentation.settings.extensions.RemoteItem
import com.programmersbox.kmpuiviews.presentation.settings.extensions.RemoteItemState
import com.programmersbox.kmpuiviews.presentation.settings.extensions.findInstalled
import com.programmersbox.kmpuiviews.presentation.settings.extensions.findRemote
import com.programmersbox.kmpuiviews.utils.DownloadAndInstallStatus

/** The chips of the Extensions page. */
enum class ExtensionTab(val title: String) { Installed("Installed"), Catalog("Catalog"), CloudStream("CloudStream") }

/** The name of the catalog with the plugins of CloudStream. */
private const val CLOUDSTREAM = "CloudStream"

/** One item of the Extensions page. Each kind has its own prefix in [key], because any name can be a catalog's. */
sealed interface ExtensionRow {
    val key: String

    /** The only kind that can't have focus. */
    data class Header(override val key: String, val title: String, val note: String? = null) : ExtensionRow

    /** @param iconUrl what its catalog has for it, or blank */
    data class Installed(val item: InstalledItem, val iconUrl: String = "") : ExtensionRow {
        // The same rule that keeps the installed list free of repeats
        override val key = "installed:${item.info.packageName.ifBlank { item.info.name }}"
    }

    data class Available(val item: RemoteItem) : ExtensionRow {
        // Not only the package: two catalogs can list the same one, and it can be blank
        override val key = "available:${item.catalog}:${item.remote.packageName.ifBlank { item.remote.downloadLink }}"
    }

    data class Loading(val catalog: String) : ExtensionRow {
        override val key = statusKey(catalog)
    }

    data class Failed(val catalog: String, val message: String?) : ExtensionRow {
        override val key = statusKey(catalog)
    }
}

/** Whether the app does by itself what the package [packageName] is for, so that nobody should install it. */
internal fun isBuiltIn(packageName: String) = packageName == ANIYOMI_BRIDGE

/** One that doesn't run has the reason at the end of its name, which can be a whole exception. */
internal val KmpSourceInformation.plainName: String
    get() = (apiService as? KmpUntrustedApiService)?.let { name.removeSuffix(" (${it.reason})") } ?: name

/** Whether one is installed that doesn't run until the user trusts it. */
internal fun List<KmpSourceInformation>.waitForTrust() = any { (it.apiService as? KmpUntrustedApiService)?.canTrust == true }

private val byName = compareBy<ExtensionRow.Available, String>(String.CASE_INSENSITIVE_ORDER) { it.item.remote.name }
    .thenBy { it.key }

/** The same for loading and failed, so that a retry keeps focus. */
private fun statusKey(catalog: String) = "status:$catalog"

/**
 * What each chip shows: everything installed, first what waits for the user and then updates, and what the catalogs have
 * besides that.
 *
 * @param installs what is being installed or wasn't, by download link
 */
fun extensionRows(
    installed: List<InstalledItem>,
    catalogs: Map<String, CatalogUi>,
    installs: Map<String, DownloadAndInstallStatus> = emptyMap(),
): Map<ExtensionTab, List<ExtensionRow>> {
    val (plugins, others) = catalogs.entries.partition { it.key == CLOUDSTREAM }
    val infos = installed.map { it.info }
    val offered = catalogs.mapNotNull { (name, catalog) -> (catalog as? CatalogUi.Loaded)?.let { name to it.items.map(RemoteItem::remote) } }
    return mapOf(
        ExtensionTab.Installed to installed.map { if (isBuiltIn(it.info.packageName)) it.copy(update = null) else it }.sortedBy {
            when {
                it.untrusted?.canTrust == true -> 0
                it.update != null -> 1
                else -> 2
            }
        }.map {
            val status = installs[it.update?.downloadLink]
            ExtensionRow.Installed(if (status == null) it else it.copy(installing = status), iconUrl = it.info.iconUrl(offered))
        },
        ExtensionTab.Catalog to others.flatMap { (name, catalog) -> catalogRows(name, catalog, infos, installs) },
        ExtensionTab.CloudStream to plugins.flatMap { (name, catalog) -> catalogRows(name, catalog, infos, installs) },
    )
}

private fun KmpSourceInformation.iconUrl(offered: List<Pair<String, List<KmpRemoteSources>>>): String =
    offered.firstNotNullOfOrNull { (catalog, remotes) -> findRemote(remotes, catalog)?.iconUrl?.ifBlank { null } }.orEmpty()

private fun catalogRows(
    name: String,
    catalog: CatalogUi,
    installed: List<KmpSourceInformation>,
    installs: Map<String, DownloadAndInstallStatus>,
): List<ExtensionRow> {
    fun RemoteItem.isInstalled() = when (state) {
        is RemoteItemState.Installed, is RemoteItemState.UpdateAvailable -> true
        // Also said of an update, without telling the two apart
        is RemoteItemState.Installing -> remote.findInstalled(installed, this.catalog) != null
        RemoteItemState.NotInstalled -> false
    }

    return when (catalog) {
        CatalogUi.Loading -> listOf(ExtensionRow.Loading(name))
        is CatalogUi.Error -> listOf(ExtensionRow.Failed(name, catalog.message))
        is CatalogUi.Loaded -> {
            val items = catalog.items.filterNot { isBuiltIn(it.remote.packageName) }
            val available = items.filterNot { it.isInstalled() }
            when {
                items.isEmpty() -> listOf(ExtensionRow.Header("header:catalog:$name", name, "No extensions in this catalog"))
                available.isEmpty() -> emptyList()
                else -> listOf(ExtensionRow.Header("header:catalog:$name", name)) + available
                    .map {
                        val status = installs[it.remote.downloadLink]
                        ExtensionRow.Available(if (status == null) it else it.copy(state = RemoteItemState.Installing(status)))
                    }
                    // The shared order puts what is being installed first, which would move the row the user is on
                    .sortedWith(byName)
            }
        }
    }
}
