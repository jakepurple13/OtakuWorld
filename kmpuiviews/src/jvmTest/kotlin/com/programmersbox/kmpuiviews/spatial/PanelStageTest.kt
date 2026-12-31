package com.programmersbox.kmpuiviews.spatial

import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.currentCompositionLocalContext
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private val browseSize = DpSize(1080.dp, 700.dp)
private val detailsSize = DpSize(620.dp, 700.dp)

@OptIn(ExperimentalTestApi::class)
class PanelStageTest {

    private val browse = PanelArrangement(browseSize, 360.dp, start = null, end = null)
    private lateinit var details: PanelArrangement
    private lateinit var reader: PanelArrangement

    private var wanted by mutableStateOf<PanelArrangement?>(null)
    private var visible by mutableStateOf(true)
    private var windowSize by mutableStateOf(browseSize)
    private lateinit var stage: PanelStage

    private fun PanelArrangement.endOut() = stage.progress(end!!)

    private fun ComposeUiTest.start(first: () -> PanelArrangement) {
        setContent {
            val locals = currentCompositionLocalContext
            remember {
                details = PanelArrangement(detailsSize, 480.dp, start = null, end = SlotContent(locals) {})
                reader = PanelArrangement(browseSize, 480.dp, start = null, end = SlotContent(locals) {})
                wanted = first()
                windowSize = first().main
            }
            stage = rememberPanelStage(wanted, visible) { it == windowSize }
        }
        waitForIdle()
        mainClock.autoAdvance = false
    }

    @Test
    fun new_panels_wait_for_the_window() = runComposeUiTest {
        start { browse }

        wanted = details
        mainClock.advanceTimeBy(300)
        assertEquals(details, stage.shown)
        assertEquals(0f, details.endOut())

        windowSize = detailsSize
        mainClock.advanceTimeBy(100)
        assertTrue(details.endOut() > 0f)
        mainClock.advanceTimeBy(3_000)
        assertEquals(1f, details.endOut())
    }

    @Test
    fun new_panels_show_even_if_the_window_never_fits() = runComposeUiTest {
        start { browse }

        wanted = details
        mainClock.advanceTimeBy(5_000)

        assertEquals(1f, details.endOut())
    }

    @Test
    fun old_panels_fade_before_the_window_changes() = runComposeUiTest {
        start { details }
        assertEquals(1f, details.endOut())

        wanted = reader
        mainClock.advanceTimeBy(50)
        assertEquals(details, stage.shown)
        assertTrue(details.endOut() < 1f)

        mainClock.advanceTimeBy(2_000)
        assertEquals(reader, stage.shown)
    }

    @Test
    fun going_back_during_the_fade_keeps_the_panels() = runComposeUiTest {
        start { details }

        wanted = browse
        mainClock.advanceTimeBy(50)
        wanted = details
        mainClock.advanceTimeBy(3_000)

        assertEquals(details, stage.shown)
        assertEquals(1f, details.endOut())
    }

    @Test
    fun a_new_window_size_applies_at_once_when_the_panels_stay() = runComposeUiTest {
        start { details }

        val wider = details.copy(main = browseSize)
        wanted = wider
        mainClock.advanceTimeByFrame()
        mainClock.advanceTimeByFrame()

        assertEquals(wider, stage.shown)
        assertEquals(1f, details.endOut())
    }

    @Test
    fun the_window_gets_its_size_before_the_panels_come_out() = runComposeUiTest {
        start { browse }

        visible = false
        wanted = details
        mainClock.advanceTimeBy(1_000)

        assertEquals(details, stage.shown)
        assertEquals(0f, details.endOut())
    }

    @Test
    fun panels_go_back_in_when_the_app_leaves_full_space() = runComposeUiTest {
        start { details }

        visible = false
        mainClock.advanceTimeBy(3_000)
        assertEquals(details, stage.shown)
        assertEquals(0f, details.endOut())

        visible = true
        mainClock.advanceTimeBy(3_000)
        assertEquals(1f, details.endOut())
    }

    @Test
    fun a_panel_that_left_while_hidden_is_forgotten() = runComposeUiTest {
        start { details }

        visible = false
        wanted = reader
        mainClock.advanceTimeBy(3_000)

        assertEquals(reader, stage.shown)
        assertEquals(emptySet(), stage.progresses.keys - reader.end)
    }

    @Test
    fun the_window_is_lowered_from_the_start_and_centered_while_leaving() = runComposeUiTest {
        visible = false
        start { browse.copy(lowered = 385.dp) }

        assertEquals(385.dp, stage.lowered(leaving = false))
        assertEquals(0.dp, stage.lowered(leaving = true))
    }

    @Test
    fun the_window_moves_once_the_old_panels_have_faded() = runComposeUiTest {
        start { details.copy(lowered = 385.dp) }

        wanted = browse
        mainClock.advanceTimeBy(50)
        assertEquals(385.dp, stage.lowered(leaving = false))

        mainClock.advanceTimeBy(2_000)
        assertEquals(0.dp, stage.lowered(leaving = false))
    }

    @Test
    fun a_scene_fades_like_the_side_panels() = runComposeUiTest {
        val scene = Any()
        val player = browse.copy(main = DpSize(900.dp, 180.dp), lowered = 385.dp, scene = scene)
        start { browse }

        wanted = player
        mainClock.advanceTimeBy(300)
        assertEquals(player, stage.shown)
        assertEquals(0f, stage.progress(scene))
        windowSize = player.main
        mainClock.advanceTimeBy(3_000)
        assertEquals(1f, stage.progress(scene))

        wanted = browse
        mainClock.advanceTimeBy(50)
        assertEquals(player, stage.shown)
        assertTrue(stage.isLeaving(scene))
        assertTrue(stage.progress(scene) < 1f)
        mainClock.advanceTimeBy(2_000)
        assertEquals(browse, stage.shown)
        assertEquals(emptySet(), stage.progresses.keys.toSet())
    }

    @Test
    fun a_panel_is_leaving_until_it_is_wanted_again() = runComposeUiTest {
        start { details }
        assertFalse(stage.isLeaving(details.end!!))

        wanted = browse
        mainClock.advanceTimeBy(50)
        assertTrue(stage.isLeaving(details.end!!))

        wanted = details
        mainClock.advanceTimeBy(50)
        assertFalse(stage.isLeaving(details.end!!))
    }

    @Test
    fun ignored_input_does_not_reach_the_content() = runComposeUiTest {
        var ignored by mutableStateOf(false)
        var clicks = 0
        setContent {
            Box(Modifier.ignoreInput(ignored)) { Box(Modifier.size(50.dp).testTag("button").clickable { clicks++ }) }
        }

        onNodeWithTag("button").performMouseInput { click() }
        onNodeWithTag("button").performTouchInput { click() }
        assertEquals(2, clicks)

        ignored = true
        onNodeWithTag("button").performMouseInput { click() }
        onNodeWithTag("button").performTouchInput { click() }
        assertEquals(2, clicks)
    }

    /** A person who presses back right after a panel starts to fade still means the app. */
    @Test
    fun ignored_input_lets_back_and_escape_out() = runComposeUiTest {
        val inside = mutableListOf<Key>()
        val outside = mutableListOf<Key>()
        val focus = FocusRequester()
        fun Modifier.record(keys: MutableList<Key>) = onKeyEvent {
            if (it.type == KeyEventType.KeyDown) keys += it.key
            false
        }
        setContent {
            Box(Modifier.record(outside).ignoreInput(true)) {
                Box(Modifier.size(50.dp).testTag("field").record(inside).focusRequester(focus).focusable())
            }
        }
        runOnIdle { focus.requestFocus() }

        onNodeWithTag("field").performKeyInput {
            pressKey(Key.A)
            pressKey(Key.Enter)
            pressKey(Key.Escape)
            pressKey(Key.Back)
        }
        assertEquals(listOf(Key.Escape, Key.Back), outside)
        assertEquals(listOf(Key.Escape, Key.Back), inside)
    }
}
