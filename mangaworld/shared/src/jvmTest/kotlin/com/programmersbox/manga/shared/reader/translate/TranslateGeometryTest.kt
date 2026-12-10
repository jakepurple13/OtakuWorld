package com.programmersbox.manga.shared.reader.translate

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import com.programmersbox.manga.pagetranslate.model.Box
import kotlin.test.Test
import kotlin.test.assertEquals

class TranslateGeometryTest {
    @Test
    fun fitRect_lettersboxesTallImageInWideBox() {
        // 100x200 image in 400x400: scaled 2x to 200x400, centred horizontally.
        assertEquals(Rect(100f, 0f, 300f, 400f), fitRect(100, 200, Size(400f, 400f)))
        assertEquals(Rect.Zero, fitRect(0, 200, Size(400f, 400f)))
    }

    @Test
    fun imageBox_mapsThroughFitRect() {
        val fit = fitRect(100, 200, Size(400f, 400f))
        assertEquals(Rect(120f, 20f, 160f, 60f), Box(10f, 10f, 30f, 30f).toScreen(fit, 100, 200))
    }

    @Test
    fun fileSize_roundsToOneDecimal_orKilobytes() {
        assertEquals("10.5 MB", fileSize(10_502_045))
        assertEquals("49 KB", fileSize(48_538))
    }
}
