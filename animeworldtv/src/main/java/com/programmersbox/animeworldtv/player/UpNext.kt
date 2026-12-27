package com.programmersbox.animeworldtv.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.programmersbox.animeworldtv.ui.LocalIsTopPage
import com.programmersbox.animeworldtv.ui.TvButton
import com.programmersbox.animeworldtv.ui.TvFocusMemory
import com.programmersbox.animeworldtv.ui.TvSizes
import com.programmersbox.animeworldtv.ui.focusMemory
import com.programmersbox.animeworldtv.ui.ignoreHeldOk
import com.programmersbox.animeworldtv.ui.rememberWhile
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.withContext
import kotlin.math.ceil
import kotlin.math.roundToInt

const val COUNTDOWN_MILLIS = 10_000

/** The card comes up by itself, so an OK right after that was meant for something else. */
private const val IGNORE_OK_MILLIS = 500L
private const val SLIDE_MILLIS = 450
private const val HIDE_MILLIS = 250

private val CardWidth = 360.dp
private val CardColor = Color(0xFF201E28)

/** How much of the end of the screen the card needs, with some space beside it. */
internal val UpNextSpace = TvSizes.SafeX + CardWidth + 24.dp

internal const val UP_NEXT_TAG = "upNext"

// Focus keys
internal const val PLAY_NOW = "playNow"
private const val STAY = "stay"
internal val UpNextKeys = listOf(PLAY_NOW, STAY)

/** The last 30 seconds, or the last tenth of a video shorter than 5 minutes. */
fun upNextWindowMs(durationMs: Long): Long = minOf(30_000, durationMs / 10)

/** False while the length is unknown. */
fun isUpNext(positionMs: Long, durationMs: Long): Boolean =
    durationMs > 0 && positionMs >= durationMs - upNextWindowMs(durationMs)

/**
 * Whether the card is up. It comes up near the end of a video that goes on, once no key is held and every jump is done.
 * A pause doesn't take it away again, but seeking back does.
 *
 * @param allowed false while there is nothing to offer, or a panel is open
 */
@Composable
internal fun rememberUpNextVisible(state: PlayerUiState, allowed: Boolean): Boolean {
    var isUp by remember { mutableStateOf(false) }
    LaunchedEffect(state, allowed) {
        isUp = false
        if (!allowed) return@LaunchedEffect
        snapshotFlow { state.isNearEnd }.collectLatest { nearEnd ->
            if (!nearEnd) isUp = false
            // Over a paused video it would take the timeline away from someone who is looking for something
            else snapshotFlow { state.goesOn }.collectLatest { goesOn ->
                if (goesOn) state.awaitJump()
                // Read again, because it may have been stopped a moment ago
                if (state.goesOn) isUp = true
            }
        }
    }
    return allowed && isUp
}

/** Animations can be sped up or turned off in the system's settings, but the user still needs the time to press Stay. */
private object RealTime : MotionDurationScale {
    override val scaleFactor = 1f
}

/**
 * Counts down and then calls [onPlay]. Each time it comes up it starts from the beginning.
 *
 * @param episode what plays next, or null to hide the card
 * @param running false stops the countdown for now. It also stops while the app is in the background.
 * @param memory gives focus to the card, when it has the [UpNextKeys]
 */
@Composable
internal fun BoxScope.UpNextCard(
    episode: String?,
    running: Boolean,
    memory: TvFocusMemory,
    onPlay: () -> Unit,
    onStay: () -> Unit,
) {
    val visible = episode != null
    val shown = rememberWhile(visible, episode)
    // From 0 to 1
    val countdown = remember { Animatable(0f) }
    val isRunning by rememberUpdatedState(running)
    val currentOnPlay by rememberUpdatedState(onPlay)
    val lifecycle = LocalLifecycleOwner.current.lifecycle

    LaunchedEffect(visible, lifecycle) {
        if (!visible) return@LaunchedEffect
        countdown.snapTo(0f)
        // Nothing is composed in the background, so [isRunning] alone would come too late
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            snapshotFlow { isRunning }.collectLatest {
                if (!it) return@collectLatest
                val left = ((1 - countdown.value) * COUNTDOWN_MILLIS).roundToInt()
                withContext(RealTime) { countdown.animateTo(1f, tween(left, easing = LinearEasing)) }
                currentOnPlay()
            }
        }
    }

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(SLIDE_MILLIS)) + slideInVertically(tween(SLIDE_MILLIS, easing = BarEasing)) { it },
        exit = fadeOut(tween(HIDE_MILLIS)) + slideOutVertically(tween(HIDE_MILLIS, easing = BarEasing)) { it },
        modifier = Modifier
            .align(Alignment.BottomEnd)
            .padding(end = TvSizes.SafeX, bottom = 36.dp),
    ) {
        val active by rememberUpdatedState(visible)
        val isTopPage = LocalIsTopPage.current
        Row(
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .testTag(UP_NEXT_TAG)
                .width(CardWidth)
                .background(CardColor, RoundedCornerShape(20.dp))
                .ignoreHeldOk(visible, IGNORE_OK_MILLIS)
                // The bars may still be there for a moment
                .focusProperties {
                    // Another page can open by itself, and needs focus then
                    onExit = { if (active && isTopPage()) cancelFocusChange() }
                    onEnter = { if (!active) cancelFocusChange() }
                }
                .focusGroup()
                .padding(20.dp),
        ) {
            CountdownRing { countdown.value }
            Column {
                Text("Up next", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    shown.orEmpty(),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 10.dp)) {
                    TvButton("Play now", onPlay, Modifier.focusMemory(memory, PLAY_NOW), primary = true)
                    TvButton("Stay", onStay, Modifier.focusMemory(memory, STAY))
                }
            }
        }
    }
}

/** Empties while the seconds in it count down. Composed again only once a second. */
@Composable
private fun CountdownRing(progress: () -> Float) {
    val seconds by remember { derivedStateOf { ceil((1 - progress()) * COUNTDOWN_MILLIS / 1_000).toInt().coerceAtLeast(1) } }
    val color = MaterialTheme.colorScheme.tertiary
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(72.dp)
            .drawBehind {
                val width = 5.dp.toPx()
                fun ring(color: Color, sweep: Float) = drawArc(
                    color = color,
                    startAngle = -90f,
                    sweepAngle = sweep,
                    useCenter = false,
                    topLeft = Offset(width / 2, width / 2),
                    size = Size(size.width - width, size.height - width),
                    style = Stroke(width, cap = StrokeCap.Round),
                )
                ring(Color.White.copy(alpha = .15f), 360f)
                ring(color, 360f * (1 - progress()))
            },
    ) {
        Text("$seconds", fontSize = 24.sp, fontWeight = FontWeight.Bold)
    }
}
