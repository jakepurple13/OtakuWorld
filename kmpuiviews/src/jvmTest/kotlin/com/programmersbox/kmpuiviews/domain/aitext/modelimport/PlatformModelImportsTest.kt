package com.programmersbox.kmpuiviews.domain.aitext.modelimport

import com.programmersbox.kmpuiviews.domain.aimodel.AiModelId
import com.programmersbox.kmpuiviews.domain.aimodel.AiNotices
import com.programmersbox.kmpuiviews.domain.aimodel.ExitKind
import com.programmersbox.kmpuiviews.domain.aimodel.LlmRuntime
import com.programmersbox.kmpuiviews.domain.aimodel.LlmSession
import com.programmersbox.kmpuiviews.domain.aimodel.LocalModelRunner
import com.programmersbox.kmpuiviews.domain.aimodel.LocalModels
import com.programmersbox.kmpuiviews.domain.aimodel.ModelCatalog
import com.programmersbox.kmpuiviews.domain.aimodel.ModelFileMigration
import com.programmersbox.kmpuiviews.domain.aimodel.ModelHealthStore
import com.programmersbox.kmpuiviews.domain.aimodel.RunMode
import com.programmersbox.kmpuiviews.domain.aimodel.Stage
import com.programmersbox.kmpuiviews.testing.createTestDataStoreHandling
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PlatformModelImportsTest {
    private val root = createTempDirectory("imports").toFile()
    private val modelsDir = File(root, "models")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val dataStore = createTestDataStoreHandling()

    private val runtime = object : LlmRuntime {
        override suspend fun open(file: File, fast: Boolean) = object : LlmSession {
            override fun generate(system: String, user: String) = flowOf("ok")
            override suspend fun close() = Unit
        }
    }
    private val runner = LocalModelRunner(runtime, scope)

    @AfterTest
    fun tearDown() {
        scope.cancel()
        root.deleteRecursively()
    }

    private fun health() = ModelHealthStore(File(root, "health"), { _, _ -> ExitKind.Crash }, versionCode = 1, pid = 1, now = { 0 })

    private fun imports(health: ModelHealthStore = health(), nanoReady: suspend () -> Boolean = { false }) = PlatformModelImports(
        importer = ModelImporter(modelsDir, File(root, "cache"), scope, {}, {}),
        models = LocalModels(
            modelsDir = modelsDir,
            cacheDir = File(root, "cache"),
            dataStore = dataStore,
            health = health,
            notices = AiNotices(dataStore),
            runner = runner,
            oldFiles = ModelFileMigration(modelsDir, File(root, "cache"), dataStore, AiNotices(dataStore), runsLocalModels = true),
            moveSettings = {},
            nanoReady = nanoReady,
            runsLocalModels = true,
        ),
        scope = scope,
    )

    private fun model(name: String) = File(modelsDir, name).apply {
        parentFile.mkdirs()
        writeText("x")
    }

    @Test
    fun `removal goes on after its caller is gone`() = runBlocking {
        val file = model("m.litertlm")
        val imports = imports()
        imports.current()
        val answering = CompletableDeferred<Unit>()
        val gate = CompletableDeferred<Unit>()
        val answer = launch { runner.whileUnloaded { answering.complete(Unit); gate.await() } }
        answering.await()
        val page = launch(start = CoroutineStart.UNDISPATCHED) { imports.remove("m.litertlm") }
        page.cancelAndJoin()
        assertTrue(file.exists())

        gate.complete(Unit)
        answer.join()
        scope.coroutineContext.job.children.forEach { it.join() }

        assertFalse(file.exists())
    }

    @Test
    fun `failed removal reaches the caller`() = runBlocking {
        model("m.litertlm")
        dataStore.aiOwnModelFile.set("m.litertlm")
        dataStore.aiGemmaFilesDeleted.set(true)
        dataStore.aiModel.set("Own")
        val imports = imports(nanoReady = { throw object : Error("disk") {} })
        assertFailsWith<Error> { imports.remove("m.litertlm") }
        Unit
    }

    @Test
    fun `turned off own file is current, so it can be removed`() = runBlocking {
        model("mine.litertlm")
        health().begin(AiModelId.Own, RunMode.Slow, Stage.Use)
        val imports = imports()

        assertEquals(ImportedModel("mine.litertlm", 1), imports.current())
        imports.remove("mine.litertlm")
        assertNull(imports.current())
    }

    @Test
    fun `removing goes for the model in use when two files share a name`() = runBlocking {
        val name = ModelCatalog.qwen3.fileName
        val own = model(name)
        val download = model("catalog/$name")
        health().passed(AiModelId.Qwen3, RunMode.Fast)
        dataStore.aiModel.set("Own")

        imports().remove(name)

        assertFalse(own.exists())
        assertTrue(download.exists())
    }
}
