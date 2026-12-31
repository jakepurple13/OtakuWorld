package com.programmersbox.manga.pagetranslate.chapter

import com.programmersbox.datastore.NewSettingsHandling
import com.programmersbox.kmpuiviews.translation.isAutoDetect
import com.programmersbox.kmpuiviews.translation.normalizeLang
import com.programmersbox.kmpuiviews.translation.packLanguageName
import com.programmersbox.kmpuiviews.translation.primaryLang
import com.programmersbox.kmpuiviews.translation.statedLanguage
import com.programmersbox.manga.pagetranslate.PagePipeline
import com.programmersbox.manga.pagetranslate.PageStage
import com.programmersbox.manga.pagetranslate.cache.ChapterStore
import com.programmersbox.manga.pagetranslate.cache.ChapterTranslationInfo
import com.programmersbox.manga.pagetranslate.cache.PageStores
import com.programmersbox.manga.pagetranslate.cache.TitlePrefs
import com.programmersbox.manga.pagetranslate.model.LetterStyle
import com.programmersbox.manga.pagetranslate.model.PixelImage
import com.programmersbox.manga.pagetranslate.models.ModelFile
import com.programmersbox.manga.pagetranslate.models.ModelStore
import com.programmersbox.manga.pagetranslate.readers.READER_FILES_MISSING
import com.programmersbox.manga.pagetranslate.readers.ReaderLookup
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

/** Whether a chapter can be translated from a source language. */
sealed interface ChapterReadiness {
    data object Ready : ChapterReadiness

    /** These model [files] still need downloading. */
    data class Missing(val files: List<ModelFile>) : ChapterReadiness

    /** No reader covers [language] (a primary subtag), or ([filesMissing]) its user reader's files are gone. */
    data class NoReader(val language: String, val filesMissing: Boolean = false) : ChapterReadiness
}

/** The message a chapter fails with when no reader covers its [language]. */
internal fun noReaderMessage(language: String) = "No reader for ${packLanguageName(language)}"

/** What [ChapterReadiness.NoReader] says: its reader's files are missing, or no reader covers the language. */
val ChapterReadiness.NoReader.message: String
    get() = if (filesMissing) READER_FILES_MISSING else noReaderMessage(language)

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
    private val lookup: ReaderLookup,
    private val prefs: TitlePrefs,
    private val settings: NewSettingsHandling,
    private val loadImage: suspend (String) -> PixelImage,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    /**
     * The pair a Translate chapter run starts from: auto-detect to the global target, in the
     * title's style. Null when no global target is set. A [stated] language (the chapters' shared
     * source language) that no built-in reader reads is the source instead: auto-detect's first read
     * only uses built-in readers, so a user reader for it would never run, and an uncovered one
     * shows its no-reader state.
     */
    suspend fun defaultPair(itemUrl: String, stated: String? = null): ChapterPair? {
        val title = withContext(io) { prefs.get(itemUrl) }
        val target = settings.translationTargetLanguage.get().normalizeLang().ifEmpty { null } ?: return null
        val source = statedLanguage(stated)?.takeUnless(lookup::hasBuiltInReader)
        return ChapterPair(source = source, target = target, style = title?.style ?: LetterStyle())
    }

    /** Whether [source] (null = auto-detect, which may need every reader) can be read, and the models still missing. */
    suspend fun readiness(source: String?): ChapterReadiness = withContext(io) {
        val language = source?.primaryLang().orEmpty()
        val scripts = lookup.scriptsFor(source) ?: return@withContext ChapterReadiness.NoReader(language)
        if (!scripts.all(lookup::hasFiles)) return@withContext ChapterReadiness.NoReader(language, filesMissing = true)
        val missing = scripts.flatMap { models.missing(it) }.distinctBy { it.name }
        if (missing.isEmpty()) ChapterReadiness.Ready else ChapterReadiness.Missing(missing)
    }

    /** Models still missing to read [source]; empty when no reader covers it ([readiness] tells). */
    suspend fun missingFor(source: String?): List<ModelFile> =
        (readiness(source) as? ChapterReadiness.Missing)?.files.orEmpty()

    /**
     * Translates [request]'s pages in order for [pair]. A retryable page failure stops the
     * chapter, and so does an unavailable translator; another non-retryable one is skipped. A missing language pack stops it with
     * [ChapterProgress.WaitingForWifi] when [canDownloadPacks] says no.
     */
    fun translate(
        request: ChapterRequest,
        pair: ChapterPair,
        canDownloadPacks: suspend () -> Boolean,
    ): Flow<ChapterProgress> = flow {
        val target = pair.target.normalizeLang()
        val source = pair.source?.normalizeLang()?.takeUnless { it.isAutoDetect() }
        // Queued before its reader was deleted: nothing to read the chapter with.
        (readiness(source) as? ChapterReadiness.NoReader)?.let {
            emit(ChapterProgress.Failed(it.message, null))
            return@flow
        }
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
                    waitingFor = stage.pack.id
                    return@transformWhile false
                }
                emit(stage)
                true
            }.collect { stage ->
                // As the reader's chapterLangs: a language detected on a page starts the next with its reader.
                if (source == null && stage is PageStage.Found && stage.detected) chapterLang = stage.sourceLang
                if (stage is PageStage.Done || stage is PageStage.NoText || stage is PageStage.NoReader || stage is PageStage.SameLanguage || stage is PageStage.Failed) end = stage
            }
            waitingFor?.let {
                emit(ChapterProgress.WaitingForWifi(it))
                return@flow
            }
            when (val last = end) {
                // Auto-detect found a language no reader covers: the rest of the chapter is in it too.
                is PageStage.NoReader -> {
                    emit(ChapterProgress.Failed(noReaderMessage(last.language), index))
                    return@flow
                }
                // The reader's files went missing mid-chapter, or the translator can't run: every later page would fail the same way.
                is PageStage.Failed -> if (last.retryable || last.readerFilesMissing || last.translatorUnavailable) {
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
