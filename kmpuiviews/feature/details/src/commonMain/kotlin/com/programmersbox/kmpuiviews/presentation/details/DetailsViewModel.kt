package com.programmersbox.kmpuiviews.presentation.details

import com.programmersbox.kmpuiviews.domain.moodtags.MoodRepository
import com.programmersbox.telemetry.events.SourceError
import com.programmersbox.telemetry.events.UpdateNotificationOpened
import com.programmersbox.telemetry.events.TranslationUsed
import com.programmersbox.telemetry.events.ItemViewed
import com.programmersbox.telemetry.NoOpAnalytics
import com.programmersbox.telemetry.Analytics
import com.programmersbox.kmpuiviews.telemetry.TelemetrySourceNamer
import com.programmersbox.telemetry.events.OpenedFrom
import androidx.compose.material3.ColorScheme
import com.programmersbox.kmpuiviews.theme.SchemeInputs
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateSetOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.decodeToImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.unit.IntSize
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kmpalette.generatePalette
import com.kmpalette.palette.graphics.Palette
import com.programmersbox.favoritesdatabase.BlurHashDao
import com.programmersbox.favoritesdatabase.BlurHashItem
import com.programmersbox.favoritesdatabase.BookmarkedChapter
import com.programmersbox.favoritesdatabase.ChapterWatched
import com.programmersbox.favoritesdatabase.DbModel
import com.programmersbox.favoritesdatabase.ExceptionDao
import com.programmersbox.favoritesdatabase.toDbModel
import com.programmersbox.kmpmodels.KmpChapterModel
import com.programmersbox.kmpmodels.KmpInfoModel
import com.programmersbox.kmpmodels.KmpItemModel
import com.programmersbox.kmpmodels.SourceRepository
import com.programmersbox.kmpuiviews.ChapterDownloadUiState
import com.programmersbox.kmpuiviews.ChapterTranslationUiState
import com.programmersbox.kmpuiviews.KmpGenericInfo
import com.programmersbox.datastore.NewSettingsHandling
import com.programmersbox.kmpuiviews.domain.TranslationHandler
import com.programmersbox.kmpuiviews.domain.searchLanguagesState
import com.programmersbox.kmpuiviews.domain.searchSources
import com.programmersbox.kmpuiviews.domain.aitext.AiFeature
import com.programmersbox.kmpuiviews.domain.aitext.AiTask
import com.programmersbox.kmpuiviews.domain.aitext.AiText
import com.programmersbox.kmpuiviews.domain.aitext.AiTextPrompts
import com.programmersbox.kmpuiviews.domain.aitext.AiTextState
import com.programmersbox.kmpuiviews.presentation.Screen
import com.programmersbox.kmpuiviews.presentation.toItemModel
import com.programmersbox.telemetry.CrashReporter
import com.programmersbox.kmpuiviews.repository.BookmarkRepository
import com.programmersbox.kmpuiviews.repository.FavoritesRepository
import com.programmersbox.kmpuiviews.utils.Cached
import com.programmersbox.kmpuiviews.utils.ImageModifier
import com.programmersbox.kmpuiviews.utils.dispatchIo
import com.programmersbox.kmpuiviews.utils.printLogs
import io.github.vinceglb.filekit.dialogs.compose.util.encodeToByteArray
import com.programmersbox.kmpuiviews.utils.composables.sharedelements.SharedCoverBitmaps
import com.programmersbox.kmpuiviews.utils.composables.sharedelements.sharedItemKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.Job
import otakuworld.kmpuiviews.generated.resources.details_refresh_failed_subtitle
import otakuworld.kmpuiviews.generated.resources.details_refresh_failed
import otakuworld.kmpuiviews.generated.resources.Res
import org.jetbrains.compose.resources.getString
import com.programmersbox.sharedcomponents.notifier.InAppNotifier
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.io.encoding.Base64

class DetailsViewModel(
    //handle: SavedStateHandle,
    details: Screen.DetailsScreen.Details?,
    private val genericInfo: KmpGenericInfo,
    private val blurHashDao: BlurHashDao,
    private val sourceRepository: SourceRepository,
    private val favoritesRepository: FavoritesRepository,
    private val translationHandler: TranslationHandler,
    private val exceptionDao: ExceptionDao,
    private val imageModifier: ImageModifier,
    private val bookmarkRepository: BookmarkRepository,
    sharedCoverBitmaps: SharedCoverBitmaps,
    private val aiText: AiText,
    private val tldrCache: TldrCache,
    moodRepository: MoodRepository,
    private val crashReporter: CrashReporter,
    private val settings: NewSettingsHandling,
    private val analytics: Analytics = NoOpAnalytics,
    private val sourceNamer: TelemetrySourceNamer? = null,
    private val notifier: InAppNotifier? = null,
) : ViewModel() {

    private val openedFrom = details?.from ?: OpenedFrom.OTHER
    private var viewLogged = false


    //private val details: Screen.DetailsScreen.Details? = handle.toRoute()

    val itemModel: KmpItemModel? = details?.toItemModel(sourceRepository)
    //TODO: Fix this
    //?: handle.get<String>("model")
    //  ?.fromJson<KmpItemModel>(KmpApiService::class.java to ApiServiceDeserializer(genericInfo))

    private var detailState by mutableStateOf<DetailState>(DetailState.Loading)

    var info: KmpInfoModel? by mutableStateOf(null)

    var palette by mutableStateOf<Palette?>(null)

    /** The last color scheme built for this screen, so a rotation doesn't rebuild or re-animate it */
    internal var colorScheme: Pair<SchemeInputs, ColorScheme>? = null

    private var addRemoveFavoriteJob: Job? = null

    var favoriteListener by mutableStateOf(false)

    /** The Mood row (favorites only). */
    val moods = MoodController(moodRepository, aiText, viewModelScope, itemModel?.url, snapshotFlow { favoriteListener })

    fun suggestMoods() {
        val info = info ?: return
        moods.suggest(info.title, info.description)
    }
    var chapters: List<ChapterWatched> by mutableStateOf(emptyList())
    val bookmarkedChapterUrls = mutableStateSetOf<String>()

    val selectedChapterUrls = mutableStateSetOf<String>()

    val isSelecting by derivedStateOf { selectedChapterUrls.isNotEmpty() }

    var description: String by mutableStateOf("")

    var dbModel by mutableStateOf<DbModel?>(null)

    /** True when the description is long enough to be worth summarizing and an on-device engine is ready. */
    val tldrAvailable: StateFlow<Boolean> = snapshotFlow { description }
        .flatMapLatest { text ->
            if (text.isBlank() || text.length <= AiTextPrompts.TLDR_MIN_CHARS) {
                flowOf(false)
            } else {
                aiText.availability(AiFeature.Tldr, AiFeature.Tldr.prepare(text).length).map { it != null }
            }
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    private val tldrTask = AiTask(aiText, viewModelScope)
    private val cachedTldr = MutableStateFlow<TldrEntry?>(null)
    private var tldrJob: Job? = null

    val tldr: StateFlow<AiTextState> = combine(tldrTask.state, cachedTldr) { run, cached ->
        cached?.done ?: run
    }.stateIn(viewModelScope, SharingStarted.Eagerly, AiTextState.Idle)

    private val _tldrTranslating = MutableStateFlow(false)
    val tldrTranslating: StateFlow<Boolean> = _tldrTranslating.asStateFlow()

    private val _tldrTranslated = MutableStateFlow(false)

    /** True when the shown TL;DR was summarized from a translated description. */
    val tldrTranslated: StateFlow<Boolean> = _tldrTranslated.asStateFlow()

    private val tldrUrl: String? get() = itemModel?.url ?: info?.url

    /** A copy of the cover the tapped card already loaded, if any; safe to draw directly */
    val handedOffCover: ImageBitmap? = itemModel?.let { sharedCoverBitmaps.take(it.sharedItemKey()) }

    // Starts as the handed-off cover so the palette builds before Details loads the image
    var imageBitmap: ImageBitmap? by mutableStateOf(handedOffCover)
    var blurHash by mutableStateOf<BitmapPainter?>(null)
    private var blurHashItem: BlurHashItem? = null

    val downloadStates = mutableStateMapOf<String, ChapterDownloadUiState>()

    val translationStates = mutableStateMapOf<String, ChapterTranslationUiState>()

    /** True when the app can translate whole chapters; Details shows Translate only then. */
    val canTranslate: StateFlow<Boolean> = genericInfo.supportsChapterTranslation
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    /** True when chapter rows show their translation state. */
    val showTranslationStatus: StateFlow<Boolean> = genericInfo.showsChapterTranslationStatus
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    val currentState by derivedStateOf {
        (detailState as? DetailState.Success)?.let {
            it.copy(action = if (favoriteListener) DetailFavoriteAction.Remove(it.info) else DetailFavoriteAction.Add(it.info))
        } ?: detailState
    }

    /** True while [refresh] fetches the item again. */
    var isRefreshing by mutableStateOf(false)
        private set

    private var loadJob: Job? = null

    /** Other sources searched for this title after a failed load; null when no search has started. */
    var otherSources: List<OtherSourceRow>? by mutableStateOf(null)
        private set

    private var otherSourcesJob: Job? = null

    /** Failed loads that left the screen on the error: the first load plus each failed Retry. */
    var failedLoads: Int by mutableIntStateOf(0)
        private set

    val promoteFindElsewhere: Boolean get() = failedLoads >= 3

    val autoSearchOnError: StateFlow<Boolean> = settings.detailsErrorAutoSearch.asFlow()
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    // Bumped by every load, so a cancelled load finishing late can't clear a newer refresh's flag.
    private var loadGeneration = 0
    private var setupDone = false

    init {
        load(force = false)

        // Only real toggles: turning the setting on while on the error searches right away, off clears it.
        // The stored value at open is skipped; onLoadFailed reads it for the first failure.
        settings.detailsErrorAutoSearch.asFlow()
            .distinctUntilChanged()
            .drop(1)
            .onEach { on ->
                if (on) {
                    if (detailState is DetailState.Error) searchOtherSources()
                } else {
                    clearOtherSources()
                }
            }
            .launchIn(viewModelScope)

        snapshotFlow { info }
            .filterNotNull()
            .flatMapLatest {
                genericInfo.observeChapterDownloadStates(
                    chapters = it.chapters,
                    mangaTitle = it.title.ifBlank { it.url }
                )
            }
            .onEach {
                downloadStates.clear()
                downloadStates.putAll(it)
            }
            .launchIn(viewModelScope)

        snapshotFlow { info }
            .filterNotNull()
            .flatMapLatest {
                genericInfo.observeChapterTranslationStates(
                    chapters = it.chapters,
                    mangaTitle = it.title.ifBlank { it.url }
                )
            }
            .onEach {
                translationStates.clear()
                translationStates.putAll(it)
            }
            .launchIn(viewModelScope)

        combine(
            blurHashDao
                .getHash(itemModel?.imageUrl)
                .onEach { blurHashItem = it }
                .map { runCatching { it?.blurHash?.let { Base64.decode(it) }?.decodeToImageBitmap() }.getOrNull() }
                .onEach { blurHash = it?.let(::BitmapPainter) },
            snapshotFlow { imageBitmap }
        ) { hash, image -> image ?: hash }
            .filterNotNull()
            .onEach { cover ->
                runCatching { cover.generatePalette() }
                    .onSuccess { p -> palette = p }
                    .onSuccess { printLogs { it } }
                    .onFailure { e -> e.printStackTrace() }
            }
            .dispatchIo()
            .launchIn(viewModelScope)

        combine(
            snapshotFlow { favoriteListener },
            snapshotFlow { imageBitmap },
            blurHashDao.getHash(itemModel?.imageUrl),
            snapshotFlow { itemModel?.imageUrl }
        ) { f, i, b, image ->
            BlurAdd(
                bitmap = i,
                isFavorite = f,
                blurHashItem = b,
                imageUrl = image
            )
        }
            .dispatchIo()
            .onEach {
                // Older versions stored the raw image bytes as a lossy string, which never decodes
                val storedIsValid = it.blurHashItem != null && runCatching { Base64.decode(it.blurHashItem.blurHash) }.isSuccess
                if (!storedIsValid && it.bitmap != null && it.isFavorite && it.imageUrl != null) {
                    runCatching {
                        it.blurHashItem?.let { old -> blurHashDao.deleteHash(old) }
                        blurHashDao.insertHash(
                            BlurHashItem(
                                it.imageUrl,
                                Base64.encode(it.bitmap.coverThumbnail().encodeToByteArray(quality = 80))//BlurHash.encode(it.bitmap, 4, 3)
                            )
                        )
                    }
                } else if (it.blurHashItem != null && !it.isFavorite) {
                    runCatching {
                        blurHashDao.deleteHash(it.blurHashItem)
                    }
                }
            }
            .launchIn(viewModelScope)

        snapshotFlow { imageBitmap }
            .onEach {
                it
                    ?.let { bitmap -> imageModifier.startImageDescription(bitmap) }
                    ?: println("[ImageModifier] Not ready yet")
            }
            .dispatchIo()
            .launchIn(viewModelScope)

        itemModel?.url?.let { mangaUrl ->
            bookmarkRepository
                .getBookmarksForDetail(mangaUrl)
                .onEach { bookmarks ->
                    bookmarkedChapterUrls.clear()
                    bookmarkedChapterUrls.addAll(bookmarks.map { it.chapterUrl })
                }
                .launchIn(viewModelScope)
        }
    }

    class BlurAdd(
        val bitmap: ImageBitmap?,
        val isFavorite: Boolean,
        val blurHashItem: BlurHashItem?,
        val imageUrl: String?,
    )

    fun toggleBookmark(chapter: KmpChapterModel) {
        val mangaUrl = itemModel?.url ?: return
        viewModelScope.launch(Dispatchers.IO) {
            if (bookmarkRepository.hasBookmark(chapter.url)) {
                bookmarkRepository.deleteBookmark(chapter.url)
            } else {
                bookmarkRepository.insertBookmark(bookmarkFor(chapter, mangaUrl))
            }
        }
    }

    fun setBookmarked(chapters: List<KmpChapterModel>, bookmarked: Boolean) {
        val mangaUrl = itemModel?.url ?: return
        viewModelScope.launch(Dispatchers.IO) {
            chapters.forEach { chapter ->
                val has = bookmarkRepository.hasBookmark(chapter.url)
                when {
                    bookmarked && !has -> bookmarkRepository.insertBookmark(bookmarkFor(chapter, mangaUrl))
                    !bookmarked && has -> bookmarkRepository.deleteBookmark(chapter.url)
                }
            }
        }
    }

    fun restoreBookmarkState(chapters: List<KmpChapterModel>, previouslyBookmarked: Set<String>) {
        val (wasBookmarked, wasNot) = chapters.partition { it.url in previouslyBookmarked }
        setBookmarked(wasBookmarked, true)
        setBookmarked(wasNot, false)
    }

    private fun bookmarkFor(chapter: KmpChapterModel, mangaUrl: String) = BookmarkedChapter(
        chapterUrl = chapter.url,
        chapterName = chapter.name,
        parentUrl = mangaUrl,
        parentTitle = itemModel?.title ?: "",
        parentImageUrl = itemModel?.imageUrl ?: "",
        source = itemModel?.source?.serviceName ?: "",
    )

    fun toggleSelection(url: String) {
        if (!selectedChapterUrls.remove(url)) selectedChapterUrls.add(url)
    }

    fun selectAllChapters() {
        info?.chapters?.let { chapters -> selectedChapterUrls.addAll(chapters.map { it.url }) }
    }

    fun invertSelection() {
        val all = info?.chapters?.map { it.url }.orEmpty()
        val inverted = all.filterNot { it in selectedChapterUrls }
        selectedChapterUrls.clear()
        selectedChapterUrls.addAll(inverted)
    }

    fun clearSelection() {
        selectedChapterUrls.clear()
    }

    fun toggleNotify() {
        viewModelScope.launch(Dispatchers.IO) {
            dbModel
                ?.let { it.copy(shouldCheckForUpdate = !it.shouldCheckForUpdate) }
                ?.let { favoritesRepository.toggleNotify(it) }
        }
    }


    fun translateDescription(progress: MutableState<Boolean>) {
        viewModelScope.launch(Dispatchers.IO) {
            progress.value = true
            description = translationHandler.translate(info!!.description)
            analytics.log(TranslationUsed(TranslationUsed.DESCRIPTION))
            progress.value = false
        }
    }

    fun showTldr() {
        val url = tldrUrl
        val cached = url?.let { tldrCache[it] }
        if (cached != null) {
            _tldrTranslated.value = cached.translated
            cachedTldr.value = cached
            return
        }
        tldrJob?.cancel()
        // Drop any earlier error so Retry isn't shown under the Translating label
        tldrTask.reset()
        tldrJob = viewModelScope.launch(Dispatchers.IO) {
            val original = description
            _tldrTranslating.value = true
            val text = try {
                translationHandler.translate(original).also { analytics.log(TranslationUsed(TranslationUsed.TLDR)) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                original
            } finally {
                _tldrTranslating.value = false
            }
            val translated = text != original
            // On Main, like hideTldr, so a hide either cancels this before the run or resets after it
            val started = withContext(Dispatchers.Main) {
                tldrTask.start(AiFeature.Tldr, text).also { if (it) _tldrTranslated.value = translated }
            }
            if (!started) return@launch
            val result = tldrTask.state.first { it is AiTextState.Done || it is AiTextState.Error }
            if (result is AiTextState.Done && url != null) tldrCache[url] = TldrEntry(result, translated)
        }
    }

    fun hideTldr() {
        // The background cache write can still be pending when the summary finishes; keep the result
        val finished = tldrTask.state.value as? AiTextState.Done
        val url = tldrUrl
        if (finished != null && url != null && tldrCache[url] == null) tldrCache[url] = TldrEntry(finished, _tldrTranslated.value)
        tldrJob?.cancel()
        tldrJob = null
        tldrTask.reset()
        cachedTldr.value = null
        _tldrTranslating.value = false
        _tldrTranslated.value = false
    }

    /** Fetches the item from its source again, skipping and replacing the cached copy. Ignored while refreshing. */
    fun refresh() {
        if (isRefreshing || itemModel == null) return
        isRefreshing = true
        load(force = true)
    }

    /** Cancels a running [refresh]; the details already shown stay. */
    fun stopRefresh() {
        if (!isRefreshing) return
        loadGeneration++
        loadJob?.cancel()
        isRefreshing = false
    }

    private fun load(force: Boolean) {
        val model = itemModel ?: return
        val generation = ++loadGeneration
        loadJob?.cancel()
        loadJob = flow {
            val cached = if (force) null else Cached.cache[model.url]
            if (cached != null) {
                emit(Result.success(cached))
            } else {
                if (force) Cached.cache.remove(model.url)
                emitAll(model.toInfoModel())
            }
        }
            .dispatchIo()
            // Only an unexpected throw reaches crash reporting; a failure the source reports (offline, site down) doesn't.
            .catch {
                crashReporter.recordException(it)
                emit(Result.failure(it))
            }
            .onEach { result ->
                result
                    .onSuccess { onLoaded(it) }
                    .onFailure { onLoadFailed(it) }
            }
            .onCompletion { if (generation == loadGeneration) isRefreshing = false }
            .launchIn(viewModelScope)
    }

    private suspend fun onLoaded(item: KmpInfoModel) {
        clearOtherSources()
        info = item
        if (!viewLogged) {
            viewLogged = true
            val source = item.source.serviceName
            analytics.log(ItemViewed(sourceNamer?.name(source) ?: source, genericInfo.sourceType, openedFrom))
            if (openedFrom == OpenedFrom.UPDATE_NOTIFICATION) analytics.log(UpdateNotificationOpened(count = 1))
        }
        detailState = DetailState.Success(
            info = item,
            action = DetailFavoriteAction.Add(item)
        )
        description = item.description.ifEmpty { "No Description Found" }
        if (!setupDone) {
            setupDone = true
            setup(item)
        }
        Cached.cache[item.url] = item
    }

    private suspend fun onLoadFailed(error: Throwable) {
        itemModel?.source?.serviceName?.let { s ->
            analytics.log(SourceError(sourceNamer?.name(s) ?: s, SourceError.INFO, error::class.simpleName ?: "Exception"))
        }
        exceptionDao.insertException(error)
        error.printStackTrace()
        // A failed refresh keeps the details already on screen.
        if (detailState is DetailState.Success) {
            notifier?.error(getString(Res.string.details_refresh_failed), getString(Res.string.details_refresh_failed_subtitle))
        } else {
            detailState = DetailState.Error(error)
            failedLoads++
            // Only the first failure searches; a failed Retry never does
            if (failedLoads == 1 && settings.detailsErrorAutoSearch.get()) searchOtherSources()
        }
    }

    // The settings collector in init starts or clears the search; acting here too let a late "off" from
    // that collector cancel the search this call had just started.
    fun setAutoSearchOnError(on: Boolean) {
        viewModelScope.launch { settings.detailsErrorAutoSearch.set(on) }
    }

    private fun clearOtherSources() {
        otherSourcesJob?.cancel()
        otherSourcesJob = null
        otherSources = null
    }

    /** Searches every global search source but the failing one for this title. Runs once until cleared. */
    fun searchOtherSources() {
        val model = itemModel ?: return
        if (model.title.isBlank() || otherSources != null || otherSourcesJob?.isActive == true) return
        otherSourcesJob = viewModelScope.launch {
            val sources = searchLanguagesState(sourceRepository, settings).first()
                .sourcesToSearch()
                .filter { it.apiService.serviceName != model.source.serviceName }
            otherSources = sources.map {
                OtherSourceRow(
                    serviceName = it.apiService.serviceName,
                    sourceName = it.apiService.displayName,
                    status = OtherSourceStatus.Searching,
                )
            }
            searchSources(sources, model.title) { _, e -> exceptionDao.insertException(e) }
                .collect { result ->
                    val index = sources.indexOf(result.source)
                    otherSources = otherSources?.toMutableList()?.apply {
                        this[index] = this[index].copy(
                            status = if (result.items.isEmpty()) OtherSourceStatus.NoMatch else OtherSourceStatus.Found,
                            items = result.items,
                        )
                    }
                }
        }
    }

    private fun setup(info: KmpInfoModel) {
        favoritesRepository
            .isFavorite(url = info.url)
            .dispatchIo()
            .onEach { favoriteListener = it }
            .launchIn(viewModelScope)

        favoritesRepository
            .getChapters(url = info.url)
            .onEach { chapters = it }
            .launchIn(viewModelScope)

        favoritesRepository
            .getModel(url = info.url)
            .onEach { dbModel = it }
            .launchIn(viewModelScope)
    }

    fun markAs(c: KmpChapterModel, b: Boolean) {
        val chapter = ChapterWatched(
            url = c.url,
            name = c.name,
            favoriteUrl = info!!.url
        )

        viewModelScope.launch(Dispatchers.IO) {
            if (
                favoritesRepository.isIncognito(info!!.source.serviceName) ||
                favoritesRepository.isIncognito(info!!.url)
            ) return@launch

            if (b) {
                // Marking from Details is not reading, so it gets no read time.
                favoritesRepository.addWatched(chapter, stampReadTime = false)
            } else {
                favoritesRepository.removeWatched(chapter)
            }
        }
    }

    // Only touch chapters whose read state changes; re-inserting a read chapter resets its sync fields.
    fun markChaptersAs(chapters: List<KmpChapterModel>, read: Boolean) {
        val readUrls = this.chapters.map { it.url }.toSet()
        chapters
            .filter { (it.url in readUrls) != read }
            .forEach { markAs(it, read) }
    }

    fun restoreReadState(chapters: List<KmpChapterModel>, previouslyRead: Set<String>) {
        val readUrls = this.chapters.map { it.url }.toSet()
        chapters
            .filter { (it.url in readUrls) != (it.url in previouslyRead) }
            .forEach { markAs(it, it.url in previouslyRead) }
    }

    fun reread() {
        viewModelScope.launch(Dispatchers.IO) {
            chapters.forEach {
                favoritesRepository.removeWatched(it)
            }
        }
    }

    fun favoriteAction(action: DetailFavoriteAction) {
        when (action) {
            is DetailFavoriteAction.Add -> {
                val db = action.info.toDbModel(action.info.chapters.size)
                addRemoveFavoriteJob?.cancel()
                addRemoveFavoriteJob = viewModelScope.launch(Dispatchers.IO) {
                    favoritesRepository.addFavorite(db, from = OpenedFrom.DETAILS)
                }
            }

            is DetailFavoriteAction.Remove -> {
                val db = action.info.toDbModel(action.info.chapters.size)
                addRemoveFavoriteJob?.cancel()
                addRemoveFavoriteJob = viewModelScope.launch(Dispatchers.IO) {
                    favoritesRepository.removeFavorite(db, userAction = true)
                }
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        translationHandler.clear()
        imageModifier.close()
    }
}

private const val COVER_THUMBNAIL_WIDTH = 32

/** A small copy of the cover, stored as the placeholder shown before the full cover loads. */
private fun ImageBitmap.coverThumbnail(): ImageBitmap {
    val thumbWidth = minOf(width, COVER_THUMBNAIL_WIDTH).coerceAtLeast(1)
    val thumbHeight = (height * thumbWidth / width.coerceAtLeast(1)).coerceAtLeast(1)
    val thumbnail = ImageBitmap(thumbWidth, thumbHeight)
    Canvas(thumbnail).drawImageRect(
        image = this,
        dstSize = IntSize(thumbWidth, thumbHeight),
        paint = Paint().apply { filterQuality = FilterQuality.Low },
    )
    return thumbnail
}

sealed class DetailState {
    object Loading : DetailState()

    data class Success(
        val info: KmpInfoModel,
        val action: DetailFavoriteAction,
    ) : DetailState()

    data class Error(val e: Throwable) : DetailState()
}

sealed class DetailFavoriteAction {
    data class Add(val info: KmpInfoModel) : DetailFavoriteAction()
    data class Remove(val info: KmpInfoModel) : DetailFavoriteAction()
}