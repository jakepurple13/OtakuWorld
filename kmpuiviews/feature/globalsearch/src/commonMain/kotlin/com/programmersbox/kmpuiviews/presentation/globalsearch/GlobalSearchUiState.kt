package com.programmersbox.kmpuiviews.presentation.globalsearch

import com.programmersbox.kmpmodels.KmpItemModel
import com.programmersbox.kmpmodels.KmpSourceInformation

sealed interface SourceOutcome {
    data object Searching : SourceOutcome
    data object NoMatches : SourceOutcome
    data object Failed : SourceOutcome
    data class Found(val items: List<KmpItemModel>) : SourceOutcome
}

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
        (source?.outcome as? SourceOutcome.Found)?.let { source to it.items }
    }
    val resultCount = found.sumOf { (_, items) -> items.size }

    if (finished && run.sources.isNotEmpty() && failed.size == run.sources.size) {
        return GlobalSearchUiState.AllFailed(failed.size)
    }
    if (finished && resultCount == 0) {
        return GlobalSearchUiState.NoMatches(run.query, run.sources.size - failed.size, failed)
    }

    val card = bestMatch(run.query, found.map { it.second }, favoriteUrls, hold)
    val rows = found.mapNotNull { (source, items) ->
        // The first item with the card's title is the one bestMatch put on the card.
        val onCard = card?.let { items.indexOfFirst { item -> normalizeTitle(item.title) == it.key } } ?: -1
        val covers = items.filterIndexed { index, _ -> index != onCard }
        if (covers.isEmpty()) null else ResultRow(source, covers, items.size)
    }

    return GlobalSearchUiState.Results(run.query, run.sources, card, rows, resultCount, finished, run.generation)
}
