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
import androidx.compose.runtime.rememberUpdatedState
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.viewModelScope
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.ui.compose.ContentFrame
import androidx.media3.ui.compose.SURFACE_TYPE_SURFACE_VIEW
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import com.programmersbox.anime.shared.VideoScreen
import com.programmersbox.anime.shared.episodeload.EpisodeLoadDecision
import com.programmersbox.anime.shared.episodeload.EpisodeLoader
import com.programmersbox.anime.shared.nextEpisode
import com.programmersbox.anime.shared.previousEpisode
import com.programmersbox.anime.shared.subtitles.SubtitleSettingsRepository
import com.programmersbox.anime.shared.videoplayer.PlayerStyle
import com.programmersbox.anime.shared.videoplayer.SubtitleOverlay
import com.programmersbox.anime.shared.videoplayer.videoPlayerStyle
import com.programmersbox.animeworldtv.settings.SubtitleStylePage
import com.programmersbox.animeworldtv.settings.readAgain
import com.programmersbox.animeworldtv.settings.stored
import com.programmersbox.animeworldtv.ui.ColorVisionBox
import com.programmersbox.animeworldtv.ui.LocalColorVision
import com.programmersbox.animeworldtv.ui.LocalIsTopPage
import com.programmersbox.animeworldtv.ui.RestoreFocus
import com.programmersbox.animeworldtv.ui.TvPageOver
import com.programmersbox.animeworldtv.ui.TvSizes
import com.programmersbox.animeworldtv.ui.focusMemory
import com.programmersbox.animeworldtv.ui.ignoreHeldOk
import com.programmersbox.animeworldtv.ui.rememberTvFocusMemory
import com.programmersbox.animeworldtv.ui.rememberWhile
import com.programmersbox.animeworldtv.ui.trackFocus
import com.programmersbox.datastore.DataStoreHandling
import com.programmersbox.datastore.asState
import com.programmersbox.kmpmodels.KmpChapterModel
import com.programmersbox.kmpmodels.KmpInfoModel
import com.programmersbox.kmpuiviews.utils.LocalNavActions
import com.programmersbox.sharedcomponents.notifier.InAppNotifier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import org.koin.compose.koinInject

/** How long the bars stay without a key press while the video plays. */
private const val BARS_MILLIS = 5_000L

/** A second press of the OK or Next that opened this page must not pause it, or skip its episode. */
private const val IGNORE_AGAIN_MILLIS = 500L

/** More than the time from a press to its first repeat. */
private const val SILENCE_MILLIS = 1_000L

/** From the bottom of the screen to the subtitles. */
private val SubtitlesLow = 44.dp
private val SubtitlesAboveBars = 158.dp

/**
 * Plays the episode of [videoScreen], which has to be the key of this page.
 *
 * @param loadEpisode finds the streams of an episode and opens it in place of this page. Called off the main thread.
 * With `fromSameServer` it asks for a server only if the one that plays now doesn't offer the episode.
 */
@Composable
fun PlayerScreen(
    videoScreen: VideoScreen,
    viewModel: TvPlayerViewModel,
    episodeLoader: EpisodeLoader,
    loadEpisode: suspend (episode: KmpChapterModel, show: KmpInfoModel, fromSameServer: Boolean) -> Unit,
) {
    val navActions = LocalNavActions.current
    val notifier = koinInject<InAppNotifier>()
    val isTopPage = LocalIsTopPage.current
    val player: Player? = viewModel.session.player
    val nowPlaying = viewModel.nowPlaying
    val previous = remember(nowPlaying) { nowPlaying?.run { show.previousEpisode(episode.url) } }
    val next = remember(nowPlaying) { nowPlaying?.run { show.nextEpisode(episode.url) } }
    var switching by remember { mutableStateOf<Job?>(null) }
    val heldKey = remember { HeldKey() }
    var autoplay by koinInject<DataStoreHandling>().autoplayNextEpisode.asState()
    var panel by remember { mutableStateOf<PlayerPanel?>(null) }
    var stylesOpen by remember { mutableStateOf(false) }
    var playsAfterStyles by remember { mutableStateOf(false) }

    FinishHandoff(episodeLoader)

    fun leave() {
        // An open panel would keep focus from the page below
        panel = null
        stylesOpen = false
        viewModel.changesServer = false
        viewModel.close()
        // Not popBackStack: a second call would close the page below
        navActions.remove(videoScreen)
    }

    LaunchedEffect(viewModel) {
        viewModel.leaveRequests.collect {
            if (switching?.isActive == true) episodeLoader.decide(EpisodeLoadDecision.Cancel)
            leave()
        }
    }
    LaunchedEffect(viewModel) {
        viewModel.upscalingFailures.collect { notifier.info("Upscaling is off for this episode", "This TV can't show it that way") }
    }

    fun switchTo(episode: KmpChapterModel, fromSameServer: Boolean) {
        val (show, current) = nowPlaying ?: return
        // A second press can come before the loader has started, or before its screen covers this page
        val isStarting = switching?.isActive == true && episodeLoader.state == null
        if (isStarting || !isTopPage()) return
        // While a cancelled load still blocks the loader, this one is refused. Then the video goes on. One that
        // ended is stopped anyway, because the page closes at the end.
        if (!episodeLoader.isBusy || player?.playbackState == Player.STATE_ENDED) {
            // An open panel would keep focus from what comes next
            panel = null
            viewModel.prepareToSwitch(changesServer = episode.url == current.url)
        }
        val loads = episodeLoader.loadNumber
        val load = viewModel.viewModelScope.launch(Dispatchers.IO) { loadEpisode(episode, show, fromSameServer) }
        switching = load
        viewModel.viewModelScope.launch {
            // A source can hold a load for minutes after it was cancelled
            val cancelled = snapshotFlow { episodeLoader.run { loadNumber != loads && cancelledLoad == loadNumber } }.filter { it }
            val ended = flow {
                load.join()
                emit(true)
            }
            merge(cancelled, ended).first()
            // Never again once something has taken its place. The loading screen may still cover it for a moment.
            snapshotFlow(isTopPage).first { it }
            if (switching === load) viewModel.stay()
        }
    }

    LifecycleStartEffect(viewModel) {
        onStopOrDispose {
            // Neither loading nor replaced, so the choice of a server was cancelled
            if (isTopPage()) viewModel.changesServer = false
            viewModel.pause()
        }
    }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                // Another one already took its place
                if (viewModel.session.player !== player) return
                notifier.error("Playback failed", error.message)
                viewModel.onError(error.message)
                leave()
            }
        }
        player?.addListener(listener)
        // It was already loading before this page knew it
        player?.playerError?.let(listener::onPlayerError)
        onDispose { player?.removeListener(listener) }
    }

    if (stylesOpen) DisposableEffect(player) {
        // Whatever makes it play, such as a phone: it would be heard behind the page
        val listener = object : Player.Listener {
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                if (playWhenReady) stylesOpen = false
            }
        }
        player?.addListener(listener)
        if (player?.playWhenReady == true) stylesOpen = false
        onDispose { player?.removeListener(listener) }
    }

    /** The media keys while the styles are open. All of them, because Android gives one that nobody took to another app. */
    fun onKeyOverStyles(event: KeyEvent): Boolean {
        val action = playerAction(event.key, barsVisible = true)
        if (action == null || event.key == Key.Back) return false
        if (event.type == KeyEventType.KeyUp) heldKey.release(event.key)
        if (event.type != KeyEventType.KeyDown || event.nativeKeyEvent.repeatCount > 0) return true
        when (action) {
            PlayerAction.Play, PlayerAction.TogglePause -> {
                // The page is closed before the key is up, which then arrives in the player
                heldKey.press(event.key, action, repeated = false)
                Util.handlePlayButtonAction(viewModel.session.player)
            }

            PlayerAction.Pause -> playsAfterStyles = false
            PlayerAction.Leave -> leave()
            // Nobody sees where a jump goes
            else -> Unit
        }
        return true
    }

    PlayerContent(
        player = player,
        pendingJump = viewModel.pendingJump,
        heldKey = heldKey,
        style = videoPlayerStyle.stored { asFlow().orClassic() },
        episode = videoScreen.showName,
        show = viewModel.showTitle,
        subtitleSettings = viewModel.session.subtitleSettings,
        pictureSize = viewModel.pictureSize,
        hasEffects = viewModel.hasEffects,
        panelOpen = panel != null,
        onOpenPanel = { panel = it },
        onLeave = ::leave,
        onPrevious = previous?.let { { switchTo(it, fromSameServer = true) } },
        onNext = next?.let { { switchTo(it, fromSameServer = true) } },
        upNext = next?.name?.takeIf { autoplay && viewModel.offersNext },
        onPlayUpNext = {
            // Also when it can't load, or it would be tried again and again
            viewModel.offersNext = false
            next?.let { switchTo(it, fromSameServer = true) }
        },
        onStay = { viewModel.offersNext = false },
    ) {
        PlayerPanels(
            open = panel,
            onOpen = { panel = it },
            viewModel = viewModel,
            autoplay = autoplay,
            onAutoplay = { autoplay = it },
            onSwitch = { switchTo(it, fromSameServer = false) },
            onOpenStyles = {
                playsAfterStyles = player?.playWhenReady == true
                viewModel.pause()
                heldKey.forgetPress()
                stylesOpen = true
            },
        )
    }
    // Not another page: this one would lose its panel, and what a phone asks of the player would wait until the user is back
    ColorVisionBox(overVideo = true) {
        TvPageOver(
            visible = stylesOpen,
            title = "Subtitles",
            onDismiss = {
                stylesOpen = false
                if (playsAfterStyles) viewModel.session.player?.play()
            },
        ) {
            Box(Modifier.onPreviewKeyEvent(::onKeyOverStyles)) { SubtitleStylePage(viewModel.session.subtitleSettings) }
        }
    }
}

/** Classic while the first read fails, because there are no bars before the style is known. */
internal fun Flow<PlayerStyle>.orClassic(): Flow<PlayerStyle> = flow {
    var isKnown = false
    val styles = onEach { isKnown = true }.readAgain { if (!isKnown) emit(PlayerStyle.Classic) }
    emitAll(styles)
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

/**
 * The video with its bars.
 *
 * @param player null while it is being set up, and after it was released
 * @param style null until it is known. There are no bars then, or they would change right after they appeared.
 * @param hasEffects whether [player] draws its video through effects
 * @param panelOpen whether one of the [panels] is open. It gets the arrows and OK then, and the bars stay as they are.
 * @param onPrevious null when there is no such episode. [onNext] too.
 * @param upNext the episode to offer near the end. With null the page closes at the end.
 * @param onStay has to take [upNext] away
 */
@OptIn(UnstableApi::class)
@Composable
internal fun PlayerContent(
    player: Player?,
    pendingJump: PendingJump,
    heldKey: HeldKey,
    style: PlayerStyle?,
    episode: String,
    show: String?,
    subtitleSettings: SubtitleSettingsRepository,
    pictureSize: TvPictureSize,
    hasEffects: Boolean = false,
    panelOpen: Boolean,
    onOpenPanel: (PlayerPanel) -> Unit,
    onLeave: () -> Unit,
    onPrevious: (() -> Unit)?,
    onNext: (() -> Unit)?,
    upNext: String?,
    onPlayUpNext: () -> Unit,
    onStay: () -> Unit,
    panels: @Composable () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val state = remember(player) { PlayerUiState(player, pendingJump, heldKey, scope) }
    var barsVisible by remember { mutableStateOf(true) }
    val presses = remember { mutableIntStateOf(0) }
    var justOpened by remember { mutableStateOf(true) }
    val memory = rememberTvFocusMemory()
    // A live stream has no end to count down to
    val offersNext = upNext != null && !state.isLive
    val cardVisible = rememberUpNextVisible(state, allowed = offersNext && !panelOpen)
    val barsShown = barsVisible && !cardVisible

    DisposableEffect(state) { onDispose(state.observe()) }
    val followsPosition = barsVisible || offersNext
    LaunchedEffect(state, followsPosition) {
        while (followsPosition) {
            state.updatePosition()
            delay(500)
        }
    }
    LaunchedEffect(Unit) {
        delay(IGNORE_AGAIN_MILLIS)
        justOpened = false
    }
    LaunchedEffect(state.wantsToPlay) {
        if (!state.wantsToPlay) barsVisible = true
    }
    LaunchedEffect(barsVisible, state.isPlaying, panelOpen) {
        if (barsVisible && state.isPlaying && !panelOpen) snapshotFlow { presses.intValue }.collectLatest {
            delay(BARS_MILLIS)
            barsVisible = false
        }
    }

    LaunchedEffect(cardVisible) {
        // A video that isn't playing needs them again once the card is gone
        if (cardVisible && state.wantsToPlay) barsVisible = false
    }
    val canCloseAtEnd by rememberUpdatedState(!offersNext && !panelOpen)
    LaunchedEffect(state.hasEnded) {
        if (!state.hasEnded) return@LaunchedEffect
        // The offer can end in an open panel, which has to stay
        if (offersNext) snapshotFlow { canCloseAtEnd }.first { it }
        // Its repeats would go on in the page below
        heldKey.awaitRelease()
        onLeave()
    }

    fun openPanel(panel: PlayerPanel) {
        state.finishJump()
        heldKey.forgetPress()
        onOpenPanel(panel)
    }

    fun changeEpisode(change: (() -> Unit)?) {
        if (justOpened || change == null) return
        // Or it would count down again after a load that was cancelled
        if (cardVisible) onStay()
        change()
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
            PlayerAction.OpenEpisodes -> openPanel(PlayerPanel.Episodes)
            PlayerAction.Next -> changeEpisode(onNext)
            PlayerAction.Previous -> changeEpisode(onPrevious)
            PlayerAction.Leave -> onLeave()
        }
        if (action in ShowsBars) barsVisible = true
    }

    fun onKey(event: KeyEvent): Boolean {
        if (event.key != Key.Back && event.type == KeyEventType.KeyDown) presses.intValue++
        // A panel and the card get the same keys as the bars
        return heldKey.onKey(event, barsVisible || panelOpen || cardVisible, ::act)
    }

    BackHandler { if (cardVisible) onStay() else playerAction(Key.Back, barsVisible)?.let { act(it) } }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .then(if (state.keepsScreenOn) Modifier.keepScreenOn() else Modifier)
            .ignoreHeldOk(Unit, IGNORE_AGAIN_MILLIS)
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
            ContentFrame(
                player = remember(player, hasEffects) { if (player != null && hasEffects) UpscaledSurface(player) else player },
                surfaceType = SURFACE_TYPE_SURFACE_VIEW,
                contentScale = pictureSize.contentScale,
                keepContentOnReset = true,
            )
        }
        LocalColorVision.current.LeaveOutVideo()
        ColorVisionBox(overVideo = true, modifier = Modifier.fillMaxSize()) {
            if (player != null) Subtitles(
                player = player,
                settings = subtitleSettings,
                raised = barsShown,
                end = if (panelOpen) TvSizes.PanelWidth else if (cardVisible) UpNextSpace else TvSizes.SafeX,
            )
            AnimatedVisibility(
                visible = state.isWaiting,
                // Not for the moment that a jump takes
                enter = fadeIn(tween(200, delayMillis = 300)),
                exit = fadeOut(tween(200)),
                modifier = Modifier.align(Alignment.Center),
            ) { ProgressRing() }
            Badge(state, enabled = !barsShown)
            if (style != null) PlayerBars(style, state, barsShown, episode, show, memory, ::openPanel, onPrevious, onNext)
            UpNextCard(
                episode = upNext.takeIf { cardVisible },
                running = state.goesOn,
                memory = memory,
                onPlay = onPlayUpNext,
                onStay = onStay,
            )
            // Inside this box, so that media keys and the release of every key still arrive here
            panels()
        }
    }

    val (focusKeys, firstKey) = when {
        cardVisible -> UpNextKeys to PLAY_NOW
        barsVisible -> BarKeys to PLAY
        else -> VideoKeys to VIDEO
    }
    RestoreFocus(memory, focusKeys, firstKey)
}

private val Repeats = setOf(PlayerAction.JumpBack, PlayerAction.JumpForward)
private val ShowsBars = setOf(PlayerAction.TogglePause, PlayerAction.Play, PlayerAction.Pause, PlayerAction.ShowBars)

internal const val SUBTITLES_TAG = "subtitles"

private const val VIDEO = "video"
private val VideoKeys = listOf(VIDEO)

/**
 * The key that the player acted on. Its repeats belong to it too, whatever has focus by then. So does its key-up: the
 * system would give one of a media key to another app.
 */
internal class HeldKey {
    var key: Key? = null
        private set
    var action: PlayerAction? = null
        private set

    /** Counts the presses and repeats since a key was last released. */
    private val presses = MutableStateFlow(0)

    /** [action] is null for a key that belongs to whatever has focus. */
    fun press(key: Key, action: PlayerAction?, repeated: Boolean) {
        presses.value++
        if (repeated) return
        this.key = key.takeIf { action != null }
        this.action = action
    }

    /** For when the release may never arrive. The repeats still belong to the key. */
    fun forgetPress() {
        presses.value = 0
    }

    /**
     * Returns once no key is held. A key that is silent for [SILENCE_MILLIS] counts as released: a held one repeats, and
     * its key-up is lost when another window takes focus.
     */
    @kotlin.OptIn(ExperimentalCoroutinesApi::class)
    suspend fun awaitRelease() {
        presses.mapLatest { if (it > 0) delay(SILENCE_MILLIS) }.first()
    }

    fun release(key: Key): Boolean {
        presses.value = 0
        if (this.key != key) return false
        this.key = null
        return true
    }

    /**
     * Does what [playerAction] says about a key, and returns whether that was anything.
     *
     * @param act also gets the time of the press, and whether it is a repeat
     */
    fun onKey(event: KeyEvent, barsVisible: Boolean, act: (action: PlayerAction, nowMs: Long, held: Boolean) -> Unit): Boolean {
        // Back only arrives here on some Android versions, so BackHandler does it
        if (event.key == Key.Back) return false
        if (event.type == KeyEventType.KeyUp) return release(event.key)
        if (event.type != KeyEventType.KeyDown) return false
        val repeated = event.nativeKeyEvent.repeatCount > 0
        // The first press can show the bars, but holding it doesn't become something else then
        val action = if (repeated && event.key == key) this.action else playerAction(event.key, barsVisible)
        press(event.key, action, repeated)
        if (action == null) return false
        if (!repeated || action in Repeats) act(action, event.nativeKeyEvent.eventTime, repeated)
        return true
    }
}

@Composable
private fun Subtitles(player: Player, settings: SubtitleSettingsRepository, raised: Boolean, end: Dp) {
    val rise by animateDpAsState(if (raised) SubtitlesAboveBars - SubtitlesLow else 0.dp, tween(300, easing = BarEasing), label = "rise")
    val animatedEnd by animateDpAsState(end, tween(300, easing = BarEasing), label = "end")
    SubtitleOverlay(
        player = player,
        settings = settings,
        modifier = Modifier
            .fillMaxSize()
            // Moved, not made smaller, because the size of the text depends on the height
            .graphicsLayer { translationY = -rise.toPx() }
            .padding(start = TvSizes.SafeX, end = animatedEnd, top = TvSizes.SafeY, bottom = SubtitlesLow)
            .testTag(SUBTITLES_TAG),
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
