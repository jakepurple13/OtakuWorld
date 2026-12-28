package com.programmersbox.anime.shared.videoplayer

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import com.programmersbox.anime.shared.videoplayer.upscaling.Upscaling
import com.programmersbox.anime.shared.videoplayer.upscaling.UpscalingSupport
import com.programmersbox.anime.shared.videoplayer.upscaling.isAllowed
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val PICK_CLOSE_DELAY_MS = 160L

/**
 * Right-click menu for the player; "Upscaling ›" opens a radio submenu and is hidden when [support] is None.
 * [offset] is the click point inside the parent. The menu hangs off a zero-size box at that point, so it
 * opens at the cursor and flips at the window edges like any dropdown.
 */
@Composable
internal fun PlayerContextMenu(
    expanded: Boolean,
    offset: DpOffset,
    playing: Boolean,
    upscaling: Upscaling,
    support: UpscalingSupport,
    onDismiss: () -> Unit,
    onPlayPause: () -> Unit,
    onFullscreen: () -> Unit,
    onPictureSize: () -> Unit,
    onUpscaling: (Upscaling) -> Unit,
    onCast: () -> Unit,
    onSubtitles: () -> Unit,
    onShortcuts: () -> Unit,
) {
    var submenuOpen by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    fun close() {
        submenuOpen = false
        onDismiss()
    }

    fun act(action: () -> Unit) {
        action()
        close()
    }

    Box(Modifier.offset(offset.x, offset.y).size(0.dp)) {
        DropdownMenu(expanded = expanded, onDismissRequest = ::close, offset = DpOffset.Zero) {
            MenuRow(if (playing) "Pause" else "Play", "Space") { act(onPlayPause) }
            MenuRow("Fullscreen", "F") { act(onFullscreen) }
            MenuRow("Picture size", "Z") { act(onPictureSize) }
            if (support != UpscalingSupport.None) {
                Box {
                    MenuRow("Upscaling", "›") { submenuOpen = true }
                    // Hangs off the row's top trailing corner, so the submenu flies out beside the row.
                    Box(Modifier.align(Alignment.TopEnd).size(0.dp)) {
                        DropdownMenu(expanded = submenuOpen, onDismissRequest = ::close, offset = DpOffset.Zero) {
                            UpscalingItems(upscaling, support) { mode ->
                                onUpscaling(mode)
                                scope.launch {
                                    delay(PICK_CLOSE_DELAY_MS)
                                    close()
                                }
                            }
                        }
                    }
                }
            }
            MenuRow("Play on TV…", "") { act(onCast) }
            MenuRow("Subtitles…", "Shift + C") { act(onSubtitles) }
            MenuRow("Keyboard shortcuts", "?") { act(onShortcuts) }
        }
    }
}

@Composable
private fun UpscalingItems(upscaling: Upscaling, support: UpscalingSupport, onPick: (Upscaling) -> Unit) {
    Upscaling.entries.forEach { mode ->
        DropdownMenuItem(
            text = { Text(mode.label) },
            leadingIcon = { RadioButton(selected = mode == upscaling, onClick = null) },
            enabled = mode.isAllowed(support),
            onClick = { onPick(mode) },
        )
    }
    Text(
        "Press U to cycle",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.width(180.dp).padding(horizontal = 16.dp, vertical = 8.dp),
    )
}

@Composable
private fun MenuRow(label: String, trailing: String, onClick: () -> Unit) {
    DropdownMenuItem(
        text = {
            Row {
                Text(label, modifier = Modifier.width(140.dp))
                Text(trailing, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, softWrap = false)
            }
        },
        onClick = onClick,
    )
}
