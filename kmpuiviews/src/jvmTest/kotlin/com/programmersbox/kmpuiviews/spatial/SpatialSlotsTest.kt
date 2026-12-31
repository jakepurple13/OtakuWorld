package com.programmersbox.kmpuiviews.spatial

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNotSame
import kotlin.test.assertNull
import kotlin.test.assertSame

private val LocalTest = staticCompositionLocalOf { "none" }

private val shellSize = DpSize(1080.dp, 700.dp)
private val screenSize = DpSize(620.dp, 700.dp)

@OptIn(ExperimentalTestApi::class)
class SpatialSlotsTest {

    private val slots = SpatialSlots()

    /** Composes [screens] under the registry and draws what they registered beside them. */
    private fun ComposeUiTest.host(screens: @Composable (SpatialLayout) -> Unit) = setContent {
        val layout = remember { RegisteringSpatialLayout(slots) }
        screens(layout)
        CompositionLocalProvider(LocalTest provides "root") {
            SpatialEdge.entries.forEach { Draw(slots.bar(it)) }
            Draw(slots.panels?.start)
            Draw(slots.panels?.end)
        }
    }

    @Composable
    private fun Draw(slot: SlotContent?) {
        if (slot != null) key(slot) { CompositionLocalProvider(slot.locals) { slot.content() } }
    }

    @Composable
    private fun SpatialLayout.Shell() {
        Panels(shellSize, start = { Text("shell panel") })
        FloatingBar(SpatialEdge.Start) { Text("shell rail") }
        FloatingBar(SpatialEdge.Top) { Text("shell top") }
    }

    @Composable
    private fun SpatialLayout.Screen() {
        Panels(screenSize, end = { Text("screen panel") })
        FloatingBar(SpatialEdge.Top) { Text("screen top") }
    }

    @Test
    fun the_latest_panels_win() = runComposeUiTest {
        host { it.Shell(); it.Screen() }

        assertEquals(screenSize, slots.panels?.main)
        onNodeWithText("screen panel").assertIsDisplayed()
        onNodeWithText("shell panel").assertDoesNotExist()
    }

    @Test
    fun leaving_a_screen_restores_the_one_below() = runComposeUiTest {
        var open by mutableStateOf(true)
        host { it.Shell(); if (open) it.Screen() }

        open = false
        waitForIdle()

        assertEquals(shellSize, slots.panels?.main)
        assertNull(slots.panels?.end)
        onNodeWithText("shell panel").assertIsDisplayed()
        onNodeWithText("shell top").assertIsDisplayed()
    }

    @Test
    fun a_cancelled_back_leaves_no_leftovers() = runComposeUiTest {
        var showA by mutableStateOf(true)
        var showB by mutableStateOf(false)
        host {
            if (showA) it.Screen()
            if (showB) it.Shell()
        }
        val panelsOfA = slots.panels
        val barOfA = slots.bar(SpatialEdge.Top)

        showB = true
        waitForIdle()
        showB = false
        waitForIdle()

        assertSame(panelsOfA, slots.panels)
        assertSame(barOfA, slots.bar(SpatialEdge.Top))
        assertNull(slots.bar(SpatialEdge.Start))

        showA = false
        waitForIdle()

        assertNull(slots.panels)
        assertNull(slots.bar(SpatialEdge.Top))
    }

    @Test
    fun edges_are_independent() = runComposeUiTest {
        host { it.Shell(); it.FloatingBar(SpatialEdge.Top) { Text("screen top") } }

        onNodeWithText("shell rail").assertIsDisplayed()
        onNodeWithText("screen top").assertIsDisplayed()
        onNodeWithText("shell top").assertDoesNotExist()
        assertNull(slots.bar(SpatialEdge.Bottom))
    }

    @Test
    fun a_bar_updates_when_its_screen_state_changes() = runComposeUiTest {
        var count by mutableStateOf(1)
        host {
            // Read by the screen, not by the bar, so only a new lambda can carry the change.
            val text = count.toString()
            it.FloatingBar(SpatialEdge.Top) { Text(text) }
        }
        val registration = slots.bar(SpatialEdge.Top)

        count = 2

        onNodeWithText("2").assertIsDisplayed()
        onNodeWithText("1").assertDoesNotExist()
        assertSame(registration, slots.bar(SpatialEdge.Top))
    }

    @Test
    fun content_keeps_its_screens_locals() = runComposeUiTest {
        var value by mutableStateOf("screen")
        host {
            CompositionLocalProvider(LocalTest provides value) {
                it.FloatingBar(SpatialEdge.Top) { Text("bar ${LocalTest.current}") }
                it.Panels(screenSize, start = { Text("panel ${LocalTest.current}") })
            }
        }

        onNodeWithText("bar screen").assertIsDisplayed()
        onNodeWithText("panel screen").assertIsDisplayed()

        value = "changed"

        onNodeWithText("bar changed").assertIsDisplayed()
        onNodeWithText("panel changed").assertIsDisplayed()
    }

    @Test
    fun a_window_size_alone_registers_no_side_panels() = runComposeUiTest {
        host { it.Panels(screenSize, start = null, end = null) }

        val panels = assertNotNull(slots.panels)
        assertEquals(screenSize, panels.main)
        assertNull(panels.start)
        assertNull(panels.end)
    }

    @Test
    fun the_latest_panels_say_how_far_the_window_is_lowered() = runComposeUiTest {
        var lowered by mutableStateOf(385.dp)
        var open by mutableStateOf(true)
        host { it.Shell(); if (open) it.Panels(screenSize, lowered = lowered) }
        val panels = assertNotNull(slots.panels)
        assertEquals(385.dp, panels.lowered)

        lowered = 200.dp
        waitForIdle()
        assertSame(panels, slots.panels)
        assertEquals(200.dp, panels.lowered)

        open = false
        waitForIdle()
        assertEquals(0.dp, slots.panels?.lowered)
    }

    @Test
    fun a_child_composed_in_the_first_frame_wins_over_its_parent() = runComposeUiTest {
        // The shell registers, then composes its nav host, which subcomposes the screen.
        host {
            it.Shell()
            BoxWithConstraints { it.Screen() }
        }

        assertEquals(screenSize, slots.panels?.main)
        onNodeWithText("screen top").assertIsDisplayed()
        onNodeWithText("shell top").assertDoesNotExist()
    }

    @Test
    fun an_update_from_below_does_not_move_it_to_the_top() = runComposeUiTest {
        var shellText by mutableStateOf("before")
        var shellWidth by mutableStateOf(1080.dp)
        host {
            val text = shellText
            it.Panels(DpSize(shellWidth, 700.dp), start = { Text(text) })
            it.FloatingBar(SpatialEdge.Top) { Text(text) }
            it.Screen()
        }

        shellText = "after"
        shellWidth = 900.dp
        waitForIdle()

        assertEquals(screenSize, slots.panels?.main)
        onNodeWithText("screen top").assertIsDisplayed()
        onNodeWithText("after").assertDoesNotExist()
    }

    @Test
    fun a_registration_keeps_its_holders_and_no_two_share_one() = runComposeUiTest {
        var width by mutableStateOf(1080.dp)
        var open by mutableStateOf(false)
        host {
            val text = "at $width"
            it.Panels(DpSize(width, 700.dp), end = { Text(text) })
            if (open) it.Screen()
        }
        val panels = assertNotNull(slots.panels)
        val end = assertNotNull(panels.end)

        width = 900.dp
        waitForIdle()

        assertSame(panels, slots.panels)
        assertSame(end, slots.panels?.end)
        assertEquals(DpSize(900.dp, 700.dp), panels.main)
        onNodeWithText("at 900.0.dp").assertIsDisplayed()

        open = true
        waitForIdle()

        assertNotSame(panels, slots.panels)
        assertNotSame(end, slots.panels?.end)
    }

    @Test
    fun the_latest_episode_says_whether_it_plays() = runComposeUiTest {
        var next by mutableStateOf(false)
        var playing by mutableStateOf(true)
        host {
            if (!next) it.Watching(isPlaying = playing) else key("next") { it.Watching(isPlaying = true) }
        }
        assertEquals(true, slots.isPlaying)

        playing = false
        waitForIdle()
        assertEquals(false, slots.isPlaying)

        next = true
        waitForIdle()
        assertEquals(true, slots.isPlaying)
    }

    @Test
    fun no_episode_is_open_once_its_screen_has_left() = runComposeUiTest {
        var open by mutableStateOf(false)
        host { if (open) it.Watching(isPlaying = false) }
        assertNull(slots.isPlaying)

        open = true
        waitForIdle()
        assertEquals(false, slots.isPlaying)

        open = false
        waitForIdle()
        assertNull(slots.isPlaying)
    }
}
