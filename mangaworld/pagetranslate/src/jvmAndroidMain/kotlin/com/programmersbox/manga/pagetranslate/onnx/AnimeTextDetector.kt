/*
 * Copyright 2026 finnuen (LemonMTL), Apache-2.0.
 * Modified for OtakuWorld: ported from LemonMTL's ai/AnimeTextDetector.kt.
 * android.graphics.Bitmap/Canvas are replaced by PixelImage and a bilinear
 * resampler; the typography sampling, ink mask and progress reporting are dropped.
 */
package com.programmersbox.manga.pagetranslate.onnx

import ai.onnxruntime.OnnxTensor
import com.programmersbox.manga.pagetranslate.model.Box
import com.programmersbox.manga.pagetranslate.model.PixelImage
import com.programmersbox.manga.pagetranslate.models.ModelFile
import java.nio.FloatBuffer
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * AnimeText's YOLO12 text-block detector.
 *
 * One class, `text_block`, and no instance masks: it answers "where is lettering"
 * and does not know about balloons, panels or sound effects.
 *
 * The graph takes a dynamic square input and returns `[1, 5, anchors]`: centre-x,
 * centre-y, width, height in input pixels and one class score, so the boxes are
 * decoded and suppressed here. A page is read in one pass at half its longest side
 * (clamped to 640..1280, rounded to a multiple of 32).
 */
internal class AnimeTextDetector(
    private val sessions: OnnxSessions,
    private val file: ModelFile,
    /** LemonMTL's threshold for the YOLO12N size. */
    private val scoreThreshold: Float = 0.251f,
    /** Drop a box that is the union of two smaller ones, or that wraps exactly one. */
    private val dropCombinedBoxes: Boolean = true,
) {

    fun detect(source: PixelImage): List<Box> {
        val side = sideFor(source.width, source.height)
        val scale = min(side.toFloat() / source.width, side.toFloat() / source.height)
        val scaledWidth = (source.width * scale).roundToInt().coerceAtLeast(1)
        val scaledHeight = (source.height * scale).roundToInt().coerceAtLeast(1)
        val padX = (side - scaledWidth) / 2
        val padY = (side - scaledHeight) / 2
        val input = nchwInput(source, side, padX, padY, scaledWidth, scaledHeight, PAD)

        val shape = longArrayOf(1, 3, side.toLong(), side.toLong())
        val hits = sessions.withSession(file) { graph ->
            OnnxTensor.createTensor(sessions.environment, input, shape).use { tensor ->
                graph.run(mapOf(graph.inputNames.first() to tensor)).use { output ->
                    val value = output.get(0) as OnnxTensor
                    val shapeOut = value.info.shape
                    // [1, 4 + classes, anchors]
                    val channels = shapeOut[1].toInt()
                    val anchors = shapeOut[2].toInt()
                    val data = FloatArray(channels * anchors)
                    value.floatBuffer.get(data)
                    decode(data, anchors, scale, padX, padY, source.width, source.height)
                }
            }
        }
        return if (dropCombinedBoxes) dropDuplicates(hits) else hits
    }

    /**
     * Drops the duplicate boxes the model draws around one text: a box that is the
     * union of two others, and a bubble-shaped box around a single text box.
     */
    private fun dropDuplicates(hits: List<Box>): List<Box> {
        val unions = unionBoxIndices(hits)
        val dropped = unions + singleContainerIndices(hits, unions)
        return if (dropped.isEmpty()) hits else hits.filterIndexed { index, _ -> index !in dropped }
    }

    /** Half the page's longest side, rounded up to 32 and clamped. */
    private fun sideFor(width: Int, height: Int): Int {
        val half = (max(width, height) + 1) / 2
        return ((half + 31) / 32 * 32).coerceIn(MIN_SIDE, MAX_SIDE)
    }

    /** Score filter, letterbox inverse, page clamp and NMS, in that order. */
    private fun decode(
        data: FloatArray,
        anchors: Int,
        scale: Float,
        padX: Int,
        padY: Int,
        pageWidth: Int,
        pageHeight: Int,
    ): List<Box> {
        val boxes = ArrayList<Box>(anchors / 8)
        val scores = ArrayList<Float>(anchors / 8)
        for (anchor in 0 until anchors) {
            val score = data[4 * anchors + anchor]
            if (score < scoreThreshold) continue
            val cx = data[anchor]
            val cy = data[anchors + anchor]
            val w = data[2 * anchors + anchor]
            val h = data[3 * anchors + anchor]
            if (w <= 1f || h <= 1f) continue
            val box = Box(
                (((cx - w / 2) - padX) / scale).coerceIn(0f, (pageWidth - 1).toFloat()),
                (((cy - h / 2) - padY) / scale).coerceIn(0f, (pageHeight - 1).toFloat()),
                (((cx + w / 2) - padX) / scale).coerceIn(1f, pageWidth.toFloat()),
                (((cy + h / 2) - padY) / scale).coerceIn(1f, pageHeight.toFloat()),
            )
            if (box.width < MIN_EDGE || box.height < MIN_EDGE) continue
            boxes += box
            scores += score
        }
        val order = boxes.indices.sortedByDescending { scores[it] }
        val kept = ArrayList<Box>(order.size)
        val taken = BooleanArray(boxes.size)
        for (index in order) {
            if (taken[index]) continue
            val box = boxes[index]
            kept += box
            for (other in order) {
                if (taken[other] || other == index) continue
                if (Polygons.iou(box, boxes[other]) > IOU) taken[other] = true
            }
        }
        return kept
    }

    private companion object {
        const val IOU = 0.5f

        /** A box thinner than this is a line, not lettering. */
        const val MIN_EDGE = 4f
        const val MIN_SIDE = 640
        const val MAX_SIDE = 1280

        /** Ultralytics' letterbox grey. */
        const val PAD = 114
    }
}

/**
 * [source] resampled (bilinear) into the [left], [top], [width] x [height] area of a
 * [side] x [side] square filled with grey [pad]; NCHW floats in 0..1, red then green
 * then blue. Stands in for LemonMTL's Canvas.drawBitmap with FILTER_BITMAP_FLAG.
 */
internal fun nchwInput(
    source: PixelImage,
    side: Int,
    left: Int,
    top: Int,
    width: Int,
    height: Int,
    pad: Int,
): FloatBuffer {
    val plane = side * side
    val buffer = FloatBuffer.allocate(3 * plane)
    val padValue = pad / 255f
    for (i in 0 until 3 * plane) buffer.put(i, padValue)
    val scaleX = source.width.toFloat() / width
    val scaleY = source.height.toFloat() / height
    val maxX = source.width - 1
    val maxY = source.height - 1
    for (dy in 0 until height) {
        val y = top + dy
        if (y !in 0 until side) continue
        val sy = ((dy + 0.5f) * scaleY - 0.5f).coerceIn(0f, maxY.toFloat())
        val y0 = sy.toInt()
        val y1 = min(y0 + 1, maxY)
        val fy = sy - y0
        for (dx in 0 until width) {
            val x = left + dx
            if (x !in 0 until side) continue
            val sx = ((dx + 0.5f) * scaleX - 0.5f).coerceIn(0f, maxX.toFloat())
            val x0 = sx.toInt()
            val x1 = min(x0 + 1, maxX)
            val fx = sx - x0
            val p00 = source.argb[y0 * source.width + x0]
            val p10 = source.argb[y0 * source.width + x1]
            val p01 = source.argb[y1 * source.width + x0]
            val p11 = source.argb[y1 * source.width + x1]
            val index = y * side + x
            for (channel in 0..2) {
                val shift = 16 - channel * 8
                val top0 = ((p00 shr shift) and 0xFF) * (1 - fx) + ((p10 shr shift) and 0xFF) * fx
                val bottom0 = ((p01 shr shift) and 0xFF) * (1 - fx) + ((p11 shr shift) and 0xFF) * fx
                buffer.put(channel * plane + index, (top0 * (1 - fy) + bottom0 * fy) / 255f)
            }
        }
    }
    return buffer
}
