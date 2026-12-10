package com.programmersbox.manga.pagetranslate.model

import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals

class PageModelsTest {
    @Test
    fun pageResult_roundTripsJson() {
        val result = PageResult(
            pageUrl = "https://example.com/1.png",
            width = 800,
            height = 1200,
            sourceLang = "ja",
            targetLang = "en",
            bubbles = listOf(
                Bubble(0, Box(1f, 2f, 3f, 4f), Box(0f, 0f, 5f, 6f), isSfx = false, vertical = true, source = "こんにちは", translation = "Hello"),
                Bubble(1, Box(1f, 2f, 3f, 4f), null, isSfx = true, vertical = false),
            ),
        )
        assertEquals(result, Json.decodeFromString<PageResult>(Json.encodeToString(result)))
    }

    @Test
    fun scriptFor_mapsJapaneseOnly() {
        assertEquals(SourceScript.Japanese, scriptFor("ja"))
        listOf("es", "zh", "en").forEach { assertEquals(SourceScript.PaddleBuiltIn, scriptFor(it)) }
    }

    @Test
    fun pixelImage_pngRoundTrip() {
        val argb = intArrayOf(0xFFFF0000.toInt(), 0xFF00FF00.toInt(), 0xFF0000FF.toInt(), 0xFFFFFFFF.toInt())
        val decoded = decodePng(PixelImage(2, 2, argb).encodePng())
        assertEquals(2, decoded.width)
        assertEquals(2, decoded.height)
        assertContentEquals(argb, decoded.argb)
    }
}
