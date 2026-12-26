package com.programmersbox.animeworldtv.extensions

import com.programmersbox.kmpuiviews.presentation.settings.extensions.CatalogUi
import com.programmersbox.kmpuiviews.presentation.settings.extensions.InstalledItem
import com.programmersbox.kmpuiviews.presentation.settings.extensions.RemoteItem
import com.programmersbox.kmpuiviews.presentation.settings.extensions.RemoteItemState
import com.programmersbox.kmpuiviews.presentation.settings.extensions.findInstalled
import com.programmersbox.kmpuiviews.utils.DownloadAndInstallStatus

/** One line of the Extensions list. Each kind has its own prefix in [key], because any name can be a catalog's. */
sealed interface ExtensionRow {
    val key: String

    /** The only kind that can't have focus. */
    data class Header(override val key: String, val title: String, val note: String? = null) : ExtensionRow

    data class Installed(val item: InstalledItem) : ExtensionRow {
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

private val byName = compareBy<ExtensionRow.Available, String>(String.CASE_INSENSITIVE_ORDER) { it.item.remote.name }
    .thenBy { it.key }

/** The same for loading and failed, so that a retry keeps focus. */
private fun statusKey(catalog: String) = "status:$catalog"

/**
 * Everything installed, updates first, then what each catalog has besides that.
 *
 * @param catalogInstalls the installs that catalogs do themselves, by download link
 */
fun extensionRows(
    installed: List<InstalledItem>,
    catalogs: Map<String, CatalogUi>,
    catalogInstalls: Map<String, DownloadAndInstallStatus> = emptyMap(),
): List<ExtensionRow> = buildList {
    if (installed.isNotEmpty()) {
        add(ExtensionRow.Header("header:installed", "Installed"))
        installed.sortedBy { it.update == null }.mapTo(this) {
            val status = catalogInstalls[it.update?.downloadLink]
            ExtensionRow.Installed(if (status == null) it else it.copy(installing = status))
        }
    }
    val infos = installed.map { it.info }

    fun RemoteItem.isInstalled() = when (state) {
        is RemoteItemState.Installed, is RemoteItemState.UpdateAvailable -> true
        // Also said of an update, without telling the two apart
        is RemoteItemState.Installing -> remote.findInstalled(infos, catalog) != null
        RemoteItemState.NotInstalled -> false
    }

    catalogs.forEach { (name, catalog) ->
        when (catalog) {
            CatalogUi.Loading -> add(ExtensionRow.Loading(name))
            is CatalogUi.Error -> add(ExtensionRow.Failed(name, catalog.message))
            is CatalogUi.Loaded -> {
                val available = catalog.items.filterNot { it.isInstalled() }
                if (catalog.items.isEmpty()) {
                    add(ExtensionRow.Header("header:catalog:$name", name, "No extensions in this catalog"))
                } else if (available.isNotEmpty()) {
                    add(ExtensionRow.Header("header:catalog:$name", name))
                    available
                        .map {
                            val status = catalogInstalls[it.remote.downloadLink]
                            ExtensionRow.Available(if (status == null) it else it.copy(state = RemoteItemState.Installing(status)))
                        }
                        // The shared order puts what is being installed first, which would move the row the user is on
                        .sortedWith(byName)
                        .let(::addAll)
                }
            }
        }
    }
}
