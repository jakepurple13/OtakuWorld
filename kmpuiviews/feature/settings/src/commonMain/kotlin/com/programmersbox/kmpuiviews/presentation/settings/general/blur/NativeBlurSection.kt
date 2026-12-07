package com.programmersbox.kmpuiviews.presentation.settings.general.blur

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ListItemDefaults
import androidx.compose.runtime.Composable
import com.programmersbox.datastore.NewSettingsHandling
import com.programmersbox.kmpuiviews.presentation.components.blurkind.BlurRanges

data class NativeBlurValues(
    val progressive: Boolean,
    val radius: Float,
    val fade: Float,
    val tint: Float,
) {
    companion object {
        val Default = NativeBlurValues(
            progressive = NewSettingsHandling.NATIVE_BLUR_PROGRESSIVE_DEFAULT,
            radius = NewSettingsHandling.NATIVE_BLUR_RADIUS_DEFAULT,
            fade = NewSettingsHandling.NATIVE_BLUR_FADE_DEFAULT,
            tint = NewSettingsHandling.NATIVE_BLUR_TINT_DEFAULT,
        )
    }
}

internal val blurShapeOptions = listOf(false to "Uniform", true to "Progressive")

internal fun blurShapeHelp(progressive: Boolean) =
    if (progressive) "Strong at the screen edge, clear toward the content"
    else "Same blur across the whole bar"

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun NativeBlurSection(
    values: NativeBlurValues,
    onValues: (NativeBlurValues) -> Unit,
) {
    val default = NativeBlurValues.Default
    val count = if (values.progressive) 4 else 3
    val radiusIndex = count - 2
    Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
        BlurSegmentedRow(
            label = "Blur shape",
            options = blurShapeOptions,
            selected = values.progressive,
            default = default.progressive,
            onSelect = { onValues(values.copy(progressive = it)) },
            help = blurShapeHelp(values.progressive),
            shapes = ListItemDefaults.segmentedShapes(0, count),
        )
        AnimatedVisibility(
            visible = values.progressive,
            enter = expandVertically(),
            exit = shrinkVertically(),
        ) {
            BlurSliderRow(
                label = "Fade length",
                value = values.fade,
                default = default.fade,
                range = BlurRanges.NATIVE_FADE,
                step = 0.05f,
                format = BlurFormat::percent,
                onValueChange = { onValues(values.copy(fade = it)) },
                help = "How far the blur reaches past the bar",
                shapes = ListItemDefaults.segmentedShapes(1, 4),
            )
        }
        BlurSliderRow(
            label = "Blur radius",
            value = values.radius,
            default = default.radius,
            range = BlurRanges.NATIVE_RADIUS,
            step = 1f,
            format = BlurFormat::dp,
            onValueChange = { onValues(values.copy(radius = it)) },
            help = "At the strongest point",
            shapes = ListItemDefaults.segmentedShapes(radiusIndex, count),
        )
        BlurSliderRow(
            label = "Tint",
            value = values.tint,
            default = default.tint,
            range = BlurRanges.NATIVE_TINT,
            step = 0.05f,
            format = BlurFormat::percent,
            onValueChange = { onValues(values.copy(tint = it)) },
            help = "Surface color behind the bar text",
            shapes = ListItemDefaults.segmentedShapes(radiusIndex + 1, count),
        )
        BlurNote("Progressive needs Android 13+, Uniform needs Android 12+. Desktop shows no blur yet.")
    }
}
