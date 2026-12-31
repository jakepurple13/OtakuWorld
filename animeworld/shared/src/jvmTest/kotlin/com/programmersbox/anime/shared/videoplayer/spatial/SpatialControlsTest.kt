package com.programmersbox.anime.shared.videoplayer.spatial

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryFull
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.programmersbox.anime.shared.videoplayer.PlayerChromeActions
import com.programmersbox.anime.shared.videoplayer.PlayerChromeState
import kotlin.math.ceil
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class SpatialControlsTest {

    private var state by mutableStateOf(PlayerChromeState("Episode 1", positionMs = 62_000, durationMs = 1_420_000, isPlaying = true))
    private var buffering by mutableStateOf<Int?>(null)
    private var error by mutableStateOf<String?>(null)
    private var poster by mutableStateOf<String?>(null)
    private var volume by mutableStateOf(0.4f)
    private val calls = mutableListOf<String>()

    private val actions = PlayerChromeActions(
        onPlayPause = { calls += "play" },
        onRewind = { calls += "back" },
        onFastForward = { calls += "forward" },
        onSkip = { calls += "skip" },
        onSeek = { calls += "seek $it" },
        onSpeed = { calls += "speed" },
    )

    @Test
    fun every_control_fits_at_the_window_size() = runComposeUiTest {
        show()
        assertEverythingFits()
    }

    @Test
    fun every_control_fits_with_large_text() = runComposeUiTest {
        show(fontScale = 2f)
        assertEverythingFits()
    }

    @Test
    fun controls_stay_visible_while_playing() = runComposeUiTest {
        show()
        mainClock.advanceTimeBy(60_000)

        onNodeWithContentDescription("Pause").assertIsDisplayed()
        onNodeWithContentDescription("Position").assertIsDisplayed()
        onNodeWithText("Episode 1").assertIsDisplayed()
    }

    @Test
    fun buffering_shows_in_the_bar_with_the_poster() = runComposeUiTest {
        buffering = 40
        poster = "https://site/cover.jpg"
        show()
        onNodeWithText("Buffering 40%").assertIsDisplayed()
        onNodeWithTag(PosterTag).assertIsDisplayed()

        poster = null
        waitForIdle()
        onNodeWithText("Buffering 40%").assertIsDisplayed()
        onNodeWithTag(PosterTag).assertDoesNotExist()

        buffering = null
        waitForIdle()
        onNodeWithText("Buffering", substring = true).assertDoesNotExist()
    }

    @Test
    fun an_error_shows_in_the_bar_until_play_tries_again() = runComposeUiTest {
        error = "Playback failed: Source error"
        state = state.copy(isPlaying = false)
        show()

        onNodeWithText("Playback failed: Source error").assertIsDisplayed()
        onNodeWithContentDescription("Play").performClick()
        assertEquals(listOf("play"), calls)
    }

    @Test
    fun a_long_title_uses_the_room_beside_an_error() = runComposeUiTest {
        error = "No network"
        state = state.copy(title = "The Long Way Home Through the Valley of a Thousand Lanterns")
        show()

        val layouts = mutableListOf<TextLayoutResult>()
        onNodeWithText(state.title).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        assertTrue(!layouts.single().isLineEllipsized(0))
        onNodeWithText("No network").assertIsDisplayed()
    }

    @Test
    fun volume_opens_a_slider_and_changes_the_volume() = runComposeUiTest {
        show()
        onNodeWithContentDescription("Volume level").assertDoesNotExist()

        onNodeWithContentDescription("Volume").performClick()
        onNodeWithContentDescription("Volume level").assert(says("40%"))
            .performSemanticsAction(SemanticsActions.SetProgress) { it(0.75f) }
        assertEquals(0.75f, volume)

        // The headset's own buttons
        volume = 0.2f
        waitForIdle()
        onNodeWithContentDescription("Volume level").assert(says("20%"))

        onNodeWithContentDescription("Volume").performClick()
        onNodeWithContentDescription("Volume level").assertDoesNotExist()
    }

    @Test
    fun each_control_calls_its_action() = runComposeUiTest {
        show()
        listOf("Pause", "Rewind", "Fast forward", "Skip 1:30", "Speed 1×").forEach {
            onNodeWithContentDescription(it).performClick()
        }
        onNodeWithContentDescription("Position").assert(says("1:02 of 23:40"))
            .performSemanticsAction(SemanticsActions.SetProgress) { it(90_000f) }

        assertEquals(listOf("play", "back", "forward", "skip", "speed", "seek 90000"), calls)
    }

    private fun ComposeUiTest.show(fontScale: Float = 1f) = setContent {
        MaterialTheme {
            CompositionLocalProvider(LocalDensity provides Density(1f, fontScale)) {
                Box(Modifier.requiredSize(900.dp, 220.dp).testTag("window")) {
                    SpatialControls(state, actions, buffering, error, poster, volume, { volume = it }, actionsEnd = { EndActions() })
                }
            }
        }
    }

    /** The battery as it is today, and room for what is still to come. */
    @Composable
    private fun RowScope.EndActions() {
        repeat(5) {
            IconButton(onClick = {}) { Icon(Icons.Default.ClosedCaption, contentDescription = "End $it") }
        }
        Row(Modifier.padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.BatteryFull, contentDescription = "Battery")
            Text("100%", style = MaterialTheme.typography.bodyLarge)
        }
    }

    /** In every state the bar has, with the widest values. */
    private fun ComposeUiTest.assertEverythingFits() {
        state = state.copy(title = "A very long episode title. ".repeat(8), positionMs = 36_000_000, durationMs = 36_000_000, speed = 1.25f)
        assertFits()
        state = state.copy(positionMs = 0)
        onNodeWithContentDescription("Position").performMouseInput { moveTo(center) }
        onNodeWithText("5:0", substring = true).assertIsDisplayed()
        assertFits()
        state = state.copy(positionMs = state.durationMs)
        buffering = 100
        poster = "https://site/cover.jpg"
        assertFits()
        buffering = null
        error = "Playback failed: " + "A very long reason. ".repeat(8)
        assertFits()
        onNodeWithContentDescription("Volume").performClick()
        assertFits()
        assertTrue(bounds(onNodeWithContentDescription("Volume level").fetchSemanticsNode()).width >= 150f)
    }

    private fun ComposeUiTest.assertFits() {
        waitForIdle()
        val window = bounds(onNodeWithTag("window").fetchSemanticsNode())
        val controls = onAllNodes(hasClickAction() or SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress)).fetchSemanticsNodes()
        val texts = onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text), useUnmergedTree = true).fetchSemanticsNodes()
        controls.forEach {
            val bounds = bounds(it)
            assertTrue(bounds.width >= 40f && bounds.height >= 40f, "${name(it)} is squeezed to $bounds")
        }
        (controls + texts).forEach {
            // Unclipped, unlike boundsInRoot
            val bounds = bounds(it)
            assertTrue(window.contains(bounds.topLeft) && bounds.right <= window.right && bounds.bottom <= window.bottom, "${name(it)} is out at $bounds")
        }
        texts.forEach { node ->
            val layouts = mutableListOf<TextLayoutResult>()
            node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
            val shortens = name(node).startsWith("A very long") || name(node).startsWith("Playback failed")
            // hasVisualOverflow is also true for centered text that fits
            layouts.forEach {
                assertTrue(shortens || ceil(it.multiParagraph.maxIntrinsicWidth) <= it.size.width, "${name(node)} is cut off at ${it.size}")
                assertTrue(it.multiParagraph.height <= it.size.height, "${name(node)} is cut off at ${it.size}")
            }
        }
        controls.forEachIndexed { i, a ->
            controls.drop(i + 1).forEach { b -> assertTrue(!bounds(a).deflate(0.5f).overlaps(bounds(b)), "${name(a)} is on ${name(b)}") }
        }
    }

    private fun bounds(node: SemanticsNode) =
        Rect(node.positionInRoot, Size(node.size.width.toFloat(), node.size.height.toFloat()))

    private fun name(node: SemanticsNode) =
        (node.config.getOrNull(SemanticsProperties.ContentDescription)
            ?: node.config.getOrNull(SemanticsProperties.Text)?.map { it.text }).orEmpty().joinToString()

    private fun says(value: String) = SemanticsMatcher("says $value") {
        it.config.getOrNull(SemanticsProperties.StateDescription) == value
    }
}
