package com.programmersbox.anime.shared.videoplayer

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.geometry.Size
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.ExoPlayer
import com.programmersbox.kmpuiviews.telemetry.koinSourceName
import com.programmersbox.kmpuiviews.utils.LocalNavActions
import com.programmersbox.sharedcomponents.notifier.InAppNotifier
import com.programmersbox.telemetry.Analytics
import com.programmersbox.telemetry.events.PlaybackError
import org.koin.compose.koinInject

/**
 * What [exoPlayer]'s events lead to, whatever draws its picture. Call it after the player is opened, in the same
 * composition, so no event is missed. [onFirstFrame] also gets the first frame on each new surface.
 *
 * @param staysOnError Keeps the player open after an error, which is then in [VideoViewModel.playbackError].
 */
@Composable
internal fun PlayerEvents(viewModel: VideoViewModel, exoPlayer: ExoPlayer, staysOnError: Boolean, onFirstFrame: () -> Unit) {
    val navController = LocalNavActions.current
    val notifier = koinInject<InAppNotifier>()
    val errorAnalytics = koinInject<Analytics>()
    val currentStaysOnError by rememberUpdatedState(staysOnError)

    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                super.onPlayerError(error)
                // The episode's source (incognito-safe) and the ExoPlayer error code, never the message
                runCatching {
                    errorAnalytics.log(PlaybackError(viewModel.sourceName?.let(::koinSourceName) ?: "unknown", error.errorCodeName))
                }
                if (currentStaysOnError) {
                    viewModel.playbackError = listOfNotNull("Playback failed", error.message).joinToString(": ")
                } else {
                    notifier.error("Playback failed", error.message)
                    navController.popBackStack()
                }
            }

            override fun onPlayerErrorChanged(error: PlaybackException?) {
                if (error == null) viewModel.playbackError = null
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                // Leave the player when the episode ends instead of replaying it.
                if (playbackState == Player.STATE_ENDED) navController.popBackStack()
            }

            override fun onTracksChanged(tracks: Tracks) {
                viewModel.updateTextTracks(tracks)
                viewModel.hdrVideo = tracks.hasHdrVideo()
                viewModel.keepAspectRatio(tracks)
            }

            override fun onRenderedFirstFrame() = onFirstFrame()

            override fun onVideoSizeChanged(videoSize: VideoSize) {
                viewModel.pictureZoom.video = videoSize.toPixels()
            }
        }
        if (exoPlayer.playerError == null) viewModel.playbackError = null
        viewModel.hdrVideo = exoPlayer.currentTracks.hasHdrVideo()
        viewModel.keepAspectRatio(exoPlayer.currentTracks)
        viewModel.pictureZoom.video = exoPlayer.videoSize.toPixels()
        viewModel.playerHolder.addListener(listener)
        onDispose { viewModel.playerHolder.removeListener(listener) }
    }
}

/** A rebuilt player has no tracks at first. Its picture has the shape it had, so the screen doesn't change size twice. */
private fun VideoViewModel.keepAspectRatio(tracks: Tracks) {
    if (!tracks.isEmpty) trackAspectRatio = tracks.videoAspectRatio()
}

private fun VideoSize.toPixels() = Size(width * pixelWidthHeightRatio, height.toFloat())
