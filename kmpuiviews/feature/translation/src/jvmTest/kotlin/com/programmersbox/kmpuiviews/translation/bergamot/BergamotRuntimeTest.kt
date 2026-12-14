package com.programmersbox.kmpuiviews.translation.bergamot

import com.programmersbox.kmpuiviews.translation.TranslationUnavailable
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.ExecutorCoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.job
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.test.runTest
import java.io.File
import java.io.IOException
import java.net.InetSocketAddress
import java.nio.file.Files
import java.security.MessageDigest
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.cancellation.CancellationException
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BergamotRuntimeTest {
    private lateinit var root: File
    private lateinit var server: HttpServer
    private var pool: ExecutorCoroutineDispatcher? = null
    private val hits = AtomicInteger()
    private val stallHits = AtomicInteger()
    private val stallRelease = CountDownLatch(1)
    private lateinit var serverPool: ExecutorService

    private val bytesA = ByteArray(100_000) { (it % 251).toByte() }
    private val bytesB = ByteArray(80_000) { (it % 241).toByte() }

    @BeforeTest
    fun setUp() {
        root = Files.createTempDirectory("bergamot-runtime").toFile()
        serverPool = Executors.newCachedThreadPool()
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/a") { serve(it, bytesA) }
            createContext("/b") { serve(it, bytesB) }
            // The first request sends headers and half the body, then stalls (a half-open connection); later ones finish.
            createContext("/stall") { exchange ->
                if (stallHits.incrementAndGet() > 1) return@createContext serve(exchange, bytesA)
                exchange.sendResponseHeaders(200, bytesA.size.toLong())
                exchange.responseBody.write(bytesA, 0, bytesA.size / 2)
                exchange.responseBody.flush()
                stallRelease.await()
                exchange.close()
            }
            executor = serverPool
            start()
        }
    }

    private fun serve(exchange: com.sun.net.httpserver.HttpExchange, body: ByteArray) {
        hits.incrementAndGet()
        exchange.sendResponseHeaders(200, body.size.toLong())
        exchange.responseBody.use { it.write(body) }
    }

    @AfterTest
    fun tearDown() {
        stallRelease.countDown()
        server.stop(0)
        serverPool.shutdownNow()
        pool?.close()
        root.deleteRecursively()
    }

    private fun sha256(bytes: ByteArray) =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun asset(path: String, bytes: ByteArray, sha: String = sha256(bytes)) =
        BergamotLibraryAsset("http://127.0.0.1:${server.address.port}/$path", sha, bytes.size.toLong())

    private fun files(key: String): BergamotModelFiles {
        val vocab = File("/m/vocab-$key.spm")
        return BergamotModelFiles(key, File("/m/model-$key.bin"), null, vocab, vocab)
    }

    private fun runtime(
        native: FakeNative,
        asset: BergamotLibraryAsset? = null,
        override: File? = if (asset == null) File(root, "override.dylib") else null,
        io: kotlinx.coroutines.CoroutineDispatcher = kotlinx.coroutines.Dispatchers.IO,
    ) = BergamotJniRuntime(
        installRoot = root,
        libraryOverride = override,
        platformKey = "macos-arm64",
        asset = asset,
        native = native,
        io = io,
    )

    private fun libraryFile(sha: String) = File(root, "bergamot_jni-${sha.take(16)}.dylib")

    // Ported from the CLI runtime.

    @Test
    fun `platform keys`() {
        assertEquals("macos-arm64", bergamotPlatformKey("Mac OS X", "aarch64"))
        assertEquals("macos-x64", bergamotPlatformKey("Mac OS X", "x86_64"))
        assertEquals("windows-x64", bergamotPlatformKey("Windows 11", "amd64"))
        assertEquals("linux-x64", bergamotPlatformKey("Linux", "amd64"))
        assertNull(bergamotPlatformKey("Windows 11", "aarch64"))
        assertNull(bergamotPlatformKey("Linux", "aarch64"))
        assertNull(bergamotPlatformKey("FreeBSD", "amd64"))
        assertNull(bergamotPlatformKey("Linux", "riscv64"))
    }

    @Test
    fun `config lists the model files and Firefox options`() {
        val vocab = File("/m/vocab.jaen.spm")
        val yaml = bergamotConfigYaml(
            BergamotModelFiles("ja-en", File("/m/model.bin"), File("/m/lex.bin"), vocab, vocab)
        ).lines()
        assertTrue("models: [\"${File("/m/model.bin").absolutePath}\"]" in yaml)
        assertTrue("vocabs: [\"${vocab.absolutePath}\", \"${vocab.absolutePath}\"]" in yaml)
        assertTrue("shortlist: [\"${File("/m/lex.bin").absolutePath}\", false]" in yaml)
        assertTrue("gemm-precision: int8shiftAlphaAll" in yaml)
        assertTrue("beam-size: 1" in yaml)
    }

    @Test
    fun `config without lex has no shortlist and escapes quotes`() {
        val odd = File("/m/a \"b\".bin")
        val yaml = bergamotConfigYaml(BergamotModelFiles("odd", odd, null, odd, odd))
        assertFalse("shortlist" in yaml)
        assertTrue("models: [\"${odd.absolutePath.replace("\"", "\\\"")}\"]" in yaml.lines())
    }

    @Test
    fun `adds the missing space between glued sentences`() {
        assertEquals("He pulled out his sword quietly. Then she laughed.", spaceBetweenSentences("He pulled out his sword quietly.Then she laughed."))
        assertEquals("Run! Now? Yes.", spaceBetweenSentences("Run!Now?Yes."))
        assertEquals("He said “go.” Then left.", spaceBetweenSentences("He said “go.”Then left."))
        assertEquals("It was 3. “Fine,” she said.", spaceBetweenSentences("It was 3.“Fine,” she said."))
        assertEquals("Done. (Then more.)", spaceBetweenSentences("Done.(Then more.)"))
        assertEquals("Wait. I know.", spaceBetweenSentences("Wait.I know."))
    }

    @Test
    fun `leaves numbers abbreviations and spaced text alone`() {
        listOf(
            "3.14",
            "e.g. this",
            "U.S.A. is big.",
            "Version 1.2.3 ships.",
            "See example.com today.",
            "Already spaced. Fine.",
            "He said \"go.\" Then left.",
            "\"Go.\" she said",
            // A straight quote can open or close, so glued text next to one is left as is.
            "quietly.\"Then she laughed.\"",
            "Built on Node.JS today.",
            "Visit example.COM now.",
            "",
        ).forEach { assertEquals(it, spaceBetweenSentences(it)) }
    }

    // New for the JNI runtime.

    @Test
    fun `pinned libraries cover every platform`() {
        assertEquals(setOf("macos-arm64", "macos-x64", "linux-x64", "windows-x64"), pinnedBergamotLibraries.keys)
        pinnedBergamotLibraries.forEach { (key, asset) ->
            assertTrue(asset.url.startsWith("https://github.com/jakepurple13/OtakuWorld/releases/download/bergamot-jni-0.1.0/"), asset.url)
            assertTrue(Regex("[0-9a-f]{64}").matches(asset.sha256), key)
            assertTrue(asset.bytes > 0, key)
        }
    }

    @Test
    fun `config escapes backslashes and quotes`() {
        val model = File("C:\\Users\\Jürgen Müller\\m\"x.bin")
        val yaml = bergamotConfigYaml(BergamotModelFiles("w", model, null, model, model)).lines()
        val escaped = model.absolutePath.replace("\\", "\\\\").replace("\"", "\\\"")
        val line = yaml.first { it.startsWith("models: ") }
        assertEquals("models: [\"$escaped\"]", line)
        assertTrue("\\\\Users\\\\Jürgen Müller\\\\m\\\"x.bin" in line, line)
    }

    @Test
    fun `install verifies sha and records it`() = runTest {
        val a = asset("a", bytesA)
        val runtime = runtime(FakeNative(), a)
        assertTrue(runtime.isSupported)
        assertEquals(bytesA.size.toLong(), runtime.libraryBytes)
        assertFalse(runtime.isInstalled())

        var last = 0L to 0L
        runtime.install { done, total -> last = done to total }

        assertEquals(bytesA.size.toLong() to bytesA.size.toLong(), last)
        assertTrue(libraryFile(a.sha256).readBytes().contentEquals(bytesA))
        assertEquals(a.sha256, File(root, "library.sha256").readText().trim())
        assertTrue(runtime.isInstalled())

        runtime.install { _, _ -> }
        assertEquals(1, hits.get(), "installed: second install downloads nothing")
    }

    @Test
    fun `sha mismatch installs nothing`() = runTest {
        val runtime = runtime(FakeNative(), asset("a", bytesA, sha = "0".repeat(64)))
        assertFailsWith<IOException> { runtime.install { _, _ -> } }
        assertTrue(root.listFiles().orEmpty().none { it.name.startsWith("bergamot_jni-") }, root.list().orEmpty().toList().toString())
        assertTrue(root.listFiles().orEmpty().none { it.name.endsWith(".part") })
        assertFalse(runtime.isInstalled())
    }

    @Test
    fun `a new pinned sha installs beside the loaded library`() = runTest {
        val a = asset("a", bytesA)
        val b = asset("b", bytesB)
        val native = FakeNative()
        val first = runtime(native, a)
        first.install { _, _ -> }
        first.translate("x", files("a"))
        assertEquals(listOf(libraryFile(a.sha256)), native.loads)

        val second = runtime(FakeNative(), b)
        assertFalse(second.isInstalled())
        second.install { _, _ -> }
        assertTrue(second.isInstalled())
        assertTrue(libraryFile(b.sha256).readBytes().contentEquals(bytesB))
        assertTrue(libraryFile(a.sha256).readBytes().contentEquals(bytesA), "the loaded library is left alone")

        runtime(FakeNative(), b)
        assertFalse(libraryFile(a.sha256).exists(), "the next start sweeps the old library")
        assertTrue(libraryFile(b.sha256).exists())
    }

    @Test
    fun `cancelling a stalled install frees it for the next install`() = runTest {
        val stall = asset("stall", bytesA)
        val runtime = runtime(FakeNative(), stall)
        val started = CompletableDeferred<Unit>()
        val first = launch { runtime.install { done, _ -> if (done > 0) started.complete(Unit) } }
        started.await()

        // The body never finishes; cancelling must still end the install, not wait on the socket.
        first.cancelAndJoin()
        assertTrue(root.listFiles().orEmpty().none { it.name.endsWith(".part") }, root.list().orEmpty().toList().toString())
        assertFalse(runtime.isInstalled())

        runtime.install { _, _ -> } // would queue forever behind a held install lock
        assertTrue(runtime.isInstalled())
        assertTrue(libraryFile(stall.sha256).readBytes().contentEquals(bytesA))
        assertEquals(2, stallHits.get())
    }

    @Test
    fun `a changed library file is deleted and reported as not installed`() = runTest {
        val a = asset("a", bytesA)
        val native = FakeNative()
        val runtime = runtime(native, a)
        runtime.install { _, _ -> }
        libraryFile(a.sha256).writeBytes(bytesB)

        val error = assertFailsWith<TranslationUnavailable> { runtime.translate("x", files("a")) }
        assertEquals("The offline translator isn't installed. Install it in Settings → Translation.", error.message)
        assertTrue(error.retryable)
        assertEquals(emptyList(), native.loads, "a changed file is never loaded")
        assertFalse(libraryFile(a.sha256).exists())
        assertFalse(File(root, "library.sha256").exists())
        assertFalse(runtime.isInstalled())

        // Not remembered: installing again makes it work.
        runtime.install { _, _ -> }
        assertEquals("translated:y", runtime.translate("y", files("a")))
    }

    @Test
    fun `installed state follows install, uninstall and a changed file`() = runTest {
        val a = asset("a", bytesA)
        val runtime = runtime(FakeNative(), a)
        assertFalse(runtime.installed.value)

        runtime.install { _, _ -> }
        assertTrue(runtime.installed.value)
        assertTrue(runtime(FakeNative(), a).installed.value, "a new runtime starts from the disk")

        runtime.uninstall()
        assertFalse(runtime.installed.value)

        runtime.install { _, _ -> }
        libraryFile(a.sha256).writeBytes(bytesB)
        assertFailsWith<TranslationUnavailable> { runtime.translate("x", files("a")) }
        assertFalse(runtime.installed.value, "the sha re-check deleted it")
    }

    @Test
    fun `an override is always installed`() = runTest {
        val runtime = runtime(FakeNative())
        assertTrue(runtime.installed.value)
        runtime.uninstall()
        assertTrue(runtime.installed.value)
    }

    @Test
    fun `a missing native symbol is unavailable and not retried`() = runTest {
        val native = FakeNative().apply { translateError = UnsatisfiedLinkError("translate symbol missing") }
        val runtime = runtime(native)
        val first = assertFailsWith<TranslationUnavailable> { runtime.translate("x", files("a")) }
        assertTrue("translate symbol missing" in first.message.orEmpty(), first.message)
        assertFalse(first.retryable)
        val second = assertFailsWith<TranslationUnavailable> { runtime.translate("y", files("a")) }
        assertEquals(first.message, second.message)
        assertEquals(1, native.translated.get(), "the remembered failure skips native")
    }

    @Test
    fun `library loads once`() = runTest {
        val native = FakeNative()
        val runtime = runtime(native)
        assertEquals("translated:one", runtime.translate("one", files("a")))
        runtime.translate("two", files("a"))
        assertEquals(1, native.loads.size)
        assertEquals(1, native.models.size, "the model is cached")
    }

    @Test
    fun `load failure is unavailable and not retried`() = runTest {
        val native = FakeNative().apply { loadError = UnsatisfiedLinkError("no glibc") }
        val runtime = runtime(native)
        val first = assertFailsWith<TranslationUnavailable> { runtime.translate("x", files("a")) }
        val second = assertFailsWith<TranslationUnavailable> { runtime.translate("y", files("a")) }
        assertTrue("no glibc" in first.message.orEmpty(), first.message)
        assertEquals(first.message, second.message)
        assertEquals(1, native.loads.size)
    }

    @Test
    fun `native error becomes IOException`() = runTest {
        val native = FakeNative().apply { translateError = IllegalStateException("bad model") }
        val error = assertFailsWith<IOException> { runtime(native).translate("x", files("a")) }
        assertEquals("Offline translation failed: bad model", error.message)
    }

    @Test
    fun `translate adds the missing sentence space`() = runTest {
        val native = FakeNative().apply { output = { "Quietly.Then she laughed." } }
        assertEquals("Quietly. Then she laughed.", runtime(native).translate("x", files("a")))
    }

    @Test
    fun `at most two models stay loaded`() = runTest {
        val native = FakeNative()
        val runtime = runtime(native)
        runtime.translate("x", files("a"))
        runtime.translate("x", files("b"))
        runtime.translate("x", files("c"))
        assertEquals(listOf(native.handleOf("a")), native.freed)
    }

    @Test
    fun `release frees a loaded model`() = runTest {
        val native = FakeNative()
        val runtime = runtime(native)
        runtime.translate("x", files("a"))
        runtime.release("a")
        runtime.release("not-loaded")
        assertEquals(listOf(native.handleOf("a")), native.freed)
    }

    @Test
    fun `cancelled before the call skips native`() = runTest {
        val native = FakeNative()
        val runtime = runtime(native)
        runtime.translate("x", files("a"))
        val call = async(start = CoroutineStart.UNDISPATCHED) {
            coroutineContext.job.cancel()
            runtime.translate("y", files("a"))
        }
        assertFailsWith<CancellationException> { call.await() }
        assertEquals(1, native.translated.get())
    }

    @Test
    fun `calls are serialized`() = runTest {
        val native = FakeNative()
        val io = Executors.newFixedThreadPool(4).asCoroutineDispatcher().also { pool = it }
        val runtime = runtime(native, io = io)
        (1..20).map { i -> async(io) { runtime.translate("t$i", files(if (i % 2 == 0) "a" else "b")) } }.awaitAll()
        assertEquals(20, native.translated.get())
        assertFalse(native.overlapped, "a native call ran while another was in progress")
    }

    @Test
    fun `uninstall frees models and removes marker and library`() = runTest {
        val a = asset("a", bytesA)
        val native = FakeNative()
        val runtime = runtime(native, a)
        runtime.install { _, _ -> }
        runtime.translate("x", files("a"))
        runtime.uninstall()
        assertEquals(listOf(native.handleOf("a")), native.freed)
        assertFalse(File(root, "library.sha256").exists())
        assertFalse(libraryFile(a.sha256).exists())
        assertFalse(runtime.isInstalled())
    }

    /** Records calls; flags any call that starts while another is still running. */
    private class FakeNative : BergamotNativeApi {
        val loads: MutableList<File> = Collections.synchronizedList(mutableListOf())
        val models: MutableMap<String, Long> = Collections.synchronizedMap(linkedMapOf())
        val freed: MutableList<Long> = Collections.synchronizedList(mutableListOf())
        val translated = AtomicInteger()
        var loadError: Throwable? = null
        var translateError: Throwable? = null
        var output: (String) -> String = { "translated:$it" }

        @Volatile
        var overlapped = false
        private val active = AtomicInteger()
        private var next = 1L

        private fun <T> guard(block: () -> T): T {
            if (active.incrementAndGet() > 1) overlapped = true
            try {
                repeat(1_000) { Thread.yield() }
                return block()
            } finally {
                active.decrementAndGet()
            }
        }

        fun handleOf(key: String): Long = models.entries.first { "model-$key.bin" in it.key }.value

        override fun load(library: File) = guard {
            loads += library
            loadError?.let { throw it }
            Unit
        }

        override fun loadModel(yamlConfig: String): Long = guard { (next++).also { models[yamlConfig] = it } }

        override fun translate(handle: Long, text: String): String = guard {
            translated.incrementAndGet()
            translateError?.let { throw it }
            output(text)
        }

        override fun freeModel(handle: Long) = guard {
            freed += handle
            Unit
        }
    }
}
