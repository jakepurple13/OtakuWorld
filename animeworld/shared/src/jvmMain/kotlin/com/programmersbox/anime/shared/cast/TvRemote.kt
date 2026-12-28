package com.programmersbox.anime.shared.cast

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeDown
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.programmersbox.anime.shared.videoplayer.formatPlayerTime
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.seconds

private const val JUMP_MS = 10_000L

/** A bit more than one of the 15 steps that a TV usually has. It rounds to its own steps, so less can do nothing. */
private const val VOLUME_STEP = .075f

/** For each repeat of a key that is held. These add up. */
private const val VOLUME_REPEAT = .01f

/** Longer than the TV takes to say its new volume. */
private val VOLUME_TIME = 1.seconds

/** The menu composes all of them at once. */
private const val MAX_TRACKS = 200

/**
 * The panel that controls what plays on the TV. Space plays and pauses, whichever button has the focus (Enter presses that one),
 * and the left and right arrows jump.
 */
@Composable
internal fun TvRemote(state: State<CastUiState>, player: RemotePlayer, onDismiss: () -> Unit) {
    // Only the timeline moves with the position
    val now by remember(state) { derivedStateOf { state.value.copy(positionMs = 0) } }
    val isEnabled = !now.isLost
    val canPlay = isEnabled && !now.isOpening
    val hasTimeline = isEnabled && now.durationMs > 0
    val hasSubtitles = isEnabled && now.tracks.isNotEmpty()

    // A button that can't be used anymore loses the focus, and then no key would arrive
    val focus = remember { FocusRequester() }
    LaunchedEffect(isEnabled, canPlay, hasTimeline, hasSubtitles, now.canSetVolume) { focus.requestFocus() }
    val keys = remember(player) { RemoteKeys(player) }
    val isWindowFocused = LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(isWindowFocused) { if (!isWindowFocused) keys.releaseAll() }

    TvPanel(
        focus,
        onDismiss,
        Modifier
            .onFocusChanged { if (!it.hasFocus) keys.releaseAll() }
            .onPreviewKeyEvent(keys::playOrPause)
            .onKeyEvent(keys::jump),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            NetworkText(now.episodeName ?: now.showTitle ?: "Playing", MaterialTheme.typography.titleMedium)
            val where = "on ${now.deviceName.orEmpty()}"
            NetworkText(
                now.showTitle?.takeIf { now.episodeName != null }?.let { "$it, $where" } ?: where.replaceFirstChar(Char::uppercase),
                MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurfaceVariant),
            )
        }
        if (now.isLost) Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(DISCONNECTED_FROM_TV, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.error)
            Text(
                "It connects again by itself. Stop ends it on this computer only.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Timeline(state, hasTimeline, player::seekTo, Modifier.onPreviewKeyEvent(keys::jump))
        Row(
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            IconButton(onClick = { player.seekBy(-JUMP_MS) }, enabled = hasTimeline) {
                Icon(Icons.Default.Replay10, contentDescription = "Back 10 seconds")
            }
            FilledIconButton(onClick = player::togglePlay, enabled = canPlay, modifier = Modifier.size(48.dp)) {
                if (now.playing) Icon(Icons.Default.Pause, contentDescription = "Pause")
                else Icon(Icons.Default.PlayArrow, contentDescription = "Play")
            }
            IconButton(onClick = { player.seekBy(JUMP_MS) }, enabled = hasTimeline) {
                Icon(Icons.Default.Forward10, contentDescription = "Forward 10 seconds")
            }
            Subtitles(now.tracks.take(MAX_TRACKS), now.activeTrackId, hasSubtitles, player::selectTrack)
            FilledTonalButton(onClick = player::stop) { Text("Stop") }
        }
        if (now.canSetVolume) Volume(now.volume, isEnabled, keys, player::setVolume)
    }
}

/** The keys of the remote. One that is held acts once, except for the volume. */
private class RemoteKeys(private val player: RemotePlayer) {
    private val held = mutableSetOf<Key>()

    /** Somebody else hears of it when they are released. */
    fun releaseAll() = held.clear()

    /** Before the button with the focus, which would act too. */
    fun playOrPause(event: KeyEvent) = event.key == Key.Spacebar && act(event) { if (!player.state.value.isOpening) player.togglePlay() }

    fun jump(event: KeyEvent) = when (event.key) {
        Key.DirectionLeft -> act(event) { player.seekBy(-JUMP_MS) }
        Key.DirectionRight -> act(event) { player.seekBy(JUMP_MS) }
        else -> false
    }

    fun volume(event: KeyEvent, change: (Float) -> Unit) = when (event.key) {
        Key.DirectionLeft, Key.DirectionDown -> act(event, { change(-VOLUME_REPEAT) }) { change(-VOLUME_STEP) }
        Key.DirectionRight, Key.DirectionUp -> act(event, { change(VOLUME_REPEAT) }) { change(VOLUME_STEP) }
        else -> false
    }

    private fun act(event: KeyEvent, onRepeat: () -> Unit = {}, action: () -> Unit): Boolean {
        if (event.type == KeyEventType.KeyUp) return held.remove(event.key)
        if (event.isMetaPressed || event.isCtrlPressed || event.isAltPressed || event.isShiftPressed) return false
        if (event.type == KeyEventType.KeyDown) if (held.add(event.key)) action() else onRepeat()
        return true
    }
}

@Composable
private fun Timeline(state: State<CastUiState>, isEnabled: Boolean, onSeek: (Long) -> Unit, modifier: Modifier) {
    // While the thumb is dragged, the TV doesn't move it. A lost connection ends that
    var dragged by remember(isEnabled) { mutableStateOf<Float?>(null) }
    val durationMs = state.value.durationMs
    val end = durationMs.coerceAtLeast(1).toFloat()
    val shown = if (durationMs > 0) (dragged ?: state.value.positionMs.toFloat()).coerceIn(0f, end) else 0f
    Column {
        Slider(
            value = shown,
            onValueChange = { dragged = it },
            onValueChangeFinished = {
                dragged?.let { onSeek(it.toLong()) }
                dragged = null
            },
            valueRange = 0f..end,
            enabled = isEnabled,
            modifier = modifier.semantics { contentDescription = "Position" },
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            // Not limited by a length that the TV doesn't know
            Time(dragged?.toLong() ?: state.value.positionMs)
            if (durationMs > 0) Time(durationMs)
        }
    }
}

@Composable
private fun Time(ms: Long) = Text(
    formatPlayerTime(ms),
    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
    color = MaterialTheme.colorScheme.onSurfaceVariant,
)

/** One track is turned on and off, and several have a menu. */
@Composable
private fun Subtitles(tracks: List<CastTrack>, activeId: Long?, isEnabled: Boolean, onSelect: (Long?) -> Unit) {
    var isOpen by remember { mutableStateOf(false) }
    Box {
        IconButton(
            onClick = { tracks.singleOrNull()?.let { track -> onSelect(track.id.takeIf { activeId == null }) } ?: run { isOpen = true } },
            enabled = isEnabled,
            colors = IconButtonDefaults.iconButtonColors(
                contentColor = if (activeId != null) MaterialTheme.colorScheme.primary else LocalContentColor.current,
            ),
            modifier = Modifier.semantics { stateDescription = if (activeId != null) "On" else "Off" },
        ) {
            Icon(Icons.Default.ClosedCaption, contentDescription = "Subtitles")
        }
        DropdownMenu(expanded = isOpen && isEnabled, onDismissRequest = { isOpen = false }) {
            @Composable
            fun Choice(label: String, id: Long?, origin: String? = null) = DropdownMenuItem(
                text = { NetworkText(label, MaterialTheme.typography.bodyLarge, Modifier.widthIn(max = 200.dp)) },
                onClick = {
                    isOpen = false
                    onSelect(id)
                },
                leadingIcon = { if (id == activeId) Icon(Icons.Default.Check, contentDescription = "Selected") },
                trailingIcon = origin?.let { { NetworkText(it, MaterialTheme.typography.labelSmall, Modifier.widthIn(max = 80.dp)) } },
            )
            Choice("Off", null)
            tracks.forEach { Choice(it.label, it.id, it.origin) }
        }
    }
}

@Composable
private fun Volume(volume: Float, isEnabled: Boolean, keys: RemoteKeys, onVolume: (Float) -> Unit) {
    // What the user asked for last. It counts until the TV had its time to say what it made of that
    var asked by remember(isEnabled) { mutableStateOf<Float?>(null) }
    var isDragged by remember(isEnabled) { mutableStateOf(false) }
    LaunchedEffect(asked, isDragged) {
        if (isDragged) return@LaunchedEffect
        delay(VOLUME_TIME)
        asked = null
    }
    fun ask(value: Float) {
        asked = value
        onVolume(value)
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(Icons.AutoMirrored.Default.VolumeDown, contentDescription = null)
        Slider(
            value = asked ?: volume,
            onValueChange = {
                isDragged = true
                ask(it)
            },
            onValueChangeFinished = { isDragged = false },
            enabled = isEnabled,
            modifier = Modifier
                .weight(1f)
                // The slider's own steps are smaller than the TV's
                .onPreviewKeyEvent { event -> keys.volume(event) { ask(((asked ?: volume) + it).coerceIn(0f, 1f)) } }
                .semantics { contentDescription = "Volume" },
        )
        Icon(Icons.AutoMirrored.Default.VolumeUp, contentDescription = null)
    }
}
