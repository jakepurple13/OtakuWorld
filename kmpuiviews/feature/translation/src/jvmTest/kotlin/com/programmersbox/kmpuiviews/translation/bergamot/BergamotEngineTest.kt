package com.programmersbox.kmpuiviews.translation.bergamot

import com.programmersbox.kmpuiviews.translation.TranslationUnavailable
import com.programmersbox.sharedcomponents.notifier.DefaultInAppNotifier
import com.programmersbox.sharedcomponents.notifier.InAppNotifier
import com.programmersbox.sharedcomponents.notifier.ProgressHandle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

internal class FakeRuntime(
    override val isSupported: Boolean = true,
    var installed: Boolean = false,
) : BergamotRuntime {
    var installs = 0
    override val libraryBytes: Long? = if (isSupported) 7_000_000L else null
    override suspend fun isInstalled() = installed
    override suspend fun install(onBytes: (done: Long, total: Long) -> Unit) {
        installs++
        onBytes(libraryBytes!!, libraryBytes)
        installed = true
    }

    override suspend fun uninstall() {
        installed = false
    }

    override suspend fun translate(text: String, model: BergamotModelFiles) = "[$text|${model.key}]"
    override suspend fun release(directionKey: String) {}
}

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
