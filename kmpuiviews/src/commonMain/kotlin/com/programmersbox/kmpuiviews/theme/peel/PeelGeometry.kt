package com.programmersbox.kmpuiviews.theme.peel

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import kotlin.math.hypot

/**
 * [remaining] is the part of the old screen still stuck down.
 * [flap] is the peeled part, already reflected across the fold line.
 * Both are empty when they have fewer than 3 points.
 */
data class PeelShapes(val remaining: List<Offset>, val flap: List<Offset>)

/**
 * Sticker peel from the top-end corner toward the opposite bottom corner (screen coordinates, y down).
 */
fun peelShapes(size: Size, progress: Float, rtl: Boolean): PeelShapes {
    val w = size.width
    val h = size.height
    val diagonal = hypot(w, h)
    if (diagonal == 0f) return PeelShapes(emptyList(), emptyList())

    val corner = if (rtl) Offset.Zero else Offset(w, 0f)
    val far = if (rtl) Offset(w, h) else Offset(0f, h)
    val ux = (far.x - corner.x) / diagonal
    val uy = (far.y - corner.y) / diagonal
    val d = progress.coerceIn(0f, 1f) * 1.05f * diagonal

    fun side(p: Offset) = (p.x - corner.x) * ux + (p.y - corner.y) * uy - d

    val rect = listOf(Offset.Zero, Offset(w, 0f), Offset(w, h), Offset(0f, h))

    fun cut(poly: List<Offset>, keepFar: Boolean): List<Offset> {
        val sign = if (keepFar) 1f else -1f
        val out = mutableListOf<Offset>()
        for (i in poly.indices) {
            val a = poly[i]
            val b = poly[(i + 1) % poly.size]
            val sa = side(a) * sign
            val sb = side(b) * sign
            if (sa >= 0f) out.add(a)
            if (sa * sb < 0f) {
                val t = sa / (sa - sb)
                out.add(Offset(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t))
            }
        }
        return out
    }

    val remaining = cut(rect, keepFar = true)
    val flap = cut(rect, keepFar = false).map { p ->
        val s = side(p)
        Offset(p.x - 2 * s * ux, p.y - 2 * s * uy)
    }
    return PeelShapes(
        remaining = remaining.takeIf { it.size >= 3 } ?: emptyList(),
        flap = flap.takeIf { it.size >= 3 } ?: emptyList(),
    )
}
