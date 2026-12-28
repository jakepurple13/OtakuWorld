package com.programmersbox.animeworldtv.titles

import com.programmersbox.kmpuiviews.domain.aitext.AiFeature
import com.programmersbox.kmpuiviews.domain.aitext.AiText
import com.programmersbox.kmpuiviews.domain.moodtags.ListSuggestions
import com.programmersbox.kmpuiviews.domain.moodtags.TitleRef
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map

/**
 * Finds the lists that go with a title, by their moods.
 *
 * @param suggest may ask a model
 */
class ListFit(
    private val aiText: AiText,
    private val isIncognito: suspend (TitleCard) -> Boolean,
    private val suggest: (TitleRef) -> Flow<ListSuggestions>,
) {
    /** The uuids of the lists that fit [card]. None without a model. */
    fun lists(card: TitleCard): Flow<Set<String>> = flow {
        // Once, because a panel is only open for a moment
        if (aiText.engineFor(AiFeature.SuggestedListMoods) == null || isIncognito(card)) return@flow
        emitAll(
            suggest(TitleRef(card.url, card.title, card.description)).map { found ->
                (found as? ListSuggestions.Ready)?.lists.orEmpty().mapTo(mutableSetOf()) { it.uuid }
            }
        )
    }
}
