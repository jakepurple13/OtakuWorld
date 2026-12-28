package com.programmersbox.anime.shared.cast

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filter
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/** A narrower window has no room for the TV's name in its toolbar. */
private val NAME_WIDTH = 720.dp
private val DismissClickWindow = 300.milliseconds

/** In the toolbar while a TV plays for this computer. A click opens the [TvRemote] below it, in this window only. */
@Composable
fun TvChip(tv: DesktopTv, modifier: Modifier = Modifier) = TvChip(tv.player, tv.isInUse, modifier)

@Composable
internal fun TvChip(player: RemotePlayer, isInUse: StateFlow<Boolean>, modifier: Modifier = Modifier) {
    val isShown by isInUse.collectAsStateWithLifecycle()
    // While it fades out, it still shows what it did
    val state = remember(player) { player.state.filter { it.connection != CastConnection.Disconnected } }
        .collectAsStateWithLifecycle(player.state.value)
    var isOpen by remember { mutableStateOf(false) }
    LaunchedEffect(isShown) { if (!isShown) isOpen = false }
    // A press on the chip while the remote is open also dismisses it, before or after the click
    var lastDismiss by remember { mutableStateOf<TimeMark?>(null) }

    AnimatedVisibility(
        visible = isShown,
        enter = scaleIn(MaterialTheme.motionScheme.defaultSpatialSpec()) + fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()),
        exit = scaleOut(MaterialTheme.motionScheme.defaultSpatialSpec()) + fadeOut(MaterialTheme.motionScheme.defaultEffectsSpec()),
        modifier = modifier,
    ) {
        Box {
            // With the padding it is as high as the toolbar, so that the remote opens below that
            Chip(state, Modifier.padding(vertical = 6.dp)) {
                when {
                    isOpen -> isOpen = false
                    lastDismiss?.let { it.elapsedNow() < DismissClickWindow } == true -> Unit
                    else -> isOpen = true
                }
            }
            TvPanelPopup(
                isOpen = isOpen,
                onDismissRequest = {
                    lastDismiss = TimeSource.Monotonic.markNow()
                    isOpen = false
                },
            ) { TvRemote(state, player, onDismiss = { isOpen = false }) }
        }
    }
}

/** Not composed again when only the position changes. */
@Composable
private fun Chip(state: State<CastUiState>, modifier: Modifier, onClick: () -> Unit) {
    val name by remember(state) { derivedStateOf { state.value.deviceName.orEmpty() } }
    val isLost by remember(state) { derivedStateOf { state.value.isLost } }
    val hasName = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() } >= NAME_WIDTH
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        modifier = modifier.height(32.dp).semantics {
            role = Role.Button
            contentDescription = "Remote for $name"
            if (isLost) stateDescription = DISCONNECTED_FROM_TV
        },
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .padding(start = 6.dp, end = if (hasName) 12.dp else 6.dp)
                .graphicsLayer { alpha = if (isLost) .5f else 1f },
        ) {
            PositionRing(state)
            if (hasName) NetworkText(name, MaterialTheme.typography.labelLarge, Modifier.widthIn(max = 160.dp))
        }
    }
}

/** The position moves twice a second, which is less than a pixel here, so it needs no animation. */
@Composable
private fun PositionRing(state: State<CastUiState>) {
    val color = LocalContentColor.current
    Canvas(Modifier.size(20.dp)) {
        val now = state.value
        val part = if (now.durationMs > 0) (now.positionMs.toFloat() / now.durationMs).coerceIn(0f, 1f) else 0f
        val stroke = Stroke(3.dp.toPx(), cap = StrokeCap.Round)
        val inset = stroke.width / 2
        val ring = Size(size.width - stroke.width, size.height - stroke.width)
        drawArc(color.copy(alpha = .25f), 0f, 360f, false, Offset(inset, inset), ring, style = stroke)
        if (part > 0) drawArc(color, -90f, 360 * part, false, Offset(inset, inset), ring, style = stroke)
    }
}
