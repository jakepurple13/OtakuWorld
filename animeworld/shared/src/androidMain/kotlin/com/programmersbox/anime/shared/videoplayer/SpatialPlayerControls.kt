package com.programmersbox.anime.shared.videoplayer

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import com.programmersbox.anime.shared.videoplayer.spatial.SpatialControls
import com.programmersbox.helpfulutils.audioManager
import kotlin.math.roundToInt

/** The controls for the player of [state] and its menus, for a window of 900 x 220 dp. [actionsEnd] go before the battery. */
@Composable
fun SpatialPlayerControls(
    state: SpatialPlayerState,
    modifier: Modifier = Modifier,
    actionsEnd: @Composable RowScope.() -> Unit = {},
) {
    val viewModel = state.viewModel
    val error = viewModel.playbackError
    val buffering = viewModel.exoPlayer?.let { rememberBuffering(it, state.firstFrame) }
    val volume = rememberMusicVolume()
    val actions = remember(state) { spatialActions(state) }
    Box(modifier) {
        WithVideoInfo(viewModel) { videoInfo ->
            SpatialControls(
                state = PlayerChromeState(
                    title = viewModel.showName.orEmpty(),
                    positionMs = videoInfo.currentPosition,
                    durationMs = videoInfo.duration,
                    bufferedMs = videoInfo.buffered,
                    isPlaying = viewModel.isPlayingOrBuffering,
                    speed = viewModel.speed,
                ),
                actions = actions,
                buffering = buffering?.takeIf { error == null && (it.active || !state.firstFrame) }?.percent,
                error = error,
                posterUrl = viewModel.posterUrl.takeUnless { state.firstFrame },
                volume = volume.level,
                onVolume = volume::set,
            ) {
                actionsEnd()
                BatteryIndicator(viewModel)
            }
        }
        SpatialPlayerMenus(state)
    }
}

/**
 * The app window beside the player of [state]: [controls], or black behind what the app shows there once another episode
 * [needsWindow]. Back stops loading that one, whichever of them is there.
 */
@Composable
fun SpatialPlayerWindow(state: SpatialPlayerState, needsWindow: Boolean, controls: @Composable () -> Unit) {
    BackHandler(enabled = state.isLoadingEpisode, onBack = state::back)
    if (needsWindow) {
        Box(Modifier.fillMaxSize().background(Color.Black))
    } else {
        controls()
    }
}

/** The subtitles of [state]'s player in the style of the settings, for a panel in front of the picture. */
@Composable
fun SpatialPlayerSubtitles(state: SpatialPlayerState) {
    val player = state.viewModel.exoPlayer ?: return
    SubtitleOverlay(player, state.viewModel.subtitleSettings)
}

private fun spatialActions(state: SpatialPlayerState): PlayerChromeActions {
    val viewModel = state.viewModel
    // The icon that flashes over the picture in the window would only show up on the way back there
    fun withoutFlash(action: () -> Unit): () -> Unit = {
        action()
        viewModel.quickSeekAction = QuickSeekAction.none()
    }
    return PlayerChromeActions(
        onPlayPause = withoutFlash(state::playPause),
        onRewind = withoutFlash(viewModel::rewind),
        onFastForward = withoutFlash(viewModel::fastForward),
        onSkip = withoutFlash(viewModel::skipAhead),
        onSeek = { viewModel.exoPlayer?.seekTo(it) },
        onSpeed = viewModel::cycleSpeed,
    )
}

/** The volume of the music stream, from 0 to 1. */
@Stable
internal class MusicVolume(private val audioManager: AudioManager) {
    private val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)

    var level by mutableFloatStateOf(read())
        private set

    fun set(level: Float) {
        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, (level * max).roundToInt(), 0)
        update()
    }

    fun update() {
        level = read()
    }

    private fun read() = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / max
}

/** Not in the SDK, but androidx.mediarouter relies on it too. */
internal const val VolumeChanged = "android.media.VOLUME_CHANGED_ACTION"

/** Follows changes from anywhere, such as the device's own buttons. */
@Composable
internal fun rememberMusicVolume(): MusicVolume {
    val context = LocalContext.current
    val volume = remember(context) { MusicVolume(context.audioManager) }
    DisposableEffect(context, volume) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) = volume.update()
        }
        ContextCompat.registerReceiver(context, receiver, IntentFilter(VolumeChanged), ContextCompat.RECEIVER_NOT_EXPORTED)
        // It may have changed before anything listened
        volume.update()
        onDispose { context.unregisterReceiver(receiver) }
    }
    return volume
}
