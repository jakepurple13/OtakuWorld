package com.programmersbox.manga.pagetranslate.onnx

import com.programmersbox.manga.pagetranslate.model.Box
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
 * Runs the real AnimeText + comic bubble models. Downloads ~21 MB from Hugging Face, so it
 * only runs with `-Potaku.modelTests=true`; otherwise it is skipped.
 */
class DetectionModelTest {

    private val first = Rect(60f, 80f, 340f, 520f) // tall balloon, vertical 今日こそ
    private val second = Rect(380f, 600f, 780f, 860f) // wide balloon, horizontal 決着をつける

    @Test
    fun detect_findsTextInsideBothBalloons(): Unit = runBlocking {
        assumeTrue("set -Potaku.modelTests=true", System.getProperty("otaku.modelTests") == "true")

        val dir = System.getProperty("otaku.modelDir") ?: "build/test-models"
        // Only the two detection files: the readers and the cleaner are not needed here.
        val manifest = ModelManifestSpec(
            detector = ModelManifest.detector, bubbles = ModelManifest.bubbles,
            japaneseReader = emptyList(), paddleReader = emptyList(), cleaner = emptyList(),
        )
        val client = HttpClient(OkHttp)
        val store = ModelStore(client, dir, manifest)
        client.use { assertEquals(ModelDownload.Done, store.ensure(SourceScript.Japanese).last()) }

        val bubbles = OnnxSessions(store::path).use { OnnxTextDetector(it).detect(page()) }

        assertTrue(bubbles.size >= 2, "expected at least 2 bubbles, got $bubbles")
        assertNotNull(bubbles.firstOrNull { it.text.inside(first) }, "no text box inside the first balloon: $bubbles")
        assertNotNull(bubbles.firstOrNull { it.text.inside(second) }, "no text box inside the second balloon: $bubbles")
        // The bubble model must have run: a text box in each ellipse is linked to a balloon around its centre.
        assertNotNull(
            bubbles.firstOrNull { it.text.inside(first) && it.balloon.coversCentreOf(first) },
            "no balloon found around the first ellipse: $bubbles",
        )
        assertNotNull(
            bubbles.firstOrNull { it.text.inside(second) && it.balloon.coversCentreOf(second) },
            "no balloon found around the second ellipse: $bubbles",
        )
    }

    private fun Box?.coversCentreOf(oval: Rect): Boolean {
        if (this == null) return false
        val cx = (oval.left + oval.right) / 2f
        val cy = (oval.top + oval.bottom) / 2f
        return cx in left..right && cy in top..bottom
    }

    /** The text box's centre is inside the ellipse and its edges stay within the ellipse's bounds. */
    private fun Box.inside(oval: Rect): Boolean {
        val cx = (left + right) / 2f
        val cy = (top + bottom) / 2f
        val rx = oval.width / 2f
        val ry = oval.height / 2f
        val dx = (cx - (oval.left + rx)) / rx
        val dy = (cy - (oval.top + ry)) / ry
        return dx * dx + dy * dy <= 1f &&
            left >= oval.left && top >= oval.top && right <= oval.right && bottom <= oval.bottom
    }

    private fun page(): PixelImage {
        val surface = Surface.makeRasterN32Premul(840, 960)
        val canvas = surface.canvas
        canvas.clear(0xFFFFFFFF.toInt())
        val outline = Paint().apply {
            color = 0xFF000000.toInt()
            mode = PaintMode.STROKE
            strokeWidth = 5f
            isAntiAlias = true
        }
        canvas.drawOval(first, outline)
        canvas.drawOval(second, outline)

        val typeface = assertNotNull(
            FontMgr.default.matchFamilyStyleCharacter(null, FontStyle.NORMAL, arrayOf("ja"), '今'.code),
            "no CJK font on this machine",
        )
        val font = Font(typeface, 52f)
        val ink = Paint().apply { color = 0xFF000000.toInt(); isAntiAlias = true }

        // 今日こそ as one column, centred in the tall balloon.
        val column = "今日こそ"
        val columnTop = first.top + (first.height - column.length * 60f) / 2f
        column.forEachIndexed { i, c ->
            canvas.drawString(c.toString(), first.left + first.width / 2f - 26f, columnTop + 52f + i * 60f, font, ink)
        }

        // 決着をつける as one row, centred in the wide balloon.
        val row = "決着をつける"
        val rowWidth = font.measureTextWidth(row)
        canvas.drawString(row, second.left + (second.width - rowWidth) / 2f, second.top + second.height / 2f + 18f, font, ink)

        val png = assertNotNull(surface.makeImageSnapshot().encodeToData(EncodedImageFormat.PNG)).bytes
        return decodePng(png)
    }
}
