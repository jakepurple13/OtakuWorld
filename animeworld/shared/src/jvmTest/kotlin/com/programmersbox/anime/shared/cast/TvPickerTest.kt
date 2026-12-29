package com.programmersbox.anime.shared.cast

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import com.programmersbox.anime.shared.VideoScreen
import com.programmersbox.anime.shared.link.LinkMatch
import com.programmersbox.anime.shared.link.LinkMessage
import com.programmersbox.anime.shared.link.LinkPlayerState
import com.programmersbox.anime.shared.link.LinkRefusal
import com.programmersbox.anime.shared.link.LinkStatus
import com.programmersbox.anime.shared.link.LinkedTv
import com.programmersbox.anime.shared.link.LinkedTvs
import com.programmersbox.anime.shared.link.MatchConfirmed
import com.programmersbox.anime.shared.link.MatchRequest
import com.programmersbox.anime.shared.link.OpenTv
import com.programmersbox.anime.shared.link.PlayFailed
import com.programmersbox.anime.shared.link.PlayerState
import com.programmersbox.anime.shared.link.TestPreferences
import com.programmersbox.anime.shared.link.TvLink
import com.programmersbox.anime.shared.link.Welcome
import com.programmersbox.anime.shared.videoplayer.closePlayer
import com.programmersbox.kmpuiviews.presentation.Screen
import com.programmersbox.kmpuiviews.tabs.CoreTabKeyProvider
import com.programmersbox.kmpuiviews.tabs.MiniPlayerRegistry
import com.programmersbox.kmpuiviews.tabs.MiniPlayerSource
import com.programmersbox.kmpuiviews.tabs.TabKeys
import com.programmersbox.kmpuiviews.tabs.TabNavigation3Actions
import com.programmersbox.kmpuiviews.tabs.TabOpenMode
import com.programmersbox.kmpuiviews.tabs.TabPrefsSnapshot
import com.programmersbox.kmpuiviews.tabs.TabsController
import com.programmersbox.sharedcomponents.notifier.BannerKind
import com.programmersbox.sharedcomponents.notifier.DefaultInAppNotifier
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import java.io.IOException
import java.net.InetAddress
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val WAIT = 20_000L

/** The TVs are real servers on this computer. */
@OptIn(ExperimentalTestApi::class)
internal class TvPickerTest : TvLinkPlayerHarness() {

    private val mainScope = CoroutineScope(scope.coroutineContext + main)
    private val notifier = DefaultInAppNotifier(mainScope)
    private val addresses = MutableStateFlow(listOf(InetAddress.getByName("192.168.1.7")))
    private val desktop by lazy { DesktopTv(link, player, notifier, mainScope, addresses) }

    private val picked = CopyOnWriteArrayList<LinkedTv>()
    private var dismissals = 0

    /** The numbers that the TV showed, and what it was told after each: null when the computer has hung up. */
    private val numbers = Channel<String>(Channel.UNLIMITED)
    private val answers = Channel<LinkMessage?>(Channel.UNLIMITED)

    /** Completed when the user presses Link on the TV. */
    private val pressedLink = CompletableDeferred<Unit>()

    private fun openTvs(vararg open: OpenTv = arrayOf(tv.open)) {
        finder.tvs.value = open.toList()
    }

    private fun startTv() {
        tv.question = { channel, match ->
            numbers.send(match.number)
            val answer = channel.incoming.firstOrNull()
            answers.send(answer)
            if (answer == MatchConfirmed) {
                pressedLink.await()
                Welcome(tv.name, tv.token)
            } else null
        }
        tv.start()
        openTvs()
    }

    private fun ComposeUiTest.showPicker() = setContent {
        MaterialTheme { TvPicker(desktop, onPick = { picked += it }, onDismiss = { dismissals++ }) }
    }

    private fun ComposeUiTest.waitFor(text: String) = waitUntil("\"$text\"", WAIT) { isShown(text) }
    private fun ComposeUiTest.isShown(text: String) = onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()

    /** Until the number is there and can be answered. */
    private fun ComposeUiTest.openNumber(): String {
        waitFor("Living room")
        onNodeWithText("Living room").performClick()
        waitFor("It matches")
        mainClock.advanceTimeBy(1_100)
        return shownNumber()
    }

    private fun ComposeUiTest.shownNumber(): String {
        // The TV can have it a moment later than the computer
        waitUntil("the TV shows the number", WAIT) { !numbers.isEmpty }
        val number = numbers.tryReceive().getOrThrow()
        assertEquals(6, number.length)
        return number.take(3) + " " + number.drop(3)
    }

    private fun ComposeUiTest.waitForAnswer(): LinkMessage? {
        var answer = answers.tryReceive()
        waitUntil("the TV hears something", WAIT) {
            if (answer.isFailure) answer = answers.tryReceive()
            answer.isSuccess
        }
        return answer.getOrThrow()
    }

    // region Each state

    @Test
    fun searching() = runComposeUiTest {
        showPicker()
        onNodeWithText("Play on").assertExists()
        onNodeWithText("TVs with AnimeWorld open").assertExists()
        onNodeWithText("Searching…").assertExists()
    }

    @Test
    fun theListSaysWhichAreLinked() = runComposeUiTest {
        startTv()
        openTvs(tv.open, OpenTv("bedroom", "Bedroom", "127.0.0.1", 1))
        runBlocking { tvs.add(LinkedTv("bedroom", "Bedroom", "token", "secret")) }
        showPicker()
        waitFor("AnimeWorld TV")
        waitFor("AnimeWorld TV, not linked yet")
        onNodeWithText("Play on").assertExists()
        onNodeWithText("TVs with AnimeWorld open").assertExists()
        onNodeWithText("Searching…").assertDoesNotExist()
        onNodeWithText("Living room").performClick()
        waitFor("It matches")
        assertTrue(picked.isEmpty())
    }

    @Test
    fun aLinkedTvIsPicked() = runComposeUiTest {
        tv.start()
        openTvs()
        runBlocking { tvs.add(tv.linked) }
        showPicker()
        waitFor("AnimeWorld TV")
        onNodeWithText("Living room").performClick()
        waitForIdle()
        assertEquals(listOf(tv.linked), picked.toList())
    }

    @Test
    fun theNumber() = runComposeUiTest {
        startTv()
        showPicker()
        val number = openNumber()
        onNodeWithText("Link Living room").assertExists()
        onNodeWithText("Check that the TV shows this number.").assertExists()
        onNodeWithText(number).assertExists()
        onNodeWithText("It matches").assertIsEnabled()
        onNodeWithText("Cancel").assertExists()
    }

    @Test
    fun noTvAfterEightSeconds() = runComposeUiTest {
        tv.start()
        showPicker()
        mainClock.advanceTimeBy(7_500)
        onNodeWithText("Searching…").assertExists()
        mainClock.advanceTimeBy(1_000)
        onNodeWithText("No TV found").assertExists()
        onNodeWithText(
            "Open AnimeWorld on your TV. The computer and the TV must be on the same network. A VPN or a firewall can hide the TV.",
        ).assertExists()
        onNodeWithText("Still searching…").assertExists()
        // One that comes later
        openTvs()
        waitFor("Living room")
        onNodeWithText("No TV found").assertDoesNotExist()
    }

    @Test
    fun noLocalNetwork() = runComposeUiTest {
        addresses.value = emptyList()
        showPicker()
        waitFor("Connect this computer to the same network as your TV.")
        mainClock.advanceTimeBy(9_000)
        onNodeWithText("No TV found").assertDoesNotExist()
        addresses.value = listOf(InetAddress.getByName("192.168.1.7"))
        waitFor("Searching…")
        onNodeWithText("Connect this computer to the same network as your TV.").assertDoesNotExist()
    }

    @Test
    fun aFailureSaysWhyAndCanBeTriedAgain() = runComposeUiTest {
        startTv()
        tv.refusal = LinkRefusal.InUse
        showPicker()
        waitFor("Living room")
        onNodeWithText("Living room").performClick()
        waitFor("The TV is busy. Go to its home screen, then try again.")
        onNodeWithText("Link Living room").assertExists()
        tv.refusal = null
        onNodeWithText("Try again").performClick()
        waitFor("It matches")
        onNodeWithText(shownNumber()).assertExists()
    }

    @Test
    fun tryingAgainUsesTheNewestAddress() = runComposeUiTest {
        startTv()
        openTvs(tv.open.copy(port = 1))
        showPicker()
        waitFor("Living room")
        onNodeWithText("Living room").performClick()
        waitFor("Couldn't reach the TV. Are both on the same network?")
        openTvs()
        waitUntil("the new address", WAIT) { link.newTvs.value == listOf(tv.open) }
        waitForIdle()
        onNodeWithText("Try again").performClick()
        waitFor("It matches")
        assertEquals(1, tv.attempts.value)
    }

    @Test
    fun aTvThatForgotThisComputerIsLinkedAgain() = runComposeUiTest {
        startTv()
        val old = tv.linked.copy(secret = "an-old-secret")
        tv.refusal = LinkRefusal.NotPaired
        runBlocking { tvs.add(old) }
        link.setForeground(true)
        waitUntil("it refuses", WAIT) { link.status.value is LinkStatus.Refused }
        tv.refusal = null
        showPicker()
        waitFor("AnimeWorld TV, not linked yet")
        val number = openNumber()
        onNodeWithText(number).assertExists()
        onNodeWithText("It matches").performClick()
        pressedLink.complete(Unit)
        waitUntil("it is linked", WAIT) { picked.isNotEmpty() }
        assertNotEquals(old.secret, picked.single().secret)
        assertEquals(picked.toList(), runBlocking { tvs.tvs.first() })
    }

    @Test
    fun linkedTvsThatCanNotBeRead() = runComposeUiTest {
        startTv()
        var isBroken = true
        val store = TestPreferences()
        val link = TvLink(
            LinkedTvs({ if (isBroken) throw IOException("No key") else store }), finder, scope, { "Pixel 9" }, localAddress = { it },
        )
        val desktop = DesktopTv(link, player, notifier, mainScope, addresses)
        var isOpen by mutableStateOf(true)
        setContent { MaterialTheme { if (isOpen) TvPicker(desktop, { picked += it }, { isOpen = false }) } }
        waitFor("The linked TVs on this computer can't be read.")
        mainClock.advanceTimeBy(9_000)
        onNodeWithText("The linked TVs on this computer can't be read.").assertExists()
        listOf("No TV found", "Searching…", "Still searching…").forEach { onNodeWithText(it).assertDoesNotExist() }
        isOpen = false
        waitForIdle()
        isBroken = false
        isOpen = true
        waitFor("Living room")
    }

    @Test
    fun theSearchTimeCountsAnewWhenTheListIsEmpty() = runComposeUiTest {
        startTv()
        showPicker()
        waitFor("Living room")
        mainClock.advanceTimeBy(9_000)
        finder.tvs.value = emptyList()
        waitUntil("the list is empty", WAIT) { !isShown("Living room") }
        onNodeWithText("Searching…").assertExists()
        mainClock.advanceTimeBy(5_000)
        onNodeWithText("Searching…").assertExists()
        mainClock.advanceTimeBy(4_000)
        onNodeWithText("No TV found").assertExists()
    }

    @Test
    fun aTvThatHangsUpTakesTheNumberAway() = runComposeUiTest {
        startTv()
        tv.question = { _, match ->
            numbers.send(match.number)
            pressedLink.await()
            null
        }
        showPicker()
        val number = openNumber()
        pressedLink.complete(Unit)
        waitFor("The TV wasn't linked.")
        onNodeWithText(number).assertDoesNotExist()
        onNodeWithText("It matches").assertDoesNotExist()
    }

    @Test
    fun namesStayOnOneLine() = runComposeUiTest {
        val bad = "Z" + "\u0300\u0316\u0489".repeat(13)
        openTvs(OpenTv("long", "W".repeat(40), "127.0.0.1", 1), OpenTv("marks", bad, "127.0.0.1", 1), OpenTv("fine", "Fine", "127.0.0.1", 1))
        showPicker()
        waitFor("Fine")
        val height = onNode(hasText("Fine") and hasClickAction()).getUnclippedBoundsInRoot().height
        onNode(hasText(bad) and hasClickAction()).assertHeightIsEqualTo(height)
        onNode(hasText("W".repeat(40)) and hasClickAction()).assertHeightIsEqualTo(height).performClick()
        waitFor("Try again")
        // The title is as high as that of the list
        assertTrue(onNodeWithText("Link " + "W".repeat(40)).getUnclippedBoundsInRoot().height < 40.dp)
    }

    // endregion

    // region The answer

    @Test
    fun itMatchesThenWaitsForTheTv() = runComposeUiTest {
        startTv()
        showPicker()
        val number = openNumber()
        // The second click must not land on Cancel
        onNodeWithText("It matches").performMouseInput { doubleClick() }
        waitFor("Now press Link on the TV.")
        assertEquals(MatchConfirmed, waitForAnswer())
        onNodeWithText("It matches").assertDoesNotExist()
        onNodeWithText("Cancel").assertExists()
        onNodeWithText(number).assertExists()
        assertEquals(0, dismissals)
        assertTrue(picked.isEmpty())
        pressedLink.complete(Unit)
        waitUntil("it is linked", WAIT) { picked.isNotEmpty() }
        assertEquals("living-room", picked.single().deviceId)
        // The login that follows is another one
        assertEquals(1, tv.firsts.count { it is MatchRequest })
    }

    @Test
    fun theNumberHasToBeComparedFirst() = runComposeUiTest {
        startTv()
        showPicker()
        waitFor("Living room")
        // Held since before the number was there
        onNode(isRoot()).performKeyInput { keyDown(Key.Enter) }
        onNodeWithText("Living room").performClick()
        waitFor("It matches")
        onNodeWithText("It matches").assertIsNotEnabled()
        mainClock.advanceTimeBy(1_100)
        onNodeWithText("It matches").assertIsEnabled().assertIsNotFocused()
        onNode(isRoot()).performKeyInput {
            pressKey(Key.Tab)
            advanceEventTime(2_000)
            keyUp(Key.Enter)
        }
        onNodeWithText("It matches").assertIsFocused()
        waitForIdle()
        assertTrue(isShown("Check that the TV shows this number."))
        assertTrue(answers.isEmpty)
        // On purpose
        onNode(isRoot()).performKeyInput { pressKey(Key.Enter) }
        waitFor("Now press Link on the TV.")
        assertEquals(MatchConfirmed, waitForAnswer())
    }

    @Test
    fun aDoubleClickOnATvCancelsNothing() = runComposeUiTest {
        startTv()
        showPicker()
        waitFor("Living room")
        mainClock.autoAdvance = false
        onNodeWithText("Living room").performClick()
        mainClock.advanceTimeBy(200)
        onNodeWithText("Cancel").performClick()
        mainClock.advanceTimeBy(200)
        mainClock.autoAdvance = true
        assertEquals(0, dismissals)
        waitFor("It matches")
        assertTrue(answers.isEmpty)
    }

    @Test
    fun cancelHangsUp() = runComposeUiTest {
        startTv()
        var isOpen by mutableStateOf(true)
        setContent { MaterialTheme { if (isOpen) TvPicker(desktop, { picked += it }, { isOpen = false }) } }
        openNumber()
        onNodeWithText("Cancel").performClick()
        assertFalse(isOpen)
        assertNull(waitForAnswer())
        waitUntil("the search ends", WAIT) { finder.searches.value == 0 }
        assertTrue(picked.isEmpty())
    }

    @Test
    fun cancelHangsUpWhileTheTvIsAsked() = runComposeUiTest {
        startTv()
        val end = CompletableDeferred<LinkMessage?>()
        tv.question = { channel, match ->
            numbers.send(match.number)
            assertEquals(MatchConfirmed, channel.incoming.firstOrNull())
            answers.send(MatchConfirmed)
            end.complete(channel.incoming.firstOrNull())
            null
        }
        var isOpen by mutableStateOf(true)
        setContent { MaterialTheme { if (isOpen) TvPicker(desktop, { picked += it }, { isOpen = false }) } }
        openNumber()
        onNodeWithText("It matches").performClick()
        waitFor("Now press Link on the TV.")
        waitForAnswer()
        mainClock.advanceTimeBy(1_000)
        onNodeWithText("Cancel").performClick()
        waitUntil("the TV hears it", WAIT) { end.isCompleted }
        assertTrue(picked.isEmpty())
    }

    /** The TV takes one computer at a time. */
    @Test
    fun anotherTryWaitsUntilTheLastHasHungUp() = test {
        startTv()
        val isSlow = CompletableDeferred<Unit>()
        val compared = CompletableDeferred<Unit>()
        // It takes its time to hang up
        val first = scope.launch {
            desktop.match(tv.open) {
                compared.complete(Unit)
                try {
                    awaitCancellation()
                } finally {
                    withContext(NonCancellable) { isSlow.await() }
                }
            }
        }
        compared.await()
        first.cancel()
        // At once
        first.join()
        // Nor does one that didn't get that far
        scope.launch(start = CoroutineStart.UNDISPATCHED) { desktop.match(tv.open) { true } }.let {
            it.cancel()
            it.join()
        }
        pressedLink.complete(Unit)
        val again = scope.async(start = CoroutineStart.UNDISPATCHED) { desktop.match(tv.open) { true } }
        withContext(main) { }
        assertEquals(1, tv.attempts.value)
        isSlow.complete(Unit)
        assertEquals("living-room", again.await().getOrThrow().deviceId)
        assertEquals(2, tv.attempts.value)
    }

    @Test
    fun anotherWindowEndsThisTry() = test {
        startTv()
        val compared = CompletableDeferred<Unit>()
        val first = scope.async {
            desktop.match(tv.open) {
                compared.complete(Unit)
                awaitCancellation()
            }
        }
        compared.await()
        pressedLink.complete(Unit)
        assertTrue(desktop.match(tv.open) { true }.isSuccess)
        assertEquals("The TV wasn't linked.", first.await().exceptionOrNull()?.message)
    }

    // endregion

    // region The button

    private val asked = CopyOnWriteArrayList<String?>()
    private val opens = CopyOnWriteArrayList<Boolean>()
    private val keysOutside = CopyOnWriteArrayList<Key>()

    private var isListOpen by mutableStateOf(false)

    private fun ComposeUiTest.showButton() {
        setContent {
            MaterialTheme {
                Box(Modifier.fillMaxSize().onPreviewKeyEvent { if (it.type == KeyEventType.KeyDown) keysOutside += it.key; false }.focusable()) {
                    Box(Modifier.align(Alignment.TopEnd)) {
                        CastButton(
                            desktop,
                            onPlay = { asked.add(it) },
                            onOpenChange = { isListOpen = it; opens += it },
                            isOpen = isListOpen,
                        )
                    }
                }
            }
        }
    }

    private fun ComposeUiTest.press() = onNodeWithContentDescription("Play on TV").performClick()

    @Test
    fun nothingIsSearchedBeforeThePress() = runComposeUiTest {
        startTv()
        showButton()
        mainClock.advanceTimeBy(5_000)
        assertEquals(0, finder.started.get())
        press()
        waitFor("Living room")
        assertEquals(1, finder.started.get())
        assertEquals(listOf(true), opens.toList())
    }

    @Test
    fun closingTheListHangsUp() = runComposeUiTest {
        startTv()
        showButton()
        press()
        openNumber()
        onNodeWithText("It matches").performKeyInput {
            pressKey(Key.K)
            pressKey(Key.Escape)
        }
        assertNull(waitForAnswer())
        waitUntil("the search ends", WAIT) { finder.searches.value == 0 }
        onNodeWithText("Play on").assertDoesNotExist()
        assertEquals(listOf(true, false), opens.toList())
        assertTrue(asked.isEmpty())
        // They are for the panel
        assertTrue(keysOutside.isEmpty())
    }

    @Test
    fun linkingPlaysTheEpisode() = runComposeUiTest {
        startTv()
        showButton()
        press()
        openNumber()
        onNodeWithText("It matches").performClick()
        pressedLink.complete(Unit)
        waitUntil("it plays", WAIT) { asked.isNotEmpty() }
        assertEquals(listOf<String?>("living-room"), asked.toList())
        assertEquals(listOf(true, false), opens.toList())
        onNodeWithText("Now press Link on the TV.").assertDoesNotExist()
    }

    /** Until the panel fades out. The clock stands still from then on. */
    private fun ComposeUiTest.startClosing(text: String, close: ComposeUiTest.() -> Unit) {
        mainClock.autoAdvance = false
        close()
        mainClock.advanceTimeBy(50)
        assertEquals(false, opens.last())
        onNodeWithText(text).assertExists()
    }

    @Test
    fun fadingOutEndsTheTryAndTheSearch() = runComposeUiTest {
        startTv()
        showButton()
        press()
        openNumber()
        startClosing("Link Living room") { onNodeWithText("Cancel").performClick() }
        assertNull(waitForAnswer())
        waitUntil("the search ends", WAIT) { finder.searches.value == 0 }
        onNodeWithText("Link Living room").assertExists()
        // The next one starts with the list
        isListOpen = true
        mainClock.autoAdvance = true
        waitFor("AnimeWorld TV, not linked yet")
        mainClock.advanceTimeBy(1_000)
        onNodeWithText("Link Living room").assertDoesNotExist()
        assertEquals(1, tv.attempts.value)
    }

    @Test
    fun fadingOutPlaysNothing() = runComposeUiTest {
        startTv()
        showButton()
        press()
        openNumber()
        onNodeWithText("It matches").performClick()
        waitFor("Now press Link on the TV.")
        waitForAnswer()
        mainClock.advanceTimeBy(1_000)
        startClosing("Link Living room") { onNodeWithText("Cancel").performClick() }
        pressedLink.complete(Unit)
        waitUntil("the search ends", WAIT) { finder.searches.value == 0 }
        mainClock.autoAdvance = true
        waitForIdle()
        assertTrue(asked.isEmpty())
    }

    @Test
    fun aClickWhileFadingOutPlaysNothing() = runComposeUiTest {
        tv.start()
        openTvs()
        runBlocking { tvs.add(tv.linked) }
        showButton()
        press()
        waitFor("AnimeWorld TV")
        startClosing("Living room") { press() }
        // Before the next frame, because the panel is almost gone
        onNodeWithText("Living room").performSemanticsAction(SemanticsActions.OnClick)
        mainClock.autoAdvance = true
        waitForIdle()
        assertTrue(asked.isEmpty())
        assertEquals(listOf(true, false), opens.toList())
    }

    @Test
    fun aConnectedTvPlaysWithoutTheList() = runComposeUiTest {
        tv.start()
        openTvs()
        runBlocking { tvs.add(tv.linked) }
        link.setForeground(true)
        showButton()
        waitUntil("it is connected", WAIT) { link.status.value is LinkStatus.Connected }
        press()
        waitUntil("it plays", WAIT) { asked.isNotEmpty() }
        assertEquals(listOf<String?>(null), asked.toList())
        assertTrue(opens.isEmpty())
        onNodeWithText("Play on").assertDoesNotExist()
    }

    // endregion

    // region The player

    @Test
    fun thePlayerClosesOnlyWhenTheTvHasIt() = test {
        tv.start()
        tvs.add(tv.linked)
        openTvs()
        withContext(main) { desktop.windowFocus("window", true) }
        link.status.first { it is LinkStatus.Connected }
        val phone = tv.phones.first { it.isNotEmpty() }.single()
        val seen = CopyOnWriteArrayList<String>()
        fun takeOver() = scope.async(start = CoroutineStart.UNDISPATCHED) {
            desktop.takeOver(null, pause = { seen += "paused" }, close = { seen += "closed" }) {
                seen += "asked"
                stream
            }
        }

        val failed = takeOver()
        phone.send(PlayFailed("The TV can't open this link", received().id))
        assertFalse(failed.await())
        assertEquals(listOf("paused", "asked"), seen.toList())
        assertTrue(notifier.banners.first { banners -> banners.any { it.kind == BannerKind.Error } }.isNotEmpty())

        seen.clear()
        val result = takeOver()
        val sent = received()
        // The player's tab can be in the background by then
        result.cancel()
        assertEquals(listOf("paused", "asked"), seen.toList())
        phone.send(PlayerState(LinkPlayerState(playing = true, requestId = sent.id)))
        while (seen.size < 3) yield()
        assertEquals(listOf("paused", "asked", "closed"), seen.toList())
    }

    @Test
    fun aSecondCastDoesNotPauseThePlayer() = test {
        val isPrepared = CompletableDeferred<Unit>()
        val asked = CompletableDeferred<Unit>()
        val first = scope.async {
            desktop.takeOver("living-room", pause = {}, close = {}) {
                asked.complete(Unit)
                isPrepared.await()
                throw IOException("Gone")
            }
        }
        asked.await()
        // The user has started the player again meanwhile
        var pauses = 0
        assertFalse(desktop.takeOver("living-room", pause = { pauses++ }, close = {}) { stream })
        assertEquals(0, pauses)
        isPrepared.complete(Unit)
        assertFalse(first.await())
    }

    private val tabs = TabsController(
        homeNav = TabNavigation3Actions(Screen.RecentScreen),
        keys = TabKeys(listOf(CoreTabKeyProvider)),
        prefs = TabPrefsSnapshot(clickOpensNewTab = false),
    )
    private val home = tabs.windows.single().tabs.single()
    private val miniPlayers = MiniPlayerRegistry(tabs, mainScope)
    private var releases = 0
    private val screen = VideoScreen("https://hoshi.example/1.m3u8", "Episode 1", false, "")

    private object PlayingSource : MiniPlayerSource {
        override val frame = MutableStateFlow<ImageBitmap?>(null)
        override val title = "Episode 1"
        override val playing = MutableStateFlow(true)
        override fun pause() = Unit
        override fun resume() = Unit
        override fun stop() = Unit
    }

    @Test
    fun theOnlyPageOfATabClosesTheTab() {
        val tab = tabs.open(screen, TabOpenMode.Foreground, home.id)
        tabs.closePlayer(tab, screen, miniPlayers) { releases++ }
        assertEquals(listOf(home), tabs.windows.single().tabs.toList())
        // And again, when it is gone
        tabs.closePlayer(tab, screen, miniPlayers) { releases++ }
        assertEquals(Screen.RecentScreen, home.current)
        assertEquals(0, releases)
    }

    @Test
    fun anEarlierPageOfTheTabComesBack() {
        val tab = tabs.open(Screen.HistoryScreen, TabOpenMode.Foreground, home.id)
        val state = tabs.windows.single().tabs.single { it.id == tab }
        state.nav.navigate(screen)
        tabs.closePlayer(tab, screen, miniPlayers) { releases++ }
        assertEquals(Screen.HistoryScreen, state.current)
        assertEquals(2, tabs.windows.single().tabs.size)
        // The user went on while the TV opened the episode
        state.nav.navigate(screen)
        state.nav.navigate(Screen.FavoriteScreen)
        tabs.closePlayer(tab, screen, miniPlayers) { releases++ }
        assertEquals(Screen.FavoriteScreen, state.current)
        assertEquals(0, releases)
    }

    /** Its ViewModels are only cleared once it is shown again. */
    @Test
    fun aTabThatIsNotShownReleasesItsPlayerAtOnce() {
        val tab = tabs.open(Screen.HistoryScreen, TabOpenMode.Foreground, home.id)
        val state = tabs.windows.single().tabs.single { it.id == tab }
        state.nav.navigate(screen)
        miniPlayers.register(tab, PlayingSource)
        tabs.activate(home.id)
        assertEquals(tab, miniPlayers.showing.value)
        tabs.closePlayer(tab, screen, miniPlayers) { releases++ }
        assertEquals(Screen.HistoryScreen, state.current)
        assertEquals(1, releases)
        // Its mini player would be empty
        assertNull(miniPlayers.showing.value)
        assertNull(miniPlayers.sourceOf(tab))
        // Nothing of it is closed if the user went on
        state.nav.navigate(screen)
        state.nav.navigate(Screen.FavoriteScreen)
        tabs.closePlayer(tab, screen, miniPlayers) { releases++ }
        assertEquals(1, releases)
    }

    // endregion
}
