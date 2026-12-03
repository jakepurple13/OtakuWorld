package com.programmersbox.anime.shared.videoplayer.upscaling

import org.jetbrains.skiko.GraphicsApi

/** Upscaling needs a GPU backend; software rendering (or no window yet) runs nothing. */
fun desktopUpscalingSupport(api: GraphicsApi?): UpscalingSupport = when (api) {
    null, GraphicsApi.SOFTWARE_FAST, GraphicsApi.SOFTWARE_COMPAT -> UpscalingSupport.None
    else -> UpscalingSupport.Full
}

/** Tao windows always render on the GPU (Metal, Direct3D or OpenGL) and expose no render API, so infer it from the OS. */
fun taoGraphicsApi(): GraphicsApi {
    val os = System.getProperty("os.name").orEmpty().lowercase()
    return when {
        "mac" in os -> GraphicsApi.METAL
        "win" in os -> GraphicsApi.DIRECT3D
        else -> GraphicsApi.OPENGL
    }
}
