package com.programmersbox.kmpuiviews.translation

import com.programmersbox.kmpuiviews.domain.TranslatorUnavailable

enum class EngineKind { Bergamot, Ollama, Custom }

interface TranslationEngine {
    val kind: EngineKind

    /** Codes this engine can translate into, given what is installed/reachable now. */
    suspend fun targets(): List<String>

    /** Throws [TranslationUnavailable] with a user-facing message when it can't. */
    suspend fun translate(text: String, source: String, target: String): String
}

/** A user-facing engine failure; [retryable] true when trying again may work (a server down, a timeout). */
open class TranslationUnavailable(message: String, retryable: Boolean = false) : TranslatorUnavailable(message, retryable)
