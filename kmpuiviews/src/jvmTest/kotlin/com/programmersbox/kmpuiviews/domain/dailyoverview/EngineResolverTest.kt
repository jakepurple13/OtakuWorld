package com.programmersbox.kmpuiviews.domain.dailyoverview

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

class EngineResolverTest {
    private class Fake(
        override val id: SummaryEngineId,
        private val status: EngineStatus,
    ) : SummaryEngine {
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
        assertEquals(SummaryEngineId.Local, r.resolve(order).id)
    }

    @Test
    fun `falls back to Template when nothing is Ready`() = runTest {
        val r = resolver(Fake(SummaryEngineId.Nano, EngineStatus.NeedsSetup("download")))
        assertEquals(SummaryEngineId.Template, r.resolve(order).id)
    }

    @Test
    fun `engine that is not registered on this platform falls back to Template`() = runTest {
        val r = resolver()
        assertEquals(SummaryEngineId.Template, r.resolve(listOf(SummaryEngineId.Ollama)).id)
    }
}
