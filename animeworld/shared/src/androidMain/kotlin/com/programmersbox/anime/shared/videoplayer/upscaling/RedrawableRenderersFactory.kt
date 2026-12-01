package com.programmersbox.anime.shared.videoplayer.upscaling

import android.content.Context
import android.os.Handler
import androidx.annotation.OptIn
import androidx.media3.common.VideoFrameProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.video.MediaCodecVideoRenderer
import androidx.media3.exoplayer.video.PlaybackVideoGraphWrapper
import androidx.media3.exoplayer.video.VideoFrameReleaseControl
import androidx.media3.exoplayer.video.VideoRendererEventListener

// DefaultRenderersFactory's own default, mirrored so the swapped renderer drops late input the same way.
private const val LATE_THRESHOLD_TO_DROP_INPUT_US = 15_000L

/**
 * The default renderers, except the MediaCodec video renderer keeps the last frame in its effects
 * pipeline. Without that cache, `setVideoEffects(VideoFrameProcessor.REDRAW)` throws on the
 * playback thread ("Replaying when enableReplayableCache is set to false").
 */
@OptIn(UnstableApi::class)
internal class RedrawableRenderersFactory(context: Context) : DefaultRenderersFactory(context) {
    override fun buildVideoRenderers(
        context: Context,
        extensionRendererMode: Int,
        mediaCodecSelector: MediaCodecSelector,
        enableDecoderFallback: Boolean,
        eventHandler: Handler,
        eventListener: VideoRendererEventListener,
        allowedVideoJoiningTimeMs: Long,
        out: ArrayList<Renderer>,
    ) {
        val first = out.size
        super.buildVideoRenderers(
            context, extensionRendererMode, mediaCodecSelector, enableDecoderFallback,
            eventHandler, eventListener, allowedVideoJoiningTimeMs, out,
        )
        // The super call adds its MediaCodec renderer first, then any extension renderers.
        if (out.getOrNull(first) !is MediaCodecVideoRenderer) return
        out[first] = RedrawableVideoRenderer(
            MediaCodecVideoRenderer.Builder(context)
                .setCodecAdapterFactory(codecAdapterFactory)
                .setMediaCodecSelector(mediaCodecSelector)
                .setAllowedJoiningTimeMs(allowedVideoJoiningTimeMs)
                .setEnableDecoderFallback(enableDecoderFallback)
                .setEventHandler(eventHandler)
                .setEventListener(eventListener)
                .setMaxDroppedFramesToNotify(MAX_DROPPED_VIDEO_FRAME_COUNT_TO_NOTIFY)
                .experimentalSetLateThresholdToDropDecoderInputUs(LATE_THRESHOLD_TO_DROP_INPUT_US)
        )
    }
}

@OptIn(UnstableApi::class)
private class RedrawableVideoRenderer(builder: Builder) : MediaCodecVideoRenderer(builder) {
    // Same as the default implementation, plus the replayable cache.
    override fun createPlaybackVideoGraphWrapper(context: Context, videoFrameReleaseControl: VideoFrameReleaseControl): PlaybackVideoGraphWrapper =
        PlaybackVideoGraphWrapper.Builder(context, videoFrameReleaseControl)
            .setEnablePlaylistMode(true)
            .experimentalSetLateThresholdToDropInputUs(LATE_THRESHOLD_TO_DROP_INPUT_US)
            .setClock(clock)
            .setEnableReplayableCache(true)
            .build()
}

/**
 * While paused, redraws the last frame with the effects just set; playing, the next decoded frame
 * shows them anyway. Only valid on a player built with [RedrawableRenderersFactory]. The redrawn
 * frame also reaches the player's VideoFrameMetadataListener, like a decoded one.
 */
@OptIn(UnstableApi::class)
internal fun ExoPlayer.redrawIfPaused() {
    if (!isPlaying) setVideoEffects(VideoFrameProcessor.REDRAW)
}
