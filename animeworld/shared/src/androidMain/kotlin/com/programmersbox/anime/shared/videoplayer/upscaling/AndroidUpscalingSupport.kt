package com.programmersbox.anime.shared.videoplayer.upscaling

import android.app.ActivityManager
import android.content.Context
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLExt
import android.opengl.GLES20
import androidx.media3.common.util.GlProgram
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async

/**
 * Which upscaling modes this device can run, probed once per process: an ES 3 context must
 * compile the FSR shaders; Anime4K also needs its own shaders to compile, ES 3.1 and a device
 * that is not low on RAM.
 */
object AndroidUpscalingSupport {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Volatile
    private var probe: Deferred<UpscalingSupport>? = null

    /** Starts the probe in the background without waiting, e.g. at app start; [get] then reuses it. */
    fun start(context: Context) {
        deferred(context)
    }

    suspend fun get(context: Context): UpscalingSupport = deferred(context).await()

    private fun deferred(context: Context): Deferred<UpscalingSupport> {
        val appContext = context.applicationContext ?: context
        return probe ?: synchronized(this) {
            probe ?: scope.async { probe(appContext) }.also { probe = it }
        }
    }

    private fun probe(context: Context): UpscalingSupport = try {
        val lowRam = context.getSystemService(ActivityManager::class.java)?.isLowRamDevice ?: true
        val shaders = compileShadersAndReadGlVersion()
        upscalingSupportFor(shaders.glVersion, lowRam, shaders.anime4kCompiled)
    } catch (_: Throwable) {
        // Any EGL, GL or linkage failure means the device can't be trusted with the effects.
        UpscalingSupport.None
    }
}

private val GL_VERSION_REGEX = Regex("""OpenGL ES (\d+)\.(\d+)""")

/**
 * Support for a device reporting [glVersion] (GL_VERSION, `null` when the probe failed) whose
 * FSR shaders compiled; [anime4kCompiled] says whether the Anime4K ones did too.
 */
internal fun upscalingSupportFor(glVersion: String?, lowRam: Boolean, anime4kCompiled: Boolean = true): UpscalingSupport {
    val match = glVersion?.let { GL_VERSION_REGEX.find(it) } ?: return UpscalingSupport.None
    val major = match.groupValues[1].toInt()
    val minor = match.groupValues[2].toInt()
    return when {
        major < 3 -> UpscalingSupport.None
        !anime4kCompiled || lowRam || (major == 3 && minor < 1) -> UpscalingSupport.FsrOnly
        else -> UpscalingSupport.Full
    }
}

private class ShaderProbe(val glVersion: String?, val anime4kCompiled: Boolean)

private val FSR_PASSES = setOf(UpscalePass.Easu, UpscalePass.Rcas)

/**
 * Makes a 1x1 pbuffer ES 3 context, compiles every upscaling shader in it and returns
 * GL_VERSION. Throws when any step up to and including the FSR shaders fails; an Anime4K shader
 * failing only clears [ShaderProbe.anime4kCompiled], so FSR stays available.
 */
@androidx.annotation.OptIn(UnstableApi::class)
private fun compileShadersAndReadGlVersion(): ShaderProbe {
    val display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
    check(display != EGL14.EGL_NO_DISPLAY) { "No EGL display" }
    val version = IntArray(2)
    check(EGL14.eglInitialize(display, version, 0, version, 1)) { "eglInitialize failed" }

    val configAttribs = intArrayOf(
        EGL14.EGL_RENDERABLE_TYPE, EGLExt.EGL_OPENGL_ES3_BIT_KHR,
        EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT,
        EGL14.EGL_RED_SIZE, 8,
        EGL14.EGL_GREEN_SIZE, 8,
        EGL14.EGL_BLUE_SIZE, 8,
        EGL14.EGL_ALPHA_SIZE, 8,
        EGL14.EGL_NONE,
    )
    val configs = arrayOfNulls<EGLConfig>(1)
    val count = IntArray(1)
    check(EGL14.eglChooseConfig(display, configAttribs, 0, configs, 0, 1, count, 0) && count[0] > 0) {
        "No ES 3 EGL config"
    }
    val config = checkNotNull(configs[0])

    val context = EGL14.eglCreateContext(
        display,
        config,
        EGL14.EGL_NO_CONTEXT,
        intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE),
        0,
    )
    check(context != EGL14.EGL_NO_CONTEXT) { "No ES 3 context" }
    val surface = EGL14.eglCreatePbufferSurface(
        display,
        config,
        intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE),
        0,
    )
    try {
        check(surface != EGL14.EGL_NO_SURFACE) { "No pbuffer surface" }
        check(EGL14.eglMakeCurrent(display, surface, surface, context)) { "eglMakeCurrent failed" }
        val (fsr, anime4k) = UpscalePass.entries.partition { it in FSR_PASSES }
        fsr.forEach { GlProgram(UPSCALE_VERTEX_GLSL, it.fragmentShader).delete() }
        val anime4kCompiled = runCatching {
            anime4k.forEach { GlProgram(UPSCALE_VERTEX_GLSL, it.fragmentShader).delete() }
        }.isSuccess
        return ShaderProbe(GLES20.glGetString(GLES20.GL_VERSION), anime4kCompiled)
    } finally {
        EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
        if (surface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display, surface)
        EGL14.eglDestroyContext(display, context)
        // The default display is shared with the player's own contexts, so it is not terminated.
    }
}
