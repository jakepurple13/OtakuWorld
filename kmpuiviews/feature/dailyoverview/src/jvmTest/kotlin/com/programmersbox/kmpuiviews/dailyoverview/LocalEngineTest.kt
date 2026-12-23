package com.programmersbox.kmpuiviews.dailyoverview

import com.programmersbox.kmpuiviews.domain.aimodel.AiModelId
import com.programmersbox.kmpuiviews.domain.aimodel.AiNotices
import com.programmersbox.kmpuiviews.domain.aimodel.ExitKind
import com.programmersbox.kmpuiviews.domain.aimodel.LlmRuntime
import com.programmersbox.kmpuiviews.domain.aimodel.LlmSession
import com.programmersbox.kmpuiviews.domain.aimodel.LocalModelRunner
import com.programmersbox.kmpuiviews.domain.aimodel.LocalModels
import com.programmersbox.kmpuiviews.domain.aimodel.ModelCatalog
import com.programmersbox.kmpuiviews.domain.aimodel.ModelHealthStore
import com.programmersbox.kmpuiviews.domain.aimodel.RunMode
import com.programmersbox.kmpuiviews.domain.aimodel.Stage
import com.programmersbox.kmpuiviews.domain.dailyoverview.DailySummary
import com.programmersbox.kmpuiviews.domain.dailyoverview.EngineStatus
import com.programmersbox.kmpuiviews.domain.dailyoverview.EngineTraits
import com.programmersbox.kmpuiviews.domain.dailyoverview.PromptStyle
import com.programmersbox.kmpuiviews.domain.dailyoverview.SummaryEngineId
import com.programmersbox.kmpuiviews.testing.createTestDataStoreHandling
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull

class LocalEngineTest {
    private val root = createTempDirectory("models").toFile()
    private val modelsDir = File(root, "models").apply { mkdirs() }
    private val opened = mutableListOf<Pair<File, Boolean>>()
    private val dataStore = createTestDataStoreHandling()

    // Most tests are about later starts, after files from older versions were looked for
    init {
        runBlocking { dataStore.aiOwnModelClaimed.set(true) }
    }

    @AfterTest
    fun tearDown() {
        root.deleteRecursively()
    }

    private fun health() = ModelHealthStore(File(root, "health"), { _, _ -> ExitKind.Crash }, versionCode = 1, pid = 1, now = { 0 })

    private fun TestScope.engine(health: ModelHealthStore = health()) = LocalEngine(
        LocalModels(
            modelsDir = modelsDir,
            cacheDir = File(root, "cache"),
            dataStore = dataStore,
            health = health,
            notices = AiNotices(dataStore),
            runner = LocalModelRunner(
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
            nanoReady = { false },
            runsLocalModels = true,
        )
    )

    private fun model(name: String) = File(modelsDir, name).apply {
        parentFile.mkdirs()
        writeText("x")
    }

    @Test
    fun `no file asks for setup`() = runTest {
        assertIs<EngineStatus.NeedsSetup>(engine().status())
        assertNull(engine().currentFile())
        assertEquals(EngineTraits(), engine().traits())
    }

    @Test
    fun `imported file is used as the own model`() = runTest {
        val file = model("Phi-4.litertlm")
        val engine = engine()

        assertEquals(EngineStatus.Ready, engine.status())
        assertEquals(file, engine.currentFile())
        assertEquals("Phi 4", engine.shortName())
        assertEquals(EngineTraits(PromptStyle.Small, factsChecked = true), engine.traits())
        assertEquals(listOf("S", "U"), engine.generate("S", "U").toList())
        assertEquals(listOf(file to false), opened)
    }

    @Test
    fun `offered models have their own name and traits`() = runTest {
        health().passed(AiModelId.Qwen3, RunMode.Fast)
        health().passed(AiModelId.Qwen3Light, RunMode.Slow)
        model(ModelCatalog.qwen3.fileName)
        model(ModelCatalog.qwen3Light.fileName)
        val engine = engine()

        assertEquals("Qwen3", engine.shortName())
        assertEquals(EngineTraits(PromptStyle.Qwen3, factsChecked = false), engine.traits())
        dataStore.aiModel.set("Qwen3Light")
        assertEquals("Qwen3 Light", engine.shortName())
        assertEquals(EngineTraits(PromptStyle.Small, factsChecked = false), engine.traits())
    }

    @Test
    fun `verify loads the given file in slower mode`() = runTest {
        model("current.litertlm")
        val staged = model(".import/new.litertlm")

        engine().verify(staged)

        assertEquals(listOf(staged to false), opened)
    }

    @Test
    fun `offered model imported by hand is the user's own file`() = runTest {
        val engine = engine()
        val staged = model(".import/${ModelCatalog.qwen3Light.fileName}")
        engine.verify(staged)
        engine.install(staged, replacing = null)

        assertEquals(EngineStatus.Ready, engine.status())
        assertEquals(true, engine.runs(AiModelId.Own))
        assertEquals(false, engine.runs(AiModelId.Qwen3Light))
        engine.remove(staged.name)
        assertNull(engine.currentFile())
    }

    @Test
    fun `turned off own file waits, and can still be removed`() = runTest {
        val file = model("mine.litertlm")
        health().begin(AiModelId.Own, RunMode.Slow, Stage.Use)
        val engine = engine()

        assertIs<EngineStatus.NeedsSetup>(engine.status())
        assertEquals(true, engine.traits().waitsForTap)
        engine.userStarted()
        assertEquals(false, engine.traits().waitsForTap)

        assertEquals(file, engine.currentFile())
        engine.remove("mine.litertlm")
        assertFalse(file.exists())
        assertNull(engine.currentFile())
    }

    @Test
    fun `Gemma in a cached summary decodes to Local`() {
        val cached = """{"date":"2026-12-22","engine":"Gemma","text":"You read a lot"}"""

        val summary = Json.decodeFromString(DailySummary.serializer(), cached)

        assertEquals(SummaryEngineId.Local, summary.engine)
        assertEquals(cached, Json.encodeToString(DailySummary.serializer(), summary))
    }
}
