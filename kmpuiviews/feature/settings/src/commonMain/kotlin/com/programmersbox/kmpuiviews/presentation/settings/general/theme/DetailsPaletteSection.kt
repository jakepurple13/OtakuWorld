package com.programmersbox.kmpuiviews.presentation.settings.general.theme

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.materialkolor.PaletteStyle
import com.materialkolor.material3.ktx.animateColorScheme
import com.materialkolor.material3.rememberDynamicColorScheme
import com.programmersbox.datastore.PaletteSwatchType
import org.jetbrains.compose.resources.stringResource
import otakuworld.kmpuiviews.generated.resources.Res
import otakuworld.kmpuiviews.generated.resources.theme_sample_continue
import otakuworld.kmpuiviews.generated.resources.theme_sample_subtitle
import otakuworld.kmpuiviews.generated.resources.theme_sample_title
import otakuworld.kmpuiviews.generated.resources.theme_which_cover_color

internal fun PaletteSwatchType.sampleColor(): Color = when (this) {
    PaletteSwatchType.Vibrant -> Color(0xFFD94F3D)
    PaletteSwatchType.Muted -> Color(0xFF5A7690)
    PaletteSwatchType.Dominant -> Color(0xFF2E5E8C)
    PaletteSwatchType.LightVibrant -> Color(0xFFF2B134)
    PaletteSwatchType.DarkVibrant -> Color(0xFF7A1F14)
    PaletteSwatchType.LightMuted -> Color(0xFFA9BCCB)
    PaletteSwatchType.DarkMuted -> Color(0xFF1D2C3E)
}

internal fun String.splitCamel(): String = replace(Regex("([a-z])([A-Z])"), "$1 $2")

/** Sample cover card and swatch chips, shown only while "Use cover colors" is on. */
@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun DetailsPaletteSection(
    visible: Boolean,
    swatchType: PaletteSwatchType,
    onSwatchTypeChange: (PaletteSwatchType) -> Unit,
    style: PaletteStyle,
    dark: Boolean,
    modifier: Modifier = Modifier,
) {
    AnimatedVisibility(
        visible = visible,
        enter = expandVertically(MaterialTheme.motionScheme.defaultSpatialSpec()) + fadeIn(),
        exit = shrinkVertically(MaterialTheme.motionScheme.defaultSpatialSpec()) + fadeOut(),
        modifier = modifier
    ) {
        Surface(
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(16.dp)
            ) {
                SampleDetailsCard(swatchType, style, dark)
                Text(
                    stringResource(Res.string.theme_which_cover_color),
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.padding(top = 4.dp)
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PaletteSwatchType.entries.forEach {
                        FilterChip(
                            selected = it == swatchType,
                            onClick = { onSwatchTypeChange(it) },
                            label = { Text(it.name.splitCamel()) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SampleDetailsCard(
    swatchType: PaletteSwatchType,
    style: PaletteStyle,
    dark: Boolean,
) {
    val scheme = animateColorScheme(
        rememberDynamicColorScheme(
            seedColor = swatchType.sampleColor(),
            isDark = dark,
            style = style,
        )
    )

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(scheme.surfaceContainer)
            .padding(12.dp)
    ) {
        Box(
            Modifier
                .width(62.dp)
                .height(90.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(
                    Brush.linearGradient(
                        listOf(
                            Color(0xFFF2B134),
                            Color(0xFFD94F3D),
                            Color(0xFF2E5E8C),
                            Color(0xFF1D2C3E),
                        )
                    )
                )
        )
        Column {
            Text(
                stringResource(Res.string.theme_sample_title),
                style = MaterialTheme.typography.titleMedium,
                color = scheme.onSurface,
            )
            Text(
                stringResource(Res.string.theme_sample_subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
            )
            Text(
                stringResource(Res.string.theme_sample_continue),
                style = MaterialTheme.typography.labelLarge,
                color = scheme.onPrimary,
                modifier = Modifier
                    .padding(top = 8.dp)
                    .clip(RoundedCornerShape(percent = 50))
                    .background(scheme.primary)
                    .padding(horizontal = 12.dp, vertical = 5.dp)
            )
        }
    }
}
