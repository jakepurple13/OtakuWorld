package com.programmersbox.manga.shared.pageeditor

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

private const val BlurBlock = 14f
private const val MarkerAlpha = 0.38f
private const val ArrowHalfAngle = 0.45f

/** Draws [image] with [ops] (Crop ops ignored) into this scope, mapping image-space [src] onto the scope's full size. */
fun DrawScope.drawEdits(image: ImageBitmap, ops: List<EditOp>, src: Rect, textMeasurer: TextMeasurer) {
    val scale = size.width / src.width
    translate(-src.left * scale, -src.top * scale) {
        scale(scale, scale, pivot = Offset.Zero) {
            drawImage(image)
            ops.forEach { if (it is EditOp.Blur) drawPixelated(image, it.rect) }
            val bounds = Rect(0f, 0f, image.width.toFloat(), image.height.toFloat())
            drawContext.canvas.saveLayer(bounds, Paint())
            ops.forEach { op ->
                when (op) {
                    is EditOp.Stroke -> drawStrokeOp(op)
                    is EditOp.Arrow -> drawArrowOp(op)
                    is EditOp.Text -> drawTextOp(op, textMeasurer)
                    is EditOp.Blur, is EditOp.Crop -> Unit
                }
            }
            drawContext.canvas.restore()
        }
    }
}

/** Full-resolution export of the cropped, edited page. */
fun renderEdited(
    image: ImageBitmap,
    ops: List<EditOp>,
    crop: Rect,
    textMeasurer: TextMeasurer,
    density: Density,
): ImageBitmap {
    val w = crop.width.toInt().coerceAtLeast(1)
    val h = crop.height.toInt().coerceAtLeast(1)
    val bitmap = ImageBitmap(w, h)
    CanvasDrawScope().draw(density, LayoutDirection.Ltr, Canvas(bitmap), Size(w.toFloat(), h.toFloat())) {
        drawEdits(image, ops, crop, textMeasurer)
    }
    return bitmap
}

private fun DrawScope.drawPixelated(image: ImageBitmap, rect: Rect) {
    val srcLeft = rect.left.toInt().coerceIn(0, image.width)
    val srcTop = rect.top.toInt().coerceIn(0, image.height)
    val srcW = (rect.right.toInt().coerceIn(0, image.width) - srcLeft)
    val srcH = (rect.bottom.toInt().coerceIn(0, image.height) - srcTop)
    if (srcW <= 0 || srcH <= 0) return
    val smallW = max(1, (srcW / BlurBlock).toInt().let { if (it * BlurBlock < srcW) it + 1 else it })
    val smallH = max(1, (srcH / BlurBlock).toInt().let { if (it * BlurBlock < srcH) it + 1 else it })
    val small = ImageBitmap(smallW, smallH)
    CanvasDrawScope().draw(this, layoutDirection, Canvas(small), Size(smallW.toFloat(), smallH.toFloat())) {
        drawImage(
            image,
            srcOffset = androidx.compose.ui.unit.IntOffset(srcLeft, srcTop),
            srcSize = IntSize(srcW, srcH),
            dstSize = IntSize(smallW, smallH),
            filterQuality = FilterQuality.Medium,
        )
    }
    clipRect(srcLeft.toFloat(), srcTop.toFloat(), (srcLeft + srcW).toFloat(), (srcTop + srcH).toFloat()) {
        drawImage(
            small,
            dstOffset = androidx.compose.ui.unit.IntOffset(srcLeft, srcTop),
            dstSize = IntSize(smallW * BlurBlock.toInt(), smallH * BlurBlock.toInt()),
            filterQuality = FilterQuality.None,
        )
    }
}

private fun DrawScope.drawStrokeOp(op: EditOp.Stroke) {
    val pts = op.points
    if (pts.isEmpty()) return
    val eraser = op.tool == EditorTool.Eraser
    val marker = op.tool == EditorTool.Marker
    val width = if (eraser || marker) op.size * 4f else op.size
    val color = if (eraser) Color.Black else op.color
    val alpha = if (marker) MarkerAlpha else 1f
    val blend = if (eraser) BlendMode.Clear else BlendMode.SrcOver
    if (pts.size == 1) {
        drawCircle(color, width / 2f, pts[0], alpha, blendMode = blend)
        return
    }
    val path = Path().apply {
        moveTo(pts[0].x, pts[0].y)
        for (i in 1 until pts.size - 1) {
            val mid = Offset((pts[i].x + pts[i + 1].x) / 2f, (pts[i].y + pts[i + 1].y) / 2f)
            quadraticTo(pts[i].x, pts[i].y, mid.x, mid.y)
        }
        lineTo(pts.last().x, pts.last().y)
    }
    drawPath(
        path,
        color,
        alpha,
        Stroke(width, cap = if (marker) StrokeCap.Butt else StrokeCap.Round, join = StrokeJoin.Round),
        blendMode = blend,
    )
}

private fun DrawScope.drawArrowOp(op: EditOp.Arrow) {
    drawLine(op.color, op.start, op.end, op.size, StrokeCap.Round)
    val angle = atan2(op.end.y - op.start.y, op.end.x - op.start.x)
    val head = max(18f, op.size * 4f)
    val path = Path().apply {
        moveTo(op.end.x, op.end.y)
        lineTo(op.end.x - head * cos(angle - ArrowHalfAngle), op.end.y - head * sin(angle - ArrowHalfAngle))
        lineTo(op.end.x - head * cos(angle + ArrowHalfAngle), op.end.y - head * sin(angle + ArrowHalfAngle))
        close()
    }
    drawPath(path, op.color)
}

private fun DrawScope.drawTextOp(op: EditOp.Text, textMeasurer: TextMeasurer) {
    val style = TextStyle(fontSize = (op.size * 6f).toSp(), fontWeight = FontWeight.Bold)
    val outline = if (op.color == Color.White) Color.Black else Color.White
    drawText(
        textMeasurer,
        op.text,
        op.position,
        style.copy(color = outline, drawStyle = Stroke(op.size * 1.2f, join = StrokeJoin.Round)),
    )
    drawText(textMeasurer, op.text, op.position, style.copy(color = op.color))
}
