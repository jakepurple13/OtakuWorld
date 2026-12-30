package com.programmersbox.kmpuiviews.translation

import com.programmersbox.kmpuiviews.domain.TranslationLanguages

const val AUTO_DETECT = "auto"

/** Mihon's languages for multi-language sources, blank, and the reader's explicit Auto-detect: the page language is detected instead. */
fun String.isAutoDetect() = isEmpty() || this == "all" || this == "other" || this == "multi" || this == AUTO_DETECT

/** Lowercase BCP-47 with `-` separators, e.g. " JA_jp " -> "ja-jp". */
fun String.normalizeLang() = trim().lowercase().replace('_', '-')

/** Codes sources state that ML Kit and the readers name otherwise: Filipino is Tagalog, Bokmål and Nynorsk are Norwegian. */
private val languageAliases = mapOf("fil" to "tl", "nb" to "no", "nn" to "no")

/** The primary subtag, with [languageAliases] applied: "nb-NO" -> "no". */
fun String.primaryLang() = substringBefore('-').let { languageAliases[it] ?: it }

/**
 * A stated language as the readers and the From list name it: the normalized primary subtag
 * ("fil" -> "tl", "nb"/"nn" -> "no"). Null for no language and for the auto-detect ones.
 */
fun statedLanguage(code: String?): String? = code?.normalizeLang()?.takeUnless { it.isAutoDetect() }?.primaryLang()?.ifEmpty { null }

fun languageName(code: String): String =
    (TranslationLanguages.byCode(code) ?: TranslationLanguages.byCode(code.substringBefore('-')))?.englishName ?: code
