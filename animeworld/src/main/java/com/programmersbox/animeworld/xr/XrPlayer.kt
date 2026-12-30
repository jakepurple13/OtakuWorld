package com.programmersbox.animeworld.xr

import androidx.compose.animation.EnterExitState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.keepScreenOn
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.roundToIntSize
import androidx.navigation3.ui.LocalNavAnimatedContentScope
import androidx.xr.compose.spatial.SpatialPopup
import androidx.xr.compose.subspace.layout.SubspaceModifier
import androidx.xr.compose.subspace.layout.offset
import androidx.xr.compose.subspace.layout.requiredHeight
import androidx.xr.compose.subspace.layout.requiredWidth
import com.programmersbox.anime.shared.videoplayer.LocalSpatialPlayer
import com.programmersbox.anime.shared.videoplayer.SpatialPlayer
import com.programmersbox.anime.shared.videoplayer.SpatialPlayerActions
import com.programmersbox.anime.shared.videoplayer.SpatialPlayerControls
import com.programmersbox.anime.shared.videoplayer.SpatialPlayerEpisodes
import com.programmersbox.anime.shared.videoplayer.SpatialPlayerState
import com.programmersbox.anime.shared.videoplayer.SpatialPlayerSubtitles
import com.programmersbox.anime.shared.videoplayer.fitted
import com.programmersbox.kmpuiviews.spatial.LocalSpatialLayout
import com.programmersbox.kmpuiviews.spatial.SpatialEdge
import com.programmersbox.kmpuiviews.theme.colorvision.LocalColorVisionModifier
import com.programmersbox.kmpuiviews.xr.LocalXrScene
import com.programmersbox.kmpuiviews.xr.XrScenePanel
import com.programmersbox.kmpuiviews.xr.XrVideoSurface

/** Far enough back for the whole screen to be in view. */
private val ScreenDepth = (-700).dp

/** How far the viewer is in front of the app window. */
private val ViewerDistance = 700.dp

/**
 * The largest space the picture takes, in dp, and the place of the episodes beside it. They are nearer than the picture,
 * which makes them easier to read, but not so near that they cover it or leave the view.
 */
private class ScreenLayout(val screen: Size, val episodesX: Dp, val episodesZ: Dp) {
    /** Looks as high as the picture, which is further away. */
    val episodesHeight: Dp get() = screen.height.dp * ((ViewerDistance - episodesZ) / (ViewerDistance - ScreenDepth))
}

private val Medium = ScreenLayout(Size(1200f, 675f), episodesX = 690.dp, episodesZ = (-450).dp)

private val EpisodesWidth = 360.dp

/** How far the subtitles are in front of the picture. */
private val SubtitleGap = 20.dp

/** The picture's largest size in pixels. It stays the same whatever the screen's size is. */
private val PictureSize = Size(2560f, 1440f)

/** As low as Android lets a window be. */
private val ControlsSize = DpSize(900.dp, 220.dp)

/** In the center instead of the controls, for what the app shows in its window while another episode loads. */
private val LoadingSize = DpSize(620.dp, 700.dp)

/** Keeps the controls and the bar above them clear of the screen. */
private val ControlsLowered = 405.dp

/** From the bottom of the controls to a menu, which is nearer and so looks lower. This leaves the row of buttons free. */
private val MenuRaised = 102.dp

/** Lets the player use the space around the app window. Call it inside `ProvideSpatialLayout`. */
@Composable
fun ProvideXrPlayer(content: @Composable () -> Unit) {
    val inFullSpace = LocalXrScene.current != null
    CompositionLocalProvider(LocalSpatialPlayer provides XrPlayer.takeIf { inFullSpace }, content = content)
}

/** The episode on a large screen of its own, with the app window as a small bar below it. */
private object XrPlayer : SpatialPlayer {
    @Composable
    override fun Content(state: SpatialPlayerState) {
        // Gives the space back as soon as the player starts to leave. The window would move back up in front of the
        // screen otherwise, because the next screen has asked for its own place by then.
        if (!isLeaving()) {
            LocalSpatialLayout.current?.let { layout ->
                if (state.isLoadingEpisode) {
                    layout.Panels(main = LoadingSize)
                } else {
                    layout.Panels(main = ControlsSize, lowered = ControlsLowered)
                }
                // The way back to Home Space is in the same bar
                layout.FloatingBar(SpatialEdge.Top) { Back(state) }
            }
            LocalXrScene.current?.Content {
                val screen = Medium.screen.fitted(state.videoAspectRatio)
                fun place(z: Dp) = SubspaceModifier.offset(z = z).requiredWidth(screen.width.dp).requiredHeight(screen.height.dp)
                XrVideoSurface(
                    pixels = pictureSize(state.videoAspectRatio),
                    modifier = place(ScreenDepth),
                    onCreated = state.output::show,
                    onDestroyed = state.output::clear,
                )
                if (state.hasSubtitles) XrScenePanel(place(ScreenDepth + SubtitleGap)) { SpatialPlayerSubtitles(state) }
                if (state.hasEpisodes) {
                    XrScenePanel(
                        SubspaceModifier
                            .offset(x = Medium.episodesX, z = Medium.episodesZ)
                            .requiredWidth(EpisodesWidth)
                            .requiredHeight(Medium.episodesHeight)
                    ) { SpatialPlayerEpisodes(state) }
                }
            }
        }
        if (state.isLoadingEpisode) {
            // Behind what is shown there, which is black too
            Box(Modifier.fillMaxSize().background(Color.Black))
        } else {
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
