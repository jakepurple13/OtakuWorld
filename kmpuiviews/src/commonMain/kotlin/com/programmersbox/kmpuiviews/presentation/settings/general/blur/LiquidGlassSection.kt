package com.programmersbox.kmpuiviews.presentation.settings.general.blur

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ListItemDefaults
import androidx.compose.runtime.Composable

data class LiquidGlassValues(
    val blurAmount: Float,
    val lensHeight: Float,
    val lensStrength: Float,
    val depthEffect: Boolean,
    val colorFringe: Boolean,
) {
    companion object {
        val Default = LiquidGlassValues(
            blurAmount = 1f,
            lensHeight = 12f,
            lensStrength = 32f,
            depthEffect = true,
            colorFringe = true,
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun LiquidGlassSection(
    values: LiquidGlassValues,
    onValues: (LiquidGlassValues) -> Unit,
) {
    val default = LiquidGlassValues.Default
    Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
        BlurSliderRow(
            label = "Blur",
            value = values.blurAmount,
            default = default.blurAmount,
            range = 0f..10f,
            step = 1f,
            format = BlurFormat::whole,
            onValueChange = { onValues(values.copy(blurAmount = it)) },
            shapes = ListItemDefaults.segmentedShapes(0, 5),
        )
        BlurSliderRow(
            label = "Lens height",
            value = values.lensHeight,
            default = default.lensHeight,
            range = 1f..100f,
            step = 1f,
            format = BlurFormat::dp,
            onValueChange = { onValues(values.copy(lensHeight = it)) },
            help = "How far in from the edge the glass bends",
            shapes = ListItemDefaults.segmentedShapes(1, 5),
        )
        BlurSliderRow(
            label = "Lens strength",
            value = values.lensStrength,
            default = default.lensStrength,
            range = 1f..100f,
            step = 1f,
            format = BlurFormat::dp,
            onValueChange = { onValues(values.copy(lensStrength = it)) },
            shapes = ListItemDefaults.segmentedShapes(2, 5),
        )
        BlurSwitchRow(
            label = "Depth",
            checked = values.depthEffect,
            default = default.depthEffect,
            onCheckedChange = { onValues(values.copy(depthEffect = it)) },
            shapes = ListItemDefaults.segmentedShapes(3, 5),
        )
        BlurSwitchRow(
            label = "Color fringe",
            checked = values.colorFringe,
            default = default.colorFringe,
            onCheckedChange = { onValues(values.copy(colorFringe = it)) },
            shapes = ListItemDefaults.segmentedShapes(4, 5),
        )
    }
}
