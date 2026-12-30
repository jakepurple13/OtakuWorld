package com.programmersbox.anime.shared.videoplayer

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.filled.FitScreen
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.programmersbox.anime.shared.cast.CastButton
import com.programmersbox.anime.shared.cast.CastConnection
import com.programmersbox.anime.shared.cast.CastDevicePicker
import com.programmersbox.anime.shared.cast.RemotePlayer
import com.programmersbox.anime.shared.subtitles.SubtitleQuickSheetContent
import com.programmersbox.anime.shared.subtitles.SubtitleSettingsRoute
import com.programmersbox.anime.shared.subtitles.SubtitleTrackItem
import com.programmersbox.anime.shared.videoplayer.spatial.PlayerMenu
import com.programmersbox.anime.shared.videoplayer.spatial.ScreenSizeMenu
import com.programmersbox.anime.shared.videoplayer.spatial.SpatialMenu
import com.programmersbox.anime.shared.videoplayer.spatial.playerScreenSize
import com.programmersbox.anime.shared.videoplayer.spatial.playerSidePanel
import com.programmersbox.anime.shared.videoplayer.upscaling.UpscalingIconButton
import com.programmersbox.anime.shared.videoplayer.upscaling.UpscalingPanelContent
import com.programmersbox.anime.shared.videoplayer.upscaling.UpscalingSetting
import com.programmersbox.anime.shared.videoplayer.upscaling.UpscalingSupport
import com.programmersbox.datastore.asState
import com.programmersbox.kmpuiviews.utils.LocalNavActions
import kotlinx.coroutines.launch
import org.koin.compose.koinInject

/**
 * The buttons for upscaling, casting, subtitles, the screen's size and the episodes, for the end of
 * [SpatialPlayerControls], which draws their menus.
 */
@Composable
fun SpatialPlayerActions(state: SpatialPlayerState) {
    val menus = state.menus
    if (state.support != UpscalingSupport.None) {
        UpscalingIconButton(state.upscaling, onClick = { menus.toggle(PlayerMenu.Upscaling) })
    }
    val castController = koinInject<RemotePlayer>()
    CastButton(
        onClick = {
            if (castController.state.value.connection == CastConnection.Connected) state.cast() else menus.toggle(PlayerMenu.Cast)
        }
    )
    if (state.viewModel.textTracks.isNotEmpty()) {
        SubtitlesButton(state.viewModel, onClick = { menus.toggle(PlayerMenu.Subtitles) })
    }
    IconButton(onClick = { menus.toggle(PlayerMenu.ScreenSize) }) {
        Icon(Icons.Default.FitScreen, contentDescription = "Screen size")
    }
    if (state.hasEpisodes) {
        var showsEpisodes by playerSidePanel.asState()
        IconButton(onClick = { showsEpisodes = !showsEpisodes }) {
            Icon(
                Icons.AutoMirrored.Filled.PlaylistPlay,
                contentDescription = if (showsEpisodes) "Hide episodes" else "Show episodes",
                tint = if (showsEpisodes) MaterialTheme.colorScheme.primary else LocalContentColor.current,
            )
        }
    }
}

/** The open menu of [state], if any. One that closes is still there until it has faded out. */
@Composable
internal fun SpatialPlayerMenus(state: SpatialPlayerState) {
    val spatialPlayer = LocalSpatialPlayer.current ?: return
    PlayerMenu.entries.forEach { menu ->
        key(menu) {
            val visible = remember { MutableTransitionState(false) }
            visible.targetState = state.menus.open == menu
            if (visible.currentState || visible.targetState) {
                spatialPlayer.Menu(onDismiss = { state.menus.dismiss(menu) }) {
                    AnimatedVisibility(
                        visibleState = visible,
                        enter = fadeIn() + scaleIn(transformOrigin = MenuOrigin),
                        exit = fadeOut() + scaleOut(transformOrigin = MenuOrigin),
                    ) {
                        SpatialMenu { MenuContent(menu, state) }
                    }
                }
            }
        }
    }
}

/** The corner by the buttons. */
private val MenuOrigin = TransformOrigin(1f, 1f)

@Composable
private fun MenuContent(menu: PlayerMenu, state: SpatialPlayerState) {
    val close = { state.menus.dismiss(menu) }
    when (menu) {
        PlayerMenu.Upscaling -> UpscalingPanelContent(
            mode = state.upscaling,
            support = state.support,
            isPhone = true,
            onModeChange = state.pickUpscaling,
            onOpenSettings = { state.menus.show(PlayerMenu.UpscalingSettings) },
        )

        PlayerMenu.UpscalingSettings -> UpscalingSetting(state.support, isPhone = true)

        PlayerMenu.Cast -> CastDevicePicker(
            onDismiss = close,
            onConnected = {
                close()
                state.cast()
            },
            modifier = Modifier.padding(vertical = 8.dp),
        )

        PlayerMenu.Subtitles -> SubtitlesMenu(state.viewModel, close)

        PlayerMenu.ScreenSize -> {
            var size by playerScreenSize.asState()
            ScreenSizeMenu(size, onSizeChange = { size = it })
        }
    }
}

@Composable
private fun SubtitlesMenu(viewModel: VideoViewModel, onDismiss: () -> Unit) {
    val navController = LocalNavActions.current
    val scope = rememberCoroutineScope()
    val style = viewModel.subtitleSettings.style.collectAsStateWithLifecycle(viewModel.initialSubtitleStyle).value ?: return
    SubtitleQuickSheetContent(
        tracks = viewModel.textTracks.map { SubtitleTrackItem(it.label, it.selected) },
        onSelectTrack = { index -> viewModel.selectTextTrack(index?.let { viewModel.textTracks[it] }) },
        style = style,
        onStyleChange = { transform -> scope.launch { viewModel.subtitleSettings.update(transform) } },
        onOpenSettings = {
            onDismiss()
            navController.navigate(SubtitleSettingsRoute)
        },
        onDismiss = onDismiss,
        modifier = Modifier.padding(16.dp),
        tracksScroll = false,
    )
}
