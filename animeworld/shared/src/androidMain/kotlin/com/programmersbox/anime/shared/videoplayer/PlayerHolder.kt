package com.programmersbox.anime.shared.videoplayer

import android.content.Context
import androidx.compose.ui.unit.IntSize
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.MediaSource
import com.programmersbox.anime.shared.videoplayer.upscaling.RedrawableRenderersFactory
import com.programmersbox.anime.shared.videoplayer.upscaling.Upscaling

/** What a player is built with. */
data class PlayerRequest(
    val source: MediaSource,
    val startPositionMs: Long,
    val playWhenReady: Boolean,
    /** A mode that this device supports. Only a player for another one than Off gets the effects pipeline. */
    val upscaling: Upscaling,
    /** The pixels that the picture is shown on, which upscaling scales to. */
    val outputSize: IntSize,
)

/**
 * Keeps the one player of [session] and is the only one to build and release it, so the player doesn't depend on what
 * draws its picture. Main thread only.
 */
class PlayerHolder(private val session: PlaybackSession, private val build: (PlayerRequest) -> ExoPlayer) {

    /** Null before the player is opened and once it is closed. Snapshot state. */
    val player: ExoPlayer? get() = session.player

    /** Whether [player] was built with the upscaling effects pipeline. */
    var hasUpscalingPipeline = false
        private set

    /** Where the picture goes in Full Space. A new player gets the surface that is shown there. */
    val output = PlayerOutput { player }

    // Dropped before a player is released: a release that times out reports an error, which would show
    // "Playback failed" and close the screen.
    private val listeners = mutableListOf<Player.Listener>()

    /** Listens to the current player only: not to the one that a rebuild puts in its place. */
    fun addListener(listener: Player.Listener) {
        val player = player ?: return
        player.addListener(listener)
        listeners += listener
    }

    fun removeListener(listener: Player.Listener) {
        listeners -= listener
        player?.removeListener(listener)
    }

    /** The open player if there is one, or a new one. */
    fun open(request: PlayerRequest): ExoPlayer = player ?: build(request).also {
        session.player = it
        hasUpscalingPipeline = request.upscaling != Upscaling.Off
        output.attach()
    }

    /**
     * Swaps the player for a new one that goes on at the same spot: position, playing or paused, track picks and speed
     * come from the old player and not from [request].
     */
    fun rebuild(request: PlayerRequest): ExoPlayer {
        val old = player ?: return open(request)
        val sameSpot = request.copy(startPositionMs = old.currentPosition, playWhenReady = old.playWhenReady)
        val tracks = old.trackSelectionParameters
        val speed = old.playbackParameters
        // Released first, so the old decoder is freed before the new one starts.
        release(old)
        return open(sameSpot).apply {
            trackSelectionParameters = tracks
            playbackParameters = speed
        }
    }

    /** Reports the progress and saves where the player is now. */
    fun savePosition() {
        val player = player ?: return
        session.onPlaybackProgress(player.currentPosition, player.duration)
        // A finished episode resumes from the start next time, not at its end.
        val ended = player.playbackState == Player.STATE_ENDED
        session.savePosition(if (ended) 0L else player.currentPosition)
    }

    /** Saves the position and ends playback. Does nothing when there is no player. */
    fun close() {
        val player = player ?: return
        savePosition()
        release(player)
    }

    private fun release(player: ExoPlayer) {
        listeners.forEach(player::removeListener)
        listeners.clear()
        player.release()
        session.player = null
    }
}

private const val DetachSurfaceTimeoutMs = 4_000L

/**
 * Builds and prepares the player for [request]. For upscaling, [upscalingApplier] sets the effects before prepare(),
 * the only time Media3 gives a player an effects pipeline, and the redrawable renderers let a paused frame show later
 * changes. A player started with upscaling Off is the stock one, so it plays the normal way and costs nothing.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal fun buildExoPlayer(
    context: Context,
    session: PlaybackSession,
    request: PlayerRequest,
    upscalingApplier: UpscalingApplier,
): ExoPlayer = ExoPlayer.Builder(context)
    .apply { if (request.upscaling != Upscaling.Off) setRenderersFactory(RedrawableRenderersFactory(context)) }
    // Longer than the upscaling pipeline may take to let go of a surface. Media3's 2 seconds would end playback,
    // and from 5 seconds on Android may report the app as not responding.
    .setDetachSurfaceTimeoutMs(DetachSurfaceTimeoutMs)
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
        if (request.upscaling != Upscaling.Off) {
            upscalingApplier.apply(this, request.upscaling, request.outputSize, hdr = false, redrawIfPaused = false)
        }
        setMediaSource(request.source)
        prepare()
        seekTo(request.startPositionMs)
        playWhenReady = request.playWhenReady
        videoScalingMode = C.VIDEO_SCALING_MODE_SCALE_TO_FIT_WITH_CROPPING
        session.defaultSubtitle?.let { session.subtitles[it].lang }?.let { lang ->
            trackSelectionParameters = trackSelectionParameters.buildUpon()
                .setPreferredTextLanguage(lang)
                .build()
        }
        if (session.initialSubtitleStyle?.autoEnable == false) {
            trackSelectionParameters = trackSelectionParameters.buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                .build()
        }
    }
