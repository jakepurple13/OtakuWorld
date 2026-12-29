package com.programmersbox.anime.shared.link

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.height
import com.programmersbox.anime.shared.cast.CastConnection
import com.programmersbox.anime.shared.cast.DesktopTv
import com.programmersbox.anime.shared.cast.TvLinkPlayerHarness
import com.programmersbox.kmpuiviews.utils.LocalNavHostPadding
import com.programmersbox.sharedcomponents.notifier.BannerKind
import com.programmersbox.sharedcomponents.notifier.DefaultInAppNotifier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import java.io.IOException
import java.net.InetAddress
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

private const val WAIT = 20_000L
private const val CLOSED = "Not on this network, or the app isn't open"

/** The TVs are real servers on this computer. */
@OptIn(ExperimentalTestApi::class)
internal class DesktopTvScreenTest : TvLinkPlayerHarness() {

    private val mainScope = CoroutineScope(scope.coroutineContext + main)
    private val notifier = DefaultInAppNotifier(mainScope)
    private val addresses = MutableStateFlow(listOf(InetAddress.getByName("192.168.1.7")))
    private val desktop by lazy { DesktopTv(link, player, notifier, mainScope, addresses) }

    private var isOpen by mutableStateOf(true)

    private fun ComposeUiTest.showPage(linkedTvs: LinkedTvs = tvs) = setContent {
        CompositionLocalProvider(LocalNavHostPadding provides PaddingValues()) {
            MaterialTheme { if (isOpen) DesktopTvScreen(desktop, linkedTvs, notifier) }
        }
    }

    private fun ComposeUiTest.count(text: String) = onAllNodesWithText(text).fetchSemanticsNodes().size
    private fun ComposeUiTest.waitFor(text: String) = waitUntil("\"$text\"", WAIT) { count(text) > 0 }
    private fun ComposeUiTest.waitUntilGone(text: String) = waitUntil("no \"$text\"", WAIT) { count(text) == 0 }

    @Test
    fun theListSaysOpenOrNot() = runComposeUiTest {
        listOf(tv, bedroom).forEach(TestTv::start)
        runBlocking {
            tvs.add(LinkedTv("attic", "Attic", "token", "secret"))
            tvs.add(bedroom.linked)
            tvs.add(tv.linked)
        }
        showPage()
        waitFor("Living room")
        onNodeWithText("Play and type on a TV with this computer.").assertExists()
        assertEquals(3, count(CLOSED))
        finder.tvs.value = listOf(tv.open, bedroom.open)
        link.setForeground(true)
        waitFor("Open and connected")
        waitFor("Open on this network")
        assertEquals(1, count(CLOSED))
        finder.tvs.value = listOf(tv.open)
        waitUntil("the bedroom's is closed", WAIT) { count(CLOSED) == 2 }
    }

    @Test
    fun withoutATv() = runComposeUiTest {
        showPage()
        waitFor("No TV is linked yet.")
        link.setForeground(true)
        onNodeWithText("Link a TV").assertExists()
        waitForIdle()
        assertEquals(0, finder.started.get())
    }

    @Test
    fun removeAsksFirst() = runComposeUiTest {
        runBlocking {
            tvs.add(bedroom.also { it.start() }.linked)
            tvs.add(tv.start().linked)
        }
        showPage()
        waitFor("Living room")
        fun linked() = runBlocking { tvs.tvs.first() }.map { it.name }
        onNodeWithContentDescription("Remove Living room").performClick()
        onNodeWithText("Remove Living room?").assertExists()
        onNodeWithText(
            "This computer can't use the TV until you link it again. The TV goes on listing this computer until you remove it there too.",
        ).assertExists()
        onNodeWithText("Cancel").performClick()
        waitUntilGone("Remove Living room?")
        assertEquals(listOf("Living room", "Bedroom"), linked())

        onNodeWithContentDescription("Remove Living room").performClick()
        onNodeWithText("Remove").performClick()
        waitUntilGone("Living room")
        assertEquals(listOf("Bedroom"), linked())
        onNodeWithText("Bedroom").assertExists()
    }

    /** The living room's TV plays for this computer, and the bedroom's is linked too. */
    private fun ComposeUiTest.showPageWhileItPlays(): LinkChannel {
        runBlocking {
            tvs.add(LinkedTv("bedroom", "Bedroom", "token", "secret"))
            tvs.add(tv.start().linked)
        }
        finder.tvs.value = listOf(tv.open)
        desktop
        link.setForeground(true)
        showPage()
        waitFor("Open and connected")
        val playing = scope.async { desktop.play(null, stream) }
        val phone = runBlocking {
            val sent = received()
            tv.phones.value.single().also { it.send(PlayerState(LinkPlayerState(playing = true, durationMs = 1_400_000, requestId = sent.id))) }
        }
        assertTrue(runBlocking { playing.await() })
        return phone
    }

    private fun ComposeUiTest.remove(name: String) {
        onNodeWithContentDescription("Remove $name").performClick()
        onNodeWithText("Remove").performClick()
        waitUntilGone(name)
    }

    @Test
    fun aTvThatPlaysIsStoppedFirst() = runComposeUiTest {
        val phone = showPageWhileItPlays()
        // Not for another one
        remove("Bedroom")
        assertTrue(desktop.isInUse.value)
        runBlocking { link.send(SetupEnd) }
        assertEquals(SetupEnd, runBlocking { receive() })

        val answer = scope.async {
            receive().also { phone.send(PlayerState(null)) }
        }
        remove("Living room")
        waitUntil("the TV gets something", WAIT) { answer.isCompleted }
        assertEquals(Control(LinkAction.Stop), runBlocking { answer.await() })
        waitUntil("no remote", WAIT) { desktop.state.value.connection == CastConnection.Disconnected }
    }

    @Test
    fun aTvThatPlaysAndCanNotBeReachedIsRemovedToo() = runComposeUiTest {
        val phone = showPageWhileItPlays()
        finder.tvs.value = emptyList()
        runBlocking { phone.close() }
        waitUntil("it is lost", WAIT) { desktop.state.value.isLost }
        remove("Living room")
        waitUntil("no remote", WAIT) { desktop.state.value.connection == CastConnection.Disconnected }
        assertFalse(desktop.isInUse.value)
        assertTrue(notifier.banners.value.none { it.kind == BannerKind.Error && "removed" in it.title })
    }

    @Test
    fun theSearchEndsWithThePage() = runComposeUiTest {
        runBlocking {
            tvs.add(LinkedTv("bedroom", "Bedroom", "token", "secret"))
            tvs.add(tv.start().linked)
        }
        finder.tvs.value = listOf(tv.open)
        link.setForeground(true)
        showPage()
        waitFor("Open and connected")
        waitUntil("a search", WAIT) { finder.searches.value == 1 }
        isOpen = false
        waitUntil("no search", WAIT) { finder.searches.value == 0 }
        assertTrue(link.status.value is LinkStatus.Connected)
    }

    @Test
    fun aTvThatCanNotBeRemovedSaysSo() = runComposeUiTest {
        val store = TestPreferences()
        val linkedTvs = LinkedTvs({ store })
        runBlocking { linkedTvs.add(tv.start().linked) }
        showPage(linkedTvs)
        waitFor("Living room")
        store.isFull = true
        onNodeWithContentDescription("Remove Living room").performClick()
        onNodeWithText("Remove").performClick()
        waitUntil("the banner", WAIT) { notifier.banners.value.isNotEmpty() }
        assertEquals("Living room couldn't be removed", notifier.banners.value.single().title)
    }

    @Test
    fun linkAnotherTvOpensTheList() = runComposeUiTest {
        tv.start()
        bedroom.start()
        runBlocking { tvs.add(tv.linked) }
        finder.tvs.value = listOf(tv.open)
        link.setForeground(true)
        showPage()
        waitFor("Open and connected")
        // Nothing to look for
        waitUntil("no search", WAIT) { finder.searches.value == 0 }
        onNodeWithText("Link another TV").performClick()
        waitFor("AnimeWorld TV")
        waitUntil("a search", WAIT) { finder.searches.value == 1 }
        // One that is linked is only shown
        onNodeWithText("AnimeWorld TV").performClick()
        waitUntilGone("TVs with AnimeWorld open")
        waitUntil("no search", WAIT) { finder.searches.value == 0 }

        finder.tvs.value = listOf(tv.open, bedroom.open)
        onNodeWithText("Link another TV").performClick()
        waitFor("AnimeWorld TV, not linked yet")
        onNodeWithText("Bedroom").performClick()
        waitFor("It matches")
        mainClock.advanceTimeBy(1_100)
        onNodeWithText("It matches").performClick()
        waitUntilGone("Now press Link on the TV.")
        waitFor("Bedroom")
        waitUntilGone("TVs with AnimeWorld open")
        assertEquals(setOf("Living room", "Bedroom"), runBlocking { tvs.tvs.first() }.map { it.name }.toSet())
        // Nothing plays
        assertEquals(CastConnection.Disconnected, desktop.state.value.connection)
        assertTrue(tv.received.isEmpty && bedroom.received.isEmpty)
    }

    @Test
    fun aTvThatForgotThisComputerIsLinkedAgain() = runComposeUiTest {
        tv.start()
        val old = tv.linked.copy(secret = "an-old-secret")
        tv.refusal = LinkRefusal.NotPaired
        runBlocking { tvs.add(old) }
        finder.tvs.value = listOf(tv.open)
        link.setForeground(true)
        showPage()
        waitFor("This TV doesn't know this computer anymore. Link it again.")
        tv.refusal = null
        onNodeWithText("Link another TV").performClick()
        waitFor("AnimeWorld TV, not linked yet")
        onNodeWithText("AnimeWorld TV, not linked yet").performClick()
        waitFor("It matches")
        mainClock.advanceTimeBy(1_100)
        onNodeWithText("It matches").performClick()
        waitFor("Open and connected")
        assertNotEquals(old.secret, runBlocking { tvs.tvs.first() }.single().secret)
    }

    @Test
    fun linkedTvsThatCanNotBeRead() = runComposeUiTest {
        showPage(LinkedTvs({ throw IOException("No key") }))
        waitFor("The linked TVs on this computer can't be read.")
        assertEquals(0, count("Link a TV") + count("Link another TV") + count("No TV is linked yet."))
    }

    @Test
    fun namesStayOnOneLine() = runComposeUiTest {
        val bad = "Z" + "\u0300\u0316\u0489".repeat(13)
        runBlocking { listOf("Fine", bad, "W".repeat(40)).forEachIndexed { id, name -> tvs.add(LinkedTv("$id", name, "token", "secret")) } }
        showPage()
        waitFor("Fine")
        val height = onNodeWithText("Fine").getUnclippedBoundsInRoot().height
        assertEquals(height, onNodeWithText(bad).getUnclippedBoundsInRoot().height)
        assertEquals(height, onNodeWithText("W".repeat(40)).getUnclippedBoundsInRoot().height)
        assertFalse(onAllNodesWithContentDescription("Remove Fine").fetchSemanticsNodes().isEmpty())
    }
}
