package com.programmersbox.anime.shared.cast

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.programmersbox.anime.shared.link.Control
import com.programmersbox.anime.shared.link.LinkAction
import com.programmersbox.anime.shared.link.LinkPlayerState
import com.programmersbox.anime.shared.link.PlayerState
import com.programmersbox.sharedcomponents.notifier.DefaultInAppNotifier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private const val CHIP = "Remote for Living room TV"
private const val WAIT = 20_000L

@OptIn(ExperimentalTestApi::class)
internal class TvChipTest : TvLinkPlayerHarness() {

    private val fake = FakeRemotePlayer()
    private val isInUse = MutableStateFlow(true)

    /** Counts how often something is composed that depends on it. */
    private class Window(widthDp: Int) : WindowInfo {
        override val isWindowFocused = true
        var reads = 0
        var size by mutableStateOf(IntSize(widthDp, 700))
        override val containerSize: IntSize get() = size.also { reads++ }
    }

    @Composable
    private fun InWindow(window: Window, content: @Composable () -> Unit) =
        MaterialTheme { CompositionLocalProvider(LocalWindowInfo provides window, content = content) }

    private fun ComposeUiTest.isShown(description: String) = onAllNodesWithContentDescription(description).fetchSemanticsNodes().isNotEmpty()

    // region Over a real link

    private val mainScope = CoroutineScope(scope.coroutineContext + main)
    private val desktop by lazy { DesktopTv(link, player, DefaultInAppNotifier(mainScope), mainScope) }

    @Test
    fun noChipWithoutATv() = runComposeUiTest {
        setContent { InWindow(Window(1_000)) { TvChip(desktop) } }
        fun chips() = onAllNodesWithContentDescription("Remote for Living room").fetchSemanticsNodes().size
        waitForIdle()
        assertEquals(0, chips())
        assertEquals(0, finder.searches.value)
        // Linked and connected, and it plays something of its own
        val phone = runBlocking {
            connect().also {
                it.send(PlayerState(LinkPlayerState(showTitle = "Lantern Road", playing = true, durationMs = 9)))
                player.until { state -> state.playing }
            }
        }
        waitForIdle()
        assertEquals(0, chips())
        runBlocking {
            phone.send(PlayerState(LinkPlayerState(playing = true, durationMs = 1_440_000, requestId = cast(stream).id)))
        }
        waitUntil("the chip", WAIT) { chips() == 1 }
        // Also when the TV can't be reached
        tv.stop()
        waitUntil("it is lost", WAIT) { desktop.state.value.isLost }
        waitForIdle()
        assertEquals(1, chips())
        onNodeWithContentDescription("Remote for Living room").performClick()
        onNodeWithText("Disconnected from TV").assertExists()
        runBlocking { withContext(main) { desktop.player.stop() } }
        waitUntil("it is gone", WAIT) { chips() == 0 }
        onNodeWithText("Stop").assertDoesNotExist()
    }

    @Test
    fun stopIsForTheTv() = runComposeUiTest {
        setContent { InWindow(Window(1_000)) { TvChip(desktop) } }
        runBlocking {
            val phone = connect()
            phone.send(PlayerState(LinkPlayerState(playing = true, durationMs = 1_440_000, requestId = cast(stream).id)))
            player.until { it.durationMs > 0 }
        }
        waitUntil("the chip", WAIT) { isShown("Remote for Living room") }
        onNodeWithContentDescription("Remote for Living room").performClick()
        onNodeWithText("Stop").performClick()
        runBlocking { assertEquals(Control(LinkAction.Stop), receive()) }
        waitUntil("it is gone", WAIT) { !isShown("Remote for Living room") }
    }

    // endregion

    @Test
    fun aNarrowWindowShowsOnlyTheRing() = runComposeUiTest {
        val window = Window(720)
        setContent { InWindow(window) { TvChip(fake, isInUse) } }
        onNodeWithText("Living room TV").assertExists()
        onNodeWithContentDescription(CHIP).assertHeightIsEqualTo(32.dp)
        window.size = IntSize(719, 700)
        waitForIdle()
        onNodeWithText("Living room TV").assertDoesNotExist()
        onNodeWithContentDescription(CHIP).assertHeightIsEqualTo(32.dp)
        onNodeWithContentDescription(CHIP).performClick()
        onNodeWithText("Episode 1").assertExists()
    }

    @Test
    fun saysWhatItIs() = runComposeUiTest {
        setContent { InWindow(Window(700)) { TvChip(fake, isInUse) } }
        fun config() = onNodeWithContentDescription(CHIP).fetchSemanticsNode().config
        assertEquals(Role.Button, config()[SemanticsProperties.Role])
        assertFalse(SemanticsProperties.StateDescription in config())
        fake.state.update { it.copy(isLost = true) }
        waitForIdle()
        assertEquals("Disconnected from TV", config()[SemanticsProperties.StateDescription])
    }

    @Test
    fun aClickOpensAndCloses() = runComposeUiTest {
        setContent { InWindow(Window(1_000)) { Row { TvChip(fake, isInUse) } } }
        onNodeWithText("Episode 1").assertDoesNotExist()
        onNodeWithContentDescription(CHIP).performClick()
        onNodeWithText("Episode 1").assertExists()
        onNodeWithContentDescription(CHIP).performClick()
        waitForIdle()
        onNodeWithText("Episode 1").assertDoesNotExist()
    }

    @Test
    fun theRingMovesWithoutRedrawingTheToolbar() = runComposeUiTest {
        val window = Window(1_000)
        setContent { InWindow(window) { TvChip(fake, isInUse) } }
        waitForIdle()
        val before = onNodeWithContentDescription(CHIP).captureToImage().toPixelMap().buffer
        val reads = window.reads
        assertTrue(reads > 0)
        repeat(5) { step ->
            fake.state.update { it.copy(positionMs = 200_000L * (step + 1)) }
            waitForIdle()
        }
        assertEquals(reads, window.reads)
        assertFalse(before.contentEquals(onNodeWithContentDescription(CHIP).captureToImage().toPixelMap().buffer))
    }

    @Test
    fun everyWindowShowsTheSame() = runComposeUiTest {
        setContent {
            InWindow(Window(1_000)) {
                Column {
                    Row(Modifier.testTag("first")) { TvChip(fake, isInUse) }
                    Row(Modifier.testTag("second")) { TvChip(fake, isInUse) }
                }
            }
        }
        assertEquals(2, onAllNodesWithContentDescription(CHIP).fetchSemanticsNodes().size)
        // Only where it was clicked
        onAllNodesWithContentDescription(CHIP).onLast().performClick()
        onNodeWithText("Episode 1").assertExists()
        isInUse.value = false
        fake.state.value = CastUiState(CastConnection.Disconnected)
        waitForIdle()
        assertFalse(isShown(CHIP))
        onNodeWithText("Episode 1").assertDoesNotExist()
        // The next episode doesn't open it again
        isInUse.value = true
        fake.state.value = FakeRemotePlayer.onTv
        waitForIdle()
        assertEquals(2, onAllNodesWithContentDescription(CHIP).fetchSemanticsNodes().size)
        onNodeWithText("Episode 1").assertDoesNotExist()
    }

    @Test
    fun spaceInATextFieldTypesASpace() = runComposeUiTest {
        var text by mutableStateOf("")
        var spaces = 0
        setContent {
            InWindow(Window(1_000)) {
                Column {
                    TvChip(fake, isInUse)
                    OutlinedTextField(
                        text, { text = it },
                        // What doesn't get to this was taken by somebody else
                        Modifier.testTag("field").onKeyEvent {
                            if (it.key == Key.Spacebar && it.type == KeyEventType.KeyDown) spaces++
                            false
                        },
                    )
                }
            }
        }
        val field = onNodeWithTag("field")
        fun typeSpace() {
            field.performClick()
            field.performKeyInput { pressKey(Key.Spacebar) }
            field.performTextInput(" ")
        }
        typeSpace()
        assertEquals(" " to 1, text to spaces)
        assertTrue(fake.told.isEmpty())
        onNodeWithContentDescription(CHIP).performClick()
        waitForIdle()
        onAllNodes(isRoot()).onLast().performKeyInput { pressKey(Key.Spacebar) }
        assertEquals(listOf("toggle"), fake.told.toList())
        assertEquals(" " to 1, text to spaces)
        onAllNodes(isRoot()).onLast().performKeyInput { pressKey(Key.Escape) }
        waitForIdle()
        onNodeWithText("Episode 1").assertDoesNotExist()
        typeSpace()
        assertEquals("  " to 2, text to spaces)
        assertEquals(listOf("toggle"), fake.told.toList())
    }
}
