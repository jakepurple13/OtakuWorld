package com.programmersbox.manga.shared.pageeditor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

private val CanvasPadding = 16.dp
private val HandleTouch = 24.dp
private val HandleLength = 16.dp
private val ScrimColor = Color.Black.copy(alpha = 0.62f)
private val GridColor = Color.White.copy(alpha = 0.5f)
private val LabelStyle = TextStyle(color = Color.White, fontSize = 12.sp)
private val LabelBackground = Color.Black.copy(alpha = 0.6f)

private enum class CropDrag { Corner, Move }

/** Image-space region shown: the full page while cropping, otherwise the applied crop. */
private fun PageEditorState.visibleSource(): Rect =
    if (tool == EditorTool.Crop) Rect(0f, 0f, imageSize.width.toFloat(), imageSize.height.toFloat()) else crop

/** [src] scaled to fit inside [box] minus [padding], centered. */
internal fun fitRect(src: Rect, box: Size, padding: Float): Rect {
    val availW = (box.width - padding * 2).coerceAtLeast(1f)
    val availH = (box.height - padding * 2).coerceAtLeast(1f)
    val scale = min(availW / src.width, availH / src.height)
    val w = src.width * scale
    val h = src.height * scale
    val left = (box.width - w) / 2f
    val top = (box.height - h) / 2f
    return Rect(left, top, left + w, top + h)
}

private fun Rect.toView(src: Rect, dest: Rect): Rect {
    val s = dest.width / src.width
    return Rect(
        dest.left + (left - src.left) * s,
        dest.top + (top - src.top) * s,
        dest.left + (right - src.left) * s,
        dest.top + (bottom - src.top) * s,
    )
}

private fun Offset.toImage(src: Rect, dest: Rect): Offset = Offset(
    src.left + (x - dest.left) / dest.width * src.width,
    src.top + (y - dest.top) / dest.height * src.height,
)

@Composable
internal fun EditorCanvas(
    image: ImageBitmap,
    state: PageEditorState,
    modifier: Modifier = Modifier,
) {
    val textMeasurer = rememberTextMeasurer()
    val blurCache = remember(image) { BlurCache() }
    // Marks only (no blurs or crops), redrawn over a live blur preview so they stay visible during the drag.
    val marks by remember(state) {
        derivedStateOf { state.ops.filter { it !is EditOp.Blur && it !is EditOp.Crop } }
    }

    Canvas(
        modifier = modifier
            .testTag("editor_canvas")
            .pointerInput(state, state.tool) { editorGestures(state, CanvasPadding.toPx(), HandleTouch.toPx()) }
    ) {
        val src = state.visibleSource()
        val dest = fitRect(src, size, CanvasPadding.toPx())
        inset(dest.left, dest.top, size.width - dest.right, size.height - dest.bottom) {
            when (val live = state.inProgress) {
                null -> drawEdits(image, state.ops, src, textMeasurer, blurCache)
                is EditOp.Blur -> {
                    drawEdits(image, state.ops, src, textMeasurer, blurCache)
                    // The live blur is drawn uncached so a drag does not add a cache entry per frame.
                    val r = live.rect.toView(src, Rect(Offset.Zero, size))
                    clipRect(r.left, r.top, r.right, r.bottom) {
                        drawEdits(image, listOf(live) + marks, src, textMeasurer, null)
                    }
                }

                // Strokes, arrows and text never touch the blur cache.
                else -> drawEdits(image, state.ops + live, src, textMeasurer, blurCache)
            }
        }
        if (state.tool == EditorTool.Crop) {
            state.cropDraft?.let { drawCropOverlay(it.toView(src, dest), it, textMeasurer) }
        }
    }
}

private suspend fun PointerInputScope.editorGestures(
    state: PageEditorState,
    padding: Float,
    handleTouch: Float,
) {
    fun dest(): Pair<Rect, Rect> {
        val src = state.visibleSource()
        return src to fitRect(src, Size(size.width.toFloat(), size.height.toFloat()), padding)
    }
    when (state.tool) {
        EditorTool.Crop -> {
            var mode: CropDrag? = null
            var corner = CropCorner.TopLeft
            var startRect = Rect.Zero
            var startPointer = Offset.Zero
            var pointer = Offset.Zero
            detectDragGestures(
                onDragStart = { down ->
                    val draft = state.cropDraft ?: return@detectDragGestures
                    val (src, dest) = dest()
                    val view = draft.toView(src, dest)
                    val corners = listOf(
                        CropCorner.TopLeft to view.topLeft,
                        CropCorner.TopRight to view.topRight,
                        CropCorner.BottomLeft to view.bottomLeft,
                        CropCorner.BottomRight to view.bottomRight,
                    )
                    val hit = corners.firstOrNull { (_, p) -> abs(p.x - down.x) <= handleTouch && abs(p.y - down.y) <= handleTouch }
                    startRect = draft
                    pointer = down
                    startPointer = down.toImage(src, dest)
                    mode = when {
                        hit != null -> CropDrag.Corner.also { corner = hit.first }
                        view.contains(down) -> CropDrag.Move
                        else -> null
                    }
                },
                onDragEnd = { mode = null },
                onDragCancel = { mode = null },
                onDrag = { change, amount ->
                    val m = mode ?: return@detectDragGestures
                    change.consume()
                    pointer += amount
                    val (src, dest) = dest()
                    val p = pointer.toImage(src, dest)
                    state.cropDraft = when (m) {
                        CropDrag.Corner -> dragCropCorner(startRect, corner, p, state.imageSize, state.aspect.ratio(state.imageSize))
                        CropDrag.Move -> moveCrop(startRect, p - startPointer, state.imageSize)
                    }
                },
            )
        }

        EditorTool.Text -> detectTapGestures { tap ->
            val (src, dest) = dest()
            state.placeText(tap.toImage(src, dest))
        }

        else -> detectDragGestures(
            onDragStart = { down ->
                val (src, dest) = dest()
                state.begin(down.toImage(src, dest))
            },
            onDragEnd = { state.end() },
            onDragCancel = { state.end() },
            onDrag = { change, _ ->
                change.consume()
                val (src, dest) = dest()
                state.extend(change.position.toImage(src, dest))
            },
        )
    }
}

private fun DrawScope.drawCropOverlay(view: Rect, draft: Rect, textMeasurer: TextMeasurer) {
    clipRect(view.left, view.top, view.right, view.bottom, clipOp = ClipOp.Difference) {
        drawRect(ScrimColor)
    }
    val thirdW = view.width / 3f
    val thirdH = view.height / 3f
    val grid = 1.dp.toPx()
    for (i in 1..2) {
        drawLine(GridColor, Offset(view.left + thirdW * i, view.top), Offset(view.left + thirdW * i, view.bottom), grid)
        drawLine(GridColor, Offset(view.left, view.top + thirdH * i), Offset(view.right, view.top + thirdH * i), grid)
    }
    val border = 2.dp.toPx()
    drawRect(Color.White, view.topLeft, view.size, style = Stroke(border))

    // L-shaped corner handles.
    val len = HandleLength.toPx()
    val thick = 4.dp.toPx()
    fun corner(p: Offset, dx: Float, dy: Float) {
        drawLine(Color.White, p, Offset(p.x + dx * len, p.y), thick)
        drawLine(Color.White, p, Offset(p.x, p.y + dy * len), thick)
    }
    corner(view.topLeft, 1f, 1f)
    corner(view.topRight, -1f, 1f)
    corner(view.bottomLeft, 1f, -1f)
    corner(view.bottomRight, -1f, -1f)

    val label = textMeasurer.measure("${draft.width.roundToInt()} × ${draft.height.roundToInt()}", LabelStyle)
    val pad = 6.dp.toPx()
    val labelTopLeft = Offset(
        view.left + (view.width - label.size.width) / 2f,
        view.top + pad * 2,
    )
    drawRect(
        LabelBackground,
        Offset(labelTopLeft.x - pad, labelTopLeft.y - pad / 2),
        Size(label.size.width + pad * 2, label.size.height + pad),
    )
    drawText(label, topLeft = labelTopLeft)
}
