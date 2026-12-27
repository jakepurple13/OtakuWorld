package com.programmersbox.animeworldtv.ai

import com.programmersbox.kmpuiviews.domain.aimodel.AiModelId
import com.programmersbox.kmpuiviews.domain.aimodel.DeviceSpecs
import com.programmersbox.kmpuiviews.domain.aitext.AiFeature
import com.programmersbox.kmpuiviews.domain.aitext.AiTask
import com.programmersbox.kmpuiviews.domain.aitext.AiTextState
import com.programmersbox.kmpuiviews.domain.aitext.DefaultAiText
import com.programmersbox.kmpuiviews.domain.dailyoverview.DailyFacts
import com.programmersbox.kmpuiviews.domain.dailyoverview.EngineStatus
import com.programmersbox.kmpuiviews.domain.dailyoverview.SummaryEngine
import com.programmersbox.kmpuiviews.domain.dailyoverview.SummaryEngineId
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TvAiTest {

    private class Engine : SummaryEngine {
        val gate = CompletableDeferred<Unit>()
        var started = 0
        var stopped = 0
        override val id = SummaryEngineId.Local
        override val onDevice = true
        override suspend fun label() = "Model"
        override suspend fun status() = EngineStatus.Ready
        override fun summarize(facts: DailyFacts): Flow<String> = error("unused")
        override fun generate(system: String, user: String) = flow {
            started++
            try {
                emit("Three ")
                gate.await()
                emit("bullets")
            } finally {
                stopped++
            }
        }
    }

    private val engine = Engine()
    private val watching = MutableStateFlow(false)
    private var loads = 0
    private fun ai(memory: Long = 4_000_000_000, is64Bit: Boolean = true, load: () -> Unit = { loads++ }) =
        TvAi(DeviceSpecs(memory, is64Bit), load)

    private fun aiText(ai: TvAi = ai()) = DefaultAiText(listOf(QuietEngine(engine, ai, watching)), nanoTools = null)

    @Test
    fun which_tvs_run_ai() {
        assertTrue(ai(3_500_000_000).runs)
        assertEquals(1, loads)
        assertFalse(ai(3_499_999_999).runs)
        assertFalse(ai(is64Bit = false).runs)
        // Not even tried there
        assertEquals(1, loads)
        val broken = ai { throw UnsatisfiedLinkError() }
        assertTrue(broken.fits)
        assertFalse(broken.runs)
        assertEquals(null, runBlocking { aiText(broken).engineFor(AiFeature.Tldr) })
    }

    @Test
    fun the_larger_model_needs_a_larger_tv() {
        assertEquals(listOf(AiModelId.Nano, AiModelId.Qwen3Light), AiModelId.entries.filter(ai(6_999_999_999)::offers))
        assertEquals(listOf(AiModelId.Nano, AiModelId.Qwen3, AiModelId.Qwen3Light), AiModelId.entries.filter(ai(7_000_000_000)::offers))
    }

    @Test
    fun an_answer() = runBlocking {
        engine.gate.complete(Unit)
        assertEquals(listOf("Three ", "bullets"), withTimeout(5_000) { aiText().run(AiFeature.Tldr, "A long text").toList() })
    }

    @Test
    fun not_while_playing() = runBlocking {
        watching.value = true
        val text = aiText()
        val task = AiTask(text, this)
        assertFalse(task.start(AiFeature.Tldr, "A long text"))
        assertEquals(0, engine.started)

        watching.value = false
        withTimeout(5_000) {
            assertTrue(task.start(AiFeature.Tldr, "A long text"))
            task.state.first { it is AiTextState.Streaming }
            // An episode starts
            watching.value = true
            task.state.first { it is AiTextState.Error }
        }
        assertEquals(1, engine.stopped)
        assertEquals(null, text.engineFor(AiFeature.Tldr))
    }
}
