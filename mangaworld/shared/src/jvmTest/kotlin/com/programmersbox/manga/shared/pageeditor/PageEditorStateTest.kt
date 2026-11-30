package com.programmersbox.manga.shared.pageeditor

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.IntSize
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PageEditorStateTest {
    private fun state() = PageEditorState(IntSize(800, 1200))

    @Test
    fun stroke_commits_and_undoes() {
        val s = state()
        s.begin(Offset(1f, 1f)); s.extend(Offset(5f, 5f)); s.end()
        assertEquals(1, s.editCount)
        assertTrue(s.canUndo)
        s.undo()
        assertEquals(0, s.editCount)
        assertTrue(s.canRedo)
    }

    @Test
    fun new_edit_clears_redo() {
        val s = state()
        s.placeText(Offset(1f, 1f)); s.undo(); s.placeText(Offset(2f, 2f))
        assertFalse(s.canRedo)
    }

    @Test
    fun tiny_blur_is_discarded() {
        val s = state()
        s.selectTool(EditorTool.Blur); s.begin(Offset(10f, 10f)); s.extend(Offset(13f, 40f)); s.end()
        assertEquals(0, s.editCount)
    }

    @Test
    fun blur_rect_is_normalized() {
        val s = state()
        s.selectTool(EditorTool.Blur); s.begin(Offset(100f, 100f)); s.extend(Offset(20f, 30f)); s.end()
        assertEquals(Rect(20f, 30f, 100f, 100f), (s.ops.single() as EditOp.Blur).rect)
    }

    @Test
    fun leaving_crop_applies_draft() {
        val s = state()
        s.selectTool(EditorTool.Crop); s.selectAspect(CropAspect.Square); s.selectTool(EditorTool.Pen)
        assertEquals(Rect(0f, 200f, 800f, 1000f), s.crop)
        assertEquals(1, s.editCount)
        assertNull(s.cropDraft)
    }

    @Test
    fun unchanged_crop_adds_no_op() {
        val s = state()
        s.selectTool(EditorTool.Crop); s.applyCrop()
        assertEquals(0, s.editCount)
    }

    @Test
    fun undo_in_crop_mode_discards_draft() {
        val s = state()
        s.placeText(Offset(1f, 1f)); s.selectTool(EditorTool.Crop); s.selectAspect(CropAspect.Wide); s.undo()
        assertEquals(0, s.editCount)
        assertEquals(Rect(0f, 0f, 800f, 1200f), s.crop)
    }

    @Test
    fun crop_is_undoable() {
        val s = state()
        s.selectTool(EditorTool.Crop); s.selectAspect(CropAspect.Square); s.applyCrop(); s.undo()
        assertEquals(Rect(0f, 0f, 800f, 1200f), s.crop)
    }

    @Test
    fun redo_in_crop_mode_resyncs_draft() {
        val s = state()
        s.selectTool(EditorTool.Crop); s.selectAspect(CropAspect.Square); s.applyCrop()
        val cropped = s.crop
        s.undo()
        s.selectTool(EditorTool.Crop)
        s.redo()
        assertEquals(cropped, s.cropDraft)
        s.selectTool(EditorTool.Pen)
        assertEquals(cropped, s.crop)
        assertEquals(1, s.editCount)
    }

    @Test
    fun blank_text_is_not_placed() {
        val s = state()
        s.text = "   "
        s.placeText(Offset(1f, 1f))
        assertEquals(0, s.editCount)
    }

    @Test
    fun size_scale_converts_tool_size_to_image_px() {
        val s = state()
        s.begin(Offset(1f, 1f), sizeScale = 10f); s.extend(Offset(5f, 5f)); s.end()
        assertEquals(60f, (s.ops.last() as EditOp.Stroke).size)
        s.selectTool(EditorTool.Arrow)
        s.begin(Offset(1f, 1f), sizeScale = 0.5f); s.extend(Offset(50f, 50f)); s.end()
        assertEquals(3f, (s.ops.last() as EditOp.Arrow).size)
        s.placeText(Offset(1f, 1f), sizeScale = 2f)
        assertEquals(12f, (s.ops.last() as EditOp.Text).size)
    }

    @Test
    fun defaults_match_spec() {
        val s = state()
        assertEquals(EditorTool.Pen, s.tool)
        assertEquals(Color(0xFFFF4D4F), s.color)
        assertEquals(6f, s.size)
        assertEquals("NO WAY", s.text)
    }
}
