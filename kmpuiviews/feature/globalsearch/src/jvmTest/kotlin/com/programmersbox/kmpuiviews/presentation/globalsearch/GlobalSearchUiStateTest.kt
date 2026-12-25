package com.programmersbox.kmpuiviews.presentation.globalsearch

import com.programmersbox.kmpmodels.KmpItemModel
import com.programmersbox.kmpmodels.KmpSourceInformation
import com.programmersbox.kmpuiviews.testing.FakeApiService
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

class GlobalSearchUiStateTest {

    private fun source(name: String, outcome: SourceOutcome) = SourceSearch(
        KmpSourceInformation(apiService = FakeApiService(name), name = name, icon = null, packageName = "pkg.$name"),
        outcome,
    )

    private fun item(source: String, title: String, url: String = "$source/$title") =
        KmpItemModel(title = title, description = "", url = url, imageUrl = "", source = FakeApiService(source))

    private fun found(source: String, vararg titles: String) =
        source(source, SourceOutcome.Found(titles.map { item(source, it) }))

    private fun run(
        vararg sources: SourceSearch,
        query: String = "one piece",
        answered: List<String> = sources.filter { it.outcome != SourceOutcome.Searching }.map { it.key },
        waitingForSources: Boolean = false,
        waitingForNetwork: Boolean = false,
    ) = SearchRun(query, sources.toList(), answered, waitingForSources, waitingForNetwork)

    private fun state(
        run: SearchRun?,
        typed: String = "one piece",
        noSources: Boolean = false,
        hold: CardHold? = null,
        favorites: Set<String> = emptySet(),
    ) = globalSearchUiState(typed, run, noSources, favorites, hold)

    private fun results(run: SearchRun, hold: CardHold? = null) =
        assertIs<GlobalSearchUiState.Results>(state(run, hold = hold))

    @Test
    fun sourceKeyAndTitle() {
        val source = source("a", SourceOutcome.Searching)
        assertEquals("pkg.a/a", source.key)
        assertEquals("a Display", source.title)
    }

    @Test
    fun noSourcesWinsOverAll() {
        val run = run(found("a", "One Piece"), waitingForNetwork = true)
        assertEquals(GlobalSearchUiState.NoSources, state(run, typed = "", noSources = true))
        assertEquals(GlobalSearchUiState.NoSources, state(null, typed = "", noSources = true))
    }

    @Test
    fun editedTextIsStartEvenOffline() {
        assertEquals(GlobalSearchUiState.Start("one pie"), state(run(waitingForNetwork = true), typed = "one pie"))
    }

    @Test
    fun emptyTextIsStart() {
        assertEquals(GlobalSearchUiState.Start(""), state(run(found("a", "One Piece")), typed = ""))
        assertEquals(GlobalSearchUiState.Start(""), state(null, typed = "  "))
        assertEquals(GlobalSearchUiState.Start("one"), state(null, typed = "one"))
    }

    @Test
    fun trailingSpaceKeepsResults() {
        assertIs<GlobalSearchUiState.Results>(state(run(found("a", "One Piece")), typed = "one piece "))
    }

    @Test
    fun waitingForNetworkIsOffline() {
        assertEquals(GlobalSearchUiState.Offline, state(run(waitingForNetwork = true)))
    }

    @Test
    fun everySourceFailing() {
        val run = run(source("a", SourceOutcome.Failed), source("b", SourceOutcome.Failed))
        assertEquals(GlobalSearchUiState.AllFailed(2), state(run))
    }

    @Test
    fun finishedWithNothing() {
        val failed = source("b", SourceOutcome.Failed)
        val run = run(source("a", SourceOutcome.NoMatches), failed)
        assertEquals(GlobalSearchUiState.NoMatches("one piece", answered = 1, failed = listOf(failed)), state(run))
    }

    @Test
    fun stillSearchingWithNothingIsResults() {
        val results = results(run(source("a", SourceOutcome.NoMatches), source("b", SourceOutcome.Searching)))
        assertEquals(false, results.finished)
        assertEquals(emptyList(), results.rows)
        assertEquals(0, results.resultCount)
        assertNull(results.card)
    }

    @Test
    fun waitingForSourcesIsUnfinishedResults() {
        val results = results(run(waitingForSources = true))
        assertEquals(emptyList(), results.sources)
        assertEquals(false, results.finished)
    }

    @Test
    fun rowsFollowAnswerOrder() {
        val a = found("a", "Alpha")
        val b = found("b", "Beta")
        val c = source("c", SourceOutcome.Failed)
        val results = results(run(a, b, c, answered = listOf(c.key, b.key, a.key)))
        assertEquals(listOf(b, a), results.rows.map { it.source })
        assertEquals(listOf(a, b, c), results.sources)
        assertEquals(2, results.resultCount)
        assertEquals(true, results.finished)
    }

    @Test
    fun cardCopyLeavesTheRowButIsCounted() {
        val results = results(
            run(
                source(
                    "a",
                    SourceOutcome.Found(
                        listOf(
                            item("a", "One Piece Party"),
                            item("a", "One Piece", url = "first"),
                            item("a", "One Piece", url = "second"),
                        ),
                    ),
                ),
                found("b", "One Piece"),
            ),
        )
        assertEquals(listOf("first", "b/One Piece"), results.card?.copies?.map { it.url })
        // b has no covers left, so it has no row.
        val row = results.rows.single()
        assertEquals(listOf("a/One Piece Party", "second"), row.covers.map { it.url })
        assertEquals(3, row.total)
        assertEquals(4, results.resultCount)
    }

    @Test
    fun favoriteCopyIsFirstOnTheCard() {
        val state = state(run(found("a", "One Piece"), found("b", "One Piece")), favorites = setOf("b/One Piece"))
        val card = assertIs<GlobalSearchUiState.Results>(state).card
        assertEquals(listOf("b/One Piece", "a/One Piece"), card?.copies?.map { it.url })
    }

    @Test
    fun finishedWithNoSourcesInTheRun() {
        assertEquals(GlobalSearchUiState.NoMatches("one piece", answered = 0, failed = emptyList()), state(run()))
    }

    @Test
    fun heldNoCardKeepsEveryCover() {
        val results = results(run(found("a", "One Piece")), hold = CardHold(null, emptyList()))
        assertNull(results.card)
        assertEquals(1, results.rows.single().covers.size)
    }
}
