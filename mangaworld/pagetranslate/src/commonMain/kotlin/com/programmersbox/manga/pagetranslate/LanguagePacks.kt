package com.programmersbox.manga.pagetranslate

import com.programmersbox.kmpuiviews.domain.TranslationLanguages

/**
 * The translator's offline language packs (ML Kit on Android). [PagePipeline] downloads missing
 * packs as their own step before translating. Engines without packs (desktop Ollama and Custom)
 * use [NoLanguagePacks].
 */
interface LanguagePacks {
    /** Primary subtags out of [source] and [target] whose pack isn't on the device, in that order. */
    suspend fun missing(source: String, target: String): List<String>

    /** Downloads [code]'s pack and returns once it is on the device. Throws if the download fails. */
    suspend fun download(code: String)

    /** Primary subtags out of [codes] whose pack isn't on the device, for the reader's To list. */
    suspend fun missingOf(codes: List<String>): Set<String> = codes.filterTo(mutableSetOf()) { missing(it, it).isNotEmpty() }
}

/** Nothing to download. */
object NoLanguagePacks : LanguagePacks {
    override suspend fun missing(source: String, target: String): List<String> = emptyList()
    override suspend fun download(code: String) = Unit
    override suspend fun missingOf(codes: List<String>): Set<String> = emptySet()
}

/** English name for a pack's [code] (e.g. "ja" -> "Japanese"), or the code when it isn't known. */
fun packLanguageName(code: String): String = TranslationLanguages.byCode(code)?.englishName ?: code

/**
 * The failure for a pack download that timed out. ML Kit downloads packs on Wi-Fi only and waits
 * silently otherwise. The reader also matches on it to fail later pages that need the same pack.
 */
internal fun packTimeoutMessage(code: String): String =
    "Couldn't download the ${packLanguageName(code)} pack. It downloads on Wi-Fi only — connect to Wi-Fi and retry."
