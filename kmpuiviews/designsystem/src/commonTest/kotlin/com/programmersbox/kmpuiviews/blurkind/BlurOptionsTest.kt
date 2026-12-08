package com.programmersbox.kmpuiviews.blurkind

import com.programmersbox.kmpuiviews.presentation.components.blurkind.BlurQuality
import com.programmersbox.kmpuiviews.presentation.components.blurkind.BlurRanges
import com.programmersbox.kmpuiviews.presentation.components.blurkind.HazeBlurOptionsInfo
import com.programmersbox.kmpuiviews.presentation.components.blurkind.HazeOptionsInfo
import com.programmersbox.kmpuiviews.presentation.components.blurkind.toHazeMode
import dev.chrisbanes.haze.HazePerformanceMode
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class BlurOptionsTest {
    @Test
    fun oldGlassJsonDecodesWithNewDefaults() {
        val old = """{"refractionStrength":0.5,"blurRadius":30}"""
        val info = Json.decodeFromString<HazeOptionsInfo>(old)
        assertEquals(0.5f, info.refractionStrength)
        assertEquals(30, info.blurRadius)
        assertTrue(info.continuousCorners)
        assertEquals(0.7f, info.rimIntensity)
        assertEquals(0.42f, info.outlineTopBottom)
        assertEquals(BlurQuality.Performance, info.quality)
    }

    @Test
    fun specularExponentDefaultFitsRange() {
        assertTrue(HazeOptionsInfo().specularExponent in BlurRanges.SPECULAR_EXPONENT)
    }

    @Test
    fun withMaterialCopiesMaterialValues() {
        val i = HazeBlurOptionsInfo().withMaterial("Fluent.Mica")
        assertEquals(240f, i.blurRadius)
        assertEquals(0.92f, i.tint)
        assertEquals(0f, i.noise)
        assertFalse(i.isEdited)
        assertTrue(i.copy(tint = 0.5f).isEdited)
        assertFalse(i.copy(tint = i.tint + 0.001f).isEdited)
    }

    @Test
    fun qualityMapsToHazeModes() {
        assertEquals(HazePerformanceMode.Balanced, BlurQuality.Balanced.toHazeMode())
        assertEquals(HazePerformanceMode.Performance, BlurQuality.Performance.toHazeMode())
        assertEquals(HazePerformanceMode.Quality, BlurQuality.Quality.toHazeMode())
    }
}
