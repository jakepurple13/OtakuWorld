package com.programmersbox.animeworldtv.player

import android.os.SystemClock
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.Tune
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.programmersbox.anime.shared.videoplayer.PlayerStyle
import com.programmersbox.anime.shared.videoplayer.formatPlayerTime
import com.programmersbox.animeworldtv.player.styles.CinematicBars
import com.programmersbox.animeworldtv.player.styles.ClassicBars
import com.programmersbox.animeworldtv.player.styles.floatingBar
import com.programmersbox.animeworldtv.player.styles.floatingBars
import com.programmersbox.animeworldtv.ui.TvButton
import com.programmersbox.animeworldtv.ui.TvFocusMemory
import com.programmersbox.animeworldtv.ui.focusMemory
import com.programmersbox.animeworldtv.ui.focusScale
import com.programmersbox.animeworldtv.ui.remoteClickable
import kotlin.math.roundToInt

private const val SLIDE_MILLIS = 320
private const val FADE_MILLIS = 250
internal val BarEasing = CubicBezierEasing(.2f, 0f, 0f, 1f)

// Focus keys
private const val TIMELINE = "timeline"
private const val EPISODES = "episodes"
private const val PREVIOUS = "previous"
private const val BACK = "back"
internal const val PLAY = "play"
private const val FORWARD = "forward"
private const val SKIP = "skip"
private const val NEXT = "next"
private const val SUBTITLES = "subtitles"
private const val PICTURE = "picture"
internal val BarKeys = listOf(TIMELINE, EPISODES, PREVIOUS, BACK, PLAY, FORWARD, SKIP, NEXT, SUBTITLES, PICTURE)

internal const val CONTROLS_TAG = "controls"

/**
 * How the bars of a [PlayerStyle] look and move. What is in them, and what that does, is the same in all.
 *
 * @param slide how much of its own height a bar slides while it fades in and out
 * @param title the box around what plays, with its distances
 * @param controls the box around the timeline and the buttons. With its fade it has to end below the raised subtitles.
 */
internal class BarsLook(private val slide: Float, val title: Modifier, val controls: Modifier) {
    fun slideOf(height: Int) = (height * slide).roundToInt()
}

private val PlayerStyle.look
    @Composable get() = when (this) {
        PlayerStyle.Classic -> ClassicBars
        PlayerStyle.Floating -> floatingBars(MaterialTheme.colorScheme.floatingBar)
        PlayerStyle.Theater -> CinematicBars
    }

/**
 * The bars: what plays at the top, and the timeline with the buttons at the bottom.
 *
 * @param onPrevious null when there is no such episode, and then it has no button. [onNext] too.
 */
@Composable
internal fun BoxScope.PlayerBars(
    style: PlayerStyle,
    ui: PlayerUiState,
    visible: Boolean,
    episode: String,
    show: String?,
    memory: TvFocusMemory,
    onOpenPanel: (PlayerPanel) -> Unit,
    onPrevious: (() -> Unit)?,
    onNext: (() -> Unit)?,
) {
    // Only this is different in each style, so what has focus keeps it when the style changes
    val look = style.look
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(FADE_MILLIS)) + slideInVertically(tween(SLIDE_MILLIS, easing = BarEasing)) { -look.slideOf(it) },
        exit = fadeOut(tween(FADE_MILLIS)) + slideOutVertically(tween(SLIDE_MILLIS, easing = BarEasing)) { -look.slideOf(it) },
        modifier = Modifier.align(Alignment.TopStart),
    ) {
        Column(look.title) {
            Text(episode, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (show != null) {
                Text(
                    show,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(FADE_MILLIS)) + slideInVertically(tween(SLIDE_MILLIS, easing = BarEasing)) { look.slideOf(it) },
        exit = fadeOut(tween(FADE_MILLIS)) + slideOutVertically(tween(SLIDE_MILLIS, easing = BarEasing)) { look.slideOf(it) },
        modifier = Modifier.align(Alignment.BottomCenter),
    ) {
        val play = remember { FocusRequester() }
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.testTag(CONTROLS_TAG).then(look.controls),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                TimeText { formatPlayerTime(ui.positionMs) }
                Timeline(ui, Modifier.weight(1f).focusMemory(memory, TIMELINE).focusProperties { down = play })
                TimeText {
                    when {
                        ui.isLive -> "Live"
                        ui.durationMs > 0 -> formatPlayerTime(ui.durationMs)
                        else -> "--:--"
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                ButtonGroup(Alignment.Start, Modifier.weight(1f)) {
                    BarButton(
                        Icons.AutoMirrored.Filled.PlaylistPlay, "Episodes",
                        onClick = { onOpenPanel(PlayerPanel.Episodes) },
                        modifier = Modifier.focusMemory(memory, EPISODES),
                    )
                    if (onPrevious != null) BarButton(
                        Icons.Default.SkipPrevious, "Previous episode",
                        onClick = onPrevious,
                        modifier = Modifier.focusMemory(memory, PREVIOUS),
                    )
                }
                ButtonGroup(Alignment.CenterHorizontally) {
                    BarButton(
                        Icons.Default.Replay10, "Back 10 seconds",
                        onClick = { ui.jump(-1, SystemClock.uptimeMillis()) },
                        modifier = Modifier.focusMemory(memory, BACK),
                    )
                    BarButton(
                        icon = if (ui.wantsToPlay) Icons.Default.Pause else Icons.Default.PlayArrow,
                        description = if (ui.wantsToPlay) "Pause" else "Play",
                        onClick = ui::togglePause,
                        color = Color.White.copy(alpha = .15f),
                        modifier = Modifier.focusRequester(play).focusMemory(memory, PLAY),
                    )
                    BarButton(
                        Icons.Default.Forward10, "Forward 10 seconds",
                        onClick = { ui.jump(1, SystemClock.uptimeMillis()) },
                        modifier = Modifier.focusMemory(memory, FORWARD),
                    )
                    TvButton(
                        "Skip +1:30",
                        onClick = { ui.skip(SystemClock.uptimeMillis()) },
                        modifier = Modifier.focusMemory(memory, SKIP),
                    )
                }
                ButtonGroup(Alignment.End, Modifier.weight(1f)) {
                    if (onNext != null) BarButton(
                        Icons.Default.SkipNext, "Next episode",
                        onClick = onNext,
                        modifier = Modifier.focusMemory(memory, NEXT),
                    )
                    BarButton(
                        Icons.Default.Subtitles, "Subtitles",
                        onClick = { onOpenPanel(PlayerPanel.Subtitles) },
                        modifier = Modifier.focusMemory(memory, SUBTITLES),
                    )
                    BarButton(
                        Icons.Default.Tune, "Picture and speed",
                        onClick = { onOpenPanel(PlayerPanel.Picture) },
                        modifier = Modifier.focusMemory(memory, PICTURE),
                    )
                }
            }
        }
    }
}

@Composable
private fun ButtonGroup(side: Alignment.Horizontal, modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) = Row(
    horizontalArrangement = Arrangement.spacedBy(10.dp, side),
    verticalAlignment = Alignment.CenterVertically,
    modifier = modifier,
    content = content,
)

/** Composed again only when the text changes, not each time that [text] reads something new. */
@Composable
private fun TimeText(text: () -> String) {
    val shown by remember(text) { derivedStateOf(text) }
    Text(
        shown,
        // Digits of one width, or the timeline would change its size every second
        style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
        textAlign = TextAlign.Center,
        maxLines = 1,
        modifier = Modifier.widthIn(min = 36.dp),
    )
}

/** Left and Right move it, OK pauses. Everything that changes is read while drawing. */
@Composable
private fun Timeline(state: PlayerUiState, modifier: Modifier) {
    val interactions = remember { MutableInteractionSource() }
    val focused by interactions.collectIsFocusedAsState()
    val thickness = animateDpAsState(if (focused) 12.dp else 6.dp, tween(150), label = "thickness")
    val knob = animateDpAsState(if (focused) 20.dp else 12.dp, tween(150), label = "knob")
    val color = MaterialTheme.colorScheme.tertiary
    Box(
        modifier
            .height(20.dp)
            .onKeyEvent {
                val direction = when (it.key) {
                    Key.DirectionLeft -> -1
                    Key.DirectionRight -> 1
                    else -> return@onKeyEvent false
                }
                if (it.type == KeyEventType.KeyDown) {
                    state.jump(direction, it.nativeKeyEvent.eventTime, held = it.nativeKeyEvent.repeatCount > 0)
                }
                true
            }
            .remoteClickable(interactions, onClick = state::togglePause, onHold = null)
            .semantics { contentDescription = "Timeline" }
            .drawBehind {
                val height = thickness.value.toPx()
                val top = (size.height - height) / 2
                fun bar(color: Color, width: Float, grow: Float = 0f) = drawRoundRect(
                    color = color,
                    topLeft = Offset(-grow, top - grow),
                    size = Size(width + grow * 2, height + grow * 2),
                    cornerRadius = CornerRadius(height / 2 + grow),
                )
                if (focused) {
                    bar(Color.White, size.width, grow = 2.dp.toPx())
                    bar(Color(0xFF45434A), size.width)
                } else {
                    bar(Color.White.copy(alpha = .25f), size.width)
                }
                val duration = state.durationMs
                if (duration > 0) {
                    val width = size.width * (state.positionMs.toFloat() / duration).coerceIn(0f, 1f)
                    bar(color, width)
                    drawCircle(Color.White, knob.value.toPx() / 2, Offset(width, size.height / 2))
                }
            }
    )
}

/** A round button that has no background of its own until it has focus. */
@Composable
private fun BarButton(
    icon: ImageVector,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    color: Color = Color.Transparent,
) {
    val interactions = remember { MutableInteractionSource() }
    val focused by interactions.collectIsFocusedAsState()
    val scale = focusScale(focused, 1.12f)
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
            }
            .background(if (focused) MaterialTheme.colorScheme.inverseSurface else color, CircleShape)
            .remoteClickable(interactions, onClick, onHold = null)
            .size(44.dp)
            .semantics { contentDescription = description },
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = if (focused) MaterialTheme.colorScheme.inverseOnSurface else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(24.dp),
        )
    }
}
