package com.programmersbox.kmpuiviews.presentation.components

import com.programmersbox.favoritesdatabase.CustomList
import com.programmersbox.favoritesdatabase.CustomListItem
import com.programmersbox.kmpuiviews.domain.moodtags.ListSuggestion
import com.programmersbox.kmpuiviews.domain.moodtags.ListSuggestions
import kotlin.test.Test
import kotlin.test.assertEquals

class ListChoiceOrderTest {
    private fun list(uuid: String) = CustomList(CustomListItem(uuid = uuid, name = uuid), emptyList())

    private val lists = listOf(list("a"), list("b"), list("c"), list("d"))

    @Test
    fun `ready moves suggested lists out of the rest in suggestion order`() {
        val ready = ListSuggestions.Ready(
            lists = listOf(ListSuggestion("c", listOf("cozy")), ListSuggestion("a", listOf("cozy"))),
            titleMoods = listOf("cozy"),
        )

        val (suggested, rest) = sheetSections(lists, ready)

        assertEquals(listOf("c", "a"), suggested.map { it.item.uuid })
        assertEquals(listOf("b", "d"), rest.map { it.item.uuid })
    }

    @Test
    fun `loading and none keep every list in rest`() {
        listOf(ListSuggestions.Loading, ListSuggestions.None).forEach { state ->
            val (suggested, rest) = sheetSections(lists, state)

            assertEquals(emptyList(), suggested)
            assertEquals(lists, rest)
        }
    }
}
