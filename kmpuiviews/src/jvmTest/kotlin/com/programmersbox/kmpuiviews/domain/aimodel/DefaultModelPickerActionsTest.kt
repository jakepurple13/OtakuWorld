package com.programmersbox.kmpuiviews.domain.aimodel

import com.programmersbox.kmpuiviews.domain.aitext.AiFeature
import com.programmersbox.kmpuiviews.domain.aitext.DataStoreAiSettings
import com.programmersbox.kmpuiviews.domain.aitext.DefaultAiText
import com.programmersbox.kmpuiviews.domain.aitext.modelimport.ImportError
import com.programmersbox.kmpuiviews.domain.aitext.modelimport.ImportState
import com.programmersbox.kmpuiviews.domain.aitext.modelimport.ModelImports
import com.programmersbox.kmpuiviews.domain.dailyoverview.DailyFacts
import com.programmersbox.kmpuiviews.domain.dailyoverview.EngineStatus
import com.programmersbox.kmpuiviews.domain.dailyoverview.EngineTraits
import com.programmersbox.kmpuiviews.domain.dailyoverview.SummaryEngine
import com.programmersbox.kmpuiviews.domain.dailyoverview.SummaryEngineId
import com.programmersbox.kmpuiviews.testing.createTestDataStoreHandling
import io.github.vinceglb.filekit.PlatformFile
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CompletableJob
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.File
import java.io.IOException
import java.util.Collections
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration

class DefaultModelPickerActionsTest {
    private val root = createTempDirectory("picker").toFile()
    private val modelsDir = File(root, "models")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val dataStore = createTestDataStoreHandling()
    private val notices = AiNotices(dataStore)
    private val downloads = FakeDownloads()
    private val imports = FakeImports()
    private var lastPid = 0

    /** Modes the runtime was asked to load, in order. */
    private val loads: MutableList<RunMode> = Collections.synchronizedList(mutableListOf())
    private var closes = 0
    private var reply: (RunMode) -> Flow<String> = { flowOf("ok") }

    private val runtime = object : LlmRuntime {
        override suspend fun open(file: File, fast: Boolean): LlmSession {
            val mode = if (fast) RunMode.Fast else RunMode.Slow
            loads += mode
            return object : LlmSession {
                override fun generate(system: String, user: String) = reply(mode)
                override suspend fun close() {
                    closes++
                }
            }
        }
    }

    init {
        // Later starts, after files from older versions were moved over
        runBlocking { dataStore.aiGemmaFilesDeleted.set(true) }
    }

    @AfterTest
    fun tearDown() {
        scope.cancel()
        root.deleteRecursively()
    }

    private fun test(block: suspend CoroutineScope.() -> Unit) = runBlocking { withTimeout(20_000, block) }

    private class FakeDownloads : ModelDownloads {
        override val state = MutableStateFlow<Map<AiModelId, DownloadState>>(emptyMap())
        val calls: MutableList<String> = Collections.synchronizedList(mutableListOf())

        /** Ends once a cancelled download has stopped and its files are gone. */
        var stopped: CompletableJob = Job().apply { complete() }
        var onCancel: (AiModelId) -> Unit = {}

        override fun start(id: AiModelId, allowMetered: Boolean) {
            calls += "start $id $allowMetered"
        }

        override fun retry(id: AiModelId) {
            calls += "retry $id"
        }

        override fun cancel(id: AiModelId): Job {
            calls += "cancel $id"
            state.update { it - id }
            onCancel(id)
            return stopped
        }

        override fun dismiss(id: AiModelId) {
            calls += "dismiss $id"
        }

        override fun isMetered() = false
    }

    private class FakeImports : ModelImports {
        override val state = MutableStateFlow<ImportState>(ImportState.Idle)
        val calls: MutableList<String> = Collections.synchronizedList(mutableListOf())
        override fun import(file: PlatformFile) {
            calls += "import"
        }

        override fun cancel() {
            calls += "cancel"
        }

        override fun dismissError() {
            calls += "dismiss"
        }
    }

    private class Nano(var status: EngineStatus) : SummaryEngine {
        var asked = 0

        /** Android answers once this is done. */
        var answer: CompletableJob = Job().apply { complete() }
        override val id = SummaryEngineId.Nano
        override val onDevice = true
        override suspend fun label() = "Gemini Nano"
        override suspend fun status(): EngineStatus {
            asked++
            answer.join()
            return status
        }
        override fun summarize(facts: DailyFacts): Flow<String> = flowOf()
        override fun generate(system: String, user: String): Flow<String> = flowOf()
    }

    private class Local(private val models: LocalModels) : SummaryEngine {
        override val id = SummaryEngineId.Local
        override val onDevice = true
        override suspend fun label() = "Local"
        override suspend fun status() = if (models.active() != null) EngineStatus.Ready else EngineStatus.NeedsSetup("")
        override suspend fun prepare() = models.start()
        override suspend fun runs(model: AiModelId) = models.active()?.id == model
        override suspend fun traits() = EngineTraits(waitsForTap = models.waitsForTap())
        override suspend fun userStarted() = models.userStarted()
        override fun summarize(facts: DailyFacts): Flow<String> = flowOf()
        override fun generate(system: String, user: String) = models.generate(system, user)
    }

    /** What one process on the phone has. */
    private inner class App(
        nanoStatus: EngineStatus = EngineStatus.Unavailable,
        device: DeviceSpecs = DeviceSpecs(7_760_000_000, runsLocalModels = true),
        exit: ExitKind = ExitKind.Crash,
    ) {
        val nano = Nano(nanoStatus)
        val health = ModelHealthStore(File(root, "health"), { _, _ -> exit }, versionCode = 1, pid = ++lastPid, now = { 0 })
        val runner = LocalModelRunner(runtime, scope, idle = Duration.INFINITE)
        val models = LocalModels(
            modelsDir = modelsDir,
            cacheDir = File(root, "cache"),
            dataStore = dataStore,
            health = health,
            notices = notices,
            runner = runner,
            oldFiles = ModelFileMigration(modelsDir, File(root, "cache"), dataStore, notices, device.runsLocalModels),
            moveSettings = {},
            nanoReady = { nano.status == EngineStatus.Ready },
            runsLocalModels = device.runsLocalModels,
        )
        val engines = listOf(nano, Local(models))
        val order = listOf(SummaryEngineId.Nano, SummaryEngineId.Local)
        val picker = DefaultModelPickerActions(
            models = models,
            health = health,
            downloads = downloads,
            imports = imports,
            settings = DataStoreAiSettings(dataStore),
            engines = engines,
            device = device,
            scope = scope,
            order = order,
        )

        suspend fun tiles() = picker.tiles.first { !it.asking }.list
        suspend fun tile(id: AiModelId) = tiles().first { it.id == id }
        suspend fun awaitTile(id: AiModelId, predicate: (ModelTile) -> Boolean) =
            picker.tiles.first { tiles -> tiles.list.any { it.id == id && predicate(it) } }.list.first { it.id == id }

        suspend fun awaitState(id: AiModelId, state: TileState) = awaitTile(id) { it.state == state }
        suspend fun inUse() = tiles().filter { it.inUse }.map { it.id }
    }

    private fun put(id: AiModelId) = File(modelsDir, "catalog/${ModelCatalog.spec(id)!!.fileName}").apply {
        parentFile.mkdirs()
        writeText("x")
    }

    private suspend fun putOwn(name: String = "my-model.litertlm") = File(modelsDir, name).apply {
        parentFile.mkdirs()
        writeText("xyz")
        dataStore.aiOwnModelFile.set(name)
    }

    private suspend fun App.install(id: AiModelId, mode: RunMode = startingHealth(id).mode) {
        if (id == AiModelId.Own) putOwn() else put(id)
        health.passed(id, mode)
    }

    private suspend fun pick(id: AiModelId) = dataStore.aiModel.set(id.name)

    // Tiles

    @Test
    fun `nothing set up shows three tiles and recommends by memory`() = test {
        val tiles = App().tiles()
        assertEquals(listOf(AiModelId.Qwen3, AiModelId.Qwen3Light, AiModelId.Own), tiles.map { it.id })
        assertEquals(setOf<TileState>(TileState.NotSetUp), tiles.map { it.state }.toSet())
        assertEquals(listOf(977184032L, 343490560L, null), tiles.map { it.sizeBytes })
        assertEquals(listOf(AiModelId.Qwen3), tiles.filter { it.recommended }.map { it.id })
        assertEquals(emptyList(), tiles.filter { it.mayNotRun || it.inUse })

        val small = App(device = DeviceSpecs(3_000_000_000, runsLocalModels = true)).tiles()
        assertEquals(listOf(AiModelId.Qwen3Light), small.filter { it.recommended }.map { it.id })
        assertEquals(listOf(AiModelId.Qwen3, AiModelId.Qwen3Light), small.filter { it.mayNotRun }.map { it.id })
    }

    @Test
    fun `settings restored on a new phone without the model files count as not set up`() = test {
        listOf(AiModelId.Qwen3, AiModelId.Own).forEach { picked ->
            // Android backs the settings up, but neither the files nor what is known about them
            pick(picked)
            dataStore.aiOwnModelFile.set("my-model.litertlm")
            val app = App()
            assertEquals(setOf<TileState>(TileState.NotSetUp), app.tiles().map { it.state }.toSet())
            assertEquals(emptyList(), app.inUse())
            assertEquals("", dataStore.aiModel.get())
            assertEquals(emptyList(), notices.pending.first())
        }
    }

    @Test
    fun `Nano tile only on phones that have it`() = test {
        assertEquals(AiModelId.Qwen3, App().tiles().first().id)

        val ready = App(EngineStatus.Ready)
        val nano = ready.tiles().first()
        assertEquals(AiModelId.Nano to TileState.Ready(slower = false), nano.id to nano.state)
        assertTrue(nano.inUse && nano.recommended)
        assertEquals(1, ready.nano.asked)

        val setup = App(EngineStatus.NeedsSetup("")).tiles().first()
        assertEquals(TileState.SettingUp(downloading = false) to false, setup.state to setup.inUse)
        val downloading = App(EngineStatus.NeedsSetup("", downloading = true)).tiles().first()
        assertEquals(TileState.SettingUp(downloading = true), downloading.state)
    }

    @Test
    fun `file tiles don't wait for Nano`() = test {
        val app = App(EngineStatus.Ready)
        app.nano.answer = Job()
        val first = app.picker.tiles.first()
        assertEquals(listOf(AiModelId.Qwen3, AiModelId.Qwen3Light, AiModelId.Own) to true, first.list.map { it.id } to first.asking)
        app.nano.answer.complete()
        assertEquals(AiModelId.Nano, app.tiles().first().id)
    }

    @Test
    fun `opening the page again asks Nano again, and shows the last answer until then`() = test {
        val app = App(EngineStatus.NeedsSetup("", downloading = true))
        app.tiles()
        app.nano.status = EngineStatus.Ready
        app.nano.answer = Job()
        assertEquals(TileState.SettingUp(downloading = true), app.tile(AiModelId.Nano).state)
        app.nano.answer.complete()
        app.awaitState(AiModelId.Nano, TileState.Ready(slower = false))
    }

    @Test
    fun `changes on the page don't ask Android about Nano again`() = test {
        val app = App(EngineStatus.Ready)
        val seen = Collections.synchronizedList(mutableListOf<TileState>())
        val page = launch(Dispatchers.IO) { app.picker.tiles.collect { tiles -> seen += tiles.list.first { it.id == AiModelId.Qwen3 }.state } }
        repeat(3) { n ->
            downloads.state.value = mapOf(AiModelId.Qwen3 to DownloadState.Running(n.toLong(), 10))
            withContext(Dispatchers.IO) { while (TileState.Downloading(n.toLong(), 10) !in seen) kotlinx.coroutines.yield() }
        }
        page.cancelAndJoin()
        assertEquals(1, app.nano.asked)
    }

    @Test
    fun `32-bit phones show Unsupported for all three file tiles`() = test {
        val tiles = App(device = DeviceSpecs(8_000_000_000, runsLocalModels = false)).tiles()
        assertEquals(List(3) { TileState.Unsupported }, tiles.map { it.state })
        assertEquals(emptyList(), tiles.filter { it.recommended })
    }

    @Test
    fun `picked model is in use, and Nano goes before an unpicked file`() = test {
        val app = App(EngineStatus.Ready)
        app.install(AiModelId.Qwen3Light)
        assertEquals(listOf(AiModelId.Nano), app.inUse())
        app.picker.use(AiModelId.Qwen3Light)
        assertEquals(listOf(AiModelId.Qwen3Light), app.inUse())
        app.picker.use(AiModelId.Nano)
        assertEquals(listOf(AiModelId.Nano), app.inUse())
        assertEquals(emptyList(), loads)
    }

    @Test
    fun `switching to Nano unloads the model`() = test {
        val app = App(EngineStatus.Ready)
        app.runner.setBackground(false)
        app.install(AiModelId.Qwen3Light)
        app.picker.use(AiModelId.Qwen3Light)
        app.models.generate("", "").toList()
        assertEquals(0, closes)
        app.picker.use(AiModelId.Nano)
        assertEquals(1, closes)
        assertEquals(listOf(AiModelId.Nano), app.inUse())
    }

    @Test
    fun `switching to Nano waits for the running answer`() = test {
        val app = App(EngineStatus.Ready)
        app.runner.setBackground(false)
        app.install(AiModelId.Qwen3Light)
        app.picker.use(AiModelId.Qwen3Light)
        val started = CompletableDeferred<Unit>()
        val finish = CompletableDeferred<Unit>()
        reply = { flow { emit("a"); started.complete(Unit); finish.await(); emit("b") } }
        val answer = async { app.models.generate("", "").toList() }
        started.await()

        val use = launch { app.picker.use(AiModelId.Nano) }
        app.awaitTile(AiModelId.Nano) { it.busy }
        assertEquals(0, closes)
        finish.complete(Unit)
        assertEquals(listOf("a", "b"), answer.await())
        use.join()
        assertEquals(1, closes)
    }

    @Test
    fun `slower mode only shows for a model that starts in fast mode`() = test {
        val app = App()
        app.install(AiModelId.Qwen3, RunMode.Slow)
        app.install(AiModelId.Qwen3Light)
        app.install(AiModelId.Own)
        assertEquals(listOf(true, false, false).map { TileState.Ready(it) }, app.tiles().map { it.state })
        assertEquals("My Model" to 3L, app.tile(AiModelId.Own).run { name to sizeBytes })
    }

    @Test
    fun `download states reach their tile`() = test {
        val app = App()
        listOf(
            DownloadState.WaitingForWifi to TileState.WaitingForWifi,
            DownloadState.Running(3, 10) to TileState.Downloading(3, 10),
            DownloadState.Checking to TileState.Checking,
            DownloadState.Failed(DownloadError.Unavailable) to TileState.Failed(DownloadError.Unavailable),
        ).forEach { (from, to) ->
            downloads.state.value = mapOf(AiModelId.Qwen3Light to from)
            assertEquals(to, app.tile(AiModelId.Qwen3Light).state)
        }
        assertEquals(TileState.NotSetUp, app.tile(AiModelId.Qwen3).state)
    }

    // Own file

    @Test
    fun `an import shows copying, checking, then ready on the own tile`() = test {
        val app = App()
        downloads.state.value = mapOf(AiModelId.Qwen3 to DownloadState.Running(1, 10))
        imports.state.value = ImportState.Copying("m.litertlm", 2, 5)
        assertEquals(TileState.Downloading(2, 5), app.tile(AiModelId.Own).state)
        assertEquals(TileState.Downloading(1, 10), app.tile(AiModelId.Qwen3).state)
        imports.state.value = ImportState.Checking("m.litertlm")
        assertEquals(TileState.Checking, app.tile(AiModelId.Own).state)
        app.install(AiModelId.Own)
        imports.state.value = ImportState.Idle
        assertEquals(TileState.Ready(slower = false) to true, app.tile(AiModelId.Own).run { state to inUse })
    }

    @Test
    fun `replacing the own file keeps the old one until the new one passes`() = test {
        val app = App()
        app.install(AiModelId.Own)
        imports.state.value = ImportState.Checking("new.litertlm")
        assertEquals(TileState.Checking to true, app.tile(AiModelId.Own).run { state to inUse })
        imports.state.value = ImportState.Failed(ImportError.NotAModel)
        assertEquals(TileState.ImportFailed(ImportError.NotAModel) to true, app.tile(AiModelId.Own).run { state to inUse })
        app.picker.dismissError(AiModelId.Own)
        assertEquals(listOf("dismiss"), imports.calls)
        imports.state.value = ImportState.Idle
        assertEquals("My Model", app.tile(AiModelId.Own).name)
    }

    @Test
    fun `a cancelled import is stopping until the importer is done`() = test {
        val app = App()
        imports.state.value = ImportState.Checking("m.litertlm")
        app.picker.cancel(AiModelId.Own)
        app.awaitState(AiModelId.Own, TileState.Stopping)
        assertEquals(listOf("cancel"), imports.calls)
        imports.state.value = ImportState.Idle
        app.awaitState(AiModelId.Own, TileState.NotSetUp)
    }

    // Removing

    @Test
    fun `removing the model in use shows the next one as in use`() = test {
        val app = App()
        app.install(AiModelId.Qwen3)
        app.install(AiModelId.Qwen3Light)
        app.picker.use(AiModelId.Qwen3)
        app.picker.remove(AiModelId.Qwen3)
        assertEquals(listOf(AiModelId.Qwen3Light), app.inUse())
        assertEquals(TileState.NotSetUp, app.tile(AiModelId.Qwen3).state)
        app.picker.remove(AiModelId.Qwen3Light)
        assertEquals(emptyList(), app.inUse())
    }

    @Test
    fun `an open page follows a removal`() = test {
        val app = App()
        put(AiModelId.Qwen3)
        val gone = CompletableDeferred<Unit>()
        val shown = CompletableDeferred<Unit>()
        val page = launch(Dispatchers.IO) {
            app.picker.tiles.collect { tiles ->
                val state = tiles.list.first { it.id == AiModelId.Qwen3 }.state
                if (state is TileState.NeedsCheck) shown.complete(Unit)
                if (state == TileState.NotSetUp) gone.complete(Unit)
            }
        }
        shown.await()
        app.models.remove(AiModelId.Qwen3)
        gone.await()
        page.cancelAndJoin()
    }

    @Test
    fun `removal goes on after its caller is gone`() = test {
        val app = App()
        app.install(AiModelId.Qwen3)
        app.models.start()
        val answering = CompletableDeferred<Unit>()
        val gate = CompletableDeferred<Unit>()
        launch { app.runner.whileUnloaded { answering.complete(Unit); gate.await() } }
        answering.await()
        val page = launch(start = CoroutineStart.UNDISPATCHED) { app.picker.remove(AiModelId.Qwen3) }
        page.cancelAndJoin()
        gate.complete(Unit)
        app.awaitState(AiModelId.Qwen3, TileState.NotSetUp)
    }

    @Test
    fun `removing and picking show that they wait for the running answer`() = test {
        val app = App()
        app.install(AiModelId.Qwen3)
        app.models.start()
        val actions = listOf<suspend () -> Unit>({ app.picker.use(AiModelId.Qwen3) }, { app.picker.remove(AiModelId.Qwen3) })
        actions.forEach { action ->
            val answering = CompletableDeferred<Unit>()
            val gate = CompletableDeferred<Unit>()
            launch { app.runner.whileUnloaded { answering.complete(Unit); gate.await() } }
            answering.await()
            launch(start = CoroutineStart.UNDISPATCHED) { action() }
            app.awaitTile(AiModelId.Qwen3) { it.busy && it.state == TileState.Ready(false) }
            gate.complete(Unit)
            app.awaitTile(AiModelId.Qwen3) { !it.busy }
        }
        assertEquals(TileState.NotSetUp, app.tile(AiModelId.Qwen3).state)
    }

    @Test
    fun `removing also ends a leftover download job, so it can't come back`() = test {
        val app = App()
        app.install(AiModelId.Qwen3)
        // The job restarted after a crash and waits for Wi-Fi, but the file is already here
        downloads.state.value = mapOf(AiModelId.Qwen3 to DownloadState.WaitingForWifi)
        assertEquals(TileState.Ready(slower = false), app.tile(AiModelId.Qwen3).state)
        app.picker.remove(AiModelId.Qwen3)
        assertEquals(listOf("cancel Qwen3"), downloads.calls)
        assertEquals(TileState.NotSetUp, app.tile(AiModelId.Qwen3).state)
    }

    // Cancelling a download

    @Test
    fun `a cancelled download is stopping until its files are gone`() = test {
        val app = App()
        val file = put(AiModelId.Qwen3)
        downloads.state.value = mapOf(AiModelId.Qwen3 to DownloadState.Checking)
        downloads.stopped = Job()
        app.picker.cancel(AiModelId.Qwen3)
        app.awaitState(AiModelId.Qwen3, TileState.Stopping)
        assertEquals(emptyMap(), downloads.state.value)
        file.delete()
        downloads.stopped.complete()
        app.awaitState(AiModelId.Qwen3, TileState.NotSetUp)
    }

    // Checks after a crash

    @Test
    fun `crash in the check asks for slower mode, which then puts the model in use`() = test {
        put(AiModelId.Qwen3)
        App().run { models.start(); health.begin(AiModelId.Qwen3, RunMode.Fast, Stage.Check) }

        val app = App()
        // The download job restarts by itself and has nothing to do
        downloads.state.value = mapOf(AiModelId.Qwen3 to DownloadState.Running(0, 10))
        assertEquals(TileState.NeedsCheck(crashed = true), app.tile(AiModelId.Qwen3).state)

        app.picker.check(AiModelId.Qwen3, RunMode.Slow)
        assertEquals(listOf(RunMode.Slow), loads)
        assertEquals(TileState.Ready(slower = true) to true, app.tile(AiModelId.Qwen3).run { state to inUse })
        assertEquals("Qwen3", dataStore.aiModel.get())
    }

    @Test
    fun `picking a model after a crashed import brings automatic AI back`() = test {
        App().run { models.start(); health.begin(AiModelId.Own, RunMode.Slow, Stage.Check, newFile = true) }

        val app = App(EngineStatus.Ready)
        val ai = DefaultAiText(app.engines, null, DataStoreAiSettings(dataStore), app.order)
        assertNull(ai.engineFor(AiFeature.SuggestedListMoods))
        app.picker.use(AiModelId.Nano)
        assertEquals("Gemini Nano", ai.engineFor(AiFeature.SuggestedListMoods)?.label)
    }

    @Test
    fun `a check the user starts ends the wait before it runs, and a new crash sets it again`() = test {
        put(AiModelId.Qwen3)
        App().run { models.start(); health.begin(AiModelId.Qwen3, RunMode.Fast, Stage.Check) }

        val app = App()
        assertTrue(app.models.waitsForTap())
        var waitedDuringCheck: Boolean? = null
        reply = { flow { waitedDuringCheck = app.health.waitsForTap.value; emit("ok") } }
        app.picker.check(AiModelId.Qwen3, RunMode.Slow)
        assertEquals(false, waitedDuringCheck)

        app.health.begin(AiModelId.Qwen3, RunMode.Slow, Stage.Check)
        assertTrue(App().models.waitsForTap())
    }

    @Test
    fun `a check that Android stopped asks for a plain check`() = test {
        put(AiModelId.Qwen3)
        App().run { models.start(); health.begin(AiModelId.Qwen3, RunMode.Fast, Stage.Check) }
        assertEquals(TileState.NeedsCheck(crashed = false), App(exit = ExitKind.LowMemory).tile(AiModelId.Qwen3).state)
        assertEquals(TileState.NotSetUp, App().tile(AiModelId.Qwen3Light).state)
    }

    @Test
    fun `turned off model can be tried again`() = test {
        App().install(AiModelId.Qwen3Light)
        App().run { models.start(); health.begin(AiModelId.Qwen3Light, RunMode.Slow, Stage.Use) }
        val app = App()
        assertEquals(TileState.TurnedOff to false, app.tile(AiModelId.Qwen3Light).run { state to inUse })
        app.picker.check(AiModelId.Qwen3Light, RunMode.Slow)
        assertEquals(TileState.Ready(slower = false), app.tile(AiModelId.Qwen3Light).state)
    }

    @Test
    fun `first check goes on in slower mode when fast mode doesn't start`() = test {
        val app = App()
        put(AiModelId.Qwen3)
        reply = { if (it == RunMode.Fast) flow { throw IOException("no GPU") } else flowOf("ok") }
        app.picker.check(AiModelId.Qwen3, RunMode.Fast)
        assertEquals(listOf(RunMode.Fast, RunMode.Slow), loads)
        assertEquals(TileState.Ready(slower = true), app.tile(AiModelId.Qwen3).state)
    }

    @Test
    fun `try fast mode again checks in fast mode`() = test {
        val app = App()
        app.install(AiModelId.Qwen3, RunMode.Slow)
        app.picker.check(AiModelId.Qwen3, RunMode.Fast)
        assertEquals(listOf(RunMode.Fast), loads)
        assertEquals(TileState.Ready(slower = false), app.tile(AiModelId.Qwen3).state)
    }

    @Test
    fun `failed fast mode leaves the model running in slower mode and says so`() = test {
        val app = App()
        app.install(AiModelId.Qwen3, RunMode.Slow)
        reply = { flow { throw IOException("no GPU") } }
        app.picker.check(AiModelId.Qwen3, RunMode.Fast)
        assertEquals(listOf(RunMode.Fast), loads)
        app.tile(AiModelId.Qwen3).run {
            assertEquals(TileState.Ready(slower = true), state)
            assertTrue(checkFailed && inUse)
        }
        app.picker.use(AiModelId.Qwen3)
        assertFalse(app.tile(AiModelId.Qwen3).checkFailed)
    }

    @Test
    fun `failed check keeps the file`() = test {
        val app = App()
        val file = put(AiModelId.Qwen3)
        reply = { flow { throw IOException("broken") } }
        app.picker.check(AiModelId.Qwen3, RunMode.Slow)
        app.tile(AiModelId.Qwen3).run { assertEquals(TileState.NeedsCheck(false) to true, state to checkFailed) }
        assertTrue(file.exists())
    }

    @Test
    fun `a check goes on without the page and can be cancelled when it is open again`() = test {
        val app = App()
        val file = put(AiModelId.Qwen3)
        downloads.onCancel = { file.delete() }
        val release = CompletableDeferred<Unit>()
        reply = {
            flow {
                try {
                    awaitCancellation()
                } finally {
                    // Native code only stops when it is ready to
                    withContext(NonCancellable) { release.await() }
                }
            }
        }
        val page = launch(start = CoroutineStart.UNDISPATCHED) { app.picker.check(AiModelId.Qwen3, RunMode.Fast) }
        page.cancelAndJoin()
        app.awaitState(AiModelId.Qwen3, TileState.Checking)
        withContext(Dispatchers.IO) { while (loads.isEmpty()) kotlinx.coroutines.yield() }

        app.picker.cancel(AiModelId.Qwen3)
        app.awaitState(AiModelId.Qwen3, TileState.Stopping)
        // Tapped twice
        app.picker.cancel(AiModelId.Qwen3)
        app.awaitState(AiModelId.Qwen3, TileState.Stopping)
        release.complete(Unit)
        app.awaitTile(AiModelId.Qwen3) { it.state == TileState.NeedsCheck(false) && !it.checkFailed }
        assertEquals(listOf(RunMode.Fast), loads)
        assertEquals(emptyList(), downloads.calls)
        assertTrue(file.exists())
    }

    @Test
    fun `cancelling right after a check failed keeps the file`() = test {
        val app = App()
        val file = put(AiModelId.Qwen3)
        downloads.onCancel = { file.delete() }
        reply = { flow { throw IOException("broken") } }
        app.picker.check(AiModelId.Qwen3, RunMode.Slow)
        app.picker.cancel(AiModelId.Qwen3)
        app.awaitTile(AiModelId.Qwen3) { it.state != TileState.Stopping && it.state != TileState.Checking }
        assertEquals(emptyList(), downloads.calls)
        assertTrue(file.exists())
        assertTrue(app.tile(AiModelId.Qwen3).checkFailed)
    }

    @Test
    fun `cancelling a download twice cancels it once`() = test {
        val app = App()
        downloads.state.value = mapOf(AiModelId.Qwen3 to DownloadState.Running(1, 10))
        downloads.stopped = Job()
        repeat(2) { app.picker.cancel(AiModelId.Qwen3) }
        withContext(Dispatchers.IO) { while (downloads.calls.isEmpty()) kotlinx.coroutines.yield() }
        downloads.stopped.complete()
        app.awaitState(AiModelId.Qwen3, TileState.NotSetUp)
        assertEquals(listOf("cancel Qwen3"), downloads.calls)
    }

    // Downloads

    @Test
    fun `downloads are passed on`() = test {
        val app = App()
        app.picker.download(AiModelId.Qwen3, allowMetered = true)
        app.picker.retry(AiModelId.Qwen3)
        app.picker.dismissError(AiModelId.Qwen3)
        assertEquals(listOf("start Qwen3 true", "retry Qwen3", "dismiss Qwen3"), downloads.calls)
    }

    @Test
    fun `unused files show their size until they are removed`() = test {
        modelsDir.mkdirs()
        File(modelsDir, "old.litertlm").writeText("12345")
        val unused = UnusedModelFiles(listOf(modelsDir), inUse = { emptySet() })
        assertEquals(5L, unused.bytes.first())
        unused.removeAll()
        assertEquals(0L, unused.bytes.first())
    }

    @Test
    fun `unused files are counted again when a model is imported, replaced or removed`() = test {
        val app = App()
        val old = putOwn("old.litertlm")
        app.models.start()
        val stray = File(modelsDir, "stray.litertlm").apply { writeText("12345") }
        val unused = UnusedModelFiles(listOf(modelsDir), app.models::filesInUse, app.models.fileChanges)
        val seen = Channel<Long>(Channel.UNLIMITED)
        val page = launch(Dispatchers.IO) { unused.bytes.collect { seen.send(it) } }
        assertEquals(5L, seen.receive())

        stray.delete()
        val staged = File(modelsDir, ".import/new.litertlm").apply { parentFile.mkdirs(); writeText("new") }
        app.models.install(staged)
        assertEquals(0L, seen.receive())
        assertFalse(old.exists())

        stray.writeText("123")
        app.models.remove(AiModelId.Own)
        assertEquals(3L, seen.receive())
        page.cancelAndJoin()
    }

    @Test
    fun `starting a download or an import ends the wait after a crash`() = test {
        val actions = listOf<DefaultModelPickerActions.() -> Unit>(
            { download(AiModelId.Qwen3Light, allowMetered = false) },
            { retry(AiModelId.Qwen3Light) },
            { import(PlatformFile(File("new.litertlm"))) },
        )
        actions.forEach { action ->
            App(exit = ExitKind.Other).health.run { settle(); begin(AiModelId.Own, RunMode.Slow, Stage.Check, newFile = true) }
            val app = App()
            assertTrue(app.models.waitsForTap())
            app.picker.action()
            app.health.waitsForTap.first { !it }
            // Waits until it is saved, too
            app.health.isTurnedOff(AiModelId.Own)
            assertFalse(App().models.waitsForTap())
        }
    }

    @Test
    fun `space on the phone is the download and the weight cache of its mode`() = test {
        val app = App()
        assertEquals(listOf(1_842_184_032L, 682_490_560L, null), app.tiles().map { it.spaceBytes })
        app.install(AiModelId.Qwen3, RunMode.Slow)
        assertEquals(1_951_184_032L, app.tile(AiModelId.Qwen3).spaceBytes)
    }
}
