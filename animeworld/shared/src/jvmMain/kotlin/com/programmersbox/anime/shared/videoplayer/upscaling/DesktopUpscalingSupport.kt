package com.programmersbox.anime.shared.videoplayer.upscaling

import org.jetbrains.skiko.GraphicsApi

/** Upscaling needs a GPU backend; software rendering (or no window yet) runs nothing. */
fun desktopUpscalingSupport(api: GraphicsApi?): UpscalingSupport = when (api) {
    null, GraphicsApi.SOFTWARE_FAST, GraphicsApi.SOFTWARE_COMPAT -> UpscalingSupport.None
    else -> UpscalingSupport.Full
}
