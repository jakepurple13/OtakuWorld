package com.programmersbox.manga.shared.pageeditor

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.IntSize

private const val MIN_BLUR_SIDE = 6f

@Stable
class PageEditorState(val imageSize: IntSize) {
    private val opList = mutableStateListOf<EditOp>()
    private val redoList = mutableStateListOf<EditOp>()
    private val fullRect = Rect(0f, 0f, imageSize.width.toFloat(), imageSize.height.toFloat())

    val ops: List<EditOp> get() = opList
    val canUndo: Boolean get() = opList.isNotEmpty()
    val canRedo: Boolean get() = redoList.isNotEmpty()
    val editCount: Int get() = opList.size

    var tool by mutableStateOf(EditorTool.Pen)
        private set
    var color by mutableStateOf(Color(0xFFFF4D4F))
    var size by mutableStateOf(6f)
    var text by mutableStateOf("NO WAY")
    var aspect by mutableStateOf(CropAspect.Free)
        private set

    /** Non-null only while [tool] is [EditorTool.Crop]. */
    var cropDraft by mutableStateOf<Rect?>(null)

    val crop: Rect
        get() = opList.lastOrNull { it is EditOp.Crop }.let { (it as? EditOp.Crop)?.rect ?: fullRect }

    var inProgress by mutableStateOf<EditOp?>(null)
        private set

    private var dragStart: Offset = Offset.Zero

    fun selectTool(tool: EditorTool) {
        if (tool == this.tool) return
        inProgress = null
        if (this.tool == EditorTool.Crop) {
            applyCrop()
            cropDraft = null
        }
        this.tool = tool
        if (tool == EditorTool.Crop) cropDraft = crop
    }

    fun selectAspect(aspect: CropAspect) {
        this.aspect = aspect
        val ratio = aspect.ratio(imageSize) ?: return
        if (cropDraft != null) cropDraft = centeredCrop(imageSize, ratio)
    }

    fun resetCrop() {
        aspect = CropAspect.Free
        cropDraft = fullRect
    }

    fun applyCrop() {
        val draft = cropDraft?.snapToPixels(imageSize) ?: return
        if (draft.totalDifference(crop) > 1f) commit(EditOp.Crop(draft))
    }

    /**
     * Starts a stroke, arrow or blur at [point] (image px). [size] is in screen dp; [sizeScale]
     * (image px per dp at the current view scale) converts it, so the op stores image px.
     */
    fun begin(point: Offset, sizeScale: Float = 1f) {
        dragStart = point
        inProgress = when (tool) {
            EditorTool.Pen, EditorTool.Marker, EditorTool.Eraser ->
                EditOp.Stroke(tool, color, size * sizeScale, listOf(point))

            EditorTool.Arrow -> EditOp.Arrow(point, point, color, size * sizeScale)
            EditorTool.Blur -> EditOp.Blur(Rect(point, point))
            EditorTool.Text, EditorTool.Crop -> null
        }
    }

    fun extend(point: Offset) {
        inProgress = when (val op = inProgress) {
            is EditOp.Stroke -> op.copy(points = op.points + point)
            is EditOp.Arrow -> op.copy(end = point)
            is EditOp.Blur -> EditOp.Blur(Rect(dragStart, point).normalized())
            else -> op
        }
    }

    fun end() {
        val op = inProgress ?: return
        inProgress = null
        if (op is EditOp.Blur && (op.rect.width < MIN_BLUR_SIDE || op.rect.height < MIN_BLUR_SIDE)) return
        commit(op)
    }

    /** Places [text] at [point] (image px); [sizeScale] converts [size] as in [begin]. */
    fun placeText(point: Offset, sizeScale: Float = 1f) {
        if (text.isBlank()) return
        commit(EditOp.Text(point, text, color, size * sizeScale))
    }

    fun undo() {
        if (tool == EditorTool.Crop) {
            cropDraft = null
            inProgress = null
            tool = EditorTool.Pen
        }
        if (opList.isEmpty()) return
        redoList.add(opList.removeAt(opList.lastIndex))
    }

    fun redo() {
        if (redoList.isEmpty()) return
        opList.add(redoList.removeAt(redoList.lastIndex))
        // Keep the draft on the redone crop, or leaving Crop would commit the stale draft over it
        if (tool == EditorTool.Crop) cropDraft = crop
    }

    private fun commit(op: EditOp) {
        opList.add(op)
        redoList.clear()
    }

    private fun Rect.normalized() = Rect(
        minOf(left, right), minOf(top, bottom), maxOf(left, right), maxOf(top, bottom)
    )
}
