package com.programmersbox.kmpuiviews.theme.colorvision

import androidx.compose.ui.graphics.ColorMatrix
import com.programmersbox.datastore.ColorBlindnessType
import com.programmersbox.datastore.ColorVisionMode
import kotlin.math.abs

/**
 * 3x3 row-major color vision matrices: daltonize-style correction or plain simulation.
 */
object ColorVisionMatrix {
    private val identity = floatArrayOf(
        1f, 0f, 0f,
        0f, 1f, 0f,
        0f, 0f, 1f,
    )

    // Simulation matrices, same values as the old simulation filter.
    private fun simulation(type: ColorBlindnessType): FloatArray? = when (type) {
        ColorBlindnessType.None -> null
        ColorBlindnessType.Protanopia -> floatArrayOf(
            0.567f, 0.433f, 0f,
            0.558f, 0.442f, 0f,
            0f, 0.242f, 0.758f,
        )

        ColorBlindnessType.Deuteranopia -> floatArrayOf(
            0.625f, 0.375f, 0f,
            0.7f, 0.3f, 0f,
            0f, 0.3f, 0.7f,
        )

        ColorBlindnessType.Tritanopia -> floatArrayOf(
            0.95f, 0.05f, 0f,
            0f, 0.433f, 0.567f,
            0f, 0.475f, 0.525f,
        )
    }

    // Error redistribution: pushes the lost channel difference into the channels that are still seen.
    private fun errorShift(type: ColorBlindnessType): FloatArray = when (type) {
        ColorBlindnessType.Tritanopia -> floatArrayOf(
            1f, 0f, 0.7f,
            0f, 1f, 0.7f,
            0f, 0f, 0f,
        )

        else -> floatArrayOf(
            0f, 0f, 0f,
            0.7f, 1f, 0f,
            0.7f, 0f, 1f,
        )
    }

    private fun multiply(a: FloatArray, b: FloatArray) = FloatArray(9) { i ->
        val r = i / 3
        val c = i % 3
        a[r * 3] * b[c] + a[r * 3 + 1] * b[3 + c] + a[r * 3 + 2] * b[6 + c]
    }

    /** Null when [type] is None or [strength] <= 0. [strength] is clamped to 0..1. */
    fun of(type: ColorBlindnessType, mode: ColorVisionMode, strength: Float): FloatArray? {
        val s = simulation(type) ?: return null
        if (strength <= 0f) return null
        val k = strength.coerceAtMost(1f)
        val full = when (mode) {
            ColorVisionMode.Simulate -> s
            else -> {
                // C = I + E * (I - S)
                val delta = multiply(errorShift(type), FloatArray(9) { identity[it] - s[it] })
                FloatArray(9) { identity[it] + delta[it] }
            }
        }
        return FloatArray(9) { identity[it] + k * (full[it] - identity[it]) }
    }

    /** Null when the matrix is (nearly) singular. */
    fun invert(m: FloatArray): FloatArray? {
        val c00 = m[4] * m[8] - m[5] * m[7]
        val c01 = m[5] * m[6] - m[3] * m[8]
        val c02 = m[3] * m[7] - m[4] * m[6]
        val det = m[0] * c00 + m[1] * c01 + m[2] * c02
        if (abs(det) < 1e-3f) return null
        val d = 1f / det
        return floatArrayOf(
            c00 * d, (m[2] * m[7] - m[1] * m[8]) * d, (m[1] * m[5] - m[2] * m[4]) * d,
            c01 * d, (m[0] * m[8] - m[2] * m[6]) * d, (m[2] * m[3] - m[0] * m[5]) * d,
            c02 * d, (m[1] * m[6] - m[0] * m[7]) * d, (m[0] * m[4] - m[1] * m[3]) * d,
        )
    }

    fun toColorMatrix(m: FloatArray) = ColorMatrix(
        floatArrayOf(
            m[0], m[1], m[2], 0f, 0f,
            m[3], m[4], m[5], 0f, 0f,
            m[6], m[7], m[8], 0f, 0f,
            0f, 0f, 0f, 1f, 0f,
        )
    )
}
