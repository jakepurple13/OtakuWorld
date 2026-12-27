package com.programmersbox.kmpuiviews.domain.aimodel

import com.programmersbox.kmpuiviews.domain.aitext.modelimport.ModelImporter
import com.programmersbox.kmpuiviews.testing.createTestDataStoreHandling
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.utils.io.ByteChannel
import io.ktor.utils.io.writeFully
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.Collections
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration

class ModelDownloaderTest {
    private val root = createTempDirectory("downloads").toFile()
    private val modelsDir = File(root, "models")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val dataStore = createTestDataStoreHandling()
    private val notices = AiNotices(dataStore)

    private val data = ByteArray(100) { it.toByte() }
    private val spec = ModelCatalog.qwen3.of(data)
    private val light = ModelCatalog.qwen3Light.of(ByteArray(50) { (it * 3).toByte() })

    private val part = File(modelsDir, ".download/${spec.fileName}.part")
    private val target = File(modelsDir, "catalog/${spec.fileName}")

    private val requests: MutableList<HttpRequestData> = Collections.synchronizedList(mutableListOf())
    private val states: MutableList<DownloadState> = Collections.synchronizedList(mutableListOf())

    /** Modes the runtime was asked to load, in order. */
    private val loads: MutableList<RunMode> = Collections.synchronizedList(mutableListOf())
    private var reply: (fast: Boolean) -> Flow<String> = { flowOf("ok") }
    private var server: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData = { whole() }
    private var space = Long.MAX_VALUE
    private var beforeCheck: suspend () -> Unit = {}
    private var lastPid = 0

    private val runtime = object : LlmRuntime {
        override suspend fun open(file: File, fast: Boolean): LlmSession {
            loads += if (fast) RunMode.Fast else RunMode.Slow
            return object : LlmSession {
                override fun generate(system: String, user: String) = reply(fast)
                override suspend fun close() = Unit
            }
        }
    }

    @AfterTest
    fun tearDown() {
        scope.cancel()
        root.deleteRecursively()
    }

    private fun test(block: suspend CoroutineScope.() -> Unit) = runBlocking { withTimeout(20_000, block) }

    private fun ModelSpec.of(bytes: ByteArray) = copy(
        sizeBytes = bytes.size.toLong(),
        sha256 = MessageDigest.getInstance("SHA-256").digest(bytes).toHexString(),
    )

    /** What one process on the phone has. */
    private inner class App(exit: ExitKind = ExitKind.Crash) {
        val health = ModelHealthStore(File(root, "health"), { _, _ -> exit }, versionCode = 1, pid = ++lastPid, now = { 0 })
        val models = LocalModels(
            modelsDir = modelsDir,
            cacheDir = File(root, "cache"),
            dataStore = dataStore,
            health = health,
            notices = notices,
            runner = LocalModelRunner(runtime, scope, idle = Duration.INFINITE),
            oldFiles = ModelFileMigration(modelsDir, File(root, "cache"), dataStore, notices, runsLocalModels = true),
            moveSettings = {},
            nanoReady = { false },
            runsLocalModels = true,
        )
        val downloader = ModelDownloader(
            http = HttpClient(MockEngine { requests += it; server(it) }),
            modelsDir = modelsDir,
            models = models,
            health = health,
            usableSpace = { space },
            beforeCheck = { beforeCheck() },
        )

        suspend fun install(spec: ModelSpec = this@ModelDownloaderTest.spec) = downloader.install(spec) { states += it }
        suspend fun readyIds() = models.ready().map { it.id }
    }

    private fun MockRequestHandleScope.whole(bytes: ByteArray = data) = respond(bytes)

    /** The rest from [start], as a server that knows ranges sends it. */
    private fun MockRequestHandleScope.rest(start: Int) = respond(
        data.copyOfRange(start, data.size),
        HttpStatusCode.PartialContent,
        headersOf(HttpHeaders.ContentRange, "bytes $start-${data.size - 1}/${data.size}"),
    )

    private fun putPart(bytes: ByteArray) {
        part.parentFile.mkdirs()
        part.writeBytes(bytes)
    }

    private fun putTarget(bytes: ByteArray = data) {
        target.parentFile.mkdirs()
        target.writeBytes(bytes)
    }

    private fun ranges() = requests.map { it.headers[HttpHeaders.Range] }

    private suspend fun picked() = dataStore.aiModel.get()

    // Downloading

    @Test
    fun `downloads, checks and becomes ready`() = test {
        val app = App()
        assertTrue(app.install())
        assertContentEquals(data, target.readBytes())
        assertFalse(part.exists())
        assertEquals(listOf(DownloadState.Running(0, 100), DownloadState.Running(100, 100), DownloadState.Checking), states)
        assertEquals(listOf(InstalledModel(AiModelId.Qwen3, target, RunMode.Fast)), app.models.ready())
        assertEquals(listOf(spec.url), requests.map { it.url.toString() })
    }

    @Test
    fun `loads nothing until it may`() = test {
        val gate = CompletableDeferred<Unit>()
        val isWaiting = CompletableDeferred<Unit>()
        beforeCheck = {
            isWaiting.complete(Unit)
            gate.await()
        }
        val installed = async { App().install() }
        isWaiting.await()
        assertTrue(target.exists())
        assertEquals(emptyList<RunMode>(), loads)
        gate.complete(Unit)
        assertTrue(installed.await())
        assertEquals(listOf(RunMode.Fast), loads)
    }

    @Test
    fun `resumes from the partial file`() = test {
        putPart(data.copyOf(40))
        server = { rest(40) }
        assertTrue(App().install())
        assertEquals(listOf<String?>("bytes=40-"), ranges())
        assertContentEquals(data, target.readBytes())
        assertEquals(DownloadState.Running(40, 100), states.first())
    }

    @Test
    fun `server that ignores the range starts over`() = test {
        putPart(ByteArray(40) { 9 })
        server = { respond(data, headers = headersOf(HttpHeaders.ContentLength, "100")) }
        assertTrue(App().install())
        assertEquals(1, requests.size)
        assertContentEquals(data, target.readBytes())
    }

    @Test
    fun `other range than asked for starts over`() = test {
        putPart(data.copyOf(40))
        server = { if (it.headers[HttpHeaders.Range] != null) rest(30) else whole() }
        assertTrue(App().install())
        assertEquals(listOf("bytes=40-", null), ranges())
        assertContentEquals(data, target.readBytes())
    }

    @Test
    fun `partial file longer than the model starts over`() = test {
        putPart(ByteArray(120))
        assertTrue(App().install())
        assertEquals(listOf<String?>(null), ranges())
        assertContentEquals(data, target.readBytes())
    }

    @Test
    fun `range the server calls impossible starts over`() = test {
        putPart(data.copyOf(40))
        server = { if (it.headers[HttpHeaders.Range] != null) respond("", HttpStatusCode.RequestedRangeNotSatisfiable) else whole() }
        assertTrue(App().install())
        assertEquals(listOf("bytes=40-", null), ranges())
        assertContentEquals(data, target.readBytes())
    }

    @Test
    fun `redirect keeps the range`() = test {
        putPart(data.copyOf(40))
        server = {
            if (it.url.host == "huggingface.co") respond("", HttpStatusCode.Found, headersOf(HttpHeaders.Location, "https://cdn.example/file"))
            else rest(40)
        }
        assertTrue(App().install())
        assertEquals(listOf("huggingface.co", "cdn.example"), requests.map { it.url.host })
        assertEquals(listOf<String?>("bytes=40-", "bytes=40-"), ranges())
    }

    @Test
    fun `wrong hash is BadFile and deletes the file`() = test {
        server = { whole(ByteArray(100)) }
        val app = App()
        assertFalse(app.install())
        assertEquals(DownloadState.Failed(DownloadError.BadFile), states.last())
        assertFalse(part.exists())
        assertFalse(target.exists())
        assertEquals(emptyList(), loads)
    }

    @Test
    fun `response of another length is Network and keeps the partial file`() = test {
        putPart(data.copyOf(40))
        for (length in listOf(60, 120)) {
            server = { respond(ByteArray(length), headers = headersOf(HttpHeaders.ContentLength, "$length")) }
            assertFalse(App().install())
            assertEquals(DownloadState.Failed(DownloadError.Network), states.last())
            assertContentEquals(data.copyOf(40), part.readBytes())
        }

        server = { rest(40) }
        assertTrue(App().install())
        assertContentEquals(data, target.readBytes())
    }

    @Test
    fun `whole response without a length keeps the partial file`() = test {
        putPart(data.copyOf(40))
        server = { respond("<html>Log in to the Wi-Fi</html>") }
        assertFalse(App().install())
        assertEquals(DownloadState.Failed(DownloadError.Network), states.last())
        assertContentEquals(data.copyOf(40), part.readBytes())
    }

    @Test
    fun `body longer than the model is Network, and the hash decides later`() = test {
        val body = ByteChannel()
        // No length in the headers
        server = { respond(body) }
        val sending = launch(Dispatchers.IO) {
            body.writeFully(data)
            body.flush()
            while (part.length() < data.size) delay(5)
            body.writeFully(ByteArray(20))
            body.flushAndClose()
        }
        assertFalse(App().install())
        sending.join()
        assertEquals(DownloadState.Failed(DownloadError.Network), states.last())

        assertTrue(App().install())
        assertEquals(1, requests.size)
    }

    @Test
    fun `not enough space is NoSpace before any request`() = test {
        putPart(data.copyOf(40))
        // Starts in fast mode, so that weight cache has to fit, too
        space = 60 + 865_000_000 + ModelImporter.HEADROOM_BYTES - 1
        assertFalse(App().install())
        assertEquals(listOf<DownloadState>(DownloadState.Failed(DownloadError.NoSpace)), states)
        assertEquals(0, requests.size)

        space++
        server = { rest(40) }
        assertTrue(App().install())
    }

    @Test
    fun `file that can't be written is NoSpace, not Network`() = test {
        modelsDir.mkdirs()
        // A file where the folder should be
        File(modelsDir, ".download").writeText("x")
        assertFalse(App().install())
        assertEquals(DownloadState.Failed(DownloadError.NoSpace), states.last())
    }

    @Test
    fun `lost connection keeps the partial file`() = test {
        server = { whole(data.copyOf(40)) }
        val app = App()
        assertFalse(app.install())
        assertEquals(DownloadState.Failed(DownloadError.Network), states.last())
        assertEquals(40, app.downloader.partialBytes(spec))

        server = { throw IOException("offline") }
        assertFalse(app.install())
        assertEquals(DownloadState.Failed(DownloadError.Network), states.last())

        server = { rest(40) }
        assertTrue(app.install())
        assertContentEquals(data, target.readBytes())
    }

    @Test
    fun `server error is Network`() = test {
        server = { respond("busy", HttpStatusCode.ServiceUnavailable) }
        assertFalse(App().install())
        assertEquals(DownloadState.Failed(DownloadError.Network), states.last())
        assertFalse(part.exists())
    }

    @Test
    fun `refused download is Unavailable and keeps the partial file`() = test {
        putPart(data.copyOf(40))
        for (status in listOf(HttpStatusCode.NotFound, HttpStatusCode.Forbidden, HttpStatusCode.Gone)) {
            server = { respond("no", status) }
            assertFalse(App().install())
            assertEquals(DownloadState.Failed(DownloadError.Unavailable), states.last(), "$status")
        }
        assertEquals(40, part.length())
    }

    @Test
    fun `range refused without asking for one is Unavailable`() = test {
        server = { respond("", HttpStatusCode.RequestedRangeNotSatisfiable) }
        assertFalse(App().install())
        assertEquals(DownloadState.Failed(DownloadError.Unavailable), states.last())
    }

    @Test
    fun `busy server is Network`() = test {
        for (status in listOf(HttpStatusCode.RequestTimeout, HttpStatusCode.TooManyRequests)) {
            server = { respond("later", status) }
            assertFalse(App().install())
            assertEquals(DownloadState.Failed(DownloadError.Network), states.last(), "$status")
        }
    }

    @Test
    fun `second install takes over from one cancelled in the middle`() = test {
        val app = App()
        val body = ByteChannel()
        server = { if (requests.size == 1) respond(body) else rest(it.headers[HttpHeaders.Range]!!.filter(Char::isDigit).toInt()) }
        val halfway = CompletableDeferred<Unit>()
        val first = launch(Dispatchers.IO) {
            app.downloader.install(spec) { if (it is DownloadState.Running && it.done > 0) halfway.complete(Unit) }
        }
        body.writeFully(data, 0, 40)
        body.flush()
        halfway.await()

        val result = CompletableDeferred<Boolean>()
        // Waits for the first, which is still writing
        val second = launch(start = CoroutineStart.UNDISPATCHED) { result.complete(app.install()) }
        first.cancel()
        second.join()

        assertTrue(result.await())
        assertEquals(listOf(null, "bytes=40-"), ranges())
        assertContentEquals(data, target.readBytes())
        assertEquals(listOf(AiModelId.Qwen3), app.readyIds())
    }

    @Test
    fun `progress comes once per percent`() = test {
        val big = ByteArray(5_000_000) { (it % 7).toByte() }
        server = { whole(big) }
        assertTrue(App().install(ModelCatalog.qwen3.of(big)))
        val running = states.filterIsInstance<DownloadState.Running>()
        assertTrue(running.size in 2..101, "${running.size}")
        assertEquals(running.distinctBy { it.done * 100 / it.total }, running)
    }

    @Test
    fun `cancel through discard deletes the partial file`() = test {
        val body = ByteChannel()
        server = { respond(body) }
        val app = App()
        val halfway = CompletableDeferred<Unit>()
        val job = launch(Dispatchers.IO) {
            app.downloader.install(spec) { if (it is DownloadState.Running && it.done > 0) halfway.complete(Unit) }
        }
        body.writeFully(data, 0, 40)
        body.flush()
        halfway.await()

        job.cancelAndJoin()
        assertTrue(part.exists())
        app.downloader.discard(spec)

        assertFalse(part.exists())
        assertFalse(target.exists())
    }

    @Test
    fun `finished file is not downloaded twice`() = test {
        // Ended after the last byte, then between the move and the check
        putPart(data)
        assertTrue(App().install())
        assertTrue(App().run { models.remove(AiModelId.Qwen3); putTarget(); install() })
        assertEquals(0, requests.size)
    }

    @Test
    fun `broken file in place is downloaded again`() = test {
        putTarget(ByteArray(100))
        val oldCache = File(root, "cache/catalog/${target.name}_1_100.xnnpack_cache").apply { parentFile.mkdirs(); writeText("x") }
        assertTrue(App().install())
        assertContentEquals(data, target.readBytes())
        assertFalse(oldCache.exists())
    }

    @Test
    fun `Light needs room for the weight cache of slower mode`() = test {
        space = 50 + 339_000_000 + ModelImporter.HEADROOM_BYTES - 1
        assertFalse(App().install(light))
        assertEquals(listOf<DownloadState>(DownloadState.Failed(DownloadError.NoSpace)), states)
    }

    @Test
    fun `two models download side by side`() = test {
        val app = App()
        val bothAsked = CompletableDeferred<Unit>()
        server = {
            // Answers the first only once both have asked
            if (requests.size == 2) bothAsked.complete(Unit)
            bothAsked.await()
            whole(if (it.url.toString() == light.url) ByteArray(50) { i -> (i * 3).toByte() } else data)
        }
        val both = listOf(launch(Dispatchers.IO) { app.install(spec) }, launch(Dispatchers.IO) { app.install(light) })
        both.forEach { it.join() }
        assertEquals(listOf(AiModelId.Qwen3, AiModelId.Qwen3Light), app.readyIds())
    }

    // Checking

    @Test
    fun `a crash in the last check is not repeated without a tap`() = test {
        putTarget()
        App(ExitKind.Other).health.run { settle(); begin(AiModelId.Qwen3, RunMode.Fast, Stage.Check) }

        val app = App()
        assertFalse(app.install())
        assertEquals(emptyList(), loads)
        assertEquals(emptyList(), states)
        assertTrue(target.exists())
        assertEquals(listOf<AiNotice>(AiNotice.CheckCrashed(AiModelId.Qwen3)), notices.pending.first())
        app.downloader.discard(spec)
        assertTrue(target.exists())
    }

    @Test
    fun `a check stopped for low memory is not repeated without a tap`() = test {
        putTarget()
        App(ExitKind.Other).health.run { settle(); begin(AiModelId.Qwen3, RunMode.Fast, Stage.Check) }

        val app = App(ExitKind.LowMemory)
        assertFalse(app.install())
        assertEquals(emptyList(), loads)
        assertTrue(target.exists())
        assertEquals(emptyList(), notices.pending.first())

        app.models.check(AiModelId.Qwen3, target, RunMode.Fast)
        assertEquals(listOf(AiModelId.Qwen3), app.readyIds())
    }

    @Test
    fun `a check ended by the user runs again`() = test {
        putTarget()
        App(ExitKind.Other).health.run { settle(); begin(AiModelId.Qwen3, RunMode.Fast, Stage.Check) }
        assertTrue(App(ExitKind.Other).install())
        assertEquals(listOf(RunMode.Fast), loads)
        assertEquals(0, requests.size)
    }

    @Test
    fun `first model becomes the one in use, a second one replaces it after its check`() = test {
        val app = App()
        app.install()
        assertEquals("Qwen3", picked())

        val during = mutableListOf<String>()
        reply = { flow { during += picked(); emit("ok") } }
        server = { whole(ByteArray(50) { i -> (i * 3).toByte() }) }
        assertTrue(app.install(light))
        assertEquals(listOf("Qwen3"), during)
        assertEquals("Qwen3Light", picked())
        assertEquals(listOf(AiModelId.Qwen3, AiModelId.Qwen3Light), app.readyIds())
    }

    @Test
    fun `app that ended between the check and the switch still switches`() = test {
        putTarget()
        App().health.passed(AiModelId.Qwen3, RunMode.Slow)
        assertTrue(App().install())
        assertEquals("Qwen3", picked())
        assertEquals(emptyList(), loads)
    }

    @Test
    fun `fast mode that won't load is checked in slower mode`() = test {
        reply = { fast -> if (fast) flow { throw IOException("no OpenCL") } else flowOf("ok") }
        val app = App()
        assertTrue(app.install())
        assertEquals(listOf(RunMode.Fast, RunMode.Slow), loads)
        assertEquals(RunMode.Slow, app.models.active()?.mode)
    }

    @Test
    fun `failed check keeps the old model in use`() = test {
        val app = App()
        server = { whole(ByteArray(50) { i -> (i * 3).toByte() }) }
        app.install(light)
        loads.clear()

        server = { whole() }
        reply = { flow { throw IOException("bad model") } }
        assertFalse(app.install())

        assertEquals(DownloadState.Failed(DownloadError.WontLoad), states.last())
        assertEquals(listOf(RunMode.Fast, RunMode.Slow), loads)
        assertFalse(target.exists())
        assertEquals("Qwen3Light", picked())
        assertEquals(listOf(AiModelId.Qwen3Light), app.readyIds())
    }

    @Test
    fun `what an earlier copy passed does not count for a new one`() = test {
        val app = App()
        app.health.passed(AiModelId.Qwen3, RunMode.Slow)
        var readyDuringCheck: List<AiModelId>? = null
        reply = { flow { readyDuringCheck = app.readyIds(); emit("ok") } }
        assertTrue(app.install())
        assertEquals(emptyList(), readyDuringCheck)
        assertEquals(listOf(RunMode.Fast), loads)
    }

    @Test
    fun `own file with the same name stays`() = test {
        val own = File(modelsDir, spec.fileName).apply { parentFile.mkdirs(); writeText("mine") }
        val app = App()
        assertTrue(app.install())
        assertEquals("mine", own.readText())
        assertEquals(listOf(target, own), app.models.ready().map { it.file })
    }

    @Test
    fun `cancelling the check and discarding deletes the unchecked file`() = test {
        val app = App()
        val checking = CompletableDeferred<Unit>()
        reply = { flow { checking.complete(Unit); awaitCancellation() } }
        val job = launch(Dispatchers.IO) { app.install() }
        checking.await()

        job.cancelAndJoin()
        assertTrue(target.exists())
        app.downloader.discard(spec)

        assertFalse(target.exists())
        assertEquals("", picked())
        assertFalse(File(root, "health/attempt.json").exists())
    }

    @Test
    fun `discarding after a finished check keeps the model`() = test {
        val app = App()
        app.install()
        app.downloader.discard(spec)
        assertEquals(listOf(AiModelId.Qwen3), app.readyIds())
    }

    @Test
    fun `cancelling deletes a finished file only when a download was going on`() = test {
        val app = App()
        fun files() {
            part.parentFile.mkdirs()
            target.parentFile.mkdirs()
            part.writeText("x")
            target.writeText("x")
        }
        listOf(
            null to (true to true),
            DownloadJob.Status.Ended to (true to true),
            DownloadJob.Status.Failed to (false to true),
            DownloadJob.Status.Waiting to (false to false),
            DownloadJob.Status.Running to (false to false),
        ).forEach { (before, kept) ->
            files()
            app.downloader.clear(spec, before)
            assertEquals(kept, part.exists() to target.exists(), "$before")
        }
    }

    @Test
    fun `cleaning up at the next start keeps a finished file without a result`() = test {
        putPart(data.copyOf(40))
        putTarget()
        App().downloader.discardPartial(spec)
        assertEquals(false to true, part.exists() to target.exists())
    }

    @Test
    fun `model removed during its check is not picked`() = test {
        val app = App()
        val checking = CompletableDeferred<Unit>()
        val gate = CompletableDeferred<Unit>()
        reply = { flow { checking.complete(Unit); gate.await(); emit("ok") } }
        val result = CompletableDeferred<Boolean>()
        val install = launch(Dispatchers.IO) { result.complete(app.install()) }
        checking.await()
        // Waits for the check, ahead of the switch
        val removal = launch(start = CoroutineStart.UNDISPATCHED) { app.models.remove(AiModelId.Qwen3) }
        gate.complete(Unit)
        removal.join()
        install.join()

        assertFalse(result.await())
        assertEquals("", picked())
        assertNull(app.models.active())
        assertEquals(DownloadState.Checking, states.last())
    }

    // State

    @Test
    fun `job state survives a restart`() {
        fun DownloadJob.state(metered: Boolean = false, online: Boolean = true) = toState(metered, online, onDisk = 40, total = 100)
        val waiting = DownloadJob(DownloadJob.Status.Waiting, wifiOnly = true)
        assertEquals(DownloadState.WaitingForWifi, waiting.state(metered = true))
        assertEquals(DownloadState.Running(40, 100), waiting.state())
        assertEquals(DownloadState.Running(40, 100), waiting.copy(wifiOnly = false).state(metered = true))
        assertEquals(DownloadState.Failed(DownloadError.Network), waiting.copy(retrying = true).state())
        assertEquals(DownloadState.Failed(DownloadError.Network), waiting.copy(wifiOnly = false).state(metered = true, online = false))

        val running = DownloadJob(DownloadJob.Status.Running)
        assertEquals(DownloadState.Running(40, 100), running.state())
        assertEquals(DownloadState.Running(70, 100), running.copy(done = 70).state())
        assertEquals(DownloadState.Checking, running.copy(checking = true).state())

        val failed = DownloadJob(DownloadJob.Status.Failed, error = DownloadError.WontLoad)
        assertEquals(DownloadState.Failed(DownloadError.WontLoad), failed.state())
        // Network would promise another try
        assertEquals(DownloadState.Failed(DownloadError.Unavailable), failed.copy(error = null).state())
        assertNull(DownloadJob(DownloadJob.Status.Ended).state())
    }
}
