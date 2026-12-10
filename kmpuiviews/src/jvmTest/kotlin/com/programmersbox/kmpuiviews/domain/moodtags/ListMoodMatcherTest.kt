package com.programmersbox.kmpuiviews.domain.moodtags

import kotlin.test.Test
import kotlin.test.assertEquals

class ListMoodMatcherTest {

    private fun list(
        uuid: String,
        pinned: List<String> = emptyList(),
        fromTitles: List<String> = emptyList(),
        locked: Boolean = false,
        updatedAt: Long = 0,
    ) = ListMoods(uuid, pinned, fromTitles.map { MoodCount(it, 1) }, locked, updatedAt)

    @Test
    fun `moodsFromTitles counts and drops pinned`() {
        val result = moodsFromTitles(
            titleMoods = listOf(listOf("cozy", "funny"), listOf("cozy"), listOf("Cozy", "dark"), listOf("funny")),
            pinned = listOf("dark"),
        )
        assertEquals(listOf(MoodCount("cozy", 3), MoodCount("funny", 2)), result)
    }

    @Test
    fun `moodsFromTitles keeps top 3`() {
        val titles = List(4) { listOf("a") } + List(3) { listOf("b") } + List(2) { listOf("c") } + listOf(listOf("d"))
        val result = moodsFromTitles(titles, emptyList())
        assertEquals(3, result.size)
        assertEquals(2, result.last().count)
    }

    @Test
    fun `suggest picks most shared first`() {
        val a = list("A", pinned = listOf("bittersweet"), fromTitles = listOf("thoughtful"))
        val b = list("B", pinned = listOf("found family"))
        val result = suggestLists(listOf("bittersweet", "thoughtful", "found family"), listOf(b, a), emptySet())
        assertEquals(
            listOf(
                ListSuggestion("A", listOf("bittersweet", "thoughtful")),
                ListSuggestion("B", listOf("found family")),
            ),
            result,
        )
    }

    @Test
    fun `suggest needs at least one shared mood`() {
        val result = suggestLists(listOf("cozy"), listOf(list("A", pinned = listOf("dark"))), emptySet())
        assertEquals(emptyList(), result)
    }

    @Test
    fun `suggest skips locked, excluded and current`() {
        val lists = listOf(
            list("locked", pinned = listOf("cozy", "funny", "dark"), locked = true),
            list("current", pinned = listOf("cozy", "funny")),
            list("third", pinned = listOf("cozy")),
        )
        val result = suggestLists(listOf("cozy", "funny", "dark"), lists, exclude = setOf("current"))
        assertEquals(listOf("third"), result.map { it.uuid })
    }

    @Test
    fun `suggest ties prefer a pinned match`() {
        val a = list("A", fromTitles = listOf("cozy"), updatedAt = 9)
        val b = list("B", pinned = listOf("cozy"), updatedAt = 1)
        val result = suggestLists(listOf("cozy"), listOf(a, b), emptySet())
        assertEquals(listOf("B", "A"), result.map { it.uuid })
    }

    @Test
    fun `suggest ties then prefer most recently updated`() {
        val a = list("A", pinned = listOf("cozy"), updatedAt = 5)
        val b = list("B", pinned = listOf("cozy"), updatedAt = 9)
        val result = suggestLists(listOf("cozy"), listOf(a, b), emptySet())
        assertEquals(listOf("B", "A"), result.map { it.uuid })
    }

    @Test
    fun `suggest caps at 2`() {
        val lists = listOf("A", "B", "C").map { list(it, pinned = listOf("cozy")) }
        assertEquals(2, suggestLists(listOf("cozy"), lists, emptySet()).size)
    }

    @Test
    fun `suggest ignores case`() {
        val result = suggestLists(listOf("Cozy"), listOf(list("A", pinned = listOf("cozy"))), emptySet())
        assertEquals(1, result.size)
    }

    @Test
    fun `sharedTitleMoods keeps moods on half or more`() {
        val result = sharedTitleMoods(listOf(listOf("cozy", "dark"), listOf("cozy"), listOf("funny"), emptyList()))
        assertEquals(listOf("cozy"), result)
    }
}
