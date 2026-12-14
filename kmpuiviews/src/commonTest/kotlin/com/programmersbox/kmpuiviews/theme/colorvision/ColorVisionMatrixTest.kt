package com.programmersbox.kmpuiviews.theme.colorvision

import com.programmersbox.datastore.ColorBlindnessType
import com.programmersbox.datastore.ColorVisionMode
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ColorVisionMatrixTest {
    private fun assertClose(expected: FloatArray, actual: FloatArray?, tolerance: Float = 1e-3f) {
        assertNotNull(actual)
        assertEquals(expected.size, actual.size)
        expected.indices.forEach {
            assertTrue(
                abs(expected[it] - actual[it]) <= tolerance,
                "index $it expected ${expected[it]} but was ${actual[it]}"
            )
        }
    }

    @Test
    fun noneAndZeroStrengthGiveNull() {
        assertNull(ColorVisionMatrix.of(ColorBlindnessType.None, ColorVisionMode.Correct, 1f))
        assertNull(ColorVisionMatrix.of(ColorBlindnessType.Deuteranopia, ColorVisionMode.Correct, 0f))
    }

    @Test
    fun deuteranopiaCorrectFull() = assertClose(
        floatArrayOf(1f, 0f, 0f, -0.4375f, 1.4375f, 0f, 0.2625f, -0.5625f, 1.3f),
        ColorVisionMatrix.of(ColorBlindnessType.Deuteranopia, ColorVisionMode.Correct, 1f)
    )

    @Test
    fun protanopiaCorrectFull() = assertClose(
        floatArrayOf(1f, 0f, 0f, -0.2549f, 1.2549f, 0f, 0.3031f, -0.5451f, 1.242f),
        ColorVisionMatrix.of(ColorBlindnessType.Protanopia, ColorVisionMode.Correct, 1f)
    )

    @Test
    fun tritanopiaCorrectFull() = assertClose(
        floatArrayOf(1.05f, -0.3825f, 0.3325f, 0f, 1.2345f, -0.2345f, 0f, 0f, 1f),
        ColorVisionMatrix.of(ColorBlindnessType.Tritanopia, ColorVisionMode.Correct, 1f)
    )

    @Test
    fun simulateFullEqualsSimulationMatrix() = assertClose(
        floatArrayOf(.567f, .433f, 0f, .558f, .442f, 0f, 0f, .242f, .758f),
        ColorVisionMatrix.of(ColorBlindnessType.Protanopia, ColorVisionMode.Simulate, 1f)
    )

    @Test
    fun halfStrengthIsMidpoint() {
        val m = ColorVisionMatrix.of(ColorBlindnessType.Deuteranopia, ColorVisionMode.Correct, 0.5f)
        assertNotNull(m)
        assertTrue(abs(m[3] - -0.21875f) <= 1e-3f)
    }

    @Test
    fun strengthIsClamped() = assertClose(
        ColorVisionMatrix.of(ColorBlindnessType.Deuteranopia, ColorVisionMode.Correct, 1f)!!,
        ColorVisionMatrix.of(ColorBlindnessType.Deuteranopia, ColorVisionMode.Correct, 2f),
        tolerance = 0f
    )

    @Test
    fun invertRoundTripsInRangeColor() {
        val m = ColorVisionMatrix.of(ColorBlindnessType.Deuteranopia, ColorVisionMode.Correct, 0.7f)!!
        val inv = ColorVisionMatrix.invert(m)
        assertNotNull(inv)
        fun mul(a: FloatArray, v: FloatArray) = FloatArray(3) { r ->
            a[r * 3] * v[0] + a[r * 3 + 1] * v[1] + a[r * 3 + 2] * v[2]
        }
        val out = mul(m, mul(inv, floatArrayOf(0.5f, 0.5f, 0.5f)))
        assertClose(floatArrayOf(0.5f, 0.5f, 0.5f), out)
    }

    @Test
    fun invertReturnsNullForSingular() {
        assertNull(ColorVisionMatrix.invert(floatArrayOf(1f, 1f, 0f, 1f, 1f, 0f, 0f, 0f, 1f)))
    }

    @Test
    fun toColorMatrixLayout() {
        val m = floatArrayOf(1f, 2f, 3f, 4f, 5f, 6f, 7f, 8f, 9f)
        val v = ColorVisionMatrix.toColorMatrix(m).values
        assertEquals(20, v.size)
        assertClose(floatArrayOf(1f, 2f, 3f), v.copyOfRange(0, 3), 0f)
        assertClose(floatArrayOf(4f, 5f, 6f), v.copyOfRange(5, 8), 0f)
        assertClose(floatArrayOf(7f, 8f, 9f), v.copyOfRange(10, 13), 0f)
        assertClose(floatArrayOf(0f, 0f, 0f, 1f, 0f), v.copyOfRange(15, 20), 0f)
        assertEquals(0f, v[4]); assertEquals(0f, v[9]); assertEquals(0f, v[14])
    }
}
