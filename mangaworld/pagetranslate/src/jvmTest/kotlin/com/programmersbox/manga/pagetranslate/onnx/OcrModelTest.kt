package com.programmersbox.manga.pagetranslate.onnx

import com.programmersbox.manga.pagetranslate.model.Box
import com.programmersbox.manga.pagetranslate.model.Bubble
import com.programmersbox.manga.pagetranslate.model.PixelImage
import com.programmersbox.manga.pagetranslate.model.SourceScript
import com.programmersbox.manga.pagetranslate.model.decodePng
import com.programmersbox.manga.pagetranslate.models.ModelDownload
import com.programmersbox.manga.pagetranslate.models.ModelFile
import com.programmersbox.manga.pagetranslate.models.ModelManifest
import com.programmersbox.manga.pagetranslate.models.ModelManifestSpec
import com.programmersbox.manga.pagetranslate.models.ModelStore
import com.programmersbox.manga.pagetranslate.readers.parseReaderDictionary
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.runBlocking
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Font
import org.jetbrains.skia.FontMgr
import org.jetbrains.skia.FontStyle
import org.jetbrains.skia.Paint
import org.jetbrains.skia.Surface
import org.junit.Assume.assumeTrue
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

/**
 * Runs the real CharSpot nano and PaddleOCR PP-OCRv6 small readers on rendered text.
 * Downloads ~37 MB from Hugging Face, so it only runs with `-Potaku.modelTests=true`;
 * otherwise it is skipped.
 */
class OcrModelTest {

    @Test
    fun charSpot_readsVerticalJapanese(): Unit = runBlocking {
        assumeModelTests()
        val store = store(SourceScript.Japanese, japanese = ModelManifest.japaneseReader)

        // 今日こそ as one column inside a 240 x 400 box.
        val font = Font(typeface(arrayOf("ja"), '今'), 52f)
        val page = render(400, 520) { canvas, ink ->
            "今日こそ".forEachIndexed { i, c -> canvas.drawString(c.toString(), 174f, 132f + i * 60f, font, ink) }
        }
        val bubble = Bubble(0, Box(140f, 60f, 260f, 400f), balloon = null, isSfx = false, vertical = true)

        val read = OnnxSessions(store::path).use { CharSpotReader(it).read(page, listOf(bubble)) }

        assertEquals("今日こそ", read.single().source)
    }

    @Test
    fun paddle_readsSpanish(): Unit = runBlocking {
        assumeModelTests()
        val store = store(SourceScript.PaddleBuiltIn, paddle = ModelManifest.paddleReader)

        val font = Font(typeface(arrayOf("es"), 'é'), 40f)
        val text = "Hola, ¿qué tal?"
        val page = render(640, 240) { canvas, ink -> canvas.drawString(text, 60f, 135f, font, ink) }
        val width = font.measureTextWidth(text)
        val bubble = Bubble(0, Box(40f, 80f, 80f + width, 160f), balloon = null, isSfx = false, vertical = false)

        val rec = ModelManifest.paddleReader.first { it.name.endsWith("_rec.onnx") }
        val dict = ModelManifest.paddleReader.first { it.name.endsWith(".json") }
        val read = OnnxSessions(store::path).use { sessions ->
            PaddleReader(sessions, rec) { parseReaderDictionary(dict.name, sessions.text(dict)) }.read(page, listOf(bubble))
        }

        assertEquals(text, read.single().source.trimEnd())
    }

    private fun assumeModelTests() =
        assumeTrue("set -Potaku.modelTests=true", System.getProperty("otaku.modelTests") == "true")

    /** Downloads (sha256-checked) only the reader files for [script]. */
    private suspend fun store(
        script: SourceScript,
        japanese: List<ModelFile> = emptyList(),
        paddle: List<ModelFile> = emptyList(),
    ): ModelStore {
        val dir = System.getProperty("otaku.modelDir") ?: "build/test-models"
        val manifest = ModelManifestSpec(
            detector = emptyList(), bubbles = emptyList(),
            japaneseReader = japanese, paddleReader = paddle, cleaner = emptyList(),
        )
        val client = HttpClient(OkHttp)
        val store = ModelStore(client, dir, manifest)
        client.use { assertEquals(ModelDownload.Done, store.ensure(script).last()) }
        return store
    }

    private fun typeface(languages: Array<String>, sample: Char) = assertNotNull(
        FontMgr.default.matchFamilyStyleCharacter(null, FontStyle.NORMAL, languages, sample.code),
        "no font for '$sample' on this machine",
    )

    private fun render(width: Int, height: Int, draw: (org.jetbrains.skia.Canvas, Paint) -> Unit): PixelImage {
        val surface = Surface.makeRasterN32Premul(width, height)
        surface.canvas.clear(0xFFFFFFFF.toInt())
        draw(surface.canvas, Paint().apply { color = 0xFF000000.toInt(); isAntiAlias = true })
        val png = assertNotNull(surface.makeImageSnapshot().encodeToData(EncodedImageFormat.PNG)).bytes
        return decodePng(png)
    }
}
