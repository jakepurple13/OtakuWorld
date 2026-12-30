package com.programmersbox.anime.shared.videoplayer

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.programmersbox.anime.shared.episodeload.EpisodeLoader
import com.programmersbox.anime.shared.videoplayer.spatial.EpisodePanel
import com.programmersbox.anime.shared.videoplayer.spatial.PlayerEpisodes
import com.programmersbox.datastore.DataStoreHandling
import com.programmersbox.favoritesdatabase.HeatMapDao
import com.programmersbox.favoritesdatabase.HistoryDao
import com.programmersbox.kmpuiviews.KmpGenericInfo
import com.programmersbox.kmpuiviews.presentation.details.openChapter
import com.programmersbox.kmpuiviews.presentation.details.saveVisit
import com.programmersbox.kmpuiviews.presentation.navactions.NavigationActions
import com.programmersbox.kmpuiviews.repository.FavoritesRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import org.koin.compose.koinInject

/** The episodes of the show that [state] plays, for a panel beside the picture. */
@Composable
fun SpatialPlayerEpisodes(state: SpatialPlayerState) {
    val episodes = state.episodes ?: return
    val (show, current) = episodes.playing
    val favorites = koinInject<FavoritesRepository>()
    val watched by remember(favorites, show.url) {
        favorites.getChapters(show.url).map { chapters -> chapters.mapTo(HashSet()) { it.url } }
    }.collectAsStateWithLifecycle(emptySet())
    EpisodePanel(
        show = show,
        current = current,
        watchedUrls = watched,
        loadingUrl = episodes.loadingUrl,
        listState = episodes.listState,
        onPlay = {
            state.menus.close()
            episodes.play(it)
        },
        isStopping = episodes.isStopping,
    )
}

/** Null when the player doesn't know its show, as with a download. A pick does what a click in Details does. */
@Composable
internal fun rememberPlayerEpisodes(
    viewModel: VideoViewModel,
    seedColor: Int?,
    genericInfo: KmpGenericInfo,
    loader: EpisodeLoader?,
    navController: NavigationActions,
): PlayerEpisodes? {
    val playing = viewModel.nowPlaying
    if (playing == null || loader == null) return null
    val historyDao = koinInject<HistoryDao>()
    val heatMapDao = koinInject<HeatMapDao>()
    val favorites = koinInject<FavoritesRepository>()
    val dataStoreHandling = koinInject<DataStoreHandling>()
    return remember(viewModel, navController) {
        // Not the screen's scope, which ends when the activity is recreated
        PlayerEpisodes(playing, loader, viewModel.viewModelScope) { episode ->
            withContext(Dispatchers.IO) {
                genericInfo.openChapter(episode, playing.show, navController, seedColor) {
                    // The next player has taken this one's place by now
                    withContext(NonCancellable) { historyDao.saveVisit(playing.show, heatMapDao, favorites, dataStoreHandling) }
                }
            }
        }
    }
}
