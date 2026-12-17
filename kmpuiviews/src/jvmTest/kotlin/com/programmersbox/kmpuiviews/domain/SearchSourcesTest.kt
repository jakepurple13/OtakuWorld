package com.programmersbox.kmpuiviews.domain

import com.programmersbox.kmpmodels.KmpSourceInformation
import com.programmersbox.kmpuiviews.testing.FakeApiService
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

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
    fun emptySourcesCompletesEmpty() = runTest {
        assertTrue(searchSources(emptyList(), "x").toList().isEmpty())
    }

    @Test
    fun cancelledCollectorDoesNotCallOnError() = runTest {
        val a = info(FakeApiService(serviceName = "A", onSearch = { awaitCancellation() }))
        val errors = mutableListOf<Throwable>()

        val job = launch { searchSources(listOf(a), "moon", onError = { _, t -> errors += t }).toList() }
        advanceUntilIdle()
        job.cancel()
        job.join()

        assertTrue(errors.isEmpty())
    }
}
