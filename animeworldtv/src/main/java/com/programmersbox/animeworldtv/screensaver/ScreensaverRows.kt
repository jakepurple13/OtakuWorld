package com.programmersbox.animeworldtv.screensaver

import com.programmersbox.animeworldtv.settings.readAgain
import com.programmersbox.favoritesdatabase.HistoryDao
import com.programmersbox.favoritesdatabase.ItemDao
import com.programmersbox.favoritesdatabase.ListDao
import com.programmersbox.favoritesdatabase.NotificationItem
import com.programmersbox.favoritesdatabase.RecentModel
import com.programmersbox.kmpuiviews.repository.FavoritesRepository
import com.programmersbox.kmpuiviews.repository.IncognitoNames
import kotlinx.coroutines.flow.Flow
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

    fun <T> without(rows: Flow<List<T>>, url: (T) -> String, source: (T) -> String): Flow<List<T>> =
        combine(rows, names) { rows, names ->
            rows.filterNot { url(it) in names.locked || names.incognito.hides(url(it), source(it)) }
        }.readAgain()
}

class ScreensaverItems(private val all: ItemDao, private val private: PrivateTitles) : ItemDao by all {
    override fun getAllNotificationsFlow(): Flow<List<NotificationItem>> =
        private.without(all.getAllNotificationsFlow(), { it.url }, { it.source })

    override fun getAllFavoritesCount(): Flow<Int> = private.without(all.getAllFavorites(), { it.url }, { it.source }).map { it.size }
}

class ScreensaverHistory(private val all: HistoryDao, private val private: PrivateTitles) : HistoryDao by all {
    override fun getRecentlyViewed(): Flow<List<RecentModel>> = private.without(all.getRecentlyViewed(), { it.url }, { it.source })
    override fun getAllRecentHistoryCount(): Flow<Int> = getRecentlyViewed().map { it.size }
}

class ScreensaverLists(private val all: ListDao) : ListDao by all {
    override fun getAllListsCount(): Flow<Int> = all.getAllLists().map { lists -> lists.count { !it.item.useBiometric } }.readAgain()
}
