package com.programmersbox.kmpuiviews.domain.dailyoverview

import com.programmersbox.kmpuiviews.domain.aimodel.AiModelId
import com.programmersbox.kmpuiviews.testing.InMemoryAiSettings
import com.programmersbox.kmpuiviews.domain.updatecheck.UpdateUnit
import com.programmersbox.kmpuiviews.testing.createTestDataStoreHandling
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class GenerateDailySummaryTest {
    private class FakeEngine(
        override val id: SummaryEngineId = SummaryEngineId.Local,
        private val fail: Boolean = false,
        private var traits: EngineTraits = EngineTraits(),
    ) : SummaryEngine {
        var calls = 0
        var statusCalls = 0
        override suspend fun label() = id.name
        override val onDevice = true
        override suspend fun status(): EngineStatus {
            statusCalls++
            return EngineStatus.Ready
        }
        override suspend fun runs(model: AiModelId) = id == SummaryEngineId.Local && model == AiModelId.Qwen3
        override suspend fun traits() = traits
        override suspend fun userStarted() {
            traits = traits.copy(waitsForTap = false)
        }
        override fun generate(system: String, user: String): Flow<String> = error("unused")
        override fun summarize(facts: DailyFacts): Flow<String> = flow {
            calls++
            emit("Hello ")
            if (fail) error("boom")
            emit("world")
        }
    }

    private val day = LocalDate(2026, 11, 10)
    private val order = listOf(SummaryEngineId.Local)
    private val settings = DailyOverviewSettings(createTestDataStoreHandling(), platformOrder = order)
    private val template = TemplateEngine()

    private fun facts(date: LocalDate = day, reads: Int = 3) = DailyFacts(
        date = date,
        unit = UpdateUnit.Chapters,
        readCount = reads,
        titles = emptyList(),
        readsByHour = List(24) { 0 },
        updates = emptyList(),
        failedSources = emptyList(),
    )

    private fun resolver(engine: SummaryEngine) =
        EngineResolver(listOf(template, engine))

    private suspend fun run(engine: FakeEngine, facts: DailyFacts = facts(), bypass: Boolean = false) =
        generateDailySummary(facts, resolver(engine), settings, template, bypass)

    @Test
    fun `cache hit for the same date skips the engine`() = runTest {
        settings.cache(DailySummary(day, SummaryEngineId.Local, "Cached"))
        val engine = FakeEngine()
        assertEquals("Cached", run(engine).text)
        assertEquals(0, engine.calls)
    }

    @Test
    fun `a cache that may name a hidden title is not used`() = runTest {
        settings.cache(DailySummary(day, SummaryEngineId.Local, "Cached"))
        assertNull(settings.cachedFor(facts().copy(hidesTitles = true)))
        assertEquals("Hello world", run(FakeEngine(), facts().copy(hidesTitles = true)).text)
    }

    @Test
    fun `cache for another date is ignored`() = runTest {
        settings.cache(DailySummary(LocalDate(2026, 11, 9), SummaryEngineId.Local, "Stale"))
        val engine = FakeEngine()
        assertEquals("Hello world", run(engine).text)
        assertEquals(1, engine.calls)
        assertEquals(day, settings.cached()?.date)
    }

    @Test
    fun `bypassCache reruns the engine and re-caches`() = runTest {
        settings.cache(DailySummary(day, SummaryEngineId.Local, "Old"))
        val engine = FakeEngine()
        assertEquals("Hello world", run(engine, bypass = true).text)
        assertEquals("Hello world", settings.cached()?.text)
    }

    @Test
    fun `quiet day returns template text without the engine or cache`() = runTest {
        val engine = FakeEngine()
        val result = run(engine, facts(reads = 0))
        assertEquals(SummaryEngineId.Template, result.engine)
        assertEquals(0, engine.calls)
        assertNull(settings.cached())
    }

    @Test
    fun `quiet day and cache hit never resolve the engine`() = runTest {
        val engine = FakeEngine()
        run(engine, facts(reads = 0))
        settings.cache(DailySummary(day, SummaryEngineId.Local, "Cached"))
        run(engine)
        assertEquals(0, engine.statusCalls)
    }

    @Test
    fun `engine failure returns template text and caches nothing`() = runTest {
        val result = run(FakeEngine(fail = true))
        assertEquals(SummaryEngineId.Template, result.engine)
        assertNull(settings.cached())
    }

    @Test
    fun `daily overview is numbers only for a model that failed the fact check`() = runTest {
        val engine = FakeEngine(traits = EngineTraits(factsChecked = false))
        // Not even a tap makes it state facts
        listOf(false, true).forEach { tapped ->
            assertEquals(SummaryEngineId.Template, run(engine, bypass = tapped).engine)
        }
        assertEquals(0, engine.calls)
        assertNull(settings.cached())
    }

    @Test
    fun `daily overview is numbers only while waiting for a tap`() = runTest {
        val engine = FakeEngine(traits = EngineTraits(waitsForTap = true))
        assertEquals(SummaryEngineId.Template, run(engine).engine)
        assertEquals(0, engine.calls)
        assertNull(settings.cached())

        assertEquals("Hello world", run(engine, bypass = true).text)
        assertEquals("Hello world", settings.cached()?.text)
    }

    @Test
    fun `daily overview uses the picked model file before Nano`() = runTest {
        val resolver = EngineResolver(listOf(template, FakeEngine(SummaryEngineId.Nano), FakeEngine()))
        suspend fun engine(picked: AiModelId?) = DailyOverviewSettings(
            createTestDataStoreHandling(),
            InMemoryAiSettings(pickedModel = picked),
            listOf(SummaryEngineId.Nano, SummaryEngineId.Local),
        ).engine(resolver).id
        assertEquals(SummaryEngineId.Local, engine(AiModelId.Qwen3))
        assertEquals(SummaryEngineId.Nano, engine(AiModelId.Own))
        assertEquals(SummaryEngineId.Nano, engine(null))
    }

    @Test
    fun `Template resolution is not cached`() = runTest {
        val settings = DailyOverviewSettings(createTestDataStoreHandling(), InMemoryAiSettings(enabled = false), order)
        val engine = FakeEngine()
        val summary = generateDailySummary(facts(), resolver(engine), settings, template, bypassCache = false)
        assertEquals(SummaryEngineId.Template, summary.engine)
        assertEquals(0, engine.calls)
        assertNull(settings.cached())
    }

    @Test
    fun `cached ai summary is ignored once ai is off`() = runTest {
        val handling = createTestDataStoreHandling()
        val off = DailyOverviewSettings(handling, InMemoryAiSettings(enabled = false), order)
        off.cache(DailySummary(day, SummaryEngineId.Local, "AI text"))
        val engine = FakeEngine()
        val summary = generateDailySummary(facts(), resolver(engine), off, template, bypassCache = false)
        assertEquals(SummaryEngineId.Template, summary.engine)
        assertEquals(0, engine.calls)
    }

    @Test
    fun `cached numbers only summary is still used with ai off`() = runTest {
        val handling = createTestDataStoreHandling()
        val off = DailyOverviewSettings(handling, InMemoryAiSettings(enabled = false), order)
        off.cache(DailySummary(day, SummaryEngineId.Template, "Cached numbers"))
        assertEquals("Cached numbers", generateDailySummary(facts(), resolver(FakeEngine()), off, template, false).text)
    }
}
