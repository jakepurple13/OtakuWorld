package com.programmersbox.lnreader

import com.programmersbox.lnreader.repo.LnPluginEntry
import com.programmersbox.lnreader.runtime.LnPluginException
import com.programmersbox.lnreader.runtime.LnPluginInfo
import com.programmersbox.lnreader.runtime.LnStorage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonPrimitive
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import java.io.File
import java.io.IOException
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.time.measureTime

private const val REPO = "github.com/lnreader/lnreader-plugins"
private const val OTHER_REPO = "https://example.com/p.json"

class LnPluginStoreTest {
    private val server = MockWebServer()
    private lateinit var root: File
    private lateinit var store: LnPluginStore

    @BeforeTest
    fun setUp() {
        server.start()
        root = Files.createTempDirectory("lnstore").toFile()
        store = newStore()
    }

    @AfterTest
    fun tearDown() {
        server.close()
        root.deleteRecursively()
    }

    // Plugin links must be https, so the client sends a made-up https host to the plain http MockWebServer.
    private fun httpsClient() = client { chain -> toServer(chain).newBuilder().request(chain.request()).build() }

    private fun newStore() = LnPluginStore(root, httpsClient())

    private fun client(interceptor: Interceptor) = OkHttpClient.Builder().addInterceptor(interceptor).build()

    private fun toServer(chain: Interceptor.Chain) = chain.request().let { request ->
        val url = request.url.newBuilder().scheme("http").host(server.hostName).port(server.port).build()
        chain.proceed(request.newBuilder().url(url).build())
    }

    private fun serve(code: String) = server.enqueue(MockResponse.Builder().body(code).build())

    private fun entry(version: String = "1.0.0", id: String = "foo", url: String = "https://plugins.test/foo.js") =
        LnPluginEntry(id, "Foo", "https://foo.test/", "English", version, url)

    private fun info(version: String = "1.0.0") = LnPluginInfo(
        id = "foo", name = "Foo", site = "https://foo.test/", version = version,
        settings = mapOf("a" to JsonPrimitive("b")), imageHeaders = emptyMap(), hasLatest = true, hasParsePage = false,
    )

    private suspend fun install(version: String = "1.0.0", repo: String = REPO, code: String = "code $version"): InstalledLnPlugin {
        serve(code)
        return store.install(repo, entry(version)) { info(version) }
    }

    /** Values are written in the background. */
    private suspend fun awaitSaved(plugin: InstalledLnPlugin, key: String, value: String?) = withTimeout(10.seconds) {
        while (newStore().storage(plugin).get(key) != value) delay(10)
    }

    private fun LnStorage.all() = keys().associateWith { get(it) }

    @Test
    fun `an installed plugin is still there after a restart`() = runBlocking {
        serve("code")
        var checked: String? = null
        val plugin = store.install(REPO, entry()) { code -> info().also { checked = code } }
        assertEquals("code", checked)
        assertEquals(InstalledLnPlugin(REPO, entry(), info()), plugin)
        val restarted = newStore()
        assertEquals(listOf(plugin), restarted.installed())
        assertEquals("code", restarted.code(plugin))
    }

    @Test
    fun `an update replaces the code and keeps the storage`() = runBlocking {
        val old = install("1.0.0")
        store.storage(old).set("key", "1")
        val new = install("2.0.0")
        assertEquals(listOf(new), store.installed())
        assertEquals("code 2.0.0", store.code(new))
        assertEquals("1", store.storage(new).get("key"))
        awaitSaved(new, "key", "1")
    }

    @Test
    fun `an update that fails its check keeps the old version`() = runBlocking {
        val old = install("1.0.0")
        serve("broken")
        val error = assertFailsWith<LnPluginException> { store.install(REPO, entry("2.0.0")) { throw LnPluginException("broken plugin") } }
        assertEquals("broken plugin", error.message)
        assertEquals(listOf(old), store.installed())
        assertEquals("code 1.0.0", store.code(old))
    }

    @Test
    fun `a first install that fails its check is recorded`() = runBlocking {
        serve("broken")
        val plugin = store.install(REPO, entry()) { throw LnPluginException("broken plugin") }
        assertEquals(InstalledLnPlugin(REPO, entry(), info = null, loadError = "broken plugin"), plugin)
        assertEquals(listOf(plugin), store.installed())
        assertEquals("broken", store.code(plugin))
    }

    @Test
    fun `a cancelled install leaves nothing`() = runBlocking {
        serve("code")
        lateinit var install: Job
        install = launch { store.install(REPO, entry()) { install.cancel(); awaitCancellation() } }
        install.join()
        assertEquals(emptyList(), store.installed())
        assertFalse(root.walk().any { it.isFile })
    }

    @Test
    fun `an update that is cancelled while it downloads keeps the old version`() = runBlocking {
        val old = install("1.0.0")
        serve("code 2.0.0")
        lateinit var update: Job
        val cancelling = LnPluginStore(root, client { chain ->
            update.cancel()
            toServer(chain).newBuilder().request(chain.request()).build()
        })
        update = launch { cancelling.install(REPO, entry("2.0.0"), verify = null) }
        update.join()
        assertEquals(listOf(old), store.installed())
        assertEquals("code 1.0.0", store.code(old))
    }

    @Test
    fun `an update that dies at any write leaves the old plugin or an unchecked one`() = runBlocking {
        val old = install("1.0.0")
        var writes = 0
        for (diesAt in 1..3) {
            writes = 0
            val dying = LnPluginStore(root, httpsClient()) { file, text ->
                if (++writes >= diesAt) throw IOException("died")
                file.writeAtomically(text)
            }
            serve("code 2.0.0")
            assertFailsWith<IOException> { dying.install(REPO, entry("2.0.0"), verify = null) }
            val left = newStore().installed().single()
            assertEquals(old.entry, left.entry)
            assertTrue(left == old && store.code(left) == "code 1.0.0" || left.info == null && left.loadError == null, "$diesAt: $left")
        }
        assertEquals(3, writes)
        assertEquals("2.0.0", install("2.0.0").entry.version)
    }

    @Test
    fun `an update whose code cannot be written keeps the old version`() = runBlocking {
        val old = install("1.0.0")
        val failing = LnPluginStore(root, httpsClient()) { file, text ->
            if (file.name == "index.js") throw IOException("disk full")
            file.writeAtomically(text)
        }
        serve("code 2.0.0")
        assertFailsWith<IOException> { failing.install(REPO, entry("2.0.0"), verify = null) }
        assertEquals(listOf(old), store.installed())
        assertEquals("code 1.0.0", store.code(old))
    }

    @Test
    fun `a check that was cancelled by itself is a failed one`() = runBlocking {
        serve("code")
        assertEquals("stopped", store.install(REPO, entry()) { throw CancellationException("stopped") }.loadError)
    }

    @Test
    fun `without a check the update forgets what is known about the old version`() = runBlocking {
        install("1.0.0")
        serve("code 2")
        val plugin = store.install(REPO, entry("2.0.0"), verify = null)
        assertEquals(InstalledLnPlugin(REPO, entry("2.0.0"), info = null, loadError = null), plugin)
        assertEquals(listOf(plugin), store.installed())
    }

    @Test
    fun `a later check is saved`() = runBlocking {
        serve("code")
        val plugin = store.install(REPO, entry(), verify = null)
        val failed = store.saveCheck(plugin, Result.failure(LnPluginException("broken plugin")))
        assertEquals(plugin.copy(loadError = "broken plugin"), failed)
        assertEquals(listOf(failed), newStore().installed())
        val passed = store.saveCheck(failed, Result.success(info()))
        assertEquals(plugin.copy(info = info()), passed)
        assertEquals(listOf(passed), newStore().installed())
    }

    @Test
    fun `a check of a version that is gone is not saved`() = runBlocking {
        val old = install("1.0.0")
        val new = install("2.0.0")
        assertEquals(new, store.saveCheck(old, Result.failure(LnPluginException("old"))))
        assertEquals(listOf(new), store.installed())
        store.uninstall(new)
        store.saveCheck(new, Result.success(info()))
        assertEquals(emptyList(), store.installed())
    }

    @Test
    fun `the same id from two repos is two plugins`() = runBlocking {
        val one = install(code = "one")
        val two = install(repo = OTHER_REPO, code = "two")
        store.storage(one).set("password", "secret")
        assertEquals(emptyMap(), store.storage(two).all())
        assertEquals(listOf(one, two), store.installed())
        assertEquals(listOf("one", "two"), listOf(store.code(one), store.code(two)))
        store.uninstall(two)
        assertEquals(listOf(one), store.installed())
        assertEquals("secret", store.storage(one).get("password"))
    }

    @Test
    fun `uninstall deletes the code and the storage`() = runBlocking {
        val plugin = install()
        val storage = store.storage(plugin)
        storage.set("key", "1")
        awaitSaved(plugin, "key", "1")
        storage.set("key", "2")
        store.uninstall(plugin)
        // A plugin that still runs must not bring its storage back.
        storage.set("key", "3")
        delay(200)
        assertEquals(emptyList(), store.installed())
        assertTrue(root.walk().none { it.name == "index.js" || it.name.startsWith("storage.json") })
        assertEquals(emptyMap(), store.storage(install()).all())
    }

    @Test
    fun `a plugin that is not installed has no storage`() = runBlocking {
        val plugin = install()
        store.uninstall(plugin)
        val storage = store.storage(plugin)
        storage.set("key", "1")
        storage.remove("other")
        delay(200)
        assertEquals(emptyMap(), storage.all())
        assertFalse(root.walk().any { it.name == "storage.json" })
        assertEquals(emptyMap(), store.storage(install()).all())
    }

    @Test
    fun `storage that is opened during an uninstall does not come back`() = runBlocking {
        val plugin = install()
        var opened: LnStorage? = null
        lateinit var racing: LnPluginStore
        // The record is written last, when the folder is already gone.
        racing = LnPluginStore(root, httpsClient()) { file, text ->
            opened = racing.storage(plugin).also { it.set("key", "1") }
            runBlocking { delay(200) }
            assertFalse(root.walk().any { it.name == "storage.json" })
            file.writeAtomically(text)
        }
        racing.uninstall(plugin)
        opened!!.set("key", "2")
        delay(200)
        assertFalse(root.walk().any { it.name == "storage.json" })
        assertEquals(emptyList(), store.installed())
    }

    @Test
    fun `storage keeps values and removals`() = runBlocking {
        val plugin = install()
        val storage = store.storage(plugin)
        storage.set("a", """{"value":"é"}""")
        storage.set("b", "2")
        storage.remove("b")
        assertEquals(mapOf("a" to """{"value":"é"}"""), storage.all())
        awaitSaved(plugin, "a", """{"value":"é"}""")
        awaitSaved(plugin, "b", null)
    }

    @Test
    fun `two threads can write to one storage`() = runBlocking {
        val plugin = install()
        List(4) { thread ->
            async(Dispatchers.IO) { repeat(250) { store.storage(plugin).set("$thread-$it", "$it") } }
        }.awaitAll()
        val expected = store.storage(plugin).all()
        assertEquals(1000, expected.size)
        withTimeout(10.seconds) { while (newStore().storage(plugin).all() != expected) delay(10) }
    }

    @Test
    fun `many writes to a large storage do not hold up the plugin`() = runBlocking {
        val storage = store.storage(install())
        storage.set("large", "x".repeat(4_000_000))
        val time = measureTime { repeat(10_000) { storage.set("key$it", "$it") } }
        assertTrue(time < 2.seconds, "$time")
    }

    @Test
    fun `a storage has a limit`() = runBlocking {
        val storage = store.storage(install())
        storage.set("a", "x".repeat(4_000_000))
        assertFailsWith<IOException> { storage.set("b", "x".repeat(4_000_000)) }
        storage.set("a", "1")
        storage.set("b", "x".repeat(4_000_000))
        assertEquals(setOf("a", "b"), storage.keys().toSet())
        storage.remove("b")
        storage.set("c", "x".repeat(4_000_000))
    }

    @Test
    fun `an unreadable storage counts as empty`() = runBlocking {
        val plugin = install()
        store.storage(plugin).set("a", "1")
        awaitSaved(plugin, "a", "1")
        root.walk().single { it.name == "storage.json" }.writeText("{ not json")
        val storage = newStore().storage(plugin)
        assertEquals(emptyMap(), storage.all())
        storage.set("b", "2")
        awaitSaved(plugin, "b", "2")
    }

    @Test
    fun `a corrupt index is set aside`() = runBlocking {
        install()
        File(root, "installed.json").writeText("{ not json")
        assertEquals(emptyList(), store.installed())
        assertTrue(root.list().orEmpty().any { it.startsWith("installed.json.corrupt-") })
        val plugin = install()
        assertEquals(listOf(plugin), newStore().installed())
    }

    @Test
    fun `an id cannot leave the folder`() = runBlocking {
        for (bad in listOf("../evil", "a/b", "..", "/abs", "a\\b", ".hidden", "")) {
            assertFailsWith<IllegalArgumentException> { store.install(REPO, entry(id = bad), verify = null) }
        }
        assertEquals(0, server.requestCount)
    }

    @Test
    fun `only https links are downloaded`() = runBlocking {
        assertFailsWith<IllegalArgumentException> {
            store.install(REPO, entry(url = server.url("/foo.js").toString()), verify = null)
        }
        assertEquals(0, server.requestCount)

        // This client reports the http address that the download ended at.
        serve("code")
        val redirected = LnPluginStore(root, client(::toServer))
        assertFailsWith<IOException> { redirected.install(REPO, entry(), verify = null) }
        assertEquals(emptyList(), store.installed())
    }

    @Test
    fun `a failed or too large download installs nothing`() = runBlocking {
        server.enqueue(MockResponse(code = 404))
        assertFailsWith<IOException> { store.install(REPO, entry(), verify = null) }
        serve("x".repeat(5 * 1024 * 1024 + 1))
        assertFailsWith<IOException> { store.install(REPO, entry(), verify = null) }
        assertEquals(emptyList(), store.installed())
        assertFalse(root.walk().any { it.isFile })
    }

    @Test
    fun `parallel installs of one plugin both work`() = runBlocking {
        repeat(2) { serve("same") }
        val plugins = List(2) { async(Dispatchers.IO) { store.install(REPO, entry()) { info() } } }.awaitAll()
        assertEquals(plugins.distinct(), store.installed())
        assertEquals("same", store.code(plugins[0]))
        assertFalse(root.walk().any { it.name.endsWith(".tmp") })
    }
}
