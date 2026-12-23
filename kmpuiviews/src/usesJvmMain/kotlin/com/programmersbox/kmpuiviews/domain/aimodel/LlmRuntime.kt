package com.programmersbox.kmpuiviews.domain.aimodel

import kotlinx.coroutines.flow.Flow
import java.io.File

/** Loads model files. An interface because LiteRT-LM's classes need a newer Java than the unit tests run on. */
interface LlmRuntime {
    /**
     * Loads [file] in fast mode (GPU) or slower mode (CPU). Throws when it cannot start, and then leaves
     * nothing loaded. The same goes for a cancelled caller.
     */
    suspend fun open(file: File, fast: Boolean): LlmSession
}

/** A loaded model. */
interface LlmSession {
    /**
     * Answers one prompt, with no memory of earlier ones, as text deltas. A cancelled collection returns
     * only after the model has stopped, so [close] is safe right after it.
     */
    fun generate(system: String, user: String): Flow<String>

    /** Frees the model. Call it once, with no answer running. */
    suspend fun close()
}
