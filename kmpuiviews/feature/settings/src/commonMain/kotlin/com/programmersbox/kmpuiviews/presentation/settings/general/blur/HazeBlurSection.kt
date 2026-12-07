package com.programmersbox.kmpuiviews.presentation.settings.general.blur

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import com.programmersbox.kmpuiviews.presentation.components.blurkind.BlurQuality
import com.programmersbox.kmpuiviews.presentation.components.blurkind.BlurRanges
import com.programmersbox.kmpuiviews.presentation.components.blurkind.FadeCurve
import com.programmersbox.kmpuiviews.presentation.components.blurkind.HazeBlurOptionsInfo
import com.programmersbox.kmpuiviews.presentation.components.blurkind.HazeMaterialCatalog

internal val qualityOptions = BlurQuality.entries.map { it to it.name }

internal fun qualityHelp(quality: BlurQuality) = when (quality) {
    BlurQuality.Performance -> "Cheapest. Fine detail behind the bar blurs a little differently."
    BlurQuality.Balanced -> "Middle ground. Needed for continuous corners."
    BlurQuality.Quality -> "Full platform blur. Costs the most battery."
}

private val fadeCurveOptions = FadeCurve.entries.map { it to it.name }

private fun fadeCurveHelp(curve: FadeCurve) = when (curve) {
    FadeCurve.Ease -> "Eases out, so the edge of the blur is hard to spot"
    FadeCurve.Linear -> "Even fade from strong to clear"
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun HazeBlurSection(
    options: HazeBlurOptionsInfo,
    progressive: Boolean,
    moreExpanded: Boolean,
    onOptions: (HazeBlurOptionsInfo) -> Unit,
    onProgressive: (Boolean) -> Unit,
    onToggleMore: () -> Unit,
) {
    val default = HazeBlurOptionsInfo()
    // Radius, tint and noise reset to the picked material's values, so a reset clears "Edited".
    val material = HazeMaterialCatalog.byId(options.materialId)

    Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
        SegmentedListItem(
            onClick = {},
            colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
            shapes = ListItemDefaults.segmentedShapes(0, 3),
            content = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Material", style = MaterialTheme.typography.bodyLarge)
                    HazeMaterialPicker(
                        materialId = options.materialId,
                        edited = options.isEdited,
                        onSelect = { onOptions(options.withMaterial(it)) },
                    )
                }
            }
        )
        BlurSegmentedRow(
            label = "Blur shape",
            options = blurShapeOptions,
            selected = progressive,
            default = true,
            onSelect = onProgressive,
            help = blurShapeHelp(progressive),
            shapes = ListItemDefaults.segmentedShapes(1, 3),
        )
        BlurSegmentedRow(
            label = "Quality",
            options = qualityOptions,
            selected = options.quality,
            default = default.quality,
            onSelect = { onOptions(options.copy(quality = it)) },
            help = qualityHelp(options.quality),
            shapes = ListItemDefaults.segmentedShapes(2, 3),
        )

        MoreOptionsSection(
            expanded = moreExpanded,
            count = if (progressive) 6 else 4,
            onToggle = onToggleMore,
        ) {
            BlurGroupHeader("Blur")
            BlurSliderRow(
                label = "Blur radius",
                value = options.blurRadius,
                default = material.blurRadius,
                range = BlurRanges.HAZE_RADIUS,
                step = 2f,
                format = BlurFormat::dp,
                onValueChange = { onOptions(options.copy(blurRadius = it)) },
                shapes = ListItemDefaults.segmentedShapes(0, 4),
            )
            BlurSliderRow(
                label = "Tint",
                value = options.tint,
                default = material.tint,
                range = BlurRanges.HAZE_TINT,
                step = 0.01f,
                format = BlurFormat::percent,
                onValueChange = { onOptions(options.copy(tint = it)) },
                help = "Material color laid over the blur",
                shapes = ListItemDefaults.segmentedShapes(1, 4),
            )
            BlurSliderRow(
                label = "Noise",
                value = options.noise,
                default = material.noise,
                range = BlurRanges.HAZE_NOISE,
                step = 0.01f,
                format = BlurFormat::percent,
                onValueChange = { onOptions(options.copy(noise = it)) },
                help = "Fine grain that makes it read as frosted",
                shapes = ListItemDefaults.segmentedShapes(2, 4),
            )
            BlurSliderRow(
                label = "Opacity",
                value = options.opacity,
                default = default.opacity,
                range = BlurRanges.HAZE_OPACITY,
                step = 0.05f,
                format = BlurFormat::percent,
                onValueChange = { onOptions(options.copy(opacity = it)) },
                help = "Fades the whole effect",
                shapes = ListItemDefaults.segmentedShapes(3, 4),
            )
            AnimatedVisibility(
                visible = progressive,
                enter = expandVertically(),
                exit = shrinkVertically(),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                    BlurGroupHeader("Shape")
                    BlurSliderRow(
                        label = "Fade length",
                        value = options.fadeLength,
                        default = default.fadeLength,
                        range = BlurRanges.HAZE_FADE_LENGTH,
                        step = 0.05f,
                        format = BlurFormat::percent,
                        onValueChange = { onOptions(options.copy(fadeLength = it)) },
                        help = "How much of the bar the fade covers",
                        shapes = ListItemDefaults.segmentedShapes(0, 2),
                    )
                    BlurSegmentedRow(
                        label = "Fade curve",
                        options = fadeCurveOptions,
                        selected = options.fadeCurve,
                        default = default.fadeCurve,
                        onSelect = { onOptions(options.copy(fadeCurve = it)) },
                        help = fadeCurveHelp(options.fadeCurve),
                        shapes = ListItemDefaults.segmentedShapes(1, 2),
                    )
                }
            }
        }
    }
}
