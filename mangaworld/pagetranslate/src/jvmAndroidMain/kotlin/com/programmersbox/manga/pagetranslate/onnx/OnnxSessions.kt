/*
 * Copyright 2026 finnuen (LemonMTL), Apache-2.0.
 * Modified for OtakuWorld: the per-detector session setup of LemonMTL's
 * ai/AnimeTextDetector.kt and ai/BubbleDetector.kt, shared as one cache.
 */
package com.programmersbox.manga.pagetranslate.onnx

import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import com.programmersbox.manga.pagetranslate.PageTranslationUnsupported
import com.programmersbox.manga.pagetranslate.models.ModelFile
import java.io.File
import java.util.concurrent.locks.ReentrantReadWriteLock
import kotlin.concurrent.read
import kotlin.concurrent.write
import kotlin.math.min

/**
 * One [OrtEnvironment] and a lazily created [OrtSession] per model file.
 *
 * ONNX Runtime's native library loads on first use, not when the reader opens. If it can't
 * load on this device, the [LinkageError] becomes a [PageTranslationUnsupported] here, now and on
 * every later call, so a page fails like any other stage error instead of crashing the app.
 */
class OnnxSessions internal constructor(
    private val loadEnvironment: () -> OrtEnvironment,
    private val modelPath: (ModelFile) -> String,
) : AutoCloseable {

    constructor(modelPath: (ModelFile) -> String) : this({ OrtEnvironment.getEnvironment() }, modelPath)

    private val lock = Any()
    private var loaded: OrtEnvironment? = null
    private var loadFailure: Throwable? = null

    val environment: OrtEnvironment
        get() = synchronized(lock) {
            loaded ?: run {
                loadFailure?.let { throw unsupported(it) }
                native { loadEnvironment() }.also { loaded = it }
            }
        }

    private val threads = min(4, Runtime.getRuntime().availableProcessors()).coerceAtLeast(1)
    private val sessions = HashMap<String, OrtSession>()

    /** Runs hold the read lock, [evict] and [close] the write lock: a session is never closed mid-run. */
    @PublishedApi
    internal val inUse = ReentrantReadWriteLock()

    fun session(file: ModelFile): OrtSession = synchronized(sessions) {
        sessions.getOrPut(file.name) {
            val env = environment
            native {
                OrtSession.SessionOptions().use { options ->
                    options.setIntraOpNumThreads(threads)
                    options.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
                    env.createSession(modelPath(file), options)
                }
            }
        }
    }

    /**
     * Runs [block] on [file]'s session; [evict] and [close] wait until it returns. Every
     * `OrtSession.run` goes through here. [block] must not suspend.
     */
    inline fun <T> withSession(file: ModelFile, block: (OrtSession) -> T): T = inUse.read { block(session(file)) }

    /**
     * Closes and forgets [file]'s session, if open, after any run on it finishes (blocking: call off
     * the main thread); the next use opens it again.
     */
    fun evict(file: ModelFile) = inUse.write {
        synchronized(sessions) { sessions.remove(file.name) }?.let { runCatching { it.close() } }
        Unit
    }

    /**
     * [evict]s [files] and runs [then] (deleting them) under one write lock, so no run can open a
     * session on a file between its evict and its delete. Blocking: call off the main thread.
     */
    fun evictThen(files: List<ModelFile>, then: () -> Unit) = inUse.write {
        files.forEach(::evict)
        then()
    }

    /** Runs [block], remembering a native-load failure and rethrowing it as an exception. */
    private inline fun <T> native(block: () -> T): T =
        try {
            block()
        } catch (e: LinkageError) { // UnsatisfiedLinkError, ExceptionInInitializerError, NoClassDefFoundError
            synchronized(lock) { if (loadFailure == null) loadFailure = e }
            throw unsupported(e)
        }

    private fun unsupported(cause: Throwable) =
        PageTranslationUnsupported("Page translation isn't supported on this device", cause)

    /** A non-ONNX model file (a vocabulary or dictionary), read as UTF-8 text. */
    fun text(file: ModelFile): String = File(modelPath(file)).readText()

    override fun close() = inUse.write {
        synchronized(sessions) {
            sessions.values.forEach { runCatching { it.close() } }
            sessions.clear()
        }
    }
}
