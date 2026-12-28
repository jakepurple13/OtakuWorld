package com.programmersbox.animeworldtv.extensions

import android.app.Application
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.ColorDrawable
import android.os.Looper
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.programmersbox.animeworldtv.hold
import com.programmersbox.animeworldtv.press
import com.programmersbox.animeworldtv.runUntil
import com.programmersbox.animeworldtv.ui.TvTheme
import com.programmersbox.cloudstream.UntrustedCloudstreamApiService
import com.programmersbox.kmpmodels.KmpApiService
import com.programmersbox.kmpmodels.KmpConfigurableApiService
import com.programmersbox.kmpmodels.KmpRemoteSources
import com.programmersbox.kmpmodels.KmpSourceInformation
import com.programmersbox.kmpuiviews.presentation.settings.extensions.CatalogUi
import com.programmersbox.kmpuiviews.presentation.settings.extensions.InstalledItem
import com.programmersbox.kmpuiviews.presentation.settings.extensions.RemoteItem
import com.programmersbox.kmpuiviews.presentation.settings.extensions.RemoteItemState
import com.programmersbox.kmpuiviews.presentation.settings.extensions.shelfOrder
import com.programmersbox.kmpuiviews.utils.DownloadAndInstallStatus
import com.programmersbox.kmpuiviews.utils.InstallErrorReason
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import java.net.InetAddress
import java.net.ServerSocket
import kotlin.concurrent.thread

@RunWith(RobolectricTestRunner::class)
@Config(
    application = Application::class,
    sdk = [34],
    qualifiers = "w960dp-h540dp-land-television-notouch",
)
class ExtensionsScreenTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private var rows by mutableStateOf(emptyMap<ExtensionTab, List<ExtensionRow>>())

    /** Every action, in order. */
    private val calls = mutableListOf<String>()
    private var canInstallApks = true
    private var hasInstallPage = true
    private var skipped by mutableStateOf(emptySet<String>())

    /** For an extension with more than one. */
    private var sources = emptyList<KmpSourceInformation>()

    private val actions = ExtensionsActions(
        install = { calls += "install ${it.joinToString { remote -> remote.name }}" },
        uninstall = { calls += "uninstall ${it.name}" },
        trust = { calls += "trust ${it.name}" },
        retry = { calls += "retry $it" },
        setSkipped = { packageName, skip ->
            calls += "skip $packageName $skip"
            skipped = if (skip) skipped + packageName else skipped - packageName
        },
        openPreferences = { calls += "preferences of ${it.serviceName}" },
        openRepos = { calls += "repos" },
        canInstallApks = { canInstallApks },
        openInstallPage = {
            calls += "install page"
            hasInstallPage
        },
    )

    private fun set(installed: List<InstalledItem> = emptyList(), vararg catalogs: Pair<String, CatalogUi>) {
        rows = extensionRows(installed, mapOf(*catalogs))
    }

    private fun aniyomi(vararg items: RemoteItem) = "Aniyomi" to CatalogUi.Loaded(items.toList())
    private fun aniyomi(count: Int) = aniyomi(*Array(count) { remoteItem("Item $it") })

    private fun show(installed: List<InstalledItem> = emptyList(), vararg catalogs: Pair<String, CatalogUi>) {
        set(installed, *catalogs)
        compose.setContent { TvTheme { ExtensionsContent(rows, actions, skipped, sources) } }
    }

    private fun update(installed: List<InstalledItem> = emptyList(), vararg catalogs: Pair<String, CatalogUi>) {
        set(installed, *catalogs)
        compose.waitForIdle()
    }

    private fun control(text: String) = compose.onNode(hasText(text) and hasClickAction())
    private fun assertFocused(text: String) = compose.onNode(hasText(text) and isFocused()).assertExists()
    private fun ok() = compose.press(Key.DirectionCenter)
    private fun hold() = compose.hold(Key.DirectionCenter)
    private fun down(times: Int = 1) = compose.press(Key.DirectionDown, times)
    private fun right() = compose.press(Key.DirectionRight)

    private fun isInHeader() = listOf("Installed", "Catalog", "CloudStream", "Repos", "Update all")
        .any { compose.onAllNodes(isFocused() and hasText(it, substring = true)).fetchSemanticsNodes().isNotEmpty() }

    /** To the first chip. */
    private fun toHeader() {
        repeat(10) { if (!isInHeader()) compose.press(Key.DirectionUp) }
        // The menu is to the left of the first chip, and not on this page
        compose.press(Key.DirectionLeft, times = 5)
        assertFocused("Installed")
    }

    private fun toUpdateAll() {
        toHeader()
        compose.press(Key.DirectionRight, times = 4)
        compose.onNode(isFocused() and hasText("Update all", substring = true)).assertExists()
    }

    private class ConfigurableSource(name: String) : KmpConfigurableApiService, KmpApiService by FakeSource(name)

    @Test
    fun three_chips() {
        fun plugin(name: String) = remoteItem(name, catalog = "CloudStream", remote = remote(name, link = "https://repo.example/$name.cs3"))
        show(
            List(3) { installedItem("Old $it", update = remote("Old $it", "2")) } + installedItem("New"),
            aniyomi(3), "CloudStream" to CatalogUi.Loaded(listOf(plugin("Plugin"))),
        )
        assertFocused("Old 0")
        control("Installed").assertIsSelected()
        control("Repos").assertExists()
        control("Update all (3)").assertExists()
        control("Item 0").assertDoesNotExist()

        // Two columns
        right()
        assertFocused("Old 1")
        down()
        assertFocused("New")
        // A focused one is a little larger
        val (left, end) = listOf("Old 0", "Old 1").map { control(it).getBoundsInRoot() }
        assertEquals(left.top, end.top)

        compose.press(Key.DirectionLeft)
        compose.press(Key.DirectionUp, times = 2)
        // The chip that is chosen, and not the one right above
        assertFocused("Installed")
        right()
        assertFocused("Catalog")
        // Looking around with the focus changes nothing
        control("Old 0").assertExists()
        ok()
        control("Item 0").assertExists()
        control("Old 0").assertDoesNotExist()
        assertFocused("Catalog")
        right()
        ok()
        control("Plugin").assertExists()
        control("Item 0").assertDoesNotExist()
        down()
        assertFocused("Plugin")
        ok()
        assertEquals(listOf("install Plugin"), calls)
    }

    @Test
    fun hold_for_more() {
        val a = ConfigurableSource("A")
        show(listOf(installedItem("A", update = remote("A", "2"), source = a)))
        hold()
        listOf("Update to 2", "Preferences", "Skip in update checks", "Uninstall").forEach { control(it).assertExists() }
        control("Trust").assertDoesNotExist()
        assertFocused("Update to 2")
        down()
        ok()
        assertEquals(listOf("preferences of A"), calls)
        assertFocused("A")

        hold()
        down(2)
        ok()
        assertEquals("skip package.A true", calls.last())
        assertFocused("A")
        hold()
        down(2)
        assertFocused("Check for updates again")
        ok()
        assertEquals("skip package.A false", calls.last())
    }

    @Test
    fun hold_offers_the_preferences_of_every_source() {
        val sub = ConfigurableSource("Sub")
        sources = listOf(sub, ConfigurableSource("Dub"), FakeSource("Plain"))
            .map { KmpSourceInformation(it, it.serviceName, null, "package.A") } +
            KmpSourceInformation(ConfigurableSource("Other"), "Other", null, "package.B")
        show(listOf(installedItem("A", source = sub)))
        hold()
        assertFocused("Preferences of Sub")
        control("Preferences of Dub").assertExists()
        control("Preferences of Other").assertDoesNotExist()
        control("Preferences of Plain").assertDoesNotExist()
    }

    @Test
    fun an_error_says_why() {
        fun item(status: DownloadAndInstallStatus) = remoteItem("A", RemoteItemState.Installing(status))
        val failed = DownloadAndInstallStatus.Error(InstallErrorReason.STORAGE, "No space")
        show(listOf(installedItem("B", update = remote("B", "2"), installing = failed)), aniyomi(item(failed)))
        compose.onNodeWithText("Failed: No space", substring = true, useUnmergedTree = true).assertExists()
        assertFocused("Try again")
        hold()
        assertFocused("Try again")
        ok()
        assertEquals(listOf("install B"), calls)

        toHeader()
        right()
        ok()
        down()
        assertFocused("A")
        hold()
        assertFocused("Try again")
        ok()
        assertEquals("install A", calls.last())

        update(emptyList(), aniyomi(item(DownloadAndInstallStatus.Cancelled)))
        compose.onNodeWithText("Not confirmed", substring = true, useUnmergedTree = true).assertExists()
        ok()
        assertEquals(3, calls.size)
    }

    // The first one that is installed doesn't take the page away
    @Test
    fun the_first_install_leaves_the_catalog_open() {
        show(catalogs = arrayOf(aniyomi(3)))
        val installed = RemoteItemState.Installed(installedItem("Item 0").info)
        update(listOf(installedItem("Item 0")), aniyomi(remoteItem("Item 0", installed), remoteItem("Item 1"), remoteItem("Item 2")))
        assertFocused("Item 1")
        control("Catalog").assertIsSelected()
    }

    @Test
    fun without_extensions_the_repos_are_the_way() {
        show(emptyList(), "Aniyomi" to CatalogUi.Loaded(emptyList()))
        assertFocused("Repos")
        ok()
        assertEquals(listOf("repos"), calls)
        compose.press(Key.DirectionLeft, times = 3)
        assertFocused("Installed")
        ok()
        compose.onNodeWithText("Nothing is installed yet", substring = true).assertExists()
    }

    // Focus

    @Test
    fun the_first_extension_has_focus() {
        show(listOf(installedItem("A"), installedItem("B", update = remote("B", "2"))), aniyomi(3))
        assertFocused("B")
    }

    @Test
    fun the_first_run_goes_on_from_here() {
        set(emptyList(), aniyomi(1))
        compose.setContent { TvTheme { ExtensionsContent(rows, actions, onNext = { calls += "next" }) } }
        compose.onNodeWithText("Add your first sources").assertExists()
        compose.onNodeWithText("AnimeWorld plays from extensions that you install.").assertExists()
        compose.press(Key.DirectionUp, times = 2)
        assertFocused("Next")
        ok()
        assertEquals(listOf("next"), calls)
    }

    @Test
    fun an_open_setup_can_be_continued() {
        var isOpen by mutableStateOf(true)
        set(emptyList(), aniyomi(1))
        compose.setContent { TvTheme { ExtensionsContent(rows, actions, onContinueSetup = { calls += "setup" }.takeIf { isOpen }) } }
        assertFocused("Item 0")
        compose.press(Key.DirectionUp, times = 2)
        assertFocused("Continue setup")
        ok()
        assertEquals(listOf("setup"), calls)
        isOpen = false
        compose.waitForIdle()
        // What took its place
        assertFocused("Installed")
    }

    @Test
    fun focus_waits_on_repos_until_a_catalog_has_loaded() {
        show(catalogs = arrayOf("Aniyomi" to CatalogUi.Loading))
        assertFocused("Repos")

        update(catalogs = arrayOf(aniyomi(3)))

        assertFocused("Item 0")
    }

    // Focus would change under a user who is about to press OK
    @Test
    fun a_catalog_that_loads_above_does_not_move_focus_again() {
        show(catalogs = arrayOf("AnimeWorld" to CatalogUi.Loading, aniyomi(3)))
        assertFocused("Item 0")

        update(catalogs = arrayOf("AnimeWorld" to CatalogUi.Loaded(listOf(remoteItem("New", catalog = "AnimeWorld"))), aniyomi(3)))

        assertFocused("Item 0")
    }

    @Test
    fun focus_moves_to_the_next_row_when_an_extension_was_installed() {
        show(catalogs = arrayOf(aniyomi(5)))
        down()
        assertFocused("Item 2")

        update(
            listOf(installedItem("Item 2")),
            aniyomi(*Array(5) {
                val installed = RemoteItemState.Installed(installedItem("Item 2").info)
                remoteItem("Item $it", if (it == 2) installed else RemoteItemState.NotInstalled)
            }),
        )

        assertFocused("Item 3")
        control("Item 2").assertDoesNotExist()
        toHeader()
        ok()
        control("Item 2").assertExists()
    }

    @Test
    fun focus_moves_to_the_row_above_when_the_last_one_is_gone() {
        show(catalogs = arrayOf(aniyomi(3)))
        down()
        update(catalogs = arrayOf(aniyomi(2)))
        assertFocused("Item 1")
    }

    @Test
    fun progress_shows_in_the_row_and_leaves_focus_alone() {
        show(catalogs = arrayOf(aniyomi(3)))
        right()
        val downloading = RemoteItemState.Installing(DownloadAndInstallStatus.Downloading(.4f))
        update(catalogs = arrayOf(aniyomi(remoteItem("Item 0"), remoteItem("Item 1", downloading), remoteItem("Item 2"))))

        assertFocused("Item 1")
        control("Item 1").assertExists()
        compose.onNodeWithText("Downloading 40%", useUnmergedTree = true).assertExists()
    }

    /** A long catalog as the view model orders them, with item 40 in [state]. */
    private fun longCatalog(state: RemoteItemState) = aniyomi(
        *List(60) { remoteItem("Item ${10 + it}", if (it == 30) state else RemoteItemState.NotInstalled) }
            .shelfOrder().toTypedArray()
    )

    @Test
    fun installing_from_far_down_a_catalog_keeps_the_place() {
        show(catalogs = arrayOf(longCatalog(RemoteItemState.NotInstalled)))
        down(15)
        assertFocused("Item 40")
        val before = control("Item 40").getBoundsInRoot()

        update(catalogs = arrayOf(longCatalog(RemoteItemState.Installing(DownloadAndInstallStatus.Downloading(.2f)))))
        assertFocused("Item 40")
        assertEquals(before, control("Item 40").getBoundsInRoot())

        val installed = installedItem("Item 40")
        update(listOf(installed), longCatalog(RemoteItemState.Installed(installed.info)))
        assertFocused("Item 41")
        control("Item 41").assertIsDisplayed()
    }

    @Test
    fun a_focused_row_that_moves_far_stays_on_screen() {
        fun installed(update: KmpRemoteSources?) = List(60) { installedItem("Item $it", update = update.takeIf { _ -> it == 40 }) }
        show(installed(remote("Item 40", "2")))
        assertFocused("Item 40")

        // Once updated it is no longer among the updates at the top
        update(installed(null))

        assertFocused("Item 40")
        control("Item 40").assertIsDisplayed()
    }

    @Test
    fun a_failed_catalog_can_be_retried_and_keeps_focus_until_its_rows_are_there() {
        show(emptyList(), "Aniyomi" to CatalogUi.Error("No network"), "CloudStream" to CatalogUi.Loading)
        down()
        assertFocused("Couldn't load Aniyomi")
        ok()
        assertEquals(listOf("retry Aniyomi"), calls)

        update(emptyList(), "Aniyomi" to CatalogUi.Loading, "CloudStream" to CatalogUi.Loading)
        assertFocused("Loading Aniyomi…")
        ok()
        assertEquals(listOf("retry Aniyomi"), calls)

        update(emptyList(), aniyomi(3), "CloudStream" to CatalogUi.Loading)
        assertFocused("Item 0")
    }

    // Installing

    @Test
    fun ok_installs_an_available_extension() {
        show(catalogs = arrayOf(aniyomi(3)))
        right()
        ok()
        assertEquals(listOf("install Item 1"), calls)
    }

    @Test
    fun ok_does_not_install_twice_but_tries_a_failed_install_again() {
        fun item(status: DownloadAndInstallStatus) = aniyomi(remoteItem("A", RemoteItemState.Installing(status)))
        show(catalogs = arrayOf(item(DownloadAndInstallStatus.Installing)))
        ok()
        assertEquals(emptyList<String>(), calls)

        update(catalogs = arrayOf(item(DownloadAndInstallStatus.Error(InstallErrorReason.STORAGE, "No space"))))
        compose.onNodeWithText("Failed: No space", useUnmergedTree = true).assertExists()
        ok()
        assertEquals(listOf("install A"), calls)
    }

    @Test
    fun an_extension_without_a_download_is_not_installed() {
        show(catalogs = arrayOf(aniyomi(remoteItem("A", remote = remote("A", link = "")))))
        ok()
        assertEquals(emptyList<String>(), calls)
        compose.onNodeWithText("No download link", useUnmergedTree = true).assertExists()
    }

    @Test
    fun the_first_install_opens_the_install_page_and_can_be_repeated() {
        canInstallApks = false
        show(catalogs = arrayOf(aniyomi(3)))
        right()
        ok()
        assertEquals(listOf("install page"), calls)

        canInstallApks = true
        assertFocused("Item 1")
        ok()
        assertEquals(listOf("install page", "install Item 1"), calls)
    }

    @Test
    fun a_tv_without_the_install_page_says_what_to_do() {
        canInstallApks = false
        hasInstallPage = false
        show(catalogs = arrayOf(aniyomi(3)))
        right()
        ok()

        compose.onNodeWithText("Allow installs first").assertExists()
        assertFocused("Close")
        ok()
        assertFocused("Item 1")
        assertEquals(listOf("install page"), calls)
    }

    @Test
    fun a_cloudstream_plugin_needs_no_install_page() {
        canInstallApks = false
        show(catalogs = arrayOf(aniyomi(remoteItem("A", remote = remote("A", link = "https://repo.example/A.cs3?raw=1")))))
        ok()
        assertEquals(listOf("install A"), calls)
    }

    @Test
    fun the_install_page_opens_for_this_app() {
        shadowOf(compose.activity.application).checkActivities(false)
        assertTrue(compose.activity.openInstallPage())

        val intent: Intent = shadowOf(compose.activity).nextStartedActivity
        assertEquals(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, intent.action)
        assertEquals("package:${compose.activity.packageName}", intent.dataString)
    }

    @Test
    fun a_missing_install_page_does_not_crash() {
        shadowOf(compose.activity.application).checkActivities(true)
        assertFalse(compose.activity.openInstallPage())
    }

    // Updates

    @Test
    fun update_all_is_there_for_more_than_one_update() {
        val a = installedItem("A", update = remote("A", "2"))
        val b = installedItem("B", update = remote("B", "2"))
        show(listOf(a, b))
        toUpdateAll()
        ok()
        assertEquals(listOf("install A, B"), calls)

        update(listOf(a.copy(installing = DownloadAndInstallStatus.Installing), b))
        compose.onNodeWithText("Update all", substring = true).assertDoesNotExist()
        // Not on an extension, where a second OK would do something to it, and not where that opens a page
        assertFocused("Installed")
        ok()
        assertEquals(listOf("install A, B"), calls)
        // It stays there, whatever happens to the rows
        update(listOf(a.copy(installing = DownloadAndInstallStatus.Installing), b.copy(installing = WaitingToInstall)))
        assertFocused("Installed")
        update(listOf(b))
        assertFocused("Installed")
    }

    @Test
    fun update_all_asks_for_the_install_page_too() {
        canInstallApks = false
        show(listOf(installedItem("A", update = remote("A", "2")), installedItem("B", update = remote("B", "2"))))
        toUpdateAll()
        ok()
        assertEquals(listOf("install page"), calls)
    }

    @Test
    fun ok_updates_and_other_extensions_open_their_panel() {
        show(listOf(installedItem("A", update = remote("A", "2")), installedItem("B")))
        ok()
        assertEquals(listOf("install A"), calls)
        right()
        assertFocused("B")
        ok()
        assertFocused("Skip in update checks")
    }

    // The panel of an installed extension

    @Test
    fun the_panel_of_a_current_extension() {
        show(listOf(installedItem("A")))
        hold()
        assertFocused("Skip in update checks")
        down()
        assertFocused("Uninstall")
        control("Trust").assertDoesNotExist()
        control("Preferences").assertDoesNotExist()
        control("Update to 2").assertDoesNotExist()
    }

    @Test
    fun the_panel_updates() {
        show(listOf(installedItem("A", update = remote("A", "2"))))
        hold()
        assertFocused("Update to 2")
        ok()
        assertEquals(listOf("install A"), calls)
        assertFocused("A")
    }

    @Test
    fun ok_does_nothing_while_an_update_is_being_installed() {
        val a = installedItem("A", update = remote("A", "2"))
        show(listOf(a))
        ok()
        update(listOf(a.copy(installing = WaitingToInstall)))
        ok()
        ok()
        assertEquals(listOf("install A"), calls)
        control("Skip in update checks").assertDoesNotExist()
        assertFocused("A")
        hold()
        assertFocused("Skip in update checks")
    }

    /** As Android has it. Says on which thread it was drawn. */
    private class AppIcon : ColorDrawable(android.graphics.Color.RED) {
        @Volatile
        var thread: Thread? = null
        override fun draw(canvas: Canvas) {
            thread = Thread.currentThread()
            super.draw(canvas)
        }
    }

    private fun installApp(packageName: String, icon: AppIcon?) = shadowOf(compose.activity.packageManager).run {
        installPackage(PackageInfo().apply {
            this.packageName = packageName
            applicationInfo = ApplicationInfo().apply {
                this.packageName = packageName
                this.icon = if (icon == null) 0 else 1
            }
        })
        if (icon != null) setApplicationIcon(packageName, icon)
    }

    /** Answers everything with a red picture. */
    private fun iconServer() = ServerSocket(0, 0, InetAddress.getLoopbackAddress()).also { server ->
        val picture = ByteArrayOutputStream().also {
            Bitmap.createBitmap(200, 200, Bitmap.Config.ARGB_8888).apply { eraseColor(android.graphics.Color.RED) }
                .compress(Bitmap.CompressFormat.PNG, 100, it)
        }.toByteArray()
        thread {
            // Until it is closed
            runCatching {
                while (true) server.accept().use {
                    val request = it.getInputStream().bufferedReader()
                    while (!request.readLine().isNullOrEmpty()) Unit
                    it.getOutputStream().run {
                        write("HTTP/1.1 200 OK\r\nContent-Type: image/png\r\nContent-Length: ${picture.size}\r\nConnection: close\r\n\r\n".toByteArray())
                        write(picture)
                    }
                }
            }
        }
    }

    private fun hasRed(row: String): Boolean {
        val picture = control(row).captureToImage().toPixelMap()
        return (0 until picture.width).any { x -> picture[x, picture.height / 2] == Color.Red }
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun an_installed_extension_has_its_own_icon() = iconServer().use { catalog ->
        val icon = AppIcon()
        installApp("package.A", icon)
        installApp("package.B", null)
        val b = installedItem("B")
        val offered = remote("B").copy(iconUrl = "http://127.0.0.1:${catalog.localPort}/icon.png")
        show(
            listOf(installedItem("A", update = remote("A", "2")), b, installedItem("C")),
            aniyomi(remoteItem("B", RemoteItemState.Installed(b.info), remote = offered)),
        )
        compose.runUntil { hasRed("A") }
        assertNotEquals(Looper.getMainLooper().thread, icon.thread)
        // The app has none, but its catalog has
        compose.runUntil { hasRed("B") }
        assertFalse(hasRed("C"))
    }

    @Test
    fun the_panel_has_no_update_while_it_is_being_installed() {
        show(listOf(installedItem("A", update = remote("A", "2"), installing = DownloadAndInstallStatus.Installing)))
        hold()
        assertFocused("Skip in update checks")
        control("Update to 2").assertDoesNotExist()
    }

    @Test
    fun uninstall_asks_first() {
        show(listOf(installedItem("A")))
        ok()
        down()
        ok()
        compose.onNodeWithText("Uninstall A?").assertExists()
        assertFocused("Cancel")
        assertEquals(emptyList<String>(), calls)

        down()
        ok()
        assertEquals(listOf("uninstall A"), calls)
        assertFocused("A")
    }

    @Test
    fun an_untrusted_extension_says_so_and_pressing_ok_twice_does_not_trust_it() {
        show(listOf(installedItem("A", source = UntrustedSource("A", "Unknown signature", canTrust = true))))
        compose.onNodeWithText("Untrusted", substring = true, useUnmergedTree = true).assertExists()

        ok()
        compose.onNodeWithText("This extension is untrusted", substring = true).assertExists()
        assertFocused("Trust")
        ok()
        compose.onNodeWithText("Trust A?").assertExists()
        assertFocused("Cancel")
        ok()
        assertEquals(emptyList<String>(), calls)
        assertFocused("A")
    }

    @Test
    fun trust_is_given_after_saying_yes() {
        show(listOf(installedItem("A", source = UntrustedSource("A", "Unknown signature", canTrust = true))))
        ok()
        ok()
        down()
        ok()
        assertEquals(listOf("trust A"), calls)
    }

    @Test
    fun an_extension_that_cannot_be_trusted_says_why_and_offers_no_trust() {
        show(listOf(installedItem("A", source = UntrustedSource("A", "Unsupported lib 9", canTrust = false))))
        compose.onNodeWithText("Can't be used: it was made for another version of the app", substring = true, useUnmergedTree = true).assertExists()
        ok()
        assertFocused("Skip in update checks")
        control("Trust").assertDoesNotExist()
    }

    // A CloudStream plugin is trusted by its repo, and every other plugin of that repo with it
    @Test
    fun trusting_a_cloudstream_plugin_names_its_repo_and_says_what_else_it_trusts() {
        val source = UntrustedCloudstreamApiService(
            internalName = "A",
            repoUrl = "https://repo.example/repo.json",
            reason = "Untrusted repo: https://repo.example/repo.json",
            canTrust = true,
            onTrust = { error("Only the view model may call this") },
        )
        show(listOf(installedItem("A", source = source)))
        ok()
        ok()

        compose.onNodeWithText("Trust this repo?").assertExists()
        compose.onNodeWithText(
            "A comes from https://repo.example/repo.json. This trusts the whole repo: everything installed from it, " +
                "now or later, will run its own code on this TV."
        ).assertExists()
        assertFocused("Cancel")
        down()
        assertFocused("Trust the repo")
        ok()
        assertEquals(listOf("trust A"), calls)
    }

    // The loaders put the reason behind the name
    @Test
    fun a_broken_plugin_has_a_plain_name_and_a_short_reason() {
        val reason = "Failed to load: java.lang.NoSuchFieldError: \$stable in /data/user/0/app/files/a.jar"
        val item = installedItem("Anichi", source = UntrustedSource("Anichi", reason, canTrust = false))
        show(listOf(item.copy(info = item.info.copy(name = "Anichi ($reason)"))))
        assertFocused("Anichi")
        compose.onNodeWithText("Can't be used: it couldn't be loaded · Version 1", useUnmergedTree = true).assertExists()
        ok()
        down()
        assertFocused("Uninstall")
        ok()
        compose.onNodeWithText("Uninstall Anichi?").assertExists()
        listOf("java", "/data", "stable").forEach {
            compose.onNodeWithText(it, substring = true, useUnmergedTree = true).assertDoesNotExist()
        }
    }

    @Test
    fun an_untrusted_plugin_shows_no_link_in_the_list() {
        val reason = "Untrusted repo: https://repo.example/repo.json"
        val item = installedItem("A", source = UntrustedSource("A", reason, canTrust = true))
        show(listOf(item.copy(info = item.info.copy(name = "A ($reason)"))))
        assertFocused("A")
        ok()
        compose.onNodeWithText("repo.example", substring = true, useUnmergedTree = true).assertDoesNotExist()
        ok()
        compose.onNodeWithText("Trust A?").assertExists()
    }
}
