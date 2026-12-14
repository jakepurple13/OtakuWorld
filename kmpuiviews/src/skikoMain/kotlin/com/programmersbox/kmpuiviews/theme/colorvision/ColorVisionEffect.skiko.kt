package com.programmersbox.kmpuiviews.theme.colorvision

import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.asComposeRenderEffect
import org.jetbrains.skia.ColorFilter
import org.jetbrains.skia.ImageFilter

actual fun colorVisionSupported(): Boolean = true

actual fun colorVisionRenderEffect(matrix: FloatArray): RenderEffect? =
    ImageFilter.makeColorFilter(
        ColorFilter.makeMatrix(org.jetbrains.skia.ColorMatrix(ColorVisionMatrix.toColorMatrix(matrix).values)),
        null,
        null,
    ).asComposeRenderEffect()
