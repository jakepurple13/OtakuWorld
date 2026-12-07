package com.programmersbox.kmpuiviews.presentation.settings.general.theme

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.unit.dp
import com.materialkolor.PaletteStyle
import com.programmersbox.datastore.ThemeColor
import com.programmersbox.kmpuiviews.theme.themeColorScheme

private const val DIM_SATURATION = 0.45f
private const val DIM_BRIGHTNESS = 0.82f

/** Saturation then RGB scale, blended by [amount] (0 = untouched, 1 = fully dimmed). */
internal fun dimMatrix(amount: Float): ColorMatrix {
    val saturation = 1f + (DIM_SATURATION - 1f) * amount
    val brightness = 1f + (DIM_BRIGHTNESS - 1f) * amount
    return ColorMatrix().apply {
        setToSaturation(saturation)
        timesAssign(ColorMatrix().apply { setToScale(brightness, brightness, brightness, 1f) })
    }
}

/** The selected theme drawn twice, light then dark. The half that is not the current mode is dimmed. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ThemePreview(
    themeColor: ThemeColor,
    darkActive: Boolean,
    amoled: Boolean,
    expressive: Boolean,
    style: PaletteStyle,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(230.dp)
            .clip(MaterialTheme.shapes.extraLarge)
    ) {
        Crossfade(
            targetState = themeColor,
            animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
            modifier = Modifier.fillMaxSize()
        ) { choice ->
            val light = themeColorScheme(choice, false, amoled, expressive, style)
            val dark = themeColorScheme(choice, true, amoled, expressive, style)
            Row(Modifier.fillMaxSize()) {
                PreviewHalf(light, dimmed = darkActive, modifier = Modifier.weight(1f))
                PreviewHalf(dark, dimmed = !darkActive, modifier = Modifier.weight(1f))
            }
        }
        Text(
            themeLabel(themeColor),
            style = MaterialTheme.typography.labelMedium,
            color = Color.White,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 8.dp)
                .clip(RoundedCornerShape(percent = 50))
                .background(Color.Black.copy(alpha = 0.65f))
                .padding(horizontal = 10.dp, vertical = 2.dp)
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PreviewHalf(
    scheme: ColorScheme,
    dimmed: Boolean,
    modifier: Modifier = Modifier,
) {
    val amount by animateFloatAsState(
        targetValue = if (dimmed) 1f else 0f,
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
    )
    val paint = remember { Paint() }

    Column(
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = modifier
            .fillMaxHeight()
            .drawWithContent {
                paint.colorFilter = ColorFilter.colorMatrix(dimMatrix(amount))
                drawIntoCanvas { canvas ->
                    canvas.saveLayer(Rect(0f, 0f, size.width, size.height), paint)
                    drawContent()
                    canvas.restore()
                }
            }
            .background(scheme.surface)
            .padding(horizontal = 12.dp, vertical = 14.dp)
    ) {
        Box(
            Modifier
                .fillMaxWidth(0.6f)
                .height(10.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(scheme.onSurface.copy(alpha = 0.7f))
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(top = 4.dp)
        ) {
            Tile(scheme.primaryContainer, Modifier.weight(1f))
            Tile(scheme.secondaryContainer, Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Tile(scheme.surfaceContainerHighest, Modifier.weight(1f))
            Tile(scheme.primaryContainer, Modifier.weight(1f))
        }
        Box(Modifier.weight(1f)) {
            Box(
                Modifier
                    .align(Alignment.BottomEnd)
                    .padding(bottom = 22.dp)
                    .size(22.dp)
                    .clip(RoundedCornerShape(7.dp))
                    .background(scheme.primary)
            )
        }
        Box(
            Modifier
                .fillMaxWidth()
                .height(16.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(scheme.surfaceContainerHighest)
        )
    }
}

@Composable
private fun Tile(color: Color, modifier: Modifier = Modifier) {
    Box(
        modifier
            .height(34.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(color)
    )
}
