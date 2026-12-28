package com.programmersbox.animeworldtv.home

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.programmersbox.favoritesdatabase.ContinueWatching
import com.programmersbox.favoritesdatabase.CustomList
import com.programmersbox.favoritesdatabase.DbModel
import com.programmersbox.favoritesdatabase.HistoryDao
import com.programmersbox.favoritesdatabase.ItemDao
import com.programmersbox.favoritesdatabase.NotificationItem
import com.programmersbox.kmpmodels.KmpApiService
import com.programmersbox.kmpmodels.KmpChapterModel
import com.programmersbox.kmpmodels.KmpInfoModel
import com.programmersbox.kmpmodels.KmpItemModel
import com.programmersbox.kmpmodels.KmpSourceInformation
import com.programmersbox.kmpmodels.SourceRepository
import com.programmersbox.kmpuiviews.repository.FavoritesRepository
import com.programmersbox.kmpuiviews.repository.ListRepository
import com.programmersbox.telemetry.events.OpenedFrom
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.seconds

private const val MAX_CARDS = 20
private val LoadTimeout = 30.seconds

/**
 * One card.
 *
 * @param key unique on the whole page
 * @param description of the title itself. Empty when it isn't known.
 * @param sourceName the source's serviceName, which is known even when it isn't installed
 * @param source null when its extension isn't installed
 * @param headers for loading the cover
 * @param resume the episode to go on with. Only in Continue watching.
 * @param news what is new about it. Only in the row of updates.
 * @param openedFrom one of [OpenedFrom], for when its details open
 */
data class HomeCard(
    val key: String,
    val title: String,
    val description: String,
    val url: String,
    val imageUrl: String,
    val sourceName: String,
    val source: KmpApiService?,
    val headers: Map<String, Any> = emptyMap(),
    val resume: ContinueWatching? = null,
    val news: String = "",
    val openedFrom: String = OpenedFrom.OTHER,
)

data class HomeRow(val key: String, val title: String, val cards: List<HomeCard>)

/** Null without cards. [card] gets the key of its card. */
private fun <T> homeRow(key: String, title: String, items: List<T>, url: (T) -> String, card: (T, String) -> HomeCard): HomeRow? =
    items
        // A list or a source can have a title twice, and keys must be unique
        .distinctBy(url)
        .take(MAX_CARDS)
        .map { card(it, "$key:${url(it)}") }
        .ifEmpty { null }
        ?.let { HomeRow(key, title, it) }

/** The newest titles of [source]. Null while there are none. */
fun recentRow(source: KmpApiService, items: List<KmpItemModel>): HomeRow? =
    homeRow("recent", "Recent on ${source.displayName}", items, { it.url }) { item, key ->
        HomeCard(
            key = key,
            title = item.title,
            description = item.description,
            url = item.url,
            imageUrl = item.imageUrl,
            sourceName = item.source.serviceName,
            source = item.source,
            headers = item.extras,
            openedFrom = OpenedFrom.RECENT,
        )
    }

/**
 * The rows from top to bottom, without empty ones and lists that are locked with a PIN.
 *
 * @param recent from [recentRow]. Null while there is no source or nothing has loaded.
 * @param sources the installed ones
 */
fun homeRows(
    continuing: List<ContinueWatching>,
    updates: List<NotificationItem>,
    recent: HomeRow?,
    lists: List<CustomList>,
    sources: List<KmpSourceInformation>,
): List<HomeRow> {
    val services = sources.map { it.apiService }
    fun source(name: String) = services.find { it.serviceName == name }

    return buildList {
        add(
            homeRow("continue", "Continue watching", continuing, { it.itemUrl }) { row, key ->
                HomeCard(
                    key, row.title, "", row.itemUrl, row.imageUrl, row.source, source(row.source),
                    resume = row, openedFrom = OpenedFrom.HISTORY,
                )
            }
        )
        val newestUpdates = updates.filterNot { it.isDeleted }.sortedByDescending { it.createdAt }
        add(
            homeRow("updates", "New episodes in your favorites", newestUpdates, { it.url }) { update, key ->
                HomeCard(
                    key, update.notiTitle, "", update.url, update.imageUrl.orEmpty(), update.source, source(update.source),
                    news = update.summaryText, openedFrom = OpenedFrom.NOTIFICATION,
                )
            }
        )
        add(recent)
        lists.filterNot { it.item.useBiometric }.forEach { list ->
            add(
                homeRow("list:${list.item.uuid}", "From your list “${list.item.name}”", list.list, { it.url }) { item, key ->
                    HomeCard(
                        key, item.title, item.description, item.url, item.imageUrl, item.source, source(item.source),
                        openedFrom = OpenedFrom.LISTS,
                    )
                }
            )
        }
    }.filterNotNull()
}

/** What the databases hold for Home. [favorites] are the URLs of all favorites. */
data class SavedRows(
    val continuing: List<ContinueWatching>,
    val updates: List<NotificationItem>,
    val lists: List<CustomList>,
    val favorites: Set<String>,
)

/** How far going on with the episode of [card] is, or opening its details while its source isn't known. */
sealed interface ResumeState {
    val card: HomeCard

    data class Loading(override val card: HomeCard) : ResumeState

    /** The source gave no answer, or an error. */
    data class Failed(override val card: HomeCard) : ResumeState
    data class NotInstalled(override val card: HomeCard) : ResumeState

    /** The show no longer has the episode. */
    data class EpisodeGone(override val card: HomeCard) : ResumeState
}

class HomeViewModel(
    private val historyDao: HistoryDao,
    itemDao: ItemDao,
    listRepository: ListRepository,
    private val favoritesRepository: FavoritesRepository,
    private val sourceRepository: SourceRepository,
) : ViewModel() {

    /** Null until every database answered once, so that no row appears above the focused one. */
    val saved: StateFlow<SavedRows?> = combine(
        historyDao.getContinueWatching(),
        itemDao.getAllNotificationsFlow(),
        listRepository.getAllLists(),
        favoritesRepository.getAllFavoritesFlow(),
    ) { continuing, updates, lists, favorites ->
        SavedRows(continuing, updates, lists, favorites.mapTo(mutableSetOf()) { it.url })
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** For [homeRows]. Changes when the sources have loaded, and when an extension is added, updated or removed. */
    val sources: StateFlow<List<KmpSourceInformation>> = sourceRepository.sources

    /** Null when nothing is being resumed. */
    var resuming: ResumeState? by mutableStateOf(null)
        private set

    private var resumeJob: Job? = null

    /** Removes [card] from Continue watching. */
    fun remove(card: HomeCard) {
        viewModelScope.launch { historyDao.deleteContinueWatching(card.url) }
    }

    fun setFavorite(card: HomeCard, favorite: Boolean) {
        val model = DbModel(card.title, card.description, card.url, card.imageUrl, card.sourceName)
        viewModelScope.launch {
            if (favorite) {
                favoritesRepository.addFavorite(model, from = OpenedFrom.LONG_PRESS)
            } else {
                favoritesRepository.removeFavorite(model, userAction = true)
            }
        }
    }

    /**
     * Loads the show of [card] and hands its saved episode to [play]. Replaces a resume that still runs.
     * [resuming] stays [ResumeState.Loading] until [play] returns, so that the page never shows in between.
     *
     * @param play called on the main thread
     */
    fun resume(card: HomeCard, play: suspend (KmpChapterModel, KmpInfoModel) -> Unit) {
        val saved = card.resume ?: return
        resumeJob?.cancel()
        resuming = ResumeState.Loading(card)
        resumeJob = viewModelScope.launch {
            val source = findSource(saved.source)
            val show = source?.let { loadShow(it, saved) }
            val episode = show?.chapters?.find { it.url == saved.episodeUrl }
            val result = when {
                source == null -> ResumeState.NotInstalled(card)
                show == null -> ResumeState.Failed(card)
                episode == null -> ResumeState.EpisodeGone(card)
                else -> {
                    play(episode, show)
                    null
                }
            }
            // By now the state may belong to another resume
            ensureActive()
            resuming = result
        }
    }

    /** Hands the title of [card] to [show]. While the sources still load, that waits for its source. */
    fun open(card: HomeCard, show: (KmpItemModel) -> Unit) {
        cancelResume()
        if (card.source != null) return show(card.toItem(card.source))
        resuming = ResumeState.Loading(card)
        resumeJob = viewModelScope.launch {
            val source = findSource(card.sourceName)
            ensureActive()
            resuming = if (source == null) ResumeState.NotInstalled(card) else null
            if (source != null) show(card.toItem(source))
        }
    }

    private fun HomeCard.toItem(source: KmpApiService) =
        KmpItemModel(title, description, url, imageUrl, source).also { it.extras.putAll(headers) }

    /** Also leaves the state that a failed resume ended in. */
    fun cancelResume() {
        resumeJob?.cancel()
        resuming = null
    }

    /** Null when it isn't installed, which is known only once the sources have loaded. */
    private suspend fun findSource(name: String): KmpApiService? =
        combine(sourceRepository.sources, sourceRepository.hasLoaded) { _, hasLoaded ->
            hasLoaded to sourceRepository.toSourceByApiServiceName(name)?.apiService
        }.first { (hasLoaded, source) -> hasLoaded || source != null }.second

    /** Null when the source fails, gives nothing or takes too long. */
    private suspend fun loadShow(source: KmpApiService, saved: ContinueWatching): KmpInfoModel? {
        val item = KmpItemModel(saved.title, "", saved.itemUrl, saved.imageUrl, source)
        // Not a child of the caller, which would have to wait for a source that ignores cancelling
        val loading = viewModelScope.async(Dispatchers.IO) {
            // An outdated extension throws errors, not only exceptions
            runCatching { item.toInfoModel().firstOrNull()?.getOrNull() }.getOrNull()
        }
        return try {
            withTimeoutOrNull(LoadTimeout) { loading.await() }
        } finally {
            loading.cancel()
        }
    }
}
