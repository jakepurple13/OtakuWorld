package com.programmersbox.animeworldtv.link

import android.app.Application
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import com.programmersbox.anime.shared.cast.CastConnection
import com.programmersbox.anime.shared.cast.CastRemoteRoute
import com.programmersbox.anime.shared.cast.CastUiState
import com.programmersbox.anime.shared.link.LinkException
import com.programmersbox.anime.shared.link.LinkInvite
import com.programmersbox.anime.shared.link.LinkTvScreen
import com.programmersbox.anime.shared.link.LinkedTv
import com.programmersbox.anime.shared.link.LinkedTvs
import com.programmersbox.anime.shared.link.OpenTv
import com.programmersbox.anime.shared.link.PhoneContents
import com.programmersbox.anime.shared.link.SetupSender
import com.programmersbox.anime.shared.link.TvFinder
import com.programmersbox.anime.shared.link.TvLink
import com.programmersbox.anime.shared.link.TvPairing
import com.programmersbox.anime.shared.link.TvQrCode
import com.programmersbox.anime.shared.link.TvSummary
import com.programmersbox.anime.shared.link.newLinkSecret
import com.programmersbox.animeworldtv.player.TestPreferences
import com.programmersbox.animeworldtv.runUntil
import com.programmersbox.kmpuiviews.presentation.Screen
import com.programmersbox.kmpuiviews.presentation.navactions.Navigation3Actions
import com.programmersbox.kmpuiviews.utils.LocalNavActions
import com.programmersbox.kmpuiviews.utils.LocalNavHostPadding
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog
import java.io.File

/** The phone's page. It is tested here because this module has the libraries for it. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34], qualifiers = "w411dp-h891dp")
class LinkTvScreenTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val tvs = LinkedTvs(TestPreferences().let { store -> { store } })
    private val link = TvLink(tvs, object : TvFinder { override val open = flowOf(emptyList<OpenTv>()) }, scope, { "Pixel 9" })
    private val phone = object : PhoneContents {
        override suspend fun read() = error("unused")
        override suspend fun backup(file: File, keys: Set<String>) = error("unused")
    }
    private val sender = SetupSender(link, phone, File("build/tmp/link-tv-screen"), scope)
    private val pairingScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val answer = CompletableDeferred<Result<LinkedTv>>()
    private var tries = 0
    private val pairing = TvPairing(pairingScope) {
        tries++
        answer.await()
    }
    private val navigation = Navigation3Actions(Screen.RecentScreen)
    private val playback = FakeTargets(scope)
    private val restoration = StateRestorationTester(compose)
    private val invite = LinkInvite(
        address = "192.168.1.20",
        port = 40_000,
        code = "111111",
        tvName = "Living room",
        secret = newLinkSecret(),
        deviceId = newLinkSecret(),
    ).encode()

    @After
    fun tearDown() {
        scope.cancel()
        pairingScope.cancel()
    }

    private fun show() = restoration.setContent {
        CompositionLocalProvider(LocalNavActions provides navigation, LocalNavHostPadding provides PaddingValues(0.dp)) {
            MaterialTheme { LinkTvScreen(pairing, link, tvs, sender, playback.targets) }
        }
    }

    private fun waitFor(text: String) = compose.runUntil {
        compose.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty()
    }

    @Test
    fun without_a_tv_it_says_where_the_code_is() {
        show()
        waitFor("Watch on the big screen")
        compose.onNodeWithText("Scan the code on your TV").performClick()
        assertEquals(Screen.ScanQrCodeScreen, navigation.backStack.last())
    }

    @Test
    fun links_the_scanned_tv_once() {
        pairing.offer(invite)
        show()
        waitFor("Linking with Living room…")
        compose.onNodeWithText("Scan the code on your TV").assertIsNotEnabled()
        answer.complete(Result.success(LinkedTv("living-room", "Living room", "token", "secret")))
        waitFor("Linked with Living room")
        restoration.emulateSavedInstanceStateRestore()
        compose.waitForIdle()
        assertEquals(1, tries)
    }

    // The TV's first run waits for it
    @Test
    fun the_sheet_opens_by_itself_when_the_code_asks_for_it() {
        val tv = LinkedTv("living-room", "Living room", "token", "secret")
        runBlocking { tvs.add(tv) }
        pairing.offer(LinkInvite.decode(invite)!!.copy(forSetup = true).encode())
        show()
        waitFor("Linking with Living room…")
        compose.onNodeWithText("Set up Living room").assertDoesNotExist()
        answer.complete(Result.success(tv))
        waitFor("Set up Living room")

        // After a rotation it is still there, but once closed it stays closed
        restoration.emulateSavedInstanceStateRestore()
        waitFor("Set up Living room")
        // The sheet is a window of its own
        compose.runOnUiThread { ShadowDialog.getLatestDialog().onBackPressed() }
        compose.runUntil { compose.onAllNodes(hasText("Set up Living room")).fetchSemanticsNodes().isEmpty() }
        restoration.emulateSavedInstanceStateRestore()
        waitFor("Link another TV")
        compose.onNodeWithText("Set up Living room").assertDoesNotExist()
    }

    @Test
    fun any_other_code_only_links() {
        val tv = LinkedTv("living-room", "Living room", "token", "secret")
        runBlocking { tvs.add(tv) }
        pairing.offer(invite)
        show()
        answer.complete(Result.success(tv))
        waitFor("Linked with Living room")
        compose.onNodeWithText("Set up Living room").assertDoesNotExist()
    }

    // The process and the back stack live on when the app is swiped away, but not what the page saved
    @Test
    fun a_page_that_comes_back_does_not_use_the_code_again() {
        TvQrCode(pairing).open(invite, navigation)
        var isOpen by mutableStateOf(true)
        compose.setContent {
            CompositionLocalProvider(LocalNavActions provides navigation, LocalNavHostPadding provides PaddingValues(0.dp)) {
                MaterialTheme { if (isOpen) LinkTvScreen(pairing, link, tvs, sender, playback.targets) }
            }
        }
        answer.complete(Result.success(LinkedTv("living-room", "Living room", "token", "secret")))
        waitFor("Linked with Living room")
        isOpen = false
        compose.waitForIdle()
        isOpen = true
        waitFor("Scan the code on your TV")
        compose.onNodeWithText("Linked with Living room").assertDoesNotExist()
        assertEquals(1, tries)
    }

    @Test
    fun a_rotation_does_not_stop_linking() {
        fun setPage() = compose.runOnUiThread {
            compose.activity.setContent {
                CompositionLocalProvider(LocalNavActions provides navigation, LocalNavHostPadding provides PaddingValues(0.dp)) {
                    MaterialTheme { LinkTvScreen(pairing, link, tvs, sender, playback.targets) }
                }
            }
        }
        pairing.offer(invite)
        setPage()
        waitFor("Linking with Living room…")
        val before = compose.activity
        compose.activityRule.scenario.recreate()
        assertNotSame(before, compose.activity)
        setPage()
        waitFor("Linking with Living room…")
        answer.complete(Result.success(LinkedTv("living-room", "Living room", "token", "secret")))
        waitFor("Linked with Living room")
        assertEquals(1, tries)
    }

    @Test
    fun says_why_it_failed() {
        pairing.offer(invite)
        show()
        answer.complete(Result.failure(LinkException("The TV is busy. Try again in a moment.")))
        waitFor("The TV is busy. Try again in a moment.")
    }

    @Test
    fun linking_can_be_cancelled() {
        pairing.offer(invite)
        show()
        waitFor("Linking with")
        compose.onNodeWithText("Cancel").performClick()
        compose.onNodeWithText("Linking with Living room…").assertDoesNotExist()
    }

    @Test
    @Config(sdk = [37])
    fun says_what_to_do_when_android_does_not_ask() {
        show()
        val hint = "Android didn't allow it. Press again to open the settings."
        compose.onNodeWithText(hint).assertDoesNotExist()
        compose.onNodeWithText("Allow local network").performClick()
        compose.answer(isAllowed = false)
        compose.onNodeWithText(hint).assertIsDisplayed()
        compose.onNodeWithText("Allow local network").performClick()
        assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, shadowOf(compose.activity).nextStartedActivity.action)
    }

    @Test
    fun a_tv_can_be_removed() {
        runBlocking { tvs.add(LinkedTv("living-room", "Living room", "token", "secret")) }
        show()
        waitFor("Living room")
        compose.onNodeWithText("Not on this Wi-Fi, or the app isn't open").assertIsDisplayed()
        compose.onNodeWithText("Remove Living room").performScrollTo().performClick()
        assertEquals(1, runBlocking { tvs.tvs.first() }.size)
        compose.onNode(hasText("Remove") and hasAnyAncestor(isDialog())).performClick()
        waitFor("Watch on the big screen")
        assertEquals(emptyList<LinkedTv>(), runBlocking { tvs.tvs.first() })
    }

    @Test
    fun a_playing_tv_leads_to_the_remote() {
        runBlocking {
            tvs.add(LinkedTv("bedroom", "Bedroom", "token", "secret"))
            tvs.add(LinkedTv("living-room", "Living room", "token", "secret"))
        }
        playback.targets.chooseTv("bedroom")
        playback.tvState.value =
            CastUiState(CastConnection.Connected, "Bedroom", episodeName = "Episode 4", positionMs = 9, durationMs = 24, playing = true)
        show()
        waitFor("Playing Episode 4")
        // The one that plays comes first, though the other was linked last
        compose.onNodeWithText("Other TVs").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Living room").assertExists()
        compose.onNodeWithText("Open the remote").performScrollTo().performClick()
        assertEquals(CastRemoteRoute, navigation.backStack.last())

        playback.tvState.value = CastUiState(CastConnection.Disconnected)
        compose.runUntil { compose.onAllNodes(hasText("Open the remote")).fetchSemanticsNodes().isEmpty() }
    }

    @Test
    fun the_settings_say_what_the_tv_does() {
        compose.setContent { MaterialTheme { TvSummary(link, tvs, playback.targets) } }
        waitFor("Link a TV to set it up, play and type on it")
        runBlocking { tvs.add(LinkedTv("living-room", "Living room", "token", "secret")) }
        waitFor("Living room isn't open on this Wi-Fi")
        playback.targets.chooseTv("living-room")
        playback.tvState.value = CastUiState(CastConnection.Connected, "Living room", episodeName = "Episode 4", durationMs = 24, playing = true)
        waitFor("Playing Episode 4")
    }
}
