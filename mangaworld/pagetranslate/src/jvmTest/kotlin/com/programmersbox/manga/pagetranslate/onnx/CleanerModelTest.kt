package com.programmersbox.manga.pagetranslate.onnx

import com.programmersbox.manga.pagetranslate.model.Box
import com.programmersbox.manga.pagetranslate.model.Bubble
import com.programmersbox.manga.pagetranslate.model.PixelImage
import com.programmersbox.manga.pagetranslate.model.SourceScript
import com.programmersbox.manga.pagetranslate.model.decodePng
import com.programmersbox.manga.pagetranslate.models.ModelDownload
import com.programmersbox.manga.pagetranslate.models.ModelManifest
import com.programmersbox.manga.pagetranslate.models.ModelManifestSpec
import com.programmersbox.manga.pagetranslate.models.ModelStore
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.runBlocking
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Font
import org.jetbrains.skia.FontMgr
import org.jetbrains.skia.FontStyle
import org.jetbrains.skia.Paint
import org.jetbrains.skia.PaintMode
import org.jetbrains.skia.Rect
import org.jetbrains.skia.Surface
import org.junit.Assume.assumeTrue
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Runs the real Hayai Inpaint Nano 512 model. Downloads ~9 MB from Hugging Face, so it
 * only runs with `-Potaku.modelTests=true`; otherwise it is skipped.
 */
class CleanerModelTest {

    private val balloon = Rect(60f, 60f, 580f, 420f)

    @Test
    fun clean_erasesTheLetteringAndLeavesTheRestAlone(): Unit = runBlocking {
        assumeTrue("set -Potaku.modelTests=true", System.getProperty("otaku.modelTests") == "true")

        val dir = System.getProperty("otaku.modelDir") ?: "build/test-models"
        // Only the cleaner file: detection and the readers are not needed here.
        val manifest = ModelManifestSpec(
            detector = emptyList(), bubbles = emptyList(),
            japaneseReader = emptyList(), paddleReader = emptyList(), cleaner = ModelManifest.cleaner,
        )
        val client = HttpClient(OkHttp)
        val store = ModelStore(client, dir, manifest)
        client.use { assertEquals(ModelDownload.Done, store.ensure(SourceScript.Japanese).last()) }

        val (page, textBox) = page()
        val bubble = Bubble(
            id = 0,
            text = textBox,
            balloon = Box(balloon.left, balloon.top, balloon.right, balloon.bottom),
            isSfx = false,
            vertical = false,
        )
        // The page has lettering to erase in the first place.
        assertTrue(darkShare(page, textBox) > 0.05, "no lettering drawn: ${darkShare(page, textBox)}")

        val cleaned = OnnxSessions(store::path).use { HayaiCleaner(it).clean(page, listOf(bubble)) }

        assertEquals(page.width, cleaned.width)
        assertEquals(page.height, cleaned.height)
        val white = 1.0 - darkShare(cleaned, textBox)
        assertTrue(white >= 0.98, "only ${"%.2f".format(white * 100)}% of the text box is near white")
        var changed = 0
        for (y in 0 until page.height) {
            for (x in 0 until page.width) {
                if (textBox.covers(x, y)) continue
                if (page.argb[y * page.width + x] != cleaned.argb[y * page.width + x]) changed++
            }
        }
        assertEquals(0, changed, "pixels outside the text box changed")
    }

    private fun Box.covers(x: Int, y: Int): Boolean =
        x >= left.toInt() && x < right.toInt() && y >= top.toInt() && y < bottom.toInt()

    /** Share of the box's pixels more than 24 below white luminance. */
    private fun darkShare(image: PixelImage, box: Box): Double {
        var total = 0
        var dark = 0
        for (y in box.top.toInt() until box.bottom.toInt()) {
            for (x in box.left.toInt() until box.right.toInt()) {
                val c = image.argb[y * image.width + x]
                val luma = (((c shr 16) and 0xFF) * 54 + ((c shr 8) and 0xFF) * 183 + (c and 0xFF) * 19) shr 8
                total++
                if (luma < 255 - 24) dark++
            }
        }
        return dark.toDouble() / total
    }

    /** A white page with black lettering inside a white ellipse, and the text box around the lettering. */
    private fun page(): Pair<PixelImage, Box> {
        val surface = Surface.makeRasterN32Premul(640, 480)
        val canvas = surface.canvas
        canvas.clear(0xFFFFFFFF.toInt())
        canvas.drawOval(
            balloon,
            Paint().apply {
                color = 0xFF000000.toInt()
                mode = PaintMode.STROKE
                strokeWidth = 5f
                isAntiAlias = true
            },
        )

        val typeface = assertNotNull(
            FontMgr.default.matchFamilyStyleCharacter(null, FontStyle.NORMAL, arrayOf("ja"), '今'.code),
            "no CJK font on this machine",
        )
        val font = Font(typeface, 52f)
        val ink = Paint().apply { color = 0xFF000000.toInt(); isAntiAlias = true }
        val row = "決着をつける"
        val bounds = font.measureText(row, ink)
        val x = balloon.left + (balloon.width - bounds.width) / 2f - bounds.left
        val y = balloon.top + (balloon.height - bounds.height) / 2f - bounds.top
        canvas.drawString(row, x, y, font, ink)

        // A detector box sits a little loose around the glyphs.
        val margin = 12f
        val textBox = Box(
            x + bounds.left - margin,
            y + bounds.top - margin,
            x + bounds.right + margin,
            y + bounds.bottom + margin,
        )
        val png = assertNotNull(surface.makeImageSnapshot().encodeToData(EncodedImageFormat.PNG)).bytes
        return decodePng(png) to textBox
    }
}
