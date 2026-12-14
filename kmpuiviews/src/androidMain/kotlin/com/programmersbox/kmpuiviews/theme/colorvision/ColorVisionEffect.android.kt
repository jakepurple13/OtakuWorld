package com.programmersbox.kmpuiviews.theme.colorvision

import android.graphics.ColorMatrixColorFilter
import android.os.Build
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.asComposeRenderEffect

actual fun colorVisionSupported(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

actual fun colorVisionRenderEffect(matrix: FloatArray): RenderEffect? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null
    return android.graphics.RenderEffect
        .createColorFilterEffect(ColorMatrixColorFilter(ColorVisionMatrix.toColorMatrix(matrix).values))
        .asComposeRenderEffect()
}
