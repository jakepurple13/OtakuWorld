package com.programmersbox.manga.shared.pageeditor

import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class PageEditorUiTest {

    private fun whiteImage(): ImageBitmap {
        val image = ImageBitmap(200, 300)
        Canvas(image).drawRect(0f, 0f, 200f, 300f, Paint().apply { color = Color.White })
        return image
    }

    private fun ComposeUiTest.showEditor(
        onClose: () -> Unit = {},
        modifier: Modifier = Modifier,
        state: PageEditorState? = null,
    ) {
        val image = whiteImage()
        val editorState = state ?: PageEditorState(IntSize(image.width, image.height))
        setContent {
            PageEditor(
                modifier = modifier,
                state = editorState,
                image = image,
                pageNumber = 3,
                onSave = {},
                onShare = {},
                shareLabel = "Share",
                onClose = onClose,
            )
        }
    }

    private fun ComposeUiTest.drawStroke() {
        onNodeWithTag("editor_canvas").performTouchInput {
            swipe(Offset(width * 0.3f, height * 0.5f), Offset(width * 0.7f, height * 0.5f))
        }
    }

    @Test
    fun undo_disabled_until_edit() = runComposeUiTest {
        showEditor()
        onNodeWithTag("editor_undo").assertIsNotEnabled()
        drawStroke()
        onNodeWithTag("editor_undo").assertIsEnabled()
        onNodeWithText("1 edit", substring = true).assertExists()
    }

    @Test
    fun close_without_edits_calls_onClose_directly() = runComposeUiTest {
        var closed = 0
        showEditor(onClose = { closed++ })
        onNodeWithTag("editor_close").performClick()
        assertEquals(1, closed)
        onNodeWithTag("discard_confirm").assertDoesNotExist()
    }

    @Test
    fun close_with_edits_asks_then_discards() = runComposeUiTest {
        var closed = 0
        showEditor(onClose = { closed++ })
        drawStroke()
        onNodeWithTag("editor_close").performClick()
        onNodeWithTag("discard_confirm").assertExists()
        assertEquals(0, closed)
        onNodeWithTag("discard_confirm").performClick()
        assertEquals(1, closed)
    }

    @Test
    fun keep_editing_keeps_edits() = runComposeUiTest {
        var closed = 0
        showEditor(onClose = { closed++ })
        drawStroke()
        onNodeWithTag("editor_close").performClick()
        onNodeWithTag("discard_keep").performClick()
        onNodeWithTag("discard_confirm").assertDoesNotExist()
        assertEquals(0, closed)
        onNodeWithTag("editor_undo").assertIsEnabled()
        onNodeWithText("1 edit", substring = true).assertExists()
    }

    @Test
    fun crop_aspect_square_then_apply_updates_subtitle() = runComposeUiTest {
        showEditor()
        onNodeWithTag("tool_Crop").performClick()
        onNodeWithTag("aspect_Square").performClick()
        onNodeWithTag("crop_apply").performClick()
        onNodeWithText("200×200", substring = true).assertExists()
    }

    @Test
    fun compact_phone_width_shows_every_tool_and_blur_draws() = runComposeUiTest {
        showEditor(modifier = Modifier.size(360.dp, 740.dp))
        val widths = EditorTool.entries.map { tool ->
            val bounds = onNodeWithTag("tool_${tool.name}").assertIsDisplayed().getUnclippedBoundsInRoot()
            assertTrue(bounds.right <= 360.dp, "tool_${tool.name} ends at ${bounds.right}, past 360.dp")
            bounds.right - bounds.left
        }
        // Every tool gets an equal share; without it the last tool (Blur) is squeezed.
        widths.forEach { assertTrue(abs(it.value - widths.first().value) <= 1.5f, "unequal tool widths $widths") }
        assertTrue(widths.first() >= 44.dp, "tools too narrow: $widths")
        onNodeWithTag("tool_Blur").performClick()
        onNodeWithTag("editor_canvas").performTouchInput {
            swipe(Offset(width * 0.3f, height * 0.3f), Offset(width * 0.7f, height * 0.6f))
        }
        onNodeWithText("1 edit", substring = true).assertExists()
    }

    @Test
    fun shortcuts_work_after_using_text_field() = runComposeUiTest {
        val state = PageEditorState(IntSize(200, 300))
        showEditor(state = state)
        onNodeWithTag("tool_Text").performClick()
        onNodeWithTag("editor_text").performTextInput("!")
        // A touch tap on a tool takes no focus on Android (desktop tests run in keyboard input mode, where the
        // click would focus the tool button), so switch through state to mirror the phone case.
        runOnIdle { state.selectTool(EditorTool.Pen) }
        onNodeWithTag("page_editor").performKeyInput { pressKey(Key.X) }
        assertEquals(EditorTool.Eraser, state.tool)
        onNodeWithTag("tool_Eraser").assertIsSelected()
    }

    @Test
    fun compact_size_button_opens_vertical_slider_popup() = runComposeUiTest {
        val state = PageEditorState(IntSize(200, 300))
        showEditor(modifier = Modifier.size(360.dp, 740.dp), state = state)
        val bounds = onNodeWithTag("size_button").assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue(bounds.left >= 0.dp && bounds.right <= 360.dp, "size_button spans ${bounds.left}..${bounds.right}")
        onNodeWithTag("size_popup").assertDoesNotExist()

        onNodeWithTag("size_button").performClick()
        onNodeWithTag("size_popup").assertExists()
        onNodeWithTag("size_slider").performSemanticsAction(SemanticsActions.SetProgress) { it(12f) }
        runOnIdle { assertEquals(12f, state.size) }
        onNodeWithTag("size_button").assertTextContains("12")

        onNodeWithTag("size_button").performClick()
        onNodeWithTag("size_popup").assertDoesNotExist()
    }

    @Test
    fun compact_size_slider_top_is_biggest() = runComposeUiTest {
        val state = PageEditorState(IntSize(200, 300))
        showEditor(modifier = Modifier.size(360.dp, 740.dp), state = state)
        onNodeWithTag("size_button").performClick()
        onNodeWithTag("size_slider").performTouchInput { swipe(Offset(centerX, centerY), Offset(centerX, 1f)) }
        runOnIdle { assertTrue(state.size > 15f, "drag to the top gave size ${state.size}") }
    }

    @Test
    fun compact_eraser_and_text_use_size_button() = runComposeUiTest {
        showEditor(modifier = Modifier.size(360.dp, 740.dp))
        onNodeWithTag("tool_Eraser").performClick()
        onNodeWithText("Erases your marks only", substring = true).assertExists()
        onNodeWithTag("size_button").assertExists()
        onNodeWithTag("tool_Text").performClick()
        onNodeWithTag("editor_text").assertExists()
        onNodeWithTag("size_button").assertExists()
    }

    @Test
    fun wide_layout_keeps_horizontal_slider() = runComposeUiTest {
        showEditor(modifier = Modifier.size(1200.dp, 800.dp))
        onNodeWithTag("size_button").assertDoesNotExist()
        onNodeWithTag("size_slider").assertIsDisplayed()
    }

    @Test
    fun editorKeyAction_maps_spec_keys() {
        assertEquals(EditorKeyAction.SelectTool(EditorTool.Eraser), editorKeyAction(Key.X, meta = false, shift = false))
        assertEquals(EditorKeyAction.Redo, editorKeyAction(Key.Z, meta = true, shift = true))
        assertEquals(EditorKeyAction.ApplyCrop, editorKeyAction(Key.Enter, meta = false, shift = false))
        assertEquals(EditorKeyAction.Save, editorKeyAction(Key.S, meta = true, shift = false))
        assertNull(editorKeyAction(Key.Q, meta = false, shift = false))
    }
}
