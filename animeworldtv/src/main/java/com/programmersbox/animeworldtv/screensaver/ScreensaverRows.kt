package com.programmersbox.animeworldtv.screensaver

import com.programmersbox.animeworldtv.settings.readAgain
import com.programmersbox.favoritesdatabase.ActivityDao
import com.programmersbox.favoritesdatabase.ActivityTable
import com.programmersbox.favoritesdatabase.DbModel
import com.programmersbox.favoritesdatabase.HistoryDao
import com.programmersbox.favoritesdatabase.ItemDao
import com.programmersbox.favoritesdatabase.ListDao
import com.programmersbox.favoritesdatabase.NotificationItem
import com.programmersbox.favoritesdatabase.RecentModel
import com.programmersbox.kmpuiviews.repository.FavoritesRepository
import com.programmersbox.kmpuiviews.repository.IncognitoNames
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map

// The screensaver shows itself to everyone in the room. So its view models get only what isn't private, also for what they
// count, and nothing until that is known.

/** What is incognito, and what is in a locked list, whatever other list it is in too. */
class PrivateTitles(listDao: ListDao, favoritesRepository: FavoritesRepository) {
    private class Names(val incognito: IncognitoNames, val locked: Set<String>)

    private val names = combine(favoritesRepository.incognitoNames(), listDao.getAllLists()) { incognito, lists ->
        Names(incognito, lists.filter { it.item.useBiometric }.flatMapTo(mutableSetOf()) { list -> list.list.map { it.url } })
    }

    /** Empty while something can't be read, because a title can have become private since. */
    fun <T> without(rows: Flow<List<T>>, url: (T) -> String, source: (T) -> String): Flow<List<T>> =
        combine(rows, names) { rows, names ->
            rows.filterNot { url(it) in names.locked || names.incognito.hides(url(it), source(it)) }
        }.orElseUntilRead(emptyList())
}

/** [value] after a read that fails, until one doesn't. */
private fun <T> Flow<T>.orElseUntilRead(value: T): Flow<T> = catch {
    emit(value)
    throw it
}.readAgain()

class ScreensaverItems(private val all: ItemDao, private val private: PrivateTitles) : ItemDao by all {
    /**
     * The favorites, without a text, if no update is left to show. They go through the filter together, or a title that has
     * just become private could come back as a favorite.
     */
    override fun getAllNotificationsFlow(): Flow<List<NotificationItem>> {
        val rows = combine(all.getAllNotificationsFlow(), all.getAllFavorites()) { updates, favorites ->
            updates.filterNot { it.isDeleted }.map { Row(it, isUpdate = true) } + favorites.map { Row(it.toItem(), isUpdate = false) }
        }
        return private.without(rows, { it.item.url }, { it.item.source })
            .map { shown -> shown.filter { it.isUpdate }.ifEmpty { shown }.map { it.item } }
    }

    private class Row(val item: NotificationItem, val isUpdate: Boolean)

    private fun DbModel.toItem() = NotificationItem(
        id = url.hashCode(),
        url = url,
        summaryText = "",
        notiTitle = title,
        imageUrl = imageUrl,
        source = source,
        contentTitle = title,
        createdAt = createdAt,
    )

    override fun getAllFavoritesCount(): Flow<Int> = private.without(all.getAllFavorites(), { it.url }, { it.source }).map { it.size }
}

class ScreensaverHistory(private val all: HistoryDao, private val private: PrivateTitles) : HistoryDao by all {
    override fun getRecentlyViewed(): Flow<List<RecentModel>> = private.without(all.getRecentlyViewed(), { it.url }, { it.source })
    override fun getAllRecentHistoryCount(): Flow<Int> = getRecentlyViewed().map { it.size }
}

class ScreensaverLists(private val all: ListDao) : ListDao by all {
    override fun getAllListsCount(): Flow<Int> = all.getAllLists().map { lists -> lists.count { !it.item.useBiometric } }.orElseUntilRead(0)
}

class ScreensaverActivity(private val all: ActivityDao) : ActivityDao by all {
    override fun observeActivity(): Flow<ActivityTable?> = all.observeActivity().readAgain()
}
