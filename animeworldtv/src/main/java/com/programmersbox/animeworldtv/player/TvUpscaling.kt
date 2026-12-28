package com.programmersbox.animeworldtv.player

import android.view.SurfaceView
import androidx.annotation.OptIn
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlaybackException
import com.programmersbox.anime.shared.videoplayer.upscaling.Upscaling
import com.programmersbox.anime.shared.videoplayer.upscaling.UpscalingSupport

/** Finds out what the GPU of this TV can do. That takes a moment, so ask only when something needs to know. */
fun interface UpscalingProbe {
    suspend fun support(): UpscalingSupport
}

/** What a mode does and costs. The shared text is about phones. */
internal val Upscaling.tvDetail: String
    get() = when (this) {
        Upscaling.Off -> "The picture as it is. Costs nothing."
        Upscaling.Fsr -> "Light. Sharper edges on any video."
        Upscaling.Anime4k -> "Heavy. Sharper anime lines. May stutter on slower TVs."
    }

/** Whether it came from showing the video, which can work without the effects. */
@OptIn(UnstableApi::class)
internal fun PlaybackException.isFromVideo(): Boolean = when (errorCode) {
    PlaybackException.ERROR_CODE_VIDEO_FRAME_PROCESSOR_INIT_FAILED, PlaybackException.ERROR_CODE_VIDEO_FRAME_PROCESSING_FAILED -> true
    // Some decoders can only draw on the screen, and not for effects
    else -> this is ExoPlaybackException && type == ExoPlaybackException.TYPE_RENDERER && MimeTypes.isVideo(rendererFormat?.sampleMimeType)
}

/**
 * [player] with a surface of exactly the size that its effects make. The screen then scales that to the view.
 *
 * Otherwise the surface has as many pixels as the view in the UI, which a 4K TV often draws at 1080p. Media3 would shrink
 * the picture to that, and put bars around one that is stretched.
 */
@OptIn(UnstableApi::class)
internal class UpscaledSurface(player: Player) : ForwardingPlayer(player) {
    private var view: SurfaceView? = null
    private val listener = object : Player.Listener {
        override fun onVideoSizeChanged(videoSize: VideoSize) = fit(videoSize)
    }

    override fun setVideoSurfaceView(surfaceView: SurfaceView?) {
        view = surfaceView
        removeListener(listener)
        addListener(listener)
        fit(videoSize)
        super.setVideoSurfaceView(surfaceView)
    }

    override fun clearVideoSurfaceView(surfaceView: SurfaceView?) {
        view = null
        removeListener(listener)
        surfaceView?.holder?.setSizeFromLayout()
        super.clearVideoSurfaceView(surfaceView)
    }

    /** With effects the player tells the size after them. */
    private fun fit(size: VideoSize) {
        if (size.width > 0 && size.height > 0) view?.holder?.setFixedSize(size.width, size.height)
    }
}
