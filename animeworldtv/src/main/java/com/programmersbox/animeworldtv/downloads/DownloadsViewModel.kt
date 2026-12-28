package com.programmersbox.animeworldtv.downloads

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.programmersbox.anime.shared.downloads.DownloadQueueSource
import com.programmersbox.anime.shared.downloads.QueuedDownload
import com.programmersbox.animeworldtv.titles.TitleOpener
import com.programmersbox.datastore.DataStoreHandling
import com.programmersbox.favoritesdatabase.HistoryDao
import com.programmersbox.kmpmodels.SourceRepository
import com.programmersbox.kmpuiviews.repository.FavoritesRepository
import com.programmersbox.sharedcomponents.notifier.InAppNotifier
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * A saved episode with what the databases know about it.
 *
 * @param title the show, or the name of the file when nothing says which episode it is
 */
data class SavedDownload(val episode: SavedEpisode, val title: String, val imageUrl: String, val watched: Boolean)

/**
 * @param drives those that are connected
 * @param chosenDrive the id of the one that new downloads go to. It may not be connected.
 * @param queue not how far they are, for which there is [DownloadsViewModel.progress]
 */
data class DownloadsUi(
    val drives: List<DownloadDrive>,
    val chosenDrive: String,
    val queue: List<QueuedDownload>,
    val saved: List<SavedDownload>,
)

/** The downloads and the saved episodes. Nothing here asks a source. */
@OptIn(ExperimentalCoroutinesApi::class)
class DownloadsViewModel(
    private val files: EpisodeFiles,
    private val queue: DownloadQueueSource,
    private val settings: DataStoreHandling,
    favoritesRepository: FavoritesRepository,
    historyDao: HistoryDao,
    sourceRepository: SourceRepository,
    private val notifier: InAppNotifier,
) : ViewModel() {
    val opener = TitleOpener(sourceRepository, favoritesRepository, viewModelScope)

    /** The rows of the queue as they are now, by their keys. It changes several times a second. */
    val progress: StateFlow<Map<String, QueuedDownload>> = files.queue()
        .map { rows -> rows.associateBy { it.key } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    private val downloads = files.observeAll().shareIn(viewModelScope, SharingStarted.Eagerly, replay = 1)

    /** The URLs of the watched episodes. The saved position says nothing: the player clears it at the end. */
    private val watched: Flow<Set<String>> = downloads
        .map { it.saved.mapNotNullTo(mutableSetOf()) { episode -> episode.sidecar?.itemUrl } }
        .distinctUntilChanged()
        .flatMapLatest { shows ->
            if (shows.isEmpty()) return@flatMapLatest flowOf(emptySet())
            combine(shows.map(favoritesRepository::getChapters)) { chapters ->
                chapters.flatMapTo(mutableSetOf()) { rows -> rows.map { it.url } }
            }
        }

    private class Show(val title: String, val imageUrl: String)

    /** By their URLs. Not those of lists, which may be locked. */
    private val shows: Flow<Map<String, Show>> = combine(
        historyDao.getRecentlyViewed(),
        favoritesRepository.getAllFavoritesFlow(),
    ) { history, favorites ->
        // The later ones win
        history.associate { it.url to Show(it.title, it.imageUrl) } + favorites.associate { it.url to Show(it.title, it.imageUrl) }
    }

    /** Null until the drives were read and the databases have answered. */
    val ui: StateFlow<DownloadsUi?> = combine(
        downloads,
        watched,
        shows,
        settings.tvDownloadDrive.asFlow(),
    ) { downloads, watched, shows, chosenDrive ->
        DownloadsUi(
            drives = downloads.drives,
            chosenDrive = chosenDrive,
            queue = downloads.queue,
            saved = downloads.saved.map { episode ->
                val show = shows[episode.sidecar?.itemUrl]
                SavedDownload(
                    episode = episode,
                    title = when {
                        episode.sidecar == null -> episode.file.nameWithoutExtension
                        else -> show?.title ?: episode.show
                    },
                    imageUrl = show?.imageUrl.orEmpty(),
                    watched = episode.sidecar?.chapterUrl in watched,
                )
            },
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    fun cancel(download: QueuedDownload) = queue.cancel(download.key)
    fun retry(download: QueuedDownload) = queue.retry(download.key)
    fun remove(download: QueuedDownload) = queue.remove(download.key)

    /** Also when the page is left meanwhile. */
    fun delete(episodes: List<SavedEpisode>) {
        viewModelScope.launch {
            withContext(NonCancellable) {
                val left = files.delete(episodes)
                if (left.isNotEmpty()) notifier.sayNotDeleted(left.size)
            }
        }
    }

    /** For the downloads that start after this. */
    fun saveTo(drive: DownloadDrive) {
        viewModelScope.launch { settings.tvDownloadDrive.set(drive.id) }
    }
}
