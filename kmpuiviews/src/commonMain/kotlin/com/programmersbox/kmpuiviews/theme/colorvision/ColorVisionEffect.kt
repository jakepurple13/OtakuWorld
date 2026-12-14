package com.programmersbox.kmpuiviews.theme.colorvision

import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RenderEffect

/** Whether this platform can filter the whole window (Android needs API 31 for color-filter render effects). */
expect fun colorVisionSupported(): Boolean

/** A color-filter render effect for a row-major 3x3 [matrix], or null when the platform can't make one. */
expect fun colorVisionRenderEffect(matrix: FloatArray): RenderEffect?

/** The 3x3 matrix the theme root applies right now (animated), or null when there is no effect. */
val LocalColorVisionMatrix: ProvidableCompositionLocal<FloatArray?> = compositionLocalOf { null }

/** The theme root's color vision layer, for content drawn outside the root (such as the desktop title bar). */
val LocalColorVisionModifier: ProvidableCompositionLocal<Modifier> = compositionLocalOf { Modifier }
