package com.programmersbox.anime.shared.videoplayer

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import com.programmersbox.anime.shared.videoplayer.upscaling.Upscaling
import com.programmersbox.anime.shared.videoplayer.upscaling.UpscalingSupport
import com.programmersbox.anime.shared.videoplayer.upscaling.isAllowed
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val PICK_CLOSE_DELAY_MS = 160L
private val MenuWidth = 260.dp
// Top padding plus three 48 dp rows puts the submenu level with the Upscaling row.
private val UpscalingRowY = 8.dp + 48.dp * 3

/** Right-click menu for the player; "Upscaling ›" opens a radio submenu and is hidden when [support] is None. */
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

    DropdownMenu(expanded = expanded, onDismissRequest = ::close, offset = offset, modifier = Modifier.width(MenuWidth)) {
        MenuRow(if (playing) "Pause" else "Play", "Space") { act(onPlayPause) }
        MenuRow("Fullscreen", "F") { act(onFullscreen) }
        MenuRow("Picture size", "Z") { act(onPictureSize) }
        if (support != UpscalingSupport.None) {
            MenuRow("Upscaling", "›") { submenuOpen = true }
        }
        MenuRow("Subtitles…", "Shift + C") { act(onSubtitles) }
        MenuRow("Keyboard shortcuts", "?") { act(onShortcuts) }
    }

    if (expanded && submenuOpen && support != UpscalingSupport.None) {
        DropdownMenu(
            expanded = true,
            onDismissRequest = ::close,
            offset = DpOffset(offset.x + MenuWidth, offset.y + UpscalingRowY),
        ) {
            Upscaling.entries.forEach { mode ->
                DropdownMenuItem(
                    text = { Text(mode.label) },
                    leadingIcon = { RadioButton(selected = mode == upscaling, onClick = null) },
                    enabled = mode.isAllowed(support),
                    onClick = {
                        onUpscaling(mode)
                        scope.launch {
                            delay(PICK_CLOSE_DELAY_MS)
                            close()
                        }
                    },
                )
            }
            Text(
                "Press U to cycle",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.width(180.dp).padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
    }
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
