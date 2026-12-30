package com.programmersbox.animeworld.xr

import androidx.compose.animation.EnterExitState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.keepScreenOn
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.roundToIntSize
import androidx.navigation3.ui.LocalNavAnimatedContentScope
import androidx.xr.compose.subspace.layout.SubspaceModifier
import androidx.xr.compose.subspace.layout.offset
import androidx.xr.compose.subspace.layout.requiredHeight
import androidx.xr.compose.subspace.layout.requiredWidth
import com.programmersbox.anime.shared.videoplayer.LocalSpatialPlayer
import com.programmersbox.anime.shared.videoplayer.SpatialPlayer
import com.programmersbox.anime.shared.videoplayer.SpatialPlayerState
import com.programmersbox.anime.shared.videoplayer.fitted
import com.programmersbox.kmpuiviews.spatial.LocalSpatialLayout
import com.programmersbox.kmpuiviews.xr.LocalXrScene
import com.programmersbox.kmpuiviews.xr.XrVideoSurface

/** The largest space the picture takes, in dp. */
private val ScreenSize = Size(1200f, 675f)

/** Far enough back for the whole screen to be in view. */
private val ScreenDepth = (-700).dp

/** The picture's largest size in pixels. It stays the same whatever the screen's size is. */
private val PictureSize = Size(2560f, 1440f)

/** As low as Android lets a window be. */
private val ControlsSize = DpSize(900.dp, 220.dp)

/** Keeps the controls and the bar above them clear of the screen. */
private val ControlsLowered = 405.dp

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
        val leaving = LocalNavAnimatedContentScope.current.transition.targetState == EnterExitState.PostExit
        if (!leaving) {
            LocalSpatialLayout.current?.Panels(main = ControlsSize, lowered = ControlsLowered)
            LocalXrScene.current?.Content {
                val screen = ScreenSize.fitted(state.videoAspectRatio)
                XrVideoSurface(
                    pixels = PictureSize.fitted(state.videoAspectRatio).roundToIntSize(),
                    modifier = SubspaceModifier.offset(z = ScreenDepth).requiredWidth(screen.width.dp).requiredHeight(screen.height.dp),
                    onCreated = state.output::show,
                    onDestroyed = state.output::clear,
                )
            }
        }
        Controls(state)
    }
}

@Composable
private fun Controls(state: SpatialPlayerState) {
    Surface(Modifier.fillMaxSize().keepScreenOn()) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = state::back, modifier = Modifier.size(56.dp)) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
            FilledIconButton(onClick = state::playPause, modifier = Modifier.size(72.dp)) {
                Icon(
                    if (state.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                    contentDescription = if (state.isPlaying) "Pause" else "Play",
                )
            }
        }
    }
}
