package com.programmersbox.kmpuiviews.presentation.details

import com.programmersbox.datastore.DataStoreHandling
import com.programmersbox.favoritesdatabase.HeatMapDao
import com.programmersbox.favoritesdatabase.HistoryDao
import com.programmersbox.favoritesdatabase.RecentModel
import com.programmersbox.kmpmodels.KmpInfoModel
import com.programmersbox.kmpuiviews.repository.FavoritesRepository
import kotlin.time.Clock

/** Puts [info] at the top of the recently viewed titles, and drops the oldest past the user's limit. Nothing in incognito. */
suspend fun HistoryDao.saveRecentlyViewed(
    info: KmpInfoModel,
    favoritesRepository: FavoritesRepository,
    dataStoreHandling: DataStoreHandling,
) {
    if (
        favoritesRepository.isIncognito(info.source.serviceName) ||
        favoritesRepository.isIncognito(info.url)
    ) return

    insertRecentlyViewed(
        RecentModel(
            title = info.title,
            url = info.url,
            imageUrl = info.imageUrl,
            description = info.description,
            source = info.source.serviceName,
            timestamp = Clock.System.now().toEpochMilliseconds()
        )
    )

    val save = dataStoreHandling.historySave.get()
    if (save != -1) removeOldData(save)
}

/** Records that a chapter of [info] was opened: in the recently viewed titles and in the heat map. */
suspend fun HistoryDao.saveVisit(
    info: KmpInfoModel,
    heatMapDao: HeatMapDao,
    favoritesRepository: FavoritesRepository,
    dataStoreHandling: DataStoreHandling,
) {
    saveRecentlyViewed(info, favoritesRepository, dataStoreHandling)
    heatMapDao.upsertHeatMap()
}
