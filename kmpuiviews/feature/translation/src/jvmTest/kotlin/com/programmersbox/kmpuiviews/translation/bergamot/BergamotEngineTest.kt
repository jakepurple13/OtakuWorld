package com.programmersbox.kmpuiviews.translation.bergamot

import com.programmersbox.kmpuiviews.translation.TranslationUnavailable
import com.programmersbox.sharedcomponents.notifier.DefaultInAppNotifier
import com.programmersbox.sharedcomponents.notifier.InAppNotifier
import com.programmersbox.sharedcomponents.notifier.ProgressHandle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

internal class RecordingNotifier(
    scope: CoroutineScope,
    private val inner: InAppNotifier = DefaultInAppNotifier(scope),
) : InAppNotifier by inner {
    val events = mutableListOf<String>()

    override fun progress(title: String, subtitle: String?, key: String?): ProgressHandle {
        events += "open:$title"
        val handle = inner.progress(title, subtitle, key)
        return object : ProgressHandle by handle {
            override fun dismiss() {
                events += "close"
                handle.dismiss()
            }
        }
    }
}

class BergamotEngineTest {
    private val dir: File = Files.createTempDirectory("bergamot-engine").toFile()
    private val server = FakeServer(fakePair("ja", "en", 10) + fakePair("en", "es", 40))
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val notifier = RecordingNotifier(scope)

    @AfterTest
    fun tearDown() {
        server.close()
        scope.cancel()
        dir.deleteRecursively()
    }

    private fun engine(runtime: BergamotRuntime): BergamotEngine {
        val store = BergamotModelStore(server.index(File(dir, "index.json")), dir, server.client)
        return BergamotEngine(BergamotDownloads(runtime, store), store, runtime, notifier)
    }

    @Test
    fun `engine downloads on first use then translates through the chain`() = runBlocking<Unit> {
        val runtime = FakeRuntime()
        assertEquals("[[text|ja-en]|en-es]", engine(runtime).translate("text", "ja", "es"))
        assertEquals(1, runtime.installs)
        assertEquals(listOf("open:Downloading offline translator", "close"), notifier.events)
        assertTrue(notifier.banners.value.isEmpty())
    }

    @Test
    fun `engine does not download when ready`() = runBlocking<Unit> {
        val runtime = FakeRuntime()
        val engine = engine(runtime)
        engine.translate("a", "ja", "es")
        val requests = server.requests.size
        notifier.events.clear()
        assertEquals("[[b|ja-en]|en-es]", engine.translate("b", "ja", "es"))
        assertEquals(requests, server.requests.size)
        assertEquals(1, runtime.installs)
        assertEquals(emptyList(), notifier.events)
    }

    /** Waits until the fake server got a request for each of [files]' model attachments. */
    private suspend fun awaitRequested(vararg files: FakeFile) = withTimeout(10_000) {
        val wanted = files.map { TEST_ATTACHMENT_BASE + it.location }
        while (!synchronized(server.requests) { server.requests.containsAll(wanted) }) delay(10)
    }

    private fun gateModel(from: String, to: String): Pair<FakeFile, CompletableDeferred<Unit>> {
        val file = server.files.single { it.from == from && it.to == to && it.type == "model" }
        return file to CompletableDeferred<Unit>().also { server.gates[file.location] = it }
    }

    @Test
    fun `concurrent first-use translations share one banner`() = runBlocking<Unit> {
        val (jaEn, jaEnGate) = gateModel("ja", "en")
        val (enEs, enEsGate) = gateModel("en", "es")
        val engine = engine(FakeRuntime())

        val first = async(Dispatchers.Default) { engine.translate("a", "ja", "en") }
        val second = async(Dispatchers.Default) { engine.translate("b", "en", "es") }
        awaitRequested(jaEn, enEs)
        assertEquals(1, notifier.banners.value.size)

        jaEnGate.complete(Unit)
        assertEquals("[a|ja-en]", first.await())
        assertEquals(1, notifier.banners.value.size, "the other download is still running")

        enEsGate.complete(Unit)
        assertEquals("[b|en-es]", second.await())
        assertEquals(listOf("open:Downloading offline translator", "close"), notifier.events)
        assertTrue(notifier.banners.value.isEmpty())
    }

    @Test
    fun `shared banner closes when the last download fails or is cancelled`() = runBlocking<Unit> {
        val (jaEn, jaEnGate) = gateModel("ja", "en")
        val (enEs, _) = gateModel("en", "es")
        val engine = engine(FakeRuntime())

        val failing = async(Dispatchers.Default) { runCatching { engine.translate("a", "ja", "en") } }
        val cancelled = launch(Dispatchers.Default) { engine.translate("b", "en", "es") }
        awaitRequested(jaEn, enEs)
        assertEquals(1, notifier.banners.value.size)

        jaEnGate.completeExceptionally(java.io.IOException("connection reset"))
        assertTrue(failing.await().isFailure)
        assertEquals(1, notifier.banners.value.size)

        cancelled.cancelAndJoin()
        assertEquals(listOf("open:Downloading offline translator", "close"), notifier.events)
        assertTrue(notifier.banners.value.isEmpty())
    }

    @Test
    fun `a banner that fails to open doesn't keep later banners open`() = runBlocking<Unit> {
        var failNext = true
        val flaky = object : InAppNotifier by notifier {
            override fun progress(title: String, subtitle: String?, key: String?): ProgressHandle {
                if (failNext) {
                    failNext = false
                    throw IllegalStateException("no banner host")
                }
                return notifier.progress(title, subtitle, key)
            }
        }
        val store = BergamotModelStore(server.index(File(dir, "index.json")), dir, server.client)
        val runtime = FakeRuntime()
        val engine = BergamotEngine(BergamotDownloads(runtime, store), store, runtime, flaky)

        assertFailsWith<IllegalStateException> { engine.translate("a", "ja", "en") }
        assertEquals("[b|ja-en]", engine.translate("b", "ja", "en"))
        assertEquals(listOf("open:Downloading offline translator", "close"), notifier.events)
        assertTrue(notifier.banners.value.isEmpty())
    }

    @Test
    fun `unsupported runtime is unavailable`() = runBlocking<Unit> {
        val e = assertFailsWith<TranslationUnavailable> { engine(FakeRuntime(isSupported = false)).translate("a", "ja", "es") }
        assertTrue("doesn't run on this computer" in e.message!!)
    }

    @Test
    fun `targets is empty when the index is unavailable`() = runBlocking<Unit> {
        server.indexBody = { throw java.io.IOException("offline") }
        assertEquals(emptyList(), engine(FakeRuntime()).targets())
    }
}
