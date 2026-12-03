package com.programmersbox.kmpuiviews.presentation.settings.general.theme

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.unit.dp
import com.programmersbox.datastore.ColorBlindnessType
import com.programmersbox.kmpuiviews.presentation.components.colorFilterBlind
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

/** Six fixed colors drawn through the same matrix the app applies for [type]. */
@Composable
private fun ColorStrip(type: ColorBlindnessType) {
    val paint = remember { Paint() }
    val filter = colorFilterBlind(type)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(22.dp)
            .clip(RoundedCornerShape(8.dp))
            .drawWithContent {
                paint.colorFilter = filter
                drawIntoCanvas { canvas ->
                    canvas.saveLayer(Rect(0f, 0f, size.width, size.height), paint)
                    drawContent()
                    canvas.restore()
                }
            }
    ) {
        SampleColors.forEach {
            Box(
                Modifier
                    .weight(1f)
                    .height(22.dp)
                    .background(it)
            )
        }
    }
}
