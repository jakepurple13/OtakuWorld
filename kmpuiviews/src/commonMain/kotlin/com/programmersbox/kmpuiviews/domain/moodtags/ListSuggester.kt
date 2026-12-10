package com.programmersbox.kmpuiviews.domain.moodtags

import com.programmersbox.kmpuiviews.domain.aitext.AiFeature
import com.programmersbox.kmpuiviews.domain.aitext.AiText
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map

/** A title the user is adding to a list. */
data class TitleRef(val url: String, val title: String, val description: String)

sealed interface ListSuggestions {
    data object Loading : ListSuggestions
    data object None : ListSuggestions
    data class Ready(val lists: List<ListSuggestion>, val titleMoods: List<String>) : ListSuggestions
}

/** Finds the lists that fit the title(s) being added, for the add-to-list sheet. */
class ListSuggester(
    private val moods: MoodRepository,
    private val listMoods: ListMoodRepository,
    private val aiText: AiText,
) {
    /**
     * One title with saved moods, or several titles, match from saved moods only. One untagged title asks
     * the AI once per collection (when an engine is ready). [exclude] is the lists to skip.
     */
    fun suggestions(titles: List<TitleRef>, exclude: Set<String>): Flow<ListSuggestions> = flow {
        val titleMoods = titleMoods(titles)
        if (titleMoods == null) emit(ListSuggestions.Loading)
        val resolved = titleMoods ?: pick(titles.single())
        if (resolved.isEmpty()) {
            emit(ListSuggestions.None)
            return@flow
        }
        emitAll(
            listMoods.lists.map { lists ->
                val matches = suggestLists(resolved, lists.values.toList(), exclude)
                if (matches.isEmpty()) ListSuggestions.None else ListSuggestions.Ready(matches, resolved)
            }
        )
    }

    /** Saved moods, or null when the one title has none and the AI should be asked. */
    private suspend fun titleMoods(titles: List<TitleRef>): List<String>? {
        val saved = titles.map { moods.moods(it.url).first() }
        if (titles.size != 1) return sharedTitleMoods(saved)
        return saved.single().takeIf { it.isNotEmpty() }
            ?: emptyList<String>().takeIf { aiText.availability(AiFeature.SuggestedListMoods).first() == null }
    }

    private suspend fun pick(title: TitleRef) = moods.pickForMatching(title.url, title.title, title.description)
}
