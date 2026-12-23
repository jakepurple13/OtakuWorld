package com.programmersbox.kmpuiviews.presentation.settings.ai

import androidx.lifecycle.ViewModelStore
import com.programmersbox.kmpuiviews.domain.aimodel.AiModelId
import com.programmersbox.kmpuiviews.domain.aimodel.DownloadError
import com.programmersbox.kmpuiviews.domain.aimodel.ModelPickerActions
import com.programmersbox.kmpuiviews.domain.aimodel.ModelTile
import com.programmersbox.kmpuiviews.domain.aimodel.ModelTiles
import com.programmersbox.kmpuiviews.domain.aimodel.RunMode
import com.programmersbox.kmpuiviews.domain.aimodel.TileState
import com.programmersbox.kmpuiviews.domain.aimodel.UnusedModels
import com.programmersbox.kmpuiviews.domain.aitext.AiTextState
import com.programmersbox.kmpuiviews.domain.aitext.AiToggle
import com.programmersbox.kmpuiviews.domain.aitext.DefaultAiText
import com.programmersbox.kmpuiviews.domain.aitext.OllamaModels
import com.programmersbox.kmpuiviews.domain.aitext.OllamaModelsState
import com.programmersbox.kmpuiviews.domain.dailyoverview.DailyFacts
import io.github.vinceglb.filekit.PlatformFile
import kotlinx.coroutines.flow.MutableStateFlow
import com.programmersbox.kmpuiviews.domain.dailyoverview.EngineStatus
import com.programmersbox.kmpuiviews.domain.dailyoverview.SummaryEngine
import com.programmersbox.kmpuiviews.domain.dailyoverview.SummaryEngineId
import com.programmersbox.kmpuiviews.domain.dailyoverview.TemplateEngine
import com.programmersbox.kmpuiviews.testing.InMemoryAiSettings
import com.programmersbox.kmpuiviews.testing.clearAndJoin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class AiSettingsViewModelTest {
    private val viewModelStore = ViewModelStore()

    private class Engine(
        override val id: SummaryEngineId,
        var status: EngineStatus = EngineStatus.Ready,
    ) : SummaryEngine {
        override val onDevice = true
        override suspend fun label() = "${id.name} · on device"
        override suspend fun shortName() = id.name
        override suspend fun status() = status
        override suspend fun runs(model: AiModelId) = id == SummaryEngineId.Local
        override fun summarize(facts: DailyFacts): Flow<String> = flowOf()
        override fun generate(system: String, user: String): Flow<String> = flowOf("- sample")
    }

    private val order = listOf(SummaryEngineId.Nano, SummaryEngineId.Local)

    private fun viewModel(
        settings: InMemoryAiSettings = InMemoryAiSettings(),
        engines: List<SummaryEngine> = listOf(Engine(SummaryEngineId.Nano), Engine(SummaryEngineId.Local)),
        order: List<SummaryEngineId> = this.order,
        picker: ModelPickerActions? = null,
        unused: UnusedModels? = null,
        ollama: OllamaModels? = null,
    ): AiSettingsViewModel {
        val all = listOf<SummaryEngine>(TemplateEngine()) + engines
        return AiSettingsViewModel(
            settings = settings,
            aiText = DefaultAiText(all, null, settings = settings, order = order),
            picker = picker,
            unused = unused,
            ollama = ollama,
        ).also { viewModelStore.put(System.identityHashCode(it).toString(), it) }
    }

    private suspend fun <T> StateFlow<T>.await(predicate: (T) -> Boolean): T =
        withContext(Dispatchers.Default) { withTimeout(5_000) { first(predicate) } }

    @BeforeTest
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest
    fun tearDown() {
        viewModelStore.clearAndJoin()
        Dispatchers.resetMain()
    }

    private class FakeOllama : OllamaModels {
        override val state = MutableStateFlow<OllamaModelsState>(OllamaModelsState.Loading)
        var refreshes = 0

        /** An unreachable address: the probe never answers. */
        override suspend fun refresh() {
            refreshes++
            awaitCancellation()
        }

        override suspend fun select(name: String) {
            state.value = OllamaModelsState.Running("u", emptyList(), name)
        }
    }

    @Test
    fun `the page does not wait for Ollama or probe it a second time`() = runTest {
        var probes = 0
        val engine = object : SummaryEngine by Engine(SummaryEngineId.Ollama) {
            override suspend fun status(): EngineStatus {
                probes++
                return EngineStatus.Ready
            }
        }
        val ollama = FakeOllama()
        val vm = viewModel(engines = listOf(engine), order = listOf(SummaryEngineId.Ollama), ollama = ollama)

        vm.ui.await { it != null }
        vm.selectOllamaModel("llama3.2")

        assertEquals("llama3.2", (vm.ollamaState.value as OllamaModelsState.Running).selected)
        assertEquals(2, ollama.refreshes)
        assertEquals(0, probes)
    }

    @Test
    fun `toggles write settings`() = runTest {
        val settings = InMemoryAiSettings()
        val vm = viewModel(settings)
        vm.setFeature(AiToggle.Tldr, false)
        vm.setEnabled(false)
        val ui = vm.ui.await { it != null && !it.enabled }!!
        assertEquals(setOf(AiToggle.Tldr), ui.disabled)
    }

    @Test
    fun `sample ignores feature toggles`() = runTest {
        val vm = viewModel(InMemoryAiSettings(disabled = AiToggle.entries.toSet()))
        vm.trySample()
        val done = vm.sample.await { it is AiTextState.Done || it is AiTextState.Error }
        assertEquals("- sample", (done as AiTextState.Done).text)
    }

    @Test
    fun `sample with ai off shows an error`() = runTest {
        val vm = viewModel(InMemoryAiSettings(enabled = false))
        vm.trySample()
        vm.sample.await { it is AiTextState.Error }
    }

    internal class FakePicker(vararg tiles: ModelTile) : ModelPickerActions {
        override val tiles = MutableStateFlow(ModelTiles(tiles.toList()))
        var metered = false
        val calls = mutableListOf<String>()

        fun set(id: AiModelId, change: (ModelTile) -> ModelTile) =
            tiles.update { now -> now.copy(list = now.list.map { if (it.id == id) change(it) else it }) }

        override fun download(id: AiModelId, allowMetered: Boolean) {
            calls += "download $id $allowMetered"
        }

        override fun retry(id: AiModelId) {
            calls += "retry $id"
        }

        override fun cancel(id: AiModelId) {
            calls += "cancel $id"
        }

        override fun isMetered() = metered
        override suspend fun use(id: AiModelId) {
            calls += "use $id"
        }

        override suspend fun remove(id: AiModelId) {
            calls += "remove $id"
        }

        override suspend fun check(id: AiModelId, mode: RunMode) {
            calls += "check $id $mode"
        }

        override fun import(file: PlatformFile) {
            calls += "import ${file.file.name}"
        }

        override fun dismissError(id: AiModelId) {
            calls += "dismiss $id"
        }
    }

    private fun threeTiles() = arrayOf(
        modelTile(AiModelId.Qwen3, recommended = true),
        modelTile(AiModelId.Qwen3Light),
        modelTile(AiModelId.Own),
    )

    private suspend fun AiSettingsViewModel.picker(predicate: (ModelPickerUi) -> Boolean = { true }): ModelPickerUi =
        ui.await { it?.picker?.let(predicate) == true }!!.picker!!

    @Test
    fun `opens on the model in use, else the recommended one`() = runTest {
        assertEquals(AiModelId.Qwen3, viewModel(picker = FakePicker(*threeTiles())).picker().selected)

        val using = FakePicker(*threeTiles())
        using.set(AiModelId.Own) { it.copy(state = TileState.Ready(false), inUse = true) }
        assertEquals(AiModelId.Own, viewModel(picker = using).picker().selected)

        val neither = FakePicker(*threeTiles().map { it.copy(recommended = false) }.toTypedArray())
        assertEquals(AiModelId.Qwen3, viewModel(picker = neither).picker().selected)
    }

    @Test
    fun `tapping a tile only changes the panel`() = runTest {
        val picker = FakePicker(*threeTiles())
        val vm = viewModel(picker = picker)
        vm.picker()
        vm.selectTile(AiModelId.Qwen3Light)
        vm.picker { it.selected == AiModelId.Qwen3Light }
        assertEquals(emptyList(), picker.calls)
    }

    @Test
    fun `the panel stays on its tile when another model takes over`() = runTest {
        val picker = FakePicker(*threeTiles())
        picker.set(AiModelId.Qwen3) { it.copy(state = TileState.Ready(false), inUse = true) }
        val vm = viewModel(picker = picker)
        vm.picker()
        picker.set(AiModelId.Qwen3) { it.copy(state = TileState.NotSetUp, inUse = false) }
        picker.set(AiModelId.Qwen3Light) { it.copy(state = TileState.Ready(false), inUse = true) }
        assertEquals(AiModelId.Qwen3, vm.picker { ui -> ui.tiles[1].inUse }.selected)
    }

    @Test
    fun `metered download asks first, then starts`() = runTest {
        val picker = FakePicker(*threeTiles())
        val vm = viewModel(picker = picker)
        vm.onPanelAction(PanelAction.Download, AiModelId.Qwen3)
        assertEquals(listOf("download Qwen3 false"), picker.calls)
        assertNull(vm.askMetered.value)

        picker.metered = true
        picker.calls.clear()
        vm.onPanelAction(PanelAction.TryAgain, AiModelId.Qwen3Light)
        assertEquals(AiModelId.Qwen3Light, vm.askMetered.value)
        assertEquals(emptyList(), picker.calls)
        vm.answerMetered(allow = true)
        assertNull(vm.askMetered.value)

        vm.onPanelAction(PanelAction.Download, AiModelId.Qwen3)
        vm.answerMetered(allow = false)
        vm.onPanelAction(PanelAction.Download, AiModelId.Qwen3)
        vm.dismissMetered()
        assertEquals(listOf("download Qwen3Light true", "download Qwen3 false"), picker.calls)
        assertNull(vm.askMetered.value)
    }

    @Test
    fun `a lost connection is tried again without asking, on the terms it has`() = runTest {
        val picker = FakePicker(*threeTiles())
        // Also what Android says without a network
        picker.metered = true
        val vm = viewModel(picker = picker)
        val action = panelActions(modelTile(AiModelId.Qwen3, TileState.Failed(DownloadError.Network)), emptyList()).first()
        vm.onPanelAction(action, AiModelId.Qwen3)
        assertNull(vm.askMetered.value)
        assertEquals(listOf("retry Qwen3"), picker.calls)
    }

    @Test
    fun `the opened tile follows Nano until the user picks one`() = runTest {
        fun nano() = modelTile(AiModelId.Nano, inUse = true, recommended = true)
        val picker = FakePicker(*threeTiles())
        picker.tiles.update { it.copy(asking = true) }
        val vm = viewModel(picker = picker)
        assertEquals(AiModelId.Qwen3, vm.picker().selected)
        picker.tiles.value = ModelTiles(listOf(nano()) + threeTiles())
        assertEquals(AiModelId.Nano, vm.picker { it.tiles.size == 4 }.selected)

        val taps = listOf<AiSettingsViewModel.() -> Unit>(
            { selectTile(AiModelId.Qwen3) },
            { onPanelAction(PanelAction.Download, AiModelId.Qwen3) },
        )
        taps.forEach { tap ->
            val slow = FakePicker(*threeTiles())
            slow.tiles.update { it.copy(asking = true) }
            val tapped = viewModel(picker = slow)
            tapped.picker()
            tapped.tap()
            slow.tiles.value = ModelTiles(listOf(nano()) + threeTiles())
            assertEquals(AiModelId.Qwen3, tapped.picker { it.tiles.size == 4 }.selected)
        }
    }

    @Test
    fun `coming back to the page asks Nano once more`() = runTest {
        var asked = 0
        val fake = FakePicker(*threeTiles())
        val picker = object : ModelPickerActions by fake {
            override val tiles = fake.tiles.onStart { asked++ }
        }
        val vm = viewModel(picker = picker)
        repeat(3) { n ->
            // The page collects both while the app is in the foreground
            val page = launch(UnconfinedTestDispatcher(testScheduler)) {
                launch { vm.progress.collect {} }
                vm.ui.collect {}
            }
            assertEquals(n + 1, asked)
            page.cancelAndJoin()
        }
    }

    @Test
    fun `the set-up note only shows when the user can set up a model`() = runTest {
        suspend fun shows(picker: FakePicker) = viewModel(picker = picker).ui.await { it != null }!!.showsSetUpNote
        assertTrue(shows(FakePicker(*threeTiles())))
        assertFalse(shows(FakePicker(modelTile(AiModelId.Qwen3, TileState.Ready(false), inUse = true))))
        val unsupported = threeTiles().map { it.copy(state = TileState.Unsupported) }.toTypedArray()
        assertFalse(shows(FakePicker(*unsupported)))
        assertFalse(shows(FakePicker(modelTile(AiModelId.Nano, TileState.SettingUp(downloading = true)), *unsupported)))
        // Nano may turn out to be ready
        assertFalse(shows(FakePicker(*threeTiles()).apply { tiles.update { it.copy(asking = true) } }))
        assertFalse(viewModel().ui.await { it != null }!!.showsSetUpNote)
    }

    @Test
    fun `panel actions reach the picker`() = runTest {
        val picker = FakePicker(*threeTiles())
        val vm = viewModel(picker = picker)
        vm.onPanelAction(PanelAction.UseMobileData, AiModelId.Qwen3)
        vm.onPanelAction(PanelAction.Cancel, AiModelId.Qwen3)
        vm.onPanelAction(PanelAction.TestSlowerMode, AiModelId.Qwen3)
        vm.onPanelAction(PanelAction.CheckModel, AiModelId.Qwen3)
        vm.onPanelAction(PanelAction.CheckModel, AiModelId.Qwen3Light)
        vm.onPanelAction(PanelAction.TryFastMode, AiModelId.Qwen3)
        vm.onPanelAction(PanelAction.TryAgainAnyway, AiModelId.Qwen3)
        vm.onPanelAction(PanelAction.Use, AiModelId.Own)
        vm.onPanelAction(PanelAction.Remove, AiModelId.Own)
        vm.onPanelAction(PanelAction.Dismiss, AiModelId.Own)
        vm.importModel(PlatformFile(java.io.File("new.litertlm")))
        assertEquals(
            listOf(
                "download Qwen3 true", "cancel Qwen3", "check Qwen3 Slow", "check Qwen3 Fast", "check Qwen3Light Slow",
                "check Qwen3 Fast", "check Qwen3 Slow", "use Own", "remove Own", "dismiss Own", "import new.litertlm",
            ),
            picker.calls,
        )
    }

    @Test
    fun `getting Light shows its tile and downloads it`() = runTest {
        val picker = FakePicker(*threeTiles())
        val vm = viewModel(picker = picker)
        vm.picker()
        vm.onPanelAction(PanelAction.GetLight, AiModelId.Qwen3)
        vm.picker { it.selected == AiModelId.Qwen3Light }
        assertEquals(listOf("download Qwen3Light false"), picker.calls)
    }

    @Test
    fun `feature switches need a ready model`() = runTest {
        val settings = InMemoryAiSettings(disabled = setOf(AiToggle.Tldr))
        val picker = FakePicker(*threeTiles())
        val vm = viewModel(settings, picker = picker)
        assertFalse(vm.ui.await { it != null }!!.featuresReady)
        picker.set(AiModelId.Qwen3) { it.copy(state = TileState.Ready(false), inUse = true) }
        val ready = vm.ui.await { it?.featuresReady == true }!!
        assertEquals(setOf(AiToggle.Tldr), ready.disabled)
        // Desktop has no picker, and its switches never waited
        assertTrue(viewModel().ui.await { it != null }!!.featuresReady)
    }

    @Test
    fun `progress does not change the page`() = runTest {
        val picker = FakePicker(*threeTiles())
        val vm = viewModel(picker = picker)
        val pages = mutableListOf<AiSettingsUi>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.ui.collect { if (it != null) pages += it } }
        picker.set(AiModelId.Qwen3) { it.copy(state = TileState.Downloading(1, 10)) }
        vm.progress.await { it[AiModelId.Qwen3] == TileState.Downloading(1, 10) }
        picker.set(AiModelId.Qwen3) { it.copy(state = TileState.Downloading(2, 10)) }
        vm.progress.await { it[AiModelId.Qwen3] == TileState.Downloading(2, 10) }
        picker.set(AiModelId.Qwen3) { it.copy(state = TileState.Failed(DownloadError.NoSpace)) }
        vm.picker { it.tiles.first().state is TileState.Failed }
        assertEquals(3, pages.size)
    }

    @Test
    fun `trying another model clears the sample`() = runTest {
        val vm = viewModel(picker = FakePicker(*threeTiles()))
        vm.onPanelAction(PanelAction.TryIt, AiModelId.Qwen3)
        vm.sample.await { it is AiTextState.Done }
        vm.onPanelAction(PanelAction.Use, AiModelId.Qwen3Light)
        assertEquals(AiTextState.Idle, vm.sample.value)
    }

    @Test
    fun `unused files show without a picker, too`() = runTest {
        val unused = object : UnusedModels {
            override val bytes = MutableStateFlow(5L)
            override suspend fun removeAll() {
                bytes.value = 0
            }
        }
        val vm = viewModel(unused = unused)
        vm.ui.await { it?.unusedBytes == 5L }
        vm.removeUnused()
        vm.ui.await { it?.unusedBytes == 0L }
    }

    @Test
    fun `another model in use clears the sample`() = runTest {
        val picker = FakePicker(*threeTiles())
        picker.set(AiModelId.Own) { it.copy(name = "Old", sizeBytes = 5, state = TileState.Ready(false), inUse = true) }
        val vm = viewModel(picker = picker)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.ui.collect {} }
        suspend fun trySample() {
            vm.trySample()
            vm.sample.await { it is AiTextState.Done }
        }

        trySample()
        // The old file still answers while the new one is checked, and slower mode is the same model
        picker.set(AiModelId.Own) { it.copy(state = TileState.Checking) }
        picker.set(AiModelId.Own) { it.copy(state = TileState.Ready(true)) }
        picker.set(AiModelId.Qwen3) { it.copy(state = TileState.Downloading(1, 10)) }
        assertTrue(vm.sample.value is AiTextState.Done)

        picker.set(AiModelId.Own) { it.copy(name = "New", sizeBytes = 6) }
        assertEquals(AiTextState.Idle, vm.sample.value)

        trySample()
        picker.tiles.update { now -> now.copy(list = now.list.map { it.copy(inUse = it.id == AiModelId.Qwen3) }) }
        assertEquals(AiTextState.Idle, vm.sample.value)
    }

    @Test
    fun `summary counts the features the model can do`() = runTest {
        val all = AiToggle.entries.size
        val settings = InMemoryAiSettings(disabled = setOf(AiToggle.Tldr, AiToggle.UpdateSummary))
        suspend fun summary(picker: FakePicker?, ollama: OllamaModelsState? = null) =
            viewModel(settings, picker = picker).ui.await { it != null }!!.summary(ollama)

        assertEquals(AiSummary.NeedsModel, summary(FakePicker(*threeTiles())))
        fun using(id: AiModelId) = FakePicker(*threeTiles()).apply { set(id) { it.copy(state = TileState.Ready(false), inUse = true) } }
        assertEquals(AiSummary.Features(all - 2, all), summary(using(AiModelId.Own)))
        // Without the update summary and the daily overview, of which one is off
        assertEquals(AiSummary.Features(all - 3, all - 2), summary(using(AiModelId.Qwen3)))
        // Nano may turn out to be ready
        assertNull(summary(FakePicker(*threeTiles()).apply { tiles.update { it.copy(asking = true) } }))

        assertEquals(AiSummary.Features(all - 2, all), summary(null))
        assertNull(summary(null, OllamaModelsState.Loading))
        assertEquals(AiSummary.NeedsModel, summary(null, OllamaModelsState.NotRunning("u")))
        assertEquals(AiSummary.NeedsModel, summary(null, OllamaModelsState.Running("u", emptyList(), null)))
        assertEquals(AiSummary.Features(all - 2, all), summary(null, OllamaModelsState.Running("u", emptyList(), "m")))
        assertEquals(AiSummary.Off, viewModel(InMemoryAiSettings(enabled = false)).ui.await { it != null }!!.summary(null))
    }
}
