package com.programmersbox.kmpuiviews.presentation.components

import androidx.compose.material3.FilterChipDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.programmersbox.kmpuiviews.domain.moodtags.Moods
import org.jetbrains.compose.resources.stringResource

/** A built-in mood's label, or the user's own mood as typed. */
@Composable
fun moodLabel(mood: String): String = Moods.label(mood)?.let { stringResource(it) } ?: mood

/** A dashed outline marks the user's own moods. */
fun Modifier.customMoodOutline(custom: Boolean, color: androidx.compose.ui.graphics.Color): Modifier =
    // Drawn over the content so a filled (selected) chip still shows the dashes
    if (!custom) this else drawWithContent {
        drawContent()
        // A sheet chip keeps its 48dp touch box, so hug the 32dp chip inside it
        val inset = ((size.height - FilterChipDefaults.Height.toPx()) / 2).coerceAtLeast(0f)
        drawRoundRect(
            color = color,
            topLeft = Offset(0f, inset),
            size = Size(size.width, size.height - inset * 2),
            cornerRadius = CornerRadius(8.dp.toPx()),
            style = Stroke(width = 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 4f))),
        )
    }
