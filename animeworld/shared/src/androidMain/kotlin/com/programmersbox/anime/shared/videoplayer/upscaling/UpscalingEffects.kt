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

/**
 * The passes the chain runs for [mode]. Every list starts with a scaling pass, so all modes end
 * at the same size and switching never changes the chain's output size. Off is the plain
 * bilinear scale, which is what the display would do anyway.
 */
internal fun upscalePasses(mode: Upscaling): List<UpscalePass> = when (mode) {
    Upscaling.Off -> listOf(UpscalePass.Scale)
    Upscaling.Fsr -> listOf(UpscalePass.Easu, UpscalePass.Rcas)
    Upscaling.Anime4k -> listOf(UpscalePass.Scale, UpscalePass.Luma, UpscalePass.PushColor, UpscalePass.Gradient, UpscalePass.PushGradient)
}

/** The mode the installed chain draws, read on the GL thread every frame; set from the main thread. */
class UpscalingModeHolder(initial: Upscaling) {
    @Volatile
    var mode: Upscaling = initial
}

/**
 * Media3 effects that upscale video for a [screenW] x [screenH] view with whatever mode [mode]
 * holds. The list stays the same for every mode: changing effects would register a new input
 * stream, which clears Media3's replayable frame cache, so a paused player could no longer redraw
 * its frame with the new mode (VideoFrameProcessor.REDRAW).
 */
fun upscalingEffects(mode: UpscalingModeHolder, screenW: Int, screenH: Int): List<Effect> =
    listOf(UpscaleChainEffect(mode, screenW, screenH))

@androidx.annotation.OptIn(UnstableApi::class)
private class UpscaleChainEffect(
    private val mode: UpscalingModeHolder,
    private val screenW: Int,
    private val screenH: Int,
) : GlEffect {
    override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram =
        UpscaleChainShaderProgram(mode, screenW, screenH)
}

/**
 * Runs [upscalePasses] for the current mode in one shader program. Passes before the last draw
 * into two ping-pong textures at the output size; the last draws into Media3's output texture.
 * Programs compile on first use, so a device that can't run Anime4K never compiles it.
 */
@androidx.annotation.OptIn(UnstableApi::class)
private class UpscaleChainShaderProgram(
    private val mode: UpscalingModeHolder,
    private val screenW: Int,
    private val screenH: Int,
) : BaseGlShaderProgram(/* useHighPrecisionColorComponents = */ false, /* texturePoolCapacity = */ 1) {
    private val programs = HashMap<UpscalePass, GlProgram>()
    private var inputW = 0
    private var inputH = 0
    private var outputW = 0
    private var outputH = 0

    // Ping-pong textures and their framebuffers, at the output size.
    private val textures = IntArray(2)
    private val fbos = IntArray(2)

    override fun configure(inputWidth: Int, inputHeight: Int): Size {
        // Every chain starts with a scaling pass, so this is the output size of all of them.
        val (outW, outH) = passOutputSize(UpscalePass.Scale, inputWidth, inputHeight, screenW, screenH)
        inputW = inputWidth
        inputH = inputHeight
        if (outW != outputW || outH != outputH) {
            deleteTargets()
            outputW = outW
            outputH = outH
            if (outW > 0 && outH > 0) {
                try {
                    for (i in 0..1) {
                        textures[i] = GlUtil.createTexture(outW, outH, /* useHighPrecisionColorComponents = */ false)
                        fbos[i] = GlUtil.createFboForTexture(textures[i])
                    }
                } catch (e: GlUtil.GlException) {
                    throw VideoFrameProcessingException(e)
                }
            }
        }
        return Size(outW, outH)
    }

    override fun drawFrame(inputTexId: Int, presentationTimeUs: Long) {
        if (outputW <= 0 || outputH <= 0) return
        try {
            // Media3 focused its output framebuffer before calling this; the last pass draws there.
            val output = IntArray(1)
            GLES20.glGetIntegerv(GLES20.GL_FRAMEBUFFER_BINDING, output, 0)
            val passes = upscalePasses(mode.mode)
            // The Anime4K push strengths depend on the scale factor.
            val factor = if (inputW > 0) outputW.toFloat() / inputW else 1f
            var source = inputTexId
            var sourceW = inputW
            var sourceH = inputH
            passes.forEachIndexed { index, pass ->
                val (passW, passH) = passOutputSize(pass, sourceW, sourceH, screenW, screenH)
                val last = index == passes.lastIndex
                val target = index % 2
                GlUtil.focusFramebufferUsingCurrentContext(if (last) output[0] else fbos[target], passW, passH)
                draw(pass, source, sourceW, sourceH, passW, passH, factor)
                source = textures[target]
                sourceW = passW
                sourceH = passH
            }
        } catch (e: GlUtil.GlException) {
            throw VideoFrameProcessingException(e, presentationTimeUs)
        }
    }

    private fun draw(pass: UpscalePass, texId: Int, inW: Int, inH: Int, outW: Int, outH: Int, factor: Float) {
        val program = programs.getOrPut(pass) {
            GlProgram(UPSCALE_VERTEX_GLSL, pass.fragmentShader).apply {
                setBufferAttribute(
                    "aFramePosition",
                    GlUtil.getNormalizedCoordinateBounds(),
                    GlUtil.HOMOGENEOUS_COORDINATE_VECTOR_SIZE,
                )
            }
        }
        program.use()
        program.setSamplerTexIdUniform("uTexSampler", texId, 0)
        // Uniforms a pass does not use are compiled out, hence IfPresent.
        program.setFloatsUniformIfPresent("uInputSize", floatArrayOf(inW.toFloat(), inH.toFloat()))
        program.setFloatsUniformIfPresent("uOutputSize", floatArrayOf(outW.toFloat(), outH.toFloat()))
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
    }

    private fun deleteTargets() {
        try {
            for (i in 0..1) {
                if (fbos[i] != 0) GlUtil.deleteFbo(fbos[i])
                if (textures[i] != 0) GlUtil.deleteTexture(textures[i])
                fbos[i] = 0
                textures[i] = 0
            }
        } catch (e: GlUtil.GlException) {
            throw VideoFrameProcessingException(e)
        }
    }

    override fun release() {
        super.release()
        deleteTargets()
        try {
            programs.values.forEach { it.delete() }
            programs.clear()
        } catch (e: GlUtil.GlException) {
            throw VideoFrameProcessingException(e)
        }
    }
}
