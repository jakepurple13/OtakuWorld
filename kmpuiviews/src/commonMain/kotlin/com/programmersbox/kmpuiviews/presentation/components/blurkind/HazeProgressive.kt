package com.programmersbox.kmpuiviews.presentation.components.blurkind

import androidx.compose.animation.core.EaseOut
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.LinearGradientShader
import androidx.compose.ui.graphics.luminance
import dev.chrisbanes.haze.HazeProgressive
import dev.chrisbanes.haze.blur.HazeBlurStyle
import dev.chrisbanes.haze.blur.material3.Material3
import dev.chrisbanes.haze.blur.materials.CupertinoMaterials
import dev.chrisbanes.haze.blur.materials.FluentMaterials
import dev.chrisbanes.haze.blur.materials.HazeMaterials

/**
 * Stops for a fade from full blur at position 0 to none at `length` (clamped to 0.1..1) and beyond.
 * Positions are ascending in 0..1, intensities descending in 0..1.
 */
internal fun fadeStops(curve: FadeCurve, length: Float, steps: Int = 8): List<Pair<Float, Float>> {
    val len = length.coerceIn(0.1f, 1f)
    val stops = (0..steps).map { i ->
        val t = i / steps.toFloat()
        val intensity = when (curve) {
            FadeCurve.Linear -> 1f - t
            FadeCurve.Ease -> EaseOut.transform(1f - t)
        }
        (t * len) to intensity.coerceIn(0f, 1f)
    }
    return if (len < 1f) stops + (1f to 0f) else stops
}

/** Gradient shader for a progressive blur: strong at the top edge when [strongAtTop], else at the bottom. */
internal fun progressiveFor(options: HazeBlurOptionsInfo, strongAtTop: Boolean): HazeProgressive {
    val stops = fadeStops(options.fadeCurve, options.fadeLength)
        .let { s -> if (strongAtTop) s else s.map { (p, i) -> (1f - p) to i }.reversed() }
    val positions = stops.map { it.first }
    val colors = stops.map { Color.Black.copy(alpha = it.second) }
    return HazeProgressive.forShader { size ->
        LinearGradientShader(
            from = Offset.Zero,
            to = Offset(0f, size.height),
            colors = colors,
            colorStops = positions,
        )
    }
}

@Composable
fun rememberHazeMaterialStyle(id: String): HazeBlurStyle {
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    return when (id) {
        "Haze.UltraThin" -> HazeMaterials.ultraThin()
        "Haze.Thin" -> HazeMaterials.thin()
        "Haze.Regular" -> HazeMaterials.regular()
        "Haze.Thick" -> HazeMaterials.thick()
        "Haze.UltraThick" -> HazeMaterials.ultraThick()
        "Cupertino.UltraThin" -> CupertinoMaterials.ultraThin()
        "Cupertino.Thin" -> CupertinoMaterials.thin()
        "Cupertino.Regular" -> CupertinoMaterials.regular()
        "Cupertino.Thick" -> CupertinoMaterials.thick()
        "Fluent.Acrylic" -> FluentMaterials.acrylicDefault(dark)
        "Fluent.AcrylicBase" -> FluentMaterials.acrylicBase(dark)
        "Fluent.ThinAcrylic" -> FluentMaterials.thinAcrylic(dark)
        "Fluent.AccentAcrylic" -> FluentMaterials.accentAcrylicDefault(MaterialTheme.colorScheme.primary, dark)
        "Fluent.AccentAcrylicBase" -> FluentMaterials.accentAcrylicBase(MaterialTheme.colorScheme.primary, dark)
        "Fluent.Mica" -> FluentMaterials.mica(dark)
        "Fluent.MicaAlt" -> FluentMaterials.micaAlt(dark)
    else -> HazeBlurStyle.Material3()
    }
}

@Composable
internal fun tintColor(source: TintSource): Color {
    val scheme = MaterialTheme.colorScheme
    return when (source) {
        TintSource.Surface -> scheme.surface
        TintSource.Gray -> if (scheme.surface.luminance() < 0.5f) Color(0xFF252525) else Color(0xFFA6A6A6)
        TintSource.Accent -> scheme.primaryContainer
    }
}
