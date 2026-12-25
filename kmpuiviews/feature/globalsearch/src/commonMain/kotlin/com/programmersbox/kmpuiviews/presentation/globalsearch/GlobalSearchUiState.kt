package com.programmersbox.kmpuiviews.presentation.globalsearch

import androidx.compose.runtime.Immutable
import com.programmersbox.kmpmodels.KmpItemModel
import com.programmersbox.kmpmodels.KmpSourceInformation

sealed interface SourceOutcome {
    data object Searching : SourceOutcome
    data object NoMatches : SourceOutcome
    data object Failed : SourceOutcome

    /** Normalizes every title once, when it is created: do that off the main thread. */
    data class Found(val items: List<KmpItemModel>) : SourceOutcome {
        /** The first item with each title, by [normalizeTitle]. Titles with nothing left are not in it. */
        val byTitle: Map<String, KmpItemModel> = buildMap {
            items.forEach { item ->
                val title = normalizeTitle(item.title)
                if (title.isNotEmpty() && title !in this) put(title, item)
            }
        }
    }
}

// Immutable so that a source that did not change is not composed again when another one answers.
// The items' extras are not compared, which is fine because a source answers with results once per search.
@Immutable
data class SourceSearch(val source: KmpSourceInformation, val outcome: SourceOutcome) {
    val key: String get() = "${source.packageName}/${source.apiService.serviceName}"

    /** The display name without the language suffix, which is shown as a badge instead. */
    val title: String
        get() = source.apiService.run { language?.let { displayName.removeSuffix(" ($it)") } ?: displayName }
}

data class SearchRun(
    val query: String,
    val sources: List<SourceSearch>,
    /** Keys of [sources], in the order they answered. */
    val answered: List<String>,
    val waitingForSources: Boolean = false,
    val waitingForNetwork: Boolean = false,
    /** Another one for every search, but not for a retry. */
    val generation: Int = 0,
    /** [query] after [normalizeTitle]. A copy keeps it, so it is made once per search. */
    val wantedTitle: String = normalizeTitle(query),
)

sealed interface GlobalSearchUiState {
    data object NoSources : GlobalSearchUiState
    data object Offline : GlobalSearchUiState
    data class Start(val typed: String) : GlobalSearchUiState
    data class AllFailed(val sourceCount: Int) : GlobalSearchUiState
    data class NoMatches(val query: String, val answered: Int, val failed: List<SourceSearch>) : GlobalSearchUiState
    data class Results(
        val query: String,
        val sources: List<SourceSearch>,
        val card: BestMatch?,
        val rows: List<ResultRow>,
        val resultCount: Int,
        val finished: Boolean,
        /** [SearchRun.generation]. What the list remembers for one search must not return in the next. */
        val generation: Int,
    ) : GlobalSearchUiState
}

/** [total] also counts the title that [GlobalSearchUiState.Results.card] shows, which [covers] leaves out. */
@Immutable
data class ResultRow(val source: SourceSearch, val covers: List<KmpItemModel>, val total: Int)

internal fun globalSearchUiState(
    typed: String,
    run: SearchRun?,
    noSources: Boolean,
    favoriteUrls: Set<String>,
    hold: CardHold?,
): GlobalSearchUiState {
    if (noSources) return GlobalSearchUiState.NoSources
    if (typed.isBlank()) return GlobalSearchUiState.Start("")
    if (run == null || typed.trim() != run.query) return GlobalSearchUiState.Start(typed)
    if (run.waitingForNetwork) return GlobalSearchUiState.Offline

    val finished = !run.waitingForSources && run.sources.none { it.outcome == SourceOutcome.Searching }
    val failed = run.sources.filter { it.outcome == SourceOutcome.Failed }
    val byKey = run.sources.associateBy { it.key }
    val found = run.answered.mapNotNull { key ->
        val source = byKey[key]
        (source?.outcome as? SourceOutcome.Found)?.let { source to it }
    }
    val resultCount = found.sumOf { (_, answer) -> answer.items.size }

    if (finished && run.sources.isNotEmpty() && failed.size == run.sources.size) {
        return GlobalSearchUiState.AllFailed(failed.size)
    }
    if (finished && resultCount == 0) {
        return GlobalSearchUiState.NoMatches(run.query, run.sources.size - failed.size, failed)
    }

    val card = bestMatch(run.wantedTitle, found.map { it.second }, favoriteUrls, hold)
    val rows = found.mapNotNull { (source, answer) ->
        // The one bestMatch put on the card.
        val onCard = card?.let { answer.byTitle[it.key] }
        val covers = if (onCard == null) answer.items else answer.items.filter { it !== onCard }
        if (covers.isEmpty()) null else ResultRow(source, covers, answer.items.size)
    }

    return GlobalSearchUiState.Results(run.query, run.sources, card, rows, resultCount, finished, run.generation)
}
