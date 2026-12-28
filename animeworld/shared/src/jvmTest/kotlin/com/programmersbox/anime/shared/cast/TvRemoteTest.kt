package com.programmersbox.anime.shared.cast

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.test.withKeyDown
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import kotlinx.coroutines.flow.update
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
internal class TvRemoteTest {

    private val player = FakeRemotePlayer()
    private var dismissals = 0

    private fun ComposeUiTest.showRemote() {
        setContent {
            MaterialTheme { Column { TvRemote(player.state.collectAsState(), player, onDismiss = { dismissals++ }) } }
        }
        waitForIdle()
    }

    private fun ComposeUiTest.position() = onNodeWithContentDescription("Position").fetchSemanticsNode()
        .config[SemanticsProperties.ProgressBarRangeInfo].current

    private fun ComposeUiTest.press(key: Key) = onRoot().performKeyInput { pressKey(key) }

    /** What the player was told since the last time. */
    private fun told() = player.told.toList().also { player.told.clear() }

    @Test
    fun saysWhatPlaysWhere() = runComposeUiTest {
        showRemote()
        onNodeWithText("Episode 1").assertExists()
        onNodeWithText("Frieren, on Living room TV").assertExists()
        onNodeWithText("1:00").assertExists()
        onNodeWithText("24:00").assertExists()
        player.state.update { it.copy(positionMs = 61_000) }
        onNodeWithText("1:01").assertExists()
        // The TV can keep the names to itself
        player.state.update { it.copy(showTitle = "Frieren", episodeName = null) }
        onNodeWithText("Frieren").assertExists()
        onNodeWithText("On Living room TV").assertExists()
    }

    @Test
    fun theRemoteDoesWhatItsButtonsSay() = runComposeUiTest {
        showRemote()
        fun click(description: String) = onNodeWithContentDescription(description).performClick()
        click("Back 10 seconds")
        click("Pause")
        click("Forward 10 seconds")
        player.state.update { it.copy(playing = false) }
        waitForIdle()
        click("Play")
        onNodeWithText("Stop").performClick()
        assertEquals(listOf("by -10000", "toggle", "by 10000", "toggle", "stop"), told())
    }

    @Test
    fun subtitlesAreChosenFromAMenu() = runComposeUiTest {
        showRemote()
        onNodeWithContentDescription("Subtitles").performClick()
        onNodeWithText("English").performClick()
        waitForIdle()
        onNodeWithText("English").assertDoesNotExist()
        onNodeWithContentDescription("Subtitles").performClick()
        onNodeWithText("Off").performClick()
        waitForIdle()
        assertEquals(listOf("track 0", "track null"), told())
    }

    @Test
    fun oneSubtitleIsTurnedOnAndOff() = runComposeUiTest {
        player.state.update { it.copy(tracks = listOf(FakeRemotePlayer.german)) }
        showRemote()
        onNodeWithContentDescription("Subtitles").performClick()
        player.state.update { it.copy(activeTrackId = null) }
        waitForIdle()
        onNodeWithContentDescription("Subtitles").performClick()
        assertEquals(listOf("track null", "track 3"), told())
        player.state.update { it.copy(tracks = emptyList()) }
        onNodeWithContentDescription("Subtitles").assertIsNotEnabled()
    }

    @Test
    fun noVolumeIfTheTvDoesNotAllowIt() = runComposeUiTest {
        showRemote()
        onNodeWithContentDescription("Volume").performTouchInput { down(center); moveBy(Offset(60f, 0f)); up() }
        assertTrue("volume" in told())
        player.state.update { it.copy(canSetVolume = false) }
        onNodeWithContentDescription("Volume").assertDoesNotExist()
    }

    @Test
    fun draggingTheTimelineSeeksOnce() = runComposeUiTest {
        showRemote()
        val timeline = onNodeWithContentDescription("Position")
        timeline.performTouchInput {
            // The ends of the track are inside the slider
            down(Offset(20f, centerY))
            repeat(5) { moveBy(Offset(width / 10f, 0f)) }
        }
        waitForIdle()
        val dragged = position()
        assertTrue(abs(dragged - 720_000) < 60_000, "it is at $dragged")
        // The TV goes on meanwhile
        player.state.update { it.copy(positionMs = 62_000) }
        waitForIdle()
        assertEquals(dragged, position())
        assertTrue(told().isEmpty())
        timeline.performTouchInput { up() }
        waitForIdle()
        assertEquals(listOf("to ${dragged.toLong()}"), told())
        assertEquals(dragged, position(), 1f)
        // And follows the TV again
        player.state.update { it.copy(positionMs = 900_000) }
        waitForIdle()
        assertEquals(900_000f, position())
    }

    @Test
    fun theKeys() = runComposeUiTest {
        showRemote()
        press(Key.Spacebar)
        press(Key.DirectionLeft)
        press(Key.DirectionRight)
        assertEquals(listOf("toggle", "by -10000", "by 10000"), told())
        // Shortcuts of the app
        onRoot().performKeyInput { withKeyDown(Key.MetaLeft) { pressKey(Key.DirectionLeft) } }
        assertTrue(told().isEmpty())
        press(Key.Escape)
        assertEquals(1, dismissals)
    }

    @Test
    fun aFocusedButtonDoesNotActOnSpace() = runComposeUiTest {
        showRemote()
        // A click also gives it the focus
        onNodeWithContentDescription("Pause").performMouseInput { click() }
        assertEquals(listOf("toggle"), told())
        press(Key.Spacebar)
        assertEquals(listOf("toggle"), told())
        onNodeWithText("Stop").requestFocus()
        press(Key.Spacebar)
        assertEquals(listOf("toggle"), told())
        press(Key.Enter)
        assertEquals(listOf("stop"), told())
    }

    @Test
    fun aKeyThatIsHeldActsOnce() = runComposeUiTest {
        showRemote()
        onNodeWithContentDescription("Pause").requestFocus()
        onRoot().performKeyInput {
            keyDown(Key.Spacebar)
            advanceEventTime(2_000)
            keyUp(Key.Spacebar)
            keyDown(Key.DirectionRight)
            advanceEventTime(2_000)
            keyUp(Key.DirectionRight)
        }
        assertEquals(listOf("toggle", "by 10000"), told())
    }

    @Test
    fun arrowsOnTheSliders() = runComposeUiTest {
        showRemote()
        onNodeWithContentDescription("Position").requestFocus()
        press(Key.DirectionRight)
        assertEquals(listOf("by 10000"), told())
        // There they change the volume
        onNodeWithContentDescription("Volume").requestFocus()
        press(Key.DirectionRight)
        assertEquals(listOf("volume"), told())
    }

    @Test
    fun aLostConnectionSaysSo() = runComposeUiTest {
        showRemote()
        onNodeWithContentDescription("Pause").requestFocus()
        player.state.update { it.copy(isLost = true, playing = false) }
        waitForIdle()
        onNodeWithText("Disconnected from TV").assertExists()
        onNodeWithText("It connects again by itself. Stop ends it on this computer only.").assertExists()
        listOf("Play", "Back 10 seconds", "Forward 10 seconds", "Position", "Volume", "Subtitles").forEach {
            onNodeWithContentDescription(it).assertIsNotEnabled()
        }
        onNodeWithText("Stop").assertIsEnabled()
        // Although the button with the focus can't have it anymore
        press(Key.Escape)
        assertEquals(1, dismissals)
        onNodeWithText("Stop").performClick()
        assertEquals(listOf("stop"), told())
        player.state.update { it.copy(isLost = false) }
        waitForIdle()
        onNodeWithText("Disconnected from TV").assertDoesNotExist()
        onNodeWithContentDescription("Play").assertIsEnabled()
    }

    /** They come over the network. */
    @Test
    fun longNamesTakeOneLine() = runComposeUiTest {
        showRemote()
        val height = onRoot().getUnclippedBoundsInRoot().height
        val long = "A title\nthat never ends ".repeat(40)
        player.state.update { it.copy(showTitle = long, episodeName = long, deviceName = long) }
        waitForIdle()
        val bounds = onRoot().getUnclippedBoundsInRoot()
        assertEquals(330.dp, bounds.width)
        assertEquals(height, bounds.height)
    }
}
