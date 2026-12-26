package com.programmersbox.animeworldtv.player

import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.keepScreenOn
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.compose.ContentFrame
import androidx.media3.ui.compose.SURFACE_TYPE_SURFACE_VIEW
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import com.programmersbox.anime.shared.VideoScreen
import com.programmersbox.anime.shared.episodeload.EpisodeLoader
import com.programmersbox.anime.shared.subtitles.SubtitleSettingsRepository
import com.programmersbox.anime.shared.videoplayer.SubtitleOverlay
import com.programmersbox.animeworldtv.ui.RestoreFocus
import com.programmersbox.animeworldtv.ui.TvSizes
import com.programmersbox.animeworldtv.ui.focusMemory
import com.programmersbox.animeworldtv.ui.ignoreHeldOk
import com.programmersbox.animeworldtv.ui.rememberTvFocusMemory
import com.programmersbox.animeworldtv.ui.rememberWhile
import com.programmersbox.animeworldtv.ui.trackFocus
import com.programmersbox.kmpuiviews.utils.LocalNavActions
import com.programmersbox.sharedcomponents.notifier.InAppNotifier
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import org.koin.compose.koinInject

/** How long the bars stay without a key press while the video plays. */
private const val BARS_MILLIS = 5_000L

/** A second press of the OK that opened the player must not pause it. */
private const val IGNORE_OK_MILLIS = 500L

/** From the bottom of the screen to the subtitles. */
private val SubtitlesLow = 44.dp
private val SubtitlesAboveBars = 158.dp

/** The panels that the bar and the remote ask for. */
enum class PlayerPanel { Episodes, Subtitles, Picture }

/** Plays the episode of [videoScreen], which has to be the key of this page. */
@Composable
fun PlayerScreen(videoScreen: VideoScreen, viewModel: TvPlayerViewModel, episodeLoader: EpisodeLoader) {
    val navActions = LocalNavActions.current
    val notifier = koinInject<InAppNotifier>()
    val player: Player? = viewModel.session.player

    FinishHandoff(episodeLoader)

    fun leave() {
        viewModel.close()
        // Not popBackStack: a second call would close the page below
        navActions.remove(videoScreen)
    }

    // Before the content, which has to finish a jump before the position is saved. Stopping goes the other way around.
    LifecycleStartEffect(viewModel) {
        onStopOrDispose { viewModel.pause() }
    }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_ENDED) leave()
            }

            override fun onPlayerError(error: PlaybackException) {
                notifier.error("Playback failed", error.message)
                leave()
            }
        }
        player?.addListener(listener)
        // It was already loading before this page knew it
        player?.playerError?.let(listener::onPlayerError)
        onDispose { player?.removeListener(listener) }
    }

    Box(Modifier.fillMaxSize()) {
        PlayerContent(
            player = player,
            episode = videoScreen.showName,
            show = viewModel.nowPlaying?.show?.title,
            subtitleSettings = viewModel.session.subtitleSettings,
            // The one place where a panel is asked for. Put the panels after this content, so they are over it.
            onOpenPanel = {},
            onLeave = ::leave,
        )
    }
}

/** Until this the [loader] waits for the player, and ignores every other episode. */
@Composable
private fun FinishHandoff(loader: EpisodeLoader) {
    val finish = remember(loader) {
        var finished = false
        // Once, because later it could end the hand-off of the next episode
        {
            if (!finished) loader.finishHandoff()
            finished = true
        }
    }
    LaunchedEffect(finish) {
        // Each frame callback runs only after the previous frame was drawn
        withFrameNanos { }
        withFrameNanos { }
        finish()
    }
    DisposableEffect(finish) { onDispose(finish) }
}

/** The video with its bars. [player] is null while it is being set up, and after it was released. */
@OptIn(UnstableApi::class)
@Composable
internal fun PlayerContent(
    player: Player?,
    episode: String,
    show: String?,
    subtitleSettings: SubtitleSettingsRepository,
    onOpenPanel: (PlayerPanel) -> Unit,
    onLeave: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val state = remember(player) { PlayerUiState(player, scope) }
    var barsVisible by remember { mutableStateOf(true) }
    val presses = remember { mutableIntStateOf(0) }
    val heldKey = remember { HeldKey() }
    val memory = rememberTvFocusMemory()

    DisposableEffect(state) { onDispose(state.observe()) }
    LifecycleStartEffect(state) { onStopOrDispose { state.finishJump() } }
    LaunchedEffect(state, barsVisible) {
        while (barsVisible) {
            state.updatePosition()
            delay(500)
        }
    }
    LaunchedEffect(state.wantsToPlay) {
        if (!state.wantsToPlay) barsVisible = true
    }
    LaunchedEffect(barsVisible, state.isPlaying) {
        if (barsVisible && state.isPlaying) snapshotFlow { presses.intValue }.collectLatest {
            delay(BARS_MILLIS)
            barsVisible = false
        }
    }

    fun act(action: PlayerAction, nowMs: Long = 0, held: Boolean = false) {
        when (action) {
            PlayerAction.JumpBack -> state.jump(-1, nowMs, held)
            PlayerAction.JumpForward -> state.jump(1, nowMs, held)
            PlayerAction.TogglePause -> state.togglePause()
            PlayerAction.Play -> state.play()
            PlayerAction.Pause -> state.pause()
            PlayerAction.ShowBars -> Unit
            PlayerAction.HideBars -> barsVisible = false
            PlayerAction.OpenEpisodes -> onOpenPanel(PlayerPanel.Episodes)
            PlayerAction.Leave -> {
                state.finishJump()
                onLeave()
            }
        }
        if (action in ShowsBars) barsVisible = true
    }

    fun onKey(event: KeyEvent): Boolean {
        // Back only arrives here on some Android versions, so BackHandler does it
        if (event.key == Key.Back) return false
        if (event.type == KeyEventType.KeyUp) return heldKey.release(event.key)
        if (event.type != KeyEventType.KeyDown) return false
        presses.intValue++
        val repeated = event.nativeKeyEvent.repeatCount > 0
        // The first press can show the bars, but holding it doesn't become something else then
        val action = if (repeated && event.key == heldKey.key) heldKey.action else playerAction(event.key, barsVisible)
        if (action == null) return false
        if (!repeated) heldKey.press(event.key, action)
        if (!repeated || action in Repeats) act(action, event.nativeKeyEvent.eventTime, repeated)
        return true
    }

    BackHandler { playerAction(Key.Back, barsVisible)?.let { act(it) } }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .then(if (state.keepsScreenOn) Modifier.keepScreenOn() else Modifier)
            .ignoreHeldOk(Unit, IGNORE_OK_MILLIS)
            .onPreviewKeyEvent { onKey(it) }
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .semantics { contentDescription = "Video" }
                .focusMemory(memory, VIDEO)
                .trackFocus()
                // An air mouse puts the TV in touch mode, where it couldn't have focus otherwise
                .focusProperties { canFocus = true }
                .focusable()
        ) {
            // Keeps the last picture while another episode loads
            ContentFrame(player, surfaceType = SURFACE_TYPE_SURFACE_VIEW, keepContentOnReset = true)
        }
        if (player != null) Subtitles(player, subtitleSettings, raised = barsVisible)
        AnimatedVisibility(
            visible = state.isWaiting,
            // Not for the moment that a jump takes
            enter = fadeIn(tween(200, delayMillis = 300)),
            exit = fadeOut(tween(200)),
            modifier = Modifier.align(Alignment.Center),
        ) { ProgressRing() }
        Badge(state, enabled = !barsVisible)
        PlayerBars(barsVisible, episode, show, state, memory, onOpenPanel)
    }

    RestoreFocus(memory, if (barsVisible) BarKeys else VideoKeys, if (barsVisible) PLAY else VIDEO)
}

private val Repeats = setOf(PlayerAction.JumpBack, PlayerAction.JumpForward)
private val ShowsBars = setOf(PlayerAction.TogglePause, PlayerAction.Play, PlayerAction.Pause, PlayerAction.ShowBars)

private const val VIDEO = "video"
private val VideoKeys = listOf(VIDEO)

/**
 * The key that the player acted on. Its repeats belong to it too, whatever has focus by then. So does its key-up: the
 * system would give one of a media key to another app.
 */
private class HeldKey {
    var key: Key? = null
        private set
    var action: PlayerAction? = null
        private set

    fun press(key: Key, action: PlayerAction) {
        this.key = key
        this.action = action
    }

    fun release(key: Key): Boolean {
        if (this.key != key) return false
        this.key = null
        return true
    }
}

@Composable
private fun Subtitles(player: Player, settings: SubtitleSettingsRepository, raised: Boolean) {
    val rise by animateDpAsState(if (raised) SubtitlesAboveBars - SubtitlesLow else 0.dp, tween(300, easing = BarEasing), label = "rise")
    SubtitleOverlay(
        player = player,
        settings = settings,
        modifier = Modifier
            .fillMaxSize()
            // Moved, not made smaller, because the size of the text depends on the height
            .graphicsLayer { translationY = -rise.toPx() }
            .padding(start = TvSizes.SafeX, end = TvSizes.SafeX, top = TvSizes.SafeY, bottom = SubtitlesLow)
            .semantics { contentDescription = "Subtitle text" },
    )
}

/** How far the last presses jumped, on the side they went to. */
@Composable
private fun Badge(state: PlayerUiState, enabled: Boolean) {
    val badge = state.badge.takeIf { enabled }
    val shown = rememberWhile(badge != null, badge)
    AnimatedVisibility(badge != null, enter = fadeIn(tween(150)), exit = fadeOut(tween(150))) {
        if (shown == null) return@AnimatedVisibility
        val forward = shown.direction > 0
        Box(
            contentAlignment = if (forward) Alignment.CenterEnd else Alignment.CenterStart,
            modifier = Modifier.fillMaxSize().padding(horizontal = 90.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .background(Color.Black.copy(alpha = .67f), CircleShape)
                    .padding(horizontal = 22.dp, vertical = 16.dp),
            ) {
                Icon(
                    if (forward) Icons.Default.FastForward else Icons.Default.FastRewind,
                    contentDescription = if (forward) "Forward" else "Back",
                    modifier = Modifier.size(24.dp),
                )
                AnimatedContent(shown.seconds, label = "seconds") {
                    Text("$it s", fontSize = 22.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
