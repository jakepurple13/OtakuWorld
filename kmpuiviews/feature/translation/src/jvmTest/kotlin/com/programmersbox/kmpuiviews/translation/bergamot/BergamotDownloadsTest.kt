package com.programmersbox.kmpuiviews.translation.bergamot

import kotlinx.coroutines.runBlocking
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class BergamotDownloadsTest {
    private val dir: File = Files.createTempDirectory("bergamot-downloads").toFile()
    private val server = FakeServer(fakePair("ja", "en", 10) + fakePair("en", "es", 40))

    @AfterTest
    fun tearDown() {
        server.close()
        dir.deleteRecursively()
    }

    private fun downloads(runtime: FakeRuntime): BergamotDownloads {
        val store = BergamotModelStore(server.index(File(dir, "index.json")), dir, server.client)
        return BergamotDownloads(runtime, store)
    }

    @Test
    fun `missing lists library then directions`() = runBlocking<Unit> {
        val missing = downloads(FakeRuntime()).missing("ja", "es")
        assertEquals(listOf("Offline translator", "Japanese → English model", "English → Spanish model"), missing.map { it.label })
        assertEquals(listOf(7_000_000L, 30L, 120L), missing.map { it.bytes })
    }

    @Test
    fun `nothing missing when all installed`() = runBlocking<Unit> {
        val downloads = downloads(FakeRuntime(installed = true))
        downloads.missing("ja", "es").forEach { downloads.download(it) { _, _ -> } }
        assertEquals(emptyList(), downloads.missing("ja", "es"))
    }

    @Test
    fun `download reports cumulative bytes against the pair total`() = runBlocking<Unit> {
        val downloads = downloads(FakeRuntime(installed = true))
        val seen = mutableListOf<Pair<Long, Long>>()
        downloads.download(downloads.missing("ja", "en").single()) { d, t -> seen += d to t }
        assertEquals(30L, seen.last().first)
        assertTrue(seen.all { it.second == 30L })
        assertEquals(seen.map { it.first }.sorted(), seen.map { it.first })
    }

    @Test
    fun `no route is a non-retryable unavailable`() = runBlocking<Unit> {
        val e = assertFailsWith<BergamotNoRoute> { downloads(FakeRuntime()).missing("tl", "en") }
        assertTrue("Pick Ollama or Custom" in e.message!!)
    }

    @Test
    fun `missing library is listed only until installed`() = runBlocking<Unit> {
        val runtime = FakeRuntime()
        val downloads = downloads(runtime)
        assertEquals(BergamotDownload.Library(7_000_000L), downloads.missingLibrary())
        runtime.install { _, _ -> }
        assertEquals(null, downloads.missingLibrary())
        assertEquals(emptyList(), synchronized(server.requests) { server.requests.toList() }, "no index needed")
    }
}
