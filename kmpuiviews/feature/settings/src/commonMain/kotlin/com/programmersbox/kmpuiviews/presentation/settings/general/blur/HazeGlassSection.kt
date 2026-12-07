package com.programmersbox.kmpuiviews.presentation.settings.general.blur

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ListItemDefaults
import androidx.compose.runtime.Composable
import com.programmersbox.kmpuiviews.presentation.components.blurkind.BlurQuality
import com.programmersbox.kmpuiviews.presentation.components.blurkind.BlurRanges
import com.programmersbox.kmpuiviews.presentation.components.blurkind.HazeOptionsInfo
import kotlin.math.roundToInt

private val cornerOptions = listOf(true to "Continuous", false to "Circular")

private fun cornerHelp(continuous: Boolean) =
    if (continuous) "Smooth iOS-style curve into the straight edge" else "Plain round corners"

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun HazeGlassSection(
    options: HazeOptionsInfo,
    moreExpanded: Boolean,
    onOptions: (HazeOptionsInfo) -> Unit,
    onToggleMore: () -> Unit,
) {
    val default = HazeOptionsInfo()

    Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
        BlurSliderRow(
            label = "Blur radius",
            value = options.blurRadius.toFloat(),
            default = default.blurRadius.toFloat(),
            range = BlurRanges.GLASS_BLUR_RADIUS,
            step = 1f,
            format = BlurFormat::dp,
            onValueChange = { onOptions(options.copy(blurRadius = it.roundToInt())) },
            shapes = ListItemDefaults.segmentedShapes(0, 6),
        )
        BlurSliderRow(
            label = "Refraction",
            value = options.refractionStrength,
            default = default.refractionStrength,
            range = BlurRanges.REFRACTION_STRENGTH,
            step = 0.05f,
            format = BlurFormat::percent,
            onValueChange = { onOptions(options.copy(refractionStrength = it)) },
            help = "How much the edges bend what is behind",
            shapes = ListItemDefaults.segmentedShapes(1, 6),
        )
        BlurSliderRow(
            label = "Depth",
            value = options.depth,
            default = default.depth,
            range = BlurRanges.DEPTH,
            step = 0.05f,
            format = BlurFormat::percent,
            onValueChange = { onOptions(options.copy(depth = it)) },
            help = "Shadow and thickness",
            shapes = ListItemDefaults.segmentedShapes(2, 6),
        )
        BlurSliderRow(
            label = "Color fringe",
            value = options.chromaticAberrationStrength,
            default = default.chromaticAberrationStrength,
            range = BlurRanges.CHROMATIC_ABERRATION,
            step = 0.05f,
            format = BlurFormat::percent,
            onValueChange = { onOptions(options.copy(chromaticAberrationStrength = it)) },
            shapes = ListItemDefaults.segmentedShapes(3, 6),
        )
        BlurSegmentedRow(
            label = "Corners",
            options = cornerOptions,
            selected = options.continuousCorners,
            default = default.continuousCorners,
            onSelect = { onOptions(options.copy(continuousCorners = it)) },
            help = cornerHelp(options.continuousCorners),
            warning = if (options.continuousCorners && options.quality == BlurQuality.Performance) {
                "Performance quality draws these as circular. Pick Balanced or Quality to see them."
            } else {
                null
            },
            shapes = ListItemDefaults.segmentedShapes(4, 6),
        )
        BlurSegmentedRow(
            label = "Quality",
            options = qualityOptions,
            selected = options.quality,
            default = default.quality,
            onSelect = { onOptions(options.copy(quality = it)) },
            help = qualityHelp(options.quality),
            shapes = ListItemDefaults.segmentedShapes(5, 6),
        )

        MoreOptionsSection(
            expanded = moreExpanded,
            count = 14,
            onToggle = onToggleMore,
        ) {
            BlurGroupHeader("Blur")
            BlurSliderRow(
                label = "Edge softness",
                value = options.edgeSoftness.toFloat(),
                default = default.edgeSoftness.toFloat(),
                range = BlurRanges.EDGE_SOFTNESS,
                step = 1f,
                format = BlurFormat::dp,
                onValueChange = { onOptions(options.copy(edgeSoftness = it.roundToInt())) },
            )

            BlurGroupHeader("Refraction")
            BlurSliderRow(
                label = "Edge band",
                value = options.refractionHeightFraction,
                default = default.refractionHeightFraction,
                range = BlurRanges.REFRACTION_HEIGHT_FRACTION,
                step = 0.05f,
                format = BlurFormat::percent,
                onValueChange = { onOptions(options.copy(refractionHeightFraction = it)) },
                help = "Share of the bar height that bends",
                shapes = ListItemDefaults.segmentedShapes(0, 2),
            )
            BlurSliderRow(
                label = "Displacement",
                value = options.refractionDisplacement.toFloat(),
                default = default.refractionDisplacement.toFloat(),
                range = BlurRanges.REFRACTION_DISPLACEMENT,
                step = 1f,
                format = BlurFormat::dp,
                onValueChange = { onOptions(options.copy(refractionDisplacement = it.roundToInt())) },
                shapes = ListItemDefaults.segmentedShapes(1, 2),
            )

            BlurGroupHeader("Light")
            BlurSliderRow(
                label = "Highlight",
                value = options.specularIntensity,
                default = default.specularIntensity,
                range = BlurRanges.SPECULAR_INTENSITY,
                step = 0.02f,
                format = BlurFormat::twoDecimals,
                onValueChange = { onOptions(options.copy(specularIntensity = it)) },
                shapes = ListItemDefaults.segmentedShapes(0, 4),
            )
            BlurSliderRow(
                label = "Highlight sharpness",
                value = options.specularExponent,
                default = default.specularExponent,
                range = BlurRanges.SPECULAR_EXPONENT,
                step = 1f,
                format = BlurFormat::whole,
                onValueChange = { onOptions(options.copy(specularExponent = it)) },
                shapes = ListItemDefaults.segmentedShapes(1, 4),
            )
            BlurSliderRow(
                label = "Ambient light",
                value = options.ambientResponse,
                default = default.ambientResponse,
                range = BlurRanges.AMBIENT_RESPONSE,
                step = 0.05f,
                format = BlurFormat::percent,
                onValueChange = { onOptions(options.copy(ambientResponse = it)) },
                shapes = ListItemDefaults.segmentedShapes(2, 4),
            )
            BlurSliderRow(
                label = "Edge glow falloff",
                value = options.fresnelExponent,
                default = default.fresnelExponent,
                range = BlurRanges.FRESNEL_EXPONENT,
                step = 0.1f,
                format = BlurFormat::oneDecimal,
                onValueChange = { onOptions(options.copy(fresnelExponent = it)) },
                shapes = ListItemDefaults.segmentedShapes(3, 4),
            )

            BlurGroupHeader("Color")
            BlurSliderRow(
                label = "Saturation",
                value = options.chromaMultiplier,
                default = default.chromaMultiplier,
                range = BlurRanges.CHROMA_MULTIPLIER,
                step = 0.05f,
                format = BlurFormat::times,
                onValueChange = { onOptions(options.copy(chromaMultiplier = it)) },
            )

            BlurGroupHeader("Rim highlight", badge = "2.2")
            BlurSliderRow(
                label = "Rim strength",
                value = options.rimIntensity,
                default = default.rimIntensity,
                range = BlurRanges.RIM_INTENSITY,
                step = 0.05f,
                format = BlurFormat::percent,
                onValueChange = { onOptions(options.copy(rimIntensity = it)) },
                help = "Thin light band inside the top and bottom edges",
                shapes = ListItemDefaults.segmentedShapes(0, 3),
            )
            BlurSliderRow(
                label = "Rim width",
                value = options.rimWidth,
                default = default.rimWidth,
                range = BlurRanges.RIM_WIDTH,
                step = 0.5f,
                format = BlurFormat::dp1,
                onValueChange = { onOptions(options.copy(rimWidth = it)) },
                shapes = ListItemDefaults.segmentedShapes(1, 3),
            )
            BlurSliderRow(
                label = "Side edges",
                value = options.rimSides,
                default = default.rimSides,
                range = BlurRanges.RIM_SIDES,
                step = 0.05f,
                format = BlurFormat::percent,
                onValueChange = { onOptions(options.copy(rimSides = it)) },
                help = "How much the left and right edges light up",
                shapes = ListItemDefaults.segmentedShapes(2, 3),
            )

            BlurGroupHeader("Edge outline", badge = "2.2")
            BlurSliderRow(
                label = "Outline strength",
                value = options.outlineStrength,
                default = default.outlineStrength,
                range = BlurRanges.OUTLINE_STRENGTH,
                step = 0.02f,
                format = BlurFormat::percent,
                onValueChange = { onOptions(options.copy(outlineStrength = it)) },
                help = "Dark line just outside the glass, separating it from the page",
                shapes = ListItemDefaults.segmentedShapes(0, 3),
            )
            BlurSliderRow(
                label = "Outline width",
                value = options.outlineWidth,
                default = default.outlineWidth,
                range = BlurRanges.OUTLINE_WIDTH,
                step = 0.1f,
                format = BlurFormat::dp1,
                onValueChange = { onOptions(options.copy(outlineWidth = it)) },
                shapes = ListItemDefaults.segmentedShapes(1, 3),
            )
            BlurSliderRow(
                label = "Top & bottom",
                value = options.outlineTopBottom,
                default = default.outlineTopBottom,
                range = BlurRanges.OUTLINE_TOP_BOTTOM,
                step = 0.02f,
                format = BlurFormat::percent,
                onValueChange = { onOptions(options.copy(outlineTopBottom = it)) },
                help = "Strength on top and bottom, relative to the sides",
                shapes = ListItemDefaults.segmentedShapes(2, 3),
            )
        }
        BlurNote("Haze 2.2 blurs glass on Android 12 too, with a light scrim where it can't.")
    }
}
