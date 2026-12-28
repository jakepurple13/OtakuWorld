package com.programmersbox.animeworldtv.link

import android.app.Application
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.programmersbox.anime.shared.link.ContinueRow
import com.programmersbox.anime.shared.link.LinkExtension
import com.programmersbox.anime.shared.link.LinkStatus
import com.programmersbox.anime.shared.link.LinkSync
import com.programmersbox.anime.shared.link.LinkTvScreen
import com.programmersbox.anime.shared.link.LinkedTvs
import com.programmersbox.anime.shared.link.OpenTv
import com.programmersbox.anime.shared.link.PhoneContents
import com.programmersbox.anime.shared.link.SetupContents
import com.programmersbox.anime.shared.link.SetupEnd
import com.programmersbox.anime.shared.link.SetupPassword
import com.programmersbox.anime.shared.link.SetupKind
import com.programmersbox.anime.shared.link.SetupOffer
import com.programmersbox.anime.shared.link.SetupPart
import com.programmersbox.anime.shared.link.SetupProgress
import com.programmersbox.anime.shared.link.SetupSender
import com.programmersbox.anime.shared.link.SetupStart
import com.programmersbox.anime.shared.link.SetupStatus
import com.programmersbox.anime.shared.link.SetupStep
import com.programmersbox.anime.shared.link.TvFinder
import com.programmersbox.anime.shared.link.TvLink
import com.programmersbox.anime.shared.link.TvPairing
import com.programmersbox.anime.shared.link.setupKeys
import com.programmersbox.animeworldtv.player.TestPreferences
import com.programmersbox.animeworldtv.runUntil
import com.programmersbox.kmpuiviews.presentation.Screen
import com.programmersbox.kmpuiviews.presentation.navactions.Navigation3Actions
import com.programmersbox.kmpuiviews.utils.LocalNavActions
import com.programmersbox.kmpuiviews.utils.LocalNavHostPadding
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import kotlin.time.Duration.Companion.seconds

/** The phone's sheet, with a real connection to a TV. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34], qualifiers = "w411dp-h891dp")
class SetupSheetTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @get:Rule
    val temporary = TemporaryFolder()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val server = LinkServer(LinkedPhones(TestPreferences().let { store -> { store } }), "Living room")
    private val tvs = LinkedTvs(TestPreferences().let { store -> { store } })
    private val link = TvLink(tvs, object : TvFinder { override val open = flowOf(emptyList<OpenTv>()) }, scope, { "Pixel 9" }, localAddress = { it })
    private val received = Channel<FromPhone>(Channel.UNLIMITED)
    private var contents = SetupContents(
        extensions = listOf(LinkExtension("a", "A"), LinkExtension("b", "B")),
        repos = listOf("https://repo.example"),
        continueWatching = listOf(ContinueRow("show", "source", "Hidden title", "", "show/1", "Episode 1", 1, 2, 3)),
        favorites = 12,
        lists = 1,
        notes = 0,
        episodes = 340,
        account = LinkSync("https://project.example", "key", 1, 2, 3, 4, "me@example.com", password = ""),
    )
    private val phone = object : PhoneContents {
        override suspend fun read() = contents
        override suspend fun backup(file: File, keys: Set<String>) = file.writeText("backup")
    }
    private val sender by lazy { SetupSender(link, phone, File(temporary.root, "setup"), scope) }
    private val pairing = TvPairing(scope) { error("unused") }
    private val playback = FakeTargets(scope)
    private val restoration = StateRestorationTester(compose)

    @Before
    fun setUp() = runBlocking {
        server.start("127.0.0.1")
        scope.launch(start = CoroutineStart.UNDISPATCHED) { server.messages.collect(received::send) }
        link.setForeground(true)
        link.pair(server.invite()!!).getOrThrow()
        link.status.first { it is LinkStatus.Connected }
        Unit
    }

    @After
    fun tearDown() {
        // Its last work is to delete files, which the rule does too
        runBlocking { scope.coroutineContext.job.cancelAndJoin() }
        server.stop()
    }

    private fun show() = restoration.setContent { Page() }

    @Composable
    private fun Page() {
        CompositionLocalProvider(
            LocalNavActions provides Navigation3Actions(Screen.RecentScreen),
            LocalNavHostPadding provides PaddingValues(0.dp),
        ) {
            MaterialTheme { LinkTvScreen(pairing, link, tvs, sender, playback.targets) }
        }
    }

    private fun isThere(text: String) = compose.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty()
    private fun waitFor(text: String) = compose.runUntil { isThere(text) }

    private fun openSheet() {
        waitFor("Set up this TV")
        compose.onNodeWithText("Set up this TV").performClick()
        waitFor("12 favorites")
    }

    private fun switch(name: String) = compose.onNode(isToggleable() and hasText(name))
    private fun send() = compose.onNodeWithText("Send")

    private fun offer(): Pair<String, SetupOffer> = runBlocking {
        withTimeout(30.seconds) { received.receive() }.let { it.phoneId to (it.message as SetupStart).offer }
    }

    private fun say(to: Pair<String, SetupOffer>, status: SetupStatus, detail: String? = null, isOver: Boolean = false) = runBlocking {
        server.send(SetupProgress(listOf(SetupStep(SetupKind.Backup, status, detail)), isOver, to.second.id), to.first)
    }

    @Test
    fun everything_is_on_with_its_counts() {
        show()
        openSheet()
        listOf("Extensions and repos", "Favorites, lists and notes", "Watch history and positions", "Your sync account")
            .forEach { switch(it).assertIsOn() }
        listOf("2 extensions, 1 repo", "12 favorites, 1 list, 0 notes", "340 episodes watched, 1 to continue", "me@example.com")
            .forEach { compose.onNode(hasText(it, substring = true)).assertExists(it) }
        assertEquals(false, isThere("Hidden title"))
    }

    @Test
    fun no_password_no_sync() {
        show()
        openSheet()
        send().assertIsNotEnabled()
        compose.onNode(hasSetTextAction()).performScrollTo().performTextInput("hidden-password")
        send().assertIsEnabled()
        // It is a password for the keyboard and the screen reader too
        val field = compose.onNode(hasSetTextAction()).fetchSemanticsNode().config
        assertEquals(Unit, field.getOrNull(SemanticsProperties.Password))
        assertEquals("•".repeat(15), field.getOrNull(SemanticsProperties.EditableText)?.text)
        send().performScrollTo().performClick()
        assertEquals("hidden-password", offer().second.sync?.password)
    }

    // Android writes that to the storage
    @Test
    fun the_password_is_not_saved_with_the_page() {
        compose.setContent { Page() }
        openSheet()
        switch("Extensions and repos").performScrollTo().performClick()
        compose.onNode(hasSetTextAction()).performScrollTo().performTextInput("hidden-password")
        compose.waitForIdle()
        val saved = Bundle()
        compose.runOnUiThread { InstrumentationRegistry.getInstrumentation().callActivityOnSaveInstanceState(compose.activity, saved) }
        // What the user has chosen is there
        assertTrue("Extensions" in "$saved")
        assertFalse("hidden-password" in "$saved")
    }

    @Test
    fun without_the_account_no_password_is_needed() {
        show()
        openSheet()
        switch("Your sync account").performScrollTo().performClick()
        compose.onNode(hasSetTextAction()).assertDoesNotExist()
        switch("Extensions and repos").performScrollTo().performClick()
        send().performScrollTo().assertIsEnabled().performClick()
        val offer = offer().second
        assertNull(offer.sync)
        assertEquals(setupKeys(setOf(SetupPart.Library, SetupPart.History)), offer.backupKeys)
        assertEquals(emptyList<LinkExtension>(), offer.extensions)
    }

    @Test
    fun signed_out() {
        contents = contents.copy(account = null)
        show()
        openSheet()
        compose.onNodeWithText("Your sync account").assertDoesNotExist()
        send().assertIsEnabled()
        listOf("Extensions and repos", "Favorites, lists and notes", "Watch history and positions")
            .forEach { switch(it).performScrollTo().performClick() }
        send().assertIsNotEnabled()
    }

    @Test
    fun it_goes_on_while_the_sheet_is_closed() {
        contents = contents.copy(account = null)
        show()
        openSheet()
        send().performScrollTo().performClick()
        val offer = offer()
        waitFor("Getting everything ready")
        compose.onNodeWithText("Close").performScrollTo().performClick()
        compose.runUntil { !isThere("Getting everything ready") }
        say(offer, SetupStatus.Running)
        runBlocking { withTimeout(30.seconds) { while (received.receive().message !is SetupEnd) Unit } }

        waitFor("Set up this TV")
        compose.onNodeWithText("Set up this TV").performClick()
        waitFor("The TV has everything")
        // As after a rotation
        restoration.emulateSavedInstanceStateRestore()
        waitFor("The TV has everything")
        say(offer, SetupStatus.Failed, "Couldn't restore: Notes", isOver = true)
        waitFor("Couldn't restore: Notes")
        compose.onNodeWithText("Try again").performScrollTo().performClick()
        waitFor("12 favorites")
        assertNull(sender.state.value)
    }

    @Test
    fun a_wrong_password_can_be_typed_again() {
        show()
        openSheet()
        compose.onNode(hasSetTextAction()).performScrollTo().performTextInput("wrong")
        send().performScrollTo().performClick()
        val offer = offer()
        fun say(status: SetupStatus, detail: String? = null, isOver: Boolean = false) = runBlocking {
            server.send(SetupProgress(listOf(SetupStep(SetupKind.Sync, status, detail)), isOver, offer.second.id), offer.first)
        }
        say(SetupStatus.Waiting)
        runBlocking { withTimeout(30.seconds) { while (received.receive().message !is SetupEnd) Unit } }
        say(SetupStatus.NeedsYou, "Wrong email or password")
        waitFor("Wrong email or password")
        val again = compose.onNodeWithText("Sign in")
        again.performScrollTo().assertIsNotEnabled()
        compose.onNode(hasSetTextAction()).performScrollTo().performTextInput("hidden-password")
        val field = compose.onNode(hasSetTextAction()).fetchSemanticsNode().config
        assertEquals("•".repeat(15), field.getOrNull(SemanticsProperties.EditableText)?.text)
        again.performScrollTo().performClick()
        val answer = runBlocking { withTimeout(30.seconds) { received.receive() }.message }
        assertEquals(SetupPassword("hidden-password", offer.second.id), answer)

        // Wrong too
        compose.runUntil { !isThere("Password of your sync account") }
        say(SetupStatus.NeedsYou, "Wrong email or password")
        waitFor("Password of your sync account")
        assertEquals("", compose.onNode(hasSetTextAction()).fetchSemanticsNode().config.getOrNull(SemanticsProperties.EditableText)?.text)
        say(SetupStatus.Done, isOver = true)
        compose.runUntil { sender.state.value?.isUnderWay == false }
        compose.onNode(hasSetTextAction()).assertDoesNotExist()
    }

    @Test
    fun only_a_connected_tv_can_be_set_up() {
        show()
        waitFor("Set up this TV")
        link.setForeground(false)
        compose.runUntil { !isThere("Set up this TV") }
    }
}
