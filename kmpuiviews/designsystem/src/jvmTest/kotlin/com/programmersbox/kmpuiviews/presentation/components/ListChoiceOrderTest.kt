package com.programmersbox.kmpuiviews.presentation.components

import com.programmersbox.favoritesdatabase.CustomList
import com.programmersbox.favoritesdatabase.CustomListItem
import com.programmersbox.kmpuiviews.domain.moodtags.ListSuggestion
import com.programmersbox.kmpuiviews.domain.moodtags.ListSuggestions
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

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

    @Test
    fun `unknown state keeps every list in rest`() {
        val (suggested, rest) = sheetSections(lists, null)

        assertEquals(emptyList(), suggested)
        assertEquals(lists, rest)
    }

    @Test
    fun `box shows only while matching or with suggested lists`() {
        val ready = ListSuggestions.Ready(lists = listOf(ListSuggestion("c", listOf("cozy"))), titleMoods = listOf("cozy"))
        val empty = ListSuggestions.Ready(lists = emptyList(), titleMoods = listOf("cozy"))
        fun show(state: ListSuggestions?) = showSuggestedBox(state, sheetSections(lists, state).first)

        assertFalse(show(null))
        assertTrue(show(ListSuggestions.Loading))
        assertFalse(show(ListSuggestions.None))
        assertFalse(show(empty))
        assertTrue(show(ready))
    }
}
