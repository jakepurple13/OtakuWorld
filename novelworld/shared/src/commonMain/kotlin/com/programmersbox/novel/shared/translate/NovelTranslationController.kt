package com.programmersbox.novel.shared.translate

import com.programmersbox.kmpuiviews.domain.TranslationHandler
import com.programmersbox.kmpuiviews.domain.TranslationLanguages
import com.programmersbox.kmpuiviews.translation.AUTO_DETECT
import com.programmersbox.kmpuiviews.translation.LanguagePacks
import com.programmersbox.kmpuiviews.translation.TranslatorPack
import com.programmersbox.kmpuiviews.translation.files.sha1Hex
import com.programmersbox.kmpuiviews.translation.normalizeLang
import com.programmersbox.kmpuiviews.translation.primaryLang
import com.programmersbox.kmpuiviews.translation.statedLanguage
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.ExperimentalForInheritanceCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.job
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** The chapter's name is translated with its blocks, as this one. */
private const val TITLE_INDEX = -1

/** The open chapter, the next one, and the one before for a reader who goes back. */
private const val KEPT_CHAPTERS = 3

/**
 * Translates what one reader shows: the open chapter, then the next one ahead.
 *
 * Call everything on [scope]'s thread, the main one. All work is made of jobs there, and a new one first waits for
 * the cancelled ones ([ending]), which may still be saving. So a chapter file never has two runs, and the open and
 * the next chapter never use [translator] at the same time.
 */
class NovelTranslationController(
    /** One instance for everything here: its lock keeps one language pair loaded. */
    private val translator: TranslationHandler,
    private val packs: LanguagePacks,
    private val diskStore: NovelTranslationStore,
    private val diskPrefs: NovelTitlePrefs,
    /** The target language in Translation settings. */
    private val defaultTarget: Flow<String>,
    /** The "Translate the next chapter" setting. */
    private val translateNext: Flow<Boolean>,
    /** Checked each time translation turns on; false means [NovelSetup.NoEngine]. */
    private val engineReady: suspend () -> Boolean,
    private val onWifi: suspend () -> Boolean?,
    scope: CoroutineScope,
    /** For parsing, hashing and the runs. */
    private val worker: CoroutineDispatcher = Dispatchers.Default,
    /** Runs before anything saved is read. */
    private val beforeOpen: suspend () -> Unit = {},
) : NovelTranslation {
    private data class Languages(val source: String?, val target: String)

    private class Failure(val index: Int, val status: RunStatus.Stopped)

    /** Completes once everything here has stopped and is saved. */
    internal val job: Job = SupervisorJob(scope.coroutineContext[Job])
    private val scope = CoroutineScope(scope.coroutineContext + job)

    /** For loading the next chapter. Not under [job]: a source that doesn't stop mustn't hold up a reader opened after this one. */
    private val loads = scope

    private val _enabled = MutableStateFlow(false)
    private val _setup = MutableStateFlow<NovelSetup?>(null)
    private val _languages = MutableStateFlow<NovelLanguages?>(null)
    private val _nextReady = MutableStateFlow(false)

    /** The run whose texts and status show. A chapter's late results only ever reach its own run. */
    private val shown = MutableStateFlow<ChapterTranslationRun?>(null)

    /** The last single-block retranslation that failed; the block still shows its old text. */
    private val failure = MutableStateFlow<Failure?>(null)
    private val position = MutableStateFlow(START)
    private val blockFlows = mutableMapOf<Int, StateFlow<BlockState?>>()

    // The title
    private var itemUrl: String? = null
    private var stated: String? = null
    private var incognito = false
    private var gate = DiskGate()
    private var store = diskStore
    private var prefs = diskPrefs
    private var title: NovelTitleLanguages? = null

    /** On for the title. [_enabled] is also off while the open chapter is in the target language. */
    private var on = false

    /** A pick that isn't saved for the title, for this reader only. */
    private var choice: Languages? = null
    private var remember = true

    /** Null until the title's prefs are read. */
    private var langs: Languages? = null
    private var globalTarget = DEFAULT_TARGET

    // The chapter
    private var chapter: NovelChapter? = null
    private var loadNext: (suspend () -> NovelChapter?)? = null
    private var openRun: ChapterTranslationRun? = null
    private var nextRun: ChapterTranslationRun? = null

    /** The language found in the open chapter. */
    private var found: String? = null

    /** Most recent last. A chapter opened again keeps its run. */
    private val recent = ArrayDeque<ChapterTranslationRun>()

    // Jobs
    /** Parent of the user's changes, which [acting] runs one by one in the order they came. */
    private val actions = childScope()
    private val acting = Mutex()
    private val saving = Mutex()
    private val editing = Mutex()
    private var turningOn: Job? = null
    private var setupJob: Job? = null

    /** Translates the open chapter, then the next one. */
    private var work: Job? = null

    /** [work] once it is done with the open chapter. */
    private var ahead: Job? = null
    private var loadingNext: Job? = null

    /** Retranslations of single blocks. They may run beside [work] on the open chapter, never beside the next one's. */
    private val fixes = childScope()

    /** Cancelled work and unfinished saves, to wait for. */
    private val ending = mutableListOf<Job>()

    override val enabled: StateFlow<Boolean> = _enabled.asStateFlow()
    override val setup: StateFlow<NovelSetup?> = _setup.asStateFlow()
    override val languages: StateFlow<NovelLanguages?> = _languages.asStateFlow()
    override val nextReady: StateFlow<Boolean> = _nextReady.asStateFlow()

    @OptIn(ExperimentalCoroutinesApi::class)
    override val status: StateFlow<RunStatus?> = DerivedStateFlow(
        shown.flatMapLatest { it?.status ?: flowOf(null) }.combine(failure, ::statusWith)
    ) { statusWith(shown.value?.status?.value, failure.value) }

    private val titleBlock = block(TITLE_INDEX)
    override val chapterTitle: StateFlow<String?> =
        DerivedStateFlow(titleBlock.map { it.doneText() }) { titleBlock.value.doneText() }

    init {
        this.scope.launch {
            defaultTarget.distinctUntilChanged().collect { act { if (langs != null) applyLanguages() } }
        }
        this.scope.launch {
            translateNext.distinctUntilChanged().collect { wanted ->
                if (!wanted && !workingOnOpen()) stopWork()
                if (wanted && _enabled.value && !workingOnOpen() && !_nextReady.value) startWork(openToo = false)
            }
        }
        @OptIn(ExperimentalCoroutinesApi::class)
        this.scope.launch {
            shown.flatMapLatest { it?.found ?: flowOf(null) }.collect {
                // Asked again, as what is collected may be from the chapter before
                val language = shown.value?.found?.value
                if (language != null && langs?.source == null) found = language
                publishLanguages()
            }
        }
        // Frees the translator's loaded languages
        job.invokeOnCompletion { translator.clear() }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun block(index: Int): StateFlow<BlockState?> = blockFlows.getOrPut(index) {
        DerivedStateFlow(shown.flatMapLatest { it?.block(index) ?: flowOf(null) }) { shown.value?.block(index)?.value }
    }

    /** Starts a title. [statedLanguage] is its source's language. [incognito]: nothing is written to disk. */
    fun open(itemUrl: String, statedLanguage: String?, incognito: Boolean) {
        actions.coroutineContext.cancelChildren()
        stopAll()
        if (this.itemUrl != null) {
            chapter = null
            loadNext = null
        }
        this.itemUrl = itemUrl
        stated = statedLanguage(statedLanguage)
        keepIn(incognito)
        title = null
        choice = null
        remember = true
        langs = null
        openRun = null
        nextRun = null
        recent.clear()
        on = false
        _enabled.value = false
        _nextReady.value = false
        _languages.value = null
        dismissSetup()
        act {
            openTitle()
            openChapter()
        }
    }

    /**
     * Another chapter loads, or this one again; [show] follows once it is there. [incognito] is asked again, and
     * nothing is written to disk until it has answered. When it changed, chapters and picks go to the other place from
     * here on. Turned on, it keeps the title's languages and on/off state. Turned off, those are read from disk again.
     */
    fun loading(incognito: suspend () -> Boolean) {
        val url = itemUrl
        val gate = gate
        gate.hold()
        show(null, null)
        actToEnd {
            // A failed lookup says nothing new
            val now = if (url == null) null else orNull("incognito looked up", incognito)
            if (now == true) gate.close()
            gate.release()
            if (now != null && itemUrl == url && now != this.incognito) {
                keepIn(now)
                // They save to the old place
                openRun = null
                nextRun = null
                recent.clear()
                if (!now) {
                    choice = null
                    openTitle()
                }
            }
        }
    }

    /** The chapter on screen; null while it loads. [next] loads the following chapter and must not mark it read. */
    fun show(chapter: NovelChapter?, next: (suspend () -> NovelChapter?)?) {
        stopAll()
        setupJob?.cancel()
        this.chapter = chapter
        loadNext = next
        openRun = null
        nextRun = null
        found = null
        // Filled in again once this chapter is there
        _setup.update { if (it is NovelSetup.FirstRun) it.copy(detected = null, packs = emptyList()) else it }
        position.value = START
        _nextReady.value = false
        _enabled.value = on
        publishLanguages()
        if (chapter != null) act { if (langs != null) openChapter() }
    }

    override fun toggle() {
        if (itemUrl == null || turningOn?.isActive == true) return
        if (on && _enabled.value) return turnOff()
        turningOn = act {
            val languages = langs
            when {
                languages == null -> Unit
                !isEngineReady() -> _setup.value = NovelSetup.NoEngine
                title == null -> ask(languages)
                else -> turnOn()
            }
        }
    }

    override fun start(source: String?, target: String) {
        val offered = _setup.value as? NovelSetup.FirstRun ?: return
        val picked = Languages(statedLanguage(source), pickable(target) ?: return)
        dismissSetup()
        turningOn = act {
            if (!isEngineReady()) {
                _setup.value = NovelSetup.NoEngine
                return@act
            }
            // Left as offered, the title keeps following the default target
            if (picked != Languages(offered.source, offered.target)) {
                pick(picked)
                applyLanguages()
            }
            turnOn()
        }
    }

    override fun dismissSetup() {
        setupJob?.cancel()
        _setup.value = null
    }

    override fun retry() {
        val run = shown.value ?: return
        if (!_enabled.value) return
        val failed = failure.value
        failure.value = null
        if (run.status.value != RunStatus.Finished) {
            run.clearFailures()
            startWork()
        }
        if (failed != null) retranslate(failed.index)
    }

    override fun setLanguages(source: String?, target: String, remember: Boolean) {
        val picked = Languages(statedLanguage(source), pickable(target) ?: return)
        actOnTitle {
            this.remember = remember
            pick(picked)
            if (job.isActive) applyLanguages()
        }
    }

    override fun setRemember(remember: Boolean) {
        actOnTitle {
            val languages = langs ?: return@actOnTitle
            this.remember = remember
            choice = if (remember) null else languages
            saveTitle {
                if (remember) it.copy(source = languages.source ?: AUTO_DETECT, target = languages.target, remember = true)
                else it.copy(source = null, target = null, remember = false)
            }
            publishLanguages()
        }
    }

    override fun edit(index: Int, text: String) {
        val run = shown.value ?: return
        if (failure.value?.index == index) failure.value = null
        ending += toEnd { editing.withLock { withContext(worker) { run.edit(index, text) } } }
    }

    override fun retranslate(index: Int) {
        val run = shown.value ?: return
        if (!_enabled.value) return
        failure.value = null
        val pauseNext = !workingOnOpen()
        if (pauseNext) stopWork()
        val before = ending.toList()
        fixes.launch {
            before.joinAll()
            withContext(worker) { run.retranslate(index) }?.let { failure.value = Failure(index, it) }
        }
        if (pauseNext) startWork(openToo = false)
    }

    override fun retranslateChapter() {
        val old = openRun ?: return
        val target = langs?.target ?: return
        val store = store
        stopAll()
        val before = ending.toList()
        ending += toEnd {
            before.joinAll()
            orNull("deleted") { store.delete(old.itemUrl, old.chapterUrl, target) }
        }
        // The old run holds the old text. The new one reads the store only after the jobs above
        openRun = newRun(old.itemUrl, old.chapterUrl, old.blocks).also(::keep)
        if (_enabled.value) startWork()
    }

    override fun onPosition(position: ReadPosition) {
        this.position.value = position
    }

    override suspend fun recentTargets(): List<String> = prefs.recentTargets()

    override suspend fun packsNeeded(codes: List<String>): Set<String> = withContext(worker) { packs.missingOf(codes) }

    private fun childScope() = CoroutineScope(scope.coroutineContext + SupervisorJob(job))

    /** A failed retranslation shows once the chapter's own work has ended. */
    private fun statusWith(status: RunStatus?, failure: Failure?): RunStatus? = when (status) {
        is RunStatus.DownloadingPack, is RunStatus.WaitingForWifi, is RunStatus.Translating -> status
        else -> failure?.status ?: status
    }

    // These start undispatched, so they queue up in the order they were called

    private fun act(block: suspend () -> Unit): Job =
        actions.launch(start = CoroutineStart.UNDISPATCHED) { acting.withLock { block() } }

    /** Runs all of [block], also when the reader closes right away. */
    private fun toEnd(block: suspend () -> Unit): Job =
        scope.launch(start = CoroutineStart.UNDISPATCHED) { withContext(NonCancellable) { block() } }

    private fun actToEnd(block: suspend () -> Unit): Job = toEnd { acting.withLock { block() } }

    /** [actToEnd] with the title's languages there, unless another title was opened meanwhile. */
    private fun actOnTitle(block: suspend () -> Unit) {
        val url = itemUrl ?: return
        actToEnd {
            if (itemUrl != url) return@actToEnd
            // The reader closed before they were read
            if (langs == null) readTitle(url)
            block()
        }
    }

    private suspend fun isEngineReady(): Boolean = orNull("engine checked") { engineReady() } ?: false

    // Title

    private fun keepIn(incognito: Boolean) {
        this.incognito = incognito
        gate = DiskGate()
        store = if (incognito) MemoryNovelTranslationStore() else GatedNovelTranslationStore(diskStore, gate)
        prefs = if (incognito) MemoryNovelTitlePrefs(diskPrefs) else GatedNovelTitlePrefs(diskPrefs, gate)
    }

    private suspend fun readTitle(url: String) {
        beforeOpen()
        title = prefs.get(url)
        remember = title?.remember ?: true
        langs = resolveLanguages()
    }

    private suspend fun openTitle() {
        readTitle(itemUrl ?: return)
        on = title?.enabled == true && isEngineReady()
        _enabled.value = on
        publishLanguages()
    }

    // Languages

    /** The pick of this reader, then the title's, then what the source states or auto-detect, and the default target. */
    private suspend fun resolveLanguages(): Languages {
        globalTarget = pickable(defaultTarget.first()) ?: DEFAULT_TARGET
        choice?.let { return it }
        val saved = title
        return Languages(
            source = if (saved?.source != null) statedLanguage(saved.source) else stated,
            target = saved?.target?.let(::pickable) ?: globalTarget,
        )
    }

    private fun pick(picked: Languages) {
        if (remember) {
            choice = null
            saveTitle { it.copy(source = picked.source ?: AUTO_DETECT, target = picked.target, remember = true) }
        } else {
            choice = picked
        }
        val prefs = prefs
        saveInOrder { prefs.addRecentTarget(picked.target) }
    }

    private suspend fun applyLanguages() {
        val before = langs
        val languages = resolveLanguages()
        langs = languages
        publishLanguages()
        if (languages == before) return
        _nextReady.value = false
        if (_setup.value is NovelSetup.FirstRun) ask(languages)
        stopAll()
        if (_enabled.value) startWork()
    }

    private fun publishLanguages() {
        val languages = langs ?: return
        _languages.value = NovelLanguages(
            source = languages.source,
            target = languages.target,
            globalTarget = globalTarget,
            detected = found.takeIf { languages.source == null },
            remember = remember,
        )
    }

    /** Saves the title's changed entry. */
    private fun saveTitle(change: (NovelTitleLanguages) -> NovelTitleLanguages) {
        val url = itemUrl ?: return
        val prefs = prefs
        val value = change(title ?: NovelTitleLanguages(enabled = on, source = null, target = null, remember = remember))
        title = value
        saveInOrder { prefs.set(url, value) }
    }

    private fun saveInOrder(save: suspend () -> Unit) {
        toEnd { saving.withLock { orNull("languages saved", save) } }
    }

    // On and off

    /** Shows the first-run sheet at once, then what is found out for it. Only the latest call has a say. */
    private fun ask(languages: Languages) {
        setupJob?.cancel()
        fun show(packs: List<TranslatorPack>) {
            val detected = found.takeIf { languages.source == null }
            _setup.value = NovelSetup.FirstRun(languages.source, detected, languages.target, packs)
        }
        show(emptyList())
        val run = openRun
        setupJob = scope.launch {
            if (languages.source == null && found == null && run != null) {
                val before = ending.toList()
                val detecting = launch {
                    before.joinAll()
                    found = orNull("language found") {
                        withContext(worker) { statedLanguage(translator.detectLanguage(detectionSample(run.blocks))) }
                    }
                }
                // It uses the translator, so work waits for it
                ending += detecting
                detecting.join()
                publishLanguages()
                show(emptyList())
            }
            show(packsFor(languages.source ?: found, languages.target))
        }
    }

    private suspend fun packsFor(source: String?, target: String): List<TranslatorPack> = orNull("packs listed") {
        withContext(worker) {
            when (source) {
                null -> packs.missingForAnyLanguage(target)
                target -> null
                else -> packs.missing(source, target)
            }
        }
    }.orEmpty()

    private fun turnOn() {
        dismissSetup()
        on = true
        _enabled.value = true
        saveTitle { it.copy(enabled = true) }
        startWork()
    }

    private fun turnOff() {
        on = false
        _enabled.value = false
        _nextReady.value = false
        stopAll()
        saveTitle { it.copy(enabled = false) }
    }

    // Work

    private suspend fun openChapter() {
        val chapter = chapter ?: return
        if (openRun != null) return
        val run = prepare(chapter)
        // Another one came meanwhile
        if (this.chapter !== chapter) return
        // Failures from before, or from preparing it as the next chapter, get another try
        run.clearFailures()
        openRun = run
        if (_setup.value is NovelSetup.FirstRun) langs?.let(::ask)
        if (_enabled.value) startWork()
    }

    /** The chapter's run: the one it had, if its text is still the same. */
    private suspend fun prepare(chapter: NovelChapter): ChapterTranslationRun {
        val url = checkNotNull(itemUrl)
        val had = recent.find { it.chapterUrl == chapter.url }
        return withContext(worker) {
            val blocks = chapter.translatable()
            had?.takeIf { it.blocks == blocks } ?: newRun(url, chapter.url, blocks)
        }.also(::keep)
    }

    private fun newRun(itemUrl: String, chapterUrl: String, blocks: List<TranslatableBlock>) =
        ChapterTranslationRun(itemUrl, chapterUrl, blocks, translator, packs, store, onWifi)

    private fun keep(run: ChapterTranslationRun) {
        recent.removeAll { it.chapterUrl == run.chapterUrl }
        recent += run
        while (recent.size > KEPT_CHAPTERS) recent.removeFirst()
    }

    private fun NovelChapter.translatable(): List<TranslatableBlock> {
        val title = TranslatableBlock(TITLE_INDEX, "title-${sha1Hex(name).take(16)}", name, isHeading = true)
            .takeIf { name.any(Char::isLetter) }
        return listOfNotNull(title) + blocks.translatable()
    }

    private fun workingOnOpen() = work?.isActive == true && work !== ahead

    /** Shows the open chapter's run. [openToo] false: goes straight to the next chapter. */
    private fun startWork(openToo: Boolean = true) {
        val run = openRun ?: return
        val languages = langs ?: return
        stopWork()
        val before = ending.toList()
        shown.value = run
        work = scope.launch {
            before.joinAll()
            if (openToo) translateOpen(run, languages)
            // Retranslations of its blocks may still be going, and more may come while waiting
            val fixing = fixes.coroutineContext.job.children
            while (fixing.any()) fixing.toList().joinAll()
            ahead = currentCoroutineContext().job
            val end = run.status.value
            if (end == RunStatus.Finished || end is RunStatus.Incomplete) translateAhead(languages)
        }
    }

    private suspend fun translateOpen(run: ChapterTranslationRun, languages: Languages) {
        withContext(worker) {
            run.run(languages.source, languages.target) {
                // At the top, the chapter's name is what is read first
                position.value.let { if (it.first <= 0) it.copy(first = TITLE_INDEX) else it }
            }
        }
        if (run.status.value == RunStatus.SameLanguage) _enabled.value = false
    }

    /** The next chapter. Silent: whatever goes wrong, it is translated when it is opened. */
    private suspend fun translateAhead(languages: Languages) {
        if (!translateNext.first()) return
        val load = loadNext ?: return
        orNull("next one translated") {
            val run = nextRun ?: prepare(loadedNext(load) ?: return@orNull).also { nextRun = it }
            withContext(worker) { run.run(languages.source, languages.target) { START } }
            _nextReady.value = run.status.value == RunStatus.Finished
        }
    }

    /** Loads in a job of its own that [stopWork] cancels but nothing waits for: a source may not stop. */
    private suspend fun loadedNext(load: suspend () -> NovelChapter?): NovelChapter? {
        val loading = loads.async { orNull("next one loaded", load) }
        loadingNext = loading
        return loading.await()
    }

    private fun stopWork() {
        work?.let {
            it.cancel()
            ending += it
        }
        work = null
        loadingNext?.cancel()
        loadingNext = null
        ending.removeAll { it.isCompleted }
    }

    /** Stops everything that translates, and shows the original. */
    private fun stopAll() {
        stopWork()
        ending += fixes.coroutineContext.job.children
        fixes.coroutineContext.cancelChildren()
        shown.value = null
        failure.value = null
    }

    private companion object {
        const val DEFAULT_TARGET = "en"
        val START = ReadPosition(TITLE_INDEX, Int.MAX_VALUE)
    }
}

/** The code of a language in the To list, or null. It becomes part of file names. */
private fun pickable(code: String): String? = TranslationLanguages.byCode(code.normalizeLang().primaryLang())?.code

private fun BlockState?.doneText(): String? = (this as? BlockState.Done)?.text

/** Null when [block] fails, whatever the reason. Only our own cancellation goes on. */
private suspend fun <T> orNull(what: String, block: suspend () -> T): T? = try {
    block()
} catch (e: Throwable) {
    currentCoroutineContext().ensureActive()
    println("novel translations: not $what: $e")
    null
}

/**
 * A state that changes when [flow] does, without a coroutine while nobody collects it. Collectors get [current] too:
 * what [flow] has queued may be from the chapter before.
 */
@OptIn(ExperimentalForInheritanceCoroutinesApi::class)
private class DerivedStateFlow<T>(private val flow: Flow<*>, private val current: () -> T) : StateFlow<T> {
    override val value: T get() = current()
    override val replayCache: List<T> get() = listOf(value)
    override suspend fun collect(collector: FlowCollector<T>): Nothing {
        flow.map { current() }.distinctUntilChanged().collect(collector)
        awaitCancellation()
    }
}
