package com.programmersbox.animeworldtv.library

import com.programmersbox.favoritesdatabase.ContinueWatching
import com.programmersbox.favoritesdatabase.HistoryDao
import com.programmersbox.favoritesdatabase.ItemDao
import com.programmersbox.favoritesdatabase.NotificationItem
import com.programmersbox.favoritesdatabase.RecentModel
import com.programmersbox.kmpuiviews.repository.FavoritesRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

/** The history as the pages show it: without what is incognito, and nothing until that is known. It changes no row for that. */
class ShownHistory(private val all: HistoryDao, private val favoritesRepository: FavoritesRepository) : HistoryDao by all {
    override fun getRecentlyViewed(): Flow<List<RecentModel>> = all.getRecentlyViewed().shown({ it.url }, { it.source })

    override fun getContinueWatching(): Flow<List<ContinueWatching>> =
        all.getContinueWatching().shown({ it.itemUrl }, { it.source })

    private fun <T> Flow<List<T>>.shown(url: (T) -> String, source: (T) -> String): Flow<List<T>> =
        combine(favoritesRepository.incognitoNames()) { rows, incognito ->
            rows.filterNot { incognito.hides(url(it), source(it)) }
        }
}

/** The updates without what is incognito, for the text that a model writes about them. */
class ShownUpdates(private val all: ItemDao, private val favoritesRepository: FavoritesRepository) : ItemDao by all {
    override fun getAllNotificationsFlow(): Flow<List<NotificationItem>> =
        combine(all.getAllNotificationsFlow(), favoritesRepository.incognitoNames()) { updates, incognito ->
            updates.filterNot { incognito.hides(it.url, it.source) }
        }
}
