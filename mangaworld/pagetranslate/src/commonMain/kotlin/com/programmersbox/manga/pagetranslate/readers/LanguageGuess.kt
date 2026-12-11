package com.programmersbox.manga.pagetranslate.readers

import com.programmersbox.manga.pagetranslate.model.builtInReaderLanguages

private val latin = builtInReaderLanguages - setOf("ja", "zh")

private val keywords: Map<String, List<String>> = mapOf(
    "korean" to listOf("ko"), "ko" to listOf("ko"),
    "cyrillic" to listOf("ru", "uk", "bg"), "eslav" to listOf("ru", "uk", "bg"), "ru" to listOf("ru", "uk", "bg"),
    "arabic" to listOf("ar"), "ar" to listOf("ar"),
    "devanagari" to listOf("hi", "mr", "ne"), "hi" to listOf("hi", "mr", "ne"),
    "thai" to listOf("th"), "th" to listOf("th"),
    "greek" to listOf("el"), "el" to listOf("el"),
    "tamil" to listOf("ta"), "ta" to listOf("ta"),
    "telugu" to listOf("te"), "te" to listOf("te"),
    "latin" to latin,
    "chinese" to listOf("zh"), "ch" to listOf("zh"), "zh" to listOf("zh"),
)

/**
 * Languages a reader's file and folder [names] hint at: lowercased tokens split on `_ - . /`
 * looked up in a keyword table. The first name with a hit wins. Empty when nothing matches.
 */
fun guessLanguages(vararg names: String): List<String> {
    for (name in names) {
        val hit = name.lowercase().split('_', '-', '.', '/', '\\').firstNotNullOfOrNull { keywords[it] }
        if (hit != null) return hit
    }
    return emptyList()
}
