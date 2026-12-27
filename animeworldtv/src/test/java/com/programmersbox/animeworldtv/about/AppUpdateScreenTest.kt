package com.programmersbox.animeworldtv.about

import android.app.Application
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.lifecycle.Lifecycle
import com.programmersbox.animeworldtv.data.BackupKey
import com.programmersbox.animeworldtv.data.DataPage
import com.programmersbox.animeworldtv.data.StorageKey
import com.programmersbox.animeworldtv.home.TvHome
import com.programmersbox.animeworldtv.player.TestPreferences
import com.programmersbox.animeworldtv.press
import com.programmersbox.animeworldtv.runUntil
import com.programmersbox.animeworldtv.settings.sections.AboutSection
import com.programmersbox.datastore.DataStoreHandling
import com.programmersbox.datastore.otakuDataStore
import com.programmersbox.kmpuiviews.domain.AppUpdate
import com.programmersbox.kmpuiviews.domain.AppUpdateRepository
import com.programmersbox.kmpuiviews.domain.AppUpdateStatusStore
import com.programmersbox.kmpuiviews.presentation.Screen
import com.programmersbox.kmpuiviews.presentation.releasenotes.update.AppUpdateViewModel
import com.programmersbox.kmpuiviews.releasenotes.ReleaseNotesBuildInfo
import com.programmersbox.kmpuiviews.repository.DownloadStateInterface
import com.programmersbox.kmpuiviews.utils.DownloadAndInstallStatus
import com.programmersbox.kmpuiviews.utils.InstallErrorReason
import com.programmersbox.kmpuiviews.KmpGenericInfo
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.compose.KoinIsolatedContext
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34], qualifiers = "w960dp-h540dp-land-television-notouch")
class AppUpdateScreenTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val page by lazy { DataPage(compose) }
    private val downloads = TestDownloads()
    private val statuses = AppUpdateStatusStore()
    private var freeBytes = 1_000_000_000L
    private val wanted by lazy { WantedUpdate(compose.activity) }

    @Before
    fun newPreferences() {
        otakuDataStore = TestPreferences()
    }

    private fun allow(isAllowed: Boolean = true) =
        shadowOf(compose.activity.packageManager).setCanRequestPackageInstalls(isAllowed)

    private fun show(updates: AppUpdateRepository = testUpdates()) {
        val koin = koinApplication {
            modules(module {
                single { wanted }
                single { updates }
                single<DownloadStateInterface> { downloads }
                single { statuses }
                single<KmpGenericInfo> { TvFileInfo }
            })
        }
        val build = ReleaseNotesBuildInfo("AnimeWorldTV", "34.0.0-noFirebase", isPrerelease = false)
        val viewModel = compose.runOnUiThread {
            AppUpdateViewModel(false, updates, testNotes(), statuses, downloads, TvFileInfo, build)
        }
        page.show { KoinIsolatedContext(koin) { AppUpdateScreen(viewModel, freeBytes = { freeBytes }) } }
    }

    private fun status(status: DownloadAndInstallStatus?) =
        if (status == null) statuses.clear(FILE_URL) else statuses.update(FILE_URL, status)

    private fun leaveAndReturn(meanwhile: () -> Unit = {}) {
        compose.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
        meanwhile()
        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
    }

    private fun assertOneButtonHasFocus() =
        assertEquals(1, compose.onAllNodes(isFocused()).fetchSemanticsNodes().size)

    // region Whether there is one

    private fun ask(status: HttpStatusCode?, release: AppUpdate.AppUpdates = release(), size: Long? = FILE_SIZE, requests: MutableList<String> = mutableListOf()) =
        runBlocking { release.forThisTv("34.0.0-noFirebase", { animetvNoFirebaseFile }, site(status, size, requests)) }

    @Test
    fun a_release_counts_only_with_the_tvs_own_file() {
        val requests = mutableListOf<String>()
        assertEquals("34.1.0", ask(HttpStatusCode.OK, requests = requests)?.updateRealVersion)
        assertEquals(listOf("HEAD $FILE_URL"), requests)

        // The page that says "not found" has a size too
        assertNull(ask(HttpStatusCode.NotFound, size = 9)!!.updateRealVersion)
        assertNull(ask(HttpStatusCode.OK, size = null)!!.updateRealVersion)

        requests.clear()
        assertNull(ask(HttpStatusCode.OK, release(tvFile = null), requests = requests)!!.updateRealVersion)
        assertNull(ask(HttpStatusCode.OK, release(tvFile = ""), requests = requests)!!.updateRealVersion)
        assertNull(ask(HttpStatusCode.OK, release(url = null), requests = requests)!!.updateRealVersion)
        // Nor for a version that it already has
        assertEquals("34.0.0", ask(HttpStatusCode.OK, release("34.0.0"), requests = requests)!!.updateRealVersion)
        assertEquals(emptyList<String>(), requests)
    }

    @Test
    fun not_knowing_is_not_the_same_as_no_file() {
        assertNull(ask(status = null))
        assertNull(ask(HttpStatusCode.ServiceUnavailable))
    }

    private fun showAbout(updates: AppUpdateRepository) {
        val koin = koinApplication { modules(module { single { updates } }) }
        page.show { KoinIsolatedContext(koin) { AboutSection.Content(Modifier) } }
        runBlocking { updates.check() }
    }

    @Test
    fun no_tv_file_no_offer() {
        val updates = testUpdates(site(HttpStatusCode.NotFound, size = 9))
        showAbout(updates)
        page.waitFor("App update", "Up to date")
        // What Home and the notification follow
        assertNull(runBlocking { updates.promptedUpdate.first() })
    }

    @Test
    fun about_says_when_it_could_not_check() {
        showAbout(testUpdates(site(status = null)))
        page.waitFor("App update", "Couldn't check")
    }

    @Test
    fun about_opens_the_update() {
        showAbout(testUpdates())
        page.waitFor("App update", "34.1.0 is ready")
        page.waitForFocus("App update")
        page.ok()
        assertEquals(Screen.AppUpdate(startDownload = false), page.navigation.backStack.last())
    }

    @Test
    fun an_offer_that_was_skipped_or_put_off_is_not_prompted() = runBlocking {
        val updates = testUpdates()
        updates.check()
        assertEquals("34.1.0", updates.promptedUpdate.first()?.updateRealVersion)
        updates.skip("34.1.0")
        assertNull(updates.promptedUpdate.first())
        updates.undoSkip()
        updates.snooze()
        assertNull(updates.promptedUpdate.first())
    }

    // endregion

    // region The page

    @Test
    fun every_phase_has_a_page() {
        allow()
        show()
        page.waitForFocus("Download and install")
        page.waitFor("34.0.0 to 34.1.0")
        page.waitFor("58 MB")
        page.waitFor("Install allowed")
        page.waitFor("Enough space")
        assertOneButtonHasFocus()

        fun check(status: DownloadAndInstallStatus, text: String, button: String) {
            status(status)
            page.waitFor(text)
            page.waitForFocus(button)
            assertOneButtonHasFocus()
        }
        fun failed(reason: InstallErrorReason) = DownloadAndInstallStatus.Error(reason, "secret message")
        check(DownloadAndInstallStatus.Downloading(.42f), "Downloading, 42%", "Stop")
        check(failed(InstallErrorReason.GENERIC), "The download failed", "Try again")
        check(DownloadAndInstallStatus.PendingUserAction, "Android asks", "Stop")
        check(DownloadAndInstallStatus.Installing, "Installing.", "Go back")
        check(DownloadAndInstallStatus.PermissionRequired, "Android has to allow installs", "Install")
        check(failed(InstallErrorReason.CONFLICT), "from somewhere else", "Back up")
        check(failed(InstallErrorReason.INCOMPATIBLE), "doesn't run on this TV", "Go back")
        check(failed(InstallErrorReason.INVALID), "is damaged", "Download again")
        check(failed(InstallErrorReason.BLOCKED), "blocked the install", "Try again")
        check(failed(InstallErrorReason.STORAGE), "needs more free space", "Free up space")
        assertFalse(page.isShown("secret"))
        downloads.hasFile = true
        check(DownloadAndInstallStatus.Cancelled, "ready to install", "Install")
        check(failed(InstallErrorReason.GENERIC), "Android couldn't install it", "Try again")
    }

    @Test
    fun without_an_update() {
        var release: AppUpdate.AppUpdates? = null
        val updates = testUpdates { release }
        show(updates)
        page.waitFor("Couldn't check")
        page.waitForFocus("Try again")
        release = release("34.0.0")
        page.ok()
        page.waitFor("Up to date")
        page.waitForFocus("Check again")
        release = release()
        page.ok()
        page.waitFor("34.0.0 to 34.1.0")
        assertOneButtonHasFocus()
    }

    @Test
    fun it_downloads_and_stops() {
        allow()
        show()
        page.waitForFocus("Download and install")
        page.ok()
        // At once, also when the work waits for a network
        page.waitFor("Downloading, 0%")
        page.waitForFocus("Stop")
        assertEquals(listOf("cancel $FILE_URL", "download $FILE_URL 34.1.0"), downloads.calls)
        page.ok()
        assertEquals("cancel $FILE_URL", downloads.calls.last())
        status(DownloadAndInstallStatus.Cancelled)
        page.waitForFocus("Download and install")
    }

    @Test
    fun what_is_downloaded_is_not_downloaded_again() {
        allow()
        downloads.hasFile = true
        show()
        page.waitForFocus("Install")
        page.ok()
        page.waitFor("Installing.")
        assertEquals("install $FILE_URL 34.1.0", downloads.calls.last())
    }

    @Test
    fun a_signature_of_somebody_else_leads_to_the_backup() {
        allow()
        show()
        page.waitForFocus("Download and install")
        status(DownloadAndInstallStatus.Error(InstallErrorReason.CONFLICT, ""))
        page.waitForFocus("Back up")
        page.ok()
        assertEquals(BackupKey, page.navigation.backStack.last())
    }

    @Test
    fun later_and_skip() {
        allow()
        val updates = testUpdates()
        show(updates)
        page.waitForFocus("Download and install")
        page.navigation.navigate(BackupKey)
        page.goTo("Remind me later")
        page.ok()
        compose.runUntil { runBlocking { updates.promptedUpdate.first() } == null }
        assertEquals(listOf(TvHome), page.navigation.backStack.toList())
        compose.press(Key.DirectionRight)
        page.waitForFocus("Skip this version")
        page.ok()
        compose.runUntil { runBlocking { DataStoreHandling().skippedUpdateVersion.get() } == "34.1.0" }
        page.waitForFocus("Don't skip this version")
    }

    // endregion

    // region What it needs first

    @Test
    fun asks_for_permission_first() {
        allow(false)
        show()
        page.waitForFocus("Allow installs")
        page.waitFor("Android doesn't allow installs")
        page.ok()
        assertEquals(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, shadowOf(compose.activity).nextStartedActivity.action)
        assertEquals(emptyList<String>(), downloads.calls)
        assertTrue(wanted.isWanted)

        leaveAndReturn { allow() }
        compose.runUntil { "download $FILE_URL 34.1.0" in downloads.calls }
        page.waitForFocus("Stop")
        assertFalse(wanted.isWanted)
    }

    // The process is new then, and only what was stored is left
    @Test
    fun it_goes_on_after_android_has_ended_the_app() {
        WantedUpdate(RuntimeEnvironment.getApplication()).isWanted = true
        allow()
        show()
        compose.runUntil { "download $FILE_URL 34.1.0" in downloads.calls }
        leaveAndReturn()
        page.waitFor("Downloading")
        assertEquals(1, downloads.calls.count { it.startsWith("download") })
    }

    @Test
    fun coming_back_without_allowing_it() {
        allow(false)
        show()
        page.waitForFocus("Allow installs")
        page.ok()
        leaveAndReturn()
        compose.runUntil { !wanted.isWanted }
        page.waitForFocus("Allow installs")
        // Allowed some other day, it doesn't start by itself
        leaveAndReturn { allow() }
        page.waitForFocus("Download and install")
        assertEquals(emptyList<String>(), downloads.calls)
    }

    @Test
    fun a_tv_without_that_page() {
        shadowOf(RuntimeEnvironment.getApplication()).checkActivities(true)
        allow(false)
        show()
        page.waitForFocus("Allow installs")
        page.ok()
        page.waitFor("Install unknown apps")
        page.waitForFocus("Close")
        page.ok()
        page.waitForFocus("Allow installs")
    }

    @Test
    fun not_enough_space() {
        allow()
        freeBytes = 100_000_000
        show()
        // Twice the file, because Android copies it
        page.waitFor("16 MB more space needed")
        page.waitForFocus("Free up space")
        page.ok()
        assertEquals(StorageKey, page.navigation.backStack.last())
        freeBytes = 200_000_000
        leaveAndReturn()
        page.waitForFocus("Download and install")
    }

    @Test
    fun it_does_not_go_on_without_space() {
        freeBytes = 1
        WantedUpdate(RuntimeEnvironment.getApplication()).isWanted = true
        allow()
        show()
        page.waitForFocus("Free up space")
        compose.runUntil { !wanted.isWanted }
        assertEquals(emptyList<String>(), downloads.calls)
    }

    // endregion

    // With letters of their real size, the buttons are in the lines that a TV has
    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun the_page_shows_what_is_new() {
        allow()
        show()
        page.waitFor("Browse replaces Recent")
        page.waitFor("Focus stays on its row")
        assertFalse(page.isShown("Windows can be tabs"))
        page.goTo("All release notes")
        page.ok()
        assertEquals(Screen.ReleaseNotesScreen, page.navigation.backStack.last())
    }
}
