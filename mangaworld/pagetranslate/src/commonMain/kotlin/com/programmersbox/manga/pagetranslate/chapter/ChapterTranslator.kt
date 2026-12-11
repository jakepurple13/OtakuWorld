package com.programmersbox.manga.pagetranslate.chapter

import com.programmersbox.datastore.NewSettingsHandling
import com.programmersbox.manga.pagetranslate.PagePipeline
import com.programmersbox.manga.pagetranslate.PageStage
import com.programmersbox.manga.pagetranslate.cache.ChapterStore
import com.programmersbox.manga.pagetranslate.cache.ChapterTranslationInfo
import com.programmersbox.manga.pagetranslate.cache.PageStores
import com.programmersbox.manga.pagetranslate.cache.TitlePrefs
import com.programmersbox.manga.pagetranslate.isAutoDetect
import com.programmersbox.manga.pagetranslate.model.LetterStyle
import com.programmersbox.manga.pagetranslate.model.PixelImage
import com.programmersbox.manga.pagetranslate.models.ModelFile
import com.programmersbox.manga.pagetranslate.models.ModelStore
import com.programmersbox.manga.pagetranslate.normalizeLang
import com.programmersbox.manga.pagetranslate.reader.SetupNeed
import com.programmersbox.manga.pagetranslate.reader.scriptsFor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.transformWhile
import kotlinx.coroutines.withContext

/** One downloaded chapter to translate. [pages] are the reader's page URLs in reading order; [sourceLang] is `KmpApiService.language`. */
data class ChapterRequest(
    val folder: String,
    val pages: List<String>,
    val chapterUrl: String,
    val itemUrl: String,
    val sourceLang: String?,
)

/** The pair and style a chapter job is fixed to. [source] null = auto-detect; [target] is normalized. */
data class ChapterPair(val source: String?, val target: String, val style: LetterStyle)

/** A pair from picked language codes: both normalized, an auto-detect source as null. */
fun pickedPair(source: String?, target: String, style: LetterStyle): ChapterPair =
    ChapterPair(source?.normalizeLang()?.takeUnless { it.isAutoDetect() }, target.normalizeLang(), style)

sealed interface ChapterProgress {
    /** [done] of [total] pages are translated or skipped. */
    data class Pages(val done: Int, val total: Int) : ChapterProgress

    /** Stopped before downloading [pack]'s language pack on a metered network; finished pages are kept. */
    data class WaitingForWifi(val pack: String) : ChapterProgress

    /** The chapter's store is complete for [target]; [skipped] are page indices that couldn't be translated. */
    data class Done(val target: String, val skipped: List<Int>) : ChapterProgress

    /** Stopped at [page] (index, null = before any page); finished pages are kept and a new run resumes. */
    data class Failed(val message: String, val page: Int?) : ChapterProgress
}

/**
 * Translates one downloaded chapter page by page through [pipeline] into its [ChapterStore].
 * Pages already in the store for the pair are cache hits, so a new run resumes where the last
 * one stopped. A new target re-letters the stored readings (no detect, read or clean).
 */
class ChapterTranslator(
    private val pipeline: PagePipeline,
    private val stores: PageStores,
    private val models: ModelStore,
    private val prefs: TitlePrefs,
    private val settings: NewSettingsHandling,
    private val loadImage: suspend (String) -> PixelImage,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    /**
     * The reader's pair for [itemUrl]: the title's remembered source (else [sourceLang], else
     * auto-detect), the title's target else the global one, and the title's style. Null when
     * no target is set anywhere.
     */
    suspend fun pairFor(itemUrl: String, sourceLang: String?): ChapterPair? {
        val title = withContext(io) { prefs.get(itemUrl) }
        val global = settings.translationTargetLanguage.get().normalizeLang().ifEmpty { null }
        val target = title?.target?.normalizeLang()?.ifEmpty { null } ?: global ?: return null
        val source = (title?.source ?: sourceLang)?.normalizeLang()?.takeUnless { it.isAutoDetect() }
        return ChapterPair(source, target, title?.style ?: LetterStyle())
    }

    /**
     * The pair a Translate chapter run starts from: auto-detect to the global target, in the
     * title's style. Null when no global target is set.
     */
    suspend fun defaultPair(itemUrl: String): ChapterPair? {
        val title = withContext(io) { prefs.get(itemUrl) }
        val target = settings.translationTargetLanguage.get().normalizeLang().ifEmpty { null } ?: return null
        return ChapterPair(source = null, target = target, style = title?.style ?: LetterStyle())
    }

    /** Models still missing to read [source] (null = auto-detect, which may need every reader). */
    suspend fun missingFor(source: String?): List<ModelFile> =
        withContext(io) { scriptsFor(source).flatMap { models.missing(it) }.distinctBy { it.name } }

    /** What stops a chapter before it starts: no target, or models missing for the pair's script. */
    suspend fun setupNeed(itemUrl: String, sourceLang: String?): SetupNeed? {
        val pair = pairFor(itemUrl, sourceLang) ?: return SetupNeed.Language
        val missing = missingFor(pair.source)
        return if (missing.isEmpty()) null else SetupNeed.Models(missing)
    }

    /**
     * Translates [request]'s pages in order for [pair]. A retryable page failure stops the
     * chapter; a non-retryable one is skipped. A missing language pack stops it with
     * [ChapterProgress.WaitingForWifi] when [canDownloadPacks] says no.
     */
    fun translate(
        request: ChapterRequest,
        pair: ChapterPair,
        canDownloadPacks: suspend () -> Boolean,
    ): Flow<ChapterProgress> = flow {
        val target = pair.target.normalizeLang()
        val source = pair.source?.normalizeLang()?.takeUnless { it.isAutoDetect() }
        val store = ChapterStore(request.folder)
        withContext(io) {
            // A new target keeps the page dirs: the pipeline letters them from their stored reading.
            if (store.info()?.target != target) {
                store.begin(ChapterTranslationInfo(chapterUrl = request.chapterUrl, itemUrl = request.itemUrl, source = source, target = target, pages = request.pages.size))
            }
            // Cached for this target before the store held it: moved in (keeping reader edits), so it can't shadow the store's page.
            for (url in request.pages) stores.adoptCached(url, target)
        }

        val total = request.pages.size
        val skipped = mutableListOf<Int>()
        var chapterLang: String? = null
        for ((index, url) in request.pages.withIndex()) {
            val image = try {
                withContext(io) { loadImage(url) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                println("pagetranslate: chapter page $url didn't load: $e")
                emit(ChapterProgress.Failed("Couldn't load this page.", index))
                return@flow
            } catch (e: OutOfMemoryError) {
                // A huge page (a webtoon strip): skipped like the pipeline's other non-retryable pages.
                println("pagetranslate: chapter page $url is too large: $e")
                skipped += index
                emit(ChapterProgress.Pages(index + 1, total))
                continue
            }
            var end: PageStage? = null
            var waitingFor: String? = null
            pipeline.run(url, image, source, target, pair.style, chapterLang).transformWhile { stage ->
                if (stage is PageStage.DownloadingPack && !canDownloadPacks()) {
                    waitingFor = stage.language
                    return@transformWhile false
                }
                emit(stage)
                true
            }.collect { stage ->
                // As the reader's chapterLangs: a language detected on a page starts the next with its reader.
                if (source == null && stage is PageStage.Found && stage.detected) chapterLang = stage.sourceLang
                if (stage is PageStage.Done || stage is PageStage.NoText || stage is PageStage.SameLanguage || stage is PageStage.Failed) end = stage
            }
            waitingFor?.let {
                emit(ChapterProgress.WaitingForWifi(it))
                return@flow
            }
            when (val last = end) {
                is PageStage.Failed -> if (last.retryable) {
                    emit(ChapterProgress.Failed(last.message, index))
                    return@flow
                } else {
                    skipped += index
                }
                null -> {
                    emit(ChapterProgress.Failed("Couldn't translate this page.", index))
                    return@flow
                }
                else -> Unit
            }
            emit(ChapterProgress.Pages(index + 1, total))
        }
        withContext(io) { store.finish(skipped) }
        emit(ChapterProgress.Done(target, skipped))
    }
}
