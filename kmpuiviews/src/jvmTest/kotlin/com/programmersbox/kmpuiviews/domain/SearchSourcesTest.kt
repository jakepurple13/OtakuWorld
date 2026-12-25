package com.programmersbox.kmpuiviews.domain

import com.programmersbox.kmpmodels.KmpSourceInformation
import com.programmersbox.kmpuiviews.testing.FakeApiService
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds

class SearchSourcesTest {
    private fun info(service: FakeApiService) =
        KmpSourceInformation(apiService = service, name = service.serviceName, icon = null, packageName = service.serviceName)

    @Test
    fun emitsOneResultPerSource() = runTest {
        val a = info(FakeApiService(serviceName = "A", onSearch = { listOf("Moon") }))
        val b = info(FakeApiService(serviceName = "B", onSearch = { emptyList() }))

        val results = searchSources(listOf(a, b), "moon").toList()

        assertEquals(2, results.size)
        assertEquals(listOf("Moon"), results.first { it.source.name == "A" }.items.map { it.title })
        assertTrue(results.first { it.source.name == "B" }.items.isEmpty())
    }

    @Test
    fun throwingSourceEmitsEmptyAndOthersContinue() = runTest {
        val a = info(FakeApiService(serviceName = "A", onSearch = { throw IllegalStateException("down") }))
        val b = info(FakeApiService(serviceName = "B", onSearch = { listOf("Moon") }))
        val errors = mutableListOf<Pair<KmpSourceInformation, Throwable>>()

        val results = searchSources(listOf(a, b), "moon", onError = { s, t -> errors += s to t }).toList()

        assertEquals(2, results.size)
        assertTrue(results.first { it.source.name == "A" }.items.isEmpty())
        assertEquals(1, results.first { it.source.name == "B" }.items.size)
        assertEquals(1, errors.size)
        assertEquals("A", errors.single().first.name)
        assertIs<IllegalStateException>(errors.single().second)
        assertIs<IllegalStateException>(results.first { it.source.name == "A" }.error)
        assertNull(results.first { it.source.name == "B" }.error)
    }

    @Test
    fun linkageErrorEmitsEmptyAndOthersContinue() = runTest {
        val a = info(FakeApiService(serviceName = "A", onSearch = { throw NoSuchMethodError("stale") }))
        val b = info(FakeApiService(serviceName = "B", onSearch = { listOf("Moon") }))
        val errors = mutableListOf<Pair<KmpSourceInformation, Throwable>>()

        val results = searchSources(listOf(a, b), "moon", onError = { s, t -> errors += s to t }).toList()

        assertEquals(2, results.size)
        assertTrue(results.first { it.source.name == "A" }.items.isEmpty())
        assertEquals(1, results.first { it.source.name == "B" }.items.size)
        assertEquals(1, errors.size)
        assertEquals("A", errors.single().first.name)
        assertIs<NoSuchMethodError>(errors.single().second)
    }

    @Test
    fun sourceThatNeverAnswersFailsAndOthersContinue() = runTest {
        val a = info(FakeApiService(serviceName = "A", onSearch = { awaitCancellation() }))
        val b = info(FakeApiService(serviceName = "B", onSearch = { listOf("Moon") }))
        val errors = mutableListOf<KmpSourceInformation>()

        val results = searchSources(listOf(a, b), "moon", timeout = 50.milliseconds, onError = { s, _ -> errors += s }).toList()

        assertEquals(2, results.size)
        assertNotNull(results.first { it.source.name == "A" }.error)
        assertEquals(1, results.first { it.source.name == "B" }.items.size)
        assertEquals(listOf("A"), errors.map { it.name })
    }

    @Test
    fun sourceThatBlocksItsThreadStillTimesOut() = runTest {
        val release = CountDownLatch(1)
        val returned = AtomicBoolean(false)
        // The bounded await only stops a broken time limit from hanging the test run.
        val a = info(
            FakeApiService(serviceName = "A", onSearch = { release.await(10, TimeUnit.SECONDS); returned.set(true); emptyList() })
        )

        val results = searchSources(listOf(a), "moon", timeout = 50.milliseconds).toList()
        assertFalse(returned.get(), "the result waited for the blocked search")
        release.countDown()

        assertNotNull(results.single().error)
    }

    @Test
    fun timeoutInsideASourceIsAFailure() = runTest {
        val a = info(FakeApiService(serviceName = "A", onSearch = { withTimeout(1) { awaitCancellation() } }))

        val results = searchSources(listOf(a), "moon").toList()

        assertNotNull(results.single().error)
    }

    @Test
    fun emptySourcesCompletesEmpty() = runTest {
        assertTrue(searchSources(emptyList(), "x").toList().isEmpty())
    }

    @Test
    fun cancelledCollectorDoesNotCallOnError() = runTest {
        val started = CompletableDeferred<Unit>()
        val stopped = CompletableDeferred<Unit>()
        val a = info(
            FakeApiService(
                serviceName = "A",
                onSearch = {
                    started.complete(Unit)
                    try {
                        awaitCancellation()
                    } finally {
                        stopped.complete(Unit)
                    }
                },
            )
        )
        val errors = mutableListOf<Throwable>()

        val job = launch { searchSources(listOf(a), "moon", onError = { _, t -> errors += t }).toList() }
        started.await()
        job.cancel()
        job.join()
        stopped.await()

        assertTrue(errors.isEmpty())
    }
}
