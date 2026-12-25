package com.programmersbox.kmpuiviews.presentation.globalsearch

import com.programmersbox.kmpmodels.KmpSourceInformation
import com.programmersbox.kmpuiviews.domain.SearchLanguagesState
import com.programmersbox.kmpuiviews.domain.searchSources
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.plus
import kotlinx.coroutines.withContext
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * Runs global searches and turns them into one [state]. Call its functions from one thread, the UI thread.
 *
 * [languages] is collected anew for each search and must then start with the current sources.
 * [connected] must start with the current status: a search waits for its first value.
 * [onFirstFailure] runs for each source that fails in a search, but not for retries. What it throws is ignored.
 * [onFinished] runs once per search, when every source has answered for the first time.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class GlobalSearchSession(
    private val scope: CoroutineScope,
    private val languages: Flow<SearchLanguagesState>,
    private val hasLoaded: StateFlow<Boolean>,
    private val connected: Flow<Boolean>,
    favoriteUrls: Flow<Set<String>>,
    typed: Flow<String>,
    private val onFirstFailure: suspend (KmpSourceInformation, Throwable) -> Unit,
    private val onFinished: (sourceCount: Int, resultCount: Int) -> Unit,
    private val timeout: Duration = 30.seconds,
) {
    /** One search. [scope] runs it and its retries, and tells it apart from other searches. */
    private data class Search(
        val scope: CoroutineScope,
        val run: SearchRun,
        /** Set by [hold]. Lasts until the next search, or if it holds no card, until a retry. */
        val hold: CardHold? = null,
        /** Set when the last source answers, so nothing moves afterwards. A retry lifts it. */
        val frozen: CardHold? = null,
    )

    private val current = MutableStateFlow<Search?>(null)

    private val favorites = favoriteUrls.stateIn(scope, SharingStarted.Eagerly, emptySet())

    // Collected anew once loaded, so the sources are read after the load and never before it.
    private val noSources = hasLoaded
        .flatMapLatest { loaded -> if (loaded) languages.map { it.sources.isEmpty() } else flowOf(false) }
        .onStart { emit(false) }

    val state: StateFlow<GlobalSearchUiState> = combine(
        typed,
        current,
        noSources,
        favorites,
    ) { text, search, none, urls ->
        globalSearchUiState(text, search?.run, none, urls, search?.hold ?: search?.frozen)
    }.stateIn(scope, SharingStarted.Eagerly, GlobalSearchUiState.Start(""))

    /** The last submitted text, trimmed. */
    val lastQuery: String? get() = current.value?.run?.query

    /** Replaces the current search. Returns false and does nothing when [query] is blank. */
    fun search(query: String): Boolean {
        val text = query.trim()
        if (text.isEmpty()) return false
        start(text)
        return true
    }

    /** Runs a search that is waiting for the network without waiting any longer. */
    fun searchNow() {
        current.value?.run?.takeIf { it.waitingForNetwork }?.let { start(it.query, waitForNetwork = false) }
    }

    /** Searches the last submitted text again. */
    fun repeat() {
        lastQuery?.let { start(it) }
    }

    /** Searches the last submitted text again if the sources to search are not the ones it was searched on. */
    fun repeatIfSourcesChanged() {
        val search = current.value ?: return
        // A new search cancels this, and reads the sources itself.
        search.scope.launch {
            val keys = languages.first().toSearch().map { it.key }.toSet()
            val run = current.value?.takeIf { it.scope === search.scope }?.run ?: return@launch
            // A search still waiting for its sources reads them later.
            if (!run.waitingForSources && keys != run.sources.map { it.key }.toSet()) start(run.query)
        }
    }

    /** Searches the failed sources among [keys] again. A card that [hold] keeps stays, but its absence does not. */
    fun retry(keys: Set<String>) {
        val search = current.value ?: return
        val retried = search.run.sources.filter { it.key in keys && it.outcome == SourceOutcome.Failed }
        if (retried.isEmpty()) return
        val retriedKeys = retried.map { it.key }.toSet()
        update(search.scope) {
            val run = it.run.copy(
                sources = it.run.sources.map { s -> if (s.key in retriedKeys) s.copy(outcome = SourceOutcome.Searching) else s },
                answered = it.run.answered - retriedKeys,
            )
            // The tap on Retry was itself a touch, and must not keep the retried source from bringing up a card
            it.copy(run = run, hold = it.hold?.takeIf { hold -> hold.key != null }, frozen = null)
        }
        search.scope.launch { searchAll(search.scope, search.run.query, retried) }
    }

    /** Searches every failed source again, also one that is no longer among the sources to search. */
    fun retryAll() = retry(current.value?.run?.sources.orEmpty().map { it.key }.toSet())

    /**
     * Keeps the card on screen until the next search, through retries too. With no card, keeps it that way until the next
     * search or [retry]. Ignored until something was found.
     */
    fun hold() {
        val shown = state.value as? GlobalSearchUiState.Results ?: return
        current.update { search ->
            val canHold = search != null && search.hold == null && shown.showsResultsOf(search.run)
            if (canHold) search.copy(hold = shown.cardHold()) else search
        }
    }

    private fun GlobalSearchUiState.Results?.cardHold() = CardHold(this?.card?.key, this?.card?.copies.orEmpty().map { it.url })

    /** False when nothing was found yet, or when the state still shows the search before [run]. */
    private fun GlobalSearchUiState.Results.showsResultsOf(run: SearchRun): Boolean {
        val outcomes = run.sources.associate { it.key to it.outcome }
        return sources.any { it.outcome is SourceOutcome.Found && it.outcome === outcomes[it.key] }
    }

    private fun start(query: String, waitForNetwork: Boolean = true) {
        val searchScope = scope + SupervisorJob(scope.coroutineContext.job)
        val previous = current.getAndUpdate {
            val run = SearchRun(
                query = query,
                sources = emptyList(),
                answered = emptyList(),
                waitingForSources = true,
                generation = (it?.run?.generation ?: 0) + 1,
            )
            Search(searchScope, run)
        }
        previous?.scope?.cancel()
        searchScope.launch {
            if (waitForNetwork) awaitNetwork(searchScope)
            hasLoaded.first { it }
            val sources = languages.first { it.sources.isNotEmpty() }.toSearch()
            update(searchScope) { it.copy(run = it.run.copy(sources = sources, waitingForSources = false)) }
            searchAll(searchScope, query, sources, ::reportFirstFailure)
            ensureActive()
            current.value?.takeIf { it.scope === searchScope }?.run?.let { run ->
                onFinished(run.sources.size, run.sources.sumOf { (it.outcome as? SourceOutcome.Found)?.items?.size ?: 0 })
            }
        }
    }

    private suspend fun awaitNetwork(searchScope: CoroutineScope) {
        connected.first { online ->
            update(searchScope) { it.copy(run = it.run.copy(waitingForNetwork = !online)) }
            online
        }
    }

    private suspend fun reportFirstFailure(source: KmpSourceInformation, error: Throwable) {
        try {
            onFirstFailure(source, error)
        } catch (_: Exception) {
            // Failing to report must not stop the search. Only a cancelled search goes on throwing.
            currentCoroutineContext().ensureActive()
        }
    }

    private suspend fun searchAll(
        searchScope: CoroutineScope,
        query: String,
        sources: List<SourceSearch>,
        onError: suspend (KmpSourceInformation, Throwable) -> Unit = { _, _ -> },
    ) {
        searchSources(sources.map { it.source }, query, timeout, onError).collect { result ->
            val outcome = when {
                result.error != null -> SourceOutcome.Failed
                result.items.isEmpty() -> SourceOutcome.NoMatches
                // Normalizes the titles, too slow for the UI thread
                else -> withContext(Dispatchers.Default) { SourceOutcome.Found(result.items.distinctBy { it.url }) }
            }
            val answer = SourceSearch(result.source, outcome)
            update(searchScope) { search ->
                search.copy(
                    run = search.run.copy(
                        sources = search.run.sources.map { if (it.key == answer.key) answer else it },
                        answered = search.run.answered + answer.key,
                    )
                ).frozenIfFinished()
            }
        }
    }

    /** Changes the search that [searchScope] belongs to. Does nothing once a newer search has replaced it. */
    private fun update(searchScope: CoroutineScope, change: (Search) -> Search) {
        current.update { search -> if (search?.scope === searchScope) change(search) else search }
    }

    private fun Search.frozenIfFinished(): Search {
        if (run.sources.any { it.outcome == SourceOutcome.Searching }) return this
        val results = globalSearchUiState(run.query, run, noSources = false, favorites.value, hold) as? GlobalSearchUiState.Results
        return copy(frozen = results.cardHold())
    }

    private fun SearchLanguagesState.toSearch() =
        sourcesToSearch().map { SourceSearch(it, SourceOutcome.Searching) }.distinctBy { it.key }
}
