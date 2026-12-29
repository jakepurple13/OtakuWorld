package com.programmersbox.novel.shared.reader

import androidx.compose.runtime.derivedStateOf
import com.programmersbox.kmpuiviews.telemetry.TelemetrySourceNamer
import com.programmersbox.kmpuiviews.telemetry.ReadingSessionTracker
import com.programmersbox.telemetry.events.ReaderSettingChanged
import com.programmersbox.telemetry.events.OpenedFrom
import com.programmersbox.telemetry.events.ChapterOpened
import com.programmersbox.telemetry.NoOpAnalytics
import com.programmersbox.telemetry.Analytics
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.util.fastMap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation3.runtime.NavKey
import com.programmersbox.favoritesdatabase.ChapterWatched
import com.programmersbox.favoritesdatabase.toDbModel
import com.programmersbox.kmpmodels.KmpApiService
import com.programmersbox.kmpmodels.KmpChapterModel
import com.programmersbox.kmpmodels.KmpStorage
import com.programmersbox.datastore.DataStoreHandling
import com.programmersbox.kmpuiviews.domain.aitext.AiText
import com.programmersbox.kmpuiviews.domain.aitext.ChapterRecaps
import com.programmersbox.kmpuiviews.presentation.navactions.NavigationActions
import com.programmersbox.kmpuiviews.repository.FavoritesRepository
import com.programmersbox.kmpuiviews.utils.dispatchIo
import com.programmersbox.novel.shared.ChapterHolder
import com.programmersbox.novel.shared.reader.html.ChapterBlock
import com.programmersbox.novel.shared.reader.html.parseChapterHtml
import com.programmersbox.novel.shared.reader.html.plainText
import com.programmersbox.novel.shared.translate.NovelChapter
import com.programmersbox.novel.shared.translate.NovelTranslation
import com.programmersbox.novel.shared.translate.NovelTranslationFactory
import com.programmersbox.novel.shared.translate.splitPlainText
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.list
import io.github.vinceglb.filekit.name
import io.github.vinceglb.filekit.toKotlinxIoPath
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.IO
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable

private const val FAVORITE_CHECK = 2

class ReadViewModel(
    novelReader: NovelReader,
    private val chapterHolder: ChapterHolder,
    private val favoritesRepository: FavoritesRepository,
    aiText: AiText,
    private val dataStoreHandling: DataStoreHandling,
    private val analytics: Analytics = NoOpAnalytics,
    private val sourceNamer: TelemetrySourceNamer? = null,
    translationFactory: NovelTranslationFactory? = null,
) : ViewModel() {

    private val readingSession = ReadingSessionTracker(mediaType = "novel")

    /** A chapter came into view; novels count chapters as pages. */
    fun chapterShown(chapter: Int) = readingSession.pageShown(chapter, page = 0, pagesInChapter = Int.MAX_VALUE)

    /** The user scrolled to the bottom of the current chapter. */
    fun chapterEndReached() = readingSession.endReached()


    val recaps = ChapterRecaps(aiText, viewModelScope)
    /** Null until the stored value loads, so the bar never animates from a guessed default. */
    val recapEnabled: StateFlow<Boolean?> = dataStoreHandling.novelChapterRecap.asFlow()
        .map<Boolean, Boolean?> { it }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    fun setRecapEnabled(enabled: Boolean) {
        analytics.log(ReaderSettingChanged("chapter_recap", enabled.toString()))
        viewModelScope.launch { dataStoreHandling.novelChapterRecap.set(enabled) }
    }

    val isDownloaded: Boolean = novelReader.downloaded
    val headers = mutableStateMapOf<String, String>()

    private val model: Flow<LoadedChapter>? = chapterHolder.chapterModel?.load()

    val filePath: PlatformFile? = runCatching { novelReader.filePath?.let { PlatformFile(it) } }.getOrNull()
    private val modelPath: Flow<LoadedChapter>? = if (isDownloaded && filePath != null) {
        flow {
            filePath
                .list()
                .sortedBy { f -> f.name.split(".").first().toInt() }
                .fastMap { it.toKotlinxIoPath() }
                .fastMap { it.toString() }
                .let { emit(it) }
        }
            .catch { emit(emptyList()) }
            .flowOn(Dispatchers.IO)
            .map { LoadedChapter(ChapterContent.Plain(it.firstOrNull().orEmpty()), emptyMap()) }
    } else {
        model
    }

    companion object {
        fun navigateToNovelReader(
            navController: NavigationActions,
            novelTitle: String? = null,
            novelUrl: String? = null,
            novelInfoUrl: String? = null,
            downloaded: Boolean = false,
            filePath: String? = null,
            seedColor: Int? = null,
        ) {
            navController.navigate(
                NovelReader(
                    novelTitle = novelTitle,
                    novelUrl = novelUrl,
                    novelInfoUrl = novelInfoUrl,
                    downloaded = downloaded,
                    filePath = filePath,
                    seedColor = seedColor
                )
            )// { launchSingleTop = true }
        }
    }

    @Serializable
    data class NovelReader(
        val novelTitle: String? = null,
        val novelUrl: String? = null,
        val novelInfoUrl: String? = null,
        val downloaded: Boolean,
        val filePath: String? = null,
        // Cover color handed over by Details to theme the reader
        val seedColor: Int? = null,
    ) : NavKey

    val seedColor = novelReader.seedColor

    val title by lazy { novelReader.novelTitle ?: "" }

    var list by mutableStateOf<List<KmpChapterModel>>(emptyList())

    private val mangaUrl by lazy { novelReader.novelInfoUrl ?: "" }

    var currentChapter: Int by mutableIntStateOf(0)

    var content: ChapterContent by mutableStateOf(ChapterContent.Plain(""))
    var loadError: String? by mutableStateOf(null)
    var isLoadingPages by mutableStateOf(false)

    // Declared before init, which starts the first load
    private var loadPagesJob: Job? = null

    // A download shows its file's path, not a chapter's text
    private val translationController = if (isDownloaded) null else translationFactory?.create(viewModelScope)

    /** Null when this build can't translate. */
    val translation: NovelTranslation? get() = translationController

    val currentChapterModel by derivedStateOf { list.getOrNull(currentChapter) }

    /** Whether the current chapter is known to be HTML before it has loaded. */
    val loadsHtml by derivedStateOf { LNREADER_MARKER in currentChapterModel?.url.orEmpty() }

    /** The list is newest-first, so the chapter before the current one is the next index. */
    val previousChapterModel by derivedStateOf { list.getOrNull(currentChapter + 1) }

    fun requestRecap(chapter: Int) {
        val current = list.getOrNull(chapter) ?: return
        val previous = list.getOrNull(chapter + 1) ?: return
        recaps.request(current.url) {
            try {
                withContext(Dispatchers.IO) {
                    when (val content = previous.getChapterInfo().first().toContent(previous.url)) {
                        is ChapterContent.Plain -> content.text
                        is ChapterContent.Html -> content.blocks.plainText().ifBlank { null }
                        null -> null
                    }
                }
            } catch (e: Throwable) {
                currentCoroutineContext().ensureActive()
                // ChapterRecaps shows neither an Error, such as a class an extension can't find, nor a source's own cancellation
                throw if (e is Exception && e !is CancellationException) e else IllegalStateException(e.readableMessage(), e)
            }
        }
    }

    var addToFavorites by mutableStateOf(FavoriteChecker(false, 0))

    data class FavoriteChecker(val hasShown: Boolean, val count: Int, val isFavorite: Boolean = false) {
        val shouldShow: Boolean = !hasShown && count > FAVORITE_CHECK && !isFavorite
    }

    init {
        val url = chapterHolder.chapterModel?.url ?: novelReader.novelUrl
        list = chapterHolder.chapters.orEmpty()
        currentChapter = list.indexOfFirst { l -> l.url == url }.coerceIn(0, list.lastIndex.coerceAtLeast(0))

        openTranslation()
        loadPages(modelPath)
        val source = runCatching { list.getOrNull(currentChapter)?.source?.serviceName }.getOrNull()
        analytics.log(
            ChapterOpened(
                source = source?.let { sourceNamer?.name(it) ?: it } ?: "downloaded",
                mediaType = "novel",
                from = if (novelReader.downloaded) OpenedFrom.DOWNLOADS else OpenedFrom.DETAILS,
            )
        )

        favoritesRepository
            .isFavorite(url = mangaUrl)
            .dispatchIo()
            .onEach { addToFavorites = addToFavorites.copy(isFavorite = it) }
            .launchIn(viewModelScope)
    }

    var showInfo by mutableStateOf(true)

    fun addChapterToWatched(newChapter: Int, chapter: (String) -> Unit) {
        currentChapter = newChapter
        addToFavorites = addToFavorites.copy(count = addToFavorites.count + 1)
        list.getOrNull(newChapter)?.let { item ->
            recaps.onChapterChanged(item.url)
            ChapterWatched(item.url, item.name, mangaUrl)
                .let {
                    viewModelScope.launch {
                        if (!favoritesRepository.isIncognito(item.source.serviceName)) {
                            favoritesRepository.addWatched(it)
                        }
                        withContext(Dispatchers.Main) { chapter(item.name) }
                    }
                }

            loadPages(item.load())
        }
    }

    fun addToFavorites() {
        addToFavorites = addToFavorites.copy(hasShown = true)
        viewModelScope.launch {
            currentChapterModel
                ?.source
                ?.getSourceByUrlFlow(mangaUrl)
                ?.firstOrNull()
                ?.toDbModel()
                ?.let { favoritesRepository.addFavorite(it) }
        }
    }

    private fun openTranslation() {
        val controller = translationController ?: return
        val source = runCatching { list.getOrNull(currentChapter)?.source }.getOrNull() ?: return
        viewModelScope.launch {
            controller.open(mangaUrl, runCatching { source.language }.getOrNull(), isIncognito(source))
        }
    }

    private suspend fun isIncognito(source: KmpApiService?): Boolean =
        source != null && favoritesRepository.isIncognito(source.serviceName) || favoritesRepository.isIncognito(mangaUrl)

    private suspend fun showInTranslation(content: ChapterContent, index: Int) {
        val controller = translationController ?: return
        val chapter = list.getOrNull(index)?.toNovelChapter(content)
        // Newest first, so the next chapter is the index before
        val next = list.getOrNull(index - 1)
        controller.show(chapter, next?.let { model -> suspend { model.loadForTranslation() } })
    }

    private fun loadPages(chapter: Flow<LoadedChapter>?) {
        loadPagesJob?.cancel()
        val index = currentChapter
        translationController?.loading { isIncognito(list.getOrNull(index)?.source) }
        isLoadingPages = chapter != null
        if (chapter == null) return
        content = ChapterContent.Plain("")
        loadError = null
        headers.clear()
        loadPagesJob = viewModelScope.launch {
            try {
                chapter.collect {
                    ensureActive()
                    headers.clear()
                    headers.putAll(it.headers)
                    content = it.content
                    showInTranslation(it.content, index)
                }
            } catch (e: Throwable) {
                // Only a replaced load is cancelled. A source's own cancellation, such as a timeout, is a failure
                ensureActive()
                loadError = e.readableMessage()
            } finally {
                // A replaced load leaves the loading flag to the newer one
                if (isActive) isLoadingPages = false
            }
        }
    }

    fun refresh() = loadPages(list.getOrNull(currentChapter)?.load())

    override fun onCleared() {
        super.onCleared()
        analytics.log(readingSession.event())
        chapterHolder.chapterModel = null
        chapterHolder.chapters = null
    }
}

/** What the reader shows for a chapter. */
sealed interface ChapterContent {
    data class Plain(val text: String) : ChapterContent
    data class Html(val blocks: List<ChapterBlock>) : ChapterContent
}

private class LoadedChapter(val content: ChapterContent, val headers: Map<String, String>)

/** LNReader links keep the plugin's own path behind this, after the chapter's web address. */
private const val LNREADER_MARKER = "#lnr="

private fun Throwable.readableMessage() = message?.ifBlank { null } ?: "Something went wrong"

private fun KmpChapterModel.load(): Flow<LoadedChapter> = flow { emitAll(getChapterInfo()) }
    .map { storages ->
        LoadedChapter(
            content = storages.toContent(url) ?: ChapterContent.Plain(""),
            headers = storages.flatMap { it.headers.toList() }.toMap(),
        )
    }

/** Only the text: nothing is marked as read, and a failure is the caller's. */
private suspend fun KmpChapterModel.loadForTranslation(): NovelChapter? =
    toNovelChapter(withContext(Dispatchers.IO) { load().first().content })

/** Null without text. Its blocks have the same positions as those the reader shows. */
private suspend fun KmpChapterModel.toNovelChapter(content: ChapterContent): NovelChapter? {
    val blocks = when (content) {
        is ChapterContent.Html -> content.blocks
        is ChapterContent.Plain -> withContext(Dispatchers.Default) { splitPlainText(content.text) }
    }
    return if (blocks.isEmpty()) null else NovelChapter(url, name, blocks)
}

/** The first storage with a link, or null without one. */
private suspend fun List<KmpStorage>.toContent(chapterUrl: String): ChapterContent? {
    val storage = firstOrNull { it.link != null } ?: return null
    val text = storage.link.orEmpty()
    return if (storage.mimeType == "text/html") {
        ChapterContent.Html(withContext(Dispatchers.Default) { parseChapterHtml(text, chapterUrl.substringBefore(LNREADER_MARKER)) })
    } else {
        ChapterContent.Plain(text)
    }
}
