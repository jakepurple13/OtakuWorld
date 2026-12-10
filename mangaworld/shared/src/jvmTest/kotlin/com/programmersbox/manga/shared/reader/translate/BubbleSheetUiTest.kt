package com.programmersbox.manga.shared.reader.translate

import androidx.compose.foundation.clickable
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import com.programmersbox.manga.pagetranslate.PageStage
import com.programmersbox.manga.pagetranslate.model.Bubble
import com.programmersbox.manga.pagetranslate.model.PageResult
import com.programmersbox.manga.pagetranslate.reader.BubbleWork
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import com.programmersbox.manga.pagetranslate.model.Box as PageBox

@OptIn(ExperimentalTestApi::class)
class BubbleSheetUiTest {
    // A 100 x 100 page shown in a 200 x 200 dp slot: bubble 2 sits at 120..180 dp.
    private val bubbles = listOf(
        Bubble(0, PageBox(10f, 10f, 40f, 40f), PageBox(5f, 5f, 45f, 45f), isSfx = false, vertical = false, source = "おい", translation = "Hey"),
        Bubble(1, PageBox(60f, 60f, 90f, 90f), null, isSfx = false, vertical = false, source = "待て", translation = "Wait"),
    )

    private fun done(bubbles: List<Bubble> = this.bubbles) =
        PageStage.Done(PageResult("p2", 100, 100, "ja", "en", bubbles), "/r.png", "/c.png")

    /** The reader: a page that counts taps reaching it, and the sheet a bubble tap opens. */
    @androidx.compose.runtime.Composable
    private fun Reader(fake: FakeTranslation, onReaderTap: () -> Unit, copied: MutableList<String> = mutableListOf()) {
        var sheet by androidx.compose.runtime.remember { mutableStateOf<BubbleRef?>(null) }
        Box {
            Box(Modifier.clickable(onClick = onReaderTap)) {
                TranslatedPage(
                    url = "p2",
                    translation = fake,
                    zoomed = { false },
                    renderedPainter = { ColorPainter(Color.Red) },
                    onBubbleTap = { sheet = BubbleRef("p2", it) },
                ) { shown, onShown ->
                    if (shown != "p2") LaunchedEffect(shown) { onShown() }
                    Box(Modifier.size(200.dp).testTag("page"))
                }
            }
            sheet?.let { BubbleSheet(fake, it, onDismiss = { sheet = null }, copyText = { copied += it }) }
        }
    }

    @Test
    fun on_tapBubble_opensSheet_withOriginalAndTranslation_notTheReader() = runComposeUiTest {
        val fake = FakeTranslation(enabled = true).apply { state("p2").value = done() }
        var taps = 0
        setContent { Reader(fake, onReaderTap = { taps++ }) }

        onNodeWithTag(BUBBLE_TARGET_TAG + 1, useUnmergedTree = true).performTouchInput { click() }
        onNodeWithText("Bubble 2").assertIsDisplayed()
        onNodeWithText("待て").assertIsDisplayed()
        onNodeWithText("Wait").assertIsDisplayed()
        onNodeWithText("Original · Japanese").assertIsDisplayed()
        assertEquals(0, taps)
    }

    @Test
    fun on_tapOutsideBubbles_reachesTheReader() = runComposeUiTest {
        val fake = FakeTranslation(enabled = true).apply { state("p2").value = done() }
        var taps = 0
        setContent { Reader(fake, onReaderTap = { taps++ }) }

        onNodeWithTag("page", useUnmergedTree = true).performTouchInput { click(Offset(center.x, 4f)) }
        assertEquals(1, taps)
        onNodeWithTag(BUBBLE_SHEET_TAG).assertDoesNotExist()
    }

    @Test
    fun off_bubbleTap_reachesTheReader_andNoSheetOpens() = runComposeUiTest {
        val fake = FakeTranslation(enabled = false).apply { state("p2").value = done() }
        var taps = 0
        setContent { Reader(fake, onReaderTap = { taps++ }) }

        // Where bubble 2 would be.
        onNodeWithTag("page", useUnmergedTree = true).performTouchInput { click(Offset(150.dp.toPx(), 150.dp.toPx())) }
        assertEquals(1, taps)
        onNodeWithTag(BUBBLE_TARGET_TAG + 1, useUnmergedTree = true).assertDoesNotExist()
        onNodeWithTag(BUBBLE_SHEET_TAG).assertDoesNotExist()
        assertEquals(emptyList(), fake.calls.filterNot { it.startsWith("pageState") })
    }

    @Test
    fun bubbles_haveSemantics_thatOpenTheSheet() = runComposeUiTest {
        val fake = FakeTranslation(enabled = true).apply { state("p2").value = done() }
        setContent { Reader(fake, onReaderTap = {}) }

        onNodeWithContentDescription("Bubble 1: Hey", useUnmergedTree = true).performClick()
        onNodeWithText("Bubble 1").assertIsDisplayed()
    }

    @Test
    fun copy_copiesTheTranslation_andSaysSo() = runComposeUiTest {
        val fake = FakeTranslation(enabled = true).apply { state("p2").value = done() }
        val copied = mutableListOf<String>()
        setContent { BubbleSheetContent(fake, BubbleRef("p2", 1), onClose = {}, copyText = { copied += it }) }

        onNodeWithText("Copy").performClick()
        assertEquals(listOf("Wait"), copied)
        onNodeWithText("Copied").assertIsDisplayed()
    }

    @Test
    fun editSave_callsTheController_andCloses() = runComposeUiTest {
        val fake = FakeTranslation(enabled = true).apply { state("p2").value = done() }
        var closed = 0
        setContent { BubbleSheetContent(fake, BubbleRef("p2", 1), onClose = { closed++ }, copyText = {}) }

        onNodeWithText("Edit").performClick()
        onNodeWithTag(BUBBLE_EDIT_FIELD_TAG).performTextReplacement("  Hold it!  ")
        onNodeWithText("Save").performClick()
        assertEquals(listOf("edit:p2:1:Hold it!"), fake.calls.filter { it.startsWith("edit") })
        assertEquals(1, closed)
    }

    @Test
    fun editSave_empty_restoresAnEditedBubble() = runComposeUiTest {
        val edited = bubbles.mapIndexed { i, b -> if (i == 1) b.copy(edit = "Mine") else b }
        val fake = FakeTranslation(enabled = true).apply { state("p2").value = done(edited) }
        setContent { BubbleSheetContent(fake, BubbleRef("p2", 1), onClose = {}, copyText = {}) }

        onNodeWithText("English · edited").assertIsDisplayed()
        onNodeWithText("Mine").assertIsDisplayed()
        onNodeWithText("Edit").performClick()
        onNodeWithTag(BUBBLE_EDIT_FIELD_TAG).performTextReplacement("")
        onNodeWithText("Save").performClick()
        assertEquals(listOf("edit:p2:1:null"), fake.calls.filter { it.startsWith("edit") })
    }

    @Test
    fun editCancel_changesNothing() = runComposeUiTest {
        val fake = FakeTranslation(enabled = true).apply { state("p2").value = done() }
        setContent { BubbleSheetContent(fake, BubbleRef("p2", 1), onClose = {}, copyText = {}) }

        onNodeWithText("Edit").performClick()
        onNodeWithTag(BUBBLE_EDIT_FIELD_TAG).performTextReplacement("Nope")
        onNodeWithText("Cancel").performClick()
        onNodeWithText("Wait").assertIsDisplayed()
        assertEquals(emptyList(), fake.calls.filter { it.startsWith("edit") })
    }

    @Test
    fun retranslate_callsTheController_andCloses() = runComposeUiTest {
        val fake = FakeTranslation(enabled = true).apply { state("p2").value = done() }
        var closed = 0
        setContent { BubbleSheetContent(fake, BubbleRef("p2", 0), onClose = { closed++ }, copyText = {}) }

        onNodeWithText("Retranslate").performClick()
        assertEquals(listOf("retranslate:p2:0"), fake.calls.filter { it.startsWith("retranslate") })
        assertEquals(1, closed)
    }

    @Test
    fun sheetCloses_whenTranslationTurnsOff() = runComposeUiTest {
        val fake = FakeTranslation(enabled = true).apply { state("p2").value = done() }
        var closed = 0
        setContent { BubbleSheetContent(fake, BubbleRef("p2", 0), onClose = { closed++ }, copyText = {}) }

        fake.enabled.value = false
        waitForIdle()
        assertEquals(1, closed)
    }

    @Test
    fun retranslateFailure_showsTheChip() = runComposeUiTest {
        val fake = FakeTranslation(enabled = true).apply {
            state("p2").value = done()
            work("p2").value = BubbleWork(0, "Couldn't retranslate this bubble.")
        }
        setContent { TranslateStatusChip(fake, pages = listOf("p0", "p1", "p2"), currentPage = 2) }
        onNodeWithText("Couldn't retranslate this bubble.").assertIsDisplayed()
    }

    @Test
    fun changedBubbles_onlyTheEditedOne_orAllForAnotherTarget() {
        val edited = done(bubbles.mapIndexed { i, b -> if (i == 1) b.copy(edit = "Mine") else b })
        assertEquals(setOf(1), changedBubbles(done(), edited))
        assertNull(changedBubbles(null, edited))
        val spanish = PageStage.Done(done().result.copy(targetLang = "es"), "/r-es.png", "/c.png")
        assertNull(changedBubbles(done(), spanish))
    }
}
