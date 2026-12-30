package com.programmersbox.anime.shared.videoplayer

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.geometry.Size
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.ExoPlayer
import com.programmersbox.anime.shared.StorageHolder
import com.programmersbox.kmpuiviews.telemetry.koinSourceName
import com.programmersbox.kmpuiviews.utils.LocalNavActions
import com.programmersbox.sharedcomponents.notifier.InAppNotifier
import com.programmersbox.telemetry.Analytics
import com.programmersbox.telemetry.events.PlaybackError
import org.koin.compose.koinInject

/**
 * What [exoPlayer]'s events lead to, whatever draws its picture. Call it after the player is opened, in the same
 * composition, so no event is missed. [onFirstFrame] also gets the first frame on each new surface.
 */
@Composable
internal fun PlayerEvents(viewModel: VideoViewModel, exoPlayer: ExoPlayer, onFirstFrame: () -> Unit) {
    val navController = LocalNavActions.current
    val notifier = koinInject<InAppNotifier>()
    val errorAnalytics = koinInject<Analytics>()
    val errorStorage = koinInject<StorageHolder>()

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
                viewModel.hdrVideo = tracks.hasHdrVideo()
                viewModel.trackAspectRatio = tracks.videoAspectRatio()
            }

            override fun onRenderedFirstFrame() = onFirstFrame()

            override fun onVideoSizeChanged(videoSize: VideoSize) {
                viewModel.pictureZoom.video = videoSize.toPixels()
            }
        }
        viewModel.hdrVideo = exoPlayer.currentTracks.hasHdrVideo()
        viewModel.trackAspectRatio = exoPlayer.currentTracks.videoAspectRatio()
        viewModel.pictureZoom.video = exoPlayer.videoSize.toPixels()
        viewModel.playerHolder.addListener(listener)
        onDispose { viewModel.playerHolder.removeListener(listener) }
    }
}

private fun VideoSize.toPixels() = Size(width * pixelWidthHeightRatio, height.toFloat())
