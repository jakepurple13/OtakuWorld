package com.programmersbox.animeworldtv.onboarding

import android.os.Looper
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.common.util.UnstableApi
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.programmersbox.anime.shared.videoplayer.videoPlayerStyle
import com.programmersbox.animeworldtv.player.DIM
import com.programmersbox.animeworldtv.player.HeldKey
import com.programmersbox.animeworldtv.player.PendingJump
import com.programmersbox.animeworldtv.player.PlayerAction
import com.programmersbox.animeworldtv.player.PlayerBars
import com.programmersbox.animeworldtv.player.PlayerPanel
import com.programmersbox.animeworldtv.player.PlayerUiState
import com.programmersbox.animeworldtv.player.orClassic
import com.programmersbox.animeworldtv.settings.drawPicture
import com.programmersbox.animeworldtv.settings.stored
import com.programmersbox.animeworldtv.ui.RestoreFocus
import com.programmersbox.animeworldtv.ui.TvPanel
import com.programmersbox.animeworldtv.ui.TvPanelItem
import com.programmersbox.animeworldtv.ui.focusMemory
import com.programmersbox.animeworldtv.ui.rememberTvFocusMemory
import com.programmersbox.animeworldtv.ui.trackFocus
import kotlinx.coroutines.delay

private const val EPISODES = 12
private const val FIRST_EPISODE = 3
private const val DURATION_MS = 24 * 60_000L

/** Far from both ends, so that there is room to jump. */
private const val START_MS = 8 * 60_000L

private const val VIDEO = "video"
private const val HELP = "Left and Right jump 10 seconds. Down opens the episodes. Back closes the player."
private const val EMPTY = "Only a sample. This button does nothing here."
private const val EMPTY_MILLIS = 3_000L

/**
 * A picture with the bars of the real player. The keys do what they do there while the bars are hidden. Here they stay, to show
 * what each key does.
 *
 * @param onLeave closes it, for a key of the remote that does. Back is up to the caller.
 */
@Composable
internal fun SamplePlayer(onTried: (Tip) -> Unit, onLeave: () -> Unit) {
    var episode by remember { mutableIntStateOf(FIRST_EPISODE) }
    var showsEpisodes by remember { mutableStateOf(false) }
    val style = videoPlayerStyle.stored { asFlow().orClassic() }
    val scope = rememberCoroutineScope()
    val heldKey = remember { HeldKey() }
    val video = remember(episode) { SampleVideo() }
    val state = remember(video) { PlayerUiState(video, PendingJump(), heldKey, scope, onJump = { onTried(Tip.Jump) }) }
    DisposableEffect(state) { onDispose(state.observe()) }
    LaunchedEffect(state, state.isPlaying) {
        while (state.isPlaying) {
            state.updatePosition()
            delay(500)
        }
    }
    // How often a button was pressed that has no function here
    var emptyPresses by remember { mutableIntStateOf(0) }
    var showsEmpty by remember { mutableStateOf(false) }
    LaunchedEffect(emptyPresses) {
        if (emptyPresses == 0) return@LaunchedEffect
        showsEmpty = true
        delay(EMPTY_MILLIS)
        showsEmpty = false
    }
    LifecycleStartEffect(state) { onStopOrDispose { state.pause() } }

    fun openEpisodes() {
        onTried(Tip.Episodes)
        showsEpisodes = true
    }

    fun change(to: Int) {
        if (to in 1..EPISODES) episode = to
    }

    fun act(action: PlayerAction, nowMs: Long, held: Boolean) {
        when (action) {
            PlayerAction.JumpBack -> state.jump(-1, nowMs, held)
            PlayerAction.JumpForward -> state.jump(1, nowMs, held)
            PlayerAction.TogglePause -> state.togglePause()
            PlayerAction.Play -> state.play()
            PlayerAction.Pause -> state.pause()
            // They always are
            PlayerAction.ShowBars, PlayerAction.HideBars -> Unit
            PlayerAction.OpenEpisodes -> openEpisodes()
            PlayerAction.Next -> change(to = episode + 1)
            PlayerAction.Previous -> change(to = episode - 1)
            PlayerAction.Leave -> {
                // An open panel would keep focus from the page below
                showsEpisodes = false
                onLeave()
            }
        }
    }

    val memory = rememberTvFocusMemory()
    Box(
        Modifier
            .fillMaxSize()
            // An air mouse could click the step underneath
            .pointerInput(Unit) { detectTapGestures { } }
            // The list gets the arrows and OK, as in the real player
            .onPreviewKeyEvent { heldKey.onKey(it, barsVisible = showsEpisodes, ::act) }
    ) {
        Canvas(
            Modifier
                .fillMaxSize()
                .semantics { contentDescription = "Sample player. $HELP" }
                .focusMemory(memory, VIDEO)
                .trackFocus()
                // As in the real player, for an air mouse
                .focusProperties { canFocus = true }
                .focusable()
        ) { drawPicture() }
        Text(
            if (showsEmpty) EMPTY else HELP,
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .align(Alignment.Center)
                .widthIn(max = 420.dp)
                .background(Color.Black.copy(alpha = .67f), RoundedCornerShape(20.dp))
                .padding(horizontal = 22.dp, vertical = 14.dp)
                // The video says what the keys do
                .semantics { if (showsEmpty) liveRegion = LiveRegionMode.Polite else hideFromAccessibility() },
        )
        if (style != null) PlayerBars(
            style = style,
            ui = state,
            visible = true,
            episode = "Episode $episode",
            show = "Only a sample",
            memory = memory,
            onOpenPanel = { if (it == PlayerPanel.Episodes) openEpisodes() else emptyPresses++ },
            onPrevious = { change(to = episode - 1) }.takeIf { episode > 1 },
            onNext = { change(to = episode + 1) }.takeIf { episode < EPISODES },
        )
        TvPanel(
            visible = showsEpisodes,
            title = "Episodes",
            subtitle = "Only a sample",
            items = (EPISODES downTo 1).map {
                val isPlaying = it == episode
                TvPanelItem(
                    key = "$it",
                    title = "Episode $it",
                    detail = if (isPlaying) "Playing" else null,
                    icon = if (isPlaying) Icons.Default.Equalizer else Icons.Default.RadioButtonUnchecked,
                    selected = isPlaying,
                ) { change(to = it) }
            },
            onDismiss = { showsEpisodes = false },
            dim = DIM,
        )
    }
    RestoreFocus(memory, remember { listOf(VIDEO) }, VIDEO)
}

/** Has a time that goes on, and nothing to play. So the bars and the jumps are those of the real player. */
@OptIn(UnstableApi::class)
private class SampleVideo : SimpleBasePlayer(Looper.getMainLooper()) {
    private var plays = true

    /** The position at the time [since]. */
    private var from = START_MS
    private var since = SystemClock.elapsedRealtime()

    private fun position() = (if (plays) from + SystemClock.elapsedRealtime() - since else from).coerceAtMost(DURATION_MS)

    private fun startAt(position: Long) {
        from = position
        since = SystemClock.elapsedRealtime()
    }

    override fun getState(): State = State.Builder()
        .setAvailableCommands(Player.Commands.Builder().addAll(COMMAND_PLAY_PAUSE, COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM).build())
        .setPlayWhenReady(plays, PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
        .setPlaybackState(STATE_READY)
        .setPlaylist(listOf(MediaItemData.Builder(VIDEO).setDurationUs(DURATION_MS * 1_000).setIsSeekable(true).build()))
        .setContentPositionMs { position() }
        .build()

    override fun handleSetPlayWhenReady(playWhenReady: Boolean): ListenableFuture<*> {
        startAt(position())
        plays = playWhenReady
        return Futures.immediateVoidFuture()
    }

    override fun handleSeek(mediaItemIndex: Int, positionMs: Long, seekCommand: Int): ListenableFuture<*> {
        startAt(positionMs)
        return Futures.immediateVoidFuture()
    }
}
