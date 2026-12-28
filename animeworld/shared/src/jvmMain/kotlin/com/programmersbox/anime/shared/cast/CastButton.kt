package com.programmersbox.anime.shared.cast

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
    // Each opening has a panel of its own, also while the last one is still fading out
    var opening by remember { mutableIntStateOf(0) }
    var wasOpen by remember { mutableStateOf(false) }
    if (isOpen != wasOpen) {
        wasOpen = isOpen
        if (isOpen) opening++
    }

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

        TvPanelPopup(
            isOpen = isOpen,
            onDismissRequest = {
                lastDismiss = TimeSource.Monotonic.markNow()
                onOpenChange(false)
            },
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
