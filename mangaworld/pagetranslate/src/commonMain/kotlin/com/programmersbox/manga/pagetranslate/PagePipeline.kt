package com.programmersbox.manga.pagetranslate

import com.programmersbox.kmpuiviews.domain.TranslationHandler
import com.programmersbox.kmpuiviews.domain.TranslatorUnavailable
import com.programmersbox.manga.pagetranslate.cache.PageStores
import com.programmersbox.manga.pagetranslate.cache.TitleTranslation
import com.programmersbox.manga.pagetranslate.model.Bubble
import com.programmersbox.manga.pagetranslate.model.PageResult
import com.programmersbox.manga.pagetranslate.model.LetterStyle
import com.programmersbox.manga.pagetranslate.model.PixelImage
import com.programmersbox.manga.pagetranslate.model.SourceScript
import com.programmersbox.manga.pagetranslate.model.readerId
import com.programmersbox.manga.pagetranslate.readers.ReaderLookup
import com.programmersbox.manga.pagetranslate.stage.StageFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.isActive
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/**
 * detect -> read -> translate -> clean -> letter -> cache, as one cancellable [Flow].
 * Only extracted text reaches [translator]; the page image never leaves the device.
 */
class PagePipeline(
    private val stages: StageFactory,
    private val translator: TranslationHandler,
    /** Pages of a translated downloaded chapter go to its store, the rest to the app cache. */
    private val stores: PageStores,
    /** Picks the reader for a language: built-in for auto-detect's first read, any reader after. */
    private val lookup: ReaderLookup,
    private val packs: LanguagePacks = NoLanguagePacks,
    /** Where the pipeline runs; tests pass a test dispatcher so the timeouts use virtual time. */
    private val dispatcher: CoroutineDispatcher = Dispatchers.Default,
) {
    fun run(
        pageUrl: String,
        image: PixelImage,
        source: String?,
        target: String,
        style: LetterStyle = LetterStyle(),
        chapterLang: String? = null,
        /** Skip the cache: the user picked another source language, so the page is read again. */
        fresh: Boolean = false,
    ): Flow<PageStage> = flow {
        val targetLang = target.normalizeLang()
        val requested = statedLanguage(source)
        val remembered = statedLanguage(chapterLang)

        // A page cached as another language than the one asked for, or read by another reader than
        // its language uses now, is read again.
        val cached = if (fresh) null else stores.get(pageUrl, targetLang, ::readByCurrentReader)?.takeIf { it.result.style == style }
        if (cached != null && (requested == null || cached.result.sourceLang == requested)) {
            emit(cached)
            return@flow
        }
        // Cached for another target or style (a retry, a reopen or a re-enable after a change):
        // letter from the cached reading, as [reletter] does, so the reader's edits are kept.
        if (cached == null && !fresh) {
            val reading = stores.reading(pageUrl, targetLang, ::readByCurrentReader)
            if (reading != null && (requested == null || reading.first.sourceLang == requested)) {
                letterFromReading(pageUrl, reading.first, reading.second, targetLang, style) { image }
                return@flow
            }
        }

        // A stated language no reader covers: nothing runs. A remembered one is only a hint for
        // auto-detect's built-in first read; the language detected on this page decides.
        if (requested != null && lookup.scriptFor(requested) == null) {
            emit(PageStage.NoReader(requested))
            return@flow
        }
        // Unknown language: Paddle's dictionary (kana, kanji, Latin) reads enough to detect on.
        // A stated source uses its reader. Auto-detect reads with built-in readers only, even with a
        // chapter language: a user reader for the wrong script would read garbage that detection
        // then trusts. The re-read below switches readers.
        val firstScript = requested?.let(lookup::scriptFor)
            ?: remembered?.let(lookup::builtInScriptFor)
            ?: SourceScript.PaddleBuiltIn
        if (!lookup.hasFiles(firstScript)) {
            emit(PageStage.Failed.ReaderFilesMissing)
            return@flow
        }

        // Webtoon strips need slicing first; detection on the whole strip is useless and can run out of memory.
        val longSide = maxOf(image.width, image.height).toLong()
        val shortSide = minOf(image.width, image.height).toLong()
        if (longSide > MAX_ASPECT * shortSide) {
            emit(PageStage.Failed("Long-strip pages aren't supported yet.", retryable = false))
            return@flow
        }

        emit(PageStage.Finding)
        val found = guarded {
            val detected = stages.detector().detect(image)
            if (detected.isEmpty()) return@guarded emptyList()
            currentCoroutineContext().ensureActive()
            stages.reader(firstScript).read(image, detected)
        }.getOrElse { emit(it.failed()); return@flow }
        if (found.isEmpty()) {
            emit(PageStage.NoText)
            return@flow
        }

        var bubbles = found
        var sourceLang = requested
        var readBy = firstScript
        var detectedHere = false
        if (sourceLang == null) {
            val joined = bubbles.mapNotNull { it.normalizedText("") }.joinToString(" ")
            if (joined.isEmpty()) {
                emit(PageStage.NoText)
                return@flow
            }
            val detected = guarded { translator.detectLanguage(joined) }
                .getOrElse { emit(it.failed()); return@flow }
                ?.normalizeLang()?.primaryLang()?.ifEmpty { null }
            // Kana only appears in Japanese; the detector can call short kanji-heavy text zh.
            val real = (if (joined.any { it.isKana() }) "ja" else detected)
            detectedHere = real != null
            sourceLang = real ?: remembered
            if (sourceLang == null) {
                emit(PageStage.Failed("Couldn't tell what language this page is in.", retryable = false))
                return@flow
            }
            // Paddle mangles vertical Japanese: re-read with the reader for the language found.
            val script = lookup.scriptFor(sourceLang)
            if (script == null) {
                emit(PageStage.NoReader(sourceLang))
                return@flow
            }
            if (script != firstScript) {
                if (!lookup.hasFiles(script)) {
                    emit(PageStage.Failed.ReaderFilesMissing)
                    return@flow
                }
                bubbles = guarded { stages.reader(script).read(image, bubbles) }
                    .getOrElse { emit(it.failed()); return@flow }
                readBy = script
            }
        }

        // Before Found, so kept bubbles never get a ring.
        bubbles = bubbles.map { it.copy(keepOriginal = keepBeforeTranslating(it, sourceLang, style)) }
        emit(PageStage.Found(bubbles, image.width, image.height, sourceLang, detectedHere))
        if (bubbles.none { it.isLetterable(sourceLang) }) {
            emit(PageStage.NoText)
            return@flow
        }
        translateAndLetter(pageUrl, image.width, image.height, bubbles, sourceLang, targetLang, style, readBy.readerId) { translated ->
            stages.cleaner().clean(image, translated.filterNot { it.keepOriginal })
        }
    }.flowOn(dispatcher)

    /** Whether [result] was read by the reader its language uses now; old results without one were read by a built-in reader. */
    private fun readByCurrentReader(result: PageResult): Boolean {
        val now = lookup.scriptFor(result.sourceLang) ?: return false
        return (result.reader ?: lookup.builtInScriptFor(result.sourceLang).readerId) == now.readerId
    }

    /**
     * Letters [pageUrl] for [target] from its cached reading: translate -> letter -> cache, with
     * no detect, read or clean. Null when the page has no cached reading, or it was read as
     * another language than [source] (null = any), so the caller runs the full [run] instead.
     * Bubbles the reader edited keep their edit and are not translated again.
     */
    suspend fun reletter(
        pageUrl: String,
        source: String?,
        target: String,
        style: LetterStyle,
        /** The original page, loaded only when the kept bubbles change and the page has to be cleaned again. */
        image: suspend () -> PixelImage,
    ): Flow<PageStage>? {
        val targetLang = target.normalizeLang()
        val requested = statedLanguage(source)
        val (result, cleaned) = withContext(dispatcher) { stores.reading(pageUrl, targetLang, ::readByCurrentReader) } ?: return null
        if (requested != null && result.sourceLang != requested) return null
        return flow {
            if (result.targetLang == targetLang && result.style == style) stores.get(pageUrl, targetLang, ::readByCurrentReader)?.let { emit(it); return@flow }
            letterFromReading(pageUrl, result, cleaned, targetLang, style, image)
        }.flowOn(dispatcher)
    }

    /**
     * Translates and letters a cached reading for [targetLang]; edited bubbles keep their edit.
     * The kept bubbles are decided again (edits and [style]'s SFX switch may have changed); when
     * they differ from the cached ones, the original [image] is cleaned again, else `clean.png` is reused.
     */
    private suspend fun FlowCollector<PageStage>.letterFromReading(
        pageUrl: String,
        result: PageResult,
        cleaned: PixelImage,
        targetLang: String,
        style: LetterStyle,
        image: suspend () -> PixelImage,
    ) {
        // The same target keeps its translations: a style change must not translate again.
        val sameTarget = result.targetLang == targetLang
        val bubbles = result.bubbles.map { bubble ->
            val reset = if (sameTarget) bubble else bubble.copy(translation = "")
            val keep = keepBeforeTranslating(reset, result.sourceLang, style) ||
                (reset.translation.isNotBlank() && keepAfterTranslating(reset, reset.translation))
            reset.copy(keepOriginal = keep)
        }
        if (bubbles.none { it.isLetterable(result.sourceLang) }) {
            emit(PageStage.NoText)
            return
        }
        val cachedKept = result.bubbles.keptIndices()
        // Recorded as the reader current for the language, so the new entry isn't stale straight away
        // (a chapter store's reading may come from an older reader revision; it is kept as read).
        val reader = lookup.scriptFor(result.sourceLang)?.readerId ?: result.reader
        translateAndLetter(pageUrl, result.width, result.height, bubbles, result.sourceLang, targetLang, style, reader) { translated ->
            if (translated.keptIndices() == cachedKept) cleaned
            else stages.cleaner().clean(image(), translated.filterNot { it.keepOriginal })
        }
    }

    /**
     * Re-letters bubble [index] of [pageUrl]'s cached page with the reader's [text]. Null or blank
     * restores the machine translation, translating it first when the page was re-lettered for
     * another target since the edit. Null when the page has no cached reading or no such bubble.
     * Throws when the translator fails or times out.
     */
    suspend fun editBubble(pageUrl: String, index: Int, text: String?, target: String? = null): PageStage.Done? =
        withContext(dispatcher) {
            val (result, cleaned) = stores.reading(pageUrl, target) ?: return@withContext null
            val bubble = result.bubbles.getOrNull(index)?.takeUnless { it.keepOriginal } ?: return@withContext null
            val edit = text?.trim()?.ifEmpty { null }
            val updated = when {
                edit != null -> bubble.copy(edit = edit)
                bubble.translation.isNotBlank() -> bubble.copy(edit = null)
                else -> bubble.copy(edit = null, translation = translateBubble(bubble, result))
            }
            reletterBubble(result, cleaned, index, updated)
        }

    /**
     * Translates bubble [index] of [pageUrl]'s cached page again with the page's pair and
     * re-letters it, dropping any edit. Null when the page has no cached reading or no such
     * bubble. Throws when the bubble has no source text, or the translator fails or times out.
     */
    suspend fun retranslateBubble(pageUrl: String, index: Int, target: String? = null): PageStage.Done? =
        withContext(dispatcher) {
            val (result, cleaned) = stores.reading(pageUrl, target) ?: return@withContext null
            val bubble = result.bubbles.getOrNull(index)?.takeUnless { it.keepOriginal } ?: return@withContext null
            // No source text to translate: fail rather than blank the bubble's lettering.
            if (bubble.normalizedText(result.sourceLang) == null) throw IllegalStateException("Bubble $index has no text to translate.")
            val updated = bubble.copy(edit = null, translation = translateBubble(bubble, result))
            reletterBubble(result, cleaned, index, updated)
        }

    private suspend fun translateBubble(bubble: Bubble, result: PageResult): String {
        val text = bubble.normalizedText(result.sourceLang) ?: return ""
        return withTimeoutOrNull(TRANSLATE_TIMEOUT) { translator.translate(text, result.sourceLang, result.targetLang) }
            ?: throw IllegalStateException("Translation timed out.")
    }

    /** Letters the cleaned page again with [updated] in place of bubble [index]: only that bubble's pixels change. */
    private suspend fun reletterBubble(
        result: PageResult,
        cleaned: PixelImage,
        index: Int,
        updated: Bubble,
    ): PageStage.Done {
        val bubbles = result.bubbles.toMutableList().apply { set(index, updated) }
        currentCoroutineContext().ensureActive()
        val rendered = stages.letterer().letter(cleaned, bubbles, result.style.size)
        currentCoroutineContext().ensureActive()
        return stores.put(result.copy(bubbles = bubbles), rendered, cleaned = null)
    }

    /**
     * Packs, then each bubble's translation, then [clean] and letter, then the cache. [clean] gets
     * every bubble, kept ones included, and must not erase the kept ones.
     */
    private suspend fun FlowCollector<PageStage>.translateAndLetter(
        pageUrl: String,
        width: Int,
        height: Int,
        bubbles: List<Bubble>,
        sourceLang: String,
        targetLang: String,
        style: LetterStyle,
        /** Recorded on the result: [SourceScript.readerId] of the reader that read [bubbles]. */
        reader: String?,
        clean: suspend (translated: List<Bubble>) -> PixelImage,
    ) {
        if (sourceLang == targetLang.primaryLang()) {
            emit(PageStage.SameLanguage)
            return
        }

        // Packs download as their own step: inside translate() they wait silently, maybe forever.
        val missingPacks = guarded { packs.missing(sourceLang, targetLang.primaryLang()) }
            .getOrElse { emit(it.failed()); return }
        for (pack in missingPacks) {
            emit(PageStage.DownloadingPack(pack))
            val downloaded = guarded { downloadPack(pack) }
                .getOrElse { emit(it.failed()); return }
            if (!downloaded) {
                emit(PageStage.Failed(packTimeoutMessage(pack)))
                return
            }
        }

        // One bubble at a time, in order; blank, kept and reader-edited bubbles count as done straight away.
        val total = bubbles.size
        emit(PageStage.Translating(bubbles, width, height, done = 0, total = total))
        val translated = ArrayList<Bubble>(total)
        for (bubble in bubbles) {
            currentCoroutineContext().ensureActive()
            val text = bubble.normalizedText(sourceLang)
            translated += if (text == null || bubble.keepOriginal || bubble.edit != null || bubble.translation.isNotBlank()) {
                bubble
            } else {
                val translation = guarded { withTimeoutOrNull(TRANSLATE_TIMEOUT) { translator.translate(text, sourceLang, targetLang) } }
                    .getOrElse { emit(it.failed()); return }
                if (translation == null) {
                    emit(PageStage.Failed("Translation timed out."))
                    return
                }
                bubble.copy(translation = translation, keepOriginal = keepAfterTranslating(bubble, translation))
            }
            emit(PageStage.Translating(bubbles, width, height, done = translated.size, total = total))
        }

        // Every bubble left is kept as the page's own art: nothing to letter.
        if (translated.none { it.isLetterable(sourceLang) }) {
            emit(PageStage.NoText)
            return
        }

        emit(PageStage.Lettering)
        val done = guarded {
            currentCoroutineContext().ensureActive()
            val cleaned = clean(translated)
            currentCoroutineContext().ensureActive()
            val rendered = stages.letterer().letter(cleaned, translated, style.size)
            currentCoroutineContext().ensureActive()
            stores.put(PageResult(pageUrl, width, height, sourceLang, targetLang, translated, style = style, reader = reader), rendered, cleaned)
        }.getOrElse { emit(it.failed()); return }
        emit(done)
    }

    /**
     * Downloads [pack], emitting [PageStage.DownloadingPack] with each byte report. False when it
     * stalls: [PACK_TIMEOUT] passes with no report (a download that never reports gets it in all).
     */
    private suspend fun FlowCollector<PageStage>.downloadPack(pack: TranslatorPack): Boolean = coroutineScope {
        val reports = Channel<Long>(Channel.CONFLATED)
        val download = async {
            packs.download(pack) { reports.trySend(it) }
            reports.close()
        }
        while (true) {
            val report = withTimeoutOrNull(PACK_TIMEOUT) { reports.receiveCatching() }
            if (report == null) {
                download.cancel()
                return@coroutineScope false
            }
            val done = report.getOrNull() ?: break
            emit(PageStage.DownloadingPack(pack, done))
        }
        download.await()
        true
    }

    internal companion object {
        /** Pages longer than this many times their width (or wider than tall) are long strips. */
        private const val MAX_ASPECT = 3

        /**
         * A pack download with no progress for this long fails; each byte report restarts it. ML Kit
         * reports none, so it covers the whole download there (ML Kit waits for Wi-Fi without saying so).
         */
        val PACK_TIMEOUT = 3.minutes

        /** One translate call, once the packs are on the device. Covers every engine. */
        val TRANSLATE_TIMEOUT = 90.seconds
    }
}

/**
 * Runs [block], turning every exception except cancellation into a failed [Result]. An
 * [OutOfMemoryError] (a huge page) fails the page too; other errors still propagate.
 */
private suspend inline fun <T> guarded(block: () -> T): Result<T> =
    try {
        Result.success(block())
    } catch (e: TimeoutCancellationException) {
        // A timeout some stage set for itself, not our cancellation: fail the page. A real cancel still rethrows.
        if (!currentCoroutineContext().isActive) throw e
        Result.failure(e)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    } catch (e: OutOfMemoryError) {
        Result.failure(e)
    }

private fun Throwable.failed(): PageStage.Failed {
    println("pagetranslate: page failed: $this")
    return when (this) {
        is TimeoutCancellationException -> PageStage.Failed("Translation timed out.")
        is OutOfMemoryError -> PageStage.Failed("This page is too large to translate.")
        is PageTranslationUnsupported -> PageStage.Failed("Page translation isn't supported on this device.", retryable = false)
        // Pack steps and engines (e.g. the desktop offline translator failing to start) say what went wrong.
        is TranslatorUnavailable -> PageStage.Failed(message.orEmpty(), retryable = retryable, translatorUnavailable = !retryable)
        else -> PageStage.Failed("Couldn't translate this page.")
    }
}

/** Mihon's languages for multi-language sources, blank, and the reader's explicit Auto-detect: the page language is detected instead. */
internal fun String.isAutoDetect() = isEmpty() || this == "all" || this == "other" || this == "multi" || this == TitleTranslation.AUTO_DETECT

private fun Char.isKana() = this in '\u3040'..'\u30FF'

/** Lowercase BCP-47 with `-` separators, e.g. " JA_jp " -> "ja-jp". */
internal fun String.normalizeLang() = trim().lowercase().replace('_', '-')

/** Codes sources state that ML Kit and the readers name otherwise: Filipino is Tagalog, Bokmål and Nynorsk are Norwegian. */
private val languageAliases = mapOf("fil" to "tl", "nb" to "no", "nn" to "no")

/** The primary subtag, with [languageAliases] applied: "nb-NO" -> "no". */
internal fun String.primaryLang() = substringBefore('-').let { languageAliases[it] ?: it }

/**
 * A stated language as the readers and the From list name it: the normalized primary subtag
 * ("fil" -> "tl", "nb"/"nn" -> "no"). Null for no language and for the auto-detect ones.
 */
fun statedLanguage(code: String?): String? = code?.normalizeLang()?.takeUnless { it.isAutoDetect() }?.primaryLang()?.ifEmpty { null }

/** A bubble that gets lettered: it has text and isn't kept as the page's own art. */
private fun Bubble.isLetterable(lang: String) = !keepOriginal && normalizedText(lang) != null

private fun List<Bubble>.keptIndices() = indices.filter { this[it].keepOriginal }

/**
 * OCR joins lines with `\n`. CJK text has no spaces between lines, other scripts do.
 * Returns null for a blank bubble so it is skipped. [lang] is a primary subtag.
 */
private fun Bubble.normalizedText(lang: String?): String? {
    val separator = if (lang == "ja" || lang == "zh") "" else " "
    return source.lines().map { it.trim() }.filter { it.isNotEmpty() }
        .joinToString(separator).replace(Regex("\\s+"), " ").trim()
        .ifEmpty { null }
}
