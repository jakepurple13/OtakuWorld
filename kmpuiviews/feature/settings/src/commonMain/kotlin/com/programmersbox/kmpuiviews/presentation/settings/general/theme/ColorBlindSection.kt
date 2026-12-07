package com.programmersbox.kmpuiviews.presentation.settings.general.theme

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.programmersbox.datastore.ColorBlindnessType
import com.programmersbox.kmpuiviews.presentation.components.colorFilterBlind
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource
import otakuworld.kmpuiviews.generated.resources.Res
import otakuworld.kmpuiviews.generated.resources.theme_cb_deuteranopia
import otakuworld.kmpuiviews.generated.resources.theme_cb_none
import otakuworld.kmpuiviews.generated.resources.theme_cb_protanopia
import otakuworld.kmpuiviews.generated.resources.theme_cb_tritanopia
import otakuworld.kmpuiviews.generated.resources.theme_color_blindness

private val SampleColors = listOf(
    Color(0xFFD93025),
    Color(0xFFF29900),
    Color(0xFF188038),
    Color(0xFF1A73E8),
    Color(0xFFA142F4),
    Color(0xFFE52592),
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ColorBlindSection(
    type: ColorBlindnessType,
    onTypeChange: (ColorBlindnessType) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(16.dp)
        ) {
            Text(stringResource(Res.string.theme_color_blindness), style = MaterialTheme.typography.titleMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ColorBlindnessType.entries.forEach {
                    FilterChip(
                        selected = it == type,
                        onClick = { onTypeChange(it) },
                        label = { Text(it.name) },
                    )
                }
            }
            ColorStrip(type)
            Text(
                when (type) {
                    ColorBlindnessType.None -> stringResource(Res.string.theme_cb_none)
                    ColorBlindnessType.Protanopia -> stringResource(Res.string.theme_cb_protanopia)
                    ColorBlindnessType.Deuteranopia -> stringResource(Res.string.theme_cb_deuteranopia)
                    ColorBlindnessType.Tritanopia -> stringResource(Res.string.theme_cb_tritanopia)
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Six fixed colors drawn through the same matrix the app applies for [type]. Bars squash, swap and bounce back on change. */
@Composable
private fun ColorStrip(type: ColorBlindnessType) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(22.dp)
            .clip(RoundedCornerShape(8.dp))
    ) {
        SampleColors.forEachIndexed { index, color ->
            StripBar(color = color, type = type, index = index)
        }
    }
}

@Composable
private fun RowScope.StripBar(color: Color, type: ColorBlindnessType, index: Int) {
    var shown by remember { mutableStateOf(type) }
    val scale = remember { Animatable(1f) }

    LaunchedEffect(type) {
        if (shown != type) {
            delay(index * 50L)
            scale.animateTo(0.3f, tween(190, easing = FastOutLinearInEasing))
            shown = type
        }
        scale.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessMediumLow))
    }

    val filter = colorFilterBlind(shown)
    Box(
        Modifier
            .weight(1f)
            .fillMaxHeight()
            .graphicsLayer {
                scaleY = scale.value
                transformOrigin = TransformOrigin(0.5f, 1f)
            }
            .drawBehind { drawRect(color, colorFilter = filter) }
    )
}
