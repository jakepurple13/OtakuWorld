package com.programmersbox.kmpuiviews.presentation.dailyoverview

import com.programmersbox.kmpuiviews.testing.clearAndJoin
import androidx.lifecycle.ViewModelStore
import com.programmersbox.kmpuiviews.domain.dailyoverview.DailyFacts
import com.programmersbox.kmpuiviews.domain.dailyoverview.DailyOverviewSettings
import com.programmersbox.kmpuiviews.domain.dailyoverview.EngineResolver
import com.programmersbox.kmpuiviews.domain.dailyoverview.EngineStatus
import com.programmersbox.kmpuiviews.domain.dailyoverview.SummaryEngine
import com.programmersbox.kmpuiviews.domain.dailyoverview.SummaryEngineChoice
import com.programmersbox.kmpuiviews.domain.dailyoverview.SummaryEngineId
import com.programmersbox.kmpuiviews.domain.dailyoverview.TemplateEngine
import com.programmersbox.kmpuiviews.presentation.dailyoverview.settings.DailyOverviewSettingsViewModel
import com.programmersbox.kmpuiviews.presentation.dailyoverview.settings.SampleFacts
import com.programmersbox.kmpuiviews.testing.FakeKmpGenericInfo
import com.programmersbox.kmpuiviews.testing.createTestDataStoreHandling
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class DailyOverviewSettingsViewModelTest {

    /** [label] mirrors the real engines' card label; [shortName] is what settings rows show. */
    private class FakeEngine(
        override val id: SummaryEngineId,
        private val shortName: String,
        @Volatile var status: EngineStatus = EngineStatus.Ready,
        private val throws: Boolean = false,
        private val gate: CompletableDeferred<Unit>? = null,
    ) : SummaryEngine {
        @Volatile
        var received: DailyFacts? = null
        override suspend fun label() = "$shortName · on device"
        override suspend fun shortName() = shortName
        override val onDevice = true
        override suspend fun status(): EngineStatus = if (throws) error("model dir missing") else status
        override fun generate(system: String, user: String): Flow<String> = error("unused")
        override fun summarize(facts: DailyFacts): Flow<String> {
            received = facts
            return flow {
                gate?.await()
                emit("Sample ")
                emit("text")
            }
        }
    }

    private val viewModelStore = ViewModelStore()
    private lateinit var settings: DailyOverviewSettings

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(Dispatchers.Default)
        // The engines here are Android's
        settings = DailyOverviewSettings(
            createTestDataStoreHandling(),
            platformOrder = listOf(SummaryEngineId.Nano, SummaryEngineId.Local),
        )
    }

    @AfterTest
    fun tearDown() {
        viewModelStore.clearAndJoin()
        Dispatchers.resetMain()
    }

    private suspend fun await(condition: () -> Boolean) {
        withContext(Dispatchers.Default.limitedParallelism(1)) {
            withTimeout(5_000) { while (!condition()) delay(10) }
        }
    }

    private fun viewModel(vararg engines: SummaryEngine): DailyOverviewSettingsViewModel {
        val resolver = EngineResolver(
            listOf(TemplateEngine()) + engines,
            listOf(SummaryEngineId.Nano, SummaryEngineId.Local),
        )
        return DailyOverviewSettingsViewModel(settings, resolver, FakeKmpGenericInfo())
            .also { viewModelStore.put("vm", it) }
    }

    @Test
    fun `resolvedLabel reads Automatic · Gemma 4 E2B when Gemma ready`() = runTest {
        val vm = viewModel(
            FakeEngine(SummaryEngineId.Nano, "Gemini Nano", EngineStatus.Unavailable),
            FakeEngine(SummaryEngineId.Local, "Gemma 4 E2B"),
        )
        await { vm.ui.value?.resolvedLabel == "Automatic · Gemma 4 E2B" }
        assertEquals(
            listOf(SummaryEngineId.Nano, SummaryEngineId.Local, SummaryEngineId.Template),
            vm.ui.value?.engines?.map { it.id },
        )
    }

    @Test
    fun `resolvedLabel appends (not ready) when explicit choice is not Ready`() = runTest {
        settings.setEngine(SummaryEngineChoice.Gemma)
        val vm = viewModel(
            FakeEngine(SummaryEngineId.Local, "Gemma", EngineStatus.NeedsSetup("Download a model")),
        )
        await { vm.ui.value?.resolvedLabel == "Gemma on this phone (not ready)" }
    }

    @Test
    fun `runTest streams from the chosen engine using sample facts`() = runTest {
        val gemma = FakeEngine(SummaryEngineId.Local, "Gemma 4 E2B")
        val vm = viewModel(gemma)
        vm.choose(SummaryEngineChoice.Gemma)
        await { vm.ui.value?.prefs?.engine == SummaryEngineChoice.Gemma }
        vm.runTest()
        await { vm.test.value is SummaryState.Done }
        val done = vm.test.value as SummaryState.Done
        assertEquals("Sample text", done.text)
        assertEquals(SummaryEngineId.Local, done.engine)
        assertEquals(SampleFacts.create(FakeKmpGenericInfo().updateUnit), gemma.received)
    }

    @Test
    fun `test card stays Loading until the first non-empty chunk`() = runTest {
        val gate = CompletableDeferred<Unit>()
        val gemma = FakeEngine(SummaryEngineId.Local, "Gemma 4 E2B", gate = gate)
        val vm = viewModel(gemma)
        vm.choose(SummaryEngineChoice.Gemma)
        await { vm.ui.value?.prefs?.engine == SummaryEngineChoice.Gemma }
        vm.runTest()
        await { gemma.received != null }
        withContext(Dispatchers.Default) { delay(200) }
        assertEquals(SummaryState.Loading, vm.test.value)
        gate.complete(Unit)
        await { vm.test.value is SummaryState.Done }
        assertEquals("Sample text", (vm.test.value as SummaryState.Done).text)
    }

    @Test
    fun `refresh updates resolvedLabel after an engine becomes ready`() = runTest {
        val gemma = FakeEngine(SummaryEngineId.Local, "Gemma 4 E2B", EngineStatus.NeedsSetup("Download a model"))
        val vm = viewModel(gemma)
        await { vm.ui.value?.resolvedLabel == "Automatic · Numbers only" }
        gemma.status = EngineStatus.Ready
        vm.refresh()
        await { vm.ui.value?.resolvedLabel == "Automatic · Gemma 4 E2B" }
    }

    @Test
    fun `an engine whose status throws reads as needing setup and does not break the page`() = runTest {
        val vm = viewModel(FakeEngine(SummaryEngineId.Local, "Gemma 4 E2B", throws = true))
        await { vm.ui.value?.engines?.isNotEmpty() == true }
        val gemma = vm.ui.value!!.engines.first { it.id == SummaryEngineId.Local }
        assertTrue(gemma.status is EngineStatus.NeedsSetup)
        assertEquals("Automatic · Numbers only", vm.ui.value?.resolvedLabel)

        vm.choose(SummaryEngineChoice.Gemma)
        await { vm.ui.value?.prefs?.engine == SummaryEngineChoice.Gemma }
        vm.runTest()
        await { vm.test.value is SummaryState.Done }
        assertEquals(SummaryEngineId.Template, (vm.test.value as SummaryState.Done).engine)
    }

    @Test
    fun `setTime stores minutes of day`() = runTest {
        val vm = viewModel()
        vm.setTime(615)
        await { vm.ui.value?.prefs?.minuteOfDay == 615 }
        assertEquals(615, settings.prefs.first().minuteOfDay)
    }
}
