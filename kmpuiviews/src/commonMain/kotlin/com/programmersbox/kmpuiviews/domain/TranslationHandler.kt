package com.programmersbox.kmpuiviews.domain

interface TranslationHandler {
    fun translateDescription(textToTranslate: String, progress: (Boolean) -> Unit, translatedText: (String) -> Unit)

    suspend fun translate(textToTranslate: String): String

    /** Translates [text] from [source] to [target] (BCP-47). Throws on failure; never falls back to the input. */
    suspend fun translate(text: String, source: String, target: String): String

    /** BCP-47 code of [text]'s language, or null when it can't be determined. */
    suspend fun detectLanguage(text: String): String?

    fun clear()
}