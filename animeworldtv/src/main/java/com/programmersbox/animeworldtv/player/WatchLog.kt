package com.programmersbox.animeworldtv.player

import com.programmersbox.datastore.DataStoreHandling
import com.programmersbox.favoritesdatabase.HeatMapDao
import com.programmersbox.favoritesdatabase.HistoryDao
import com.programmersbox.kmpmodels.KmpInfoModel
import com.programmersbox.kmpuiviews.presentation.details.saveRecentlyViewed
import com.programmersbox.kmpuiviews.repository.FavoritesRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Adds what is watched to the recently viewed titles and the heat map. Nothing in incognito. */
class WatchLog(
    private val historyDao: HistoryDao,
    private val heatMapDao: HeatMapDao,
    private val favoritesRepository: FavoritesRepository,
    private val dataStoreHandling: DataStoreHandling,
) {
    // Its own, because the page that started the episode may be gone before this is written
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun onEpisodeStarted(show: KmpInfoModel) {
        scope.launch {
            if (favoritesRepository.isIncognito(show.source.serviceName) || favoritesRepository.isIncognito(show.url)) return@launch
            historyDao.saveRecentlyViewed(show, favoritesRepository, dataStoreHandling)
            heatMapDao.upsertHeatMap()
        }
    }
}
