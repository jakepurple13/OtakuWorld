package com.programmersbox.kmpuiviews.presentation.globalsearch

import com.programmersbox.kmpmodels.KmpApiService
import com.programmersbox.kmpmodels.KmpSourceInformation
import com.programmersbox.kmpuiviews.domain.SearchLanguagesState
import com.programmersbox.kmpuiviews.testing.FakeApiService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class GlobalSearchSessionTest {

    /** A source whose every search waits until the test answers it, oldest search first. */
    private class Source(name: String) {
        private val asked = Channel<CompletableDeferred<List<String>>>(Channel.UNLIMITED)
        val calls = AtomicInteger()
        val queries = mutableListOf<String>()
        val info = info(
            FakeApiService(
                serviceName = name,
                onSearch = { query ->
                    queries += query
                    calls.incrementAndGet()
                    val answer = CompletableDeferred<List<String>>()
                    asked.send(answer)
                    answer.await()
                },
            )
        )
        val key = SourceSearch(info, SourceOutcome.Searching).key

        /** Waits for the next search to arrive and leaves it unanswered. */
        suspend fun ignore() {
            asked.receive()
        }

        suspend fun answer(vararg titles: String) {
            asked.receive().complete(titles.toList())
        }

        suspend fun fail() {
            asked.receive().completeExceptionally(IllegalStateException("down"))
        }
    }

    private class Env(scope: CoroutineScope, sources: List<KmpSourceInformation>, loaded: Boolean = true, online: Boolean = true) {
        val languages = MutableStateFlow(languages(sources))
        val hasLoaded = MutableStateFlow(loaded)
        val connected = MutableStateFlow(online)
        val favorites = MutableStateFlow(emptySet<String>())
        val typed = MutableStateFlow("")
        val failures = mutableListOf<String>()
        val finished = mutableListOf<Pair<Int, Int>>()
        var failureError: Throwable? = null
        val session = GlobalSearchSession(
            scope = scope,
            languages = languages,
            hasLoaded = hasLoaded,
            connected = connected,
            favoriteUrls = favorites,
            typed = typed,
            onFirstFailure = { source, error ->
                failures += "${source.name}: ${error.message}"
                failureError?.let { throw it }
            },
            onFinished = { sourceCount, resultCount -> finished += sourceCount to resultCount },
        )
        val state get() = session.state.value

        fun submit(query: String = QUERY) {
            typed.value = query
            assertTrue(session.search(query))
        }

        suspend fun results(matching: (GlobalSearchUiState.Results) -> Boolean) =
            session.state.first { it is GlobalSearchUiState.Results && matching(it) } as GlobalSearchUiState.Results

        suspend fun answeredBy(vararg sources: Source) = results { state ->
            sources.all { source -> state.outcome(source).let { it != null && it != SourceOutcome.Searching } }
        }
    }

    private fun TestScope.env(vararg sources: Source, loaded: Boolean = true, online: Boolean = true) =
        Env(backgroundScope, sources.map { it.info }, loaded, online)

    private val a = Source("a")
    private val b = Source("b")
    private val c = Source("c")

    @Test
    fun outcomesPerSource() = runTest {
        val env = env(a, b, c)
        env.submit()
        a.answer("One Piece")
        b.answer()
        val partial = env.answeredBy(a, b)
        assertFalse(partial.finished)
        assertEquals(SourceOutcome.Searching, partial.outcome(c))
        runCurrent()
        assertEquals(emptyList(), env.finished)

        c.fail()
        val done = env.results { it.finished }
        assertEquals(listOf("One Piece"), assertIs<SourceOutcome.Found>(done.outcome(a)).items.map { it.title })
        assertEquals(SourceOutcome.NoMatches, done.outcome(b))
        assertEquals(SourceOutcome.Failed, done.outcome(c))
        assertEquals(listOf(a.key, b.key, c.key), done.sources.map { it.key })
        runCurrent()
        assertEquals(listOf(3 to 1), env.finished)
    }

    @Test
    fun rowsFollowArrivalOrder() = runTest {
        val env = env(a, b, c)
        env.submit()
        listOf(c, a, b).forEach {
            it.answer("Other")
            env.answeredBy(it)
        }
        assertEquals(listOf(c.key, a.key, b.key), env.results { it.finished }.rows.map { it.source.key })
    }

    @Test
    fun titlesAreNotNormalizedAgainWhenAnotherSourceAnswers() = runTest {
        val env = env(a, b, c)
        env.submit()
        a.answer("One Piece", "Other")
        val found = assertIs<SourceOutcome.Found>(env.answeredBy(a).outcome(a))
        b.answer("One Piece", "Another")
        val second = env.answeredBy(b)
        c.fail()
        env.results { it.finished }
        env.session.retry(setOf(c.key))
        c.answer("One Piece")
        val done = env.results { it.finished && it.outcome(c) is SourceOutcome.Found }

        listOf(second, done).forEach { results ->
            assertSame(found, results.outcome(a))
            // Normalizing gives a new string each time, so this is the one made when the source answered
            assertSame(found.byTitle.keys.first(), results.card?.key)
        }
        assertEquals(3, done.card?.copies?.size)
    }

    @Test
    fun duplicateUrlsInOneSourceAreShownOnce() = runTest {
        val env = env(a)
        env.submit()
        a.answer("Other", "Other", "Another")
        val done = env.results { it.finished }
        assertEquals(listOf("a/Other", "a/Another"), done.rows.single().covers.map { it.url })
        assertEquals(2, done.resultCount)
    }

    @Test
    fun sameSourceTwiceIsSearchedOnce() = runTest {
        // The same service as two entries: narrowing by language keeps every entry of a source that has a language.
        val twin = object : KmpApiService by a.info.apiService {
            override val language: String = "en"
        }
        val info = a.info.copy(apiService = twin)
        val env = Env(backgroundScope, listOf(info, info.copy(name = "again")))
        assertEquals(2, env.languages.value.sourcesToSearch().size)
        env.submit()
        a.answer("Other")
        val done = env.results { it.finished }
        assertEquals(listOf("a"), done.sources.map { it.source.name })
        assertEquals(1, done.rows.size)
        assertEquals(1, a.calls.get())
    }

    @Test
    fun blankSearchDoesNothing() = runTest {
        val env = env(a)
        assertFalse(env.session.search("  "))
        runCurrent()
        assertEquals(GlobalSearchUiState.Start(""), env.state)
        assertNull(env.session.lastQuery)

        env.submit()
        a.answer("One Piece")
        val done = env.results { it.finished }
        assertFalse(env.session.search("  "))
        runCurrent()
        assertEquals(done, env.state)
        assertEquals(QUERY, env.session.lastQuery)
        assertEquals(1, a.calls.get())
    }

    @Test
    fun queryIsTrimmed() = runTest {
        val env = env(a)
        env.submit(" one piece ")
        assertEquals("one piece", env.session.lastQuery)
        a.answer("One Piece")
        assertEquals("one piece", env.results { it.finished }.query)
        assertEquals(listOf("one piece"), a.queries)
    }

    @Test
    fun newSearchDropsLateResults() = runTest {
        // Ignores cancellation, like a source that blocks its thread.
        val gates = mapOf("first" to CompletableDeferred<Unit>(), "second" to CompletableDeferred())
        val started = Channel<String>(Channel.UNLIMITED)
        val returned = Channel<String>(Channel.UNLIMITED)
        val slow = info(
            FakeApiService(
                serviceName = "slow",
                onSearch = { query ->
                    started.send(query)
                    withContext(NonCancellable) {
                        gates.getValue(query).await()
                        returned.send(query)
                    }
                    listOf("$query result")
                },
            )
        )
        val env = Env(backgroundScope, listOf(slow))
        env.submit("first")
        assertEquals("first", started.receive())
        env.submit("second")
        assertEquals("second", started.receive())

        gates.getValue("first").complete(Unit)
        assertEquals("first", returned.receive())
        runCurrent()
        assertEquals(0, assertIs<GlobalSearchUiState.Results>(env.state).resultCount)

        gates.getValue("second").complete(Unit)
        val done = env.results { it.finished }
        assertEquals(listOf("second result"), done.card?.copies?.map { it.title })
        assertEquals(1, done.resultCount)
        runCurrent()
        assertEquals(listOf(1 to 1), env.finished)
        assertEquals(emptyList(), env.failures)
    }

    @Test
    fun sameTextAgainIsANewSearch() = runTest {
        val env = env(a)
        env.submit()
        a.answer("Old")
        env.results { it.finished }
        env.submit()
        a.answer("New")
        assertEquals(listOf("New"), env.results { it.titles() == listOf("New") && it.finished }.titles())
        assertEquals(2, a.calls.get())
    }

    @Test
    fun retryOnlySearchesThoseSources() = runTest {
        val env = env(a, b, c)
        env.submit()
        a.fail()
        env.answeredBy(a)
        b.answer("Other")
        env.answeredBy(b)
        c.fail()
        env.results { it.finished }

        env.session.retry(setOf(a.key))
        val retrying = env.results { !it.finished }
        assertEquals(SourceOutcome.Searching, retrying.outcome(a))
        assertEquals(SourceOutcome.Failed, retrying.outcome(c))
        assertEquals(listOf(b.key), retrying.rows.map { it.source.key })

        a.answer("Other")
        val done = env.results { it.finished }
        // First to answer at first, last after the retry.
        assertEquals(listOf(b.key, a.key), done.rows.map { it.source.key })
        assertEquals(listOf(2, 1, 1), listOf(a, b, c).map { it.calls.get() })
        runCurrent()
        assertEquals(listOf(3 to 1), env.finished)
    }

    @Test
    fun retryingTwiceSearchesOnce() = runTest {
        val env = env(a, b)
        env.submit()
        a.fail()
        b.answer("Other")
        env.results { it.finished }
        env.session.retry(setOf(a.key))
        env.session.retry(setOf(a.key, b.key))
        a.answer("Other")
        env.results { it.finished && it.rows.size == 2 }
        assertEquals(2, a.calls.get())
        assertEquals(1, b.calls.get())
    }

    @Test
    fun retryAllSearchesEveryFailedSourceEvenOnesNoLongerChosen() = runTest {
        val env = env(a, b, c)
        env.submit()
        a.fail()
        b.answer("Other")
        c.fail()
        env.results { it.finished }

        env.languages.value = languages(listOf(b.info))
        env.session.retryAll()
        a.answer("Other")
        c.answer("Other")

        env.results { it.finished && it.rows.size == 3 }
        assertEquals(listOf(2, 1, 2), listOf(a, b, c).map { it.calls.get() })
    }

    @Test
    fun retriesOfDifferentSourcesDoNotCancelEachOther() = runTest {
        val env = env(a, b)
        env.submit()
        a.fail()
        b.fail()
        env.session.state.first { it is GlobalSearchUiState.AllFailed }
        env.session.retry(setOf(a.key))
        env.session.retry(setOf(b.key))
        b.answer("Other")
        env.answeredBy(b)
        a.answer("Other")
        assertEquals(listOf(b.key, a.key), env.results { it.finished }.rows.map { it.source.key })
    }

    @Test
    fun retryWhileOthersAreStillSearching() = runTest {
        val env = env(a, b)
        env.submit()
        a.fail()
        env.answeredBy(a)
        env.session.retry(setOf(a.key))
        a.answer("Other")
        assertFalse(env.answeredBy(a).finished)
        b.answer("Other")
        assertEquals(listOf(a.key, b.key), env.results { it.finished }.rows.map { it.source.key })
        runCurrent()
        assertEquals(1, env.finished.size)
    }

    @Test
    fun newSearchCancelsRetry() = runTest {
        val env = env(a, b)
        env.submit()
        a.fail()
        b.answer("Other")
        env.results { it.finished }
        env.session.retry(setOf(a.key))
        a.ignore()

        env.submit("second")
        a.answer("Second")
        b.answer()
        val done = env.results { it.finished && it.query == "second" }
        assertEquals(listOf("Second"), done.titles())
        assertEquals(1, done.resultCount)
    }

    @Test
    fun onFirstFailureRunsOncePerSourcePerSearch() = runTest {
        val env = env(a, b)
        env.submit()
        a.fail()
        b.answer("Other")
        env.results { it.finished }
        assertEquals(listOf("a: down"), env.failures)

        env.session.retry(setOf(a.key))
        env.results { !it.finished }
        a.fail()
        assertEquals(SourceOutcome.Failed, env.results { it.finished }.outcome(a))
        assertEquals(listOf("a: down"), env.failures)

        env.session.repeat()
        env.results { !it.finished }
        a.fail()
        b.answer("Other")
        env.results { it.finished }
        assertEquals(listOf("a: down", "a: down"), env.failures)
    }

    @Test
    fun failingOnFirstFailureDoesNotStopTheSearch() = runTest {
        // The second is a time limit inside the callback, not a cancelled search.
        listOf(IllegalStateException("log is full"), CancellationException("log timed out")).forEach { error ->
            val env = env(a, b)
            env.failureError = error
            env.submit()
            a.fail()
            assertEquals(SourceOutcome.Failed, env.answeredBy(a).outcome(a))
            b.answer("Other")
            assertEquals(1, env.results { it.finished }.resultCount)
            runCurrent()
            assertEquals(listOf("a: down"), env.failures)
            assertEquals(listOf(2 to 1), env.finished)
        }
    }

    @Test
    fun offlineWaitsThenRunsOnce() = runTest {
        val env = env(a, online = false)
        env.submit()
        runCurrent()
        assertEquals(GlobalSearchUiState.Offline, env.state)
        assertEquals(QUERY, env.session.lastQuery)
        assertEquals(0, a.calls.get())

        env.connected.value = true
        a.answer("One Piece")
        val done = env.results { it.finished }

        env.connected.value = false
        runCurrent()
        env.connected.value = true
        runCurrent()
        assertEquals(done, env.state)
        assertEquals(1, a.calls.get())
    }

    @Test
    fun tryNowSearchesWhileOffline() = runTest {
        val env = env(a, online = false)
        env.submit()
        runCurrent()
        assertEquals(GlobalSearchUiState.Offline, env.state)

        env.session.searchNow()
        a.answer("One Piece")
        val done = env.results { it.finished }
        assertEquals(1, done.resultCount)

        env.connected.value = true
        env.session.searchNow()
        runCurrent()
        assertEquals(done, env.state)
        assertEquals(1, a.calls.get())
        assertEquals(1, env.finished.size)
    }

    @Test
    fun resultsStayWhenConnectionDrops() = runTest {
        val env = env(a, b)
        env.submit()
        a.answer("One Piece")
        env.answeredBy(a)
        env.connected.value = false
        runCurrent()
        assertEquals(1, assertIs<GlobalSearchUiState.Results>(env.state).resultCount)
        b.answer("One Piece")
        assertEquals(2, env.results { it.finished }.resultCount)
    }

    @Test
    fun waitsForSourcesToLoad() = runTest {
        val env = env(loaded = false)
        env.submit()
        runCurrent()
        assertFalse(assertIs<GlobalSearchUiState.Results>(env.state).finished)

        // Arrives before loading is done, so the list may still grow.
        env.languages.value = languages(listOf(a.info))
        runCurrent()
        assertEquals(emptyList(), assertIs<GlobalSearchUiState.Results>(env.state).sources)
        assertEquals(0, a.calls.get())

        env.languages.value = languages(listOf(a.info, b.info))
        env.hasLoaded.value = true
        a.answer("One Piece")
        b.answer("One Piece")
        assertEquals(2, env.results { it.finished }.resultCount)
    }

    @Test
    fun noSourcesOnceLoaded() = runTest {
        val env = env(loaded = false)
        runCurrent()
        assertEquals(GlobalSearchUiState.Start(""), env.state)
        env.hasLoaded.value = true
        runCurrent()
        assertEquals(GlobalSearchUiState.NoSources, env.state)

        // A search submitted meanwhile runs when the first source is installed.
        env.submit()
        runCurrent()
        assertEquals(GlobalSearchUiState.NoSources, env.state)
        assertEquals(emptyList(), env.finished)
        env.languages.value = languages(listOf(a.info))
        a.answer("One Piece")
        assertEquals(1, env.results { it.finished }.resultCount)
    }

    @Test
    fun holdKeepsTheCard() = runTest {
        val env = env(a, b, c)
        env.submit()
        a.answer("One Piece Party")
        assertEquals("One Piece Party", env.answeredBy(a).card?.title)
        env.session.hold()

        // Better match for the query.
        b.answer("One Piece")
        assertEquals("One Piece Party", env.answeredBy(b).card?.title)
        c.fail()
        env.results { it.finished }

        // Joins the held card at the end, even as a favorite.
        env.favorites.value = setOf("c/One Piece Party")
        env.session.retry(setOf(c.key))
        c.answer("One Piece Party")
        val done = env.results { it.finished && it.outcome(c) is SourceOutcome.Found }
        assertEquals(listOf("a/One Piece Party", "c/One Piece Party"), done.card?.copies?.map { it.url })

        env.session.repeat()
        a.answer("One Piece Party")
        b.answer("One Piece")
        c.answer()
        assertEquals("One Piece", env.results { it.finished && it.outcome(c) == SourceOutcome.NoMatches }.card?.title)
    }

    @Test
    fun holdKeepsTheAbsenceOfACard() = runTest {
        val env = env(a, b)
        env.submit()
        a.answer("Other")
        assertNull(env.answeredBy(a).card)
        env.session.hold()
        b.answer("One Piece")
        val done = env.results { it.finished }
        assertNull(done.card)
        assertEquals(2, done.rows.size)
    }

    @Test
    fun retryEndsTheHoldOnTheAbsenceOfACard() = runTest {
        val env = env(a, b)
        env.submit()
        a.answer("Other")
        b.fail()
        assertNull(env.results { it.finished }.card)
        env.session.hold()
        env.session.retry(setOf(b.key))
        b.answer("One Piece")
        assertEquals("One Piece", env.results { it.finished && it.outcome(b) is SourceOutcome.Found }.card?.title)
    }

    @Test
    fun holdDuringARetry() = runTest {
        val env = env(a, b)
        env.submit()
        a.answer("One Piece Party")
        b.fail()
        env.results { it.finished }
        env.session.retry(setOf(b.key))
        env.session.hold()
        b.answer("One Piece")
        assertEquals("One Piece Party", env.results { it.finished && it.outcome(b) is SourceOutcome.Found }.card?.title)
    }

    @Test
    fun holdAfterFinishingLastsThroughRetries() = runTest {
        val env = env(a, b, c)
        env.submit()
        a.answer("One Piece Party")
        b.fail()
        c.fail()
        env.results { it.finished }
        env.session.hold()
        listOf(b, c).forEach { source ->
            env.session.retry(setOf(source.key))
            source.answer("One Piece")
            val done = env.results { it.finished && it.outcome(source) is SourceOutcome.Found }
            assertEquals("One Piece Party", done.card?.title)
        }
    }

    @Test
    fun finishedCardCanChangeDuringARetryThenFreezesAgain() = runTest {
        val env = env(a, b, c)
        env.submit()
        a.answer("One Piece Party")
        b.fail()
        c.fail()
        assertEquals("One Piece Party", env.results { it.finished }.card?.title)

        env.session.retry(setOf(b.key, c.key))
        b.answer("One Piece")
        assertEquals("One Piece", env.answeredBy(b).card?.title)
        c.answer("One Piece")
        val urls = env.results { it.finished }.card?.copies?.map { it.url }
        assertEquals(listOf("b/One Piece", "c/One Piece"), urls)

        env.favorites.value = setOf("c/One Piece")
        runCurrent()
        assertEquals(urls, assertIs<GlobalSearchUiState.Results>(env.state).card?.copies?.map { it.url })
    }

    @Test
    fun holdBeforeAnythingIsFoundIsIgnored() = runTest {
        val env = env(a, b)
        env.session.hold()
        env.submit()
        a.answer()
        env.answeredBy(a)
        env.session.hold()
        b.answer("One Piece")
        assertEquals("One Piece", env.results { it.finished }.card?.title)
    }

    @Test
    fun holdRightAfterANewSearchDoesNotKeepTheOldCard() = runTest {
        val env = env(a, b)
        env.submit()
        a.answer("One Piece Party")
        env.answeredBy(a)
        env.session.repeat()
        // The old card is still in the state here: nothing has run since.
        assertNotNull(assertIs<GlobalSearchUiState.Results>(env.state).card)
        env.session.hold()
        b.ignore()
        a.answer("One Piece Party")
        b.answer("One Piece")
        assertEquals("One Piece", env.results { it.finished }.card?.title)
    }

    @Test
    fun repeatIfSourcesChangedOnlyRunsWhenTheyDid() = runTest {
        val env = env(a)
        env.session.repeatIfSourcesChanged()
        runCurrent()
        assertNull(env.session.lastQuery)

        env.submit()
        a.answer("One Piece")
        val first = env.results { it.finished }
        env.session.repeatIfSourcesChanged()
        runCurrent()
        assertEquals(first, env.state)
        assertEquals(1, a.calls.get())

        env.typed.value = "something else"
        env.languages.value = languages(listOf(a.info, b.info))
        env.session.repeatIfSourcesChanged()
        a.answer("One Piece")
        b.answer("One Piece")
        env.typed.value = QUERY
        assertEquals(2, env.results { it.finished && it.sources.size == 2 }.resultCount)
        assertEquals(listOf(QUERY, QUERY), a.queries)
        assertEquals(listOf(QUERY), b.queries)

        // Same sources in another order.
        env.languages.value = languages(listOf(b.info, a.info))
        env.session.repeatIfSourcesChanged()
        runCurrent()
        assertEquals(2, a.calls.get())
        assertTrue(assertIs<GlobalSearchUiState.Results>(env.state).finished)
    }

    @Test
    fun repeatWithoutASearchDoesNothing() = runTest {
        val env = env(a)
        env.session.repeat()
        env.session.searchNow()
        env.session.retry(setOf(a.key))
        runCurrent()
        assertNull(env.session.lastQuery)
        assertEquals(GlobalSearchUiState.Start(""), env.state)
    }

    @Test
    fun favoriteAddedLaterUpdatesState() = runTest {
        val env = env(a, b, c)
        env.submit()
        a.answer("One Piece")
        env.answeredBy(a)
        b.answer("One Piece")
        assertEquals(listOf("a/One Piece", "b/One Piece"), env.answeredBy(b).card?.copies?.map { it.url })
        env.favorites.value = setOf("b/One Piece")
        runCurrent()
        assertEquals(
            listOf("b/One Piece", "a/One Piece"),
            assertIs<GlobalSearchUiState.Results>(env.state).card?.copies?.map { it.url },
        )

        // The card freezes in the order it had, with the favorite first.
        c.answer("One Piece")
        val urls = env.results { it.finished }.card?.copies?.map { it.url }
        assertEquals(listOf("b/One Piece", "a/One Piece", "c/One Piece"), urls)
    }

    @Test
    fun favoriteAddedAfterFinishingKeepsTheFirstCopy() = runTest {
        val env = env(a, b)
        env.submit()
        a.answer("One Piece")
        env.answeredBy(a)
        b.answer("One Piece")
        val done = env.results { it.finished }
        assertEquals(listOf("a/One Piece", "b/One Piece"), done.card?.copies?.map { it.url })
        env.favorites.value = setOf("b/One Piece")
        runCurrent()
        assertEquals(done, env.state)
    }

    /** On several threads: every retry writes its own answer at the same time as the others. */
    @Test
    fun answersArrivingTogetherAreAllKept() = runTest {
        val job = Job()
        try {
            val sources = List(40) { Source("s$it") }
            val env = Env(CoroutineScope(Dispatchers.Default + job), sources.map { it.info })
            env.submit()
            sources.forEach { it.fail() }
            env.session.state.first { it is GlobalSearchUiState.AllFailed }
            sources.forEach { env.session.retry(setOf(it.key)) }
            sources.forEach { it.answer("Other") }
            val done = env.results { it.finished }
            assertEquals(sources.map { it.key }.toSet(), done.rows.map { it.source.key }.toSet())
            assertEquals(sources.size, done.rows.size)
        } finally {
            job.cancelAndJoin()
        }
    }

    private companion object {
        const val QUERY = "one piece"

        fun info(service: FakeApiService) =
            KmpSourceInformation(apiService = service, name = service.serviceName, icon = null, packageName = service.serviceName)

        fun languages(sources: List<KmpSourceInformation>) =
            SearchLanguagesState(sources, groups = emptyList(), defaults = emptySet(), overrides = emptyMap())

        fun GlobalSearchUiState.Results.outcome(source: Source) = sources.find { it.key == source.key }?.outcome

        fun GlobalSearchUiState.Results.titles() =
            sources.flatMap { (it.outcome as? SourceOutcome.Found)?.items.orEmpty() }.map { it.title }
    }
}
