package com.programmersbox.kmpuiviews.translation

import com.programmersbox.kmpuiviews.domain.TranslationLanguages
import com.programmersbox.kmpuiviews.domain.TranslatorUnavailable
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.minutes

/**
 * One download the translator needs before it can translate: an ML Kit language pack, or the
 * offline translator's library and models on desktop. [bytes] is the download size, null when unknown.
 */
data class TranslatorPack(val id: String, val label: String, val bytes: Long? = null)

/**
 * The translator's offline downloads (ML Kit packs on Android, Bergamot on desktop). The page translator
 * downloads missing packs as their own step before translating. Engines without packs (desktop
 * Ollama and Custom) report none, or use [NoLanguagePacks].
 */
interface LanguagePacks {
    /**
     * What has to be downloaded to translate [source] to [target] (primary subtags), in download
     * order. Throws [TranslatorPackUnavailable] when that can't be told or can't be done.
     */
    suspend fun missing(source: String, target: String): List<TranslatorPack>

    /**
     * Downloads [pack] and returns once it is on the device. [onBytes] gets the bytes fetched so
     * far, when the download reports them. Throws if the download fails.
     */
    suspend fun download(pack: TranslatorPack, onBytes: (done: Long) -> Unit = {})

    /**
     * What has to be downloaded to translate into [target] whatever language auto-detect finds
     * (desktop: the offline translator itself), in download order. Null when this translator lists
     * nothing before the language is known; non-null means more packs follow for the detected
     * language. Throws [TranslatorPackUnavailable] like [missing].
     */
    suspend fun missingForAnyLanguage(target: String): List<TranslatorPack>? = null

    /** Primary subtags out of [codes] whose pack isn't on the device, for the reader's To list. */
    suspend fun missingOf(codes: List<String>): Set<String> = codes.filterTo(mutableSetOf()) { missing(it, it).isNotEmpty() }
}

/** A pack step that can't finish: [message] is shown on the page; [retryable] false means retrying won't help. */
class TranslatorPackUnavailable(message: String, retryable: Boolean) : TranslatorUnavailable(message, retryable)

/** Nothing to download. */
object NoLanguagePacks : LanguagePacks {
    override suspend fun missing(source: String, target: String): List<TranslatorPack> = emptyList()
    override suspend fun download(pack: TranslatorPack, onBytes: (done: Long) -> Unit) = Unit
    override suspend fun missingOf(codes: List<String>): Set<String> = emptySet()
}

/**
 * A pack download with no progress for this long fails; each byte report restarts it. ML Kit
 * reports none, so it covers the whole download there (ML Kit waits for Wi-Fi without saying so).
 */
val PACK_STALL_TIMEOUT = 3.minutes

/**
 * Downloads [pack], calling [onBytes] in the caller's coroutine with each byte report. False when it
 * stalls: [PACK_STALL_TIMEOUT] passes with no report (a download that never reports gets it in all).
 * Throws if the download fails.
 */
suspend fun LanguagePacks.downloadOrStall(pack: TranslatorPack, onBytes: suspend (done: Long) -> Unit): Boolean = coroutineScope {
    val reports = Channel<Long>(Channel.CONFLATED)
    val download = async {
        download(pack) { reports.trySend(it) }
        reports.close()
    }
    while (true) {
        val report = withTimeoutOrNull(PACK_STALL_TIMEOUT) { reports.receiveCatching() }
        if (report == null) {
            download.cancel()
            return@coroutineScope false
        }
        onBytes(report.getOrNull() ?: break)
    }
    download.await()
    true
}

/** English name for a pack's [code] (e.g. "ja" -> "Japanese"), or the code when it isn't known. */
fun packLanguageName(code: String): String = TranslationLanguages.byCode(code)?.englishName ?: code

/**
 * The failure for a pack download that stalled. ML Kit packs (no size) download on Wi-Fi only and
 * wait silently otherwise. The reader also matches on it to fail later pages that need the same pack.
 */
fun packTimeoutMessage(pack: TranslatorPack): String =
    if (pack.bytes == null) "Couldn't download the ${pack.label}. It downloads on Wi-Fi only — connect to Wi-Fi and retry."
    else "Couldn't download the ${pack.label}. Check your connection and retry."
