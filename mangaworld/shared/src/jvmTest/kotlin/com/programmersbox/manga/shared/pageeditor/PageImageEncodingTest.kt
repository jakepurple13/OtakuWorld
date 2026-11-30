package com.programmersbox.manga.shared.pageeditor

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.runComposeUiTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class PageImageEncodingTest {
    // ImageBitmap needs the Compose graphics registry, so build it inside runComposeUiTest.
    private fun withImg(body: (ImageBitmap) -> Unit) = runComposeUiTest {
        val img = ImageBitmap(4, 4).also {
            Canvas(it).drawRect(Rect(0f, 0f, 4f, 4f), Paint().apply { color = Color.Red })
        }
        body(img)
    }

    @Test fun png_magic() = withImg { img -> assertContentEquals(byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte()), encodePageImage(img, PageImageFormat.Png).copyOf(4)) }
    @Test fun jpeg_magic() = withImg { img -> assertContentEquals(byteArrayOf(0xFF.toByte(), 0xD8.toByte()), encodePageImage(img, PageImageFormat.Jpeg).copyOf(2)) }
    @Test fun webp_magic() = withImg { img -> val b = encodePageImage(img, PageImageFormat.Webp); assertEquals("RIFF", b.decodeToString(0, 4)); assertEquals("WEBP", b.decodeToString(8, 12)) }
    @Test fun file_name() = assertEquals("Hollow-Lantern_Chapter-112-The-Lantern_p14", pageFileName("Hollow Lantern", "Chapter 112: The Lantern", 13, false))
    @Test fun file_name_edit_and_no_chapter() = assertEquals("Hollow-Lantern_p1_edit", pageFileName("Hollow Lantern!", null, 0, true))
    @Test fun file_name_empty_title() = assertEquals("page_p3", pageFileName("  ", "", 2, false))
    @Test fun file_name_caps_parts() = assertEquals("${"a".repeat(40)}_p1", pageFileName("a".repeat(60), null, 0, false))
    @Test fun estimate_png() = assertEquals(734832L, estimateBytes(1080, 1620, PageImageFormat.Png))
    @Test fun estimate_webp() = assertEquals(139968L, estimateBytes(1080, 1620, PageImageFormat.Webp))
}
