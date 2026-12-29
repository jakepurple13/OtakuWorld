package com.programmersbox.anime.shared.link

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.runtime.saveable.SaveableStateRegistry
import androidx.compose.runtime.setValue
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.Clipboard
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performKeyPress
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.test.withKeyDown
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import com.programmersbox.anime.shared.cast.DesktopTv
import com.programmersbox.anime.shared.cast.TvLinkPlayerHarness
import com.programmersbox.sharedcomponents.notifier.DefaultInAppNotifier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

private const val WAIT = 20_000L
private const val TITLE = "Type on Living room"

/** The TV is a real server on this computer. */
@OptIn(ExperimentalTestApi::class)
internal class TypeOnTvPanelTest : TvLinkPlayerHarness() {

    private val ui = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val notifier = DefaultInAppNotifier(ui)
    private val desktop by lazy { DesktopTv(link, player, notifier, ui) }
    private var isWatching by mutableStateOf(false)
    private val typeOnTv by lazy { TypeOnTv(link, notifier, ui, onComputer = true) { isWatching } }

    /** The app's windows. The first one has the focus until another one gets it. */
    private val windows = mutableStateListOf("first")

    /** The keys that got through to the app behind the panel. */
    private val shortcuts = mutableListOf<Key>()

    @AfterTest
    fun stop() = ui.cancel()

    private fun ComposeUiTest.showWindows() {
        setContent {
            MaterialTheme {
                Column(Modifier.fillMaxSize().onPreviewKeyEvent { shortcuts += it.key; false }) {
                    windows.forEach { window ->
                        key(window) { TypeOnTvPanel(typeOnTv) { desktop.isLastFocused(window) } }
                    }
                }
            }
        }
        runOnIdle {
            desktop.follow(typeOnTv)
            desktop.windowFocus("first", true)
        }
        tv.start()
        runBlocking { tvs.add(tv.linked) }
        finder.tvs.value = listOf(tv.open)
        waitForTv()
    }

    private fun ComposeUiTest.waitForTv() =
        waitUntil("the TV", WAIT) { link.status.value is LinkStatus.Connected && tv.phones.value.size == 1 }

    private fun field(id: Int = 1, text: String = "", isPassword: Boolean = false, isSingleLine: Boolean = true, label: String = "Repo link") =
        TypingField(id, label, text, isPassword, isSingleLine)

    private fun say(field: TypingField?, seen: Int = 0) = runBlocking { tv.phones.value.last().send(Typing(field, seen)) }

    /** Returns once this computer has heard what was said before. */
    private fun ComposeUiTest.settle() {
        var heard = false
        // From right now: the main thread can be busy, and what is said before that is lost
        val listening = ui.launch(start = CoroutineStart.UNDISPATCHED) { link.messages.collect { if (it == SetupEnd) heard = true } }
        waitForIdle()
        runBlocking { tv.phones.value.last().send(SetupEnd) }
        waitUntil("it was heard", WAIT) { heard }
        listening.cancel()
        waitForIdle()
    }

    private val banners get() = notifier.banners.value

    private fun ComposeUiTest.pressType() {
        waitUntil("the banner", WAIT) { banners.isNotEmpty() }
        runOnIdle { notifier.performAction(banners.single().id) }
        waitUntil("the panel", WAIT) { isShown(TITLE) }
    }

    private fun ComposeUiTest.isShown(text: String) = onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
    private fun ComposeUiTest.waitUntilClosed() = waitUntil("no panel", WAIT) { !isShown(TITLE) }
    private fun ComposeUiTest.input() = onNode(hasSetTextAction())
    private fun ComposeUiTest.shown() = input().fetchSemanticsNode().config.getOrNull(SemanticsProperties.EditableText)?.text

    private fun ComposeUiTest.awaitText(): TypeText {
        var text: LinkMessage? = null
        waitUntil("the TV gets something", WAIT) { text = text ?: tv.received.tryReceive().getOrNull(); text != null }
        return text as TypeText
    }

    @Test
    fun typingArrivesOnTheTv() = runComposeUiTest {
        showWindows()
        say(field(text = "https://"))
        waitUntil("the banner", WAIT) { banners.isNotEmpty() }
        assertEquals("Living room is waiting for text", banners.single().title)
        assertEquals("Type", banners.single().action)
        // Its card would cut the title off after the name of the TV
        assertTrue(banners.single().fullText)
        assertFalse(isShown(TITLE))
        pressType()
        assertTrue(isShown("Repo link"))
        input().assertIsFocused()
        assertEquals("https://", shown())

        input().performTextInput("repo.example")
        assertEquals(TypeText(1, "https://repo.example", done = false, change = 1), awaitText())
        onNodeWithText("Done").performClick()
        assertEquals(TypeText(1, "https://repo.example", done = true, change = 2), awaitText())
        // The TV may have something to say about it, so it stays until the TV closes its field
        assertTrue(isShown(TITLE))
        say(null)
        waitUntilClosed()
        assertNull(typeOnTv.sheet.value)
    }

    @Test
    fun aPasswordIsHidden() = runComposeUiTest {
        val registry = SaveableStateRegistry(null) { true }
        val password = "hidden-password"
        setContent {
            CompositionLocalProvider(LocalSaveableStateRegistry provides registry) {
                MaterialTheme { TypeOnTvPanel(typeOnTv) { true } }
            }
        }
        tv.start()
        runBlocking { tvs.add(tv.linked) }
        finder.tvs.value = listOf(tv.open)
        link.setForeground(true)
        waitForTv()
        say(field(isPassword = true))
        pressType()
        input().performTextInput(password)
        assertEquals(password, awaitText().text)
        assertEquals("•".repeat(password.length), shown())
        val node = input().fetchSemanticsNode()
        assertNotNull(node.config.getOrNull(SemanticsProperties.Password))

        fun SemanticsNode.all(): List<SemanticsNode> = listOf(this) + children.flatMap { it.all() }
        val spoken = onAllNodes(isRoot(), useUnmergedTree = true).fetchSemanticsNodes().flatMap { it.all() }.map { "${it.config}" }
        assertTrue(spoken.any { "•••" in it })
        assertFalse(spoken.any { password in it }, "$spoken")
        assertFalse(password in "${runOnIdle { registry.performSave() }}")
        assertFalse(password in "${typeOnTv.sheet.value} ${banners}")
    }

    @Test
    @OptIn(InternalComposeUiApi::class)
    fun enterMeansDone() = runComposeUiTest {
        showWindows()
        listOf(false, true).forEachIndexed { id, isPassword ->
            say(field(id, isPassword = isPassword))
            pressType()
            input().performTextInput("Rainy days")
            assertFalse(awaitText().done)
            // One that is held acts once
            input().performKeyPress(KeyEvent(Key.Enter, KeyEventType.KeyDown))
            // The TV has the password already
            assertEquals(TypeText(id, "Rainy days".takeUnless { isPassword }, done = true, change = 2), awaitText())
            repeat(3) { input().performKeyPress(KeyEvent(Key.Enter, KeyEventType.KeyDown)) }
            input().performKeyPress(KeyEvent(Key.Enter, KeyEventType.KeyUp))
            input().performTextInput("!")
            assertEquals(TypeText(id, "Rainy days!", done = false, change = 3), awaitText())
            assertTrue(isShown(TITLE))
        }
        // With more lines it starts a new one
        say(field(7, text = "a", isSingleLine = false))
        waitUntilClosed()
        pressType()
        input().performKeyInput { pressKey(Key.Enter) }
        val message = awaitText()
        assertFalse(message.done)
        assertTrue('\n' in message.text!!)
    }

    @Test
    fun noBannerOverAVideo() = runComposeUiTest {
        isWatching = true
        showWindows()
        say(field())
        settle()
        assertEquals(emptyList(), banners)
        isWatching = false
        waitUntil("the banner", WAIT) { banners.isNotEmpty() }
        isWatching = true
        waitUntil("no banner", WAIT) { banners.isEmpty() }
        // Nobody has answered it
        isWatching = false
        waitUntil("the banner", WAIT) { banners.isNotEmpty() }
        runOnIdle { notifier.dismissAll() }
        isWatching = true
        settle()
        isWatching = false
        settle()
        assertEquals(emptyList(), banners)
    }

    @Test
    fun aBannerThatWasDismissedStaysAway() = runComposeUiTest {
        showWindows()
        say(field())
        waitUntil("the banner", WAIT) { banners.isNotEmpty() }
        runOnIdle { notifier.dismissAll() }
        say(field(text = "a"))
        settle()
        assertEquals(emptyList(), banners)
    }

    @Test
    fun theBannerIsInOneWindow() = runComposeUiTest {
        windows += "second"
        showWindows()
        say(field())
        waitUntil("the banner", WAIT) { banners.isNotEmpty() }
        assertEquals(1, banners.size)
        // Its window is the last one that had the focus, also if another app has it now
        runOnIdle {
            desktop.windowFocus("first", false)
            desktop.windowFocus("second", true)
            desktop.windowFocus("second", false)
        }
        pressType()
        assertEquals(1, onAllNodesWithText(TITLE).fetchSemanticsNodes().size)
        // It stays there
        runOnIdle { desktop.windowFocus("first", true) }
        waitForIdle()
        assertEquals(1, onAllNodesWithText(TITLE).fetchSemanticsNodes().size)
        windows -= "first"
        waitForIdle()
        assertTrue(isShown(TITLE))
        // Nobody could close it anymore
        windows -= "second"
        waitForIdle()
        assertNull(typeOnTv.sheet.value)
    }

    @Test
    fun typeOpensNothingWithoutAWindow() = runComposeUiTest {
        windows += "second"
        showWindows()
        say(field())
        waitUntil("the banner", WAIT) { banners.isNotEmpty() }
        runOnIdle { desktop.windowGone("first") }
        windows -= "first"
        runOnIdle { notifier.performAction(banners.single().id) }
        waitUntil("it is closed", WAIT) { typeOnTv.sheet.value == null }
        settle()
        assertFalse(isShown(TITLE))

        runOnIdle { desktop.windowFocus("second", true) }
        say(field(id = 2))
        pressType()
        // Another one that goes away changes nothing
        runOnIdle { desktop.windowGone("third") }
        waitForIdle()
        assertTrue(isShown(TITLE))
    }

    /** Without the panel: a popup has the clipboard of the computer, which belongs to the user. */
    @Test
    fun aPasswordIsNotCopied() = runComposeUiTest {
        var copied = 0
        val clipboard = object : Clipboard {
            override suspend fun getClipEntry(): ClipEntry? = null
            override suspend fun setClipEntry(clipEntry: ClipEntry?) {
                copied++
            }

            @Suppress("OVERRIDE_DEPRECATION")
            override val nativeClipboard: Any = Any()
        }
        val connection = LinkStatus.Connected(LinkedTv("tv", "Living room", "token", "secret"))
        var shown by mutableStateOf(TvTextField(connection, field(text = "Rainy")))
        var used: Clipboard? = null
        setContent {
            CompositionLocalProvider(LocalClipboard provides clipboard) {
                MaterialTheme { key(shown) { TvInput(shown, Modifier) { used = LocalClipboard.current } } }
            }
        }
        fun copyAndCut() {
            waitForIdle()
            // Otherwise the keys would change the one of the computer
            assertSame(clipboard, used)
            input().requestFocus()
            // The one of this computer's system, and the other one
            listOf(Key.CtrlLeft, Key.MetaLeft).forEach { modifier ->
                listOf(Key.C, Key.X).forEach { key ->
                    input().performKeyInput { withKeyDown(modifier) { pressKey(Key.A) } }
                    input().performKeyInput { withKeyDown(modifier) { pressKey(key) } }
                    waitForIdle()
                }
            }
        }
        // So that the test would notice
        copyAndCut()
        assertEquals(2, copied)
        assertEquals("", shown.text.text.toString())

        used = null
        shown = TvTextField(connection, field(id = 2, isPassword = true))
        waitForIdle()
        input().performTextInput("hidden")
        copyAndCut()
        assertEquals(2, copied)
        assertEquals("hidden", shown.text.text.toString())
    }

    @Test
    fun textForOneFieldNeverLandsInAnother() = runComposeUiTest {
        showWindows()
        say(field(isPassword = true))
        pressType()
        input().performTextInput("hidden")
        assertEquals("hidden", awaitText().text)
        say(field(id = 2, label = "Search"))
        waitUntilClosed()
        assertNull(typeOnTv.sheet.value)
        pressType()
        assertTrue(isShown("Search"))
        assertEquals("", shown())
        input().performTextInput("Rainy")
        assertEquals(TypeText(2, "Rainy", done = false, change = 1), awaitText())
    }

    @Test
    fun losingTheConnectionEndsTyping() = runComposeUiTest {
        showWindows()
        say(field())
        pressType()
        input().performTextInput("Rainy")
        awaitText()
        link.setForeground(false)
        waitUntilClosed()
        waitUntil("the TV has noticed", WAIT) { tv.phones.value.isEmpty() }
        link.setForeground(true)
        waitForTv()
        say(field(text = "Rainy"))
        // Whatever the user types here by now is not for the TV
        waitUntil("the banner", WAIT) { banners.isNotEmpty() }
        assertFalse(isShown(TITLE))
        pressType()
        assertEquals("Rainy", shown())
    }

    @Test
    fun escClosesOnlyThePanel() = runComposeUiTest {
        showWindows()
        say(field())
        pressType()
        shortcuts.clear()
        val field = assertNotNull(typeOnTv.sheet.value)
        input().performKeyInput {
            pressKey(Key.T)
            pressKey(Key.F5)
        }
        onNodeWithText("Done").assertExists()
        mainClock.autoAdvance = false
        input().performKeyInput { pressKey(Key.Escape) }
        mainClock.advanceTimeByFrame()
        // While it fades out, it types nothing anymore
        assertNull(typeOnTv.sheet.value)
        onNodeWithText("Done").performClick()
        mainClock.autoAdvance = true
        waitUntilClosed()
        settle()
        assertEquals(emptyList(), shortcuts)
        // Nothing waits to be sent, and the first thing that the TV gets is what was sent after all of that
        assertNull(runOnIdle { field.nextMessage() })
        val last = TypeText(99, "last", done = false, change = 1)
        val connection = link.status.value as LinkStatus.Connected
        ui.launch { link.send(last, connection) }
        assertEquals(last, awaitText())
        // It was the user, so there is no banner again
        assertEquals(emptyList(), banners)
    }

    @Test
    fun theLabelStaysOnOneLine() = runComposeUiTest {
        showWindows()
        say(field(label = "Repo link"))
        pressType()
        val height = input().getUnclippedBoundsInRoot().height
        val bad = "W".repeat(300) + "\n" + "Z\u0300\u0316\u0489".repeat(30)
        say(field(id = 2, label = bad))
        waitUntilClosed()
        pressType()
        assertEquals(height, input().getUnclippedBoundsInRoot().height)
        assertTrue(onNodeWithText(TITLE).getUnclippedBoundsInRoot().height < 40.dp)
    }
}
