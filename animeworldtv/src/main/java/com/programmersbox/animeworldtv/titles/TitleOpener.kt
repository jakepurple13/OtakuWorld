package com.programmersbox.animeworldtv.titles

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.programmersbox.favoritesdatabase.ContinueWatching
import com.programmersbox.favoritesdatabase.DbModel
import com.programmersbox.kmpmodels.KmpApiService
import com.programmersbox.kmpmodels.KmpChapterModel
import com.programmersbox.kmpmodels.KmpInfoModel
import com.programmersbox.kmpmodels.KmpItemModel
import com.programmersbox.kmpmodels.SourceRepository
import com.programmersbox.kmpuiviews.repository.FavoritesRepository
import com.programmersbox.telemetry.events.OpenedFrom
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.seconds

private val LoadTimeout = 30.seconds

/** How far going on with the episode of [card] is, or opening its details while its source isn't known. */
sealed interface ResumeState {
    val card: TitleCard

    data class Loading(override val card: TitleCard) : ResumeState

    /** The source gave no answer, or an error. */
    data class Failed(override val card: TitleCard) : ResumeState
    data class NotInstalled(override val card: TitleCard) : ResumeState

    /** The show no longer has the episode. */
    data class EpisodeGone(override val card: TitleCard) : ResumeState
}

/** Opens titles and goes on with their episodes, for one page. Runs in [scope], that of the page's view model. */
class TitleOpener(
    private val sourceRepository: SourceRepository,
    private val favoritesRepository: FavoritesRepository,
    internal val scope: CoroutineScope,
) {
    /** The URLs of all favorites. */
    val favorites: StateFlow<Set<String>> = favoritesRepository.getAllFavoritesFlow()
        .map { favorites -> favorites.mapTo(mutableSetOf()) { it.url } }
        .stateIn(scope, SharingStarted.Eagerly, emptySet())

    /** Null when nothing is being resumed. */
    var state: ResumeState? by mutableStateOf(null)
        private set

    private var resumeJob: Job? = null

    fun setFavorite(card: TitleCard, favorite: Boolean) {
        val model = DbModel(card.title, card.description, card.url, card.imageUrl, card.sourceName)
        scope.launch {
            if (favorite) {
                favoritesRepository.addFavorite(model, from = OpenedFrom.LONG_PRESS)
            } else {
                favoritesRepository.removeFavorite(model, userAction = true)
            }
        }
    }

    /**
     * Loads the show of [card] and hands its saved episode to [play]. Replaces a resume that still runs.
     * [state] stays [ResumeState.Loading] until [play] returns, so that the page never shows in between.
     *
     * @param play called on the main thread
     */
    fun resume(card: TitleCard, play: suspend (KmpChapterModel, KmpInfoModel) -> Unit) {
        val saved = card.resume ?: return
        resumeJob?.cancel()
        state = ResumeState.Loading(card)
        resumeJob = scope.launch {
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
            state = result
        }
    }

    /** Hands the title of [card] to [show]. While the sources still load, that waits for its source. */
    fun open(card: TitleCard, show: (KmpItemModel) -> Unit) {
        cancel()
        if (card.source != null) return show(card.toItem(card.source))
        state = ResumeState.Loading(card)
        resumeJob = scope.launch {
            val source = findSource(card.sourceName)
            ensureActive()
            state = if (source == null) ResumeState.NotInstalled(card) else null
            if (source != null) show(card.toItem(source))
        }
    }

    private fun TitleCard.toItem(source: KmpApiService) =
        KmpItemModel(title, description, url, imageUrl, source).also { it.extras.putAll(headers) }

    /** Also leaves the state that a failed resume ended in. */
    fun cancel() {
        resumeJob?.cancel()
        state = null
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
        val loading = scope.async(Dispatchers.IO) {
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

/** For pages without a view model of their own. */
class TitlesViewModel(sourceRepository: SourceRepository, favoritesRepository: FavoritesRepository) : ViewModel() {
    val opener = TitleOpener(sourceRepository, favoritesRepository, viewModelScope)
}
