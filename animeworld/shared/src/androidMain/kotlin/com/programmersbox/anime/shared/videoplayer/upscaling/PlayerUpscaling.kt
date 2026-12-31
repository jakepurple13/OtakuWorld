package com.programmersbox.anime.shared.videoplayer.upscaling

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.unit.IntSize
import androidx.media3.exoplayer.ExoPlayer
import com.programmersbox.anime.shared.videoplayer.PlayerHolder
import com.programmersbox.anime.shared.videoplayer.PlayerRequest
import com.programmersbox.anime.shared.videoplayer.UpscalingApplier
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * Keeps [exoPlayer] in the mode of [modes], for a picture of [outputSize] pixels.
 *
 * A new output size or HDR state reapplies the effects with no wipe; so does the first value (the stored setting). Only
 * a later pick goes to [onPick]. A player started Off has no pipeline: turning upscaling on rebuilds it from [request]
 * (a brief rebuffer, no wipe).
 *
 * @param onShown Gets the mode after every change but a pick.
 * @param onPick Has to call [UpscalingApplier.apply] itself. By default nothing covers the change.
 */
@Composable
internal fun PlayerUpscaling(
    exoPlayer: ExoPlayer,
    holder: PlayerHolder,
    applier: UpscalingApplier,
    modes: () -> Flow<Upscaling>,
    support: UpscalingSupport,
    outputSize: IntSize,
    hdr: Boolean,
    request: (Upscaling) -> PlayerRequest,
    onShown: suspend (Upscaling) -> Unit = {},
    onPick: suspend (Upscaling) -> Unit = { applier.apply(exoPlayer, it, outputSize, hdr) },
) {
    LaunchedEffect(exoPlayer, support, outputSize, hdr) {
        if (support == UpscalingSupport.None) return@LaunchedEffect
        val hasPipeline = holder.hasUpscalingPipeline
        var loaded = false
        modes()
            .map { it.effective(support) }
            .distinctUntilChanged()
            // A pick mid-wipe cancels the running wipe, which ends it at once.
            .collectLatest { mode ->
                // After a rebuild this effect still holds the released player until it restarts on the new one.
                if (holder.player !== exoPlayer) return@collectLatest
                val first = !loaded
                loaded = true
                when (upscalingSwitch(hasPipeline, mode, support, hdr)) {
                    UpscalingSwitch.Snap -> onShown(mode)
                    UpscalingSwitch.Rebuild -> {
                        onShown(mode)
                        // Media3 can't add effects mid-playback. The new player restarts this effect (it is keyed on
                        // the player), which then applies live.
                        holder.rebuild(request(mode))
                    }
                    UpscalingSwitch.Live -> if (first) {
                        applier.apply(exoPlayer, mode, outputSize, hdr)
                        onShown(mode)
                    } else {
                        onPick(mode)
                    }
                }
            }
    }
}
