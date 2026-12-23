package com.programmersbox.kmpuiviews.domain.aimodel

import com.programmersbox.kmpuiviews.testing.createTestDataStoreHandling
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import java.io.File
import java.io.IOException
import java.util.Collections
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration

class LocalModelsTest {
    private val root = createTempDirectory("local-models").toFile()
    private val modelsDir = File(root, "models").apply { mkdirs() }
    private val cacheDir = File(root, "cache").apply { mkdirs() }
    private val healthDir = File(root, "health")
    private val marker = File(healthDir, "attempt.json")
    private val dataStore = createTestDataStoreHandling()
    private val notices = AiNotices(dataStore)
    private val runtime = FakeRuntime()
    private var lastPid = 0

    // Most tests are about later starts, after files from older versions were moved over
    init {
        runBlocking { dataStore.aiGemmaFilesDeleted.set(true) }
    }

    @AfterTest
    fun tearDown() {
        root.deleteRecursively()
    }

    private fun health(exits: ExitReasons = ExitReasons { _, _ -> ExitKind.Crash }) = ModelHealthStore(
        dir = healthDir,
        exits = exits,
        versionCode = 1,
        pid = ++lastPid,
        now = { 0 },
    )

    /** A new process on the same phone. */
    private fun TestScope.models(
        health: ModelHealthStore = health(),
        runsLocalModels: Boolean = true,
        moveSettings: suspend () -> Unit = {},
        nanoReady: suspend () -> Boolean = { false },
    ) = LocalModels(
        modelsDir = modelsDir,
        cacheDir = cacheDir,
        dataStore = dataStore,
        health = health,
        notices = notices,
        // Virtual time runs ahead while files are read, so a real idle limit would unload at random
        runner = LocalModelRunner(runtime, backgroundScope, idle = Duration.INFINITE).apply { setBackground(false) },
        oldFiles = ModelFileMigration(modelsDir, cacheDir, dataStore, notices, runsLocalModels),
        moveSettings = moveSettings,
        nanoReady = nanoReady,
        runsLocalModels = runsLocalModels,
    )

    private fun put(name: String, modified: Long = 1_000) = File(modelsDir, name).apply {
        writeText("x")
        setLastModified(modified)
    }

    private suspend fun putOwn(name: String) = put(name).also { dataStore.aiOwnModelFile.set(name) }

    /** The file of a finished download. */
    private fun putDownload(id: AiModelId) = File(modelsDir, "catalog/${ModelCatalog.spec(id)!!.fileName}").apply {
        parentFile.mkdirs()
        writeText("x")
    }

    private suspend fun install(id: AiModelId, mode: RunMode = startingHealth(id).mode): File {
        health().passed(id, mode)
        return if (ModelCatalog.spec(id) != null) putDownload(id) else putOwn("my-model.litertlm")
    }

    private suspend fun pick(id: AiModelId?) = dataStore.aiModel.set(id?.name.orEmpty())

    private suspend fun picked() = dataStore.aiModel.get()

    /** An earlier process died while [id] was in use. */
    private suspend fun crashed(id: AiModelId, mode: RunMode) {
        val health = health { _, _ -> ExitKind.Other }
        health.settle()
        health.begin(id, mode, Stage.Use)
    }

    private suspend fun LocalModels.ask() = generate("system", "user").toList()

    // Which model

    @Test
    fun `ready lists the usable files in tile order`() = runTest {
        val own = install(AiModelId.Own)
        val light = install(AiModelId.Qwen3Light)
        val qwen = install(AiModelId.Qwen3)

        assertEquals(
            listOf(
                InstalledModel(AiModelId.Qwen3, qwen, RunMode.Fast),
                InstalledModel(AiModelId.Qwen3Light, light, RunMode.Slow),
                InstalledModel(AiModelId.Own, own, RunMode.Slow),
            ),
            models().ready(),
        )
    }

    @Test
    fun `picked model whose file is missing falls back to the next ready one`() = runTest {
        val file = install(AiModelId.Qwen3)
        install(AiModelId.Own)
        pick(AiModelId.Qwen3)
        val models = models()
        assertEquals(AiModelId.Qwen3, models.active()?.id)

        file.delete()

        assertEquals(AiModelId.Own, models.active()?.id)
        assertEquals(listOf("ok"), models.ask())
    }

    @Test
    fun `picked model wins over an earlier tile`() = runTest {
        install(AiModelId.Qwen3)
        install(AiModelId.Own)
        pick(AiModelId.Own)
        assertEquals(AiModelId.Own, models().active()?.id)
    }

    @Test
    fun `picked Nano still leaves a file for what Nano can't do`() = runTest {
        install(AiModelId.Qwen3Light)
        pick(AiModelId.Nano)
        assertEquals(AiModelId.Qwen3Light, models(nanoReady = { true }).active()?.id)
    }

    @Test
    fun `nothing ready means active is null, and generate fails normally`() = runTest {
        val models = models()
        assertNull(models.active())
        assertFailsWith<IllegalStateException> { models.ask() }
        modelsDir.deleteRecursively()
        assertNull(models.active())
        assertEquals(emptyList(), runtime.events)
    }

    @Test
    fun `offered model without a passed check is not ready`() = runTest {
        putDownload(AiModelId.Qwen3)
        // Nor may it count as the user's own file
        assertEquals(emptyList(), models().ready())
    }

    @Test
    fun `only the stored own file counts`() = runTest {
        val own = put("mine.litertlm", modified = 1_000)
        put("other.litertlm", modified = 3_000)
        assertEquals(emptyList(), models().ready())
        dataStore.aiOwnModelFile.set("mine.litertlm")
        assertEquals(listOf(InstalledModel(AiModelId.Own, own, RunMode.Slow)), models().ready())
        dataStore.aiOwnModelFile.set("gone.litertlm")
        assertNull(models().fileOf(AiModelId.Own))
    }

    @Test
    fun `own file and download with the same name are two models`() = runTest {
        val download = install(AiModelId.Qwen3Light)
        val own = putOwn(download.name)
        val cache = File(cacheDir, "catalog/${own.name}.xnnpack_cache").apply { parentFile.mkdirs(); writeText("x") }
        val models = models()
        assertEquals(listOf(download, own), models.ready().map { it.file })

        models.remove(AiModelId.Own)

        assertEquals(listOf(download), models.ready().map { it.file })
        assertTrue(cache.exists())
    }

    @Test
    fun `phone that can't run model files never touches the runtime`() = runTest {
        val file = install(AiModelId.Own)
        val models = models(runsLocalModels = false)
        assertEquals(emptyList(), models.ready())
        assertFailsWith<IllegalStateException> { models.ask() }
        assertFailsWith<UnsupportedOperationException> { models.check(AiModelId.Own, file, RunMode.Slow) }
        assertEquals(emptyList(), runtime.events)
    }

    @Test
    fun `unknown stored pick counts as none`() = runTest {
        dataStore.aiModel.set("Qwen9")
        install(AiModelId.Qwen3Light)
        assertEquals(AiModelId.Qwen3Light, models().active()?.id)
    }

    // Removing

    @Test
    fun `removing the picked model switches to the first ready one in tile order`() = runTest {
        install(AiModelId.Qwen3)
        install(AiModelId.Qwen3Light)
        install(AiModelId.Own)
        pick(AiModelId.Own)
        val models = models()
        models.remove(AiModelId.Own)
        assertEquals("Qwen3", picked())
        assertEquals(AiModelId.Qwen3, models.active()?.id)
    }

    @Test
    fun `removing the picked model switches to Nano when it is ready`() = runTest {
        install(AiModelId.Qwen3)
        install(AiModelId.Own)
        pick(AiModelId.Own)
        models(nanoReady = { true }).remove(AiModelId.Own)
        assertEquals("Nano", picked())
    }

    @Test
    fun `removing another model keeps the pick`() = runTest {
        install(AiModelId.Qwen3)
        install(AiModelId.Qwen3Light)
        pick(AiModelId.Qwen3Light)
        models().remove(AiModelId.Qwen3)
        assertEquals("Qwen3Light", picked())
    }

    @Test
    fun `removing the last model clears the pick`() = runTest {
        install(AiModelId.Qwen3)
        pick(AiModelId.Qwen3)
        val models = models()
        models.remove(AiModelId.Qwen3)
        assertEquals("", picked())
        assertNull(models.active())
    }

    @Test
    fun `removing deletes the weight cache too`() = runTest {
        val file = install(AiModelId.Qwen3)
        val cache = File(cacheDir, "catalog/${file.name}.xnnpack_cache").apply { parentFile.mkdirs(); writeText("x") }
        val other = File(cacheDir, "other.litertlm.xnnpack_cache").apply { writeText("x") }
        models().remove(AiModelId.Qwen3)
        assertFalse(file.exists())
        assertFalse(cache.exists())
        assertTrue(other.exists())
    }

    /** The weight caches the runtime writes for [file], by their real names. */
    private fun caches(file: File): Map<RunMode, List<File>> {
        val dir = LocalModels.cacheDirOf(file, cacheDir).apply { mkdirs() }
        fun cache(end: String) = File(dir, "${file.name}_1798032781_1$end").apply { writeText("x") }
        return mapOf(
            RunMode.Fast to listOf(cache("_mldrift_weight_cache.bin"), cache("_mldrift_program_cache.bin")),
            RunMode.Slow to listOf(cache(".xnnpack_cache")),
        )
    }

    private fun Map<RunMode, List<File>>.left() = filterValues { files -> files.any { it.exists() } }.keys

    @Test
    fun `crash in fast mode deletes the fast weight cache at the next start`() = runTest {
        val caches = caches(install(AiModelId.Qwen3))
        crashed(AiModelId.Qwen3, RunMode.Fast)
        models().start()
        assertEquals(setOf(RunMode.Slow), caches.left())
        assertTrue(caches.getValue(RunMode.Fast).none { it.exists() })
    }

    @Test
    fun `a start in fast mode keeps every weight cache`() = runTest {
        val caches = caches(install(AiModelId.Qwen3))
        val other = caches(install(AiModelId.Qwen3Light))
        models().start()
        assertEquals(setOf(RunMode.Fast, RunMode.Slow), caches.left())
        assertTrue(RunMode.Slow in other.left())
    }

    @Test
    fun `fast mode that stops working loses its weight cache once the model is unloaded`() = runTest {
        val file = install(AiModelId.Qwen3)
        val caches = caches(file)
        runtime.onOpen = { fast -> if (fast) throw IOException("no OpenCL") }
        val models = models()
        models.ask()
        // Slower mode is loaded now
        assertEquals(setOf(RunMode.Fast, RunMode.Slow), caches.left())
        models.pick(AiModelId.Qwen3)
        models.ask()
        assertEquals(setOf(RunMode.Slow), caches.left())
    }

    @Test
    fun `going back to fast mode deletes the slower weight cache only when it works`() = runTest {
        val file = install(AiModelId.Qwen3, RunMode.Slow)
        val models = models()
        models.start()
        val caches = caches(file)
        runtime.onOpen = { throw IOException("no OpenCL") }
        assertFailsWith<IOException> { models.check(AiModelId.Qwen3, file, RunMode.Fast) }
        assertTrue(RunMode.Slow in caches.left())
        runtime.onOpen = {}
        models.check(AiModelId.Qwen3, file, RunMode.Fast)
        assertEquals(setOf(RunMode.Fast), caches.left())
    }

    @Test
    fun `new model that fails in fast mode makes room before slower mode loads`() = runTest {
        val file = putDownload(AiModelId.Qwen3)
        val caches = caches(file)
        runtime.onOpen = { fast -> if (!fast) assertEquals(setOf(RunMode.Slow), caches.left()) }
        models().check(AiModelId.Qwen3, file, RunMode.Slow)
        assertEquals(setOf(RunMode.Slow), caches.left())
    }

    @Test
    fun `a model named after a mode keeps its weight cache`() = runTest {
        val caches = caches(putOwn("my-mldrift.litertlm"))
        val models = models()
        models.start()
        assertEquals(setOf(RunMode.Slow), caches.left())
    }

    @Test
    fun `removed model needs a new check when its file comes back`() = runTest {
        install(AiModelId.Qwen3)
        val models = models()
        models.remove(AiModelId.Qwen3)
        putDownload(AiModelId.Qwen3)
        assertEquals(emptyList(), models.ready())
    }

    @Test
    fun `removing waits for the running answer`() = runTest {
        val file = install(AiModelId.Qwen3)
        val answering = CompletableDeferred<Unit>()
        val gate = CompletableDeferred<Unit>()
        runtime.reply = { _, _ ->
            flow {
                answering.complete(Unit)
                gate.await()
                assertTrue(file.exists())
                emit("ok")
            }
        }
        val models = models()
        val answer = launch { assertEquals(listOf("ok"), models.ask()) }
        answering.await()
        val removal = launch { models.remove(AiModelId.Qwen3) }
        testScheduler.runCurrent()
        assertTrue(file.exists())

        gate.complete(Unit)
        answer.join()
        removal.join()

        assertFalse(file.exists())
        assertEquals(listOf("open Qwen3 Fast", "close Qwen3 Fast"), runtime.events.map { it.substringBefore(" [") })
    }

    // Importing

    private fun staged(name: String) = File(modelsDir, ".import/$name").apply {
        parentFile.mkdirs()
        writeText("new")
    }

    @Test
    fun `imported file becomes the own model`() = runTest {
        // Even under an offered model's name, or newer files would win
        val models = models()
        val file = staged(ModelCatalog.qwen3Light.fileName)
        models.check(AiModelId.Own, file, RunMode.Slow)
        models.install(file)
        val installed = File(modelsDir, file.name)
        assertEquals(listOf(InstalledModel(AiModelId.Own, installed, RunMode.Slow)), models.ready())
        assertEquals("new", installed.readText())
        assertFalse(file.exists())
        assertEquals("Own", picked())
    }

    @Test
    fun `turned off own file stays off when its replacement is cancelled`() = runTest {
        install(AiModelId.Own)
        val light = install(AiModelId.Qwen3Light)
        crashed(AiModelId.Own, RunMode.Slow)
        val answering = CompletableDeferred<Unit>()
        val gate = CompletableDeferred<Unit>()
        val models = models()
        val file = staged("new.litertlm")
        models.check(AiModelId.Own, file, RunMode.Slow)
        runtime.reply = { _, _ -> flow { answering.complete(Unit); gate.await(); emit("ok") } }
        val answer = launch { models.ask() }
        answering.await()

        val import = launch { models.install(file) }
        testScheduler.runCurrent()
        import.cancelAndJoin()
        gate.complete(Unit)
        answer.join()

        assertEquals(listOf(light), models.ready().map { it.file })
        assertTrue(File(modelsDir, "my-model.litertlm").exists())
        // Not cancelled, it comes back on
        models.install(file)
        assertEquals(listOf(AiModelId.Qwen3Light, AiModelId.Own), models.ready().map { it.id })
    }

    @Test
    fun `import replaces the previous own file and keeps downloads`() = runTest {
        val old = install(AiModelId.Own)
        val cache = File(cacheDir, "${old.name}.xnnpack_cache").apply { writeText("x") }
        // The model in use, with the same name as the import
        val download = install(AiModelId.Qwen3)
        pick(AiModelId.Qwen3)
        val models = models()
        models.ask()

        models.install(staged(download.name))

        assertFalse(old.exists())
        assertFalse(cache.exists())
        assertEquals("x", download.readText())
        assertEquals(listOf(download, File(modelsDir, download.name)), models.ready().map { it.file })
        assertEquals("Own", picked())
        assertEquals("close Qwen3 Fast [none]", runtime.events.last())
    }

    // Crash markers

    @Test
    fun `marker covers the load and the first answer only`() = runTest {
        install(AiModelId.Qwen3)
        val duringAnswer = mutableListOf<Boolean>()
        runtime.reply = { _, _ -> flow { duringAnswer += marker.exists(); emit("ok") } }
        val models = models()

        models.ask()
        assertFalse(marker.exists())
        models.ask()

        assertEquals(listOf(true, false), duringAnswer)
        assertEquals(listOf("open Qwen3 Fast [Fast]"), runtime.events)
    }

    @Test
    fun `cancelling while loading leaves no crash marker`() = runTest {
        install(AiModelId.Qwen3)
        val loading = CompletableDeferred<Unit>()
        runtime.onOpen = { loading.complete(Unit); awaitCancellation() }
        val models = models()
        val job = launch { models.ask() }
        loading.await()
        assertTrue(marker.exists())

        job.cancelAndJoin()

        assertFalse(marker.exists())
        assertEquals(RunMode.Fast, models.active()?.mode)
        assertEquals(listOf("open Qwen3 Fast [Fast]"), runtime.events)
    }

    @Test
    fun `cancelling an answer unloads before the marker ends`() = runTest {
        install(AiModelId.Qwen3)
        val answering = CompletableDeferred<Unit>()
        runtime.reply = { _, _ -> flow { answering.complete(Unit); awaitCancellation() } }
        val models = models()
        val job = launch { models.ask() }
        answering.await()

        job.cancelAndJoin()

        assertEquals(listOf("open Qwen3 Fast [Fast]", "close Qwen3 Fast [Fast]"), runtime.events)
        assertFalse(marker.exists())
    }

    @Test
    fun `ordinary error leaves no crash marker`() = runTest {
        install(AiModelId.Qwen3Light)
        runtime.onOpen = { throw IOException("bad file") }
        assertFailsWith<IOException> { models().ask() }
        assertFalse(marker.exists())
        assertEquals(1, runtime.events.size)
    }

    @Test
    fun `fast mode that cannot start is remembered as slower mode`() = runTest {
        install(AiModelId.Qwen3)
        runtime.onOpen = { fast -> if (fast) throw IOException("no OpenCL") }
        val models = models()

        assertEquals(listOf("ok"), models.ask())

        // Each load has a marker of its own mode
        assertEquals(listOf("open Qwen3 Fast [Fast]", "open Qwen3 Slow [Slow]"), runtime.events)
        assertEquals(RunMode.Slow, models.active()?.mode)
        assertEquals(RunMode.Slow, models().active()?.mode)
        assertEquals(emptyList(), notices.pending.first())
        assertFalse(marker.exists())
    }

    @Test
    fun `request that fails in both modes keeps fast mode`() = runTest {
        install(AiModelId.Qwen3)
        runtime.reply = { _, _ -> flow { throw IOException("too long") } }
        val models = models()
        assertFailsWith<IOException> { models.ask() }
        assertEquals(2, runtime.events.count { it.startsWith("open") })
        assertEquals(RunMode.Fast, models.active()?.mode)
        assertFalse(marker.exists())
    }

    @Test
    fun `empty slower mode reply does not count against fast mode`() = runTest {
        install(AiModelId.Qwen3)
        runtime.reply = { _, fast -> if (fast) flow { throw IOException("OpenCL") } else flowOf("", " ") }
        val models = models()
        models.ask()
        assertEquals(RunMode.Fast, models.active()?.mode)
    }

    @Test
    fun `waiting answer does not touch the marker of the running one`() = runTest {
        install(AiModelId.Qwen3)
        val answering = CompletableDeferred<Unit>()
        val gate = CompletableDeferred<Unit>()
        runtime.reply = { _, _ -> flow { answering.complete(Unit); gate.await(); emit("ok") } }
        val models = models()
        val running = launch { models.ask() }
        answering.await()
        val waiting = launch { models.ask() }
        testScheduler.runCurrent()
        waiting.cancelAndJoin()
        assertTrue(marker.exists())
        gate.complete(Unit)
        running.join()
        assertFalse(marker.exists())
    }

    @Test
    fun `file deleted before it loads is an ordinary error`() = runTest {
        val file = install(AiModelId.Qwen3)
        runtime.onOpen = { file.delete(); throw IOException("no OpenCL") }
        assertFailsWith<IOException> { models().ask() }
        // Slower mode must not get a path with nothing there
        assertEquals(listOf("open Qwen3 Fast [Fast]"), runtime.events)
        assertFalse(marker.exists())
    }

    // Checking

    @Test
    fun `passed check makes a model ready`() = runTest {
        val file = putDownload(AiModelId.Qwen3)
        val models = models()
        models.check(AiModelId.Qwen3, file, RunMode.Fast)
        assertEquals(listOf(InstalledModel(AiModelId.Qwen3, file, RunMode.Fast)), models.ready())
        assertEquals(listOf("open Qwen3 Fast [Fast]", "close Qwen3 Fast [Fast]"), runtime.events)
        assertFalse(marker.exists())
    }

    @Test
    fun `failed check leaves no marker and the model not ready`() = runTest {
        val file = putDownload(AiModelId.Qwen3)
        runtime.reply = { _, _ -> flow { throw IOException("OpenCL") } }
        val models = models()
        assertFailsWith<IOException> { models.check(AiModelId.Qwen3, file, RunMode.Fast) }
        assertFalse(marker.exists())
        assertEquals(emptyList(), models.ready())
    }

    @Test
    fun `only a file that isn't installed yet is checked as new`() = runTest {
        val installed = install(AiModelId.Own)
        val staged = File(root, "staged.litertlm").apply { writeText("x") }
        val asNew = mutableListOf<Boolean>()
        runtime.reply = { _, _ -> flow { asNew += "\"newFile\":true" in marker.readText(); emit("ok") } }
        val models = models()
        models.check(AiModelId.Own, staged, RunMode.Slow)
        models.check(AiModelId.Own, installed, RunMode.Slow)
        assertEquals(listOf(true, false), asNew)
    }

    @Test
    fun `missing file is never handed to the runtime`() = runTest {
        val file = putDownload(AiModelId.Qwen3)
        val models = models()
        file.delete()
        assertFailsWith<IOException> { models.check(AiModelId.Qwen3, file, RunMode.Slow) }
        assertEquals(emptyList(), runtime.events)
        assertFalse(marker.exists())
    }

    @Test
    fun `only a ready model can be picked`() = runTest {
        install(AiModelId.Qwen3)
        putDownload(AiModelId.Qwen3Light)
        val models = models()
        assertTrue(models.pick(AiModelId.Qwen3))
        assertFalse(models.pick(AiModelId.Qwen3Light))
        assertFalse(models.pick(AiModelId.Own))
        assertEquals("Qwen3", picked())
    }

    // Starting

    @Test
    fun `whoever calls first, settings move before files and files before the crash is counted`() = runTest {
        dataStore.aiGemmaFilesDeleted.set(false)
        put("mine.litertlm")
        crashed(AiModelId.Own, RunMode.Slow)
        val models = models(moveSettings = {
            assertEquals("", dataStore.aiOwnModelFile.get())
            // As a restored backup would leave it
            dataStore.aiEnginePreference.set("Gemma")
        })

        assertEquals(emptyList(), models.ready())

        assertEquals("mine.litertlm", dataStore.aiOwnModelFile.get())
        assertEquals("Automatic", dataStore.aiEnginePreference.get())
        // Moved off the own file, because the crash turned it off
        assertEquals("", picked())
    }

    @Test
    fun `calls made while settings move wait for it`() = runTest {
        val settings = CompletableDeferred<Unit>()
        val models = models(moveSettings = { settings.await() })
        val callers = List(2) { launch { models.active() } }
        testScheduler.runCurrent()
        assertTrue(callers.all { it.isActive })
        settings.complete(Unit)
        callers.forEach { it.join() }
    }

    @Test
    fun `failing move of settings doesn't take AI down`() = runTest {
        install(AiModelId.Own)
        assertEquals(listOf("ok"), models(moveSettings = { error("disk full") }).ask())
    }

    @Test
    fun `turned off model hands over and the notice names the new one`() = runTest {
        install(AiModelId.Qwen3, RunMode.Slow)
        install(AiModelId.Qwen3Light)
        pick(AiModelId.Qwen3)
        crashed(AiModelId.Qwen3, RunMode.Slow)

        val models = models()
        models.start()

        assertEquals("Qwen3Light", picked())
        assertEquals(AiModelId.Qwen3Light, models.active()?.id)
        assertEquals(
            listOf<AiNotice>(AiNotice.TurnedOff(AiModelId.Qwen3, switchedTo = AiModelId.Qwen3Light)),
            notices.pending.first(),
        )
        assertTrue(models.waitsForTap())
        assertTrue(models.waiting.first())
        models.userStarted()
        assertFalse(models.waitsForTap())
        assertFalse(models.waiting.first())
        assertFalse(models().waitsForTap())
    }

    @Test
    fun `first ready model that is turned off hands over without a pick`() = runTest {
        install(AiModelId.Qwen3, RunMode.Slow)
        install(AiModelId.Own)
        crashed(AiModelId.Qwen3, RunMode.Slow)
        models().start()
        assertEquals(
            listOf<AiNotice>(AiNotice.TurnedOff(AiModelId.Qwen3, switchedTo = AiModelId.Own)),
            notices.pending.first(),
        )
    }

    @Test
    fun `turned off model that wasn't in use names no other`() = runTest {
        install(AiModelId.Qwen3Light)
        pick(AiModelId.Nano)
        crashed(AiModelId.Qwen3Light, RunMode.Slow)
        models(nanoReady = { true }).start()
        assertEquals("Nano", picked())
        assertEquals(
            listOf<AiNotice>(AiNotice.TurnedOff(AiModelId.Qwen3Light, switchedTo = null)),
            notices.pending.first(),
        )
    }

    @Test
    fun `crash in fast mode keeps the model in slower mode`() = runTest {
        install(AiModelId.Qwen3)
        pick(AiModelId.Qwen3)
        crashed(AiModelId.Qwen3, RunMode.Fast)
        val models = models()
        assertEquals(RunMode.Slow, models.active()?.mode)
        assertEquals("Qwen3", picked())
        assertEquals(listOf<AiNotice>(AiNotice.NowSlower(AiModelId.Qwen3)), notices.pending.first())
    }

    @Test
    fun `first call settles the crash even when the app hasn't started it`() = runTest {
        install(AiModelId.Own)
        crashed(AiModelId.Own, RunMode.Slow)
        val models = models()
        // A worker can ask before the app does
        val worker = launch { assertFailsWith<IllegalStateException> { models.ask() } }
        val app = launch { models.start() }
        worker.join()
        app.join()
        assertEquals(emptyList(), runtime.events)
        assertEquals(1, notices.pending.first().size)
    }

    @Test
    fun `picked Nano survives a start where it isn't ready yet`() = runTest {
        install(AiModelId.Qwen3Light)
        pick(AiModelId.Nano)
        models().start()
        assertEquals("Nano", picked())
    }

    @Test
    fun `Nano that never answers does not hold up the start`() = runTest {
        install(AiModelId.Own)
        pick(AiModelId.Qwen3)
        val models = models(nanoReady = { awaitCancellation() })
        assertEquals(listOf("ok"), models.ask())
        assertEquals("Own", picked())
    }

    @Test
    fun `failing start steps don't take AI down`() = runTest {
        install(AiModelId.Own)
        pick(AiModelId.Qwen3)
        crashed(AiModelId.Qwen3, RunMode.Slow)
        val models = models(
            health = health { _, _ -> error("no exit reasons") },
            nanoReady = { error("no AICore") },
        )
        assertEquals(listOf("ok"), models.ask())
    }

    private inner class FakeRuntime : LlmRuntime {
        /** What was loaded or freed, with the mode in the marker on disk at that moment. */
        val events: MutableList<String> = Collections.synchronizedList(mutableListOf())
        var onOpen: suspend (Boolean) -> Unit = {}
        var reply: (File, Boolean) -> Flow<String> = { _, _ -> flowOf("ok") }

        private fun log(what: String, file: File, fast: Boolean) {
            val id = AiModelId.entries.firstOrNull { file.parentFile.name == "catalog" && ModelCatalog.spec(it)?.fileName == file.name }
                ?: AiModelId.Own
            val marked = RunMode.entries.firstOrNull { marker.isFile && "\"mode\":\"$it\"" in marker.readText() }
            events += "$what $id ${if (fast) RunMode.Fast else RunMode.Slow} [${marked ?: "none"}]"
        }

        override suspend fun open(file: File, fast: Boolean): LlmSession {
            log("open", file, fast)
            onOpen(fast)
            return object : LlmSession {
                override fun generate(system: String, user: String) = reply(file, fast)
                override suspend fun close() = log("close", file, fast)
            }
        }
    }
}
