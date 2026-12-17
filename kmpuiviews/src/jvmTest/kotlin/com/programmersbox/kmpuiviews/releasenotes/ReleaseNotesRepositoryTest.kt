package com.programmersbox.kmpuiviews.releasenotes

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import java.io.File
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Instant

class ReleaseNotesRepositoryTest {
    private val fixture = javaClass.getResource("/releasenotes/CHANGELOG.fixture.md")!!.readText()
    private val clock = object : Clock {
        override fun now(): Instant = Instant.fromEpochMilliseconds(1234L)
    }

    private class FakeStore(var saved: SavedReleaseNotes? = null) : ReleaseNotesStore {
        override suspend fun read() = saved
        override suspend fun write(saved: SavedReleaseNotes) {
            this.saved = saved
        }
    }

    private fun repo(store: ReleaseNotesStore, engine: MockEngine) =
        ReleaseNotesRepository(store, HttpClient(engine), clock)

    @Test
    fun refreshSavesAndPublishes() = runBlocking {
        val store = FakeStore()
        val r = repo(store, MockEngine { respond(fixture, HttpStatusCode.OK) })
        assertTrue(r.refresh())
        assertEquals(SavedReleaseNotes(fixture, 1234L), store.saved)
        assertEquals(3, r.state.value.versions!!.size)
        assertFalse(r.state.value.isRefreshing)
    }

    @Test
    fun requestsDevelopRawUrl() = runBlocking {
        val urls = mutableListOf<String>()
        val r = repo(FakeStore(), MockEngine { urls += it.url.toString(); respond(fixture, HttpStatusCode.OK) })
        r.refresh()
        assertEquals(
            listOf("https://raw.githubusercontent.com/jakepurple13/OtakuWorld/develop/CHANGELOG.md"),
            urls
        )
    }

    @Test
    fun badBodyKeepsSavedCopy() = runBlocking {
        val saved = SavedReleaseNotes(fixture, 5L)
        val store = FakeStore(saved)
        val n = AtomicInteger()
        val r = repo(store, MockEngine {
            if (n.getAndIncrement() == 0) respond("nope", HttpStatusCode.NotFound)
            else respond("<html>…</html>", HttpStatusCode.OK)
        })
        r.loadSaved()
        assertFalse(r.refresh())
        assertFalse(r.refresh())
        assertEquals(saved, store.saved)
        assertEquals(3, r.state.value.versions!!.size)
    }

    @Test
    fun networkErrorReturnsFalse() = runBlocking {
        val r = repo(FakeStore(), MockEngine { throw IOException("boom") })
        assertFalse(r.refresh())
        assertFalse(r.state.value.isRefreshing)
    }

    @Test
    fun concurrentRefreshSendsOneRequest() = runBlocking {
        val n = AtomicInteger()
        val r = repo(FakeStore(), MockEngine {
            n.incrementAndGet()
            delay(100)
            respond(fixture, HttpStatusCode.OK)
        })
        val results = listOf(async { r.refresh() }, async { r.refresh() }).awaitAll()
        assertEquals(listOf(true, true), results)
        assertEquals(1, n.get())
    }

    @Test
    fun cancelledOwnerDoesNotFailOtherCallerOrWedge() = runBlocking {
        val n = AtomicInteger()
        val r = repo(FakeStore(), MockEngine {
            n.incrementAndGet()
            delay(200)
            respond(fixture, HttpStatusCode.OK)
        })
        val owner = launch { r.refresh() }
        delay(50)
        val other = async { r.refresh() }
        delay(50)
        owner.cancel()
        assertTrue(other.await())
        assertEquals(1, n.get())
        assertFalse(r.state.value.isRefreshing)
        assertTrue(r.refresh())
        assertEquals(2, n.get())
    }

    @Test
    fun loadSavedPublishesWithoutNetwork() = runBlocking {
        val r = repo(FakeStore(SavedReleaseNotes(fixture, 99L)), MockEngine { error("no network") })
        r.loadSaved()
        assertEquals(3, r.state.value.versions!!.size)
        assertEquals(99L, r.state.value.fetchedAtMillis)
    }

    @Test
    fun loadSavedPicksUpNewerExternalWrite() = runBlocking {
        val store = FakeStore(SavedReleaseNotes(fixture, 10L))
        val r = repo(store, MockEngine { error("no network") })
        r.loadSaved()
        assertEquals(10L, r.state.value.fetchedAtMillis)
        store.saved = SavedReleaseNotes(fixture, 20L)
        r.loadSaved()
        assertEquals(20L, r.state.value.fetchedAtMillis)
    }

    @Test
    fun loadSavedDoesNotOverwriteNewerInMemoryData() = runBlocking {
        val store = FakeStore()
        val r = repo(store, MockEngine { respond(fixture, HttpStatusCode.OK) })
        assertTrue(r.refresh())
        assertEquals(1234L, r.state.value.fetchedAtMillis)
        store.saved = SavedReleaseNotes(fixture, 5L)
        r.loadSaved()
        assertEquals(1234L, r.state.value.fetchedAtMillis)
    }

    @Test
    fun corruptSavedFileReadsAsNull() = runBlocking {
        val f = File.createTempFile("rnotes", ".json").apply { writeText("{not json"); deleteOnExit() }
        assertNull(FileReleaseNotesStore(f).read())
    }

    @Test
    fun fileStoreRoundTrips() = runBlocking {
        val f = File.createTempFile("rnotes", ".json").apply { delete(); deleteOnExit() }
        val s = FileReleaseNotesStore(f)
        val saved = SavedReleaseNotes("# x\n\"quoted\"", 42L)
        s.write(saved)
        assertEquals(saved, s.read())
    }
}
