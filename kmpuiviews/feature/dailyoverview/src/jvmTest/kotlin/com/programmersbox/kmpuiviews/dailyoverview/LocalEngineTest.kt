package com.programmersbox.kmpuiviews.dailyoverview

import com.programmersbox.kmpuiviews.domain.aimodel.LlmRuntime
import com.programmersbox.kmpuiviews.domain.aimodel.LlmSession
import com.programmersbox.kmpuiviews.domain.aimodel.LocalModelRunner
import com.programmersbox.kmpuiviews.domain.dailyoverview.DailySummary
import com.programmersbox.kmpuiviews.domain.dailyoverview.EngineStatus
import com.programmersbox.kmpuiviews.domain.dailyoverview.SummaryEngineId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

class LocalEngineTest {
    private val modelsDir = createTempDirectory("models").toFile()
    private val opened = mutableListOf<Pair<File, Boolean>>()

    @AfterTest
    fun tearDown() {
        modelsDir.deleteRecursively()
    }

    private fun TestScope.engine(dir: File = modelsDir) = LocalEngine(
        dir,
        LocalModelRunner(
            object : LlmRuntime {
                override suspend fun open(file: File, fast: Boolean): LlmSession {
                    opened += file to fast
                    return object : LlmSession {
                        override fun generate(system: String, user: String): Flow<String> = flowOf(system, user)
                        override suspend fun close() = Unit
                    }
                }
            },
            backgroundScope,
        ),
    )

    private fun model(name: String, modified: Long) = File(modelsDir, name).apply {
        parentFile.mkdirs()
        writeText("x")
        setLastModified(modified)
    }

    @Test
    fun `no file asks for setup`() = runTest {
        assertIs<EngineStatus.NeedsSetup>(engine().status())
        assertIs<EngineStatus.NeedsSetup>(engine(File(modelsDir, "missing")).status())
        assertNull(engine().currentFile())
    }

    @Test
    fun `newest file is used`() = runTest {
        model("old.litertlm", 1_000)
        val newest = model("Qwen3-0.6B.litertlm", 3_000)
        model("older.litertlm", 2_000)
        model("newer.bin", 4_000)
        val engine = engine()

        assertEquals(EngineStatus.Ready, engine.status())
        assertEquals(newest, engine.currentFile())
        assertEquals("Qwen3 0.6B", engine.shortName())
        assertEquals(listOf("S", "U"), engine.generate("S", "U").toList())
        assertEquals(listOf(newest to false), opened)
    }

    @Test
    fun `files inside dot import are ignored`() = runTest {
        model(".import/half.litertlm", 1_000)

        assertIs<EngineStatus.NeedsSetup>(engine().status())
    }

    @Test
    fun `verify loads the given file in slower mode`() = runTest {
        model("current.litertlm", 1_000)
        val staged = model(".import/new.litertlm", 2_000)

        engine().verify(staged)

        assertEquals(listOf(staged to false), opened)
    }

    @Test
    fun `Gemma in a cached summary decodes to Local`() {
        val cached = """{"date":"2026-12-22","engine":"Gemma","text":"You read a lot"}"""

        val summary = Json.decodeFromString(DailySummary.serializer(), cached)

        assertEquals(SummaryEngineId.Local, summary.engine)
        assertEquals(cached, Json.encodeToString(DailySummary.serializer(), summary))
    }
}
