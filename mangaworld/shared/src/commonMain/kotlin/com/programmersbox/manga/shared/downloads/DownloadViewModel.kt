package com.programmersbox.manga.shared.downloads

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation3.runtime.NavKey
import com.programmersbox.kmpuiviews.downloads.DownloadSidecar
import com.programmersbox.kmpuiviews.repository.FavoritesRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

@Serializable
data object DownloadRoute : NavKey

class DownloadViewModel(
    private val downloadedMediaHandler: DownloadedMediaHandler,
    private val mangaDownloadManager: MangaDownloadManager,
    private val favoritesRepository: FavoritesRepository,
) : ViewModel() {

    val fileList = downloadedMediaHandler
        .listenToUpdates()
        .map { folder ->
            val numberRegex = Regex("[0-9]+(?:\\.[0-9]+)?")

            folder
                .groupBy { it.folder }
                // 1. Sort the OUTER map by 'folder' name
                .toList()
                .sortedBy { it.first }
                .toMap()
                .mapValues { entry ->
                    entry.value
                        .groupBy { c -> c.chapterFolder }
                        // 2. Sort the INNER map by 'chapterFolder' name DESCENDING (Latest first in the UI)
                        .toList()
                        .sortedWith(
                            compareByDescending<Pair<String, List<DownloadedChapters>>> { innerEntry ->
                                numberRegex.find(innerEntry.first)?.value?.toDoubleOrNull() ?: 0.0
                            }.thenByDescending { innerEntry -> innerEntry.first }
                        )
                        .toMap()
                        // 3. Sort the actual chapters inside those folders by 'chapterName' DESCENDING
                        .mapValues { sortedInnerEntry ->
                            sortedInnerEntry.value.sortedWith(
                                compareByDescending<DownloadedChapters> { c ->
                                    numberRegex.find(c.chapterName)?.value?.toDoubleOrNull() ?: 0.0
                                }.thenByDescending { c -> c.chapterName }
                            )
                        }
                }
        }
        .distinctUntilChanged()
        .flowOn(Dispatchers.IO)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyMap()
        )

    // Sidecars only change when a folder is added, so each folder is read once.
    private val sidecarCache = mutableMapOf<String, DownloadSidecar?>()

    /** Each chapter folder's sidecar, or null when it has none. */
    val sidecars: StateFlow<Map<String, DownloadSidecar?>> = fileList
        .map { downloaded ->
            downloaded.values
                .flatMap { it.keys }
                .associateWith { folder ->
                    sidecarCache.getOrPut(folder) {
                        runCatching { mangaDownloadManager.readSidecar(folder) }.getOrNull()
                    }
                }
        }
        .distinctUntilChanged()
        .flowOn(Dispatchers.IO)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyMap()
        )

    /** Read state per chapter folder, live from the same rows the Details screen reads. */
    @OptIn(ExperimentalCoroutinesApi::class)
    internal val readStates: StateFlow<Map<String, ChapterReadState>> = sidecars
        .flatMapLatest { sidecars ->
            val itemUrls = sidecars.values.mapNotNullTo(mutableSetOf()) { it?.itemUrl }
            val readUrls = if (itemUrls.isEmpty()) {
                flowOf(emptySet<String>())
            } else {
                combine(itemUrls.map { favoritesRepository.getChapters(it) }) { lists ->
                    lists.flatMapTo(mutableSetOf()) { list -> list.map { it.url } }
                }
            }
            readUrls.map { readStates(sidecars, it) }
        }
        .distinctUntilChanged()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyMap()
        )

    val activeDownloads = mangaDownloadManager
        .observeDownloads()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList()
        )

    init {
        downloadedMediaHandler.init("")
    }

    /** Marks the chapter in [chapterFolder] read or unread, like Details does, unless it can't be tracked. */
    internal suspend fun setRead(chapterFolder: String, read: Boolean): ReadToggle {
        val sidecar = sidecars.value[chapterFolder] ?: return ReadToggle.Untracked
        if (favoritesRepository.isIncognito(sidecar.source)) return ReadToggle.Incognito
        val watched = sidecar.toChapterWatched()
        if (read) favoritesRepository.addWatched(watched, stampReadTime = false) else favoritesRepository.removeWatched(watched)
        return ReadToggle.Marked
    }

    /**
     * Marks each of [chapterFolders] read or unread, [staggerMillis] apart so their rows fade one
     * after another. Returns the folders actually changed, for Undo.
     */
    internal suspend fun setReadAll(chapterFolders: List<String>, read: Boolean, staggerMillis: Long = 0): List<String> =
        chapterFolders.filterIndexed { index, folder ->
            if (index > 0 && staggerMillis > 0) delay(staggerMillis)
            setRead(folder, read) == ReadToggle.Marked
        }

    fun refresh() {
        downloadedMediaHandler.refresh()
    }

    fun cancelDownload(chapterUrl: String) {
        mangaDownloadManager.cancelDownload(chapterUrl)
    }

    fun delete(downloadedChapters: DownloadedChapters) {
        viewModelScope.launch(Dispatchers.IO) {
            downloadedMediaHandler.delete(downloadedChapters)
        }
    }

    /**
     * Deletes every page of each chapter in [chapters], [afterMillis] from now. Leaving the screen
     * before then still deletes them.
     */
    fun deleteChapters(chapters: List<List<DownloadedChapters>>, afterMillis: Long = 0) {
        viewModelScope.launch(Dispatchers.IO + NonCancellable) {
            delay(afterMillis)
            chapters.forEach { pages -> pages.forEach(downloadedMediaHandler::delete) }
        }
    }

    override fun onCleared() {
        super.onCleared()
        downloadedMediaHandler.clear()
    }
}
