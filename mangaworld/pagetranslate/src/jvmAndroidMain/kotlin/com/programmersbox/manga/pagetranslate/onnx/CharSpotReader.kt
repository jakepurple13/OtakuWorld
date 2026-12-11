/*
 * Copyright 2026 finnuen (LemonMTL), Apache-2.0.
 * Modified for OtakuWorld: ported from LemonMTL's ai/CharSpotOcr.kt. Bitmap is
 * replaced by PixelImage, sessions come from the shared OnnxSessions cache, and the
 * reader fills Bubble.source instead of returning timed OcrResults.
 */
package com.programmersbox.manga.pagetranslate.onnx

import ai.onnxruntime.OnnxTensor
import com.programmersbox.manga.pagetranslate.model.Bubble
import com.programmersbox.manga.pagetranslate.model.PixelImage
import com.programmersbox.manga.pagetranslate.models.ModelFile
import com.programmersbox.manga.pagetranslate.models.ModelManifest
import com.programmersbox.manga.pagetranslate.stage.TextReader
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.nio.FloatBuffer
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Manga OCR CharSpot: a character-spotting reader with no text decoder.
 *
 * The graph finds every character in a box, classifies it and returns the
 * reading order it learned, so one crop is one session call and there is no
 * token loop to drive. It wants a single box at a time, it is fast (about 20 ms
 * a crop on a desktop CPU), and it only reads Japanese.
 *
 * The input is the crop's own aspect ratio: the largest scale whose 14 px grid
 * fits the model's cell budget, resized to a multiple of 16, then padded to a
 * 16 px grid with the median colour of its own border. Raw 0..255 RGB, because
 * the graph normalises inside — the release's `config.json` says so, and the
 * numbers below are copied from its `core.py` rather than invented.
 */
class CharSpotReader(
    private val sessions: OnnxSessions,
    files: List<ModelFile> = ModelManifest.japaneseReader,
    /** LemonMTL's catalog values for CharSpot nano. */
    private val vocabPad: Int = 6818,
    private val budgetCells: Int = 196,
) : TextReader {

    private val model = files.first { it.name.endsWith(".onnx") }
    private val vocabFile = files.first { it.name.endsWith(".json") }

    private val vocabulary: List<String> by lazy {
        json.decodeFromString(VocabFile.serializer(), sessions.text(vocabFile)).characters
    }

    @Serializable
    private data class VocabFile(val characters: List<String> = emptyList())

    override suspend fun read(image: PixelImage, bubbles: List<Bubble>): List<Bubble> = withContext(Dispatchers.Default) {
        if (bubbles.isEmpty()) return@withContext bubbles
        val vocab = vocabulary
        bubbles.map { bubble ->
            ensureActive()
            val text = try {
                readOne(vocab, image, bubble)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                println("pagetranslate: CharSpot failed on bubble ${bubble.id}: $e")
                null
            }
            if (text == null) bubble else bubble.copy(source = text)
        }
    }

    /**
     * A character id read back as text. Ids past the vocabulary and before the
     * combo block are padding, and the block itself holds the tate-chu-yoko
     * `!?` glyphs the release appends after it.
     */
    private fun character(vocab: List<String>, id: Long): String {
        val index = id.toInt()
        if (index < 0) return ""
        if (index < vocab.size) return vocab[index]
        return COMBO.getOrElse(index - vocabPad) { "" }
    }

    private fun readOne(vocab: List<String>, source: PixelImage, bubble: Bubble): String {
        val crop = source.crop(bubble.text, minSide = 2) ?: return ""
        val grid = gridFor(crop.width, crop.height)
        val input = preprocess(crop, grid)
        val shape = longArrayOf(1, 3, grid.height.toLong(), grid.width.toLong())
        return sessions.withSession(model) { graph ->
            OnnxTensor.createTensor(sessions.environment, input, shape).use { tensor ->
                graph.run(mapOf(graph.inputNames.first() to tensor)).use { output ->
                    val ids = (output.get(IDS_SLOT) as OnnxTensor).longBuffer
                    val order = (output.get(ORDER_SLOT) as OnnxTensor).longBuffer
                    val text = StringBuilder(order.remaining())
                    while (order.hasRemaining()) {
                        val slot = order.get()
                        if (slot < 0 || slot >= ids.capacity()) continue
                        text.append(character(vocab, ids.get(slot.toInt())))
                    }
                    text.toString().trim()
                }
            }
        }
    }

    private data class Grid(val width: Int, val height: Int, val imageWidth: Int, val imageHeight: Int)

    /**
     * The grid the crop is scaled into: the largest scale whose 14 px cell grid
     * fits [budgetCells], as the release's `pad_grid` bisection finds it, then
     * rounded out to whole 16 px cells.
     */
    private fun gridFor(width: Int, height: Int): Grid {
        var low = 1e-4
        var high = 1000.0
        repeat(60) {
            val middle = (low + high) / 2
            if (ceil(height * middle / 14) * ceil(width * middle / 14) <= budgetCells) {
                low = middle
            } else {
                high = middle
            }
        }
        val scale = low * CELL / 14
        val rows = ceil(height * low / 14).toInt().coerceAtLeast(1)
        val columns = ceil(width * low / 14).toInt().coerceAtLeast(1)
        val imageWidth = min(columns * CELL, max(1, (width * scale).roundToInt()))
        val imageHeight = min(rows * CELL, max(1, (height * scale).roundToInt()))
        return Grid(columns * CELL, rows * CELL, imageWidth, imageHeight)
    }

    /**
     * The crop resized into the top-left of its grid and padded to the rest with
     * the median colour of its own border, as raw 0..255 NCHW floats.
     *
     * The resize is bilinear where the release uses PIL bicubic. The grid is chosen
     * so the resize is mild, so the two do not diverge much.
     */
    private fun preprocess(crop: PixelImage, grid: Grid): FloatBuffer {
        val scaled = crop.resized(grid.imageWidth, grid.imageHeight)
        val pixels = scaled.argb
        val pad = borderMedian(pixels, grid.imageWidth, grid.imageHeight)
        val plane = grid.width * grid.height
        val buffer = FloatBuffer.allocate(3 * plane)
        for (channel in 0..2) {
            val offset = channel * plane
            val shift = 16 - channel * 8
            val fill = ((pad shr shift) and 0xFF).toFloat()
            for (index in 0 until plane) buffer.put(offset + index, fill)
            for (y in 0 until grid.imageHeight) {
                val row = y * grid.width
                val sourceRow = y * grid.imageWidth
                for (x in 0 until grid.imageWidth) {
                    buffer.put(offset + row + x, ((pixels[sourceRow + x] shr shift) and 0xFF).toFloat())
                }
            }
        }
        return buffer
    }

    /** Per-channel median of the four edges: what the release pads with. */
    private fun borderMedian(pixels: IntArray, width: Int, height: Int): Int {
        val count = 2 * width + 2 * height
        val red = IntArray(count)
        val green = IntArray(count)
        val blue = IntArray(count)
        var at = 0
        fun add(color: Int) {
            red[at] = (color shr 16) and 0xFF
            green[at] = (color shr 8) and 0xFF
            blue[at] = color and 0xFF
            at++
        }
        for (x in 0 until width) {
            for (y in intArrayOf(0, height - 1)) add(pixels[y * width + x])
        }
        for (y in 0 until height) {
            for (x in intArrayOf(0, width - 1)) add(pixels[y * width + x])
        }
        red.sort()
        green.sort()
        blue.sort()
        val middle = at / 2
        return (0xFF shl 24) or (red[middle] shl 16) or (green[middle] shl 8) or blue[middle]
    }

    private companion object {
        val json = Json { ignoreUnknownKeys = true }

        /** Input cell size; the dense heads run at stride 8. */
        const val CELL = 16

        /** Slots in the release's export: boxes, scores, ids, order. */
        const val IDS_SLOT = 2
        const val ORDER_SLOT = 3

        /** Tate-chu-yoko `!?` glyphs, appended after the padded vocabulary. */
        val COMBO: List<String> = listOf("!", "?").let { marks ->
            marks.flatMap { a -> marks.map { b -> "$a$b" } } +
                marks.flatMap { a -> marks.flatMap { b -> marks.map { c -> "$a$b$c" } } }
        }
    }
}
