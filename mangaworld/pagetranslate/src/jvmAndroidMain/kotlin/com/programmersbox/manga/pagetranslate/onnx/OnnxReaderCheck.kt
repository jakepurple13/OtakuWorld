package com.programmersbox.manga.pagetranslate.onnx

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtSession
import ai.onnxruntime.TensorInfo
import com.programmersbox.manga.pagetranslate.model.Box
import com.programmersbox.manga.pagetranslate.model.Bubble
import com.programmersbox.manga.pagetranslate.model.PixelImage
import com.programmersbox.manga.pagetranslate.models.ModelFile
import com.programmersbox.manga.pagetranslate.readers.CheckResult
import com.programmersbox.manga.pagetranslate.readers.ReaderCheck
import com.programmersbox.manga.pagetranslate.stage.Letterer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.nio.FloatBuffer
import kotlin.random.Random

/**
 * The reader checks on ONNX Runtime, over sessions of its own (closed after each run, so a staged
 * model is never left open in the app's shared cache):
 * 1. "Model opens": the session loads, with one input and a rank-3 output, and reads a blank line.
 * 2. "Dictionary matches the model": the output's class count is the dictionary plus blank and
 *    space (plus blank only when the dictionary already ends in a space).
 * 3. "Reads sample text": 8 to 12 of the dictionary's common letters ([sampleLetters]), lettered
 *    with [letterer] on a white strip and read with [PaddleReader], come back within an edit
 *    distance of 25% of the sample's length.
 */
class OnnxReaderCheck(private val letterer: Letterer) : ReaderCheck {

    override suspend fun run(modelPath: String, dictionary: List<String>): List<CheckResult> = withContext(Dispatchers.Default) {
        val file = ModelFile(modelPath, bytes = 0, sha256 = "", licence = "")
        OnnxSessions { it.name }.use { sessions ->
            // A model that loads but can't read a blank line isn't a reader either.
            val blank = try {
                sessions.withSession(file) { session -> if (session.isReader()) readBlankLine(sessions, session).takeIf { it.isNotEmpty() } else null }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
            if (blank == null) return@use listOf(CheckResult(OPENS, false, "This isn't a text reader the app can use."))
            val opens = CheckResult(OPENS, true, "One image input; output steps by classes.")

            val expected = blank[0].size - if (dictionary.lastOrNull() == " ") 1 else 2
            if (dictionary.size != expected) {
                val detail = "Dictionary has %,d characters; the model expects %,d. Pick the dictionary that came with this model."
                    .format(dictionary.size, expected)
                return@use listOf(opens, CheckResult(MATCHES, false, detail))
            }
            val matches = CheckResult(MATCHES, true, "%,d characters.".format(dictionary.size))

            listOf(opens, matches, readSample(sessions, file, dictionary, blank))
        }
    }

    private fun OrtSession.isReader(): Boolean =
        inputInfo.size == 1 && (outputInfo.values.firstOrNull()?.info as? TensorInfo)?.shape?.size == 3

    /** The model's output (steps by classes) for a blank white line. */
    private fun readBlankLine(sessions: OnnxSessions, session: OrtSession): Array<FloatArray> {
        val inputShape = (session.inputInfo.values.first().info as? TensorInfo)?.shape
        val height = inputShape?.getOrNull(2)?.takeIf { it > 0 } ?: PaddleReader.HEIGHT.toLong()
        val width = inputShape?.getOrNull(3)?.takeIf { it > 0 } ?: BLANK_WIDTH
        val shape = longArrayOf(1, 3, height, width)
        // White, after the reader's (x / 255 - 0.5) / 0.5.
        val input = FloatArray((3 * height * width).toInt()) { 1f }
        return OnnxTensor.createTensor(sessions.environment, FloatBuffer.wrap(input), shape).use { tensor ->
            session.run(mapOf(session.inputNames.first() to tensor)).use { result ->
                @Suppress("UNCHECKED_CAST")
                (result[0].value as Array<Array<FloatArray>>)[0]
            }
        }
    }

    private suspend fun readSample(
        sessions: OnnxSessions,
        file: ModelFile,
        dictionary: List<String>,
        blank: Array<FloatArray>,
    ): CheckResult {
        val letters = sampleLetters(dictionary, blank)
        if (letters.isEmpty()) return CheckResult(READS, false, "The dictionary has no letters to read.")
        val random = Random(SEED)
        val sample = List(random.nextInt(8, 13)) { letters.random(random) }.joinToString("")

        val width = STRIP_HEIGHT * (sample.length + 1)
        val strip = PixelImage(width, STRIP_HEIGHT, IntArray(width * STRIP_HEIGHT) { WHITE })
        val box = Box(0f, 0f, width.toFloat(), STRIP_HEIGHT.toFloat())
        val bubble = Bubble(0, box, balloon = null, isSfx = false, vertical = false, translation = sample)
        val page = letterer.letter(strip, listOf(bubble), sizeFraction = 1f)
        val read = PaddleReader(sessions, file, findLines = false) { dictionary }
            .read(page, listOf(bubble.copy(translation = "")))
            .single().source

        // The letterer writes in capitals.
        val expected = sample.uppercase()
        val passed = editDistance(expected, read.uppercase()) <= expected.length * MAX_DISTANCE
        return CheckResult(READS, passed, "$expected → $read")
    }

    internal companion object {
        const val OPENS = "Model opens"
        const val MATCHES = "Dictionary matches the model"
        const val READS = "Reads sample text"

        const val SEED = 20261211
        const val STRIP_HEIGHT = 64
        const val WHITE = 0xFFFFFFFF.toInt()
        const val MAX_DISTANCE = 0.25
        const val BLANK_WIDTH = 320L
        const val POOL = 200

        /**
         * The letters a sample is drawn from: one-character entries of the dictionary's main script,
         * the [POOL] the model scores highest on a [blank] line. A model leans to the characters it
         * saw most, so these are common ones (`한`, not `댺`): a dictionary can hold thousands of
         * letters that real text rarely uses, which a good reader misreads as their common look-alikes.
         */
        fun sampleLetters(dictionary: List<String>, blank: Array<FloatArray>): List<String> {
            val letters = dictionary.indices.filter { dictionary[it].length == 1 && dictionary[it][0].isLetter() }
            val script = letters.groupingBy { scriptOf(dictionary[it]) }.eachCount().maxByOrNull { it.value }?.key
                ?: return emptyList()
            // Class i + 1 is dictionary entry i (class 0 is CTC's blank).
            val score = { index: Int -> blank.sumOf { it[index + 1].toDouble() } }
            return letters.filter { scriptOf(dictionary[it]) == script }
                .sortedByDescending(score)
                .take(POOL)
                .map { dictionary[it] }
                .distinct()
        }

        private fun scriptOf(letter: String) = Character.UnicodeScript.of(letter[0].code)

        /** Levenshtein distance between [a] and [b], by UTF-16 unit. */
        fun editDistance(a: String, b: String): Int {
            var previous = IntArray(b.length + 1) { it }
            for (i in a.indices) {
                val current = IntArray(b.length + 1)
                current[0] = i + 1
                for (j in b.indices) {
                    val cost = if (a[i] == b[j]) 0 else 1
                    current[j + 1] = minOf(previous[j + 1] + 1, current[j] + 1, previous[j] + cost)
                }
                previous = current
            }
            return previous[b.length]
        }
    }
}
