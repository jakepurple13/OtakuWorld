package com.programmersbox.animeworldtv.settings

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavKey
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.programmersbox.anime.shared.videoplayer.PlayerStyle
import com.programmersbox.anime.shared.videoplayer.videoPlayerStyle
import com.programmersbox.animeworldtv.player.BarEasing
import com.programmersbox.animeworldtv.player.styles.ClassicColor
import com.programmersbox.animeworldtv.player.styles.floatingBar
import com.programmersbox.animeworldtv.ui.RestoreFocus
import com.programmersbox.animeworldtv.ui.TvFocusMemory
import com.programmersbox.animeworldtv.ui.TvSizes
import com.programmersbox.animeworldtv.ui.WideCardShape
import com.programmersbox.animeworldtv.ui.cardBorder
import com.programmersbox.animeworldtv.ui.focusMemory
import com.programmersbox.animeworldtv.ui.focusScale
import com.programmersbox.animeworldtv.ui.rememberTvFocusMemory
import com.programmersbox.animeworldtv.ui.remoteClickable
import com.programmersbox.kmpuiviews.utils.LocalNavActions
import kotlinx.serialization.Serializable

/** The page behind "Player style" in Settings. */
@Serializable
data object PlayerStyleKey : NavKey

internal const val PREVIEW_TAG = "preview"

// Focus keys
private val Keys = PlayerStyle.entries.map { it.name }

@Composable
fun PlayerStyleScreen() {
    val navActions = LocalNavActions.current
    val save = rememberSave()
    val style = videoPlayerStyle.stored { asFlow() } ?: return
    PlayerStylePicker(
        selected = style,
        onSelect = {
            save { videoPlayerStyle.set(it) }
            navActions.remove(PlayerStyleKey)
        },
    )
}

/**
 * A page with a card for each style. It begins on the one that is [selected].
 *
 * @param onSelect only for OK. A card that gets focus shows how its bars come in.
 */
@Composable
internal fun PlayerStylePicker(selected: PlayerStyle, onSelect: (PlayerStyle) -> Unit) {
    val memory = rememberTvFocusMemory()
    Column(Modifier.padding(start = TvSizes.ContentStart, end = TvSizes.SafeX, top = TvSizes.SafeY)) {
        Text(
            "Player style",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
        )
        PlayerStyleCards(
            selected = selected,
            onSelect = onSelect,
            spacing = 22.dp,
            modifier = Modifier.padding(top = 22.dp),
            cardModifier = { Modifier.focusMemory(memory, it.name) },
        )
    }
    // Another one from sync doesn't move the focus
    val first = remember { selected.name }
    RestoreFocus(memory, Keys, first)
}

/**
 * @param onSelect only for OK
 * @param marksPicture whether a check on its picture marks the one that is [selected], and not a word, which can take another line
 */
@Composable
internal fun PlayerStyleCards(
    selected: PlayerStyle,
    onSelect: (PlayerStyle) -> Unit,
    spacing: Dp,
    modifier: Modifier = Modifier,
    marksPicture: Boolean = false,
    cardModifier: (PlayerStyle) -> Modifier,
) = Row(horizontalArrangement = Arrangement.spacedBy(spacing), modifier = modifier) {
    PlayerStyle.entries.forEach { style ->
        StyleCard(
            style = style,
            isSelected = style == selected,
            marksPicture = marksPicture,
            onClick = { onSelect(style) },
            modifier = Modifier.weight(1f).then(cardModifier(style)),
        )
    }
}

/** The shared descriptions are about blur, which the TV doesn't have. */
private val PlayerStyle.text
    get() = when (this) {
        PlayerStyle.Classic -> "Full-width bars that slide in"
        PlayerStyle.Floating -> "Rounded pills and a dock"
        PlayerStyle.Theater -> "No boxes, soft fade at the edges"
    }

@Composable
private fun StyleCard(style: PlayerStyle, isSelected: Boolean, marksPicture: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val interactions = remember { MutableInteractionSource() }
    val focused by interactions.collectIsFocusedAsState()
    val scale = focusScale(focused, 1.08f)
    val state = if (marksPicture) Modifier.semantics { selected = isSelected } else Modifier
    Column(modifier.then(state).remoteClickable(interactions, onClick, onHold = null)) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(264f / 148f)
                .graphicsLayer {
                    scaleX = scale.value
                    scaleY = scale.value
                }
                .testTag(PREVIEW_TAG)
                .cardBorder(focused, WideCardShape)
                .clip(WideCardShape)
        ) {
            Preview(style, focused, Modifier.fillMaxSize())
            if (marksPicture && isSelected) CheckMark(Modifier.align(Alignment.TopEnd).padding(8.dp))
        }
        Text(
            if (isSelected && !marksPicture) "${style.label} (selected)" else style.label,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(top = 12.dp),
        )
        Text(style.text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun CheckMark(modifier: Modifier) = Icon(
    Icons.Default.Check,
    contentDescription = null,
    tint = MaterialTheme.colorScheme.onPrimary,
    modifier = modifier
        .size(22.dp)
        .background(MaterialTheme.colorScheme.primary, CircleShape)
        .padding(4.dp),
)

/** A small drawing of a video with its bars. They come in when it gets [focused]. */
@Composable
private fun Preview(style: PlayerStyle, focused: Boolean, modifier: Modifier) {
    // From 0 to 1. Read only while drawing.
    val shown = remember { Animatable(1f) }
    LaunchedEffect(focused) {
        if (focused) shown.snapTo(0f)
        shown.animateTo(1f, tween(500, delayMillis = if (focused) 150 else 0, easing = BarEasing))
    }
    val progress = MaterialTheme.colorScheme.tertiary
    val floating = MaterialTheme.colorScheme.floatingBar
    Canvas(modifier) {
        drawPicture()
        drawBars(style, shown.value, progress, floating)
    }
}

/** A road at dusk. */
internal fun DrawScope.drawPicture() {
    drawRect(Brush.verticalGradient(listOf(Color(0xFF3D3568), Color(0xFFC46A7C), Color(0xFFF2B27A))))
    drawCircle(Color(0xFFFFE9C4), radius = size.height * .11f, center = Offset(size.width * .7f, size.height * .42f))
    drawOval(Color(0xFF6B4567), Offset(-size.width * .2f, size.height * .58f), Size(size.width * .9f, size.height * .9f))
    drawOval(Color(0xFF452F52), Offset(size.width * .35f, size.height * .68f), Size(size.width, size.height * .8f))
}

/** What the sizes of the bars are made for: a card on the page behind "Player style". */
private val DrawnWidth = 260.dp

// In a smaller card every dp is smaller
private fun DrawScope.drawBars(style: PlayerStyle, shown: Float, progress: Color, floating: Color) = with(
    Density(density * size.width / DrawnWidth.toPx())
) {
    val hidden = 1 - shown
    fun box(color: Color, x: Float, y: Float, width: Float, height: Float, corner: Float) = drawRoundRect(
        color = color.copy(alpha = color.alpha * shown),
        topLeft = Offset(x, y),
        size = Size(width, height),
        cornerRadius = CornerRadius(corner),
    )

    // How far both bars still are toward their edges
    val away = when (style) {
        PlayerStyle.Classic -> 38.dp.toPx() * hidden
        PlayerStyle.Floating -> 14.dp.toPx() * hidden
        PlayerStyle.Theater -> 0f
    }
    val margin = 14.dp.toPx()
    when (style) {
        PlayerStyle.Classic -> {
            box(ClassicColor, 0f, -away, size.width, 28.dp.toPx(), corner = 0f)
            box(ClassicColor, 0f, size.height - 38.dp.toPx() + away, size.width, 38.dp.toPx(), corner = 0f)
        }

        PlayerStyle.Floating -> {
            box(floating, margin, 9.dp.toPx() - away, 92.dp.toPx(), 20.dp.toPx(), corner = 8.dp.toPx())
            box(floating, margin, size.height - 38.dp.toPx() + away, size.width - margin * 2, 28.dp.toPx(), corner = 10.dp.toPx())
        }

        PlayerStyle.Theater -> {
            val dark = Color.Black.copy(alpha = .87f * shown)
            drawRect(Brush.verticalGradient(listOf(dark, Color.Transparent), endY = 48.dp.toPx()), size = Size(size.width, 48.dp.toPx()))
            val top = size.height - 62.dp.toPx()
            drawRect(Brush.verticalGradient(listOf(Color.Transparent, dark), startY = top), topLeft = Offset(0f, top))
        }
    }
    val start = 24.dp.toPx()
    val line = 4.dp.toPx()
    // The title, and the timeline
    box(Color.White, start, 17.dp.toPx() - away, 60.dp.toPx(), line, corner = line / 2)
    val y = size.height - 26.dp.toPx() + away
    box(Color.White.copy(alpha = .4f), start, y, size.width - start * 2, line, corner = line / 2)
    box(progress, start, y, (size.width - start * 2) * .45f, line, corner = line / 2)
}
