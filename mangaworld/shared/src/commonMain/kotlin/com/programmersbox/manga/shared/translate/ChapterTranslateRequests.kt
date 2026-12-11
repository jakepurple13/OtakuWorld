package com.programmersbox.manga.shared.translate

import com.programmersbox.datastore.ChapterLanguageMode
import com.programmersbox.datastore.NewSettingsHandling
import com.programmersbox.kmpmodels.KmpChapterModel
import com.programmersbox.kmpuiviews.ChapterTranslationUiState
import com.programmersbox.kmpuiviews.isRunning
import com.programmersbox.manga.pagetranslate.cache.ChapterStore
import com.programmersbox.manga.pagetranslate.cache.PageTranslatePrefs
import com.programmersbox.manga.pagetranslate.chapter.ChapterPair
import com.programmersbox.manga.pagetranslate.chapter.ChapterReadiness
import com.programmersbox.manga.pagetranslate.chapter.ChapterTranslator
import com.programmersbox.manga.pagetranslate.chapter.pickedPair
import com.programmersbox.manga.pagetranslate.di.PageTranslateAvailability
import com.programmersbox.manga.pagetranslate.model.LetterStyle
import com.programmersbox.manga.pagetranslate.models.ModelDownload
import com.programmersbox.manga.pagetranslate.models.ModelFile
import com.programmersbox.manga.pagetranslate.models.ModelStore
import com.programmersbox.manga.pagetranslate.readers.FromRow
import com.programmersbox.manga.pagetranslate.readers.ReaderLookup
import com.programmersbox.manga.pagetranslate.statedLanguage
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
import kotlin.concurrent.Volatile

/** What a Translate chapter request needs from page translation. */
interface ChapterTranslateSetup {
    /** This build translates pages: the flag the reader reads. */
    val available: Boolean

    /**
     * The pair a run starts from: auto-detect to the default target, or from [stated] (the chapters'
     * shared source language) when no built-in reader reads it. Null when no target is set.
     */
    suspend fun defaultPair(itemUrl: String, stated: String? = null): ChapterPair?

    /** Whether a reader reads [source] (null = auto-detect), and the page models still missing. */
    suspend fun readiness(source: String?): ChapterReadiness

    /** The From list's languages, with the user reader that owns each. */
    fun fromRows(): List<FromRow>

    /** True when a tap opens the prompt (Ask every time) instead of translating at once (Hold to pick). */
    suspend fun askEveryTime(): Boolean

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
    private val settings: NewSettingsHandling,
    private val lookup: ReaderLookup,
) : ChapterTranslateSetup {
    override val available: Boolean get() = availability.isAvailable

    override suspend fun defaultPair(itemUrl: String, stated: String?) = translator.defaultPair(itemUrl, stated)

    override suspend fun readiness(source: String?) = translator.readiness(source)

    override fun fromRows() = lookup.fromRows()

    override suspend fun askEveryTime() = settings.chapterLanguageMode.get() == ChapterLanguageMode.AskEveryTime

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

/** One title's chapters in a Translate chapter request. */
data class ChapterGroup(val chapters: List<KmpChapterModel>, val mangaTitle: String, val itemUrl: String)

/**
 * A Translate chapter request waiting on the prompt. [groups] hold the chapters to translate into
 * [pair]'s target; [pair] null = no language to translate to. [defaultTarget] is the target the
 * run started from; [downloaded] says the request came from Downloads; [skipped] counts the
 * chapters left out (already in the target, running, or with no source info). [checking] is true
 * while the models for a newly picked pair are checked again. [noReader] is the pair's source
 * language when no reader reads it, or ([readerFilesMissing]) when its user reader's files are gone.
 * [fromRows] fill the From list.
 */
data class ChapterPrompt(
    val groups: List<ChapterGroup>,
    val pair: ChapterPair?,
    val defaultTarget: String?,
    val missing: List<ModelFile>,
    val engineReady: Boolean,
    val downloaded: Boolean,
    val skipped: Int,
    val checking: Boolean = false,
    val noReader: String? = null,
    val readerFilesMissing: Boolean = false,
    val fromRows: List<FromRow> = emptyList(),
) {
    val chapterCount: Int get() = groups.sumOf { it.chapters.size }

    /** Nothing is missing, so Translate can run. */
    val ready: Boolean get() = pair != null && engineReady && missing.isEmpty() && noReader == null && !checking
}

/** The models [ChapterReadiness] says are missing. */
private val ChapterReadiness.missing: List<ModelFile> get() = (this as? ChapterReadiness.Missing)?.files.orEmpty()

/** The language no reader reads, if [ChapterReadiness] says so. */
private val ChapterReadiness.noReader: String? get() = (this as? ChapterReadiness.NoReader)?.language

/** True when [ChapterReadiness] says the user reader's files are gone. */
private val ChapterReadiness.readerFilesMissing: Boolean get() = (this as? ChapterReadiness.NoReader)?.filesMissing == true

/** The language every chapter's source states (normalized primary subtag), when they share one. */
internal fun List<ChapterGroup>.statedSource(): String? =
    flatMap { g -> g.chapters.map { statedLanguage(it.source.language) } }.distinct().singleOrNull()

/**
 * Translate chapter from Details and Downloads: drops chapters already queued or running and
 * chapters already translated into the pair's target, then enqueues the rest from auto-detect to
 * the default target, or holds them in [prompt] when the user picks the pair, on Ask every time,
 * the first time, and whenever something is missing. The picked pair applies to that run only.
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

    /**
     * The open prompt's chapters before the target skip, with the targets they're stored in, so a
     * picked target skips again. [total] counts the requested chapters, running ones included.
     */
    private class Run(
        val waiting: List<ChapterGroup>,
        val stored: Map<String, String>,
        val total: Int,
        val skippedNoSource: Int,
    ) {
        val running: Int get() = total - waiting.sumOf { it.chapters.size }

        /** The groups' chapters not yet in [target] (empty groups dropped), and those that are. */
        fun split(target: String?): Pair<List<ChapterGroup>, List<KmpChapterModel>> {
            val done = waiting.flatMap { g -> g.chapters.filter { target != null && stored[it.url] == target } }
            val doneUrls = done.mapTo(HashSet()) { it.url }
            val rest = waiting
                .map { g -> g.copy(chapters = g.chapters.filter { it.url !in doneUrls }) }
                .filter { it.chapters.isNotEmpty() }
            return rest to done
        }

        fun skipped(done: Int) = done + running + skippedNoSource
    }

    @Volatile
    private var run: Run? = null

    /** [pick] opens the prompt even when nothing is missing (a hold). */
    fun request(chapters: List<KmpChapterModel>, mangaTitle: String, itemUrl: String, pick: Boolean = false) =
        requestGroups(listOf(ChapterGroup(chapters, mangaTitle, itemUrl)), pick, downloaded = false, skippedNoSource = 0)

    /**
     * Chapters of one or more titles; [skippedNoSource] counts chapters left out before (no source info).
     * A mixed-title run uses the first title's lettering style for every group.
     */
    fun requestGroups(groups: List<ChapterGroup>, pick: Boolean, downloaded: Boolean, skippedNoSource: Int) {
        scope.launch { handle(groups.filter { it.chapters.isNotEmpty() }, pick, downloaded, skippedNoSource) }
    }

    private suspend fun handle(groups: List<ChapterGroup>, pick: Boolean, downloaded: Boolean, skippedNoSource: Int) {
        if (groups.isEmpty()) return
        val pair = setup.defaultPair(groups.first().itemUrl, groups.statedSource())
        val running = queue.observe().first().filter { it.state.isRunning }.map { it.chapterUrl }.toSet()
        val stored = withContext(io) {
            groups.fold(emptyMap<String, String>()) { acc, g -> acc + setup.storedTargets(g.chapters, g.mangaTitle) }
        }
        val run = Run(
            waiting = groups.map { g -> g.copy(chapters = g.chapters.filter { it.url !in running }) },
            stored = stored,
            total = groups.sumOf { it.chapters.size },
            skippedNoSource = skippedNoSource,
        )
        val (rest, done) = run.split(pair?.target)
        if (rest.isEmpty() && !pick) {
            // Only when every requested chapter is done; "next 5" and mixed picks skip silently.
            if (pair != null && done.size == run.total) {
                val notice = alreadyTranslated(done, pair.target)
                notifier.info(if (skippedNoSource > 0) "$notice · skipped $skippedNoSource" else notice)
            }
            return
        }
        if (run.waiting.all { it.chapters.isEmpty() }) return
        val readiness = if (pair == null) ChapterReadiness.Ready else setup.readiness(pair.source)
        val prompt = ChapterPrompt(
            rest, pair, pair?.target, readiness.missing, setup.engineReady(), downloaded, run.skipped(done.size),
            noReader = readiness.noReader,
            readerFilesMissing = readiness.readerFilesMissing,
            fromRows = setup.fromRows(),
        )
        if (!pick && prompt.ready && !setup.askEveryTime() && setup.promptSeen()) {
            start(rest, pair!!, prompt.skipped)
        } else {
            _modelError.value = null
            this.run = run
            _prompt.value = prompt
        }
    }

    private fun start(groups: List<ChapterGroup>, pair: ChapterPair, skipped: Int) {
        groups.forEach { queue.enqueue(it.chapters, it.mangaTitle, it.itemUrl, pair) }
        notifier.success(translatingTitle(groups.sumOf { it.chapters.size }), translatingSubtitle(pair, skipped))
    }

    /**
     * Sets the open prompt's pair for this run only, skipping again for [target] and checking its
     * models again for [source] (null = auto-detect).
     */
    fun setLanguages(source: String?, target: String) {
        val run = run ?: return
        val shown = _prompt.value ?: return
        val pair = pickedPair(source, target, shown.pair?.style ?: LetterStyle())
        val (rest, done) = run.split(pair.target)
        // Not ready until the new source's models are checked, so Translate can't run on the old list.
        _prompt.update { it?.copy(groups = rest, pair = pair, skipped = run.skipped(done.size), checking = true) }
        scope.launch {
            try {
                val readiness = setup.readiness(pair.source)
                _prompt.update {
                    if (it?.pair == pair) it.copy(missing = readiness.missing, noReader = readiness.noReader, readerFilesMissing = readiness.readerFilesMissing, checking = false) else it
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _prompt.update { if (it?.pair == pair) it.copy(checking = false) else it }
                _modelError.value = "Couldn't check the models: ${e.message ?: e::class.simpleName.orEmpty()}"
            }
        }
    }

    /**
     * Translate in the prompt: enqueues its chapters into its pair, skipping again for the pair's
     * target, and stops showing the prompt when ready. Nothing is remembered but the prompt seen.
     */
    fun confirm() {
        val prompt = _prompt.value?.takeIf { it.ready } ?: return
        val run = run ?: return
        val pair = prompt.pair!!
        _prompt.value = null
        this.run = null
        val (rest, done) = run.split(pair.target)
        if (rest.isNotEmpty()) start(rest, pair, run.skipped(done.size))
        else if (done.size == run.total) notifier.info(alreadyTranslated(done, pair.target))
        scope.launch { setup.markPromptSeen() }
    }

    fun dismiss() {
        _prompt.value = null
        _modelError.value = null
        run = null
    }

    fun cancel(chapterUrl: String) = queue.cancel(chapterUrl)

    /** [cancel], returning once the chapter is out of the queue. */
    suspend fun cancelNow(chapterUrl: String) = queue.cancelNow(chapterUrl)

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
                _prompt.value?.pair?.let { pair ->
                    val readiness = setup.readiness(pair.source)
                    _prompt.update { if (it?.pair == pair) it.copy(missing = readiness.missing, noReader = readiness.noReader, readerFilesMissing = readiness.readerFilesMissing) else it }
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

    /**
     * Row states for downloaded chapters by chapter url, from [folders] (chapter url to chapter
     * folder): queue rows, else the target stored in the folder. The stores are read again when
     * [folders] changes and whenever a queue row turns Succeeded.
     */
    fun observeFolderStates(folders: Flow<Map<String, String>>): Flow<Map<String, ChapterTranslationUiState>> {
        val rows = queue.observe().map { list -> list.associate { it.chapterUrl to it.state } }
        return flow {
            var readFor: Map<String, String>? = null
            var succeeded = emptySet<String>()
            var stored = emptyMap<String, String>()
            combine(folders, rows) { f, r -> f to r }.collect { (f, r) ->
                val nowSucceeded = r.filterValues { it is ChapterTranslationUiState.Translated }.keys
                if (f != readFor || !succeeded.containsAll(nowSucceeded)) {
                    readFor = f
                    stored = storedTargets(f)
                }
                succeeded = nowSucceeded
                emit(mergeTranslationStates(f.keys.toList(), r, stored))
            }
        }.flowOn(io)
    }

    /** The Downloads banner when no selected chapter could be translated. */
    fun notifyNothingToTranslate(skipped: Int) {
        notifier.info("Nothing to translate", "Skipped $skipped without source info")
    }
}

/** "Translating 1 chapter", or "Translating 3 chapters". */
internal fun translatingTitle(count: Int): String =
    if (count == 1) "Translating 1 chapter" else "Translating $count chapters"

/** "Auto-detect → English", plus " · skipped 2" when chapters were left out. */
internal fun translatingSubtitle(pair: ChapterPair, skipped: Int): String {
    val from = pair.source?.let(::languageName) ?: "Auto-detect"
    val line = "$from → ${languageName(pair.target)}"
    return if (skipped > 0) "$line · skipped $skipped" else line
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
            setup = DefaultChapterTranslateSetup(get(), get(), get(), get(), get(), get(), get()),
            notifier = get(),
            scope = chapterTranslateScope("ChapterTranslateRequests"),
        )
    }
}
