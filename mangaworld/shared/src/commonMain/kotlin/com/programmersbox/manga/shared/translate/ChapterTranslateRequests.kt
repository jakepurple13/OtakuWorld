package com.programmersbox.manga.shared.translate

import com.programmersbox.kmpmodels.KmpChapterModel
import com.programmersbox.kmpuiviews.ChapterTranslationUiState
import com.programmersbox.kmpuiviews.isRunning
import com.programmersbox.manga.pagetranslate.cache.ChapterStore
import com.programmersbox.manga.pagetranslate.cache.PageTranslatePrefs
import com.programmersbox.manga.pagetranslate.chapter.ChapterPair
import com.programmersbox.manga.pagetranslate.chapter.ChapterTranslator
import com.programmersbox.manga.pagetranslate.di.PageTranslateAvailability
import com.programmersbox.manga.pagetranslate.models.ModelDownload
import com.programmersbox.manga.pagetranslate.models.ModelFile
import com.programmersbox.manga.pagetranslate.models.ModelStore
import com.programmersbox.manga.pagetranslate.reader.SetupNeed
import com.programmersbox.manga.shared.downloads.MangaDownloadManager
import com.programmersbox.manga.shared.reader.translate.languageName
import com.programmersbox.manga.shared.reader.translate.throttled
import com.programmersbox.sharedcomponents.notifier.InAppNotifier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.core.module.Module

/** What a Translate chapter request needs from page translation. */
interface ChapterTranslateSetup {
    /** This build translates pages: the flag the reader reads. */
    val available: Boolean

    /** The reader's pair for the title (controller call 10); null when no target is set. */
    suspend fun pairFor(itemUrl: String, sourceLang: String?): ChapterPair?

    /** Page models still missing for the title's pair. */
    suspend fun missingModels(itemUrl: String, sourceLang: String?): List<ModelFile>

    /** False while no translator is set up (a desktop engine). */
    suspend fun engineReady(): Boolean

    suspend fun promptSeen(): Boolean

    suspend fun markPromptSeen()

    fun download(file: ModelFile): Flow<ModelDownload>

    /** The target of each downloaded chapter whose store is complete, by chapter url. Blocking IO. */
    fun storedTargets(chapters: List<KmpChapterModel>, mangaTitle: String): Map<String, String>
}

class DefaultChapterTranslateSetup(
    private val translator: ChapterTranslator,
    private val prefs: PageTranslatePrefs,
    private val models: ModelStore,
    private val availability: PageTranslateAvailability,
    private val downloads: MangaDownloadManager,
) : ChapterTranslateSetup {
    override val available: Boolean get() = availability.isAvailable

    override suspend fun pairFor(itemUrl: String, sourceLang: String?) = translator.pairFor(itemUrl, sourceLang)

    override suspend fun missingModels(itemUrl: String, sourceLang: String?) =
        (translator.setupNeed(itemUrl, sourceLang) as? SetupNeed.Models)?.missing.orEmpty()

    override suspend fun engineReady() = availability.engineReady()

    override suspend fun promptSeen() = prefs.chapterPromptSeen()

    override suspend fun markPromptSeen() = prefs.setChapterPromptSeen()

    override fun download(file: ModelFile) = models.download(file)

    override fun storedTargets(chapters: List<KmpChapterModel>, mangaTitle: String) =
        storedTargets(downloads.downloadedChapterPaths(chapters, mangaTitle))
}

/** The targets of the complete chapter stores in [folders] (chapter url to folder). Blocking IO. */
internal fun storedTargets(folders: Map<String, String>): Map<String, String> =
    folders.mapNotNull { (url, folder) ->
        ChapterStore(folder).info()?.takeIf { it.complete }?.let { url to it.target }
    }.toMap()

/**
 * Pure: each chapter's row state. A queued, running, waiting or failed queue row beats the
 * stored state. A finished queue row doesn't: the store says what the chapter holds, so a
 * deleted download loses its badge and the badge never changes by itself.
 */
internal fun mergeTranslationStates(
    chapters: List<String>,
    queue: Map<String, ChapterTranslationUiState>,
    stored: Map<String, String>,
): Map<String, ChapterTranslationUiState> = chapters.associateWith { url ->
    val row = queue[url]
    if (row != null && (row.isRunning || row is ChapterTranslationUiState.Failed)) row
    else stored[url]?.let { ChapterTranslationUiState.Translated(it) } ?: ChapterTranslationUiState.None
}

/** A Translate chapter request waiting on the prompt. [pair] null = no language to translate to. */
data class ChapterPrompt(
    val chapters: List<KmpChapterModel>,
    val mangaTitle: String,
    val itemUrl: String,
    val sourceLang: String?,
    val pair: ChapterPair?,
    val missing: List<ModelFile>,
    val engineReady: Boolean,
) {
    /** Nothing is missing, so Translate can run. */
    val ready: Boolean get() = pair != null && engineReady && missing.isEmpty()
}

/**
 * Translate chapter from Details: drops chapters already queued or running and chapters already
 * translated into the pair's target, then enqueues the rest, or holds them in [prompt] the first
 * time and whenever something is missing (controller calls 9, 10, 15).
 */
class ChapterTranslateRequests(
    private val queue: ChapterTranslateQueue,
    private val setup: ChapterTranslateSetup,
    private val notifier: InAppNotifier,
    private val scope: CoroutineScope,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    private val _prompt = MutableStateFlow<ChapterPrompt?>(null)
    val prompt: StateFlow<ChapterPrompt?> = _prompt.asStateFlow()

    private val _modelProgress = MutableStateFlow<Map<String, Float>>(emptyMap())

    /** Model downloads started from the prompt, by file name (0..1). */
    val modelProgress: StateFlow<Map<String, Float>> = _modelProgress.asStateFlow()

    private val _modelError = MutableStateFlow<String?>(null)
    val modelError: StateFlow<String?> = _modelError.asStateFlow()

    val available: Boolean get() = setup.available

    fun request(chapters: List<KmpChapterModel>, mangaTitle: String, itemUrl: String, sourceLang: String?) {
        scope.launch { handle(chapters, mangaTitle, itemUrl, sourceLang) }
    }

    private suspend fun handle(chapters: List<KmpChapterModel>, mangaTitle: String, itemUrl: String, sourceLang: String?) {
        if (chapters.isEmpty()) return
        val pair = setup.pairFor(itemUrl, sourceLang)
        val running = queue.observe().first().filter { it.state.isRunning }.map { it.chapterUrl }.toSet()
        val stored = if (pair == null) emptyMap() else withContext(io) { setup.storedTargets(chapters, mangaTitle) }
        val done = chapters.filter { pair != null && stored[it.url] == pair.target }
        val rest = chapters.filter { it.url !in running && it !in done }
        if (rest.isEmpty()) {
            // Only when every requested chapter is done; "next 5" and mixed picks skip silently.
            if (pair != null && done.size == chapters.size) notifier.info(alreadyTranslated(done, pair.target))
            return
        }
        val missing = if (pair == null) emptyList() else setup.missingModels(itemUrl, sourceLang)
        val prompt = ChapterPrompt(rest, mangaTitle, itemUrl, sourceLang, pair, missing, setup.engineReady())
        if (prompt.ready && setup.promptSeen()) {
            queue.enqueue(rest, mangaTitle, itemUrl, prompt.pair!!)
        } else {
            _modelError.value = null
            _prompt.value = prompt
        }
    }

    /** Translate in the prompt: enqueues its chapters and stops showing the prompt when ready. */
    fun confirm() {
        val prompt = _prompt.value?.takeIf { it.ready } ?: return
        _prompt.value = null
        queue.enqueue(prompt.chapters, prompt.mangaTitle, prompt.itemUrl, prompt.pair!!)
        scope.launch { setup.markPromptSeen() }
    }

    fun dismiss() {
        _prompt.value = null
        _modelError.value = null
    }

    fun cancel(chapterUrl: String) = queue.cancel(chapterUrl)

    /** Downloads one missing model; the prompt's rows update, and Translate turns on once none are missing. */
    fun download(file: ModelFile) {
        if (file.name in _modelProgress.value) return
        _modelProgress.update { it + (file.name to 0f) }
        _modelError.value = null
        scope.launch {
            try {
                var failed: String? = null
                try {
                    setup.download(file).throttled().flowOn(io).collect {
                        when (it) {
                            is ModelDownload.Progress -> _modelProgress.update { p -> p + (it.file to it.fraction) }
                            is ModelDownload.Failed -> failed = it.message
                            ModelDownload.Done -> Unit
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    failed = e.message ?: e::class.simpleName.orEmpty()
                }
                failed?.let { _modelError.value = "Couldn't download ${file.name}: $it" }
                _prompt.value?.let { shown ->
                    val missing = setup.missingModels(shown.itemUrl, shown.sourceLang)
                    _prompt.update { if (it?.itemUrl == shown.itemUrl) it.copy(missing = missing) else it }
                }
            } finally {
                _modelProgress.update { it - file.name }
            }
        }
    }

    /**
     * Row states for [chapters]: queue rows, else the stored target of downloaded chapters. The
     * stores are read again only when [diskChanges] or a queue row's state kind changes.
     */
    fun observeStates(
        chapters: List<KmpChapterModel>,
        mangaTitle: String,
        diskChanges: Flow<Any>,
    ): Flow<Map<String, ChapterTranslationUiState>> {
        val urls = chapters.map { it.url }
        val wanted = urls.toSet()
        val rows = queue.observe().map { list ->
            list.filter { it.chapterUrl in wanted }.associate { it.chapterUrl to it.state }
        }
        return flow {
            var readFor: Any? = null
            var stored = emptyMap<String, String>()
            combine(rows, diskChanges) { r, d -> r to d }.collect { (r, d) ->
                val key = d to r.mapValues { it.value::class }
                if (key != readFor) {
                    readFor = key
                    stored = setup.storedTargets(chapters, mangaTitle)
                }
                emit(mergeTranslationStates(urls, r, stored))
            }
        }.flowOn(io)
    }
}

/** "Chapter 22 is already in English", or "3 chapters are already in English". */
internal fun alreadyTranslated(chapters: List<KmpChapterModel>, target: String): String {
    val language = languageName(target)
    return if (chapters.size == 1) "${chapters.single().name} is already in $language"
    else "${chapters.size} chapters are already in $language"
}

/**
 * Binds [ChapterTranslateRequests] for an app that binds a [ChapterTranslateQueue] and page
 * translation. `GenericSharedManga` shows nothing for chapters where it isn't bound (iOS).
 */
fun Module.chapterTranslateRequests() {
    single {
        ChapterTranslateRequests(
            queue = get(),
            setup = DefaultChapterTranslateSetup(get(), get(), get(), get(), get()),
            notifier = get(),
            scope = chapterTranslateScope("ChapterTranslateRequests"),
        )
    }
}
