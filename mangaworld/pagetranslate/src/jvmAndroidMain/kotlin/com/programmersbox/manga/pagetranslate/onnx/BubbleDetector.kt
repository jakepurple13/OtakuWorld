/*
 * Copyright 2026 finnuen (LemonMTL), Apache-2.0.
 * Modified for OtakuWorld: ported from LemonMTL's ai/BubbleDetector.kt
 * (ComicTextBubbleDetector). android.graphics.Bitmap/Canvas are replaced by
 * PixelImage and a bilinear resampler; the selectable-detector interface, the
 * YOLO11n speech-bubble alternative and progress reporting are dropped.
 */
package com.programmersbox.manga.pagetranslate.onnx

import ai.onnxruntime.OnnxTensor
import com.programmersbox.manga.pagetranslate.model.Box
import com.programmersbox.manga.pagetranslate.model.PixelImage
import com.programmersbox.manga.pagetranslate.models.ModelFile
import java.nio.LongBuffer

/**
 * The phone-size int8 export of `ogkalu/comic-text-and-bubble-detector`, an
 * RT-DETR-v2 model.
 *
 * Inputs are `images` `[1,3,640,640]` (RGB, /255, stretched rather than
 * letterboxed) and `orig_target_sizes` `[1,2]` (`[width, height]`). The outputs are
 * `labels` `[1,300]`, `boxes` `[1,300,4]` in page pixels and `scores` `[1,300]`.
 * Label 0 is a bubble; 1 and 2 are text and are ignored here. The model is
 * end-to-end, but a light NMS still removes the duplicate queries the int8 export
 * sometimes leaves.
 */
internal class ComicBubbleDetector(
    private val sessions: OnnxSessions,
    private val file: ModelFile,
    /** LemonMTL's threshold for this model. */
    private val scoreThreshold: Float = 0.30f,
) {

    fun detect(source: PixelImage): List<Box> {
        val env = sessions.environment
        val input = nchwInput(source, SIDE, 0, 0, SIDE, SIDE, pad = 0)
        return sessions.withSession(file) { graph ->
            OnnxTensor.createTensor(env, input, longArrayOf(1, 3, SIDE.toLong(), SIDE.toLong())).use { tensor ->
                OnnxTensor.createTensor(
                    env,
                    LongBuffer.wrap(longArrayOf(source.width.toLong(), source.height.toLong())),
                    longArrayOf(1, 2),
                ).use { sizes ->
                    graph.run(mapOf("images" to tensor, "orig_target_sizes" to sizes)).use { output ->
                        // The graph's outputs are ordered labels, boxes, scores.
                        val labels = (output.get(0) as OnnxTensor).longBuffer
                        val boxes = (output.get(1) as OnnxTensor).floatBuffer
                        val scores = (output.get(2) as OnnxTensor).floatBuffer
                        val count = scores.remaining()
                        val labelData = LongArray(count)
                        val boxData = FloatArray(count * 4)
                        val scoreData = FloatArray(count)
                        labels.get(labelData)
                        boxes.get(boxData)
                        scores.get(scoreData)
                        collect(labelData, boxData, scoreData, source.width, source.height)
                    }
                }
            }
        }
    }

    private fun collect(
        labels: LongArray,
        boxes: FloatArray,
        scores: FloatArray,
        pageWidth: Int,
        pageHeight: Int,
    ): List<Box> {
        val hits = ArrayList<Box>(16)
        for (index in scores.indices) {
            if (labels[index] != 0L || scores[index] < scoreThreshold) continue
            val box = Box(
                boxes[index * 4].coerceIn(0f, (pageWidth - 1).toFloat()),
                boxes[index * 4 + 1].coerceIn(0f, (pageHeight - 1).toFloat()),
                boxes[index * 4 + 2].coerceIn(1f, pageWidth.toFloat()),
                boxes[index * 4 + 3].coerceIn(1f, pageHeight.toFloat()),
            )
            if (box.width < MIN_EDGE || box.height < MIN_EDGE) continue
            if (hits.any { Polygons.iou(it, box) > IOU }) continue
            hits += box
        }
        return hits
    }

    private companion object {
        const val SIDE = 640
        const val IOU = 0.5f
        const val MIN_EDGE = 4f
    }
}
