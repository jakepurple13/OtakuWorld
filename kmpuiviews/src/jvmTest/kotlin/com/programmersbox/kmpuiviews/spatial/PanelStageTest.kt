package com.programmersbox.kmpuiviews.spatial

import androidx.compose.runtime.currentCompositionLocalContext
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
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
}
