package com.programmersbox.kmpuiviews.translation.ui

import com.programmersbox.kmpuiviews.ollama.OllamaClient
import com.programmersbox.kmpuiviews.testing.clearAndJoin
import androidx.lifecycle.ViewModelStore
import com.programmersbox.kmpuiviews.testing.createTestDataStoreHandling
import com.programmersbox.kmpuiviews.testing.createTestNewSettingsHandling
import com.programmersbox.kmpuiviews.translation.DesktopTranslationSettings
import com.programmersbox.kmpuiviews.translation.EngineKind
import com.programmersbox.kmpuiviews.translation.LanguageDetector
import com.programmersbox.kmpuiviews.translation.TranslationEngine
import com.programmersbox.kmpuiviews.translation.bergamot.BergamotModelStore
import com.programmersbox.kmpuiviews.translation.bergamot.FakeRuntime
import com.programmersbox.kmpuiviews.translation.bergamot.FakeServer
import com.programmersbox.kmpuiviews.translation.bergamot.fakePair
import com.programmersbox.kmpuiviews.translation.custom.OpenAiCompatClient
import com.programmersbox.sharedcomponents.notifier.DefaultInAppNotifier
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.File
import java.nio.file.Files
import java.util.Collections
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TestTimeSource

class DesktopTranslationViewModelTest {

    private class FakeEngine(
        override val kind: EngineKind,
        var targetList: List<String>,
        private val onTranslate: suspend (String) -> String = { "T:$it" },
    ) : TranslationEngine {
        val calls = mutableListOf<Triple<String, String, String>>()
        override suspend fun targets(): List<String> = targetList
        override suspend fun translate(text: String, source: String, target: String): String {
            calls += Triple(text, source, target)
            return onTranslate(text)
        }
    }

    private val viewModelStore = ViewModelStore()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val notifier = DefaultInAppNotifier(scope)
    private val appSettings = createTestNewSettingsHandling()
    private lateinit var settings: DesktopTranslationSettings

    /** Ollama models the fake server lists; `/api/delete` removes from it. */
    private val ollamaModels = Collections.synchronizedList(mutableListOf("gemma3:4b", "qwen2.5:7b", "llama3.2:3b"))
    private val ollamaDeletes = Collections.synchronizedList(mutableListOf<String>())
    private val json = headersOf(HttpHeaders.ContentType, "application/json")

    private val ollamaHttp = HttpClient(MockEngine { req ->
        when (req.url.encodedPath) {
            "/api/version" -> respond("""{"version":"0.12.6"}""", headers = json)
            "/api/tags" -> respond(
                ollamaModels.toList().joinToString(",", """{"models":[""", "]}") { """{"name":"$it","size":1000}""" },
                headers = json,
            )

            "/api/delete" -> {
                val name = Regex(""""model":"([^"]+)"""").find(String(req.body.toByteArray()))!!.groupValues[1]
                ollamaDeletes += name
                ollamaModels -= name
                respond("", HttpStatusCode.OK)
            }

            else -> respond("", HttpStatusCode.NotFound)
        }
    })

    private val ollama = FakeEngine(EngineKind.Ollama, listOf("en", "ja", "ko"))
    private val custom = FakeEngine(EngineKind.Custom, listOf("en", "fr"))
    private val timeSource = TestTimeSource()

    private val bergamotDir: File = Files.createTempDirectory("bergamot-vm").toFile()
    private val bergamotServer = FakeServer(fakePair("ja", "en", 10) + fakePair("en", "es", 40))
    private val bergamotRuntime = FakeRuntime(installed = true)
    private val bergamotStore = BergamotModelStore(
        bergamotServer.index(File(bergamotDir, "index.json")), bergamotDir, bergamotServer.client,
    )

    @OptIn(ExperimentalCoroutinesApi::class)
    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(Dispatchers.Default)
        createTestDataStoreHandling()
        settings = DesktopTranslationSettings()
        runBlocking {
            settings.engineDefaultMigrated.set(true)
            settings.engine.set(EngineKind.Ollama.name)
            settings.ollamaModel.set("qwen2.5:7b")
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @AfterTest
    fun tearDown() {
        viewModelStore.clearAndJoin()
        scope.cancel()
        bergamotServer.close()
        bergamotDir.deleteRecursively()
        Dispatchers.resetMain()
    }

    private fun viewModel(detected: String? = "ja", vararg overrides: FakeEngine) = DesktopTranslationViewModel(
        settings = settings,
        appSettings = appSettings,
        engines = (listOf(ollama, custom) + overrides).associateBy { it.kind },
        ollama = OllamaClient(ollamaHttp) { settings.ollamaUrl.get() },
        server = OpenAiCompatClient(HttpClient(MockEngine { respond("", HttpStatusCode.NotFound) }), settings),
        detector = object : LanguageDetector {
            override fun detect(text: String): String? = detected
        },
        notifier = notifier,
        store = bergamotStore,
        runtime = bergamotRuntime,
        timeSource = timeSource,
    ).also { viewModelStore.put(System.identityHashCode(it).toString(), it) }

    private suspend fun DesktopTranslationViewModel.awaitState(
        condition: (DesktopTranslationState) -> Boolean,
    ): DesktopTranslationState = withContext(Dispatchers.Default.limitedParallelism(1)) {
        withTimeout(10_000) {
            while (!condition(state.value)) delay(10)
            state.value
        }
    }

    @Test
    fun `switching engine changes storage label`() = runBlocking<Unit> {
        val vm = viewModel()
        val ollamaState = vm.awaitState { it.engine == EngineKind.Ollama && it.storageBytes == 3000L }
        assertEquals("Ollama models (managed by Ollama)", ollamaState.storageLabel)

        vm.setEngine(EngineKind.Custom)
        val customState = vm.awaitState { it.engine == EngineKind.Custom }
        assertEquals("Your server's models aren't counted", customState.storageLabel)
        assertEquals(null, customState.storageBytes)
        withTimeout(10_000) { while (settings.engine.get() != EngineKind.Custom.name) delay(10) }
    }

    @Test
    fun `stored Bergamot engine reads as Bergamot`() = runBlocking<Unit> {
        settings.engine.set("Bergamot")
        val vm = viewModel()
        delay(200)
        assertEquals(EngineKind.Bergamot, vm.awaitState { it.engine == EngineKind.Bergamot }.engine)
    }

    @Test
    fun `delete ollama model in use selects next`() = runBlocking<Unit> {
        val vm = viewModel()
        vm.awaitState { it.ollamaModels.size == 3 && it.ollamaModel == "qwen2.5:7b" }

        vm.askDelete(ollamaDeleteId("qwen2.5:7b"))
        vm.confirmDelete()

        val s = vm.awaitState { it.ollamaModels.size == 2 }
        assertEquals(listOf("qwen2.5:7b"), ollamaDeletes.toList())
        assertEquals("llama3.2:3b", s.ollamaModel)
        assertEquals("llama3.2:3b", settings.ollamaModel.get())
        assertEquals(null, s.confirmingId)
    }

    @Test
    fun `confirm needed before delete`() = runBlocking<Unit> {
        val vm = viewModel()
        vm.awaitState { it.ollamaModels.size == 3 }

        vm.askDelete(ollamaDeleteId("gemma3:4b"))
        vm.awaitState { it.confirmingId == ollamaDeleteId("gemma3:4b") }
        delay(200)
        assertTrue(ollamaDeletes.isEmpty())

        vm.cancelDelete()
        vm.awaitState { it.confirmingId == null }
        delay(200)
        assertTrue(ollamaDeletes.isEmpty())

        vm.askDelete(ollamaDeleteId("gemma3:4b"))
        vm.confirmDelete()
        vm.awaitState { s -> s.ollamaModels.none { it.name == "gemma3:4b" } }
        assertEquals(listOf("gemma3:4b"), ollamaDeletes.toList())
    }

    @Test
    fun `runTest records timing and engine label`() = runBlocking<Unit> {
        val slow = FakeEngine(EngineKind.Ollama, listOf("en")) {
            timeSource += 1_234.milliseconds
            "He drew his sword."
        }
        val vm = viewModel("ja", slow)
        vm.awaitState { it.engine == EngineKind.Ollama }
        vm.setTestInput("彼は剣を抜いた。")
        vm.runTest()

        val s = vm.awaitState { !it.testRunning && it.testOutput != null }
        assertEquals("He drew his sword.", s.testOutput)
        assertEquals("Ollama · ja→en · 1.2 s", s.testTiming)
        assertEquals("ja", s.detectedSource)
        assertEquals(listOf(Triple("彼は剣を抜いた。", "ja", "en")), slow.calls)

        val fast = FakeEngine(EngineKind.Custom, listOf("en", "fr")) {
            timeSource += 84.milliseconds
            "Il a tiré son épée."
        }
        // Store the choice before vm2 loads its settings: setEngine saves asynchronously, so vm2's
        // first settings emission could still carry Ollama/en and revert the state after this wait.
        settings.engine.set(EngineKind.Custom.name)
        appSettings.translationTargetLanguage.set("fr")
        val vm2 = viewModel("ja", fast)
        vm2.awaitState { it.target == "fr" && it.engine == EngineKind.Custom }
        vm2.runTest()
        val s2 = vm2.awaitState { !it.testRunning && it.testOutput == "Il a tiré son épée." }
        assertEquals("Custom · ja→fr · 84 ms", s2.testTiming)
    }

    @Test
    fun `switching engine cancels in-flight test`() = runBlocking<Unit> {
        val started = CompletableDeferred<Unit>()
        val cancelled = CompletableDeferred<Unit>()
        val hanging = FakeEngine(EngineKind.Ollama, listOf("en")) {
            started.complete(Unit)
            try {
                CompletableDeferred<String>().await()
            } finally {
                cancelled.complete(Unit)
            }
        }
        val vm = viewModel("ja", hanging)
        vm.awaitState { it.engine == EngineKind.Ollama }
        vm.runTest()
        withTimeout(10_000) { started.await() }
        assertTrue(vm.state.value.testRunning)

        vm.setEngine(EngineKind.Custom)
        withTimeout(10_000) { cancelled.await() }
        vm.awaitState { it.engine == EngineKind.Custom }
        delay(100)
        val s = vm.state.value
        assertEquals(false, s.testRunning)
        assertEquals(null, s.testOutput)
        assertEquals(null, s.testTiming)
        assertEquals(null, s.testError)

        // A new run under the new engine still works.
        vm.runTest()
        val done = vm.awaitState { !it.testRunning && it.testOutput != null }
        assertTrue(done.testTiming!!.startsWith("Custom · ja→en · "))
    }

    // ---------- Bergamot ----------

    private suspend fun installPair(from: String, to: String) {
        val pair = bergamotStore.route(from, to)!!.single()
        bergamotStore.install(pair) {}
    }

    private suspend fun DesktopTranslationViewModel.bergamotReady(): DesktopTranslationState {
        awaitState { it.engine == EngineKind.Ollama && it.ollamaStatus != null }
        setEngine(EngineKind.Bergamot)
        return awaitState { it.engine == EngineKind.Bergamot && it.libraryInstalled }
    }

    @Test
    fun `bergamot state lists installed directions with sizes`() = runBlocking<Unit> {
        installPair("ja", "en")
        installPair("en", "es")
        val vm = viewModel()
        val state = vm.bergamotReady()
        val ready = vm.awaitState { it.directions.size == 2 }
        assertTrue(state.bergamotSupported)
        assertEquals(setOf("ja-en", "en-es"), ready.directions.map { it.key }.toSet())
        val jaEn = ready.directions.single { it.key == "ja-en" }
        assertEquals("ja", jaEn.from)
        assertEquals("en", jaEn.to)
        assertEquals(30L, jaEn.bytes)
        assertEquals(7_000_000L, ready.libraryBytes)
    }

    @Test
    fun `deleting a direction removes it`() = runBlocking<Unit> {
        installPair("ja", "en")
        val vm = viewModel()
        vm.bergamotReady()
        vm.awaitState { it.directions.map { d -> d.key } == listOf("ja-en") }

        vm.askDelete(bergamotDeleteId("ja-en"))
        vm.confirmDelete()

        val after = vm.awaitState { it.directions.isEmpty() }
        assertEquals(null, after.confirmingId)
        assertEquals(emptyList(), bergamotStore.installed.value)
        assertEquals(0L, bergamotStore.installedBytes.value)
    }

    @Test
    fun `deleting the library uninstalls it`() = runBlocking<Unit> {
        val vm = viewModel()
        vm.bergamotReady()

        vm.askDelete(BERGAMOT_LIBRARY_ID)
        vm.confirmDelete()

        val after = vm.awaitState { !it.libraryInstalled }
        assertEquals(1, bergamotRuntime.uninstalls)
        assertEquals(false, after.restartNote)
    }

    @Test
    fun `deleting a loaded library asks for a restart`() = runBlocking<Unit> {
        bergamotRuntime.isLoaded = true
        val vm = viewModel()
        vm.bergamotReady()

        vm.askDelete(BERGAMOT_LIBRARY_ID)
        vm.confirmDelete()

        // Both at once: the collector can publish libraryInstalled before deleteLibrary sets the note.
        vm.awaitState { !it.libraryInstalled && it.restartNote }
    }

    @Test
    fun `storage counts library and models`() = runBlocking<Unit> {
        installPair("ja", "en")
        val vm = viewModel()
        vm.bergamotReady()

        val state = vm.awaitState { it.storageBytes == 7_000_030L }
        assertEquals("Offline translator and models", state.storageLabel)

        vm.askDelete(BERGAMOT_LIBRARY_ID)
        vm.confirmDelete()
        assertEquals(30L, vm.awaitState { !it.libraryInstalled && it.storageBytes == 30L }.storageBytes)
    }

    @Test
    fun `opening the page downloads nothing`() = runBlocking<Unit> {
        val vm = viewModel()
        vm.awaitState { it.engine == EngineKind.Ollama && it.ollamaStatus != null }
        vm.setEngine(EngineKind.Bergamot)
        vm.awaitState { it.engine == EngineKind.Bergamot && it.libraryInstalled }

        assertEquals(emptyList(), synchronized(bergamotServer.requests) { bergamotServer.requests.toList() })
        assertEquals(0, bergamotRuntime.installs)
        assertEquals(0, bergamotRuntime.translates)
        assertEquals(false, bergamotRuntime.isLoaded)
    }

    @Test
    fun `try it with the built-in engine picks up the library it installed`() = runBlocking<Unit> {
        bergamotRuntime.installed.value = false
        val builtIn = FakeEngine(EngineKind.Bergamot, listOf("en", "ja")) {
            bergamotRuntime.installed.value = true
            "T:$it"
        }
        val vm = viewModel("ja", builtIn)
        vm.awaitState { it.engine == EngineKind.Ollama && it.ollamaStatus != null }
        vm.setEngine(EngineKind.Bergamot)
        val before = vm.awaitState { it.engine == EngineKind.Bergamot }
        assertEquals(false, before.libraryInstalled)
        assertEquals(0L, before.storageBytes)

        vm.runTest()

        val after = vm.awaitState { it.libraryInstalled && !it.testRunning }
        assertEquals(7_000_000L, after.storageBytes)
    }

    @Test
    fun `a library installed elsewhere shows on the open page`() = runBlocking<Unit> {
        bergamotRuntime.installed.value = false
        installPair("ja", "en")
        val vm = viewModel()
        vm.awaitState { it.engine == EngineKind.Ollama && it.ollamaStatus != null }
        vm.setEngine(EngineKind.Bergamot)
        val before = vm.awaitState { it.engine == EngineKind.Bergamot && it.storageBytes == 30L }
        assertEquals(false, before.libraryInstalled)

        // The reader or a description translation installs it; the page stays open.
        bergamotRuntime.install { _, _ -> }

        val after = vm.awaitState { it.libraryInstalled }
        assertEquals(7_000_030L, after.storageBytes)
    }

    @Test
    fun `the restart note clears when the library is installed again`() = runBlocking<Unit> {
        bergamotRuntime.isLoaded = true
        val vm = viewModel()
        vm.bergamotReady()
        vm.askDelete(BERGAMOT_LIBRARY_ID)
        vm.confirmDelete()
        // Both at once: the collector can publish libraryInstalled before deleteLibrary sets the note.
        vm.awaitState { !it.libraryInstalled && it.restartNote }

        bergamotRuntime.install { _, _ -> }

        assertEquals(false, vm.awaitState { it.libraryInstalled }.restartNote)
    }
}
