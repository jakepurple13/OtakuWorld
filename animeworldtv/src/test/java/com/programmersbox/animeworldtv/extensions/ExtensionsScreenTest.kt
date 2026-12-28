package com.programmersbox.animeworldtv.extensions

import android.app.Application
import android.content.Intent
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import com.programmersbox.animeworldtv.press
import com.programmersbox.animeworldtv.pressBack
import com.programmersbox.animeworldtv.ui.TvTheme
import com.programmersbox.cloudstream.UntrustedCloudstreamApiService
import com.programmersbox.kmpmodels.KmpRemoteSources
import com.programmersbox.kmpuiviews.presentation.settings.extensions.CatalogUi
import com.programmersbox.kmpuiviews.presentation.settings.extensions.InstalledItem
import com.programmersbox.kmpuiviews.presentation.settings.extensions.RemoteItem
import com.programmersbox.kmpuiviews.presentation.settings.extensions.RemoteItemState
import com.programmersbox.kmpuiviews.presentation.settings.extensions.shelfOrder
import com.programmersbox.kmpuiviews.utils.DownloadAndInstallStatus
import com.programmersbox.kmpuiviews.utils.InstallErrorReason
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(
    application = Application::class,
    sdk = [34],
    qualifiers = "w960dp-h540dp-land-television-notouch",
)
class ExtensionsScreenTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private var rows by mutableStateOf(emptyList<ExtensionRow>())

    /** Every action, in order. */
    private val calls = mutableListOf<String>()
    private var canInstallApks = true
    private var hasInstallPage = true
    private var linkAnswer = CompletableDeferred<String?>()

    private val actions = ExtensionsActions(
        install = { calls += "install ${it.name}" },
        installAll = { calls += "install all ${it.map { remote -> remote.name }}" },
        uninstall = { calls += "uninstall ${it.name}" },
        trust = { calls += "trust ${it.name}" },
        retry = { calls += "retry $it" },
        addRepo = {
            calls += "add $it"
            try {
                linkAnswer.await()
            } catch (e: CancellationException) {
                calls += "stop"
                throw e
            }
        },
        canInstallApks = { canInstallApks },
        openLinkedPhones = { calls += "linked phones" },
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
        compose.setContent { TvTheme { ExtensionsContent(rows, actions) } }
    }

    private fun update(installed: List<InstalledItem> = emptyList(), vararg catalogs: Pair<String, CatalogUi>) {
        set(installed, *catalogs)
        compose.waitForIdle()
    }

    private fun control(text: String) = compose.onNode(hasText(text) and hasClickAction())
    private fun assertFocused(text: String) = control(text).assertIsFocused()
    private fun ok() = compose.press(Key.DirectionCenter)
    private fun down(times: Int = 1) = compose.press(Key.DirectionDown, times)

    // Focus

    @Test
    fun the_first_extension_has_focus() {
        show(listOf(installedItem("A"), installedItem("B", update = remote("B", "2"))), aniyomi(3))
        assertFocused("B")
    }

    @Test
    fun linked_phones_is_above_the_list() {
        show(catalogs = arrayOf(aniyomi(1)))
        assertFocused("Item 0")
        compose.press(Key.DirectionUp, times = 2)
        assertFocused("Linked phones")
        ok()
        assertEquals(listOf("linked phones"), calls)
        down()
        assertFocused("Add a repo link")
    }

    @Test
    fun the_first_run_goes_on_from_here() {
        set(emptyList(), aniyomi(1))
        compose.setContent { TvTheme { ExtensionsContent(rows, actions, onNext = { calls += "next" }) } }
        compose.onNodeWithText("Add your first sources").assertExists()
        compose.onNodeWithText("AnimeWorld plays from extensions that you install.").assertExists()
        control("Linked phones").assertDoesNotExist()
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
        assertFocused("Linked phones")
    }

    @Test
    fun focus_waits_on_the_repo_link_until_a_catalog_has_loaded() {
        show(catalogs = arrayOf("Aniyomi" to CatalogUi.Loading))
        assertFocused("Add a repo link")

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
        down(2)
        assertFocused("Item 2")

        update(
            listOf(installedItem("Item 2")),
            aniyomi(*Array(5) {
                val installed = RemoteItemState.Installed(installedItem("Item 2").info)
                remoteItem("Item $it", if (it == 2) installed else RemoteItemState.NotInstalled)
            }),
        )

        assertFocused("Item 3")
        control("Item 2").assertExists()
    }

    @Test
    fun focus_moves_to_the_row_above_when_the_last_one_is_gone() {
        show(catalogs = arrayOf(aniyomi(3)))
        down(2)
        update(catalogs = arrayOf(aniyomi(2)))
        assertFocused("Item 1")
    }

    @Test
    fun progress_shows_in_the_row_and_leaves_focus_alone() {
        show(catalogs = arrayOf(aniyomi(3)))
        down()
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
        down(30)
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
        show(listOf(installedItem("A")), "Aniyomi" to CatalogUi.Error("No network"), "CloudStream" to CatalogUi.Loading)
        down()
        assertFocused("Couldn't load Aniyomi")
        ok()
        assertEquals(listOf("retry Aniyomi"), calls)

        update(listOf(installedItem("A")), "Aniyomi" to CatalogUi.Loading, "CloudStream" to CatalogUi.Loading)
        assertFocused("Loading Aniyomi…")
        ok()
        assertEquals(listOf("retry Aniyomi"), calls)

        update(listOf(installedItem("A")), aniyomi(3), "CloudStream" to CatalogUi.Loading)
        assertFocused("Item 0")
    }

    // Installing

    @Test
    fun ok_installs_an_available_extension() {
        show(catalogs = arrayOf(aniyomi(3)))
        down()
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
        compose.onNodeWithText("Failed: No space · Press OK to try again", useUnmergedTree = true).assertExists()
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
        down()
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
        down()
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
        compose.press(Key.DirectionUp)
        assertFocused("Update all")
        ok()
        assertEquals(listOf("install all [A, B]"), calls)

        update(listOf(a.copy(installing = DownloadAndInstallStatus.Installing), b))
        control("Update all").assertDoesNotExist()
        assertFocused("A")
    }

    @Test
    fun update_all_asks_for_the_install_page_too() {
        canInstallApks = false
        show(listOf(installedItem("A", update = remote("A", "2")), installedItem("B", update = remote("B", "2"))))
        compose.press(Key.DirectionUp)
        ok()
        assertEquals(listOf("install page"), calls)
    }

    // The panel of an installed extension

    @Test
    fun the_panel_offers_only_uninstall_for_a_current_extension() {
        show(listOf(installedItem("A")))
        ok()
        assertFocused("Uninstall")
        control("Trust").assertDoesNotExist()
        control("Update to 2").assertDoesNotExist()
    }

    @Test
    fun the_panel_updates() {
        show(listOf(installedItem("A", update = remote("A", "2"))))
        ok()
        assertFocused("Update to 2")
        ok()
        assertEquals(listOf("install A"), calls)
        assertFocused("A")
    }

    @Test
    fun the_panel_has_no_update_while_it_is_being_installed() {
        show(listOf(installedItem("A", update = remote("A", "2"), installing = DownloadAndInstallStatus.Installing)))
        ok()
        assertFocused("Uninstall")
        control("Update to 2").assertDoesNotExist()
    }

    @Test
    fun uninstall_asks_first() {
        show(listOf(installedItem("A")))
        ok()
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
        compose.onNodeWithText("Can't be used: Unsupported lib 9", substring = true, useUnmergedTree = true).assertExists()
        ok()
        assertFocused("Uninstall")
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

    // The repo link

    @Test
    fun the_link_panel_says_that_a_repo_is_trusted() {
        openLinkPanel()
        compose.onNodeWithText("Adding a repo also trusts the extensions it signs", substring = true).assertExists()
    }

    private fun field() = compose.onNode(hasSetTextAction())

    private fun openLinkPanel() {
        show()
        ok()
        field().assertIsFocused()
    }

    private fun pressDone() {
        field().performImeAction()
        compose.waitForIdle()
    }

    private fun answerLink(error: String?) {
        linkAnswer.complete(error)
        compose.waitForIdle()
    }

    @Test
    fun done_on_the_keyboard_adds_the_link_and_closes_the_panel() {
        openLinkPanel()
        field().performTextInput(" https://repo.example ")
        pressDone()
        assertEquals(listOf("add https://repo.example"), calls)
        control("Checking…").assertExists()

        answerLink(null)

        field().assertDoesNotExist()
        assertFocused("Add a repo link")
    }

    @Test
    fun down_reaches_the_add_button() {
        openLinkPanel()
        field().performTextInput("https://repo.example")
        down()
        assertFocused("Add")
        ok()
        assertEquals(listOf("add https://repo.example"), calls)
        compose.press(Key.DirectionUp)
        field().assertIsFocused()
    }

    @Test
    fun a_bad_link_shows_its_error_in_the_panel_until_it_is_changed() {
        openLinkPanel()
        field().performTextInput("nonsense")
        pressDone()
        answerLink("Only https links are supported.")

        compose.onNodeWithText("Only https links are supported.").assertIsDisplayed()
        field().assertIsFocused()

        linkAnswer = CompletableDeferred()
        field().performTextInput("s")
        compose.onNodeWithText("Only https links are supported.").assertDoesNotExist()
        pressDone()
        assertEquals(2, calls.size)
    }

    @Test
    fun closing_the_panel_stops_the_check_and_the_next_one_starts_empty() {
        openLinkPanel()
        field().performTextInput("https://repo.example")
        pressDone()
        compose.pressBack()
        field().assertDoesNotExist()
        assertEquals(listOf("add https://repo.example", "stop"), calls)

        ok()
        field().assertIsFocused().assert(hasText(""))
    }
}
