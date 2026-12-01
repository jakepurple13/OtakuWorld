package com.programmersbox.anime.shared.videoplayer.upscaling

/**
 * Whether a player showing [mode] needs the Media3 effects pipeline. Off, unsupported devices and
 * HDR video play the normal way, so they cost nothing.
 */
internal fun needsPipeline(mode: Upscaling, support: UpscalingSupport, hdr: Boolean): Boolean =
    mode != Upscaling.Off && support != UpscalingSupport.None && !hdr

/** How the Android player shows a change to the effective upscaling mode. */
internal enum class UpscalingSwitch {
    /** The player has the effects pipeline: set the new effects on it (with the wipe when picked). */
    Live,

    /** No pipeline yet and the new mode needs one: rebuild the player at the same position. */
    Rebuild,

    /** No pipeline and none needed: nothing to apply, only the shown mode changes. */
    Snap,
}

/**
 * [hasPipeline] is whether the current player was built with effects set before prepare();
 * Media3 can only change effects mid-playback on such a player.
 */
internal fun upscalingSwitch(hasPipeline: Boolean, to: Upscaling, support: UpscalingSupport, hdr: Boolean): UpscalingSwitch = when {
    hasPipeline -> UpscalingSwitch.Live
    needsPipeline(to, support, hdr) -> UpscalingSwitch.Rebuild
    else -> UpscalingSwitch.Snap
}
