package com.programmersbox.manga.shared.reader.translate

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import com.programmersbox.manga.pagetranslate.PageStage
import com.programmersbox.manga.pagetranslate.model.Bubble
import com.programmersbox.manga.pagetranslate.model.PageResult
import com.programmersbox.manga.pagetranslate.model.Box as PageBox
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class TranslateCompareTest {
    private val bubble = Bubble(0, PageBox(10f, 10f, 40f, 40f), null, isSfx = false, vertical = false, source = "おい", translation = "Hey")
    private val done = PageStage.Done(PageResult("p1", 100, 100, "ja", "en", listOf(bubble)), "/r.png", "/c.png")

    private var compare by mutableStateOf<Float?>(0.5f)
    private val moves = mutableListOf<Float>()

    // A finished square page: the lettered page is blue, the original red.
    private fun ComposeUiTest.page(enabled: Boolean = true, original: Boolean = false, loaded: Boolean = true) {
        val fake = FakeTranslation(enabled = enabled).apply { state("p1").value = done }
        mainClock.autoAdvance = false
        setContent {
            Box(Modifier.testTag("page")) {
                TranslatedPage(
                    url = "p1",
                    translation = fake,
                    zoomed = { false },
                    renderedPainter = { ColorPainter(Color.Blue) },
                    original = { original },
                    originalPainter = { if (loaded) ColorPainter(Color.Red) else null },
                    compare = { compare },
                    onCompare = {
                        moves += it
                        compare = it
                    },
                ) { shown, onShown ->
                    if (shown != "p1") LaunchedEffect(shown) { onShown() }
                    Box(Modifier.size(200.dp).background(if (shown == "p1") Color.Green else Color.Blue))
                }
            }
        }
        mainClock.advanceTimeBy(1_000)
    }

    private fun ComposeUiTest.pixel(fx: Float, fy: Float): Color {
        val image = onNode(hasTestTag("page")).captureToImage()
        return image.toPixelMap()[(image.width * fx).toInt(), (image.height * fy).toInt()]
    }

    private fun ComposeUiTest.pageWidth() = onNode(hasTestTag("page")).fetchSemanticsNode().size.width.toFloat()

    @Test
    fun compare_drawsOriginalLeftOfDivider() = runComposeUiTest {
        page()
        assertEquals(Color.Red, pixel(0.25f, 0.75f))
        assertEquals(Color.Blue, pixel(0.75f, 0.75f))
        onNode(hasTestTag(TRANSLATE_COMPARE_HANDLE_TAG), useUnmergedTree = true).assertExists()
    }

    @Test
    fun compare_dragHandle_movesDivider() = runComposeUiTest {
        page()
        val width = pageWidth()
        onNode(hasTestTag(TRANSLATE_COMPARE_HANDLE_TAG), useUnmergedTree = true).performTouchInput {
            down(center)
            moveBy(Offset(width * 0.25f, 0f))
            up()
        }
        mainClock.advanceTimeBy(100)
        val last = moves.last()
        assertTrue(abs(last - 0.75f) <= 0.02f, "divider at $last")
        assertEquals(Color.Red, pixel(0.6f, 0.75f))
        assertEquals(Color.Blue, pixel(0.9f, 0.75f))
    }

    @Test
    fun compare_dragOutsideHandle_doesNotMoveDivider() = runComposeUiTest {
        page()
        val width = pageWidth()
        onNode(hasTestTag("page")).performTouchInput {
            down(Offset(width * 0.25f, width * 0.75f))
            moveBy(Offset(width * 0.25f, 0f))
            up()
        }
        mainClock.advanceTimeBy(100)
        assertEquals(emptyList(), moves)
        assertEquals(0.5f, compare)
    }

    @Test
    fun compare_originalWins() = runComposeUiTest {
        page(original = true)
        assertEquals(Color.Red, pixel(0.25f, 0.75f))
        assertEquals(Color.Red, pixel(0.75f, 0.75f))
    }

    @Test
    fun compare_null_whenTranslationOff() = runComposeUiTest {
        page(enabled = false)
        onNode(hasTestTag(TRANSLATE_COMPARE_HANDLE_TAG), useUnmergedTree = true).assertDoesNotExist()
        assertEquals(Color.Green, pixel(0.25f, 0.75f))
    }

    @Test
    fun compare_labelsOriginalLeftAndTranslatedRight() = runComposeUiTest {
        page()
        val width = pageWidth()
        val original = onNodeWithText("Original").fetchSemanticsNode().boundsInRoot
        val translated = onNodeWithText("Translated").fetchSemanticsNode().boundsInRoot
        assertTrue(original.right < width / 2, "Original at $original")
        assertTrue(translated.left > width / 2, "Translated at $translated")
        compare = null
        mainClock.advanceTimeBy(100)
        onNodeWithText("Original").assertDoesNotExist()
        onNodeWithText("Translated").assertDoesNotExist()
    }

    @Test
    fun compare_originalNotLoaded_keepsRings() = runComposeUiTest {
        page(loaded = false)
        onNode(hasTestTag(TRANSLATE_COMPARE_HANDLE_TAG), useUnmergedTree = true).assertDoesNotExist()
        onNode(hasTestTag(TRANSLATE_RING_TAG + 0), useUnmergedTree = true).assertExists()
    }
}
