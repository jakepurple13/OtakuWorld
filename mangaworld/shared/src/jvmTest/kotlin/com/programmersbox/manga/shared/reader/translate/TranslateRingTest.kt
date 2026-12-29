package com.programmersbox.manga.shared.reader.translate

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import com.programmersbox.kmpuiviews.translation.TranslatorPack
import com.programmersbox.manga.pagetranslate.PageStage
import com.programmersbox.manga.pagetranslate.model.Bubble
import com.programmersbox.manga.pagetranslate.model.PageResult
import com.programmersbox.manga.pagetranslate.reader.BubbleWork
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import com.programmersbox.manga.pagetranslate.model.Box as PageBox

@OptIn(ExperimentalTestApi::class)
class TranslateRingTest {
    private val bubble = Bubble(0, PageBox(10f, 10f, 40f, 40f), null, isSfx = false, vertical = false, source = "おい", translation = "Hey")
    private val bubbles = listOf(bubble, bubble.copy(id = 1, text = PageBox(60f, 60f, 90f, 90f)))
    private val done = PageStage.Done(PageResult("p2", 100, 100, "ja", "en", bubbles), "/r.png", "/c.png")

    // ringState

    @Test
    fun ring_noStageOrNothingToRing_isNone() {
        assertNull(ringState(null, 0))
        assertNull(ringState(PageStage.Finding, 0))
        assertNull(ringState(PageStage.NoText, 0))
        assertNull(ringState(PageStage.SameLanguage, 0))
        assertNull(ringState(PageStage.Failed("x"), 0))
    }

    @Test
    fun ring_found_isDashed() {
        assertEquals(RingState.Dashed, ringState(PageStage.Found(bubbles, 100, 100), 0))
        assertEquals(RingState.Dashed, ringState(PageStage.DownloadingPack(TranslatorPack("ja", "Japanese pack")), 1))
    }

    @Test
    fun ring_translating_closesOnceTheBubbleIsDone() {
        val stage = PageStage.Translating(bubbles + bubble, 100, 100, done = 1, total = 3)
        assertEquals(RingState.Closing, ringState(stage, 0))
        assertEquals(RingState.Dashed, ringState(stage, 1))
        assertEquals(RingState.Dashed, ringState(stage, 2))
    }

    @Test
    fun ring_lettering_isClosing() {
        assertEquals(RingState.Closing, ringState(PageStage.Lettering, 0))
    }

    @Test
    fun ring_done_isFaintSolid_selectedFull_landingClosing_workingDashed() {
        assertEquals(RingState.Solid(faint = true), ringState(done, 0))
        assertEquals(RingState.Solid(faint = false), ringState(done, 1, selected = 1))
        assertEquals(RingState.Solid(faint = true), ringState(done, 0, selected = 1))
        assertEquals(RingState.Closing, ringState(done, 0, landing = setOf(0)))
        assertEquals(RingState.Dashed, ringState(done, 1, working = 1))
        assertEquals(RingState.Solid(faint = true), ringState(done, 0, working = 1))
    }

    // UI

    private fun ringIs(state: RingState) = SemanticsMatcher.expectValue(RingStateKey, state)

    @androidx.compose.runtime.Composable
    private fun Page(fake: FakeTranslation, selected: Int? = null) {
        TranslatedPage(
            url = "p2",
            translation = fake,
            zoomed = { false },
            renderedPainter = { ColorPainter(Color.Red) },
            onBubbleTap = {},
            selectedBubble = { selected },
        ) { shown, onShown ->
            if (shown != "p2") LaunchedEffect(shown) { onShown() }
            Box(Modifier.size(200.dp))
        }
    }

    @Test
    fun donePage_showsFaintRings_andNoBadges() = runComposeUiTest {
        mainClock.autoAdvance = false
        val fake = FakeTranslation(enabled = true).apply { state("p2").value = done }
        setContent { Page(fake) }
        mainClock.advanceTimeBy(100)
        bubbles.indices.forEach { i ->
            onNodeWithTag(TRANSLATE_RING_TAG + i, useUnmergedTree = true).assert(ringIs(RingState.Solid(faint = true)))
            onNodeWithTag(TRANSLATE_BADGE_TAG + i, useUnmergedTree = true).assertDoesNotExist()
        }
    }

    @Test
    fun donePage_blankBubble_getsNoRing() = runComposeUiTest {
        mainClock.autoAdvance = false
        val blank = bubble.copy(id = 1, text = PageBox(60f, 60f, 90f, 90f), source = "", translation = "")
        val page = PageStage.Done(PageResult("p2", 100, 100, "ja", "en", listOf(bubble, blank)), "/r.png", "/c.png")
        val fake = FakeTranslation(enabled = true).apply { state("p2").value = page }
        setContent { Page(fake) }
        mainClock.advanceTimeBy(100)
        onNodeWithTag(TRANSLATE_RING_TAG + 0, useUnmergedTree = true).assert(ringIs(RingState.Solid(faint = true)))
        onNodeWithTag(TRANSLATE_RING_TAG + 1, useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun translationOff_showsNoRings() = runComposeUiTest {
        mainClock.autoAdvance = false
        val fake = FakeTranslation(enabled = false).apply { state("p2").value = done }
        setContent { Page(fake) }
        mainClock.advanceTimeBy(100)
        onNodeWithTag(TRANSLATE_OUTLINES_TAG, useUnmergedTree = true).assertDoesNotExist()
        onNodeWithTag(TRANSLATE_RING_TAG + 0, useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun openSheet_makesItsRingFull_thenFaintAgain() = runComposeUiTest {
        mainClock.autoAdvance = false
        val fake = FakeTranslation(enabled = true).apply { state("p2").value = done }
        var selected by mutableStateOf<Int?>(1)
        setContent { Page(fake, selected) }
        mainClock.advanceTimeBy(100)
        onNodeWithTag(TRANSLATE_RING_TAG + 1, useUnmergedTree = true).assert(ringIs(RingState.Solid(faint = false)))
        onNodeWithTag(TRANSLATE_RING_TAG + 0, useUnmergedTree = true).assert(ringIs(RingState.Solid(faint = true)))

        selected = null
        mainClock.advanceTimeBy(100)
        onNodeWithTag(TRANSLATE_RING_TAG + 1, useUnmergedTree = true).assert(ringIs(RingState.Solid(faint = true)))
    }

    @Test
    fun translating_thenDone_ringsCloseAndBadgesFadeAfterTheReveal() = runComposeUiTest {
        mainClock.autoAdvance = false
        val fake = FakeTranslation(enabled = true).apply {
            state("p2").value = PageStage.Translating(bubbles, 100, 100, done = 1, total = 2)
        }
        setContent { Page(fake) }
        mainClock.advanceTimeBy(1_000)
        onNodeWithTag(TRANSLATE_RING_TAG + 0, useUnmergedTree = true).assert(ringIs(RingState.Closing))
        onNodeWithTag(TRANSLATE_RING_TAG + 1, useUnmergedTree = true).assert(ringIs(RingState.Dashed))
        onNodeWithTag(TRANSLATE_BADGE_TAG + 0, useUnmergedTree = true).assertExists()

        fake.state("p2").value = done
        mainClock.advanceTimeBy(50)
        // The lettering is still wiping in: rings stay full and badges stay.
        onNodeWithTag(TRANSLATE_RING_TAG + 1, useUnmergedTree = true).assert(ringIs(RingState.Closing))
        onNodeWithTag(TRANSLATE_BADGE_TAG + 1, useUnmergedTree = true).assertExists()

        // 120 ms stagger + 350 ms wipe, then the 400 ms fade.
        mainClock.advanceTimeBy(2_000)
        bubbles.indices.forEach { i ->
            onNodeWithTag(TRANSLATE_RING_TAG + i, useUnmergedTree = true).assert(ringIs(RingState.Solid(faint = true)))
            onNodeWithTag(TRANSLATE_BADGE_TAG + i, useUnmergedTree = true).assertDoesNotExist()
        }
    }

    @Test
    fun bubbleWork_dashesOnlyThatRing_withASpinnerBadge() = runComposeUiTest {
        mainClock.autoAdvance = false
        val fake = FakeTranslation(enabled = true).apply { state("p2").value = done }
        setContent { Page(fake) }
        mainClock.advanceTimeBy(100)

        fake.work("p2").value = BubbleWork(1)
        mainClock.advanceTimeBy(100)
        onNodeWithTag(TRANSLATE_RING_TAG + 1, useUnmergedTree = true).assert(ringIs(RingState.Dashed))
        onNodeWithTag(TRANSLATE_BADGE_TAG + 1, useUnmergedTree = true).assertExists()
        onNodeWithTag(TRANSLATE_RING_TAG + 0, useUnmergedTree = true).assert(ringIs(RingState.Solid(faint = true)))
        onNodeWithTag(TRANSLATE_BADGE_TAG + 0, useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun keptBubble_hasNoRing_orTarget() = runComposeUiTest {
        mainClock.autoAdvance = false
        val kept = bubbles[1].copy(keepOriginal = true)
        val page = PageStage.Done(PageResult("p2", 100, 100, "ja", "en", listOf(bubble, kept)), "/r.png", "/c.png")
        val fake = FakeTranslation(enabled = true).apply { state("p2").value = page }
        setContent { Page(fake) }
        mainClock.advanceTimeBy(100)
        onNodeWithTag(TRANSLATE_RING_TAG + 0, useUnmergedTree = true).assertExists()
        onNodeWithTag(BUBBLE_TARGET_TAG + 0, useUnmergedTree = true).assertExists()
        onNodeWithTag(TRANSLATE_RING_TAG + 1, useUnmergedTree = true).assertDoesNotExist()
        onNodeWithTag(BUBBLE_TARGET_TAG + 1, useUnmergedTree = true).assertDoesNotExist()
    }
}
