package com.programmersbox.manga.pagetranslate.reader

import com.programmersbox.manga.pagetranslate.model.PixelImage
import com.programmersbox.manga.pagetranslate.model.encodePng
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.respondError
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.test.runTest
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class PageImageLoaderTest {
    // Solid colour, so lossy formats decode back to (nearly) the same pixels.
    private val png = PixelImage(8, 6, IntArray(48) { 0xFF3366CC.toInt() }).encodePng()

    private fun encoded(format: EncodedImageFormat): ByteArray =
        requireNotNull(Image.makeFromEncoded(png).encodeToData(format, 95)).bytes

    private fun assertSolidPage(image: PixelImage) {
        assertEquals(8, image.width)
        assertEquals(6, image.height)
        val p = image.argb[0]
        assertTrue(kotlin.math.abs(((p shr 16) and 0xFF) - 0x33) <= 4 && kotlin.math.abs((p and 0xFF) - 0xCC) <= 4, "pixel %08x".format(p))
    }

    private val noHttp = HttpClient(MockEngine { error("no request expected") })

    @Test
    fun fileUrl_withEncodedSpaces_readsFromDisk() = runTest {
        val dir = File(createTempDirectory("pil").toFile(), "Application Support").apply { mkdirs() }
        val page = File(dir, "1.png").apply { writeBytes(png) }
        val url = "file://" + page.absolutePath.replace(" ", "%20")

        assertSolidPage(PageImageLoader(noHttp).load(url, emptyMap()))
    }

    @Test
    fun httpUrl_sendsReaderHeaders() = runTest {
        var referer: String? = null
        val client = HttpClient(MockEngine { request ->
            referer = request.headers["Referer"]
            respond(png, HttpStatusCode.OK)
        })

        assertSolidPage(PageImageLoader(client).load("https://img.example/1.png", mapOf("Referer" to "https://source.example/")))
        assertEquals("https://source.example/", referer)
    }

    @Test
    fun decodesJpegAndWebp() = runTest {
        for (format in listOf(EncodedImageFormat.JPEG, EncodedImageFormat.WEBP)) {
            val bytes = encoded(format)
            val client = HttpClient(MockEngine { respond(bytes, HttpStatusCode.OK) })
            assertSolidPage(PageImageLoader(client).load("https://img.example/p", emptyMap()))
        }
    }

    @Test
    fun httpError_throws() = runTest {
        val client = HttpClient(MockEngine { respondError(HttpStatusCode.Forbidden) })
        assertFailsWith<IllegalStateException> { PageImageLoader(client).load("https://img.example/p", emptyMap()) }
    }
}
