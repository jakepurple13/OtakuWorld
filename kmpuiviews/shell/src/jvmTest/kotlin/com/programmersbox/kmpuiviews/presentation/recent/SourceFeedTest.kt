package com.programmersbox.kmpuiviews.presentation.recent

import com.programmersbox.kmpmodels.KmpApiService
import com.programmersbox.kmpmodels.KmpItemModel
import com.programmersbox.kmpuiviews.testing.FakeApiService
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Answers when [gate] opens and never looks at cancellation, which `flow { }` would do on emit. */
internal class StubbornFlow(
    private val gate: CompletableDeferred<Unit>,
    private val answer: () -> List<KmpItemModel>,
) : Flow<List<KmpItemModel>> {
    override suspend fun collect(collector: FlowCollector<List<KmpItemModel>>) {
        withContext(NonCancellable) { gate.await() }
        collector.emit(answer())
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class SourceFeedTest {

    private val a = FakeApiService("A")
    private val b = FakeApiService("B")
    private val errors = mutableListOf<String>()

    private fun TestScope.feed(load: (KmpApiService, Int) -> Flow<List<KmpItemModel>>) = SourceFeed(
        scope = backgroundScope,
        load = load,
        onError = { source, e -> errors += "${source.serviceName}: ${e.message}" },
    )

    private fun KmpApiService.item(url: String) =
        KmpItemModel(title = url, description = "", url = url, imageUrl = "", source = this)

    @Test
    fun setSourceDoesNotLoad() = runTest {
        val feed = feed { source, page -> flow { emit(listOf(source.item("$page"))) } }

        feed.setSource(a)
        runCurrent()
        assertFalse(feed.hasStarted)
        assertTrue(feed.items.isEmpty())

        feed.ensureLoaded()
        runCurrent()
        assertTrue(feed.hasStarted)
        assertEquals(listOf("1"), feed.items.map { it.url })
    }

    @Test
    fun pagesAddUpWithoutDuplicatesAndResetStartsOver() = runTest {
        val feed = feed { source, page -> flow { emit(listOf(source.item("same"), source.item("$page"))) } }
        feed.setSource(a)
        feed.ensureLoaded()
        runCurrent()

        feed.loadMore()
        runCurrent()
        assertEquals(listOf("same", "1", "2"), feed.items.map { it.url })

        feed.reset()
        runCurrent()
        assertEquals(listOf("same", "1"), feed.items.map { it.url })
    }

    @Test
    fun loadMoreWaitsForTheRunningLoad() = runTest {
        val pages = mutableListOf<Int>()
        val feed = feed { _, page -> flow { pages += page; awaitCancellation() } }
        feed.setSource(a)
        feed.ensureLoaded()
        runCurrent()

        feed.loadMore()
        runCurrent()

        assertEquals(listOf(1), pages)
    }

    @Test
    fun loadMoreRepeatsThePageThatFailed() = runTest {
        val pages = mutableListOf<Int>()
        val failing = mutableSetOf(1, 2)
        val feed = feed { source, page ->
            flow {
                pages += page
                if (failing.remove(page)) error("down")
                emit(listOf(source.item("$page")))
            }
        }
        feed.setSource(a)
        feed.ensureLoaded()
        runCurrent()

        repeat(4) {
            feed.loadMore()
            runCurrent()
        }

        assertEquals(listOf(1, 1, 2, 2, 3), pages)
        assertEquals(listOf("1", "2", "3"), feed.items.map { it.url })
    }

    @Test
    fun answerThatIgnoresCancellationIsDropped() = runTest {
        val gate = CompletableDeferred<Unit>()
        val feed = feed { source, _ ->
            if (source === a) StubbornFlow(gate) { listOf(a.item("late")) } else flow { emit(listOf(b.item("b"))) }
        }
        feed.setSource(a)
        feed.ensureLoaded()
        runCurrent()

        feed.setSource(b)
        feed.ensureLoaded()
        gate.complete(Unit)
        runCurrent()

        assertEquals(listOf("b"), feed.items.map { it.url })
    }

    @Test
    fun lateErrorOfAReplacedLoadIsDropped() = runTest {
        val gate = CompletableDeferred<Unit>()
        val feed = feed { source, _ ->
            if (source === a) StubbornFlow(gate) { error("late") } else flow { emit(listOf(b.item("b"))) }
        }
        feed.setSource(a)
        feed.ensureLoaded()
        runCurrent()

        feed.setSource(b)
        feed.ensureLoaded()
        gate.complete(Unit)
        runCurrent()

        assertTrue(errors.isEmpty())
        assertFalse(feed.lastLoadFailed)
    }

    @Test
    fun refreshingStopsWhenTheLoadIsCancelled() = runTest {
        val feed = feed { _, _ -> flow { awaitCancellation() } }
        feed.setSource(a)
        feed.ensureLoaded()
        runCurrent()
        assertTrue(feed.isRefreshing)

        feed.setSource(null)
        runCurrent()

        assertFalse(feed.isRefreshing)
    }

    @Test
    fun cancelledLoadDoesNotStopTheNewerRefresh() = runTest {
        val gates = List(2) { CompletableDeferred<Unit>() }
        var loads = 0
        val feed = feed { source, _ -> StubbornFlow(gates[loads++]) { listOf(source.item("new")) } }
        feed.setSource(a)
        feed.ensureLoaded()
        runCurrent()
        feed.reset()
        runCurrent()

        gates[0].complete(Unit)
        runCurrent()
        assertTrue(feed.isRefreshing)

        gates[1].complete(Unit)
        runCurrent()
        assertFalse(feed.isRefreshing)
        assertEquals(listOf("new"), feed.items.map { it.url })
    }

    @Test
    fun ensureLoadedRetriesAnEmptyFailedFeed() = runTest {
        var failing = true
        val feed = feed { source, _ -> flow { if (failing) error("down") else emit(listOf(source.item("ok"))) } }
        feed.setSource(a)
        feed.ensureLoaded()
        runCurrent()
        assertTrue(feed.lastLoadFailed)
        assertFalse(feed.isRefreshing)
        assertEquals(listOf("A: down"), errors)

        failing = false
        feed.ensureLoaded()
        runCurrent()

        assertFalse(feed.lastLoadFailed)
        assertEquals(listOf("ok"), feed.items.map { it.url })
    }
}
