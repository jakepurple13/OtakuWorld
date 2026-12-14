package com.programmersbox.kmpuiviews.translation.bergamot

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import java.io.File
import java.io.IOException
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class BergamotModelStoreTest {

    private val dir: File = Files.createTempDirectory("bergamot-store").toFile()

    private val jaEn = fakePair("ja", "en", 10)
    private val jaEs = fakePair("ja", "es", 15)
    private val enEs = fakePair("en", "es", 40)
    private val server = FakeServer(jaEn + enEs)
    private val released = mutableListOf<String>()

    @AfterTest
    fun tearDown() {
        server.close()
        dir.deleteRecursively()
    }

    private fun store(server: FakeServer = this.server) =
        BergamotModelStore(server.index(File(dir, "index.json")), dir, server.client, release = { released += it })

    private suspend fun BergamotModelStore.pair(source: String, target: String) = route(source, target)!!.single()

    @Test
    fun `route prefers direct`() = runBlocking<Unit> {
        val both = FakeServer(jaEn + jaEs + enEs)
        try {
            assertEquals(listOf("ja-es"), store(both).route("ja", "es")!!.map { it.key })
        } finally {
            both.close()
        }
    }

    @Test
    fun `route pivots via en`() = runBlocking<Unit> {
        assertEquals(listOf("ja-en", "en-es"), store().route("ja", "es")!!.map { it.key })
    }

    @Test
    fun `route is null without a path`() = runBlocking<Unit> {
        assertEquals(null, store().route("es", "ja"))
    }

    @Test
    fun `missing lists only absent directions`() = runBlocking<Unit> {
        val store = store()
        store.install(store.pair("ja", "en")) {}
        assertEquals(listOf("en-es"), store.missing("ja", "es")!!.map { it.key })
    }

    @Test
    fun `install checks sha and leaves no part files`() = runBlocking<Unit> {
        val bad = jaEn.map { if (it.type == "lex") FakeFile(it.from, it.to, it.type, it.bytes, hash = "0".repeat(64)) else it }
        val badServer = FakeServer(bad + enEs)
        val store = store(badServer)
        try {
            assertFailsWith<IOException> { store.install(store.pair("ja", "en")) {} }
        } finally {
            badServer.close()
        }
        assertTrue(!File(dir, "ja-en/pair.json").exists())
        assertEquals(emptyList(), dir.walk().filter { it.name.endsWith(".part") }.toList())
        assertEquals(emptyList(), store.installed.value)
    }

    @Test
    fun `install survives a new store`() = runBlocking<Unit> {
        val first = store()
        first.install(first.pair("ja", "en")) {}
        val again = store()
        assertEquals(listOf("ja-en"), again.installed.value.map { it.key })
        assertNotNull(again.filesFor("ja", "en"))
    }

    @Test
    fun `concurrent installs of one direction fetch once`() = runBlocking<Unit> {
        val store = store()
        val pair = store.pair("ja", "en")
        listOf(
            async(Dispatchers.Default) { store.install(pair) {} },
            async(Dispatchers.Default) { store.install(pair) {} },
        ).awaitAll()
        jaEn.forEach { file ->
            assertEquals(1, server.requests.count { it == TEST_ATTACHMENT_BASE + file.location }, file.location)
        }
    }

    @Test
    fun `delete during install cancels it and leaves nothing`() = runBlocking<Unit> {
        val store = store()
        val pair = store.pair("ja", "en")
        val model = jaEn.single { it.type == "model" }
        val gate = CompletableDeferred<Unit>()
        server.gates[model.location] = gate
        val install = async(Dispatchers.Default) { runCatching { store.install(pair) {} } }
        withTimeout(10_000) { while (dir.walk().none { it.name.endsWith(".part") }) yield() }

        store.delete("ja-en")

        assertTrue(install.await().exceptionOrNull() is BergamotInstallDeleted)
        assertTrue(!File(dir, "ja-en").exists())
        assertEquals(emptyList(), store.installed.value)
        gate.complete(Unit)
    }

    @Test
    fun `cancelling the caller of install still cancels`() = runBlocking<Unit> {
        val store = store()
        val pair = store.pair("ja", "en")
        server.gates[jaEn.single { it.type == "model" }.location] = CompletableDeferred()
        val install = async(Dispatchers.Default) { store.install(pair) {} }
        withTimeout(10_000) { while (dir.walk().none { it.name.endsWith(".part") }) yield() }

        install.cancel()

        assertFailsWith<CancellationException> { install.await() }
        assertEquals(emptyList(), store.installed.value)
    }

    @Test
    fun `parallel installs of two directions both end up published`() = runBlocking<Unit> {
        repeat(20) { round ->
            val roundDir = File(dir, "round$round").also { it.mkdirs() }
            val store = BergamotModelStore(server.index(File(roundDir, "index.json")), roundDir, server.client)
            val pairs = store.route("ja", "es")!!
            val start = CompletableDeferred<Unit>()
            pairs.map { pair -> async(Dispatchers.IO) { start.await(); store.install(pair) {} } }
                .also { start.complete(Unit) }
                .awaitAll()
            assertEquals(setOf("ja-en", "en-es"), store.installed.value.map { it.key }.toSet())
            assertEquals(pairs.sumOf { it.sizeBytes }, store.installedBytes.value)
            assertNotNull(store.filesFor("ja", "es"))
        }
    }

    @Test
    fun `delete releases the loaded model`() = runBlocking<Unit> {
        val store = store()
        store.install(store.pair("ja", "en")) {}
        store.delete("ja-en")
        assertEquals(listOf("ja-en"), released)
        assertTrue(!File(dir, "ja-en").exists())
        assertEquals(0L, store.installedBytes.value)
    }

    @Test
    fun `offline with no cache throws a retryable reason`() = runBlocking<Unit> {
        val offline = FakeServer(emptyList(), indexBody = { error("offline") })
        val e = assertFailsWith<BergamotIndexUnavailable> { store(offline).route("ja", "es") }
        assertEquals("Couldn't load the offline model list. Check your connection and retry.", e.message)
        offline.close()
    }

    @Test
    fun `offline with cache uses it`() = runBlocking<Unit> {
        store().route("ja", "es")
        val offline = FakeServer(emptyList(), indexBody = { error("offline") })
        assertEquals(listOf("ja-en", "en-es"), store(offline).route("ja", "es")!!.map { it.key })
        offline.close()
    }

    @Test
    fun `filesFor uses shared vocab twice`() = runBlocking<Unit> {
        val store = store()
        store.install(store.pair("ja", "en")) {}
        val files = store.filesFor("ja", "en")!!.single()
        assertEquals("ja-en", files.key)
        assertEquals(files.srcVocab, files.trgVocab)
        assertTrue(files.model.isFile && files.lex!!.isFile)
        assertTrue(files.srcVocab.name.endsWith(".spm"), files.srcVocab.name)
        assertEquals(null, store.filesFor("ja", "es"))
    }

    @Test
    fun `installedBytes sums files once`() = runBlocking<Unit> {
        val store = store()
        store.install(store.pair("ja", "en")) {}
        assertEquals(30L, store.installedBytes.value)
        store.install(store.pair("en", "es")) {}
        assertEquals(150L, store.installedBytes.value)
    }

    @Test
    fun `targets follow routes over index and installed`() = runBlocking<Unit> {
        assertEquals(listOf("en", "es"), store().targets())
    }

    @Test
    fun `constructing the store makes no request`() = runBlocking<Unit> {
        val store = store()
        assertEquals(emptyList(), store.installed.value)
        assertEquals(0L, store.installedBytes.value)
        assertEquals(emptyList(), server.requests)
    }
}
