/*
 * Copyright 2026 finnuen (LemonMTL), Apache-2.0.
 * Modified for OtakuWorld: the per-detector session setup of LemonMTL's
 * ai/AnimeTextDetector.kt and ai/BubbleDetector.kt, shared as one cache.
 */
package com.programmersbox.manga.pagetranslate.onnx

import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import com.programmersbox.manga.pagetranslate.models.ModelFile
import java.io.File
import kotlin.math.min

/** One [OrtEnvironment] and a lazily created [OrtSession] per model file. */
class OnnxSessions(private val modelPath: (ModelFile) -> String) : AutoCloseable {

    // Lazy: loading ONNX Runtime's native library waits for the first page, not the reader opening.
    val environment: OrtEnvironment by lazy { OrtEnvironment.getEnvironment() }

    private val threads = min(4, Runtime.getRuntime().availableProcessors()).coerceAtLeast(1)
    private val sessions = HashMap<String, OrtSession>()

    fun session(file: ModelFile): OrtSession = synchronized(sessions) {
        sessions.getOrPut(file.name) {
            OrtSession.SessionOptions().use { options ->
                options.setIntraOpNumThreads(threads)
                options.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
                environment.createSession(modelPath(file), options)
            }
        }
    }

    /** A non-ONNX model file (a vocabulary or dictionary), read as UTF-8 text. */
    fun text(file: ModelFile): String = File(modelPath(file)).readText()

    override fun close() = synchronized(sessions) {
        sessions.values.forEach { runCatching { it.close() } }
        sessions.clear()
    }
}
