/*
 * Copyright 2026 finnuen (LemonMTL), Apache-2.0.
 * Modified for OtakuWorld: ported from LemonMTL's ai/InpaintEngine.kt, the
 * Hayai Inpaint Nano path of a page-level inpaint (ai/Pipeline.kt inpaintPage)
 * with the detector's mask. android.graphics.Bitmap is replaced by PixelImage,
 * the result is composited onto the page instead of returned as an overlay, and
 * the LaMa path, brush/manual-removal paths, panels, mask dilation setting,
 * progress reporting and log lines are dropped.
 */
package com.programmersbox.manga.pagetranslate.onnx

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import com.programmersbox.manga.pagetranslate.model.Bubble
import com.programmersbox.manga.pagetranslate.model.PixelImage
import com.programmersbox.manga.pagetranslate.models.ModelManifest
import com.programmersbox.manga.pagetranslate.stage.Cleaner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.nio.FloatBuffer
import kotlin.math.max

/**
 * Erases the lettering with Hayai Inpaint Nano 512.
 *
 * The mask is the ink inside each bubble's text box ([TextMask]), never the box
 * itself, trimmed to the boxes. The mask components are grouped into crops whose
 * union fits the model, so nearby lettering costs one pass rather than one per
 * box, and only masked pixels are written back.
 */
class HayaiCleaner(private val sessions: OnnxSessions) : Cleaner {

    /** The export is fixed at 512x512. */
    private val tileSize = 512

    override suspend fun clean(image: PixelImage, bubbles: List<Bubble>): PixelImage =
        withContext(Dispatchers.Default) {
            val width = image.width
            val height = image.height
            val boxes = bubbles.map { it.text }
            val mask = TextMask.build(image, boxes) ?: return@withContext image

            // The half-scale mask, sampled back up to page pixels.
            val scaleX = mask.width.toFloat() / width
            val scaleY = mask.height.toFloat() / height
            val maskBits = BooleanArray(width * height)
            for (y in 0 until height) {
                val my = (y * scaleY).toInt().coerceIn(0, mask.height - 1)
                for (x in 0 until width) {
                    val mx = (x * scaleX).toInt().coerceIn(0, mask.width - 1)
                    maskBits[y * width + x] = mask.bits[my * mask.width + mx]
                }
            }
            MaskTrim.keepInside(maskBits, width, height, boxes, MASK_BOX_PAD)

            val labels = labelAll(maskBits, width, height)
            val tiles = planTiles(labels.components, tileSize)
            if (tiles.isEmpty()) return@withContext image

            val out = image.argb.copyOf()
            for (group in tiles) {
                ensureActive()
                val coreWidth = group.right - group.left
                val coreHeight = group.bottom - group.top
                // A square crop at one pixel per model pixel keeps the artwork
                // around the lettering intact; a component bigger than the model
                // is the only case that has to be scaled.
                val side = max(tileSize, max(coreWidth, coreHeight))
                val left = ((group.left + group.right) / 2) - side / 2
                val top = ((group.top + group.bottom) / 2) - side / 2

                val tileLabels = BooleanArray(labels.components.size + 1)
                for (label in group.labels) tileLabels[label] = true
                val filled = runTile(
                    image.argb,
                    maskBits,
                    labels.labels,
                    tileLabels,
                    width,
                    height,
                    left,
                    top,
                    side,
                )
                for (y in group.top.coerceAtLeast(0) until group.bottom.coerceAtMost(height)) {
                    for (x in group.left.coerceAtLeast(0) until group.right.coerceAtMost(width)) {
                        val index = y * width + x
                        if (!maskBits[index]) continue
                        val label = labels.labels[index]
                        if (label !in 1..labels.components.size || !tileLabels[label]) continue
                        val tx = ((x - left) * tileSize / side).coerceIn(0, tileSize - 1)
                        val ty = ((y - top) * tileSize / side).coerceIn(0, tileSize - 1)
                        out[index] = filled[ty * tileSize + tx] or (0xFF shl 24)
                    }
                }
            }
            PixelImage(width, height, out)
        }

    /**
     * Runs the model on a square page-space crop of [side] pixels and returns
     * the tile-sized result. Sampling outside the page repeats the edge pixel.
     * Hayai Inpaint Nano takes the crop and the hole separately, masks the image
     * itself, and composites the result: `img` in [0, 1] with `hole_mask` 1
     * where the lettering is, `rgb_comp` out.
     */
    private fun runTile(
        sourcePixels: IntArray,
        maskBits: BooleanArray,
        labels: IntArray,
        tileLabels: BooleanArray,
        width: Int,
        height: Int,
        left: Int,
        top: Int,
        side: Int,
    ): IntArray {
        val plane = tileSize * tileSize
        val rgb = FloatArray(3 * plane)
        val hole = FloatArray(plane)
        for (ty in 0 until tileSize) {
            val sy = (top + ty.toFloat() * side / tileSize).toInt().coerceIn(0, height - 1)
            for (tx in 0 until tileSize) {
                val sx = (left + tx.toFloat() * side / tileSize).toInt().coerceIn(0, width - 1)
                val index = ty * tileSize + tx
                val sourceIndex = sy * width + sx
                val label = labels[sourceIndex]
                val masked = maskBits[sourceIndex] &&
                    label in 1..tileLabels.size - 1 && tileLabels[label]
                if (masked) hole[index] = 1f
                val color = sourcePixels[sourceIndex]
                rgb[index] = ((color shr 16) and 0xFF) / 255f
                rgb[plane + index] = ((color shr 8) and 0xFF) / 255f
                rgb[2 * plane + index] = (color and 0xFF) / 255f
            }
        }

        val env = sessions.environment
        val tileSide = tileSize.toLong()
        val result = IntArray(plane)
        sessions.withSession(ModelManifest.cleaner.first()) { engine -> runModel(engine, env, rgb, hole, tileSide, result) }
        return result
    }

    private fun runModel(engine: OrtSession, env: OrtEnvironment, rgb: FloatArray, hole: FloatArray, tileSide: Long, result: IntArray) {
        val names = engine.inputNames.toList()
        val imgName = names.firstOrNull { it.contains("img", ignoreCase = true) } ?: names[0]
        val holeName = names.firstOrNull { it.contains("mask", ignoreCase = true) } ?: names[1]
        OnnxTensor.createTensor(env, FloatBuffer.wrap(rgb), longArrayOf(1, 3, tileSide, tileSide)).use { img ->
            OnnxTensor.createTensor(env, FloatBuffer.wrap(hole), longArrayOf(1, 1, tileSide, tileSide)).use { holeMask ->
                engine.run(mapOf(imgName to img, holeName to holeMask)).use { output ->
                    // Read while the result is open: the native buffer is released with it.
                    @Suppress("UNCHECKED_CAST")
                    val values = output[0].value as Array<Array<Array<FloatArray>>>
                    val red = values[0][0]
                    val green = values[0][1]
                    val blue = values[0][2]
                    for (y in 0 until tileSize) {
                        val row = y * tileSize
                        for (x in 0 until tileSize) {
                            val r = (red[y][x].coerceIn(0f, 1f) * 255f).toInt()
                            val g = (green[y][x].coerceIn(0f, 1f) * 255f).toInt()
                            val b = (blue[y][x].coerceIn(0f, 1f) * 255f).toInt()
                            result[row + x] = (r shl 16) or (g shl 8) or b
                        }
                    }
                }
            }
        }
    }

    private companion object {
        /** How far a text box's claim reaches beyond itself when the mask is trimmed. */
        const val MASK_BOX_PAD = 4
    }
}
