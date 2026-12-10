package com.programmersbox.anime.shared.videoplayer

import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.testTag
import com.programmersbox.kmpuiviews.presentation.ProfileTags
import com.programmersbox.kmpuiviews.telemetry.koinSourceName
import com.programmersbox.telemetry.CrashReporter
import kotlin.time.TimeSource
import com.programmersbox.telemetry.events.PlaybackError
import com.programmersbox.telemetry.events.PlaybackStarted
import com.programmersbox.telemetry.Buckets
import com.programmersbox.telemetry.Analytics
import androidx.compose.runtime.getValue
import com.programmersbox.kmpuiviews.theme.SeedColorTheme
import com.programmersbox.datastore.asState
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.media.AudioManager
import android.provider.Settings
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.expandIn
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.BrightnessHigh
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.ClosedCaptionOff
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.net.toUri
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.text.CueGroup
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.upstream.DefaultBandwidthMeter
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import androidx.media3.ui.SubtitleView
import com.programmersbox.anime.shared.R
import com.programmersbox.anime.shared.StorageHolder
import com.programmersbox.anime.shared.VideoScreen
import com.programmersbox.anime.shared.cast.CastButton
import com.programmersbox.anime.shared.cast.CastConnection
import com.programmersbox.anime.shared.cast.CastController
import com.programmersbox.anime.shared.cast.CastDevicePickerSheet
import com.programmersbox.anime.shared.cast.CastRemoteRoute
import com.programmersbox.anime.shared.cast.CastResult
import com.programmersbox.anime.shared.cast.errorMessage
import com.programmersbox.anime.shared.subtitles.SubtitleQuickSheet
import com.programmersbox.anime.shared.subtitles.SubtitleSettingsRepository
import com.programmersbox.anime.shared.subtitles.SubtitleSettingsRoute
import com.programmersbox.anime.shared.subtitles.SubtitleTrackItem
import com.programmersbox.anime.shared.subtitles.apply
import com.programmersbox.anime.shared.subtitles.raisable
import com.programmersbox.anime.shared.subtitles.toCaptionSpec
import com.programmersbox.datastore.otakuDataStore
import com.programmersbox.helpfulutils.audioManager
import com.programmersbox.kmpuiviews.downloads.DownloadReadMarker
import com.programmersbox.kmpuiviews.utils.LocalNavActions
import com.programmersbox.kmpuiviews.utils.RecordTimeSpentDoing
import com.programmersbox.sharedcomponents.components.HideNavBarWhileOnScreen
import com.programmersbox.sharedcomponents.components.HideSystemBarsWhileOnScreen
import com.programmersbox.sharedcomponents.notifier.InAppNotifier
import com.programmersbox.uiviews.GenericInfo
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import com.programmersbox.anime.shared.GenericSharedAnime
import com.programmersbox.anime.shared.episodeload.shouldFinishHandoff
import org.koin.compose.koinInject
import java.security.SecureRandom
import java.util.Locale
import java.util.Objects
import java.util.concurrent.TimeUnit
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSession
import android.graphics.Bitmap
import android.graphics.Rect
import android.graphics.drawable.BitmapDrawable
import android.media.MediaFormat
import android.os.Handler
import android.os.Looper
import androidx.media3.common.Format
import androidx.media3.exoplayer.video.VideoFrameMetadataListener
import java.util.concurrent.atomic.AtomicBoolean
import android.widget.ImageView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.runtime.produceState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.IntSize
import androidx.media3.common.ColorInfo
import com.programmersbox.anime.shared.videoplayer.upscaling.AndroidUpscalingSupport
import com.programmersbox.anime.shared.videoplayer.upscaling.RedrawableRenderersFactory
import com.programmersbox.anime.shared.videoplayer.upscaling.UpscalingModeHolder
import com.programmersbox.anime.shared.videoplayer.upscaling.UpscalingSwitch
import com.programmersbox.anime.shared.videoplayer.upscaling.needsPipeline
import com.programmersbox.anime.shared.videoplayer.upscaling.upscalingSwitch
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.TrackSelectionParameters
import com.programmersbox.anime.shared.videoplayer.upscaling.redrawIfPaused
import com.programmersbox.anime.shared.videoplayer.upscaling.Upscaling
import com.programmersbox.anime.shared.videoplayer.upscaling.UpscalingButton
import com.programmersbox.anime.shared.videoplayer.upscaling.UpscalingSetting
import com.programmersbox.anime.shared.videoplayer.upscaling.UpscalingSupport
import com.programmersbox.anime.shared.videoplayer.upscaling.WipeDirection
import com.programmersbox.anime.shared.videoplayer.upscaling.drawWipeLine
import com.programmersbox.anime.shared.videoplayer.upscaling.WipeSplit
import com.programmersbox.anime.shared.videoplayer.upscaling.effective
import com.programmersbox.anime.shared.videoplayer.upscaling.rememberUpscalingWipe
import com.programmersbox.anime.shared.videoplayer.upscaling.snapshotVideo
import com.programmersbox.anime.shared.videoplayer.upscaling.upscalingEffects
import com.programmersbox.anime.shared.videoplayer.upscaling.wipeSplit
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlin.math.roundToInt

// `Context.ignoreSsl` (com.programmersbox.animeworld.ignoreSsl in the animeworld app module) can't be
// imported here: :animeworld:shared's androidMain does not (and must not) depend on the animeworld
// app module -- dependencies only flow the other direction (app -> shared). This is a local,
// self-contained copy backed by the same "ignore_ssl" otakuDataStore key, so it reads/writes the
// same underlying preference as the app module's copy.
private val IGNORE_SSL = booleanPreferencesKey("ignore_ssl")
private val Context.ignoreSsl get() = otakuDataStore.data.map { it[IGNORE_SSL] ?: true }

@Composable
actual fun VideoPlayerUi(videoScreen: VideoScreen) {
    SeedColorTheme(videoScreen.seedColor) { VideoPlayerContent(videoScreen) }
}

@SuppressLint("UnusedMaterial3ScaffoldPaddingParameter")
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
private fun VideoPlayerContent(videoScreen: VideoScreen) {
    val context = LocalContext.current
    val genericInfo = koinInject<GenericInfo>()
    val storageHolder = koinInject<StorageHolder>()
    val subtitleSettings = koinInject<SubtitleSettingsRepository>()
    // Application context: the ViewModel outlives the Activity across the forced rotation.
    val downloadReadMarker = koinInject<DownloadReadMarker>()
    val viewModel: VideoViewModel = viewModel { VideoViewModel(videoScreen, context.applicationContext, storageHolder, subtitleSettings, downloadReadMarker) }
    val activity = LocalActivity.current
    val navController = LocalNavActions.current

    // The loading overlay stays up until the player has drawn a frame where it will stay: in landscape, or wherever
    // the landscape request is ignored (multi-window, large screens). See shouldFinishHandoff.
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    val smallestWidthDp = configuration.smallestScreenWidthDp
    LaunchedEffect(isLandscape, smallestWidthDp) {
        if (shouldFinishHandoff(isLandscape, activity?.isInMultiWindowMode == true, smallestWidthDp)) {
            // Each frame callback runs only after the previous frame was drawn.
            withFrameNanos { }
            withFrameNanos { }
            (genericInfo as? GenericSharedAnime)?.episodeLoader?.finishHandoff()
        }
    }

    val audioManager = remember { context.audioManager }
    val originalAudioLevel = rememberSaveable { audioManager.getStreamVolume(AudioManager.STREAM_MUSIC) }

    HideSystemBarsWhileOnScreen()
    HideNavBarWhileOnScreen()
    RecordTimeSpentDoing()

    LifecycleEventEffect(Lifecycle.Event.ON_CREATE) {
        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
    }

    LifecycleEventEffect(Lifecycle.Event.ON_START) {
        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
    }

    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        if (activity?.isChangingConfigurations != true) {
            // Home or screen off: nothing is on screen to control playback, so don't keep playing.
            viewModel.exoPlayer?.pause()
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, originalAudioLevel, 0)
            activity?.let(::resetWindowBrightness)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            if (activity?.isChangingConfigurations != true) {
                activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, originalAudioLevel, 0)
                activity?.let(::resetWindowBrightness)
            }
        }
    }

    // The bars stay up while the picture-size or upscaling popover is open and hide while pinching.
    var pictureSizeOpen by remember { mutableStateOf(false) }
    var upscalingOpen by remember { mutableStateOf(false) }
    var upscalingSettingsOpen by remember { mutableStateOf(false) }
    val overlayVisibility = (viewModel.visibility == VideoPlayerVisibility.Visible || !viewModel.isPlaying || viewModel.subtitleSheetOpen || pictureSizeOpen ||
        upscalingOpen || upscalingSettingsOpen) &&
        !viewModel.pictureZoom.pinching

    // Pausing marks the controls visible, so resuming keeps them up for the full delay instead of
    // hiding them at once or not, depending on taps made while paused.
    LaunchedEffect(viewModel.isPlaying) {
        if (!viewModel.isPlaying) viewModel.visibility = VideoPlayerVisibility.Visible
    }
    var seeking by remember { mutableStateOf(false) }
    // Bumped by every control press, restarting the hide delay.
    var controlPresses by remember { mutableIntStateOf(0) }
    LaunchedEffect(viewModel.visibility, viewModel.isPlaying, seeking, controlPresses) {
        if (viewModel.visibility == VideoPlayerVisibility.Visible && viewModel.isPlaying && !seeking) {
            delay(2500)
            viewModel.visibility = VideoPlayerVisibility.Gone
        }
    }
    fun pressed(action: () -> Unit): () -> Unit = {
        controlPresses++
        action()
    }

    viewModel.exoPlayer?.let { ExoPlayerAttributes(exoPlayer = it, viewModel = viewModel, pollPosition = overlayVisibility) }

    // Null until DataStore emits; the player waits for it since the PlayerView's surface type is fixed when it's created.
    val useBlur by remember { videoPlayerBlur.asFlow() }.collectAsStateWithLifecycle(null)
    // Null until DataStore emits; the media source is built once, so it waits for this too.
    val ignoreSslEnabled by remember { context.ignoreSsl }.collectAsStateWithLifecycle(null)
    // Null until known; the player waits for both, since its first effects are set before prepare().
    val upscalingSupport by produceState<UpscalingSupport?>(null) { value = AndroidUpscalingSupport.get(context) }
    val savedUpscaling by remember { videoPlayerUpscaling.asFlow() }.collectAsStateWithLifecycle(null)
    val upscalingScope = rememberCoroutineScope()
    val blur = rememberPlayerBlur(useBlur == true)
    val playerStyle by videoPlayerStyle.asState()
    val analytics = koinInject<Analytics>()
    val playerOpenedAt = remember { TimeSource.Monotonic.markNow() }
    var playbackLogged by rememberSaveable { mutableStateOf(false) }
    val crashReporter = koinInject<CrashReporter>()
    LaunchedEffect(playerStyle) {
        crashReporter.setKey("player_style", playerStyle.name.lowercase())
        analytics.setUserProperty("player_style", playerStyle.name.lowercase())
    }

    val castController = koinInject<CastController>()
    val notifier = koinInject<InAppNotifier>()
    val castScope = rememberCoroutineScope()
    var castPickerOpen by remember { mutableStateOf(false) }
    var castInFlight by remember { mutableStateOf(false) }
    val startCast = {
        if (!castInFlight) {
            castInFlight = true
            val progress = notifier.progress("Casting…")
            val request = viewModel.castRequest()
            viewModel.exoPlayer?.pause()
            castScope.launch {
                var resolved = false
                try {
                    val result = castController.cast(request)
                    if (result == CastResult.Started) {
                        progress.dismiss()
                        resolved = true
                        navController.popBackStack()
                        navController.navigate(CastRemoteRoute)
                    } else {
                        val message = result.errorMessage()
                        if (message != null) progress.error("Couldn't cast", message) else progress.dismiss()
                        resolved = true
                    }
                } finally {
                    if (!resolved) progress.dismiss()
                    castInFlight = false
                }
            }
        }
    }
    if (castPickerOpen) {
        CastDevicePickerSheet(
            onDismiss = { castPickerOpen = false },
            onConnected = {
                castPickerOpen = false
                startCast()
            },
        )
    }

    Box(Modifier.testTag(ProfileTags.Reader)) {
        Box {
            val useTextureView = useBlur
            val ignoreSsl = ignoreSslEnabled
            val support = upscalingSupport
            val upscaling = savedUpscaling
            // The subtitle style picks the default track the media source is built with.
            if (useTextureView != null && ignoreSsl != null && viewModel.initialSubtitleStyle != null && support != null && upscaling != null) {
                VideoPlayer(
                    source = remember {
                        if (viewModel.downloadOrStream) {
                            //download
                            context.getMediaSource(
                                viewModel.showPath.toUri(),
                                false,
                                DefaultBandwidthMeter.Builder(context).build(),
                                emptyMap(),
                                viewModel.subtitles,
                                null,
                                viewModel.defaultSubtitle,
                            )
                        } else {
                            //stream
                            if (ignoreSsl) {
                                val sslContext: SSLContext = SSLContext.getInstance("TLS")
                                sslContext.init(null, arrayOf(SSLTrustManager()), SecureRandom())
                                sslContext.createSSLEngine()
                                HttpsURLConnection.setDefaultHostnameVerifier { _: String, _: SSLSession -> true }
                                HttpsURLConnection.setDefaultSSLSocketFactory(sslContext.socketFactory)
                            }

                            context.getMediaSource(
                                viewModel.showPath.toUri(),
                                false,
                                DefaultBandwidthMeter.Builder(context).build(),
                                viewModel.requestHeaders,
                                viewModel.subtitles,
                                viewModel.mimeType,
                                viewModel.defaultSubtitle
                            )
                        }
                    },
                    viewModel = viewModel,
                    useTextureView = useTextureView,
                    upscalingSupport = support,
                    initialUpscaling = upscaling.effective(support),
                    modifier = Modifier.playerBlurSource(blur, playerStyle)
                )
            }
            viewModel.exoPlayer?.let {
                BufferingOverlay(it, storageHolder.posterUrl) {
                    if (!playbackLogged) {
                        playbackLogged = true
                        analytics.log(
                            PlaybackStarted(
                                playerStyle = playerStyle.name.lowercase(),
                                casting = false,
                                ttff = Buckets.durationMs(playerOpenedAt.elapsedNow().inWholeMilliseconds),
                            )
                        )
                    }
                }
            }
            var draggingProgress: DraggingProgress? by remember { mutableStateOf(null) }
            val haptics = LocalHapticFeedback.current
            MediaControlGestures(
                modifier = Modifier
                    .fillMaxSize()
                    .pinchZoom(
                        enabled = viewModel.pictureZoom.known,
                        onGesture = { centroid, zoom, pan ->
                            if (viewModel.pictureZoom.pinch(centroid, zoom, pan)) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                        },
                        onEnd = viewModel.pictureZoom::endPinch,
                    ),
                visible = true,
                enabled = true,
                gesturesEnabled = true,
                quickSeekDirection = viewModel.quickSeekAction.direction,
                onQuickSeekDirectionChange = { viewModel.quickSeekAction = it },
                draggingProgress = draggingProgress,
                onDraggingProgressChange = { draggingProgress = it },
                viewModel = viewModel
            )
        }
        WithVideoInfo(viewModel) { videoInfo ->
            PlayerChrome(
                style = playerStyle,
                visible = overlayVisibility,
                state = PlayerChromeState(
                    title = viewModel.showName.orEmpty(),
                    positionMs = videoInfo.currentPosition,
                    durationMs = videoInfo.duration,
                    bufferedMs = videoInfo.buffered,
                    isPlaying = viewModel.isPlaying,
                    speed = viewModel.speed,
                ),
                actions = PlayerChromeActions(
                    onPlayPause = pressed(viewModel::playPause),
                    onRewind = pressed(viewModel::rewind),
                    onFastForward = pressed(viewModel::fastForward),
                    onSkip = pressed(viewModel::skipAhead),
                    onSeek = { viewModel.exoPlayer?.seekTo(it) },
                    onSpeed = pressed(viewModel::cycleSpeed),
                    onSeekingChange = { seeking = it },
                ),
                blur = blur,
                topActions = {
                    UpscalingButton(
                        mode = (savedUpscaling ?: Upscaling.Off).effective(upscalingSupport ?: UpscalingSupport.None),
                        support = upscalingSupport ?: UpscalingSupport.None,
                        isPhone = true,
                        onModeChange = { mode -> upscalingScope.launch { videoPlayerUpscaling.set(mode) } },
                        onOpenSettings = { upscalingSettingsOpen = true },
                        onOpenChange = { upscalingOpen = it },
                    )
                    // Never leave the bars stuck up if the button goes away while open.
                    DisposableEffect(Unit) { onDispose { upscalingOpen = false } }
                    PictureSizeButton(
                        size = viewModel.pictureZoom.size,
                        level = viewModel.pictureZoom.level,
                        presets = listOf(PicturePreset.Fit, PicturePreset.Fill, PicturePreset.Stretch),
                        remember = if (viewModel.pictureZoom.showUrl != null) viewModel.pictureZoom.rememberSize else null,
                        hint = "Pinch the video to zoom. Two fingers move it.",
                        onSizeChange = viewModel.pictureZoom::change,
                        onRememberChange = viewModel.pictureZoom::setRemember,
                        onOpenChange = { pictureSizeOpen = it },
                    )
                    // Never leave the bars stuck up if the button goes away while open.
                    DisposableEffect(Unit) { onDispose { pictureSizeOpen = false } }
                    CastButton(
                        onClick = {
                            // Already connected: send this episode straight to the TV (also the retry path after a failure).
                            if (castController.state.value.connection == CastConnection.Connected) startCast() else castPickerOpen = true
                        }
                    )
                    if (viewModel.textTracks.isNotEmpty()) {
                        IconButton(onClick = { viewModel.subtitleSheetOpen = true }) {
                            Icon(
                                if (viewModel.textTracks.any { it.selected }) Icons.Default.ClosedCaption else Icons.Default.ClosedCaptionOff,
                                contentDescription = "Subtitles"
                            )
                        }
                    }
                    BatteryIndicator(viewModel)
                },
            )
        }
        AnimatedVisibility(
            viewModel.subtitleSheetOpen,
            enter = fadeIn() + slideInHorizontally { it },
            exit = fadeOut() + slideOutHorizontally { it }
        ) {
            BackHandler { viewModel.subtitleSheetOpen = false }
            val subtitleStyle = viewModel.subtitleSettings.style
                .collectAsStateWithLifecycle(viewModel.initialSubtitleStyle)
                .value ?: return@AnimatedVisibility
            val sheetScope = rememberCoroutineScope()
            SubtitleQuickSheet(
                tracks = viewModel.textTracks.map { SubtitleTrackItem(it.label, it.selected) },
                onSelectTrack = { index -> viewModel.selectTextTrack(index?.let { viewModel.textTracks[it] }) },
                style = subtitleStyle,
                onStyleChange = { transform ->
                    sheetScope.launch {
                        viewModel.subtitleSettings.update(transform)
                    }
                },
                onOpenSettings = {
                    viewModel.subtitleSheetOpen = false
                    navController.navigate(SubtitleSettingsRoute)
                },
                onDismiss = { viewModel.subtitleSheetOpen = false },
            )
        }
        // Shown over the player instead of navigating: leaving this entry would close the player and lose the position.
        AnimatedVisibility(upscalingSettingsOpen, enter = fadeIn(), exit = fadeOut()) {
            BackHandler { upscalingSettingsOpen = false }
            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                // The scrim is a sibling behind the panel, so taps inside the panel never reach it.
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.5f))
                        .pointerInput(Unit) { detectTapGestures { upscalingSettingsOpen = false } }
                )
                Surface(
                    shape = MaterialTheme.shapes.extraLarge,
                    modifier = Modifier
                        .widthIn(max = 640.dp)
                        .fillMaxWidth(0.9f)
                        .fillMaxHeight(0.9f),
                ) {
                    // UpscalingSetting pads itself like a settings row.
                    Column(Modifier.verticalScroll(rememberScrollState()).padding(top = 16.dp, bottom = 4.dp)) {
                        Text("Upscaling", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 16.dp))
                        UpscalingSetting(upscalingSupport, isPhone = true)
                    }
                }
            }
        }
    }
}

/** Poster + percent while the player buffers; the poster stays until the first frame renders. */
@Composable
private fun BufferingOverlay(exoPlayer: ExoPlayer, posterUrl: String?, onFirstFrame: () -> Unit = {}) {
    var buffering by remember(exoPlayer) { mutableStateOf(exoPlayer.playbackState == Player.STATE_BUFFERING) }
    // Not keyed on the player: after an upscaling rebuild only the rebuffer shows, not the poster again.
    var firstFrame by remember { mutableStateOf(false) }
    var percent by remember(exoPlayer) { mutableStateOf(0) }

    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                buffering = playbackState == Player.STATE_BUFFERING
            }

            override fun onRenderedFirstFrame() {
                if (!firstFrame) onFirstFrame()
                firstFrame = true
            }
        }
        exoPlayer.addListener(listener)
        onDispose { exoPlayer.removeListener(listener) }
    }

    LaunchedEffect(exoPlayer, buffering) {
        while (buffering) {
            // The default LoadControl starts playback at 2.5 s buffered and rebuffers to 5 s.
            val targetMs = if (firstFrame) 5_000L else 2_500L
            percent = bufferPercent(exoPlayer.bufferedPosition, exoPlayer.currentPosition, targetMs)
            delay(250)
        }
    }

    PlayerBufferingOverlay(
        visible = buffering || !firstFrame,
        percent = percent,
        posterUrl = posterUrl,
        showPoster = !firstFrame,
    )
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
fun VideoPlayer(
    viewModel: VideoViewModel,
    source: MediaSource,
    useTextureView: Boolean,
    upscalingSupport: UpscalingSupport,
    initialUpscaling: Upscaling,
    modifier: Modifier = Modifier,
) {
    val navController = LocalNavActions.current
    val context = LocalContext.current
    val activity = LocalActivity.current
    val notifier = koinInject<InAppNotifier>()
    val errorAnalytics = koinInject<Analytics>()
    val errorStorage = koinInject<StorageHolder>()
    val windowSize = LocalWindowInfo.current.containerSize
    val upscalingApplier = remember { UpscalingApplier() }
    // This screen's listeners on the current player, dropped before a rebuild releases it: a release
    // that times out reports an error, which would show "Playback failed" and close the player.
    val playerListeners = remember { mutableListOf<Player.Listener>() }

    /**
     * Builds the player and makes it the ViewModel's. It gets the effects pipeline only when [mode]
     * needs it, so a player started with upscaling Off plays the normal way and costs nothing.
     */
    fun newPlayer(mode: Upscaling, startPositionMs: Long, playWhenReady: Boolean, carryOver: PlayerCarryOver?): ExoPlayer {
        val pipeline = needsPipeline(mode, upscalingSupport, hdr = false)
        val setEffects: ((ExoPlayer) -> Unit)? = if (pipeline) {
            { upscalingApplier.apply(it, mode, windowSize, hdr = false, redrawIfPaused = false) }
        } else {
            null
        }
        return buildExoPlayer(context, viewModel, source, startPositionMs, playWhenReady, carryOver, setEffects).also {
            viewModel.exoPlayer = it
            viewModel.exoPlayerHasUpscalingPipeline = pipeline
        }
    }

    /** Swaps a player without the pipeline for one with it, at the same spot: Media3 can't add effects mid-playback. */
    fun rebuildWithPipeline(old: ExoPlayer, mode: Upscaling) {
        val position = old.currentPosition
        val playWhenReady = old.playWhenReady
        val carryOver = PlayerCarryOver(old.trackSelectionParameters, old.playbackParameters)
        playerListeners.forEach(old::removeListener)
        // Released first, so the old decoder is freed before the new one starts.
        old.release()
        newPlayer(mode, position, playWhenReady, carryOver)
    }

    // Kept in the ViewModel across the forced rotation, so the stream is only prepared once; a rebuild replaces it.
    val exoPlayer = viewModel.exoPlayer ?: remember {
        newPlayer(initialUpscaling, context.loadPosition(viewModel), playWhenReady = true, carryOver = null)
    }

    var hdrVideo by remember(exoPlayer) { mutableStateOf(exoPlayer.currentTracks.hasHdrVideo()) }
    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                super.onPlayerError(error)
                // The episode's source (incognito-safe) and the ExoPlayer error code, never the message
                runCatching {
                    errorAnalytics.log(PlaybackError(errorStorage.sourceName?.let(::koinSourceName) ?: "unknown", error.errorCodeName))
                }
                notifier.error("Playback failed", error.message)
                navController.popBackStack()
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                // Leave the player when the episode ends instead of replaying it.
                if (playbackState == Player.STATE_ENDED) navController.popBackStack()
            }

            override fun onTracksChanged(tracks: Tracks) {
                viewModel.updateTextTracks(tracks)
                hdrVideo = tracks.hasHdrVideo()
            }

            override fun onVideoSizeChanged(videoSize: VideoSize) {
                viewModel.pictureZoom.video = videoSize.toPixels()
            }
        }
        viewModel.pictureZoom.video = exoPlayer.videoSize.toPixels()
        exoPlayer.addListener(listener)
        playerListeners += listener
        onDispose {
            playerListeners -= listener
            exoPlayer.removeListener(listener)
        }
    }

    var styledSubtitleView by remember { mutableStateOf<SubtitleView?>(null) }
    LaunchedEffect(styledSubtitleView) {
        val view = styledSubtitleView ?: return@LaunchedEffect
        viewModel.subtitleSettings.style.collect { view.apply(it.toCaptionSpec()) }
    }
    // PlayerView feeds its own SubtitleView raw cues; ours gets them with bottom lines unset so the raise setting applies.
    DisposableEffect(styledSubtitleView, exoPlayer) {
        val view = styledSubtitleView ?: return@DisposableEffect onDispose {}
        val cueListener = object : Player.Listener {
            override fun onCues(cueGroup: CueGroup) {
                view.setCues(cueGroup.cues.map { it.raisable() })
            }
        }
        view.setCues(exoPlayer.currentCues.cues.map { it.raisable() })
        exoPlayer.addListener(cueListener)
        playerListeners += cueListener
        onDispose {
            playerListeners -= cueListener
            exoPlayer.removeListener(cueListener)
        }
    }

    val upscalingWipe = rememberUpscalingWipe(initialUpscaling)
    val upscalingOverlay = remember { UpscalingOverlay() }
    // A new window size or HDR state reapplies the effects with no wipe; so does the first value
    // (the stored setting). Only a later pick snapshots the frame and wipes to the new mode.
    // A player started Off has no pipeline: turning upscaling on rebuilds it (a brief rebuffer, no wipe).
    LaunchedEffect(exoPlayer, upscalingSupport, windowSize, hdrVideo) {
        if (upscalingSupport == UpscalingSupport.None) return@LaunchedEffect
        val hasPipeline = viewModel.exoPlayerHasUpscalingPipeline
        var loaded = false
        videoPlayerUpscaling.asFlow()
            .map { it.effective(upscalingSupport) }
            .distinctUntilChanged()
            // A pick mid-wipe cancels the running wipe, which ends it at once.
            .collectLatest { mode ->
                // After a rebuild this effect still holds the released player until it restarts on the new one.
                if (viewModel.exoPlayer !== exoPlayer) return@collectLatest
                val first = !loaded
                loaded = true
                when (upscalingSwitch(hasPipeline, mode, upscalingSupport, hdrVideo)) {
                    UpscalingSwitch.Snap -> {
                        upscalingWipe.snapTo(mode)
                        return@collectLatest
                    }
                    UpscalingSwitch.Rebuild -> {
                        upscalingWipe.snapTo(mode)
                        // The new player restarts this effect (it is keyed on the player), which then applies live.
                        rebuildWithPipeline(exoPlayer, mode)
                        return@collectLatest
                    }
                    UpscalingSwitch.Live -> Unit
                }
                if (first) {
                    upscalingApplier.apply(exoPlayer, mode, windowSize, hdrVideo)
                    upscalingWipe.snapTo(mode)
                    return@collectLatest
                }
                // HDR video gets no effects, so there is nothing to wipe between.
                val frame = if (hdrVideo) null else upscalingOverlay.surface?.let { snapshotVideo(it) }
                if (frame == null) {
                    upscalingApplier.apply(exoPlayer, mode, windowSize, hdrVideo)
                    upscalingWipe.snapTo(mode)
                    return@collectLatest
                }
                // Cover the surface before the new effects can draw a frame on it.
                upscalingOverlay.show(frame)
                try {
                    upscalingApplier.apply(exoPlayer, mode, windowSize, hdrVideo, redrawIfPaused = false)
                    // Paused, no new frame would ever come: redraw the last one through the chain, now in the
                    // new mode. The redraw is asked for only once the frame listener is set, so its frame
                    // can't slip past.
                    upscalingWipe.switchTo(mode) { exoPlayer.awaitNextVideoFrame(onListening = exoPlayer::redrawIfPaused) }
                } finally {
                    upscalingOverlay.hide()
                }
            }
    }
    // The snapshot keeps the old side of the divider.
    LaunchedEffect(upscalingWipe) {
        snapshotFlow { wipeSplit(upscalingWipe.progress, upscalingWipe.direction) }
            .collect { upscalingOverlay.clipToOldSide(it, upscalingWipe.direction) }
    }

    Box(modifier.onSizeChanged { viewModel.pictureZoom.container = it.toSize() }) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            onRelease = { it.player = null },
            // Reads the zoom state, so it reruns whenever the size, pan, video or view size changes.
            update = { view ->
                // Set here, not in the factory, so a rebuilt player is attached too.
                view.player = viewModel.exoPlayer
                val values = viewModel.pictureZoom.surfaceValues()
                view.videoSurfaceView?.let { applySurfaceTransform(it, values) }
                // The snapshot sits on the surface, so it follows pinch zoom too.
                upscalingOverlay.snapshot?.let { applySurfaceTransform(it, values) }
            },
            factory = {
                val playerView = if (useTextureView) {
                    LayoutInflater.from(context).inflate(R.layout.video_player_view, null) as PlayerView
                } else {
                    PlayerView(context)
                }
                playerView.apply {
                    hideController()
                    useController = false
                    setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER)

                    // FIT keeps the whole frame visible. ZOOM filled the screen by cropping, which kicked in
                    // once the video size was known and looked like the player zooming in after a moment.
                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                    keepScreenOn = true

                    layoutParams = FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)

                    // The stock layout puts the SubtitleView inside the content frame, which a cropping resize
                    // mode grows past the screen edges, so bottom-anchored cues land off-screen. Pin our own
                    // SubtitleView to the view bounds instead and hide the stock one, which PlayerView keeps
                    // feeding raw cues.
                    val overlay = overlayFrameLayout
                    if (overlay != null) {
                        this.subtitleView?.visibility = View.GONE
                        val subtitles = SubtitleView(context)
                        overlay.addView(
                            subtitles,
                            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
                        )
                        styledSubtitleView = subtitles
                    }
                    // Zooming scales the surface past the Fit-sized content frame. A parent's clipChildren clips each
                    // child to its own bounds, so both the content frame and this view must allow overflow; the
                    // AndroidView holder still clips the player to its own bounds.
                    (videoSurfaceView?.parent as? ViewGroup)?.clipChildren = false
                    clipChildren = false

                    // The upscaling wipe's snapshot goes right above the surface, inside the same content frame.
                    val surface = videoSurfaceView
                    val surfaceParent = surface?.parent as? ViewGroup
                    if (surface != null && surfaceParent != null) {
                        val snapshot = ImageView(context).apply {
                            scaleType = ImageView.ScaleType.FIT_XY
                            visibility = View.GONE
                        }
                        surfaceParent.addView(
                            snapshot,
                            surfaceParent.indexOfChild(surface) + 1,
                            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
                        )
                        upscalingOverlay.attach(this, surface, snapshot)
                    }
                }
            }
        )
        Canvas(Modifier.matchParentSize()) {
            if (upscalingWipe.previous == null) return@Canvas
            val split = wipeSplit(upscalingWipe.progress, upscalingWipe.direction)
            val x = upscalingOverlay.lineX(split.lineX) ?: return@Canvas
            drawWipeLine(x)
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            // The current player, which a rebuild may have swapped since this effect started.
            val player = viewModel.exoPlayer ?: return@onDispose
            viewModel.onPlaybackProgress(player.currentPosition, player.duration)
            // A finished episode resumes from the start next time, not at its end.
            val ended = player.playbackState == Player.STATE_ENDED
            context.savePosition(viewModel, if (ended) 0L else player.currentPosition)
            // A rotation keeps the player in the ViewModel for the recreated screen; it releases it if never reused.
            if (activity?.isChangingConfigurations != true) {
                player.release()
                viewModel.exoPlayer = null
            }
        }
    }
}

/** What a rebuilt player keeps from the one it replaces: track picks (subtitles, audio) and speed. */
private class PlayerCarryOver(val tracks: TrackSelectionParameters, val speed: PlaybackParameters)

/**
 * Builds and prepares the player for [source] at [startPositionMs]. [setEffects] runs before
 * prepare(), the only time Media3 gives a player an effects pipeline, and also brings in the
 * redrawable renderers so a paused frame shows later changes. Null builds the stock player.
 * Without [carryOver] the episode's subtitle defaults apply.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
private fun buildExoPlayer(
    context: Context,
    viewModel: VideoViewModel,
    source: MediaSource,
    startPositionMs: Long,
    playWhenReady: Boolean,
    carryOver: PlayerCarryOver?,
    setEffects: ((ExoPlayer) -> Unit)?,
): ExoPlayer = ExoPlayer.Builder(context)
    .apply { if (setEffects != null) setRenderersFactory(RedrawableRenderersFactory(context)) }
    .setHandleAudioBecomingNoisy(true)
    .setAudioAttributes(
        AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .build(),
        /* handleAudioFocus = */ true
    )
    .build()
    .apply {
        setEffects?.invoke(this)
        setMediaSource(source)
        prepare()
        seekTo(startPositionMs)
        this.playWhenReady = playWhenReady
        videoScalingMode = C.VIDEO_SCALING_MODE_SCALE_TO_FIT_WITH_CROPPING
        if (carryOver != null) {
            trackSelectionParameters = carryOver.tracks
            playbackParameters = carryOver.speed
            return@apply
        }
        viewModel.defaultSubtitle?.let { viewModel.subtitles[it].lang }?.let { lang ->
            trackSelectionParameters = trackSelectionParameters.buildUpon()
                .setPreferredTextLanguage(lang)
                .build()
        }
        if (viewModel.initialSubtitleStyle?.autoEnable == false) {
            trackSelectionParameters = trackSelectionParameters.buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                .build()
        }
    }

/**
 * Sets the player's upscaling. The effect list (one chain for the screen size) is installed once
 * per player, screen size and HDR state; a mode change only flips the chain's mode, so the list
 * stays the same and a paused frame can be redrawn. HDR video gets no effects at all: the chain
 * works in 8-bit RGBA and would clip it.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
private class UpscalingApplier {
    private val mode = UpscalingModeHolder(Upscaling.Off)
    private var installed: Triple<ExoPlayer, IntSize, Boolean>? = null

    /**
     * [redrawIfPaused] shows a mode flip on a paused player's frame; false when the caller redraws
     * itself. A newly installed list is not redrawn: it cleared the frame cache a redraw replays.
     */
    fun apply(player: ExoPlayer, mode: Upscaling, screen: IntSize, hdr: Boolean, redrawIfPaused: Boolean = true) {
        val flipped = this.mode.mode != mode
        this.mode.mode = mode
        val key = Triple(player, screen, hdr)
        if (key != installed) {
            installed = key
            player.setVideoEffects(if (hdr) emptyList() else upscalingEffects(this.mode, screen.width, screen.height))
            return
        }
        if (flipped && !hdr && redrawIfPaused) player.redrawIfPaused()
    }
}

/** The views the upscaling wipe uses: the video surface and the snapshot shown right above it while wiping. */
private class UpscalingOverlay {
    private var playerView: View? = null
    var surface: View? = null
        private set
    var snapshot: ImageView? = null
        private set

    fun attach(playerView: View, surface: View, snapshot: ImageView) {
        this.playerView = playerView
        this.surface = surface
        this.snapshot = snapshot
    }

    fun show(frame: Bitmap) {
        snapshot?.apply {
            setImageBitmap(frame)
            clipBounds = Rect(0, 0, width, height)
            visibility = View.VISIBLE
        }
    }

    fun hide() {
        snapshot?.apply {
            val frame = (drawable as? BitmapDrawable)?.bitmap
            visibility = View.GONE
            setImageDrawable(null)
            // A view-sized ARGB frame is several MB; free it now rather than waiting for GC.
            frame?.recycle()
        }
    }

    /** Clips the snapshot, in its own width, to the side the new mode hasn't reached yet. */
    fun clipToOldSide(split: WipeSplit, direction: WipeDirection) {
        val view = snapshot ?: return
        val (start, end) = if (direction == WipeDirection.Forward) split.newEnd to 1f else 0f to split.newStart
        view.clipBounds = Rect((start * view.width).roundToInt(), 0, (end * view.width).roundToInt(), view.height)
    }

    /** Where [fraction] of the (zoomed) surface's width is, in the player view's pixels; null before attach. */
    fun lineX(fraction: Float): Float? {
        val player = playerView ?: return null
        val surface = surface ?: return null
        // getLocationInWindow includes the surface's scale and translation.
        val surfaceLocation = IntArray(2).also(surface::getLocationInWindow)
        val playerLocation = IntArray(2).also(player::getLocationInWindow)
        return surfaceLocation[0] - playerLocation[0] + fraction * surface.width * surface.scaleX
    }
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
private fun Tracks.hasHdrVideo(): Boolean = groups.any { group ->
    group.type == C.TRACK_TYPE_VIDEO &&
        (0 until group.length).any { group.isTrackSelected(it) && ColorInfo.isTransferHdr(group.getTrackFormat(it).colorInfo) }
}

/**
 * Suspends until the next video frame is about to be rendered. onRenderedFirstFrame is not used:
 * a mid-playback setVideoEffects doesn't reset the first-frame state, so it wouldn't fire. The
 * metadata listener is called on the playback thread for every frame, so this is a one-shot that
 * hops to the main thread and clears itself. Nothing else sets a metadata listener on this player.
 * [onListening] runs right after the listener is set; player calls reach the playback thread in
 * order, so a frame it causes (e.g. a redraw) is seen.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
private suspend fun ExoPlayer.awaitNextVideoFrame(onListening: () -> Unit = {}) = suspendCancellableCoroutine { continuation ->
    val main = Handler(Looper.getMainLooper())
    val fired = AtomicBoolean(false)
    val listener = object : VideoFrameMetadataListener {
        override fun onVideoFrameAboutToBeRendered(presentationTimeUs: Long, releaseTimeNs: Long, format: Format, mediaFormat: MediaFormat?) {
            if (!fired.compareAndSet(false, true)) return
            val self = this
            main.post {
                clearVideoFrameMetadataListener(self)
                if (continuation.isActive) continuation.resume(Unit)
            }
        }
    }
    setVideoFrameMetadataListener(listener)
    onListening()
    continuation.invokeOnCancellation { main.post { clearVideoFrameMetadataListener(listener) } }
}


@Composable
private fun BatteryIndicator(viewModel: VideoViewModel) {
    Row(
        modifier = Modifier.padding(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            viewModel.batteryIcon.composeIcon,
            contentDescription = null,
            tint = animateColorAsState(
                if (viewModel.batteryColor == Color.White) MaterialTheme.colorScheme.onSurface
                else viewModel.batteryColor, label = ""
            ).value
        )
        Text(
            "${viewModel.batteryPercent.toInt()}%",
            style = MaterialTheme.typography.bodyLarge
        )
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun MediaControlGestures(
    visible: Boolean,
    enabled: Boolean,
    gesturesEnabled: Boolean,
    quickSeekDirection: QuickSeekDirection,
    onQuickSeekDirectionChange: (QuickSeekAction) -> Unit,
    draggingProgress: DraggingProgress?,
    onDraggingProgressChange: (DraggingProgress?) -> Unit,
    viewModel: VideoViewModel,
    modifier: Modifier = Modifier,
) {
    if (enabled && visible && gesturesEnabled) {
        Box(
            modifier = modifier
                .draggingProgressOverlay(draggingProgress)
                .quickSeekAnimation(quickSeekDirection) { onQuickSeekDirectionChange(QuickSeekAction.none()) }
        ) {
            val scope = rememberCoroutineScope()

            var job: Job? = remember { null }
            var showVolume by remember { mutableStateOf(false) }
            var volumeLevel by remember { mutableIntStateOf(0) }

            var showBrightness by remember { mutableStateOf(false) }
            var brightnessLevel by remember { mutableIntStateOf(0) }

            GestureBox(
                doubleTap = viewModel::playPause,
                draggingProgress = onDraggingProgressChange,
                // Paused, the controls always show, so a tap there would only flip hidden state.
                onTap = { if (viewModel.isPlaying) viewModel.visibility = !viewModel.visibility },
                onHorizontalDragStart = { viewModel.exoPlayer?.pause() },
                onHorizontalDragEnd = { viewModel.exoPlayer?.play() },
                onVerticalDragStart = {},
                onVerticalDragEnd = {
                    job?.cancel()
                    job = scope.launch {
                        delay(1000)
                        showVolume = false
                        showBrightness = false
                    }
                },
                onVerticalDragLeft = { brightness ->
                    brightnessLevel = brightness.coerceIn(0, 100)
                    showBrightness = true
                },
                onVerticalDragRight = { volume ->
                    volumeLevel = volume.coerceIn(0, 100)
                    showVolume = true
                },
                onSeek = {
                    viewModel.exoPlayer?.seekTo(it)
                    viewModel.videoInfo = VideoInfo(
                        viewModel.exoPlayer?.currentPosition ?: 0,
                        viewModel.exoPlayer?.duration ?: 0,
                        viewModel.exoPlayer?.bufferedPosition ?: 0
                    )
                },
                viewModel = viewModel
            )

            AnimatedVisibility(
                visible = showBrightness,
                enter = fadeIn() + expandIn(expandFrom = Alignment.CenterStart),
                exit = shrinkOut(shrinkTowards = Alignment.CenterStart) + fadeOut(),
                modifier = Modifier
                    .padding(10.dp)
                    .align(Alignment.CenterStart)
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "$brightnessLevel%",
                        color = MaterialTheme.colorScheme.primary
                    )
                    AirBar(
                        progress = brightnessLevel.toFloat(),
                        valueChanged = {},
                        backgroundColor = Color.Black.copy(alpha = .4f),
                        fillColor = Color.White,
                        modifier = Modifier.size(80.dp, 175.dp),
                        icon = { Icon(Icons.Default.BrightnessHigh, null, tint = MaterialTheme.colorScheme.primary) },
                    )
                }
            }

            AnimatedVisibility(
                visible = showVolume,
                enter = fadeIn() + expandIn(expandFrom = Alignment.CenterEnd),
                exit = shrinkOut(shrinkTowards = Alignment.CenterEnd) + fadeOut(),
                modifier = Modifier
                    .padding(10.dp)
                    .align(Alignment.CenterEnd)
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "$volumeLevel%",
                        color = MaterialTheme.colorScheme.primary
                    )
                    AirBar(
                        progress = volumeLevel.toFloat(),
                        valueChanged = {},
                        backgroundColor = Color.Black.copy(alpha = .4f),
                        fillColor = Color.White,
                        modifier = Modifier.size(80.dp, 175.dp),
                        icon = { Icon(Icons.AutoMirrored.Filled.VolumeUp, null, tint = MaterialTheme.colorScheme.primary) },
                    )
                }
            }
        }
    }
}

@Composable
fun GestureBox(
    doubleTap: () -> Unit,
    draggingProgress: (DraggingProgress?) -> Unit,
    onTap: () -> Unit,
    onHorizontalDragStart: (Offset) -> Unit,
    onHorizontalDragEnd: () -> Unit,
    onVerticalDragStart: (Offset) -> Unit,
    onVerticalDragEnd: () -> Unit,
    onVerticalDragLeft: (Int) -> Unit,
    onVerticalDragRight: (Int) -> Unit,
    onSeek: (Long) -> Unit,
    viewModel: VideoViewModel,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val activity = LocalActivity.current

    val audioManager = remember { context.audioManager }

    val coroutineScope = rememberCoroutineScope()

    Box(
        modifier = Modifier
        .fillMaxSize()
        .pointerInput(Unit) {
            var wasPlaying = true
            var totalOffset = Offset.Zero
            var diffTime = -1f

            var duration: Long = 0
            var currentPosition: Long = 0

            var mDownX = -1f
            var mDownY = -1f

            // Values captured when a vertical drag starts; each drag event applies its total offset to these.
            var mGestureDownBrightness = 0f
            var mGestureDownVolume = 0

            // When this job completes, it seeks to desired position.
            // It gets cancelled if delay does not complete
            var seekJob: Job? = null

            fun resetState() {
                totalOffset = Offset.Zero
                //controller.setDraggingProgress(null)
                draggingProgress(null)
            }

            detectMediaPlayerGesture(
                onDoubleTap = { doubleTapPosition ->
                    when {
                        /*doubleTapPosition.x < size.width * 0.4f -> {
                            //controller.quickSeekRewind()
                            doubleTapStart()
                        }
                        doubleTapPosition.x > size.width * 0.6f -> {
                            //controller.quickSeekForward()
                            doubleTapEnd()
                        }*/
                        else -> doubleTap()
                    }
                },
                onTap = { onTap() },
                onVerticalDrag = { dragAmount: Float, offset ->
                    seekJob?.cancel()

                    // Dragging the full height of the player covers the whole range.
                    val fraction = -(offset.position.y - mDownY) / size.height

                    when {
                        //brightness == start
                        mDownX < size.width * 0.3f -> {
                            val brightnessValue = (mGestureDownBrightness + fraction * 255f).coerceIn(0f, 255f)
                            activity?.let { setWindowBrightness(it, brightnessValue) }
                            seekJob = coroutineScope.launch {
                                onVerticalDragLeft((brightnessValue * 100f / 255f).roundToInt())
                            }
                        }
                        //volume == end
                        mDownX > size.width * 0.7f -> {
                            val maxVolume = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                            val volume = (mGestureDownVolume + fraction * maxVolume).roundToInt().coerceIn(0, maxVolume)
                            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, volume, 0)

                            seekJob = coroutineScope.launch {
                                onVerticalDragRight(volume * 100 / maxVolume)
                            }
                        }
                    }
                },
                onVerticalDragEnd = {
                    onVerticalDragEnd()
                    resetState()
                },
                onVerticalDragStart = {
                    onVerticalDragStart(it)
                    mDownY = it.y
                    mDownX = it.x
                    // Start from the window override once a drag has set one, else from the system level.
                    mGestureDownBrightness = activity?.window?.attributes?.screenBrightness
                        ?.takeIf { b -> b >= 0f }
                        ?.let { b -> b * 255f }
                        ?: getScreenBrightness(context).toFloat()
                    mGestureDownVolume = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                    resetState()
                },
                onDragStart = { offset ->
                    wasPlaying = viewModel.exoPlayer?.isPlaying == true
                    onHorizontalDragStart(offset)

                    // Read from the player: videoInfo isn't polled while the controls are hidden.
                    currentPosition = viewModel.exoPlayer?.currentPosition ?: 0
                    duration = viewModel.exoPlayer?.duration ?: 0

                    resetState()
                },
                onDragEnd = {
                    if (wasPlaying) onHorizontalDragEnd()
                    resetState()
                },
                onDrag = { dragAmount: Float ->
                    seekJob?.cancel()

                    totalOffset += Offset(x = dragAmount, y = 0f)

                    val diff = totalOffset.x

                    diffTime = if (duration <= 60_000) {
                        duration.toFloat() * diff / size.width.toFloat()
                    } else {
                        60_000.toFloat() * diff / size.width.toFloat()
                    }

                    var finalTime = currentPosition + diffTime
                    if (finalTime < 0) {
                        finalTime = 0f
                    } else if (finalTime > duration) {
                        finalTime = duration.toFloat()
                    }
                    diffTime = finalTime - currentPosition

                    draggingProgress(
                        DraggingProgress(
                            finalTime = finalTime,
                            diffTime = diffTime
                        )
                    )

                    seekJob = coroutineScope.launch {
                        delay(200)
                        onSeek(finalTime.toLong())
                    }
                }
            )
        }
        .then(modifier)
    )
}

private fun VideoSize.toPixels() = Size(width * pixelWidthHeightRatio, height.toFloat())

private fun setWindowBrightness(activity: Activity, brightness: Float) {
    val lp = activity.window.attributes
    lp.screenBrightness = brightness / 255.0f
    if (lp.screenBrightness > 1) {
        lp.screenBrightness = 1f
    } else if (lp.screenBrightness < 0.1) {
        lp.screenBrightness = 0.1.toFloat()
    }
    activity.window.attributes = lp
}

/** Hands brightness back to the system, adaptive brightness included, instead of pinning the window to a level. */
private fun resetWindowBrightness(activity: Activity) {
    val lp = activity.window.attributes
    lp.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
    activity.window.attributes = lp
}

/** Reads [VideoViewModel.videoInfo] in its own scope, so its 10 Hz updates recompose only [content]. */
@Composable
private fun WithVideoInfo(viewModel: VideoViewModel, content: @Composable (VideoInfo) -> Unit) {
    content(viewModel.videoInfo)
}

private fun getScreenBrightness(context: Context): Int {
    var nowBrightnessValue = 0
    val resolver = context.contentResolver
    try {
        nowBrightnessValue = Settings.System.getInt(resolver, Settings.System.SCREEN_BRIGHTNESS)
    } catch (e: Exception) {
        e.printStackTrace()
    }

    return nowBrightnessValue
}

suspend fun PointerInputScope.detectMediaPlayerGesture(
    onTap: (Offset) -> Unit,
    onDoubleTap: (Offset) -> Unit,
    onDragStart: (Offset) -> Unit,
    onDragEnd: () -> Unit,
    onDrag: (Float) -> Unit,
    onVerticalDragStart: (Offset) -> Unit,
    onVerticalDragEnd: () -> Unit,
    onVerticalDrag: (Float, PointerInputChange) -> Unit,
) {
    coroutineScope {
        launch {
            detectHorizontalDragGestures(
                onDragStart = onDragStart,
                onDragEnd = onDragEnd,
                // A second finger cancels the drag (pinch zoom consumes it); end it the same way so playback resumes.
                onDragCancel = onDragEnd,
                onHorizontalDrag = { change, dragAmount ->
                    onDrag(dragAmount)
                    if (change.positionChange() != Offset.Zero) change.consume()
                },
            )
        }

        launch {
            detectVerticalDragGestures(
                onDragStart = onVerticalDragStart,
                onDragEnd = onVerticalDragEnd,
                onDragCancel = onVerticalDragEnd,
                onVerticalDrag = { change, dragAmount ->
                    onVerticalDrag(dragAmount, change)
                    if (change.positionChange() != Offset.Zero) change.consume()
                },
            )
        }

        launch {
            detectTapGestures(
                onTap = onTap,
                onDoubleTap = onDoubleTap
            )
        }
    }
}

fun Modifier.quickSeekAnimation(
    quickSeekDirection: QuickSeekDirection,
    onAnimationEnd: () -> Unit,
) = composed {
    val alphaRewind = remember { Animatable(0f) }
    val alphaForward = remember { Animatable(0f) }
    val alphaPlayPause = remember { Animatable(0f) }

    LaunchedEffect(quickSeekDirection) {
        when (quickSeekDirection) {
            QuickSeekDirection.Rewind -> alphaRewind
            QuickSeekDirection.Forward -> alphaForward
            QuickSeekDirection.Play, QuickSeekDirection.Pause -> alphaPlayPause
            else -> null
        }?.let { animatable ->
            animatable.animateTo(1f)
            animatable.animateTo(0f)
            onAnimationEnd()
        }
    }

    Row(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
        ) {
            ShadowedIcon(
                Icons.Filled.FastRewind,
                modifier = Modifier
                    .graphicsLayer { alpha = alphaRewind.value }
                    .align(Alignment.Center)
            )
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
        ) {
            ShadowedIcon(
                if (quickSeekDirection == QuickSeekDirection.Pause) Icons.Default.Pause else Icons.Filled.PlayArrow,
                modifier = Modifier
                    .graphicsLayer { alpha = alphaPlayPause.value }
                    .align(Alignment.Center)
            )
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
        ) {
            ShadowedIcon(
                Icons.Filled.FastForward,
                modifier = Modifier
                    .graphicsLayer { alpha = alphaForward.value }
                    .align(Alignment.Center)
            )
        }
    }

    this
}

@Composable
fun ShadowedIcon(
    icon: ImageVector,
    modifier: Modifier = Modifier,
    iconSize: Dp = 48.dp,
) {
    Box(modifier = modifier) {
        Icon(
            imageVector = icon,
            tint = Color.Black.copy(alpha = 0.3f),
            modifier = Modifier
                .size(iconSize)
                .offset(2.dp, 2.dp)
                .then(modifier),
            contentDescription = null
        )
        Icon(
            imageVector = icon,
            modifier = Modifier.size(iconSize),
            contentDescription = null
        )
    }
}

fun Modifier.draggingProgressOverlay(draggingProgress: DraggingProgress?) = composed {
    if (draggingProgress != null) {
        Box(modifier = Modifier.fillMaxSize()) {
            Text(
                draggingProgress.progressText,
                fontSize = 26.sp,
                fontWeight = FontWeight.Bold,
                style = TextStyle(
                    shadow = Shadow(
                        blurRadius = 8f,
                        offset = Offset(2f, 2f)
                    )
                ),
                modifier = Modifier.align(Alignment.Center)
            )
        }
    }
    this
}

data class DraggingProgress(
    val finalTime: Float,
    val diffTime: Float,
) {
    val progressText: String
        get() {
            val duration = getDurationString(finalTime.toLong(), false)
            val type = if (diffTime < 0) "-" else "+"
            val total = getDurationString(abs(diffTime.toLong()), false)
            return "$duration [$type$total]"
        }
}

fun getDurationString(durationMs: Long, negativePrefix: Boolean): String {
    val hours = TimeUnit.MILLISECONDS.toHours(durationMs)
    val minutes = TimeUnit.MILLISECONDS.toMinutes(durationMs)
    val seconds = TimeUnit.MILLISECONDS.toSeconds(durationMs)

    return if (hours > 0) {
        String.format(
            Locale.getDefault(), "%s%02d:%02d:%02d",
            if (negativePrefix) "-" else "",
            hours,
            minutes - TimeUnit.HOURS.toMinutes(hours),
            seconds - TimeUnit.MINUTES.toSeconds(minutes)
        )
    } else String.format(
        Locale.getDefault(), "%s%02d:%02d",
        if (negativePrefix) "-" else "",
        minutes,
        seconds - TimeUnit.MINUTES.toSeconds(minutes)
    )
}

enum class QuickSeekDirection {
    None,
    Rewind,
    Forward,
    Play,
    Pause
}

data class QuickSeekAction(
    val direction: QuickSeekDirection,
) {
    // Each action is unique
    override fun equals(other: Any?): Boolean {
        return false
    }

    override fun hashCode(): Int {
        return Objects.hash(direction)
    }

    companion object {
        fun none() = QuickSeekAction(QuickSeekDirection.None)
        fun forward() = QuickSeekAction(QuickSeekDirection.Forward)
        fun rewind() = QuickSeekAction(QuickSeekDirection.Rewind)
        fun play() = QuickSeekAction(QuickSeekDirection.Play)
        fun pause() = QuickSeekAction(QuickSeekDirection.Pause)
    }
}
