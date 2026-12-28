package com.programmersbox.animeworldtv.extensions

import com.programmersbox.kmpmodels.KmpRemoteSources
import com.programmersbox.kmpuiviews.presentation.settings.extensions.CatalogUi
import com.programmersbox.kmpuiviews.presentation.settings.extensions.InstalledItem
import com.programmersbox.kmpuiviews.presentation.settings.extensions.RemoteItem
import com.programmersbox.kmpuiviews.presentation.settings.extensions.RemoteItemState
import com.programmersbox.kmpuiviews.utils.DownloadAndInstallStatus
import com.programmersbox.kmpuiviews.utils.InstallErrorReason
import org.junit.Assert.assertEquals
import org.junit.Test

class ExtensionRowsTest {

    /** The rows as short text, so that a test shows the whole list. */
    private fun rows(installed: List<InstalledItem> = emptyList(), vararg catalogs: Pair<String, CatalogUi>) =
        extensionRows(installed, mapOf(*catalogs)).values.flatten().map {
            when (it) {
                is ExtensionRow.Header -> "# ${it.title}" + it.note?.let { note -> " ($note)" }.orEmpty()
                is ExtensionRow.Installed -> "installed ${it.item.info.name}"
                is ExtensionRow.Available -> "available ${it.item.remote.name}"
                is ExtensionRow.Loading -> "loading ${it.catalog}"
                is ExtensionRow.Failed -> "failed ${it.catalog}: ${it.message}"
            }
        }

    private fun loaded(vararg items: RemoteItem) = CatalogUi.Loaded(items.toList())

    @Test
    fun installed_come_first_with_updates_before_the_rest() = assertEquals(
        listOf("installed B", "installed D", "installed A", "installed C", "# Aniyomi", "available E"),
        rows(
            listOf(
                installedItem("A"),
                installedItem("B", update = remote("B", version = "2")),
                installedItem("C"),
                installedItem("D", update = remote("D", version = "2")),
            ),
            "Aniyomi" to loaded(remoteItem("E")),
        ),
    )

    @Test
    fun an_installed_extension_is_not_repeated_under_its_catalog() {
        val a = installedItem("A")
        val b = installedItem("B", update = remote("B", version = "2"))
        assertEquals(
            listOf("installed B", "installed A", "# Aniyomi", "available C"),
            rows(
                listOf(a, b),
                "Aniyomi" to loaded(
                    remoteItem("B", RemoteItemState.UpdateAvailable(b.info, "1")),
                    remoteItem("C"),
                    remoteItem("A", RemoteItemState.Installed(a.info)),
                ),
            ),
        )
    }

    @Test
    fun an_installed_extension_has_the_icon_of_its_catalog() {
        val a = installedItem("A")
        val offered = remote("A").copy(iconUrl = "https://repo.example/a.png")
        val rows = extensionRows(
            listOf(a, installedItem("B")),
            mapOf("Broken" to CatalogUi.Error("no"), "Aniyomi" to loaded(remoteItem("A", RemoteItemState.Installed(a.info), remote = offered))),
        )
        assertEquals(
            listOf("https://repo.example/a.png", ""),
            rows.getValue(ExtensionTab.Installed).map { (it as ExtensionRow.Installed).iconUrl },
        )
    }

    // The shared list puts what is being installed first, which would move the row the user just pressed
    @Test
    fun available_extensions_are_in_order_of_name_whatever_their_state() = assertEquals(
        listOf("# Aniyomi", "available a", "available B", "available c"),
        rows(
            catalogs = arrayOf(
                "Aniyomi" to loaded(
                    remoteItem("c", RemoteItemState.Installing(DownloadAndInstallStatus.Installing)),
                    remoteItem("a"),
                    remoteItem("B"),
                ),
            ),
        ),
    )

    @Test
    fun extensions_with_one_name_keep_their_order_while_one_is_installed() {
        val one = remoteItem("One", remote = remote("One").copy(name = "Same"))
        val two = remoteItem("Two", remote = remote("Two").copy(name = "Same"))
        val installing = two.copy(state = RemoteItemState.Installing(DownloadAndInstallStatus.Installing))
        fun keys(vararg items: RemoteItem) = extensionRows(emptyList(), mapOf("Aniyomi" to loaded(*items))).values.flatten().map { it.key }

        assertEquals(keys(one, two), keys(installing, one))
    }

    @Test
    fun an_install_shows_in_the_row_it_is_for() {
        val update = remote("A", version = "2")
        val failed = DownloadAndInstallStatus.Error(InstallErrorReason.GENERIC, "No space")
        val rows = extensionRows(
            installed = listOf(installedItem("A", update = update)),
            catalogs = mapOf(
                "CloudStream" to loaded(
                    remoteItem("A", RemoteItemState.UpdateAvailable(installedItem("A").info, "1"), remote = update),
                    remoteItem("B"),
                    remoteItem("C"),
                ),
            ),
            installs = mapOf(
                update.downloadLink to DownloadAndInstallStatus.Installing,
                remote("B").downloadLink to failed,
            ),
        ).values.flatten()

        assertEquals(
            listOf(DownloadAndInstallStatus.Installing),
            rows.filterIsInstance<ExtensionRow.Installed>().map { it.item.installing },
        )
        assertEquals(
            listOf("B" to RemoteItemState.Installing(failed), "C" to RemoteItemState.NotInstalled),
            rows.filterIsInstance<ExtensionRow.Available>().map { it.item.remote.name to it.item.state },
        )
    }

    // While it downloads, its state no longer says that an older version is installed
    @Test
    fun an_extension_that_is_being_updated_is_not_repeated_either() {
        val downloading = DownloadAndInstallStatus.Downloading(.5f)
        assertEquals(
            listOf("installed A", "# Aniyomi", "available B"),
            rows(
                listOf(installedItem("A", update = remote("A", version = "2"), installing = downloading)),
                "Aniyomi" to loaded(
                    remoteItem("A", RemoteItemState.Installing(downloading)),
                    remoteItem("B", RemoteItemState.Installing(downloading)),
                ),
            ),
        )
    }

    @Test
    fun a_catalog_that_is_loading_or_failed_is_one_row() = assertEquals(
        listOf("loading Aniyomi", "failed CloudStream: No network"),
        rows(catalogs = arrayOf("Aniyomi" to CatalogUi.Loading, "CloudStream" to CatalogUi.Error("No network"))),
    )

    @Test
    fun an_empty_catalog_says_so_and_a_fully_installed_one_is_left_out() {
        val a = installedItem("A")
        assertEquals(
            listOf("installed A", "# CloudStream (No extensions in this catalog)"),
            rows(
                listOf(a),
                "Aniyomi" to loaded(remoteItem("A", RemoteItemState.Installed(a.info))),
                "CloudStream" to loaded(),
            ),
        )
    }

    @Test
    fun every_chip_has_its_own() {
        val rows = extensionRows(
            listOf(installedItem("A")),
            mapOf("AnimeWorld" to CatalogUi.Loading, "CloudStream" to loaded(remoteItem("P")), "Aniyomi" to loaded(remoteItem("B"))),
        )
        assertEquals(ExtensionTab.entries, rows.keys.toList())
        assertEquals(
            listOf(1, 3, 2),
            rows.values.map { it.size },
        )
    }

    @Test
    fun keys_are_unique() {
        fun blank(link: String) =
            RemoteItem(KmpRemoteSources("Same", "", "1", "", link, emptyList()), "Aniyomi", RemoteItemState.NotInstalled)

        val rows = extensionRows(
            installed = listOf(installedItem("A"), installedItem("B", packageName = "")),
            catalogs = mapOf(
                "Aniyomi" to loaded(remoteItem("A"), remoteItem("C"), blank("https://one"), blank("https://two")),
                // The same packages again, in a catalog named like the first heading
                "Installed" to loaded(remoteItem("A", catalog = "Installed"), remoteItem("C", catalog = "Installed")),
                "Loading" to CatalogUi.Loading,
                "Failed" to CatalogUi.Error(null),
            ),
        ).values.flatten()
        assertEquals(rows.size, rows.distinctBy { it.key }.size)
    }

    private val bridge = remote("Aniyomi Bridge", "2").copy(packageName = "com.programmersbox.aniyomibridge")

    @Test
    fun the_old_bridge_is_never_offered() {
        assertEquals(
            listOf("# Aniyomi (No extensions in this catalog)", "# AnimeWorld", "available A"),
            rows(
                catalogs = arrayOf(
                    "Aniyomi" to loaded(remoteItem("Aniyomi Bridge", remote = bridge)),
                    "AnimeWorld" to loaded(remoteItem("Aniyomi Bridge", remote = bridge), remoteItem("A")),
                ),
            ),
        )
    }

    // It is still there, or nobody could uninstall it
    @Test
    fun an_installed_old_bridge_gets_no_update() {
        val row = extensionRows(
            listOf(installedItem("Aniyomi Bridge", update = bridge, packageName = bridge.packageName)), emptyMap(),
        ).getValue(ExtensionTab.Installed).single() as ExtensionRow.Installed
        assertEquals(null, row.item.startableUpdate)
    }

    @Test
    fun what_waits_for_the_user_comes_first() = assertEquals(
        listOf("installed C", "installed B", "installed A", "installed D"),
        rows(
            listOf(
                installedItem("A"),
                installedItem("B", update = remote("B", version = "2")),
                installedItem("C", source = UntrustedSource("C", "Untrusted", canTrust = true)),
                installedItem("D", source = UntrustedSource("D", "Unsigned", canTrust = false)),
            ),
        ),
    )
}
