package com.programmersbox.kmpuiviews.domain.aitext

import com.programmersbox.kmpuiviews.domain.aimodel.AiModelId
import com.programmersbox.kmpuiviews.domain.dailyoverview.DailyFacts
import com.programmersbox.telemetry.events.AiTaskRun
import com.programmersbox.kmpuiviews.testing.FakeAnalytics
import com.programmersbox.kmpuiviews.domain.dailyoverview.EngineStatus
import com.programmersbox.kmpuiviews.domain.dailyoverview.EngineTraits
import com.programmersbox.kmpuiviews.domain.dailyoverview.PromptStyle
import com.programmersbox.kmpuiviews.domain.dailyoverview.SummaryEngine
import com.programmersbox.kmpuiviews.domain.dailyoverview.SummaryEngineId
import com.programmersbox.kmpuiviews.domain.dailyoverview.TemplateEngine
import com.programmersbox.kmpuiviews.domain.updatecheck.UpdateUnit
import com.programmersbox.kmpuiviews.testing.InMemoryAiSettings
import kotlinx.coroutines.CompletableDeferred
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.flow.transformWhile
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DefaultAiTextTest {
    private class FakeEngine(
        override val id: SummaryEngineId,
        var status: EngineStatus = EngineStatus.Ready,
        override val onDevice: Boolean = true,
        private val deltas: List<String> = listOf("generated"),
        traits: EngineTraits = EngineTraits(),
        private val running: AiModelId? = AiModelId.Qwen3.takeIf { id == SummaryEngineId.Local },
    ) : SummaryEngine {
        private val traits = MutableStateFlow(traits)
        var statusCalls = 0
        var generateCalls = 0
        var asked: Pair<String, String>? = null
        var collectThread: String? = null
        var statusThread: String? = null
        override suspend fun label() = id.name
        override suspend fun status(): EngineStatus {
            statusCalls++
            statusThread = Thread.currentThread().name
            return status
        }
        override suspend fun runs(model: AiModelId) = model == running
        override suspend fun traits() = traits.value

        /** Ends with the wait, so a flow over it can end too. */
        override val waiting = this.traits.map { it.waitsForTap }.transformWhile { emit(it); it }
        override suspend fun userStarted() {
            traits.update { it.copy(waitsForTap = false) }
        }
        override fun summarize(facts: DailyFacts): Flow<String> = flowOf()
        override fun generate(system: String, user: String): Flow<String> {
            generateCalls++
            asked = system to user
            return flow {
                collectThread = Thread.currentThread().name
                deltas.forEach { emit(it) }
            }
        }
    }

    private class FakeNanoTools(var ready: Boolean = true) : NanoTools {
        val tasks = mutableListOf<NanoTask>()
        override suspend fun isReady(task: NanoTask, inputLength: Int) = ready
        override fun run(task: NanoTask, input: String): Flow<String> {
            tasks += task
            return flowOf("nano-out")
        }
    }

    private val order = listOf(SummaryEngineId.Nano, SummaryEngineId.Local)

    private val analytics = FakeAnalytics()

    private fun aiText(vararg engines: SummaryEngine, tools: NanoTools? = null) =
        DefaultAiText(listOf<SummaryEngine>(TemplateEngine()) + engines, tools, order = order, analytics = analytics)

    private class FailingEngine(override val id: SummaryEngineId) : SummaryEngine {
        override val onDevice = true
        override suspend fun label() = id.name
        override suspend fun status() = EngineStatus.Ready
        override fun summarize(facts: DailyFacts): Flow<String> = flowOf()
        override fun generate(system: String, user: String): Flow<String> = flow { error("secret prompt https://x") }
    }

    @Test
    fun `nano ready uses nano`() = runTest {
        val ai = aiText(FakeEngine(SummaryEngineId.Nano), FakeEngine(SummaryEngineId.Local))
        assertEquals("Nano", ai.engineFor(AiFeature.Tldr)?.label)
    }

    @Test
    fun `nano unavailable falls back to gemma`() = runTest {
        val ai = aiText(FakeEngine(SummaryEngineId.Nano, EngineStatus.Unavailable), FakeEngine(SummaryEngineId.Local))
        assertEquals("Local", ai.engineFor(AiFeature.Tldr)?.label)
    }

    @Test
    fun `nothing ready returns null`() = runTest {
        val ai = aiText(
            FakeEngine(SummaryEngineId.Nano, EngineStatus.Unavailable),
            FakeEngine(SummaryEngineId.Local, EngineStatus.NeedsSetup("x")),
        )
        assertNull(ai.engineFor(AiFeature.Tldr))
    }

    @Test
    fun `template is never chosen`() = runTest {
        val ai = aiText(
            FakeEngine(SummaryEngineId.Nano, EngineStatus.Unavailable),
            FakeEngine(SummaryEngineId.Local, EngineStatus.Unavailable),
        )
        assertNull(ai.engineFor(AiFeature.Recap))
    }

    private fun gated(settings: InMemoryAiSettings, vararg engines: SummaryEngine) =
        DefaultAiText(listOf<SummaryEngine>(TemplateEngine()) + engines, null, settings = settings, order = order)

    @Test
    fun `disabled feature has no engine`() = runTest {
        val settings = InMemoryAiSettings(disabled = setOf(AiToggle.Tldr))
        val ai = gated(settings, FakeEngine(SummaryEngineId.Nano))
        assertNull(ai.engineFor(AiFeature.Tldr))
        assertEquals("Nano", ai.engineFor(AiFeature.Recap)?.label)
        assertFailsWith<IllegalStateException> { ai.run(AiFeature.Tldr, "x").toList() }
        settings.setFeatureEnabled(AiToggle.Tldr, true)
        assertEquals("Nano", ai.engineFor(AiFeature.Tldr)?.label)
    }

    @Test
    fun `availability follows a switch flipped while a screen is open`() = runTest {
        val settings = InMemoryAiSettings()
        val ai = gated(settings, FakeEngine(SummaryEngineId.Nano))
        val seen = Channel<AiEngineInfo?>(Channel.UNLIMITED)
        backgroundScope.launch(Dispatchers.Default) {
            ai.availability(AiFeature.Tldr, retry = 50.milliseconds).collect { seen.send(it) }
        }
        suspend fun next() = withContext(Dispatchers.Default) { withTimeout(5_000) { seen.receive() } }
        assertEquals("Nano", next()?.label)
        settings.setFeatureEnabled(AiToggle.Tldr, false)
        assertNull(next())
        settings.setFeatureEnabled(AiToggle.Tldr, true)
        var back = next()
        while (back == null) back = next()
        assertEquals("Nano", back.label)
    }

    @Test
    fun `master off means no engine even for sample`() = runTest {
        val ai = gated(InMemoryAiSettings(enabled = false), FakeEngine(SummaryEngineId.Nano))
        assertNull(ai.engineFor(AiFeature.TrySample))
        assertNull(ai.engineFor(AiFeature.Recap))
    }

    @Test
    fun `sample ignores feature toggles`() = runTest {
        val ai = gated(InMemoryAiSettings(disabled = AiToggle.entries.toSet()), FakeEngine(SummaryEngineId.Nano))
        assertEquals("Nano", ai.engineFor(AiFeature.TrySample)?.label)
    }

    @Test
    fun `picked model file on desktop still uses ollama`() = runTest {
        val ai = DefaultAiText(
            listOf(TemplateEngine(), FakeEngine(SummaryEngineId.Ollama)),
            null,
            InMemoryAiSettings(pickedModel = AiModelId.Qwen3),
            order = listOf(SummaryEngineId.Ollama),
        )
        assertEquals("Ollama", ai.engineFor(AiFeature.TrySample)?.label)
    }

    @Test
    fun `picked local model runs before Nano`() = runTest {
        val local = FakeEngine(SummaryEngineId.Local)
        val ai = gated(InMemoryAiSettings(pickedModel = AiModelId.Qwen3), FakeEngine(SummaryEngineId.Nano), local)
        assertEquals("Local", ai.engineFor(AiFeature.Tldr)?.label)
        local.status = EngineStatus.NeedsSetup("x")
        assertEquals("Nano", ai.engineFor(AiFeature.Tldr)?.label)
    }

    @Test
    fun `picked model that can't run does not skip Nano`() = runTest {
        val own = FakeEngine(SummaryEngineId.Local, running = AiModelId.Own)
        val ai = gated(InMemoryAiSettings(pickedModel = AiModelId.Qwen3), FakeEngine(SummaryEngineId.Nano), own)
        assertEquals("Nano", ai.engineFor(AiFeature.Tldr)?.label)
    }

    @Test
    fun `long text skips Nano and uses the local model`() = runTest {
        val ai = gated(
            InMemoryAiSettings(pickedModel = AiModelId.Nano),
            FakeEngine(SummaryEngineId.Nano),
            FakeEngine(SummaryEngineId.Local),
        )
        assertEquals("Nano", ai.engineFor(AiFeature.Proofread, 10)?.label)
        assertEquals("Local", ai.engineFor(AiFeature.Proofread, AiTextPrompts.NANO_TEXT_LIMIT + 1)?.label)
    }

    @Test
    fun `update summary is hidden for a model that failed the fact check`() = runTest {
        val local = FakeEngine(SummaryEngineId.Local, traits = EngineTraits(factsChecked = false))
        val ai = gated(InMemoryAiSettings(pickedModel = AiModelId.Qwen3), FakeEngine(SummaryEngineId.Nano), local)
        assertNull(ai.engineFor(AiFeature.UpdateSummary))
        assertFailsWith<IllegalStateException> { ai.run(AiFeature.UpdateSummary, listOf(UpdateLine("a", "a", UpdateUnit.Chapters))).toList() }
        assertEquals("Local", ai.engineFor(AiFeature.Tldr)?.label)
        assertEquals("Local", ai.engineFor(AiFeature.SuggestedListMoods)?.label)
    }

    /** Settings that never change, so availability ends when it stops asking. */
    private fun fixed(picked: AiModelId?) = object : AiSettings by AlwaysOnAiSettings {
        override val pickedModel = flowOf(picked)
    }

    @Test
    fun `availability stops asking when only another model could help`() = runBlocking {
        val local = FakeEngine(SummaryEngineId.Local, traits = EngineTraits(factsChecked = false))
        val ai = DefaultAiText(listOf(TemplateEngine(), local), null, settings = fixed(AiModelId.Qwen3), order = order)
        val seen = withTimeout(5_000) { ai.availability(AiFeature.UpdateSummary, retry = 10.milliseconds).toList() }
        assertEquals(listOf<AiEngineInfo?>(null), seen)
    }

    @Test
    fun `availability asks again when another model is picked`() = runBlocking {
        val settings = InMemoryAiSettings(pickedModel = AiModelId.Qwen3)
        val local = FakeEngine(SummaryEngineId.Local, traits = EngineTraits(factsChecked = false))
        val ai = gated(settings, FakeEngine(SummaryEngineId.Nano), local)
        withTimeout(5_000) {
            // Only the pick can bring the second answer
            ai.availability(AiFeature.UpdateSummary, retry = 1.days).first {
                if (it == null) settings.setPickedModel(AiModelId.Nano)
                it?.label == "Nano"
            }
        }
        Unit
    }

    @Test
    fun `availability keeps asking for a picked Nano while a model without facts stands in`() = runBlocking {
        val nano = FakeEngine(SummaryEngineId.Nano, EngineStatus.NeedsSetup("download"))
        val local = FakeEngine(SummaryEngineId.Local, traits = EngineTraits(factsChecked = false))
        val ai = DefaultAiText(listOf(TemplateEngine(), nano, local), null, settings = fixed(AiModelId.Nano), order = order)
        val last = withTimeout(5_000) {
            ai.availability(AiFeature.UpdateSummary, retry = 10.milliseconds)
                .onEach { nano.status = EngineStatus.Ready }
                .toList().last()
        }
        assertEquals("Nano", last?.label)
    }

    @Test
    fun `automatic features wait for a tap after a crash`() = runTest {
        val ai = aiText(FakeEngine(SummaryEngineId.Local, traits = EngineTraits(waitsForTap = true)))
        assertNull(ai.engineFor(AiFeature.UpdateSummary))
        assertNull(ai.engineFor(AiFeature.SuggestedListMoods))
        assertEquals("Local", ai.engineFor(AiFeature.Tldr)?.label)
    }

    @Test
    fun `automatic features wait even when Nano took over`() = runTest {
        val local = FakeEngine(SummaryEngineId.Local, EngineStatus.NeedsSetup("off"), traits = EngineTraits(waitsForTap = true))
        val ai = aiText(FakeEngine(SummaryEngineId.Nano), local)
        assertNull(ai.engineFor(AiFeature.UpdateSummary))
        ai.run(AiFeature.Tldr, "x").toList()
        assertEquals("Nano", ai.engineFor(AiFeature.UpdateSummary)?.label)
    }

    @Test
    fun `a tapped feature ends the wait`() = runTest {
        val ai = aiText(FakeEngine(SummaryEngineId.Local, traits = EngineTraits(waitsForTap = true)))
        // Asking what is available is not a tap
        ai.engineFor(AiFeature.Tldr)
        runCatching { ai.run(AiFeature.UpdateSummary, listOf(UpdateLine("a", "a", UpdateUnit.Chapters))).toList() }
        assertNull(ai.engineFor(AiFeature.UpdateSummary))
        ai.run(AiFeature.Tldr, "x").toList()
        assertEquals("Local", ai.engineFor(AiFeature.UpdateSummary)?.label)
    }

    private val visible = MutableStateFlow(true)

    /** What automatic features get to see, on the test's clock. */
    private fun TestScope.automatic(settings: AiSettings, vararg engines: SummaryEngine): Pair<DefaultAiText, List<AutomaticAi>> {
        val ai = DefaultAiText(
            listOf<SummaryEngine>(TemplateEngine()) + engines, null, settings, order, io = StandardTestDispatcher(testScheduler),
        )
        val seen = mutableListOf<AutomaticAi>()
        backgroundScope.launch { ai.automatic(AiFeature.UpdateSummary, visible).toList(seen) }
        runCurrent()
        return ai to seen
    }

    private fun crashed() = FakeEngine(SummaryEngineId.Local, EngineStatus.NeedsSetup("off"), traits = EngineTraits(waitsForTap = true))

    @Test
    fun `an automatic feature says that only a tap is missing`() = runTest {
        val nano = FakeEngine(SummaryEngineId.Nano)
        val (ai, seen) = automatic(InMemoryAiSettings(), nano, crashed())
        assertEquals(listOf<AutomaticAi>(AutomaticAi.WaitsForTap), seen)
        advanceTimeBy(10.minutes)
        assertEquals(1, nano.statusCalls)

        ai.userStarted()
        runCurrent()
        assertEquals(listOf(AutomaticAi.WaitsForTap, AutomaticAi.Ready), seen)
    }

    @Test
    fun `availability asks no engine during the wait and goes on after it`() = runTest {
        val nano = FakeEngine(SummaryEngineId.Nano)
        val ai = DefaultAiText(listOf(TemplateEngine(), nano, crashed()), null, order = order, io = StandardTestDispatcher(testScheduler))
        val seen = mutableListOf<AiEngineInfo?>()
        backgroundScope.launch { ai.availability(AiFeature.UpdateSummary).toList(seen) }
        advanceTimeBy(10.minutes)
        assertEquals(listOf<AiEngineInfo?>(null), seen)
        assertEquals(0, nano.statusCalls)

        ai.run(AiFeature.Tldr, "x").toList()
        runCurrent()
        assertEquals("Nano", seen.last()?.label)
    }

    @Test
    fun `no tap is missing when the feature couldn't run anyway`() = runTest {
        fun off(settings: AiSettings, vararg engines: SummaryEngine) =
            assertEquals(listOf<AutomaticAi>(AutomaticAi.Off), automatic(settings, *engines).second.distinct())
        off(InMemoryAiSettings(enabled = false), FakeEngine(SummaryEngineId.Nano), crashed())
        off(InMemoryAiSettings(disabled = setOf(AiToggle.UpdateSummary)), FakeEngine(SummaryEngineId.Nano), crashed())
        off(InMemoryAiSettings(), crashed())
        off(InMemoryAiSettings(), FakeEngine(SummaryEngineId.Local, traits = EngineTraits(factsChecked = false, waitsForTap = true)))
    }

    @Test
    fun `polling asks once per round, and not while the screen is out of sight`() = runTest {
        val nano = FakeEngine(SummaryEngineId.Nano, EngineStatus.NeedsSetup("download"))
        val (_, seen) = automatic(InMemoryAiSettings(pickedModel = AiModelId.Nano), nano)
        advanceTimeBy(5.seconds)
        assertEquals(3, nano.statusCalls)

        visible.value = false
        advanceTimeBy(10.minutes)
        assertEquals(3, nano.statusCalls)

        nano.status = EngineStatus.Ready
        visible.value = true
        runCurrent()
        assertEquals(4, nano.statusCalls)
        assertEquals(AutomaticAi.Ready, seen.last())
    }

    @Test
    fun `a switch turned off out of sight still counts`() = runTest {
        visible.value = false
        val settings = InMemoryAiSettings()
        val (_, seen) = automatic(settings, FakeEngine(SummaryEngineId.Nano))
        assertEquals(AutomaticAi.Ready, seen.last())
        settings.setEnabled(false)
        runCurrent()
        assertEquals(AutomaticAi.Off, seen.last())
    }

    @Test
    fun `template in order is ignored`() = runTest {
        val ai = DefaultAiText(
            listOf(TemplateEngine()),
            nanoTools = null,
            order = listOf(SummaryEngineId.Template),
        )
        assertNull(ai.engineFor(AiFeature.Tldr))
    }

    @Test
    fun `availability is re-checked per call`() = runTest {
        val nano = FakeEngine(SummaryEngineId.Nano, EngineStatus.NeedsSetup("download"))
        val ai = aiText(nano)
        assertNull(ai.engineFor(AiFeature.Tldr))
        nano.status = EngineStatus.Ready
        assertEquals("Nano", ai.engineFor(AiFeature.Tldr)?.label)
    }

    @Test
    fun `long proofread skips nano`() = runTest {
        val ai = aiText(FakeEngine(SummaryEngineId.Nano), FakeEngine(SummaryEngineId.Local))
        assertEquals("Local", ai.engineFor(AiFeature.Proofread, AiTextPrompts.NANO_TEXT_LIMIT + 1)?.label)
    }

    @Test
    fun `long tldr input may still use nano`() = runTest {
        val ai = aiText(FakeEngine(SummaryEngineId.Nano), FakeEngine(SummaryEngineId.Local))
        assertEquals("Nano", ai.engineFor(AiFeature.Tldr, AiTextPrompts.NANO_TEXT_LIMIT + 1)?.label)
    }

    @Test
    fun `rewrite passes its style to nano tools`() = runTest {
        val tools = FakeNanoTools()
        aiText(FakeEngine(SummaryEngineId.Nano), tools = tools).run(AiFeature.Rewrite(RewriteStyle.Emojify), "hi").toList()
        assertEquals(listOf<NanoTask>(NanoTask.Rewrite(RewriteStyle.Emojify)), tools.tasks)
    }

    @Test
    fun `features without a nano task use the prompt api on nano`() = runTest {
        val nano = FakeEngine(SummaryEngineId.Nano)
        val tools = FakeNanoTools()
        aiText(nano, tools = tools).run(AiFeature.Recap, "x").toList()
        assertTrue(tools.tasks.isEmpty())
        assertEquals(1, nano.generateCalls)
    }

    @Test
    fun `long proofread with only nano returns null`() = runTest {
        val ai = aiText(FakeEngine(SummaryEngineId.Nano))
        assertNull(ai.engineFor(AiFeature.Proofread, AiTextPrompts.NANO_TEXT_LIMIT + 1))
    }

    @Test
    fun `nano tools used when ready`() = runTest {
        val nano = FakeEngine(SummaryEngineId.Nano)
        val tools = FakeNanoTools()
        val ai = aiText(nano, tools = tools)
        assertEquals(listOf("nano-out"), ai.run(AiFeature.Tldr, "x").toList())
        assertEquals(listOf<NanoTask>(NanoTask.Summarize), tools.tasks)
        assertEquals(0, nano.generateCalls)
    }

    @Test
    fun `nano without ready tools uses generate`() = runTest {
        val nano = FakeEngine(SummaryEngineId.Nano)
        val ai = aiText(nano, tools = FakeNanoTools(ready = false))
        assertEquals(listOf("generated"), ai.run(AiFeature.Tldr, "x").toList())
        assertEquals(1, nano.generateCalls)
    }

    @Test
    fun `no engine ready makes the flow throw on collect`() = runTest {
        val ai = aiText(FakeEngine(SummaryEngineId.Nano, EngineStatus.Unavailable))
        val flow = ai.run(AiFeature.Tldr, "x")
        assertFailsWith<IllegalStateException> { flow.toList() }
    }

    @Test
    fun `generation runs off the collector thread`() = runTest {
        val gemma = FakeEngine(SummaryEngineId.Local)
        val ai = aiText(gemma)
        val testThread = Thread.currentThread().name
        ai.run(AiFeature.Tldr, "x").toList()
        assertNotEquals(testThread, gemma.collectThread)
        assertTrue(gemma.collectThread!!.startsWith("DefaultDispatcher"))
    }

    @Test
    fun `engineFor status check runs off the caller thread`() = runTest {
        val gemma = FakeEngine(SummaryEngineId.Local)
        val ai = aiText(gemma)
        val testThread = Thread.currentThread().name
        ai.engineFor(AiFeature.Tldr)
        assertNotEquals(testThread, gemma.statusThread)
        assertTrue(gemma.statusThread!!.startsWith("DefaultDispatcher"))
    }

    /** Holds the first generation until the other one has arrived, then records the peak overlap. */
    private class GatedEngine(private val otherArrived: CompletableDeferred<Unit>) : SummaryEngine {
        override val id = SummaryEngineId.Local
        override val onDevice = true
        val active = AtomicInteger()
        val maxActive = AtomicInteger()
        val starts = AtomicInteger()
        override suspend fun label() = id.name
        override suspend fun status() = EngineStatus.Ready
        override fun summarize(facts: DailyFacts): Flow<String> = flowOf()
        override fun generate(system: String, user: String): Flow<String> = flow {
            maxActive.accumulateAndGet(active.incrementAndGet(), ::maxOf)
            if (starts.incrementAndGet() == 1) otherArrived.await() else otherArrived.complete(Unit)
            emit(user)
            active.decrementAndGet()
        }
    }

    /** Signals when a second caller asks for the lock, i.e. it is waiting behind the first. */
    private class LockWatcher(private val onSecondLock: () -> Unit, private val inner: Mutex = Mutex()) : Mutex by inner {
        private val locks = AtomicInteger()
        override suspend fun lock(owner: Any?) {
            if (locks.incrementAndGet() == 2) onSecondLock()
            inner.lock(owner)
        }
    }

    @Test
    fun `concurrent generations never overlap`() = runTest {
        val otherArrived = CompletableDeferred<Unit>()
        val engine = GatedEngine(otherArrived)
        val ai = DefaultAiText(
            listOf(TemplateEngine(), engine),
            nanoTools = null,
            order = order,
            generationLock = LockWatcher({ otherArrived.complete(Unit) }),
        )
        val tldr = async { ai.run(AiFeature.Tldr, "a").toList() }
        val names = async { ai.run(AiFeature.ListNames, listOf("b")).toList() }
        tldr.await()
        names.await()
        assertEquals(2, engine.starts.get())
        assertEquals(1, engine.maxActive.get())
    }

    @Test
    fun `recap stays available with the reader switch off`() = runTest {
        val ai = gated(InMemoryAiSettings(disabled = setOf(AiToggle.ChapterRecap)), FakeEngine(SummaryEngineId.Nano))
        assertEquals("Nano", ai.engineFor(AiFeature.Recap)?.label)
    }

    @Test
    fun `ai_task logs success with feature and engine`() = runTest {
        aiText(FakeEngine(SummaryEngineId.Local)).run(AiFeature.Tldr, "text").toList()
        val event = analytics.events.single() as AiTaskRun
        assertEquals(listOf("tldr", "local", AiTaskRun.SUCCESS), listOf(event.feature, event.engine, event.outcome))
    }

    @Test
    fun `ai_task logs error without the message`() = runTest {
        runCatching { aiText(FailingEngine(SummaryEngineId.Local)).run(AiFeature.Tldr, "text").toList() }
        val event = analytics.events.single() as AiTaskRun
        assertEquals(AiTaskRun.ERROR, event.outcome)
        assertTrue(event.params.values.none { "secret" in it.toString() })
    }

    @Test
    fun `ai_task logs unavailable when no engine is ready`() = runTest {
        runCatching { aiText(FakeEngine(SummaryEngineId.Local, EngineStatus.Unavailable)).run(AiFeature.Tldr, "text").toList() }
        assertEquals(AiTaskRun.UNAVAILABLE, (analytics.events.single() as AiTaskRun).outcome)
    }

    @Test
    fun `feature telemetry names are explicit, not class names`() {
        val names = listOf(
            AiFeature.Recap, AiFeature.Tldr, AiFeature.Proofread, AiFeature.ListNames, AiFeature.ListDescription,
            AiFeature.TrySample, AiFeature.UpdateSummary, AiFeature.SearchKeywords, AiFeature.MoodTags, AiFeature.ExplainError,
        ).map { it.telemetryName }
        assertEquals(
            listOf("recap", "tldr", "proofread", "list_names", "list_description", "try_sample", "update_summary", "search_keywords", "mood_tags", "explain_error"),
            names,
        )
    }

    @Test
    fun `the prompt follows the engine that answers, not the picked one`() = runTest {
        val nano = FakeEngine(SummaryEngineId.Nano, status = EngineStatus.NeedsSetup("x"))
        val local = FakeEngine(SummaryEngineId.Local, traits = EngineTraits(PromptStyle.Small))
        val input = MoodInput("T", "D", listOf("dark"))

        aiText(nano, local).run(AiFeature.MoodTags, input).toList()

        assertEquals(
            AiFeature.MoodTags.systemFor(PromptStyle.Small) to
                    AiFeature.MoodTags.userPromptFor(PromptStyle.Small, input, AiFeature.MoodTags.prepare(input)),
            local.asked,
        )
        assertNull(nano.asked)
    }
}
