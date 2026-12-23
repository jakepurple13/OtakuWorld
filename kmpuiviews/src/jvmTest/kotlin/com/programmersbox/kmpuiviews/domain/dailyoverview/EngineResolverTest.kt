package com.programmersbox.kmpuiviews.domain.dailyoverview

import com.programmersbox.kmpuiviews.domain.aimodel.AiModelId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

class EngineResolverTest {
    private class Fake(
        override val id: SummaryEngineId,
        private val status: EngineStatus,
        private val running: AiModelId? = null,
        private val onPrepare: () -> Unit = {},
    ) : SummaryEngine {
        override suspend fun prepare() = onPrepare()
        override suspend fun runs(model: AiModelId) = model == running
        override suspend fun label() = id.name
        override val onDevice = true
        override suspend fun status() = status
        override fun generate(system: String, user: String): Flow<String> = error("unused")
        override fun summarize(facts: DailyFacts): Flow<String> = flowOf(id.name)
    }

    private val order = listOf(SummaryEngineId.Nano, SummaryEngineId.Local)

    private fun resolver(vararg engines: SummaryEngine) =
        EngineResolver(listOf(TemplateEngine()) + engines)

    @Test
    fun `picks first Ready in order`() = runTest {
        val r = resolver(
            Fake(SummaryEngineId.Nano, EngineStatus.Unavailable),
            Fake(SummaryEngineId.Local, EngineStatus.Ready),
        )
        assertEquals(SummaryEngineId.Local, r.resolve(order) { null }.id)
    }

    @Test
    fun `falls back to Template when nothing is Ready`() = runTest {
        val r = resolver(Fake(SummaryEngineId.Nano, EngineStatus.NeedsSetup("download")))
        assertEquals(SummaryEngineId.Template, r.resolve(order) { null }.id)
    }

    @Test
    fun `picked model goes before Nano only when it is the one that would run`() = runTest {
        val nano = Fake(SummaryEngineId.Nano, EngineStatus.Ready)
        val r = resolver(nano, Fake(SummaryEngineId.Local, EngineStatus.Ready, running = AiModelId.Own))
        assertEquals(SummaryEngineId.Local, r.resolve(order) { AiModelId.Own }.id)
        // Own would answer for a missing Qwen3, and Nano comes before Own
        assertEquals(SummaryEngineId.Nano, r.resolve(order) { AiModelId.Qwen3 }.id)
    }

    @Test
    fun `the pick is read after the engines are prepared`() = runTest {
        var picked = AiModelId.Qwen3
        val r = resolver(
            Fake(SummaryEngineId.Nano, EngineStatus.Ready),
            Fake(SummaryEngineId.Local, EngineStatus.Ready, running = AiModelId.Own, onPrepare = { picked = AiModelId.Own }),
        )
        assertEquals(SummaryEngineId.Local, r.resolve(order) { picked }.id)
    }

    @Test
    fun `engine that is not registered on this platform falls back to Template`() = runTest {
        val r = resolver()
        assertEquals(SummaryEngineId.Template, r.resolve(listOf(SummaryEngineId.Ollama)) { null }.id)
    }
}
