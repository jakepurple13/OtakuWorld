package com.programmersbox.anime.shared.videoplayer.upscaling

import org.jetbrains.skia.FilterTileMode
import org.jetbrains.skia.FilterMipmap
import org.jetbrains.skia.FilterMode
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageFilter
import org.jetbrains.skia.MipmapMode
import org.jetbrains.skia.Paint
import org.jetbrains.skia.Rect
import org.jetbrains.skia.RuntimeEffect
import org.jetbrains.skia.RuntimeShaderBuilder
import org.jetbrains.skia.Shader
import org.jetbrains.skia.Surface
import kotlin.math.min

/**
 * Skia side of desktop upscaling. A frame is drawn with [baseShader] (or bilinear when it is
 * `null`) and then [postFilter] runs over the scaled pixels.
 */
object DesktopUpscaler {
    /** RCAS sharpness in stops below maximum (FsrRcasCon), as a linear multiplier. */
    private val rcasSharpness = Math.pow(2.0, -0.2).toFloat()

    private val easu by lazy { RuntimeEffect.makeForShader(EASU_SKSL) }
    private val rcas by lazy { RuntimeEffect.makeForShader(RCAS_SKSL) }
    private val pushColor by lazy { RuntimeEffect.makeForShader(ANIME4K_PUSH_COLOR_SKSL) }
    private val gradient by lazy { RuntimeEffect.makeForShader(ANIME4K_GRADIENT_SKSL) }
    private val pushGradient by lazy { RuntimeEffect.makeForShader(ANIME4K_PUSH_GRADIENT_SKSL) }

    private val nearest = FilterMipmap(FilterMode.NEAREST, MipmapMode.NONE)
    private val linear = FilterMipmap(FilterMode.LINEAR, MipmapMode.NONE)

    /** Compiles every effect now, so a broken shader fails here and not mid-playback. */
    fun warmUp() {
        easu; rcas; pushColor; gradient; pushGradient
    }

    /** EASU for [Upscaling.Fsr], sampling [image] at its own resolution and mapped onto [dst]; `null` otherwise. */
    fun baseShader(mode: Upscaling, image: Image, dst: Rect): Shader? {
        if (mode != Upscaling.Fsr) return null
        val scaleX = image.width / dst.width
        val scaleY = image.height / dst.height
        // Skia ref-counts the child and builder, so closing them here only drops this side's refs.
        return image.makeShader(FilterTileMode.CLAMP, FilterTileMode.CLAMP, nearest).use { child ->
            RuntimeShaderBuilder(easu).use { builder ->
                builder.child("image", child)
                builder.uniform("con0", scaleX, scaleY, 0.5f * scaleX - 0.5f, 0.5f * scaleY - 0.5f)
                builder.uniform("dstOrigin", dst.left, dst.top)
                builder.makeShader()
            }
        }
    }

    /** Filter over the scaled frame: RCAS for FSR, the Anime4K chain for Anime4K. [scale] = dst width / src width. */
    fun postFilter(mode: Upscaling, scale: Float): ImageFilter? = when (mode) {
        Upscaling.Off -> null
        Upscaling.Fsr -> ImageFilter.makeRuntimeShader(
            RuntimeShaderBuilder(rcas).apply { uniform("sharpness", rcasSharpness) },
            "content",
            null,
        )

        Upscaling.Anime4k -> {
            val pushed = ImageFilter.makeRuntimeShader(
                RuntimeShaderBuilder(pushColor).apply { uniform("strength", min(scale / 6f, 1f)) },
                "content",
                null,
            )
            val grad = ImageFilter.makeRuntimeShader(RuntimeShaderBuilder(gradient), "content", pushed)
            ImageFilter.makeRuntimeShader(
                RuntimeShaderBuilder(pushGradient).apply { uniform("strength", min(scale / 2f, 1f)) },
                arrayOf("content", "grad"),
                arrayOf(pushed, grad),
            )
        }
    }

    /** Draws [src] upscaled with [mode] onto a [dstW] x [dstH] raster image. */
    fun render(mode: Upscaling, src: Image, dstW: Int, dstH: Int): Image {
        val surface = Surface.makeRasterN32Premul(dstW, dstH)
        val dst = Rect.makeWH(dstW.toFloat(), dstH.toFloat())
        val paint = Paint().apply { imageFilter = postFilter(mode, dstW.toFloat() / src.width) }
        val base = baseShader(mode, src, dst)
        if (base != null) {
            paint.shader = base
            surface.canvas.drawRect(dst, paint)
        } else {
            surface.canvas.drawImageRect(
                src,
                Rect.makeWH(src.width.toFloat(), src.height.toFloat()),
                dst,
                linear,
                paint,
                true,
            )
        }
        return surface.makeImageSnapshot()
    }
}
