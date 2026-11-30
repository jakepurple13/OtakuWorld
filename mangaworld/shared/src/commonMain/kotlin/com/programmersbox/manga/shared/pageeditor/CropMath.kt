package com.programmersbox.manga.shared.pageeditor

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.IntSize
import kotlin.math.abs
import kotlin.math.roundToInt

/** Width / height for this preset. Free has no ratio. */
fun CropAspect.ratio(imageSize: IntSize): Float? = when (this) {
    CropAspect.Free -> null
    CropAspect.Page -> imageSize.width.toFloat() / imageSize.height
    CropAspect.Square -> 1f
    CropAspect.Portrait -> 4f / 5f
    CropAspect.Wide -> 16f / 9f
}

/** Largest rect with [ratio] centered in the image. A null ratio gives the full image. */
fun centeredCrop(imageSize: IntSize, ratio: Float?): Rect {
    val w = imageSize.width.toFloat()
    val h = imageSize.height.toFloat()
    if (ratio == null) return Rect(0f, 0f, w, h)
    val cropW: Float
    val cropH: Float
    if (ratio >= w / h) {
        cropW = w
        cropH = w / ratio
    } else {
        cropH = h
        cropW = h * ratio
    }
    val left = (w - cropW) / 2f
    val top = (h - cropH) / 2f
    return Rect(left, top, left + cropW, top + cropH)
}

/** Translate [start] by [delta], keeping it inside the image. */
fun moveCrop(start: Rect, delta: Offset, imageSize: IntSize): Rect {
    val left = (start.left + delta.x).coerceIn(0f, imageSize.width - start.width)
    val top = (start.top + delta.y).coerceIn(0f, imageSize.height - start.height)
    return Rect(left, top, left + start.width, top + start.height)
}

/** Drag [corner] of [start] to [pointer]; the opposite corner stays anchored. */
fun dragCropCorner(
    start: Rect,
    corner: CropCorner,
    pointer: Offset,
    imageSize: IntSize,
    ratio: Float?,
    minSize: Float = 80f,
): Rect {
    val left = corner == CropCorner.TopLeft || corner == CropCorner.BottomLeft
    val top = corner == CropCorner.TopLeft || corner == CropCorner.TopRight
    val anchorX = if (left) start.right else start.left
    val anchorY = if (top) start.bottom else start.top
    val spaceW = if (left) anchorX else imageSize.width - anchorX
    val spaceH = if (top) anchorY else imageSize.height - anchorY

    var w = (if (left) anchorX - pointer.x else pointer.x - anchorX).coerceIn(minSize, maxOf(minSize, spaceW))
    var h = (if (top) anchorY - pointer.y else pointer.y - anchorY).coerceIn(minSize, maxOf(minSize, spaceH))
    if (ratio != null) {
        h = w / ratio
        if (h > spaceH) {
            h = spaceH
            w = h * ratio
        }
        if (w < minSize || h < minSize) {
            val up = maxOf(minSize / w, minSize / h)
            w *= up
            h *= up
            if (w > spaceW || h > spaceH) {
                val down = minOf(spaceW / w, spaceH / h)
                w *= down
                h *= down
            }
        }
    }
    val x0 = if (left) anchorX - w else anchorX
    val y0 = if (top) anchorY - h else anchorY
    return Rect(x0, y0, x0 + w, y0 + h)
}

/** Whole-pixel rect (rounded origin and size) inside the image, so an export is an exact 1:1 copy. */
fun Rect.snapToPixels(imageSize: IntSize): Rect {
    val w = width.roundToInt().coerceIn(1, imageSize.width)
    val h = height.roundToInt().coerceIn(1, imageSize.height)
    val x = left.roundToInt().coerceIn(0, imageSize.width - w)
    val y = top.roundToInt().coerceIn(0, imageSize.height - h)
    return Rect(x.toFloat(), y.toFloat(), (x + w).toFloat(), (y + h).toFloat())
}

/** Corner of [view] closest to [point] whose handle box (±[range] on each axis) holds it, or null. */
internal fun nearestCropCorner(view: Rect, point: Offset, range: Float): CropCorner? = listOf(
    CropCorner.TopLeft to view.topLeft,
    CropCorner.TopRight to view.topRight,
    CropCorner.BottomLeft to view.bottomLeft,
    CropCorner.BottomRight to view.bottomRight,
)
    .filter { (_, p) -> abs(p.x - point.x) <= range && abs(p.y - point.y) <= range }
    .minByOrNull { (_, p) -> (p - point).getDistanceSquared() }
    ?.first

internal fun Rect.totalDifference(other: Rect): Float =
    abs(left - other.left) + abs(top - other.top) + abs(right - other.right) + abs(bottom - other.bottom)
