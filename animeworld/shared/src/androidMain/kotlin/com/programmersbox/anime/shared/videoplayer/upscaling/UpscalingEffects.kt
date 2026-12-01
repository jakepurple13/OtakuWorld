package com.programmersbox.anime.shared.videoplayer.upscaling

import android.content.Context
import android.opengl.GLES20
import androidx.media3.common.Effect
import androidx.media3.common.VideoFrameProcessingException
import androidx.media3.common.util.GlProgram
import androidx.media3.common.util.GlUtil
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BaseGlShaderProgram
import androidx.media3.effect.GlEffect
import androidx.media3.effect.GlShaderProgram
import kotlin.math.min

/** One GL pass of an upscaling chain. [Easu] and [Scale] change the frame size; the rest keep it. */
internal enum class UpscalePass(val fragmentShader: String) {
    Easu(EASU_GLSL),
    Rcas(RCAS_GLSL),
    Scale(ANIME4K_SCALE_GLSL),
    Luma(ANIME4K_LUMA_GLSL),
    PushColor(ANIME4K_PUSH_COLOR_GLSL),
    Gradient(ANIME4K_GRADIENT_GLSL),
    PushGradient(ANIME4K_PUSH_GRADIENT_GLSL),
}

/** Output size of [pass] for an [inputW] x [inputH] frame on a [screenW] x [screenH] screen. */
internal fun passOutputSize(pass: UpscalePass, inputW: Int, inputH: Int, screenW: Int, screenH: Int): Pair<Int, Int> =
    when (pass) {
        UpscalePass.Easu, UpscalePass.Scale -> upscaleTarget(inputW, inputH, screenW, screenH)
        else -> inputW to inputH
    }

/** Media3 effects that upscale video for a [screenW] x [screenH] view with [mode]. */
fun upscalingEffects(mode: Upscaling, screenW: Int, screenH: Int): List<Effect> = when (mode) {
    Upscaling.Off -> emptyList()
    Upscaling.Fsr -> listOf(UpscalePass.Easu, UpscalePass.Rcas).map { UpscaleEffect(it, screenW, screenH, null) }
    Upscaling.Anime4k -> {
        val scale = Anime4kScale()
        listOf(UpscalePass.Scale, UpscalePass.Luma, UpscalePass.PushColor, UpscalePass.Gradient, UpscalePass.PushGradient)
            .map { UpscaleEffect(it, screenW, screenH, scale) }
    }
}

/**
 * The Anime4K push strengths depend on the scale factor, which only the [UpscalePass.Scale] pass
 * sees. It records it here in configure (called in chain order on the GL thread) and the push
 * passes read it when drawing.
 */
private class Anime4kScale {
    @Volatile
    var value = 1f
}

@androidx.annotation.OptIn(UnstableApi::class)
private class UpscaleEffect(
    private val pass: UpscalePass,
    private val screenW: Int,
    private val screenH: Int,
    private val scale: Anime4kScale?,
) : GlEffect {
    override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram =
        UpscaleShaderProgram(pass, screenW, screenH, scale)
}

@androidx.annotation.OptIn(UnstableApi::class)
private class UpscaleShaderProgram(
    private val pass: UpscalePass,
    private val screenW: Int,
    private val screenH: Int,
    private val scale: Anime4kScale?,
) : BaseGlShaderProgram(/* useHighPrecisionColorComponents = */ false, /* texturePoolCapacity = */ 1) {
    private val program: GlProgram = try {
        GlProgram(UPSCALE_VERTEX_GLSL, pass.fragmentShader).apply {
            setBufferAttribute(
                "aFramePosition",
                GlUtil.getNormalizedCoordinateBounds(),
                GlUtil.HOMOGENEOUS_COORDINATE_VECTOR_SIZE,
            )
        }
    } catch (e: GlUtil.GlException) {
        throw VideoFrameProcessingException(e)
    }

    private var inputSize = floatArrayOf(0f, 0f)
    private var outputSize = floatArrayOf(0f, 0f)

    override fun configure(inputWidth: Int, inputHeight: Int): Size {
        val (outW, outH) = passOutputSize(pass, inputWidth, inputHeight, screenW, screenH)
        inputSize = floatArrayOf(inputWidth.toFloat(), inputHeight.toFloat())
        outputSize = floatArrayOf(outW.toFloat(), outH.toFloat())
        if (pass == UpscalePass.Scale && inputWidth > 0) scale?.value = outW.toFloat() / inputWidth
        return Size(outW, outH)
    }

    override fun drawFrame(inputTexId: Int, presentationTimeUs: Long) {
        try {
            program.use()
            program.setSamplerTexIdUniform("uTexSampler", inputTexId, 0)
            // Uniforms a pass does not use are compiled out, hence IfPresent.
            program.setFloatsUniformIfPresent("uInputSize", inputSize)
            program.setFloatsUniformIfPresent("uOutputSize", outputSize)
            val factor = scale?.value ?: 1f
            when (pass) {
                UpscalePass.PushColor -> program.setFloatUniform("uStrength", min(factor / 6f, 1f))
                UpscalePass.PushGradient -> program.setFloatUniform("uStrength", min(factor / 2f, 1f))
                else -> Unit
            }
            program.bindAttributesAndUniforms()
            // Alpha carries data between Anime4K passes, so it must be written as is.
            GLES20.glDisable(GLES20.GL_BLEND)
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
            GlUtil.checkGlError()
        } catch (e: GlUtil.GlException) {
            throw VideoFrameProcessingException(e, presentationTimeUs)
        }
    }

    override fun release() {
        super.release()
        try {
            program.delete()
        } catch (e: GlUtil.GlException) {
            throw VideoFrameProcessingException(e)
        }
    }
}
