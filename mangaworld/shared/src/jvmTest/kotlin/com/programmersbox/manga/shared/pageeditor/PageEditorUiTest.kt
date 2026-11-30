package com.programmersbox.manga.shared.pageeditor

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.test.swipe
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

@OptIn(ExperimentalTestApi::class)
class PageEditorUiTest {

    private fun whiteImage(): ImageBitmap {
        val image = ImageBitmap(200, 300)
        Canvas(image).drawRect(0f, 0f, 200f, 300f, Paint().apply { color = Color.White })
        return image
    }

    private fun ComposeUiTest.showEditor(onClose: () -> Unit = {}) {
        val image = whiteImage()
        setContent {
            PageEditor(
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
    fun editorKeyAction_maps_spec_keys() {
        assertEquals(EditorKeyAction.SelectTool(EditorTool.Eraser), editorKeyAction(Key.X, meta = false, shift = false))
        assertEquals(EditorKeyAction.Redo, editorKeyAction(Key.Z, meta = true, shift = true))
        assertEquals(EditorKeyAction.ApplyCrop, editorKeyAction(Key.Enter, meta = false, shift = false))
        assertEquals(EditorKeyAction.Save, editorKeyAction(Key.S, meta = true, shift = false))
        assertNull(editorKeyAction(Key.Q, meta = false, shift = false))
    }
}
