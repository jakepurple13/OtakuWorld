package com.programmersbox.animeworldtv.player.styles

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.programmersbox.animeworldtv.player.BarsLook
import com.programmersbox.animeworldtv.ui.TvSizes

/** From the text to where the picture is untouched. Low enough to stay below the raised subtitles. */
private val Fade = 50.dp

/** No boxes. The picture gets darker toward the edges. */
internal val CinematicBars = BarsLook(
    slide = 0f,
    title = Modifier
        .fillMaxWidth()
        .darkEdge(atTop = true)
        .padding(start = TvSizes.SafeX, end = TvSizes.SafeX, top = TvSizes.SafeY, bottom = Fade),
    controls = Modifier
        .fillMaxWidth()
        .darkEdge(atTop = false)
        .padding(start = TvSizes.SafeX, end = TvSizes.SafeX, top = Fade, bottom = TvSizes.SafeY),
)

/** Behind the content it stays dark enough for dim text over a white picture, and only then fades. */
private fun Modifier.darkEdge(atTop: Boolean) = drawWithCache {
    val content = 1 - Fade.toPx() / size.height
    val brush = Brush.verticalGradient(
        0f to Color.Black.copy(alpha = .87f),
        content to Color.Black.copy(alpha = .7f),
        (content + 1) / 2 to Color.Black.copy(alpha = .28f),
        1f to Color.Transparent,
        startY = if (atTop) 0f else size.height,
        endY = if (atTop) size.height else 0f,
    )
    onDrawBehind { drawRect(brush) }
}
