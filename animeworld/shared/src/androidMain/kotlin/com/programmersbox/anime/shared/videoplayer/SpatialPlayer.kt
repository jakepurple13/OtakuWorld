package com.programmersbox.anime.shared.videoplayer

import android.graphics.Canvas
import android.graphics.Rect
import android.view.Surface
import android.view.SurfaceHolder
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.Stable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.IntSize
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.exoplayer.ExoPlayer
import com.programmersbox.anime.shared.episodeload.EpisodeLoadDecision
import com.programmersbox.anime.shared.episodeload.EpisodeLoader
import com.programmersbox.anime.shared.episodeload.isAboutToPlay
import com.programmersbox.anime.shared.episodeload.needsWindow
import com.programmersbox.anime.shared.episodeload.showsInWindow
import com.programmersbox.anime.shared.videoplayer.spatial.PlayerEpisodes
import com.programmersbox.anime.shared.videoplayer.spatial.PlayerMenus
import com.programmersbox.anime.shared.videoplayer.upscaling.Upscaling
import com.programmersbox.anime.shared.videoplayer.upscaling.UpscalingSupport
import com.programmersbox.anime.shared.videoplayer.upscaling.effective

/** Draws the player around the app window instead of in it. */
interface SpatialPlayer {
    @Composable
    fun Content(state: SpatialPlayerState)

    /** The pixels that a picture of this shape is shown on. */
    fun pictureSize(videoAspectRatio: Float): IntSize

    /**
     * Draws [content] as a menu for the controls it is called in, where neither they nor the picture are covered.
     *
     * @param onDismiss Called for a click elsewhere and for Back.
     * @param content Only the first one is used, so it has to read what changes itself.
     */
    @Composable
    fun Menu(onDismiss: () -> Unit, content: @Composable () -> Unit)
}

/** Null draws the player as today. */
val LocalSpatialPlayer: ProvidableCompositionLocal<SpatialPlayer?> = staticCompositionLocalOf { null }

/** What a [SpatialPlayer] shows and what its controls do. */
@Stable
class SpatialPlayerState internal constructor(
    internal val viewModel: VideoViewModel,
    private val hasFirstFrame: () -> Boolean,
    private val onBack: () -> Unit,
    internal val cast: () -> Unit,
    private val upscalingMode: () -> Upscaling,
    private val upscalingSupport: () -> UpscalingSupport,
    internal val pickUpscaling: (Upscaling) -> Unit,
    internal val episodes: PlayerEpisodes? = null,
    private val loader: EpisodeLoader? = null,
    private val onTop: () -> Boolean = { false },
) {
    internal val menus = PlayerMenus()
    internal val support: UpscalingSupport get() = upscalingSupport()

    /** The mode that is on, which may be a lower one than the stored one. */
    internal val upscaling: Upscaling get() = upscalingMode().effective(support)

    /** Where to hand over the surface for the picture. */
    val output: PlayerOutput get() = viewModel.playerHolder.output

    /** The picture's width divided by its height. 16:9 until it is known. */
    val videoAspectRatio: Float get() = viewModel.videoAspectRatio

    /** Whether a subtitle track is on, for [SpatialPlayerSubtitles]. */
    val hasSubtitles: Boolean get() = viewModel.textTracks.any { it.selected }

    /** Whether the player has shown a picture yet, here or in the app window. */
    internal val firstFrame: Boolean get() = hasFirstFrame()

    /** Whether there is a list of episodes, for [SpatialPlayerEpisodes]. */
    val hasEpisodes: Boolean get() = episodes != null

    /** Whether another episode is loading, from its first moment. */
    val isLoadingEpisode: Boolean get() = loader?.showsInWindow == true

    /** Whether that load needs the app window by now, to show how it goes or to choose a source. */
    @Composable
    fun needsWindow(): Boolean = loader?.needsWindow() == true

    /** Whether the player is still the page to go back from. It is until a back gesture is let go. */
    val isOnTop: Boolean get() = onTop()

    /** Whether an episode plays or is about to, also while it buffers or while the next one loads. */
    val isPlaying: Boolean get() = viewModel.isPlayingOrBuffering || loader?.isAboutToPlay == true

    /** Does nothing while another episode loads: that one takes the place of this one, or is cancelled first. */
    internal fun playPause() {
        if (!isLoadingEpisode) viewModel.playPause(inFullSpace = true)
    }

    /** Stops loading another episode, closes the open menu, or leaves the player. */
    fun back() {
        when {
            isLoadingEpisode -> loader?.decide(EpisodeLoadDecision.Cancel)
            !menus.close() -> onBack()
        }
    }
}

/** The pixels that the picture is shown on: in the app [window], or on the screen of [spatialPlayer]. */
internal fun upscalingOutputSize(spatialPlayer: SpatialPlayer?, window: IntSize, videoAspectRatio: () -> Float): IntSize =
    spatialPlayer?.pictureSize(videoAspectRatio()) ?: window

/**
 * Where the picture goes when it isn't in the app window. Clearing an output that isn't the current one does nothing.
 * Main thread only.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class PlayerOutput(private val player: () -> ExoPlayer?) {
    private var holder: SizedHolder? = null

    private val backInWindow = object : Player.Listener {
        override fun onSurfaceSizeChanged(width: Int, height: Int) {
            // Not the window's surface yet: this one is resized, replaced or gone
            if (holder != null || width == 0 || height == 0) return
            val player = player() ?: return
            player.removeListener(this)
            showPausedFrame(player)
        }
    }

    /** Shows the picture on [surface], which has [pixels] already. Call it again with the same surface for new pixels. */
    fun show(surface: Surface, pixels: IntSize) {
        val current = holder
        if (current?.surface === surface) {
            current.resize(pixels)
            return
        }
        holder = SizedHolder(surface, pixels)
        attach()
    }

    /** Lets go of [surface], which still has to be valid. */
    fun clear(surface: Surface) {
        if (holder?.surface !== surface) return
        holder = null
        player()?.clearVideoSurface(surface)
    }

    /** Gives a player that was just built the current surface. */
    internal fun attach() {
        val holder = holder ?: return
        val player = player() ?: return
        player.setVideoSurfaceHolder(holder)
        showPausedFrame(player)
        // It may still wait for the window since the last surface
        player.removeListener(backInWindow)
        player.addListener(backInWindow)
    }

    /**
     * On a new surface a paused player draws the frame after the one it stands on, so the picture would run ahead with
     * every move, and at the end there is no frame left to draw. A seek to where it already is does nothing, so this goes
     * one millisecond further.
     */
    private fun showPausedFrame(player: ExoPlayer) {
        if (player.playWhenReady || player.playbackState != Player.STATE_READY) return
        val position = player.currentPosition
        // The end itself would close the player
        val atEnd = player.duration != C.TIME_UNSET && position + 1 >= player.duration
        player.seekTo(if (atEnd) position - 1 else position + 1)
    }
}

/** A surface with a size, which the upscaling pipeline can't do without. A bare [Surface] doesn't tell its own. */
private class SizedHolder(private val surface: Surface, private var pixels: IntSize) : SurfaceHolder {
    private val callbacks = mutableListOf<SurfaceHolder.Callback>()

    fun resize(pixels: IntSize) {
        if (pixels == this.pixels) return
        this.pixels = pixels
        callbacks.toList().forEach { it.surfaceChanged(this, 0, pixels.width, pixels.height) }
    }

    override fun getSurface() = surface
    override fun getSurfaceFrame() = Rect(0, 0, pixels.width, pixels.height)
    override fun isCreating() = false

    override fun addCallback(callback: SurfaceHolder.Callback) {
        callbacks += callback
    }

    override fun removeCallback(callback: SurfaceHolder.Callback) {
        callbacks -= callback
    }

    @Deprecated("Deprecated in Java")
    override fun setType(type: Int) = Unit
    override fun setFixedSize(width: Int, height: Int) = Unit
    override fun setSizeFromLayout() = Unit
    override fun setFormat(format: Int) = Unit
    override fun setKeepScreenOn(screenOn: Boolean) = Unit
    override fun lockCanvas(): Canvas? = null
    override fun lockCanvas(dirty: Rect?): Canvas? = null
    override fun unlockCanvasAndPost(canvas: Canvas?) = Unit
}

/** The picture's shape from the selected video track; `player.videoSize` stays empty with upscaling. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
fun Tracks.videoAspectRatio(): Float? = groups
    .filter { it.type == C.TRACK_TYPE_VIDEO }
    .firstNotNullOfOrNull { group ->
        (0 until group.length).filter(group::isTrackSelected).firstNotNullOfOrNull { group.getTrackFormat(it).aspectRatio() }
    }

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
private fun Format.aspectRatio(): Float? {
    if (width <= 0 || height <= 0) return null
    val ratio = width * pixelWidthHeightRatio / height
    return if (rotationDegrees % 180 == 0) ratio else 1 / ratio
}

/** The largest size of this shape that fits inside. */
fun Size.fitted(aspectRatio: Float): Size =
    if (aspectRatio >= width / height) Size(width, width / aspectRatio) else Size(height * aspectRatio, height)
