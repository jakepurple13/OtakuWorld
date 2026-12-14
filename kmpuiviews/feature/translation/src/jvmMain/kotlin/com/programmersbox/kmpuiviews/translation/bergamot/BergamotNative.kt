package com.programmersbox.kmpuiviews.translation.bergamot

import java.io.File

/** Seam over the JNI calls, so tests run without the library. */
interface BergamotNativeApi {
    /** `System.load`; throws [UnsatisfiedLinkError] when the library can't be loaded. */
    fun load(library: File)
    fun loadModel(yamlConfig: String): Long
    fun translate(handle: Long, text: String): String
    fun freeModel(handle: Long)
}

/**
 * The JNI entry points of `native/bergamot-jni/bergamot_jni.cpp`. Errors throw [IllegalStateException];
 * `freeModel(0)` and unknown handles are no-ops.
 */
object BergamotNative {
    @JvmStatic
    external fun loadModel(yamlConfig: String): Long

    @JvmStatic
    external fun translate(handle: Long, text: String): String

    @JvmStatic
    external fun freeModel(handle: Long)
}

/** [BergamotNativeApi] backed by the real library. */
object JniBergamotNative : BergamotNativeApi {
    private var loaded: File? = null

    /**
     * A JVM binds [BergamotNative] to the first library it loads, so once one is loaded this run it stays in use
     * (same API); a newer library is picked up next launch.
     */
    @Synchronized
    override fun load(library: File) {
        if (loaded != null) return
        System.load(library.absolutePath)
        loaded = library
    }

    override fun loadModel(yamlConfig: String): Long = BergamotNative.loadModel(yamlConfig)
    override fun translate(handle: Long, text: String): String = BergamotNative.translate(handle, text)
    override fun freeModel(handle: Long) = BergamotNative.freeModel(handle)
}
