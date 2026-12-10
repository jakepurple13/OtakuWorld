package com.programmersbox.kmpuiviews.presentation.components

import com.programmersbox.favoritesdatabase.CustomList
import com.programmersbox.kmpuiviews.domain.moodtags.ListSuggestions

/** Splits [lists] into (suggested, rest): suggested in suggestion order, and taken out of rest. */
internal fun sheetSections(lists: List<CustomList>, suggestions: ListSuggestions): Pair<List<CustomList>, List<CustomList>> {
    if (suggestions !is ListSuggestions.Ready) return emptyList<CustomList>() to lists
    val suggested = suggestions.lists.mapNotNull { s -> lists.find { it.item.uuid == s.uuid } }
    val uuids = suggested.map { it.item.uuid }.toSet()
    return suggested to lists.filterNot { it.item.uuid in uuids }
}
