package com.programmersbox.manga.shared.reader.translate

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import com.programmersbox.manga.pagetranslate.PageStage
import com.programmersbox.manga.pagetranslate.model.Bubble
import com.programmersbox.manga.pagetranslate.model.PageResult
import com.programmersbox.manga.shared.reader.readerKeys
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import com.programmersbox.manga.pagetranslate.model.Box as PageBox

@OptIn(ExperimentalTestApi::class)
class BubblePanelUiTest {
    private fun bubble(i: Int, source: String, translation: String, edit: String? = null, keep: Boolean = false, balloon: Boolean = true) =
        Bubble(
            id = i,
            text = PageBox(10f, 10f + i * 4, 40f, 12f + i * 4),
            balloon = if (balloon) PageBox(5f, 5f + i * 4, 45f, 14f + i * 4) else null,
            isSfx = false,
            vertical = false,
            source = source,
            translation = translation,
            edit = edit,
            keepOriginal = keep,
        )

    private val bubbles = listOf(
        bubble(0, "おい", "Hey"),
        bubble(1, "待て", "Wait", edit = "Stop"),
        bubble(2, "ドン", "Boom", balloon = false),
    )

    /** Bubble 1 left as art. */
    private fun withKept() = bubbles.toMutableList().also { it[1] = it[1].copy(keepOriginal = true) }

    private fun done(bubbles: List<Bubble> = this.bubbles) =
        PageStage.Done(PageResult("p0", 100, 100, "ja", "en", bubbles), "/r.png", "/c.png")

    private fun hasHoverHighlight(on: Boolean) = SemanticsMatcher.expectValue(BubbleRowHighlightKey, on)

    @Composable
    private fun Panel(fake: FakeTranslation, hovered: BubbleRef? = null, onHover: (BubbleRef?) -> Unit = {}, onEditingChange: (Boolean) -> Unit = {}) {
        BubblePanel(
            translation = fake,
            url = "p0",
            hovered = hovered,
            onHover = onHover,
            onEditingChange = onEditingChange,
            modifier = Modifier.width(320.dp).height(400.dp),
        )
    }

    @Test
    fun rows_listBubbles_numberedByIndex_keptOnesGrey() = runComposeUiTest {
        val fake = FakeTranslation(enabled = true).apply { state("p0").value = done(withKept()) }
        setContent { Panel(fake) }

        onNodeWithText("Bubbles on this page").assertIsDisplayed()
        onNodeWithText("Double-click a translation to edit it.").assertIsDisplayed()
        (0..2).forEach { onNodeWithTag(BUBBLE_ROW_TAG + it).assertIsDisplayed() }
        (1..3).forEach { onNodeWithText("$it", useUnmergedTree = true).assertIsDisplayed() }
        onNodeWithTag(BUBBLE_KEPT_CHIP_TAG + 1, useUnmergedTree = true).assertIsDisplayed()
        onNodeWithTag(BUBBLE_KEPT_CHIP_TAG + 0, useUnmergedTree = true).assertDoesNotExist()
        onNodeWithText("Kept as art", useUnmergedTree = true).assertIsDisplayed()
        onNodeWithText("待て", useUnmergedTree = true).assertIsDisplayed()
        onNodeWithText("Hey", useUnmergedTree = true).assertIsDisplayed()
        onNodeWithText("ドン · outside bubbles", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun rows_editedBubble_saysSo() = runComposeUiTest {
        val fake = FakeTranslation(enabled = true).apply { state("p0").value = done() }
        setContent { Panel(fake) }

        onNodeWithText("Stop · edited", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun notDone_showsStageLine() = runComposeUiTest {
        val fake = FakeTranslation(enabled = true).apply { state("p0").value = PageStage.Finding }
        setContent { Panel(fake) }
        onNodeWithText("Translating this page…").assertIsDisplayed()

        fake.state("p0").value = PageStage.NoText
        waitForIdle()
        onNodeWithText("No text on this page").assertIsDisplayed()

        fake.state("p0").value = PageStage.Failed("Couldn't read this page")
        waitForIdle()
        onNodeWithText("Couldn't read this page").assertIsDisplayed()
    }

    @Test
    fun noReader_addAReaderOpensSettings() = runComposeUiTest {
        val fake = FakeTranslation(enabled = true).apply { state("p0").value = PageStage.NoReader("ko") }
        var added = 0
        setContent {
            BubblePanel(fake, url = "p0", hovered = null, onHover = {}, onEditingChange = {}, onAddReader = { added++ })
        }
        onNodeWithText("No reader for Korean").assertIsDisplayed()
        onNodeWithText("Add a reader").performClick()
        assertEquals(1, added)
    }

    @Test
    fun hoverRow_reportsBubble_andExitClears() = runComposeUiTest {
        val fake = FakeTranslation(enabled = true).apply { state("p0").value = done() }
        val reports = mutableListOf<BubbleRef?>()
        setContent { Panel(fake, onHover = { reports += it }) }

        onNodeWithTag(BUBBLE_ROW_TAG + 2).performMouseInput {
            enter(center)
            exit()
        }
        waitForIdle()
        assertEquals(listOf(BubbleRef("p0", 2), null), reports)
    }

    @Test
    fun hoveredFromPage_highlightsRow_andScrollsToIt() = runComposeUiTest {
        val many = (0 until 20).map { bubble(it, "原文$it", "Line $it") }
        val fake = FakeTranslation(enabled = true).apply { state("p0").value = done(many) }
        var hovered by mutableStateOf<BubbleRef?>(null)
        setContent { Panel(fake, hovered = hovered) }

        onNodeWithTag(BUBBLE_ROW_TAG + 19).assertDoesNotExist()
        hovered = BubbleRef("p0", 19)
        waitForIdle()
        onNodeWithTag(BUBBLE_ROW_TAG + 19).assertIsDisplayed().assert(hasHoverHighlight(true))
        onNodeWithTag(BUBBLE_ROW_TAG + 18).assert(hasHoverHighlight(false))
    }

    @Test
    fun doubleClick_editsInPlace_enterSaves_viaEditBubble() = runComposeUiTest {
        val fake = FakeTranslation(enabled = true).apply { state("p0").value = done() }
        val editing = mutableListOf<Boolean>()
        setContent { Panel(fake, onEditingChange = { editing += it }) }

        onNodeWithTag(BUBBLE_ROW_TAG + 1).performMouseInput { doubleClick() }
        onNodeWithTag(BUBBLE_PANEL_FIELD_TAG).assertIsDisplayed().assert(hasText("Stop"))
        assertEquals(true, editing.last())
        onNodeWithTag(BUBBLE_PANEL_FIELD_TAG).performTextReplacement("NEW TEXT")
        onNodeWithTag(BUBBLE_PANEL_FIELD_TAG).performKeyInput { pressKey(Key.Enter) }

        assertEquals(listOf("edit:p0:1:NEW TEXT"), fake.calls.filter { it.startsWith("edit") })
        onNodeWithTag(BUBBLE_PANEL_FIELD_TAG).assertDoesNotExist()
        assertEquals(false, editing.last())
    }

    @Test
    fun edit_pageStopsBeingDone_closesTheField_andSavesNothing() = runComposeUiTest {
        val fake = FakeTranslation(enabled = true).apply { state("p0").value = done() }
        val editing = mutableListOf<Boolean>()
        setContent { Panel(fake, onEditingChange = { editing += it }) }

        onNodeWithTag(BUBBLE_ROW_TAG + 1).performMouseInput { doubleClick() }
        onNodeWithTag(BUBBLE_PANEL_FIELD_TAG).performTextReplacement("DRAFT")
        assertEquals(true, editing.last())

        fake.state("p0").value = PageStage.Translating(emptyList(), 1, 1, done = 0, total = 1)
        waitForIdle()
        assertEquals(false, editing.last())
        // Done again: the field stays closed and the draft went nowhere.
        fake.state("p0").value = done()
        waitForIdle()
        onNodeWithTag(BUBBLE_PANEL_FIELD_TAG).assertDoesNotExist()
        assertEquals(emptyList(), fake.calls.filter { it.startsWith("edit") })
    }

    @Test
    fun edit_newBubbleSet_closesTheField() = runComposeUiTest {
        val fake = FakeTranslation(enabled = true).apply { state("p0").value = done() }
        val editing = mutableListOf<Boolean>()
        setContent { Panel(fake, onEditingChange = { editing += it }) }

        onNodeWithTag(BUBBLE_ROW_TAG + 1).performMouseInput { doubleClick() }
        onNodeWithTag(BUBBLE_PANEL_FIELD_TAG).assertIsDisplayed()
        assertEquals(true, editing.last())
        // A new reading of the page with other bubbles.
        fake.state("p0").value = done(bubbles.map { it.copy(text = it.text.copy(left = it.text.left + 1f)) })
        waitForIdle()
        onNodeWithTag(BUBBLE_PANEL_FIELD_TAG).assertDoesNotExist()
        assertEquals(false, editing.last())
        assertEquals(emptyList(), fake.calls.filter { it.startsWith("edit") })
    }

    @Test
    fun edit_escCancels_andCallsNothing() = runComposeUiTest {
        val fake = FakeTranslation(enabled = true).apply { state("p0").value = done() }
        setContent { Panel(fake) }

        onNodeWithTag(BUBBLE_ROW_TAG + 1).performMouseInput { doubleClick() }
        onNodeWithTag(BUBBLE_PANEL_FIELD_TAG).performTextReplacement("NEW TEXT")
        onNodeWithTag(BUBBLE_PANEL_FIELD_TAG).performKeyInput { pressKey(Key.Escape) }

        onNodeWithTag(BUBBLE_PANEL_FIELD_TAG).assertDoesNotExist()
        assertEquals(emptyList(), fake.calls.filter { it.startsWith("edit") })
    }

    @Test
    fun edit_emptyEnter_restores() = runComposeUiTest {
        val fake = FakeTranslation(enabled = true).apply { state("p0").value = done() }
        setContent { Panel(fake) }

        onNodeWithTag(BUBBLE_ROW_TAG + 1).performMouseInput { doubleClick() }
        onNodeWithTag(BUBBLE_PANEL_FIELD_TAG).performTextReplacement("  ")
        onNodeWithTag(BUBBLE_PANEL_FIELD_TAG).performKeyInput { pressKey(Key.Enter) }

        assertEquals(listOf("edit:p0:1:null"), fake.calls.filter { it.startsWith("edit") })
    }

    @Test
    fun edit_unchangedEnter_callsNothing() = runComposeUiTest {
        val fake = FakeTranslation(enabled = true).apply { state("p0").value = done() }
        setContent { Panel(fake) }

        onNodeWithTag(BUBBLE_ROW_TAG + 1).performMouseInput { doubleClick() }
        onNodeWithTag(BUBBLE_PANEL_FIELD_TAG).performKeyInput { pressKey(Key.Enter) }

        onNodeWithTag(BUBBLE_PANEL_FIELD_TAG).assertDoesNotExist()
        assertEquals(emptyList(), fake.calls.filter { it.startsWith("edit") })
    }

    @Test
    fun readerKeys_disabledWhileEditing() = runComposeUiTest {
        val fake = FakeTranslation(enabled = true).apply { state("p0").value = done() }
        val readerKeys = mutableListOf<Key>()
        val focus = FocusRequester()
        setContent {
            var editing by remember { mutableStateOf(false) }
            // The reader: its key handling sits above the panel, as the Scaffold's does.
            Box(
                Modifier
                    .readerKeys({ !editing }) { event ->
                        if (event.type == KeyEventType.KeyDown) readerKeys += event.key
                        true
                    }
                    .focusRequester(focus)
                    .focusable()
                    .testTag("reader")
            ) {
                BubblePanel(
                    translation = fake,
                    url = "p0",
                    hovered = null,
                    onHover = {},
                    onEditingChange = {
                        editing = it
                        if (!it) focus.requestFocus()
                    },
                    modifier = Modifier.width(320.dp).fillMaxHeight(),
                )
            }
        }
        runOnIdle { focus.requestFocus() }

        onNodeWithTag(BUBBLE_ROW_TAG + 1).performMouseInput { doubleClick() }
        onNodeWithTag(BUBBLE_PANEL_FIELD_TAG).performKeyInput {
            pressKey(Key.T)
            pressKey(Key.Spacebar)
            pressKey(Key.DirectionRight)
        }
        onNodeWithTag(BUBBLE_PANEL_FIELD_TAG).assertExists()
        onNodeWithTag(BUBBLE_PANEL_FIELD_TAG).performKeyInput { pressKey(Key.Escape) }
        onNodeWithTag(BUBBLE_PANEL_FIELD_TAG).assertDoesNotExist()
        assertEquals(emptyList(), readerKeys)

        onNodeWithTag("reader").performKeyInput { pressKey(Key.T) }
        assertEquals(listOf(Key.T), readerKeys)
    }

    @Test
    fun noUrl_showsNothing() = runComposeUiTest {
        val fake = FakeTranslation(enabled = true)
        setContent {
            BubblePanel(fake, url = null, hovered = null, onHover = {}, onEditingChange = {}, modifier = Modifier.width(320.dp).height(400.dp))
        }
        onNodeWithTag(BUBBLE_ROW_TAG + 0).assertDoesNotExist()
        assertNull(fake.calls.firstOrNull { it.startsWith("pageState") })
    }

    @Test
    fun keptRow_doubleClick_opensNoField() = runComposeUiTest {
        val fake = FakeTranslation(enabled = true).apply { state("p0").value = done(withKept()) }
        val editing = mutableListOf<Boolean>()
        setContent { Panel(fake, onEditingChange = { editing += it }) }

        onNodeWithTag(BUBBLE_ROW_TAG + 1).performMouseInput { doubleClick() }
        waitForIdle()
        onNodeWithTag(BUBBLE_PANEL_FIELD_TAG).assertDoesNotExist()
        assertEquals(false, editing.contains(true))
    }

    @Test
    fun keptRow_hover_reportsNoBubble_andIsNotHighlighted() = runComposeUiTest {
        val fake = FakeTranslation(enabled = true).apply { state("p0").value = done(withKept()) }
        val reports = mutableListOf<BubbleRef?>()
        setContent { Panel(fake, hovered = BubbleRef("p0", 1), onHover = { reports += it }) }

        onNodeWithTag(BUBBLE_ROW_TAG + 1).performMouseInput {
            enter(center)
            exit()
        }
        waitForIdle()
        assertEquals(emptyList(), reports)
        onNodeWithTag(BUBBLE_ROW_TAG + 1).assert(hasHoverHighlight(false))
    }
}
