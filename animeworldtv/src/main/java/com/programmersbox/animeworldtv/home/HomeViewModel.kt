package com.programmersbox.animeworldtv.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.programmersbox.animeworldtv.library.ShownHistory
import com.programmersbox.animeworldtv.titles.TitleCard
import com.programmersbox.animeworldtv.titles.TitleOpener
import com.programmersbox.animeworldtv.titles.titles
import com.programmersbox.animeworldtv.titles.toTitleCard
import com.programmersbox.animeworldtv.titles.updateText
import com.programmersbox.favoritesdatabase.ContinueWatching
import com.programmersbox.favoritesdatabase.CustomList
import com.programmersbox.favoritesdatabase.HistoryDao
import com.programmersbox.favoritesdatabase.ItemDao
import com.programmersbox.favoritesdatabase.NotificationItem
import com.programmersbox.favoritesdatabase.resolvedCoverImageUrl
import com.programmersbox.kmpmodels.KmpApiService
import com.programmersbox.kmpmodels.KmpItemModel
import com.programmersbox.kmpmodels.KmpSourceInformation
import com.programmersbox.kmpmodels.SourceRepository
import com.programmersbox.kmpuiviews.repository.FavoritesRepository
import com.programmersbox.kmpuiviews.repository.ListRepository
import com.programmersbox.telemetry.events.OpenedFrom
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

private const val MAX_CARDS = 20

/** @param showAll only for a list with more titles than [cards] has */
data class HomeRow(val key: String, val title: String, val cards: List<TitleCard>, val showAll: ShowAll? = null) {
    /** The keys of everything in the row that can have focus. */
    val keys: List<String> = cards.map { it.key } + listOfNotNull(showAll?.card?.key)
}

/** The way to all titles of a list. [card] is what the Spotlight shows for it, the list itself. */
data class ShowAll(val listUuid: String, val card: TitleCard)

/** Null without cards. [card] gets the key of its card. */
private fun <T> homeRow(key: String, title: String, items: List<T>, url: (T) -> String, card: (T, String) -> TitleCard): HomeRow? =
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
        item.toTitleCard(key, OpenedFrom.RECENT)
    }

private fun showAll(list: CustomList): ShowAll? {
    val count = list.titles.size
    if (count <= MAX_CARDS) return null
    val uuid = list.item.uuid
    return ShowAll(uuid, TitleCard("showAll:$uuid", list.item.name, titles(count), "", list.resolvedCoverImageUrl(), "", source = null))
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
                TitleCard(
                    key, row.title, "", row.itemUrl, row.imageUrl, row.source, source(row.source),
                    resume = row, openedFrom = OpenedFrom.HISTORY,
                )
            }
        )
        val newestUpdates = updates.filterNot { it.isDeleted }.sortedByDescending { it.createdAt }
        add(
            homeRow("updates", "New episodes in your favorites", newestUpdates, { it.url }) { update, key ->
                TitleCard(
                    key, update.notiTitle, "", update.url, update.imageUrl.orEmpty(), update.source, source(update.source),
                    news = updateText(update.notiTitle, update.summaryText), openedFrom = OpenedFrom.NOTIFICATION,
                )
            }
        )
        add(recent)
        lists.filterNot { it.item.useBiometric }.forEach { list ->
            add(
                homeRow("list:${list.item.uuid}", "From your list “${list.item.name}”", list.list, { it.url }) { item, key ->
                    item.toTitleCard(key, source(item.source))
                }?.copy(showAll = showAll(list))
            )
        }
    }.filterNotNull()
}

internal const val UPDATE_ROW = "appUpdate"

/**
 * These rows with one for the app's own update to [version], as the last of what asks for attention. Never the first one: it
 * would get the first focus.
 */
internal fun List<HomeRow>.withUpdate(version: String): List<HomeRow> {
    if (isEmpty()) return this
    val card = TitleCard("$UPDATE_ROW:card", "AnimeWorldTV $version", "A new version is ready. Your data stays as it is.", "", "", "", source = null)
    val place = indexOfLast { it.key == "continue" || it.key == "updates" }.coerceAtLeast(0) + 1
    return take(place) + HomeRow(UPDATE_ROW, "App update", listOf(card)) + drop(place)
}

/** What the databases hold for Home. */
data class SavedRows(
    val continuing: List<ContinueWatching>,
    val updates: List<NotificationItem>,
    val lists: List<CustomList>,
)

/**
 * How long the other rows wait for what is incognito, so that Continue watching doesn't come in above the focused one. Only a
 * marked extension takes time, because the extensions have to load for it.
 */
private const val INCOGNITO_MILLIS = 3_000L

class HomeViewModel(
    private val historyDao: HistoryDao,
    itemDao: ItemDao,
    listRepository: ListRepository,
    favoritesRepository: FavoritesRepository,
    sourceRepository: SourceRepository,
) : ViewModel() {

    val opener = TitleOpener(sourceRepository, favoritesRepository, viewModelScope)

    /** Null until it is known what is incognito. */
    @OptIn(FlowPreview::class)
    private val continuing = ShownHistory(historyDao, favoritesRepository).getContinueWatching()
        .map<_, List<ContinueWatching>?> { it }
        .onStart { emit(null) }
        .debounce { if (it == null) INCOGNITO_MILLIS else 0 }

    /** Null until every database answered once, so that no row appears above the focused one. */
    val saved: StateFlow<SavedRows?> = combine(
        continuing,
        itemDao.getAllNotificationsFlow(),
        listRepository.getAllLists(),
    ) { continuing, updates, lists -> SavedRows(continuing.orEmpty(), updates, lists) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** For [homeRows]. Changes when the sources have loaded, and when an extension is added, updated or removed. */
    val sources: StateFlow<List<KmpSourceInformation>> = sourceRepository.sources

    /** Removes [card] from Continue watching. */
    fun remove(card: TitleCard) {
        viewModelScope.launch { historyDao.deleteContinueWatching(card.url) }
    }
}
