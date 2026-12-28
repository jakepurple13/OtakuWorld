package com.programmersbox.anime.shared.link

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.programmersbox.anime.shared.cast.CastPoster
import com.programmersbox.kmpuiviews.utils.composables.stateSwapTransition

internal enum class TvPictureState { NotLinked, Closed, Open, Playing }

private val Frame = Color(0xFF111111)
private val ScreenOff = Color(0xFF1C1C1C)

/** A TV that shows what the real one does. It says nothing that isn't in the text below it. */
@Composable
internal fun TvPicture(state: TvPictureState, posterUrl: String?, modifier: Modifier = Modifier) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = modifier) {
        val shape = RoundedCornerShape(12.dp)
        AnimatedContent(
            targetState = state,
            transitionSpec = stateSwapTransition(),
            modifier = Modifier
                .width(236.dp)
                .aspectRatio(16f / 9f)
                .clip(shape)
                .background(ScreenOff)
                .border(4.dp, Frame, shape)
                .padding(4.dp),
        ) {
            when (it) {
                TvPictureState.NotLinked -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.QrCode2, contentDescription = null, tint = Color.Gray, modifier = Modifier.size(48.dp))
                }

                TvPictureState.Closed -> Box(Modifier.fillMaxSize())
                TvPictureState.Open -> HomeOnTv()
                TvPictureState.Playing -> CastPoster(posterUrl, Modifier.fillMaxSize())
            }
        }
        Box(
            Modifier
                .padding(top = 6.dp)
                .size(width = 84.dp, height = 6.dp)
                .background(Frame, RoundedCornerShape(3.dp))
        )
    }
}

/** The TV's Home: a title, and a row of covers of which the first has the focus. */
@Composable
private fun HomeOnTv() {
    val colors = MaterialTheme.colorScheme
    Canvas(Modifier.fillMaxSize().background(colors.surface)) {
        fun box(color: Color, x: Float, y: Float, width: Float, height: Float) = drawRoundRect(
            color = color,
            topLeft = Offset(size.width * x, size.height * y),
            size = Size(size.width * width, size.height * height),
            cornerRadius = CornerRadius(3.dp.toPx()),
        )
        box(colors.onSurface, x = .08f, y = .12f, width = .4f, height = .07f)
        box(colors.onSurfaceVariant, x = .08f, y = .24f, width = .25f, height = .04f)
        repeat(5) { box(if (it == 0) colors.primary else colors.surfaceContainerHighest, x = .08f + it * .185f, y = .48f, width = .155f, height = .4f) }
    }
}
