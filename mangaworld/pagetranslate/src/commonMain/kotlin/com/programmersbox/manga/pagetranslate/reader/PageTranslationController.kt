package com.programmersbox.manga.pagetranslate.reader

import com.programmersbox.datastore.NewSettingsHandling
import com.programmersbox.kmpuiviews.translation.LanguagePacks
import com.programmersbox.kmpuiviews.translation.NoLanguagePacks
import com.programmersbox.kmpuiviews.translation.TranslatorPack
import com.programmersbox.kmpuiviews.translation.isAutoDetect
import com.programmersbox.kmpuiviews.translation.normalizeLang
import com.programmersbox.kmpuiviews.translation.packTimeoutMessage
import com.programmersbox.kmpuiviews.translation.primaryLang
import com.programmersbox.kmpuiviews.translation.statedLanguage
import com.programmersbox.manga.pagetranslate.PagePipeline
import com.programmersbox.manga.pagetranslate.PageStage
import com.programmersbox.manga.pagetranslate.cache.TitlePrefs
import com.programmersbox.manga.pagetranslate.cache.TitleTranslation
import com.programmersbox.manga.pagetranslate.model.LetterStyle
import com.programmersbox.manga.pagetranslate.model.PixelImage
import com.programmersbox.manga.pagetranslate.models.ModelDownload
import com.programmersbox.manga.pagetranslate.models.ModelFile
import com.programmersbox.manga.pagetranslate.models.ModelStore
import com.programmersbox.manga.pagetranslate.readers.FromRow
import com.programmersbox.manga.pagetranslate.readers.ReaderLookup
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.transformWhile
import kotlinx.coroutines.isActive
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** What has to happen before translation can be turned on. */
sealed interface SetupNeed {
    /** No target language is set. */
    data object Language : SetupNeed

    /** These model files still need downloading ([PageTranslationController.downloadModels]). */
    data class Models(val missing: List<ModelFile>) : SetupNeed

    /** No translator is available on this build. */
    data object NoEngine : SetupNeed

    /** No reader covers the source [language] (a primary subtag), or ([filesMissing]) its user reader's files are gone. */
    data class NoReader(val language: String, val filesMissing: Boolean = false) : SetupNeed

    /**
     * First toggle for a title with nothing saved: confirm From ([source], null = auto-detect) and
     * To ([target]) before anything runs. [missing] models are asked for after [PageTranslationController.start].
     * [packs] are the translator's downloads for the pair (for [PageTranslationController.pickFirstRunSource]'s
     * pick, if any), shown with their sizes; they download on the first page. They fill in after the sheet
     * shows and stay empty when they can't be told. [detectedLanguagePacks]: with auto-detect, more packs
     * download for the language found.
     */
    data class FirstRun(
        val source: String?,
        val target: String,
        val missing: List<ModelFile>,
        val packs: List<TranslatorPack> = emptyList(),
        val detectedLanguagePacks: Boolean = false,
    ) : SetupNeed
}

/**
 * Reader-side state for page translation: on/off per title, setup needs, per-page stage,
 * prefetch of the next [PREFETCH] pages, cancellation.
 *
 * Call every function from the thread [scope] runs on (the main thread in the app): page state
 * is kept in plain maps. Page pipelines run one at a time, in the order they were requested,
 * so the visible page goes first and a page URL never has two pipelines at once.
 * After [close] every call is ignored.
 */
class PageTranslationController internal constructor(
    /**
     * `chapterLang`: the language auto-detect last found in this page's chapter, or null.
     * `fresh`: skip the cache, the user picked another From or Retranslate page.
     */
    private val runPage: (url: String, image: PixelImage, source: String?, chapterLang: String?, target: String, style: LetterStyle, fresh: Boolean) -> Flow<PageStage>,
    /** Letters a page for a new target or style from its cached reading; null when it has none ([PagePipeline.reletter]). */
    private val reletterPage: suspend (url: String, source: String?, target: String, style: LetterStyle) -> Flow<PageStage>?,
    /** [PagePipeline.editBubble]. */
    private val editPage: suspend (url: String, index: Int, text: String?, target: String) -> PageStage.Done?,
    /** [PagePipeline.retranslateBubble]. */
    private val retranslateBubbleAt: suspend (url: String, index: Int, target: String) -> PageStage.Done?,
    private val packs: LanguagePacks,
    private val models: ModelStore,
    private val lookup: ReaderLookup,
    private val prefs: TitlePrefs,
    private val settings: NewSettingsHandling,
    private val scope: CoroutineScope,
    /** Whether to show the translate button. Android: `TranslationModelHandler.isAvailable`; desktop: always shown. */
    override val available: Boolean,
    /** Checked on every toggle; false means [SetupNeed.NoEngine]. Desktop: an engine is configured now. */
    private val engineReady: suspend () -> Boolean,
    private val loadImage: suspend (url: String) -> PixelImage,
    private val io: CoroutineDispatcher,
    /** True when [url] is a page of a downloaded chapter that was translated whole ([com.programmersbox.manga.pagetranslate.cache.PageStores.isTranslatedChapterPage]). */
    private val isTranslatedChapterPage: suspend (url: String) -> Boolean,
    /** Trims the page cache; [close] runs it on [trimScope]. */
    private val trimCache: suspend () -> Unit,
    /** Outlives the reader, so the trim [close] asks for is not cancelled with it. */
    private val trimScope: CoroutineScope,
) : ReaderTranslation {
    constructor(
        pipeline: PagePipeline,
        models: ModelStore,
        lookup: ReaderLookup,
        prefs: TitlePrefs,
        settings: NewSettingsHandling,
        scope: CoroutineScope,
        available: Boolean,
        engineReady: suspend () -> Boolean,
        loadImage: suspend (url: String) -> PixelImage,
        packs: LanguagePacks = NoLanguagePacks,
        isTranslatedChapterPage: suspend (url: String) -> Boolean,
        trimCache: suspend () -> Unit,
        trimScope: CoroutineScope,
    ) : this(
        runPage = { url, image, source, chapterLang, target, style, fresh ->
            pipeline.run(url, image, source, target, style, chapterLang = chapterLang, fresh = fresh)
        },
        reletterPage = { url, source, target, style -> pipeline.reletter(url, source, target, style) { loadImage(url) } },
        editPage = { url, index, text, target -> pipeline.editBubble(url, index, text, target) },
        retranslateBubbleAt = { url, index, target -> pipeline.retranslateBubble(url, index, target) },
        packs = packs,
        models = models,
        lookup = lookup,
        prefs = prefs,
        settings = settings,
        scope = scope,
        available = available,
        engineReady = engineReady,
        loadImage = loadImage,
        io = Dispatchers.IO,
        isTranslatedChapterPage = isTranslatedChapterPage,
        trimCache = trimCache,
        trimScope = trimScope,
    )

    /** Source (null = auto-detect) and target, both normalized. */
    private data class Langs(val source: String?, val target: String?)

    private val _enabled = MutableStateFlow(false)
    override val enabled: StateFlow<Boolean> = _enabled.asStateFlow()

    private val _needsSetup = MutableStateFlow<SetupNeed?>(null)
    override val needsSetup: StateFlow<SetupNeed?> = _needsSetup.asStateFlow()

    private val _languages = MutableStateFlow<PageLanguages?>(null)
    override val languages: StateFlow<PageLanguages?> = _languages.asStateFlow()

    private val _fromRows = MutableStateFlow(lookup.fromRows())
    override val fromRows: StateFlow<List<FromRow>> = _fromRows.asStateFlow()

    private val _style = MutableStateFlow<LetterStyle?>(null)
    override val style: StateFlow<LetterStyle?> = _style.asStateFlow()

    /** The style new pages are lettered in. */
    private val currentStyle get() = _style.value ?: LetterStyle()

    private val _showOriginal = MutableStateFlow(false)
    override val showOriginal: StateFlow<Boolean> = _showOriginal.asStateFlow()

    private val pages = mutableMapOf<String, MutableStateFlow<PageStage?>>()
    private val jobs = mutableMapOf<String, Job>()
    private val running = mutableSetOf<String>() // pages whose job holds runLock
    private val runLock = Mutex() // fair: pipelines and bubble changes run in request order
    private val bubbleWorks = mutableMapOf<String, MutableStateFlow<BubbleWork?>>()
    /** Parent of the bubble changes, so a new title or [close] can cancel them. */
    private val bubbleJobs = SupervisorJob(scope.coroutineContext[Job])
    private val downloadLock = Mutex() // ModelStore writes fixed `.part` names

    private var itemUrl: String? = null
    private var defaultSource: String? = null
    private var title: TitleTranslation? = null
    private var window: List<String> = emptyList()

    /** The visible chapter, keyed by its first page URL. */
    private var chapter: String? = null

    /** Auto-detected language per chapter key, so later pages start with the right reader. Memory only. */
    private val chapterLangs = mutableMapOf<String, String>()
    private var langs: Langs? = null // the languages the current page states were made with

    /** The popover's pick when not remembered for the title: beats the title's prefs, for this reader only. */
    private var choice: Langs? = null
    private var remember = true
    private var globalTarget: String? = null

    /** Done pages lettered for an older target or style, kept on screen until they are re-lettered from their cached reading. */
    private val stale = mutableMapOf<String, PageStage.Done>()

    /** Pages to read again without the cache: From changed while they were in the window, or Retranslate page. */
    private val fresh = mutableSetOf<String>()

    /**
     * From changed in this reader. Under auto-detect a cached reading may have been forced to the
     * old From, so every page not read since ([readSinceFromChange]) is read again, not just the window.
     */
    private var fromChanged = false
    private val readSinceFromChange = mutableSetOf<String>()

    /** The language each page was read as. */
    private val pageLangs = mutableMapOf<String, String>()

    /**
     * Packs whose download timed out in this reader. Later pages that need one fail at once
     * instead of waiting out the timeout again, until [retry] clears this.
     */
    private val failedPacks = mutableSetOf<String>()
    private var langJob: Job? = null
    /** Parent of the first-run pack listings, cancelled when the sheet closes. */
    private val packsJobs = SupervisorJob(scope.coroutineContext[Job])

    /** The From [SetupNeed.FirstRun.packs] are listed for: the sheet's pick, else the resolved one. */
    private var firstRunSource: String? = null
    private var openJob: Job? = null
    private var toggleJob: Job? = null
    private var persistJob: Job? = null
    private var autoOnJob: Job? = null
    private var closed = false

    /** The user turned translation off in this reader: a translated chapter no longer turns it on. */
    private var userTurnedOff = false

    /** Chapters (by first page) already checked for [isTranslatedChapterPage], so each is asked once. */
    private val autoChecked = mutableSetOf<String>()

    /** Translation is on only for this reader (a translated chapter turned it on), so nothing saves it as on. */
    private var sessionOnly = false

    init {
        scope.launch {
            lookup.readers.collect {
                _fromRows.value = lookup.fromRows()
                readCoveredAgain()
            }
        }
        // The first-run sheet's To is the global target (the title has none saved yet): follow it while the sheet shows.
        scope.launch {
            settings.translationTargetLanguage.asFlow().collect { code ->
                val need = _needsSetup.value as? SetupNeed.FirstRun ?: return@collect
                val target = code.normalizeLang().ifEmpty { null } ?: return@collect
                if (choice != null || target == need.target) return@collect
                _needsSetup.value = need.copy(target = target, packs = emptyList(), detectedLanguagePacks = false)
                listFirstRunPacks()
            }
        }
    }

    /**
     * A reader was added or given more languages: [PageStage.NoReader] pages whose language a
     * reader now reads start over, the window at once when translation is on, others when visible.
     */
    private suspend fun readCoveredAgain() {
        val waiting = pages.values.mapNotNull { (it.value as? PageStage.NoReader)?.language }.toSet()
        if (waiting.isEmpty()) return
        val covered = withContext(io) { waiting.filter { lang -> lookup.scriptFor(lang)?.let(lookup::hasFiles) == true }.toSet() }
        if (covered.isEmpty() || closed) return
        for (s in pages.values) {
            val stage = s.value
            if (stage is PageStage.NoReader && stage.language in covered) s.value = null
        }
        if (_enabled.value) runWindow()
    }

    override fun pageState(url: String): StateFlow<PageStage?> = state(url).asStateFlow()

    /** The lettered page as a `file://` URL when [url] is translated and translation is on, else [url]. */
    override fun displayUrl(url: String): String {
        if (closed || !_enabled.value) return url
        val done = pages[url]?.value as? PageStage.Done ?: return url
        // Spaces encoded like the reader's downloaded pages, e.g. macOS "Application Support".
        val path = done.renderedPath.replace('\\', '/').replace(" ", "%20")
        return if (path.startsWith("/")) "file://$path" else "file:///$path"
    }

    /** Starts a title. [sourceLang] is the source's language (`KmpApiService.language`). */
    override fun open(itemUrl: String, sourceLang: String?) {
        if (closed) return
        openJob?.cancel()
        toggleJob?.cancel()
        langJob?.cancel()
        packsJobs.cancelChildren()
        autoOnJob?.cancel()
        stopAll()
        bubbleJobs.cancelChildren()
        bubbleWorks.values.forEach { it.value = null }
        pages.values.forEach { it.value = null }
        _enabled.value = false
        userTurnedOff = false
        sessionOnly = false
        autoChecked.clear()
        _needsSetup.value = null
        _languages.value = null
        _style.value = null
        _showOriginal.value = false
        this.itemUrl = itemUrl
        defaultSource = sourceLang
        title = null
        window = emptyList()
        chapter = null
        chapterLangs.clear()
        choice = null
        remember = true
        stale.clear()
        fresh.clear()
        fromChanged = false
        readSinceFromChange.clear()
        pageLangs.clear()
        failedPacks.clear()
        openJob = scope.launch {
            val saved = withContext(io) { prefs.get(itemUrl) }
            title = saved
            remember = saved?.remember ?: true
            _style.value = saved?.style ?: LetterStyle()
            val l = resolveLangs(saved, sourceLang)
            publishLanguages(l)
            if (saved?.enabled == true && setupNeed(l) == null) enable(l)
        }
    }

    /**
     * Off: cancels all pages and shows originals. On: if setup is needed, [needsSetup] says what
     * and translation stays off; otherwise runs the visible window. Either way it is remembered for the title.
     */
    override fun toggle() {
        val item = itemUrl
        if (closed || item == null || toggleJob?.isActive == true) return
        sessionOnly = false
        if (_enabled.value) {
            userTurnedOff = true
            _enabled.value = false
            _showOriginal.value = false
            stopAll()
            persist(item, false)
            return
        }
        turnOn(item, confirmed = false)
    }

    override fun start() {
        val item = itemUrl
        if (closed || item == null || toggleJob?.isActive == true || _needsSetup.value !is SetupNeed.FirstRun) return
        packsJobs.cancelChildren()
        persist(item, false)
        turnOn(item, confirmed = true)
    }

    override fun dismissSetup() {
        packsJobs.cancelChildren()
        _needsSetup.value = null
    }

    override fun pickFirstRunSource(source: String?) {
        val need = _needsSetup.value as? SetupNeed.FirstRun ?: return
        if (closed) return
        val picked = source?.normalizeLang()?.takeUnless { it.isAutoDetect() }
        if (picked == firstRunSource) return
        firstRunSource = picked
        _needsSetup.value = need.copy(packs = emptyList(), detectedLanguagePacks = false)
        listFirstRunPacks()
    }

    override fun retry(url: String) {
        if (closed || pages[url]?.value !is PageStage.Failed) return
        failedPacks.clear() // the user may be on Wi-Fi now
        jobs.remove(url)?.cancel()
        stale.remove(url)
        state(url).value = null
        if (_enabled.value && url in window) runWindow()
    }

    override fun bubbleWork(url: String): StateFlow<BubbleWork?> = work(url).asStateFlow()

    override fun editBubble(url: String, index: Int, text: String?) =
        changeBubble(url, index, "Couldn't save this edit.") { target -> editPage(url, index, text, target) }

    override fun retranslateBubble(url: String, index: Int) =
        changeBubble(url, index, "Couldn't retranslate this bubble.") { target -> retranslateBubbleAt(url, index, target) }

    /**
     * Runs [change] under [runLock], after the page jobs asked for before it, so it never races
     * one. Its Done replaces the page's (and the held old lettering of a page waiting to be
     * re-lettered, which then keeps the change). Not cancelled when the page leaves the window:
     * the change is saved either way. [change] gets the target the page shows when it runs, so it
     * edits that lettering's reading.
     */
    private fun changeBubble(url: String, index: Int, failure: String, change: suspend (target: String) -> PageStage.Done?) {
        if (closed || !_enabled.value) return
        val done = pages[url]?.value as? PageStage.Done ?: return
        if (index !in done.result.bubbles.indices) return
        val work = work(url)
        work.value = BubbleWork(index)
        scope.launch(bubbleJobs) {
            val updated = try {
                runLock.withLock {
                    val shown = (pages[url]?.value as? PageStage.Done ?: done).result.targetLang
                    change(shown)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                println("pagetranslate: bubble $index of $url failed: $e")
                null
            }
            if (updated == null) {
                // A Retranslate page asked for after this change cleared its work: no stale chip.
                if (work.value == BubbleWork(index)) work.value = BubbleWork(index, failure)
                return@launch
            }
            val state = state(url)
            if (state.value is PageStage.Done) state.value = updated
            if (url in stale) stale[url] = updated
            if (work.value == BubbleWork(index)) work.value = null
        }
    }

    private fun work(url: String) = bubbleWorks.getOrPut(url) { MutableStateFlow(null) }

    /** [confirmed]: the first-run step was answered (or isn't needed because the title is saved). */
    private fun turnOn(item: String, confirmed: Boolean) {
        // A pick made before this toggle lands first. Captured now, so it never waits on itself.
        val picking = langJob
        toggleJob = scope.launch {
            openJob?.join()
            picking?.join()
            val l = resolveLangs(title, defaultSource)
            publishLanguages(l)
            val need = setupNeed(l)
            val firstRun = !confirmed && title == null && need !is SetupNeed.NoEngine && need !is SetupNeed.NoReader && l.target != null
            _needsSetup.value = if (firstRun) {
                // The global target may have changed since it was resolved, before the target follower could see a FirstRun.
                val target = if (choice == null) settings.translationTargetLanguage.get().normalizeLang().ifEmpty { null } ?: l.target else l.target
                SetupNeed.FirstRun(l.source, target, (need as? SetupNeed.Models)?.missing.orEmpty())
            } else {
                need
            }
            if (firstRun) {
                firstRunSource = l.source
                listFirstRunPacks()
            }
            if (firstRun || need != null) return@launch
            enable(l)
            persist(item, true)
        }
    }

    /**
     * Fills the showing [SetupNeed.FirstRun]'s packs in the background, so the sheet never waits on
     * them. A result for an older pick or target is dropped; closing the sheet cancels the listings.
     */
    private fun listFirstRunPacks() {
        val need = _needsSetup.value as? SetupNeed.FirstRun ?: return
        val source = firstRunSource
        val target = need.target
        scope.launch(packsJobs) {
            val (listed, detected) = firstRunPacks(source, target)
            val now = _needsSetup.value as? SetupNeed.FirstRun ?: return@launch
            if (closed || firstRunSource != source || now.target != target) return@launch
            _needsSetup.value = now.copy(packs = listed, detectedLanguagePacks = detected)
        }
    }

    /**
     * The translator's downloads for the first-run sheet, and whether more follow for the detected
     * language. For auto-detect only what any language needs; none when they can't be told.
     */
    private suspend fun firstRunPacks(source: String?, target: String): Pair<List<TranslatorPack>, Boolean> = try {
        withContext(io) {
            if (source != null) {
                packs.missing(source.primaryLang(), target.primaryLang()) to false
            } else {
                packs.missingForAnyLanguage(target.primaryLang())?.let { it to true } ?: (emptyList<TranslatorPack>() to false)
            }
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        println("pagetranslate: couldn't list translator packs: $e")
        emptyList<TranslatorPack>() to false
    }

    /** [urls] are the chapter's pages and [index] the visible one; runs it and the next [PREFETCH]. */
    override fun onPageVisible(urls: List<String>, index: Int) {
        if (closed) return
        val wasVisible = window.firstOrNull()
        val wasChapter = chapter
        window = urls.drop(index).take(1 + PREFETCH)
        chapter = urls.firstOrNull()
        val visible = window.firstOrNull()
        // A prefetch page waiting on a pack download (minutes off Wi-Fi) would hold runLock ahead
        // of the newly visible page and the user's bubble changes: it goes back in the queue.
        if (visible != wasVisible) {
            running.filter { it != visible && pages[it]?.value is PageStage.DownloadingPack }.forEach(::cancelPage)
        }
        // A bubble failure is told on its page only while that page is the visible one.
        for ((url, work) in bubbleWorks) if (url != visible && work.value?.failure != null) work.value = null
        langs?.let(::publishLanguages)
        val firstPage = chapter
        when {
            // Translation that a translated chapter turned on ends with that chapter's run.
            _enabled.value && sessionOnly && firstPage != null && firstPage != wasChapter -> keepOnIfTranslated(firstPage)
            _enabled.value -> runWindow()
            firstPage != null -> autoEnableIfTranslated(firstPage)
        }
    }

    /**
     * The visible chapter changed while translation is on only because a translated chapter turned
     * it on: it stays on for another translated chapter and goes off for any other. Nothing runs
     * for the new chapter until this is known. Neither [userTurnedOff] nor the title's prefs change.
     */
    private fun keepOnIfTranslated(firstPage: String) {
        autoChecked += firstPage
        autoOnJob?.cancel()
        autoOnJob = scope.launch {
            if (withContext(io) { isTranslatedChapterPage(firstPage) }) {
                if (_enabled.value) runWindow()
                return@launch
            }
            if (closed) return@launch
            sessionOnly = false
            _enabled.value = false
            _showOriginal.value = false
            stopAll()
        }
    }

    /**
     * A chapter translated whole (downloaded, translated ahead) opens translated, for this reader
     * only: it is not saved for the title. Stays off after the user turned it off here, and when
     * setup is needed. Asked once per chapter.
     */
    private fun autoEnableIfTranslated(firstPage: String) {
        if (userTurnedOff || !autoChecked.add(firstPage)) return
        val open = openJob
        val toggling = toggleJob
        autoOnJob = scope.launch {
            open?.join()
            toggling?.join()
            if (_enabled.value || userTurnedOff) return@launch
            if (!withContext(io) { isTranslatedChapterPage(firstPage) }) return@launch
            val l = resolveLangs(title, defaultSource)
            publishLanguages(l)
            if (setupNeed(l) != null || _enabled.value || userTurnedOff || closed) return@launch
            sessionOnly = true
            enable(l)
        }
    }

    /**
     * Precedence: this pick, then the title's saved prefs, then the source's language, then
     * auto-detect. A new To re-letters Done pages from their cached reading; a new From reads
     * the window again (another language may need another reader) and forgets the chapter's
     * auto-detected language. Translation stays on or off as it was.
     */
    override fun setLanguages(source: String?, target: String, remember: Boolean) {
        val item = itemUrl
        if (closed || item == null) return
        val pickedTarget = target.normalizeLang().ifEmpty { return }
        val picked = Langs(source?.normalizeLang()?.takeUnless { it.isAutoDetect() }, pickedTarget)
        val previous = langJob
        // A toggle still resolving would enable() the old languages after this pick: let it finish first.
        val toggling = toggleJob
        langJob = scope.launch {
            previous?.join()
            openJob?.join()
            toggling?.join()
            this@PageTranslationController.remember = remember
            if (remember) {
                choice = null
                val saved = (title ?: newTitle(enabled = _enabled.value))
                    .copy(source = picked.source ?: TitleTranslation.AUTO_DETECT, target = pickedTarget, remember = true)
                title = saved
                save(item, saved)
            } else {
                choice = picked
            }
            saveRecentTarget(pickedTarget)
            val l = resolveLangs(title, defaultSource)
            changeLangs(l)
            publishLanguages(l)
        }
    }

    /**
     * Saved for the title whether or not Remember is on (a title never saved keeps it until it
     * is). Done pages stay on screen until they are re-lettered from their cached reading: the
     * window now if translation is on, other pages when they become visible.
     */
    override fun setStyle(style: LetterStyle) {
        val item = itemUrl
        if (closed || item == null) return
        val previous = langJob
        val toggling = toggleJob
        langJob = scope.launch {
            previous?.join()
            openJob?.join()
            toggling?.join()
            val old = currentStyle
            _style.value = style
            title?.let { saved -> title = saved.copy(style = style).also { save(item, it) } }
            val l = langs ?: return@launch // nothing translated yet
            if (old == style) return@launch
            stopAll()
            markStale(l.target, sfxTurnedOn = !old.sfx && style.sfx, targetChanged = false)
            if (_enabled.value) runWindow()
        }
    }

    /**
     * On saves the current From/To for the title; off clears the title's From/To but keeps the
     * current pair for this reader, so nothing on screen changes.
     */
    override fun setRemember(remember: Boolean) {
        val item = itemUrl
        if (closed || item == null) return
        val previous = langJob
        val toggling = toggleJob
        langJob = scope.launch {
            previous?.join()
            openJob?.join()
            toggling?.join()
            val l = resolveLangs(title, defaultSource)
            this@PageTranslationController.remember = remember
            val base = title ?: newTitle(enabled = _enabled.value)
            val saved = if (remember) {
                choice = null
                base.copy(source = l.source ?: TitleTranslation.AUTO_DETECT, target = l.target, remember = true)
            } else {
                choice = l
                base.copy(source = null, target = null, remember = false)
            }
            title = saved
            save(item, saved)
            publishLanguages(l)
        }
    }

    override fun setShowOriginal(show: Boolean) {
        if (closed || (show && !_enabled.value)) return
        _showOriginal.value = show
    }

    /**
     * Reads the visible page again without the cache (a new reading, so its edits are dropped)
     * and letters it into a new file. Queued behind the page work already asked for.
     */
    override fun retranslatePage(url: String) {
        if (closed || !_enabled.value || url != window.firstOrNull() || !state(url).value.isTerminal()) return
        jobs.remove(url)?.cancel() // a re-letter for a new target or style
        stale.remove(url)
        work(url).value = null
        state(url).value = null
        fresh += url
        runWindow()
    }

    override suspend fun recentTargets(): List<String> = withContext(io) { prefs.recentTargets() }

    override suspend fun packsNeeded(codes: List<String>): Set<String> = withContext(io) { packs.missingOf(codes) }

    /**
     * Downloads the models the current title needs. Two collectors never download at the same time.
     * If setup was waiting for them ([SetupNeed.Models]), success closes setup and turns translation on.
     */
    override fun downloadModels(): Flow<ModelDownload> {
        val title = title
        val defaultSource = defaultSource
        return flow {
            downloadLock.withLock {
                for (script in lookup.scriptsFor(resolveLangs(title, defaultSource).source) ?: emptyList()) {
                    var failed = false
                    models.ensure(script).collect {
                        if (it is ModelDownload.Failed) failed = true
                        if (it != ModelDownload.Done) emit(it)
                    }
                    if (failed) return@withLock
                }
                // Launched on [scope] before Done is emitted, so a collector that stops at Done
                // (the setup sheet closing) can't cancel turning translation on.
                scope.launch { finishModelSetup() }
                emit(ModelDownload.Done)
            }
        }.flowOn(io)
    }

    /** Models arrived while setup asked for them: close setup and turn translation on. */
    private fun finishModelSetup() {
        if (closed || _needsSetup.value !is SetupNeed.Models) return
        _needsSetup.value = null
        val item = itemUrl ?: return
        if (!_enabled.value && toggleJob?.isActive != true) turnOn(item, confirmed = true)
    }

    /** Cancels everything. Late results are dropped and later calls are ignored. */
    override fun close() {
        closed = true
        openJob?.cancel()
        toggleJob?.cancel()
        langJob?.cancel()
        packsJobs.cancel()
        autoOnJob?.cancel()
        stopAll()
        bubbleJobs.cancel()
        _enabled.value = false
        _showOriginal.value = false
        trimScope.launch(io) { trimCache() }
    }

    private fun state(url: String) = pages.getOrPut(url) { MutableStateFlow(null) }

    /** The pick, then the title's prefs, then the source's language (or auto-detect) and the global target. */
    private suspend fun resolveLangs(title: TitleTranslation?, defaultSource: String?): Langs {
        val global = settings.translationTargetLanguage.get().normalizeLang().ifEmpty { null }
        globalTarget = global
        choice?.let { return it }
        val source = (title?.source ?: defaultSource)?.normalizeLang()?.takeUnless { it.isAutoDetect() }
        val target = title?.target?.normalizeLang()?.ifEmpty { null } ?: global
        return Langs(source, target)
    }

    private fun publishLanguages(l: Langs) {
        if (closed) return
        val detected = window.firstOrNull()?.let(pageLangs::get) ?: chapter?.let(chapterLangs::get)
        val titleSource = statedLanguage(defaultSource)
        _languages.value = PageLanguages(l.source, l.target, globalTarget, detected, remember, titleSource)
    }

    /**
     * Moves page states over to [l] and runs the window if translation is on. Before the first
     * [enable] there are no states to move.
     */
    private fun changeLangs(l: Langs) {
        val old = langs ?: return
        if (old == l) return
        stopAll()
        if (old.source != l.source) {
            chapter?.let(chapterLangs::remove)
            pages.values.forEach { it.value = null }
            stale.clear()
            pageLangs.clear()
            fresh += window
            fromChanged = true
            readSinceFromChange.clear()
        } else {
            markStale(l.target, sfxTurnedOn = false, targetChanged = true)
        }
        langs = l
        if (_enabled.value) runWindow()
    }

    /**
     * Done pages lettered for another target than [target] or another style than the current one
     * are kept on screen as [stale] until they are re-lettered; other unfinished pages start over.
     * [sfxTurnedOn]: a NoText page may have sound effects to letter now, so it starts over too.
     * [targetChanged]: a SameLanguage page is only kept when the target is the same.
     */
    private fun markStale(target: String?, sfxTurnedOn: Boolean, targetChanged: Boolean) {
        val style = currentStyle
        for ((url, s) in pages) {
            when (val stage = s.value) {
                is PageStage.Done ->
                    if (stage.result.targetLang == target && stage.result.style == style) stale.remove(url) else stale.getOrPut(url) { stage }
                PageStage.NoText -> if (sfxTurnedOn) s.value = null // else no text whatever the target or size
                is PageStage.NoReader -> Unit // no reader whatever the target or style
                PageStage.SameLanguage -> if (targetChanged) s.value = null // else still nothing to translate
                else -> s.value = null
            }
        }
    }

    private suspend fun setupNeed(l: Langs): SetupNeed? {
        if (!engineReady()) return SetupNeed.NoEngine
        if (l.target == null) return SetupNeed.Language
        return withContext(io) {
            val language = l.source?.primaryLang().orEmpty()
            val scripts = lookup.scriptsFor(l.source) ?: return@withContext SetupNeed.NoReader(language)
            // A user reader's files are gone: they can't be downloaded, only added again.
            if (!scripts.all(lookup::hasFiles)) return@withContext SetupNeed.NoReader(language, filesMissing = true)
            val missing = scripts.flatMap { models.missing(it) }.distinctBy { it.name }
            if (missing.isEmpty()) null else SetupNeed.Models(missing)
        }
    }

    private fun enable(l: Langs) {
        if (closed) return
        if (langs != l) {
            stopAll()
            pages.values.forEach { it.value = null }
            stale.clear()
            langs = l
        }
        _enabled.value = true
        runWindow()
    }

    private fun persist(item: String, enabled: Boolean) {
        val value = (title ?: newTitle(enabled = false)).copy(enabled = enabled)
        title = value
        save(item, value)
    }

    /** A title saved for the first time keeps the style picked before it was. */
    private fun newTitle(enabled: Boolean) = TitleTranslation(enabled = enabled && !sessionOnly, source = null, target = null, style = currentStyle)

    private fun save(item: String, value: TitleTranslation) = writeInOrder { prefs.set(item, value) }

    private fun saveRecentTarget(code: String) = writeInOrder { prefs.addRecentTarget(code) }

    /** Chained so a quick on/off can't land on disk out of order. */
    private fun writeInOrder(write: suspend () -> Unit) {
        val previous = persistJob
        persistJob = scope.launch(io) {
            previous?.join()
            write()
        }
    }

    private fun runWindow() {
        val l = langs ?: return
        val target = l.target ?: return
        jobs.keys.filter { it !in window }.forEach(::cancelPage)
        // Requeue jobs still waiting for runLock so they line up in window order: the visible
        // page then waits at most for the run in progress, never behind queued prefetch.
        window.filter { it in jobs && it !in running }.forEach(::cancelPage)
        for (url in window) {
            if (jobs[url]?.isActive == true) continue
            val reletter = url in stale
            if (!reletter && state(url).value.isTerminal()) continue
            jobs[url] = launchPage(url, l.source, target, currentStyle, reletter)
        }
    }

    private fun stopAll() = jobs.keys.toList().forEach(::cancelPage)

    /**
     * Cancels [url]'s job and forgets its partial progress so it reruns when visible again. A page
     * waiting to be re-lettered goes back to its old lettering.
     */
    private fun cancelPage(url: String) {
        jobs.remove(url)?.cancel()
        val s = state(url)
        if (!s.value.isTerminal()) s.value = stale[url]
    }

    /** [reletter]: letter the page for [target] in [style] from its cached reading, if it still has one. */
    private fun launchPage(url: String, source: String?, target: String, style: LetterStyle, reletter: Boolean): Job = scope.launch {
        val state = state(url)
        val chapterKey = chapter
        var finished = false
        try {
            runLock.withLock {
                running += url
                try {
                    val stages = (if (reletter) reletterPage(url, source, target, style) else null) ?: run {
                        val image = withContext(io) { loadImage(url) }
                        // Looked up under runLock, so the page that ran before this one has already taught it.
                        val chapterLang = chapterKey?.let { chapterLangs[it] }
                        val readAgain = url in fresh || (source == null && fromChanged && url !in readSinceFromChange)
                        runPage(url, image, source, chapterLang, target, style, readAgain)
                    }
                    var previous: PageStage? = null
                    stages.transformWhile { stage ->
                        // A pack that already failed to download in this reader fails the page now, not after another wait.
                        if (stage is PageStage.DownloadingPack && stage.pack.id in failedPacks) {
                            emit(PageStage.Failed(packTimeoutMessage(stage.pack)))
                            return@transformWhile false
                        }
                        // The download itself failed: later pages need the same pack. Sized (offline translator) packs count
                        // any retryable failure; ML Kit packs (no size) only the stall timeout.
                        val downloading = (previous as? PageStage.DownloadingPack)?.pack
                        if (downloading != null && stage is PageStage.Failed) {
                            val failedDownload = if (downloading.bytes != null) stage.retryable else stage.message == packTimeoutMessage(downloading)
                            if (failedDownload) failedPacks += downloading.id
                        }
                        previous = stage
                        emit(stage)
                        true
                    }.collect { stage ->
                        currentCoroutineContext().ensureActive()
                        if (source == null && chapterKey != null) stage.sourceLang()?.let { chapterLangs[chapterKey] = it }
                        stage.readAs()?.let {
                            pageLangs[url] = it
                            if (url == window.firstOrNull()) langs?.let(::publishLanguages)
                        }
                        state.value = stage
                        finished = stage.isTerminal()
                        if (finished) {
                            stale.remove(url)
                            fresh.remove(url)
                            // A failed page may not have reached the cache: it is read again on retry.
                            if (stage !is PageStage.Failed) readSinceFromChange += url
                        }
                    }
                } finally {
                    running -= url
                }
            }
        } catch (e: CancellationException) {
            // Cancelled by us or the scope: rethrow. Otherwise something inside gave up; see finally.
            if (!isActive) throw e
        } catch (e: Exception) {
            if (isActive) {
                println("pagetranslate: page $url failed: $e")
                state.value = PageStage.Failed("Couldn't translate this page.")
                finished = true
            }
        } catch (e: OutOfMemoryError) { // a huge page image; the app can carry on without it
            if (isActive) {
                state.value = PageStage.Failed("This page is too large to translate.")
                finished = true
            }
        } finally {
            // Ended without a result while we still wanted it: don't leave the page stuck mid-way.
            if (!finished && isActive && !closed) state.value = PageStage.Failed("Couldn't translate this page.")
            if (jobs[url] === coroutineContext.job) jobs.remove(url)
        }
    }

    /** The language the page was read as, stated or detected. */
    private fun PageStage.readAs(): String? = when (this) {
        is PageStage.Found -> sourceLang
        is PageStage.Done -> result.sourceLang
        else -> null
    }

    /** Only a language read off this page by detection; stated or remembered ones must not reinforce themselves. */
    private fun PageStage.sourceLang(): String? = when (this) {
        is PageStage.Found -> sourceLang.takeIf { detected }
        else -> null
    }

    private fun PageStage?.isTerminal() = when (this) {
        is PageStage.Done, PageStage.NoText, is PageStage.NoReader, PageStage.SameLanguage, is PageStage.Failed -> true
        else -> false
    }

    companion object {
        /** Pages translated ahead of the visible one. */
        const val PREFETCH = 2
    }
}
