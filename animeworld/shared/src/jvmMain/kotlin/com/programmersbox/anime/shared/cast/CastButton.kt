package com.programmersbox.anime.shared.cast

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.programmersbox.anime.shared.videoplayer.upscaling.AnchoredPositionProvider
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource

private val DismissClickWindow = 300.milliseconds

/**
 * Plays on the connected TV at once. Without one it opens the [TvPicker] below itself, and plays on the TV that is picked there.
 *
 * @param onPlay with the TV to play on, null for the connected one. Returns whether the TV has the episode
 * @param isOpen whether the list is open, which only [onOpenChange] changes
 */
@Composable
fun CastButton(tv: DesktopTv, onPlay: suspend (tvId: String?) -> Boolean, onOpenChange: (Boolean) -> Unit, isOpen: Boolean) {
    val scope = rememberCoroutineScope()
    val visibleState = remember { MutableTransitionState(false) }
    visibleState.targetState = isOpen
    // Each opening has a panel of its own, also while the last one is still fading out
    var opening by remember { mutableIntStateOf(0) }
    var wasOpen by remember { mutableStateOf(false) }
    if (isOpen != wasOpen) {
        wasOpen = isOpen
        if (isOpen) opening++
    }
    var origin by remember { mutableStateOf(TransformOrigin(1f, 0f)) }
    val positionProvider = remember { AnchoredPositionProvider(below = true) { origin = it } }

    // A press on the button while the list is open also dismisses it, before or after the click
    var lastDismiss by remember { mutableStateOf<TimeMark?>(null) }

    fun press() {
        when {
            isOpen -> onOpenChange(false)
            lastDismiss?.let { it.elapsedNow() < DismissClickWindow } == true -> Unit
            tv.isConnected -> scope.launch { onPlay(null) }
            else -> onOpenChange(true)
        }
    }

    Box {
        IconButton(
            onClick = ::press,
            colors = IconButtonDefaults.iconButtonColors(
                contentColor = if (isOpen) MaterialTheme.colorScheme.primary else LocalContentColor.current,
            ),
        ) {
            Icon(Icons.Default.Cast, contentDescription = "Play on TV")
        }

        if (visibleState.currentState || visibleState.targetState) {
            Popup(
                popupPositionProvider = positionProvider,
                onDismissRequest = {
                    lastDismiss = TimeSource.Monotonic.markNow()
                    onOpenChange(false)
                },
                properties = PopupProperties(focusable = true, dismissOnClickOutside = true),
            ) {
                val spatial = MaterialTheme.motionScheme
                AnimatedVisibility(
                    visibleState = visibleState,
                    enter = fadeIn(spatial.defaultEffectsSpec()) +
                        scaleIn(spatial.defaultSpatialSpec(), initialScale = .95f, transformOrigin = origin) +
                        slideInVertically(spatial.defaultSpatialSpec()) { -it / 20 },
                    exit = fadeOut(spatial.fastEffectsSpec()) + scaleOut(spatial.fastSpatialSpec(), targetScale = .95f, transformOrigin = origin),
                ) {
                    key(opening) {
                        TvPicker(
                            tv = tv,
                            onPick = {
                                // Not while it is fading out
                                if (isOpen) {
                                    onOpenChange(false)
                                    scope.launch { onPlay(it.deviceId) }
                                }
                            },
                            onDismiss = { onOpenChange(false) },
                            isOpen = isOpen,
                        )
                    }
                }
            }
        }
    }
}
