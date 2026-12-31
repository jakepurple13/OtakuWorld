package com.programmersbox.animeworld.xr

import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.AnimationVector4D
import androidx.compose.animation.core.TwoWayConverter
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateValueAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.keepScreenOn
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.roundToIntSize
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.ui.LocalNavAnimatedContentScope
import androidx.xr.compose.spatial.SpatialPopup
import androidx.xr.compose.subspace.draw.alpha
import androidx.xr.compose.subspace.layout.SubspaceModifier
import androidx.xr.compose.subspace.layout.offset
import androidx.xr.compose.subspace.layout.requiredHeight
import androidx.xr.compose.subspace.layout.requiredWidth
import com.programmersbox.anime.shared.episodeload.EpisodeLoader
import com.programmersbox.anime.shared.episodeload.needsWindow
import com.programmersbox.anime.shared.videoplayer.LocalSpatialPlayer
import com.programmersbox.anime.shared.videoplayer.SpatialPlayer
import com.programmersbox.anime.shared.videoplayer.SpatialPlayerActions
import com.programmersbox.anime.shared.videoplayer.SpatialPlayerControls
import com.programmersbox.anime.shared.videoplayer.SpatialPlayerEpisodes
import com.programmersbox.anime.shared.videoplayer.SpatialPlayerState
import com.programmersbox.anime.shared.videoplayer.SpatialPlayerSubtitles
import com.programmersbox.anime.shared.videoplayer.SpatialPlayerWindow
import com.programmersbox.anime.shared.videoplayer.fitted
import com.programmersbox.anime.shared.videoplayer.spatial.ScreenSize
import com.programmersbox.anime.shared.videoplayer.spatial.playerScreenSize
import com.programmersbox.anime.shared.videoplayer.spatial.playerSidePanel
import com.programmersbox.kmpuiviews.spatial.LocalSpatialLayout
import com.programmersbox.kmpuiviews.spatial.SpatialEdge
import com.programmersbox.kmpuiviews.theme.colorvision.LocalColorVisionModifier
import com.programmersbox.kmpuiviews.xr.LocalXrScene
import com.programmersbox.kmpuiviews.xr.XrScenePanel
import com.programmersbox.kmpuiviews.xr.XrVideoSurface
import com.programmersbox.kmpuiviews.xr.rememberHasWindowSize
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.seconds

/** Far enough back for the whole screen to be in view. */
private val ScreenDepth = (-700).dp

/** How far the viewer is in front of the app window. */
private val ViewerDistance = 700.dp

/**
 * How far the centers of the screen and the episodes are above the center of the space. That is about where the viewer's
 * eyes are, so both stay level at different distances, and it keeps the largest screen clear of an open menu.
 */
private val ScreenRaised = 60.dp

/**
 * The largest space the picture takes, in dp, and the place of the episodes beside it. They are nearer than the picture,
 * which makes them easier to read, but not so near that they cover it or leave the view.
 */
private data class ScreenLayout(val screen: Size, val episodesX: Dp, val episodesZ: Dp) {
    /** Looks as high as the picture, which is further away. */
    val episodesHeight: Dp get() = screen.height.dp * ((ViewerDistance - episodesZ) / (ViewerDistance - ScreenDepth))
}

private val ScreenSize.layout: ScreenLayout
    get() = when (this) {
        ScreenSize.Small -> ScreenLayout(Size(900f, 506f), episodesX = 530.dp, episodesZ = (-300).dp)
        ScreenSize.Medium -> ScreenLayout(Size(1200f, 675f), episodesX = 690.dp, episodesZ = (-450).dp)
        ScreenSize.Large -> ScreenLayout(Size(1500f, 844f), episodesX = 892.dp, episodesZ = (-600).dp)
    }

private val ScreenLayoutConverter = TwoWayConverter<ScreenLayout, AnimationVector4D>(
    convertToVector = { AnimationVector4D(it.screen.width, it.screen.height, it.episodesX.value, it.episodesZ.value) },
    convertFromVector = { ScreenLayout(Size(it.v1, it.v2), it.v3.dp, it.v4.dp) },
)

private val EpisodesWidth = 360.dp

/** How far the subtitles are in front of the picture. */
private val SubtitleGap = 20.dp

/** The picture's largest size in pixels. It stays the same whatever the screen's size is. */
private val PictureSize = Size(2560f, 1440f)

/** As low as Android lets a window be. */
private val ControlsSize = DpSize(900.dp, 220.dp)

/** In the center instead of the controls, for what the app shows in its window while another episode loads. */
private val LoadingSize = DpSize(620.dp, 700.dp)

/** How long to wait for the window to get [LoadingSize] before a load shows in whatever there is. */
private val LoadingSizeTimeout = 2.seconds

/** Keeps the controls and the bar above them clear of the screen. */
private val ControlsLowered = 405.dp

/** From the bottom of the controls to a menu, which is nearer and so looks lower. This leaves the row of buttons free. */
private val MenuRaised = 102.dp

/** Lets the player use the space around the app window. Call it inside `ProvideSpatialLayout`. */
@Composable
fun ProvideXrPlayer(content: @Composable () -> Unit) {
    val inFullSpace = LocalXrScene.current != null
    CompositionLocalProvider(LocalSpatialPlayer provides if (inFullSpace) XrPlayer else null, content = content)
}

/** Whether the app window doesn't have the size yet for what [loader] shows of a load that started in the player. */
@Composable
fun isWindowTooSmall(loader: EpisodeLoader): Boolean {
    if (LocalXrScene.current == null) return false
    val needsWindow = loader.needsWindow()
    var waited by remember(loader.loadNumber) { mutableStateOf(false) }
    LaunchedEffect(loader.loadNumber, needsWindow) {
        if (!needsWindow) return@LaunchedEffect
        delay(LoadingSizeTimeout)
        waited = true
    }
    // The player only asks for the size once the load needs it
    return !needsWindow || !rememberHasWindowSize()(LoadingSize) && !waited
}

/** The episode on a large screen of its own, with the app window as a small bar below it. */
private object XrPlayer : SpatialPlayer {
    @Composable
    override fun Content(state: SpatialPlayerState) {
        // Null until they are known, so the screen never opens with one size and changes to another
        val size by remember { playerScreenSize.asFlow() }.collectAsStateWithLifecycle(null)
        val showsEpisodes by remember { playerSidePanel.asFlow() }.collectAsStateWithLifecycle(null)
        val needsWindow = state.needsWindow()
        // Gives the space back as soon as the player starts to leave. The window would move back up in front of the
        // screen otherwise, because the next screen has asked for its own place by then. A back gesture may still be
        // cancelled, so the screen and the dimmed room stay until it is let go.
        if (!isLeaving() || state.isOnTop) {
            LocalSpatialLayout.current?.let { layout ->
                if (needsWindow) {
                    layout.Panels(main = LoadingSize)
                } else {
                    layout.Panels(main = ControlsSize, lowered = ControlsLowered)
                }
                // The way back to Home Space is in the same bar
                layout.FloatingBar(SpatialEdge.Top) { Back(state) }
                layout.Watching(isPlaying = state.isPlaying)
            }
            LocalXrScene.current?.Content {
                val screenSize = size ?: return@Content
                val episodesShown = showsEpisodes ?: return@Content
                val layout by animateValueAsState(
                    targetValue = screenSize.layout,
                    typeConverter = ScreenLayoutConverter,
                    animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
                )
                val episodesAlpha by animateFloatAsState(
                    targetValue = if (episodesShown) 1f else 0f,
                    animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
                )
                val screen = layout.screen.fitted(state.videoAspectRatio)
                fun place(z: Dp) = SubspaceModifier
                    .offset(y = ScreenRaised, z = z)
                    .requiredWidth(screen.width.dp)
                    .requiredHeight(screen.height.dp)
                XrVideoSurface(
                    pixels = pictureSize(state.videoAspectRatio),
                    modifier = place(ScreenDepth),
                    onCreated = state.output::show,
                    onDestroyed = state.output::clear,
                )
                if (state.hasSubtitles) XrScenePanel(place(ScreenDepth + SubtitleGap)) { SpatialPlayerSubtitles(state) }
                if (state.hasEpisodes && episodesAlpha > 0f) {
                    XrScenePanel(
                        SubspaceModifier
                            .offset(x = layout.episodesX, y = ScreenRaised, z = layout.episodesZ)
                            .alpha(episodesAlpha)
                            .requiredWidth(EpisodesWidth)
                            .requiredHeight(layout.episodesHeight)
                    ) { SpatialPlayerEpisodes(state) }
                }
            }
        }
        SpatialPlayerWindow(state, needsWindow) {
            SpatialPlayerControls(state, Modifier.keepScreenOn(), actionsEnd = { SpatialPlayerActions(state) })
        }
    }

    override fun pictureSize(videoAspectRatio: Float) = PictureSize.fitted(videoAspectRatio).roundToIntSize()

    /** Opens upward from the row of buttons, at the end of the window. Below the window it would be out of view. */
    @Composable
    override fun Menu(onDismiss: () -> Unit, content: @Composable () -> Unit) {
        if (isLeaving()) return
        SpatialPopup(
            alignment = Alignment.BottomEnd,
            offset = with(LocalDensity.current) { IntOffset(0, -MenuRaised.roundToPx()) },
            onDismissRequest = onDismiss,
        ) {
            Box(LocalColorVisionModifier.current) { content() }
        }
    }

    @Composable
    private fun isLeaving() = LocalNavAnimatedContentScope.current.transition.targetState == EnterExitState.PostExit
}

@Composable
private fun Back(state: SpatialPlayerState) {
    IconButton(onClick = state::back, modifier = Modifier.padding(end = 8.dp).size(56.dp)) {
        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
    }
}
