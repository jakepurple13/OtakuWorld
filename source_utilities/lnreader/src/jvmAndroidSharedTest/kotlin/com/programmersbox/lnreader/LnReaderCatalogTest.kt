package com.programmersbox.lnreader

import com.programmersbox.kmpmodels.KmpConfigurableApiService
import com.programmersbox.kmpmodels.KmpItemModel
import com.programmersbox.kmpmodels.KmpRemoteSources
import com.programmersbox.kmpmodels.KmpSourceInformation
import com.programmersbox.kmpmodels.KmpTrustQuestion
import com.programmersbox.kmpmodels.KmpUntrustedApiService
import com.programmersbox.lnreader.repo.LnRepoClient
import com.programmersbox.lnreader.repo.lnPackageName
import com.programmersbox.lnreader.runtime.LnChapter
import com.programmersbox.lnreader.runtime.LnNovel
import com.programmersbox.lnreader.runtime.LnNovelItem
import com.programmersbox.lnreader.runtime.LnPluginException
import com.programmersbox.lnreader.runtime.LnPluginInfo
import com.programmersbox.lnreader.runtime.LnRuntime
import com.programmersbox.lnreader.runtime.LnStorage
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.OkHttpClient
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private const val REPO_A = "https://a.test/plugins.json"
private const val REPO_B = "https://b.test/plugins.json"

/** Plugins run in fakes here, so that every use of their code can be counted. */
class LnReaderCatalogTest {
    private val server = MockWebServer()
    private val root = Files.createTempDirectory("lncatalog").toFile()
    private val cacheRoot = File(root, "cache")
    private val trusted: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private val indexes = ConcurrentHashMap<String, String>()
    private val runtimes = CopyOnWriteArrayList<FakeRuntime>()

    /** What the code of a plugin answers when it is asked about itself, by plugin id. */
    private val infos = ConcurrentHashMap<String, suspend (FakeRuntime) -> LnPluginInfo>()

    /** Runs before the store writes a file. */
    @Volatile
    private var beforeWrite: (file: File, text: String) -> Unit = { _, _ -> }

    @Volatile
    private var reloads = 0

    @Volatile
    private var reloadError: Throwable? = null

    private lateinit var store: LnPluginStore
    private lateinit var catalog: LnReaderCatalog

    @BeforeTest
    fun setUp() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse =
                MockResponse.Builder().body("code of ${request.url.encodedPath}").build()
        }
        server.start()
        restart()
    }

    @AfterTest
    fun tearDown() {
        server.close()
        root.deleteRecursively()
    }

    private inner class FakeRuntime(val plugin: InstalledLnPlugin, val code: String, val storage: LnStorage) : LnRuntime {
        val madeOn: Thread = Thread.currentThread()
        val closed = CompletableDeferred<Unit>()
        val calls = CopyOnWriteArrayList<String>()
        var list: suspend () -> List<LnNovelItem> = { listOf(LnNovelItem("Novel", "novel/1")) }

        override suspend fun info(): LnPluginInfo {
            calls += "info"
            return infos[plugin.entry.id]?.invoke(this) ?: info(plugin.entry.id)
        }

        override suspend fun popularNovels(page: Int, latest: Boolean): List<LnNovelItem> {
            calls += "popularNovels"
            if (closed.isCompleted) throw LnPluginException("closed")
            return list()
        }

        override suspend fun searchNovels(term: String, page: Int): List<LnNovelItem> = error("unused")
        override suspend fun parseNovel(path: String): LnNovel = LnNovel("Novel", path, totalPages = 2)
        override suspend fun parsePage(path: String, page: String): List<LnChapter> = listOf(LnChapter("c$page", "c/$page"))
        override suspend fun parseChapter(path: String): String = error("unused")
        var onClose: suspend () -> Unit = {}
        override suspend fun close() {
            closed.complete(Unit)
            onClose()
        }
    }

    private fun info(id: String, settings: Map<String, JsonElement> = emptyMap(), site: String = "https://$id.test/") = LnPluginInfo(
        id = id, name = id, site = site, version = "1.0.0", settings = settings,
        imageHeaders = emptyMap(), hasLatest = true, hasParsePage = true,
    )

    /** A new catalog on the same files, like after the app was closed. */
    private fun restart(reloadWait: Duration = 1.seconds) {
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            val url = request.url.newBuilder().scheme("http").host(server.hostName).port(server.port).build()
            chain.proceed(request.newBuilder().url(url).build()).newBuilder().request(request).build()
        }.build()
        val http = HttpClient(MockEngine { request ->
            indexes[request.url.toString()]?.let { respond(it) } ?: respond("", HttpStatusCode.NotFound)
        })
        store = LnPluginStore(File(root, "plugins"), client) { file, text ->
            beforeWrite(file, text)
            file.writeAtomically(text)
        }
        lateinit var new: LnReaderCatalog
        new = LnReaderCatalog(
            repoClient = LnRepoClient(http),
            store = store,
            cacheRoot = cacheRoot,
            trustedRepos = { trusted.toSet() },
            addTrustedRepo = { trusted += it },
            reloadSources = {
                reloads++
                reloadError?.let { throw it }
                new.initialize()
            },
            newRuntime = { plugin, code, storage -> FakeRuntime(plugin, code, storage).also { runtimes += it } },
            reloadWait = reloadWait,
        )
        catalog = new
    }

    private fun entry(repo: String, id: String, version: String) =
        """{"id":"$id","name":"Name $id","site":"https://$id.test/","lang":"English","version":"$version","url":"${repo.substringBeforeLast('/')}/$id-$version.js"}"""

    private suspend fun remote(id: String = "foo", version: String = "1.2.3", repo: String = REPO_A): KmpRemoteSources {
        indexes[repo] = "[${entry(repo, id, version)}]"
        return catalog.getRemoteSources(listOf(repo)).single()
    }

    private suspend fun install(id: String = "foo", version: String = "1.2.3", repo: String = REPO_A): KmpSourceInformation {
        assertTrue(catalog.install(remote(id, version, repo)))
        return source(id)
    }

    private fun source(id: String = "foo") = catalog.getSources().single { it.apiService.serviceName.substringAfter(':') == id }

    private fun recorded(id: String = "foo") = store.installed().single { it.entry.id == id }

    private suspend fun waitFor(condition: () -> Boolean) = withTimeout(10.seconds) { while (!condition()) delay(5) }

    private val KmpSourceInformation.reason get() = assertIs<KmpUntrustedApiService>(apiService).reason

    @Test
    fun `code of an untrusted repo does not run`() = runBlocking {
        val source = install()
        val service = assertIs<KmpUntrustedApiService>(source.apiService)
        assertTrue(service.canTrust)
        assertEquals("lnreader-untrusted:foo", service.serviceName)
        catalog.initialize()
        restart()
        catalog.initialize()
        assertIs<KmpUntrustedApiService>(source().apiService)
        assertEquals(emptyList(), runtimes)
        assertEquals(emptySet(), trusted)
    }

    @Test
    fun `trust asks first and names the repo`() = runBlocking {
        fun question(id: String) = assertIs<KmpUntrustedApiService>(source(id).apiService).trustQuestion
        install("foo", repo = "https://raw.githubusercontent.com/Owner/Repo/main/plugins.json")
        install("bar", repo = REPO_B)
        val text = "This allows every plugin from this repo, now and later, to run its code in NovelWorld. " +
            "Only trust repos you know."
        assertEquals(KmpTrustQuestion("Trust owner/repo?", text), question("foo"))
        assertEquals(KmpTrustQuestion("Trust $REPO_B?", text), question("bar"))
        assertFalse(assertIs<KmpUntrustedApiService>(source("foo").apiService).isChecking)
    }

    @Test
    fun `only a running check says that it is one`() = runBlocking {
        val gate = CompletableDeferred<Unit>()
        infos["foo"] = { gate.await(); throw LnPluginException("broken") }
        install()
        trusted += REPO_A
        catalog.initialize()
        val checking = assertIs<KmpUntrustedApiService>(source().apiService)
        assertEquals("Checking the plugin", checking.reason)
        assertTrue(checking.isChecking)
        assertEquals(null, checking.trustQuestion)
        gate.complete(Unit)
        waitFor { source().reason != "Checking the plugin" }
        assertFalse(assertIs<KmpUntrustedApiService>(source().apiService).isChecking)
    }

    @Test
    fun `a trusted plugin is checked and becomes a source`() = runBlocking {
        val source = install()
        assertIs<KmpUntrustedApiService>(source.apiService).trust()
        catalog.initialize()
        assertEquals(setOf(REPO_A), trusted)
        val ready = source()
        assertEquals("lnreader:foo", ready.apiService.serviceName)
        assertEquals("1.2.3", ready.version)
        assertEquals(lnPackageName(REPO_A, "foo"), ready.packageName)
        assertEquals(source.packageName, ready.packageName)
        assertEquals(catalog, ready.catalog)
        assertEquals("code of /foo-1.2.3.js", runtimes.single().code)
        assertTrue(runtimes.single().closed.isCompleted)
    }

    @Test
    fun `trust covers one repo`() = runBlocking {
        install("foo")
        install("bar", repo = REPO_B)
        assertIs<KmpUntrustedApiService>(source("foo").apiService).trust()
        assertEquals("lnreader:foo", source("foo").apiService.serviceName)
        assertEquals("lnreader-untrusted:bar", source("bar").apiService.serviceName)
        assertEquals(listOf("foo"), runtimes.map { it.plugin.entry.id })
    }

    @Test
    fun `a plugin from a trusted repo is checked when it is installed`() = runBlocking {
        trusted += REPO_A
        assertEquals("lnreader:foo", install().apiService.serviceName)
        assertEquals(listOf("info"), runtimes.single().calls)
    }

    @Test
    fun `a failed check gives a placeholder and the others still load`() = runBlocking {
        trusted += REPO_A
        infos["foo"] = { throw LnPluginException("no exports") }
        val broken = install("foo")
        install("bar")
        assertEquals("Failed to load: no exports", broken.reason)
        assertFalse(assertIs<KmpUntrustedApiService>(broken.apiService).canTrust)
        assertEquals("lnreader:bar", source("bar").apiService.serviceName)
        restart()
        catalog.initialize()
        assertEquals("Failed to load: no exports", source("foo").reason)
        assertEquals("lnreader:bar", source("bar").apiService.serviceName)
        assertEquals(2, runtimes.size)
    }

    @Test
    fun `a check that fails after trust gives a placeholder`() = runBlocking {
        infos["foo"] = { throw LnPluginException("no exports") }
        assertIs<KmpUntrustedApiService>(install().apiService).trust()
        catalog.initialize()
        assertEquals("Failed to load: no exports", source().reason)
        assertTrue(runtimes.single().closed.isCompleted)
    }

    @Test
    fun `a check that is cut off is a failed check`() = runBlocking {
        infos["foo"] = { throw CancellationException("cut off") }
        assertIs<KmpUntrustedApiService>(install().apiService).trust()
        assertTrue(source().reason.startsWith("Failed to load: "), source().reason)
        assertNotNull(recorded().loadError)
        assertNull(recorded().info)
    }

    @Test
    fun `checked plugins do not run when the app starts`() = runBlocking {
        trusted += REPO_A
        install("foo")
        install("bar")
        runtimes.clear()
        restart()
        catalog.initialize()
        assertEquals(setOf("lnreader:foo", "lnreader:bar"), catalog.getSources().map { it.apiService.serviceName }.toSet())
        assertEquals(emptyList(), runtimes)
    }

    @Test
    fun `a start does not wait for plugins that still need a check`() = runBlocking {
        install("foo")
        install("bar")
        trusted += REPO_A
        restart()
        val stuck = CompletableDeferred<LnPluginInfo>()
        infos["foo"] = { stuck.await() }
        withTimeout(5.seconds) { catalog.initialize() }
        assertFalse(assertIs<KmpUntrustedApiService>(source("foo").apiService).canTrust)
        // The other plugin does not wait for the stuck one.
        waitFor { source("bar").apiService.serviceName == "lnreader:bar" }
        stuck.complete(info("foo"))
        waitFor { source("foo").apiService.serviceName == "lnreader:foo" && reloads == 2 }
        assertEquals(2, runtimes.size)
    }

    @Test
    fun `an interrupted check runs once more at the next start`() = runBlocking {
        install()
        trusted += REPO_A
        restart()
        infos["foo"] = { awaitCancellation() }
        catalog.initialize()
        waitFor { runtimes.size == 1 }
        restart()
        infos -= "foo"
        catalog.initialize()
        waitFor { source().apiService.serviceName == "lnreader:foo" }
        assertEquals(2, runtimes.size)
    }

    @Test
    fun `a plugin that takes the app down twice is not checked again`() = runBlocking {
        install()
        trusted += REPO_A
        infos["foo"] = { awaitCancellation() }
        repeat(2) { start ->
            restart()
            catalog.initialize()
            waitFor { runtimes.size == start + 1 }
        }
        restart()
        catalog.initialize()
        assertTrue(source().reason.startsWith("Failed to load: "), source().reason)
        assertTrue("Uninstall it and install it again" in source().reason, source().reason)
        delay(100)
        assertEquals(2, runtimes.size)
    }

    @Test
    fun `checks that end together cause one reload`() = runBlocking {
        val ids = (1..20).map { "p$it" }
        ids.forEach { install(it) }
        trusted += REPO_A
        // Longer than the checks take on a slow machine.
        restart(reloadWait = 1.minutes)
        val allStarted = CompletableDeferred<Unit>()
        ids.forEach { id -> infos[id] = { allStarted.await(); info(id) } }
        catalog.initialize()
        allStarted.complete(Unit)
        waitFor { catalog.getSources().all { it.apiService is LnReaderApiService } }
        delay(200)
        assertEquals(1, reloads)
    }

    @Test
    fun `a queued check reads the trust again`() = runBlocking {
        val ids = (1..5).map { "p$it" }
        ids.forEach { install(it) }
        trusted += REPO_A
        restart()
        val stuck = CompletableDeferred<Unit>()
        ids.forEach { id -> infos[id] = { stuck.await(); info(id) } }
        catalog.initialize()
        waitFor { runtimes.size == 4 }
        trusted.clear()
        stuck.complete(Unit)
        waitFor { ids.all { source(it).reason.startsWith("Untrusted repo: ") } }
        assertEquals(4, runtimes.size)
    }

    @Test
    fun `the check of the plugin that the user trusts does not queue`() = runBlocking {
        val ids = (1..4).map { "p$it" }
        ids.forEach { install(it) }
        install("foo", repo = REPO_B)
        trusted += REPO_A
        restart()
        ids.forEach { infos[it] = { awaitCancellation() } }
        catalog.initialize()
        waitFor { runtimes.size == 4 }
        withTimeout(5.seconds) { assertIs<KmpUntrustedApiService>(source("foo").apiService).trust() }
        assertEquals("lnreader:foo", source("foo").apiService.serviceName)
    }

    @Test
    fun `a queued check goes first when the user trusts the plugin`() = runBlocking {
        val ids = (1..5).map { "p$it" }
        ids.forEach { install(it) }
        restart()
        ids.forEach { infos[it] = { awaitCancellation() } }
        // What the app still shows until it reloads.
        catalog.initialize()
        val shown = ids.associateWith { source(it) }
        trusted += REPO_A
        catalog.initialize()
        waitFor { runtimes.size == 4 }
        val queued = (ids - runtimes.map { it.plugin.entry.id }.toSet()).single()
        infos -= queued
        withTimeout(5.seconds) { assertIs<KmpUntrustedApiService>(shown.getValue(queued).apiService).trust() }
        assertEquals("lnreader:$queued", source(queued).apiService.serviceName)
        assertEquals(5, runtimes.size)
    }

    @Test
    fun `a failed uninstall does not count as an interrupted check`() = runBlocking {
        install()
        trusted += REPO_A
        infos["foo"] = { awaitCancellation() }
        catalog.initialize()
        waitFor { runtimes.size == 1 }
        assertEquals(1, recorded().openChecks)
        beforeWrite = { _, text ->
            if (text == "[]") {
                // Keeps the sources from starting the check again.
                trusted.clear()
                throw IOException("No space left")
            }
        }
        assertFailsWith<IOException> { catalog.uninstall(source()) }
        assertEquals(0, recorded().openChecks)
    }

    @Test
    fun `a check that cannot be saved shows a failure`() = runBlocking {
        install()
        trusted += REPO_A
        restart()
        infos["foo"] = {
            beforeWrite = { _, _ -> throw IOException("No space left") }
            info("foo")
        }
        catalog.initialize()
        waitFor { source().reason == "Failed to load: No space left" }
        delay(200)
        assertEquals(1, runtimes.size)

        // Code whose start cannot be recorded does not run.
        restart()
        catalog.initialize()
        waitFor { source().reason == "Failed to load: No space left" }
        assertEquals(1, runtimes.size)
    }

    @Test
    fun `the same id from another repo is refused`() = runBlocking {
        install("foo")
        val error = assertFailsWith<IllegalStateException> { catalog.install(remote("foo", "9.0.0", REPO_B)) }
        assertEquals("Uninstall Name foo from $REPO_A first", error.message)
        assertEquals(REPO_A, recorded().repoKey)
        // Two installs at once cannot get past this either.
        assertTrue(catalog.uninstall(source()))
        val a = remote("foo", "1.0.0", REPO_A)
        indexes[REPO_B] = "[${entry(REPO_B, "foo", "1.0.0")}]"
        val both = catalog.getRemoteSources(listOf(REPO_A, REPO_B))
        assertEquals(a.packageName, both.first().packageName)
        val results = both.map { async(Dispatchers.Default) { runCatching { catalog.install(it) } } }.map { it.await() }
        assertEquals(1, results.count { it.isSuccess })
        assertEquals(1, store.installed().size)
    }

    @Test
    fun `other links are not installed`() = runBlocking {
        val other = KmpRemoteSources("App", "com.app", "1", "", "https://a.test/app.apk", emptyList())
        assertFalse(catalog.install(other))
        // One of ours that is no longer known must not go to the APK installer.
        assertFailsWith<IllegalStateException> { catalog.install(other.copy(packageName = lnPackageName(REPO_A, "foo"))) }
        assertEquals(emptyList(), store.installed())
    }

    @Test
    fun `the runtime is made on the first call and used again`() = runBlocking {
        trusted += REPO_A
        val service = install().apiService
        runtimes.clear()
        val caller = Thread.currentThread()
        service.recent(1)
        catalog.initialize()
        source().apiService.recent(1)
        assertEquals(listOf("popularNovels", "popularNovels"), runtimes.single().calls)
        assertTrue(runtimes.single().madeOn !== caller)
    }

    @Test
    fun `an update closes the old runtime`() = runBlocking {
        trusted += REPO_A
        val old = install(version = "1.0.0").apiService
        old.recent(1)
        val runtime = runtimes.last()
        assertEquals("2.0.0", install(version = "2.0.0").version)
        assertTrue(runtime.closed.isCompleted)
        source().apiService.recent(1)
        assertEquals("code of /foo-2.0.0.js", runtimes.last().code)
    }

    @Test
    fun `an open screen gets the new version after an update`() = runBlocking {
        trusted += REPO_A
        val screen = install(version = "1.0.0").apiService
        screen.recent(1)
        infos["foo"] = { info("foo", site = "https://new.test/").copy(imageHeaders = mapOf("Referer" to "https://new.test/")) }
        install(version = "2.0.0")
        val novel = screen.recent(1).single()
        assertEquals("code of /foo-2.0.0.js", runtimes.last().code)
        assertEquals("https://new.test/", screen.baseUrl)
        assertEquals("https://new.test/novel/1#lnr=novel%2F1", novel.url)
        assertEquals("https://new.test/", novel.extras["Referer"])
        // Both use the same runtime.
        val count = runtimes.size
        source().apiService.recent(1)
        assertEquals(count, runtimes.size)
    }

    @Test
    fun `a call during an update waits for the new version`() = runBlocking {
        trusted += REPO_A
        val screen = install(version = "1.0.0").apiService
        screen.recent(1)
        val closing = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        runtimes.last().onClose = { closing.complete(Unit); release.await() }
        val update = remote(version = "2.0.0")
        val job = launch(Dispatchers.Default) { catalog.install(update) }
        closing.await()
        val call = async(Dispatchers.Default, CoroutineStart.UNDISPATCHED) { screen.recent(1) }
        release.complete(Unit)
        assertEquals(1, call.await().size)
        assertEquals("code of /foo-2.0.0.js", runtimes.last().code)
        job.join()
    }

    @Test
    fun `an open screen does not run a plugin that is not trusted any more`() = runBlocking {
        trusted += REPO_A
        val screen = install().apiService
        runtimes.clear()
        trusted.clear()
        // Before and after the sources were made again
        repeat(2) {
            val error = assertFailsWith<LnPluginException> { screen.recent(1) }
            assertEquals("Name foo does not run, because its repo is not trusted: $REPO_A", error.message)
            catalog.initialize()
        }
        assertEquals(emptyList(), runtimes)
        trusted += REPO_A
        catalog.initialize()
        assertEquals(1, screen.recent(1).size)
    }

    @Test
    fun `an update that fails its check keeps the old runtime`() = runBlocking {
        trusted += REPO_A
        val old = install(version = "1.0.0").apiService
        old.recent(1)
        val runtime = runtimes.last()
        infos["foo"] = { throw LnPluginException("broken") }
        assertFailsWith<LnPluginException> { catalog.install(remote(version = "2.0.0")) }
        assertFalse(runtime.closed.isCompleted)
        assertEquals("1.0.0", source().version)
        old.recent(1)
        assertEquals(2, runtime.calls.size)
    }

    @Test
    fun `an install that is cancelled leaves the sources as they are stored`() = runBlocking {
        trusted += REPO_A
        install(version = "1.0.0").apiService.recent(1)
        val checking = CompletableDeferred<Unit>()
        infos["foo"] = { checking.complete(Unit); awaitCancellation() }
        val update = remote(version = "2.0.0")
        val job = launch(Dispatchers.Default) { catalog.install(update) }
        checking.await()
        job.cancelAndJoin()
        assertEquals("1.0.0", source().version)
        assertEquals("1.0.0", recorded().entry.version)
        assertTrue(runtimes.last().closed.isCompleted)
        assertEquals(1, source().apiService.recent(1).size)
    }

    @Test
    fun `an install that is cancelled after it was recorded counts`() = runBlocking {
        trusted += REPO_A
        install(version = "1.0.0").apiService.recent(1)
        val old = runtimes.last()
        val update = remote(version = "2.0.0")
        lateinit var job: Job
        beforeWrite = { file, text -> if (file.name == "installed.json" && "2.0.0" in text) job.cancel() }
        job = launch(Dispatchers.Default, start = CoroutineStart.LAZY) { catalog.install(update) }
        job.join()
        assertTrue(job.isCancelled)
        assertEquals("2.0.0", recorded().entry.version)
        assertEquals("2.0.0", source().version)
        assertTrue(old.closed.isCompleted)
        // The caller is gone, so the catalog tells the app itself.
        waitFor { reloads == 1 }
        source().apiService.recent(1)
        assertEquals("code of /foo-2.0.0.js", runtimes.last().code)
    }

    @Test
    fun `uninstalling removes the plugin and everything it saved`() = runBlocking {
        trusted += REPO_A
        val source = install()
        val service = source.apiService
        service.itemInfo(KmpItemModel("Novel", "", "https://foo.test/novel/1#lnr=novel%2F1", "", service))
        val runtime = runtimes.last()
        runtime.storage.set("token", "\"x\"")
        assertTrue(cacheRoot.walk().any { it.isFile })
        assertTrue(catalog.uninstall(source))
        assertEquals(emptyList(), catalog.getSources())
        assertEquals(emptyList(), store.installed())
        assertFalse(cacheRoot.walk().any { it.isFile })
        assertTrue(runtime.closed.isCompleted)
        val count = runtimes.size
        val error = assertFailsWith<LnPluginException> { service.recent(1) }
        assertEquals("Name foo is not installed any more", error.message)
        assertEquals(count, runtimes.size)
        assertFalse(catalog.uninstall(source))
        install()
        source().apiService.recent(1)
        assertEquals(emptyList(), runtimes.last().storage.keys())
    }

    @Test
    fun `uninstalling stops a running check`() = runBlocking {
        val source = install()
        infos["foo"] = { awaitCancellation() }
        val trust = launch(start = CoroutineStart.UNDISPATCHED) { assertIs<KmpUntrustedApiService>(source.apiService).trust() }
        waitFor { runtimes.isNotEmpty() && runtimes.last().calls.isNotEmpty() }
        assertTrue(catalog.uninstall(source()))
        trust.join()
        assertTrue(runtimes.single().closed.isCompleted)
        assertEquals(emptyList(), catalog.getSources())
        assertEquals(emptyList(), store.installed())
    }

    @Test
    fun `a package name alone picks a plugin only when it is the only one`() = runBlocking {
        val source = install()
        val byName = source.copy(apiService = object : com.programmersbox.kmpmodels.KmpApiService {
            override val baseUrl = ""
        })
        assertFalse(catalog.uninstall(byName.copy(packageName = "other")))
        // The full identity wins over a package name that points elsewhere.
        install("bar")
        assertTrue(catalog.uninstall(source.copy(packageName = lnPackageName(REPO_A, "bar"))))
        assertEquals(listOf("bar"), store.installed().map { it.entry.id })
        assertFalse(catalog.uninstall(byName))
        assertTrue(catalog.uninstall(byName.copy(packageName = lnPackageName(REPO_A, "bar"))))
    }

    private val settings = mapOf(
        "url" to JsonObject(mapOf("label" to JsonPrimitive("Url"), "value" to JsonPrimitive("https://default.test"))),
        "hide" to JsonObject(mapOf("type" to JsonPrimitive("Switch"), "value" to JsonPrimitive(true))),
        "tags" to JsonObject(mapOf("type" to JsonPrimitive("CheckboxGroup"), "value" to JsonArray(listOf(JsonPrimitive("a"))))),
    )

    private suspend fun installWithSettings() = install().let {
        infos["foo"] = { info("foo", settings) }
        assertIs<KmpUntrustedApiService>(it.apiService).trust()
        source()
    }

    private fun values(name: String = "lnreader:foo") = catalog.settings(name)?.map {
        when (it) {
            is LnPluginSetting.Text -> it.value
            is LnPluginSetting.Switch -> it.value
            is LnPluginSetting.Select -> it.value
            is LnPluginSetting.CheckboxGroup -> it.value
        }
    }

    @Test
    fun `only plugins with settings can be configured`() = runBlocking {
        val untrusted = install("bar", repo = REPO_B)
        assertNull(catalog.settings(untrusted.apiService.serviceName))
        assertIs<KmpUntrustedApiService>(untrusted.apiService).trust()
        assertFalse(source("bar").apiService is KmpConfigurableApiService)
        assertEquals(emptyList(), catalog.settings("lnreader:bar"))
        assertIs<KmpConfigurableApiService>(installWithSettings().apiService)
        assertNull(catalog.settings("other"))
    }

    @Test
    fun `a saved setting is what the plugin reads on its next call`() = runBlocking {
        val service = installWithSettings().apiService
        assertEquals(listOf<Any>("https://default.test", true, listOf("a")), values())
        service.recent(1)
        val before = runtimes.last()

        catalog.save("lnreader:foo", "url", JsonPrimitive("https://mine.test"))
        catalog.save("lnreader:foo", "hide", JsonPrimitive(false))
        catalog.save("lnreader:foo", "tags", JsonArray(emptyList()))

        assertEquals(listOf<Any>("https://mine.test", false, emptyList<String>()), values())
        assertTrue(before.closed.isCompleted)
        service.recent(1)
        val stored = Json.parseToJsonElement(assertNotNull(runtimes.last().storage.get("url"))).jsonObject
        assertEquals(setOf("created", "value"), stored.keys)
        assertEquals(JsonPrimitive("https://mine.test"), stored["value"])
        assertFailsWith<IllegalArgumentException> { catalog.save("lnreader:foo", "other", JsonPrimitive("x")) }
        assertFailsWith<IllegalArgumentException> { catalog.save("lnreader:none", "url", JsonPrimitive("x")) }
        assertNull(runtimes.last().storage.get("other"))
    }

    @Test
    fun `a setting that cannot be written keeps its old value`() = runBlocking {
        installWithSettings()
        catalog.save("lnreader:foo", "url", JsonPrimitive("https://old.test"))
        val file = File(root, "plugins").walk().single { it.name == "storage.json" }
        val before = file.readText()
        // Takes the place of the file that is written first
        val blocker = File("$file.tmp").apply { mkdirs() }
        File(blocker, "x").createNewFile()
        assertFailsWith<IOException> { catalog.save("lnreader:foo", "url", JsonPrimitive("https://mine.test")) }
        assertFailsWith<IOException> { catalog.save("lnreader:foo", "hide", JsonPrimitive(false)) }
        assertEquals(listOf<Any>("https://old.test", true, listOf("a")), values())
        assertEquals(before, file.readText())
        blocker.deleteRecursively()
        catalog.save("lnreader:foo", "url", JsonPrimitive("https://mine.test"))
        assertTrue("https://mine.test" in file.readText())
    }

    @Test
    fun `values that do not fit a setting give its default`() = runBlocking {
        installWithSettings()
        val storage = store.storage(recorded())
        storage.set("url", """{"value":{"a":1}}""")
        storage.set("hide", "not json")
        storage.set("tags", """{"value":["b"],"expires":1}""")
        assertEquals(listOf<Any>("https://default.test", true, listOf("a")), values())
    }

    @Test
    fun `a plugin that reads its site from a setting gets the new site`() = runBlocking {
        installWithSettings()
        infos["foo"] = { runtime ->
            val url = runtime.storage.get("url")?.let { Json.parseToJsonElement(it).jsonObject["value"] as JsonPrimitive }
            info("foo", settings, site = url?.content ?: "https://default.test")
        }
        catalog.save("lnreader:foo", "url", JsonPrimitive("https://mine.test"))
        waitFor { source().apiService.baseUrl == "https://mine.test" }
        // One that breaks on a value keeps working with what is known about it.
        val asked = CompletableDeferred<Unit>()
        infos["foo"] = { asked.complete(Unit); throw LnPluginException("bad url") }
        catalog.save("lnreader:foo", "url", JsonPrimitive("nonsense"))
        asked.await()
        assertEquals("https://mine.test", source().apiService.baseUrl)
        assertEquals(listOf<Any>("nonsense", true, listOf("a")), values())
    }

    @Test
    fun `saving does not wait for the plugin or the sources`() = runBlocking {
        installWithSettings()
        reloadError = LinkageError("no sources")
        infos["foo"] = { awaitCancellation() }
        withTimeout(5.seconds) { catalog.save("lnreader:foo", "url", JsonPrimitive("https://mine.test")) }
        assertEquals("https://mine.test", values()?.first())
        val before = reloads
        infos["foo"] = { info("foo", settings, site = "https://mine.test") }
        catalog.save("lnreader:foo", "hide", JsonPrimitive(false))
        waitFor { reloads > before }
        // A reload that fails does not stop the later ones.
        reloadError = null
        infos["foo"] = { info("foo", settings, site = "https://other.test") }
        catalog.save("lnreader:foo", "hide", JsonPrimitive(true))
        waitFor { source().apiService.baseUrl == "https://other.test" }
    }

    @Test
    fun `saves in a row refresh the plugin once`() = runBlocking {
        installWithSettings()
        delay(200)
        runtimes.clear()
        val before = reloads
        infos["foo"] = { runtime -> info("foo", settings, site = "https://${runtime.storage.keys().size}.test") }
        catalog.save("lnreader:foo", "url", JsonPrimitive("https://mine.test"))
        catalog.save("lnreader:foo", "hide", JsonPrimitive(false))
        catalog.save("lnreader:foo", "tags", JsonArray(emptyList()))
        waitFor { source().apiService.baseUrl == "https://3.test" }
        delay(200)
        assertEquals(1, runtimes.sumOf { it.calls.size })
        assertEquals(before + 1, reloads)
    }

    @Test
    fun `a screen that closes while a setting is saved does not stop the refresh`() = runBlocking {
        installWithSettings().apiService.recent(1)
        val closing = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        runtimes.last().onClose = { closing.complete(Unit); release.await() }
        infos["foo"] = { info("foo", settings, site = "https://mine.test") }
        val screen = launch(Dispatchers.Default) { catalog.save("lnreader:foo", "url", JsonPrimitive("https://mine.test")) }
        closing.await()
        screen.cancelAndJoin()
        release.complete(Unit)
        waitFor { source().apiService.baseUrl == "https://mine.test" }
    }

    @Test
    fun `a save during the refresh of another does not lose its reload`() = runBlocking {
        installWithSettings()
        val writing = CompletableDeferred<Unit>()
        val saved = CountDownLatch(1)
        beforeWrite = { file, text ->
            if (file.name == "installed.json" && "https://mine.test" in text) {
                writing.complete(Unit)
                saved.await(10, TimeUnit.SECONDS)
            }
        }
        infos["foo"] = { info("foo", settings, site = "https://mine.test") }
        catalog.save("lnreader:foo", "url", JsonPrimitive("https://mine.test"))
        writing.await()
        catalog.save("lnreader:foo", "hide", JsonPrimitive(false))
        saved.countDown()
        waitFor { source().apiService.baseUrl == "https://mine.test" }
    }
}
