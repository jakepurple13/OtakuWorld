/*
 * Copyright 2026 finnuen (LemonMTL), Apache-2.0.
 * Modified for OtakuWorld: ported from LemonMTL's ai/PaddleOcr.kt. Bitmap is
 * replaced by PixelImage, sessions come from the shared OnnxSessions cache, and the
 * reader fills Bubble.source instead of returning timed OcrResults.
 */
package com.programmersbox.manga.pagetranslate.onnx

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.TensorInfo
import com.programmersbox.manga.pagetranslate.model.Box
import com.programmersbox.manga.pagetranslate.model.Bubble
import com.programmersbox.manga.pagetranslate.model.PixelImage
import com.programmersbox.manga.pagetranslate.models.ModelFile
import com.programmersbox.manga.pagetranslate.models.ModelManifest
import com.programmersbox.manga.pagetranslate.stage.TextReader
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.nio.FloatBuffer
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * PaddleOCR's PP-OCRv6 reader: a line detector and a CTC recogniser.
 *
 * The app's detector finds text *blocks*; this model family reads *lines*. So it
 * is wired the way PaddleOCR itself is: the detection graph runs once over the
 * page and returns line boxes, each line is read on its own, and the lines that
 * fall inside a bubble's text box are joined in reading order ([OcrLines]). A
 * box the line detector missed is read whole, so nothing is left blank.
 *
 * A vertical line is turned upright before it is read. There is no language
 * switch: the small dictionary holds 18,708 characters (kana, kanji and Latin,
 * 50 languages).
 *
 * Preprocessing follows PaddleOCR's own pipeline: the detector resizes the page
 * so its longest side is 960 (both sides a multiple of 32) and normalises with
 * the ImageNet mean and standard deviation; the recogniser takes a 48 px tall
 * crop, width by aspect ratio, scaled `(x / 255 - 0.5) / 0.5`. Both are fed in RGB.
 */
class PaddleReader(
    private val sessions: OnnxSessions,
    /** The CTC recogniser: Paddle's own, or a user reader's model. */
    private val model: ModelFile,
    /** False reads each box whole without Paddle's line detector (the reader check's one-line sample). */
    private val findLines: Boolean = true,
    /** The recogniser's dictionary, read on first use. */
    dictionary: () -> List<String>,
) : TextReader {

    /** Paddle's line detector, used with every recogniser. */
    private val detFile = ModelManifest.paddleReader.first { it.name.endsWith("_det.onnx") }

    private val dictionary: List<String> by lazy(dictionary)

    /** The recogniser's input height: the model's own when its input shape fixes one, else [HEIGHT]. */
    private val recHeight: Int by lazy {
        sessions.withSession(model) { graph ->
            (graph.inputInfo.values.first().info as? TensorInfo)?.shape?.getOrNull(2)?.takeIf { it > 0 }?.toInt() ?: HEIGHT
        }
    }

    override suspend fun read(image: PixelImage, bubbles: List<Bubble>): List<Bubble> = withContext(Dispatchers.Default) {
        if (bubbles.isEmpty()) return@withContext bubbles
        val lines = if (!findLines) emptyList() else try {
            detectLines(image)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            println("pagetranslate: Paddle line detection failed, reading boxes whole: $e")
            emptyList()
        }
        val dict = dictionary
        bubbles.map { bubble ->
            ensureActive()
            val text = try {
                OcrLines.join(bubble.text, lines) { line -> readLine(image, line, dict) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                println("pagetranslate: Paddle failed on bubble ${bubble.id}: $e")
                null
            }
            if (text == null) bubble else bubble.copy(source = text)
        }
    }

    /**
     * Runs the detection graph over the page and returns line boxes in page
     * pixels: DB output thresholded, connected components, a score floor, and a
     * bounding-box unclip that stands in for Paddle's polygon offset.
     *
     * OtakuWorld change: the unclip distance is PaddleOCR's own
     * (`area * ratio / perimeter`, see [unclipDistance]) instead of LemonMTL's
     * `0.2 * max(w, h) * ratio`, which pads a long line by a large share of its
     * length on every side. That made a one-line crop several times taller than
     * its text, so the 48 px recogniser input became too narrow for its characters.
     */
    private fun detectLines(source: PixelImage): List<Box> {
        val longest = max(source.width, source.height).coerceAtLeast(1)
        val scale = DETECT_SIDE / longest.toFloat()
        val inputWidth = (((source.width * scale).roundToInt() + 31) / 32 * 32).coerceAtLeast(32)
        val inputHeight = (((source.height * scale).roundToInt() + 31) / 32 * 32).coerceAtLeast(32)
        val plane = inputWidth * inputHeight
        val input = FloatArray(3 * plane)
        for (y in 0 until inputHeight) {
            val sourceY = (y * source.height / inputHeight).coerceIn(0, source.height - 1)
            for (x in 0 until inputWidth) {
                val sourceX = (x * source.width / inputWidth).coerceIn(0, source.width - 1)
                val color = source.argb[sourceY * source.width + sourceX]
                val index = y * inputWidth + x
                for (channel in 0..2) {
                    val value = ((color shr (16 - channel * 8)) and 0xFF) / 255f
                    input[channel * plane + index] = (value - MEAN[channel]) / STD[channel]
                }
            }
        }
        val shape = longArrayOf(1, 3, inputHeight.toLong(), inputWidth.toLong())
        val output = sessions.withSession(detFile) { graph ->
            OnnxTensor.createTensor(sessions.environment, FloatBuffer.wrap(input), shape).use { tensor ->
                graph.run(mapOf(graph.inputNames.first() to tensor)).use { result ->
                    @Suppress("UNCHECKED_CAST")
                    val values = result[0].value as Array<Array<Array<FloatArray>>>
                    values[0][0]
                }
            }
        }
        val mask = BooleanArray(plane)
        for (y in 0 until inputHeight) {
            val row = y * inputWidth
            for (x in 0 until inputWidth) {
                if (output[y][x] > THRESHOLD) mask[row + x] = true
            }
        }
        val boxes = ArrayList<Box>()
        val visited = BooleanArray(plane)
        val queue = IntArray(plane)
        for (start in mask.indices) {
            if (!mask[start] || visited[start]) continue
            var head = 0
            var tail = 0
            queue[tail++] = start
            visited[start] = true
            var minX = inputWidth
            var minY = inputHeight
            var maxX = -1
            var maxY = -1
            var sum = 0f
            var count = 0
            while (head < tail) {
                val index = queue[head++]
                val x = index % inputWidth
                val y = index / inputWidth
                if (x < minX) minX = x
                if (y < minY) minY = y
                if (x > maxX) maxX = x
                if (y > maxY) maxY = y
                sum += output[y][x]
                count++
                for (dy in -1..1) {
                    for (dx in -1..1) {
                        val nx = x + dx
                        val ny = y + dy
                        if (nx !in 0 until inputWidth || ny !in 0 until inputHeight) continue
                        val next = ny * inputWidth + nx
                        if (!mask[next] || visited[next]) continue
                        visited[next] = true
                        queue[tail++] = next
                    }
                }
            }
            if (count < MIN_CELLS) continue
            if (sum / count < BOX_SCORE) continue
            val width = maxX - minX + 1
            val height = maxY - minY + 1
            if (min(width, height) < MIN_SIDE) continue
            val pad = unclipDistance(width, height)
            val scaleX = source.width.toFloat() / inputWidth
            val scaleY = source.height.toFloat() / inputHeight
            boxes += Box(
                left = ((minX - pad) * scaleX).coerceIn(0f, source.width.toFloat()),
                top = ((minY - pad) * scaleY).coerceIn(0f, source.height.toFloat()),
                right = ((maxX + pad) * scaleX).coerceIn(0f, source.width.toFloat()),
                bottom = ((maxY + pad) * scaleY).coerceIn(0f, source.height.toFloat()),
            )
        }
        return boxes.take(MAX_LINES)
    }

    /** One line: crop, turn a column upright, scale to [recHeight], CTC decode. */
    private fun readLine(source: PixelImage, box: Box, dict: List<String>): String {
        val crop = source.crop(box, minSide = 4) ?: return ""
        val upright = if (crop.height > crop.width * 1.2f) crop.rotatedCounterClockwise() else crop
        val height = recHeight
        val width = ceil(height.toFloat() * upright.width / upright.height).toInt().coerceIn(MIN_REC_WIDTH, MAX_REC_WIDTH)
        val padded = ((width + 7) / 8) * 8
        val pixels = upright.resized(padded, height).argb
        val plane = padded * height
        val input = FloatArray(3 * plane)
        for (index in 0 until plane) {
            val color = pixels[index]
            for (channel in 0..2) {
                input[channel * plane + index] = (((color shr (16 - channel * 8)) and 0xFF) / 255f - 0.5f) / 0.5f
            }
        }
        val shape = longArrayOf(1, 3, height.toLong(), padded.toLong())
        val output = sessions.withSession(model) { graph ->
            OnnxTensor.createTensor(sessions.environment, FloatBuffer.wrap(input), shape).use { tensor ->
                graph.run(mapOf(graph.inputNames.first() to tensor)).use { result ->
                    @Suppress("UNCHECKED_CAST")
                    val values = result[0].value as Array<Array<FloatArray>>
                    values[0]
                }
            }
        }
        return decode(output, dict)
    }

    internal companion object {
        /**
         * Greedy CTC: best class per step, repeats collapsed, blank 0 dropped. Classes are blank,
         * [dict], then a space; a [dict] already ending in a space entry reads it as any other entry.
         */
        fun decode(steps: Array<FloatArray>, dict: List<String>): String {
            val text = StringBuilder()
            var previous = -1
            for (step in steps) {
                var best = 0
                for (index in 1 until step.size) {
                    if (step[index] > step[best]) best = index
                }
                if (best != 0 && best != previous) {
                    when {
                        best <= dict.size -> text.append(dict[best - 1])
                        // Paddle appends a space class after the dictionary.
                        best == dict.size + 1 -> text.append(' ')
                    }
                }
                previous = best
            }
            return text.toString().trim()
        }

        /**
         * PaddleOCR's DBPostProcess unclip offset for a [width] x [height] region:
         * `area * ratio / perimeter`, applied to every side.
         */
        fun unclipDistance(width: Int, height: Int, ratio: Float = UNCLIP): Float =
            width * height * ratio / (2f * (width + height))

        /** PaddleOCR's detector side for a phone-sized page. */
        const val DETECT_SIDE = 960f
        val MEAN = floatArrayOf(0.485f, 0.456f, 0.406f)
        val STD = floatArrayOf(0.229f, 0.224f, 0.225f)

        /** DB post-processing: the values the released `inference.yml` names. */
        const val THRESHOLD = 0.2f
        const val BOX_SCORE = 0.45f
        const val UNCLIP = 1.4f
        const val MIN_CELLS = 8
        const val MIN_SIDE = 4
        const val MAX_LINES = 3000

        /** The recogniser's height when its model doesn't fix one, and the width it accepts. */
        const val HEIGHT = 48
        const val MIN_REC_WIDTH = 64
        const val MAX_REC_WIDTH = 3200
    }
}
