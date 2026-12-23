package com.programmersbox.kmpuiviews.domain.aimodel

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.stringPreferencesKey
import com.programmersbox.datastore.DataStoreHandler
import com.programmersbox.datastore.DataStoreHandling
import com.programmersbox.datastore.otakuDataStore
import com.programmersbox.kmpuiviews.testing.createTestDataStoreHandling
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import java.io.File
import java.io.IOException
import java.nio.file.Files
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ModelFileMigrationTest {
    private val root = createTempDirectory("model-migration").toFile()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** What is on one phone. */
    private inner class Phone(name: String = "phone") {
        val dir = File(root, name)
        val modelsDir = File(dir, "models").apply { mkdirs() }
        val cacheDir = File(dir, "cache").apply { mkdirs() }

        /** Writes until the disk is full. */
        var writesLeft = Int.MAX_VALUE
        var failNextWrite = false
        val dataStore: DataStoreHandling
        val notices: AiNotices

        init {
            createTestDataStoreHandling()
            val real = otakuDataStore
            otakuDataStore = object : DataStore<Preferences> by real {
                override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences {
                    if (failNextWrite || writesLeft-- <= 0) throw IOException("disk full").also { failNextWrite = false }
                    return real.updateData(transform)
                }
            }
            dataStore = DataStoreHandling()
            notices = AiNotices(dataStore)
        }

        private val aiHelperModel = DataStoreHandler(stringPreferencesKey("koogModel"), "")

        fun migration(runsLocalModels: Boolean = true) = ModelFileMigration(modelsDir, cacheDir, dataStore, notices, runsLocalModels)

        fun models(runsLocalModels: Boolean = true, nanoReady: suspend () -> Boolean = { false }) = LocalModels(
            modelsDir = modelsDir,
            cacheDir = cacheDir,
            dataStore = dataStore,
            health = ModelHealthStore(File(dir, "health"), { _, _ -> ExitKind.Crash }, versionCode = 1, pid = 1, now = { 0 }),
            notices = notices,
            runner = LocalModelRunner(
                object : LlmRuntime {
                    override suspend fun open(file: File, fast: Boolean) = object : LlmSession {
                        override fun generate(system: String, user: String) = flowOf("ok")
                        override suspend fun close() = Unit
                    }
                },
                scope,
            ),
            oldFiles = migration(runsLocalModels),
            moveSettings = {},
            nanoReady = nanoReady,
            runsLocalModels = runsLocalModels,
        )

        fun put(name: String, modified: Long = 1_000) = File(modelsDir, name).apply {
            parentFile.mkdirs()
            writeText(name)
            setLastModified(modified)
        }

        fun cache(name: String) = File(cacheDir, name).apply { parentFile.mkdirs(); writeText("x") }

        /** What the released version had stored. */
        suspend fun stored(preference: String = "Automatic", aiHelper: String = "") {
            dataStore.aiEnginePreference.set(preference)
            aiHelperModel.set(aiHelper)
        }

        suspend fun picked() = dataStore.aiModel.get()
        suspend fun own() = dataStore.aiOwnModelFile.get()
        suspend fun shown() = notices.pending.first()
        fun files() = dir.walk().filter { it.isFile && !it.path.contains("/health/") }.map { it.relativeTo(dir).path }.toSet()
        suspend fun import(name: String, models: LocalModels = models()) {
            val staged = put(".import/$name")
            models.check(AiModelId.Own, staged, RunMode.Slow)
            models.install(staged)
        }
    }

    private val phone = Phone()

    @AfterTest
    fun tearDown() {
        scope.cancel()
        root.walk().forEach { it.setWritable(true) }
        root.deleteRecursively()
    }

    // Deleting

    @Test
    fun `gemma files and their weight cache are deleted, any case`() = runBlocking {
        with(phone) {
            put("Gemma3-1B.litertlm")
            put("gemma-4-E2B-it.LiteRTLM")
            cache("Gemma3-1B.litertlm.xnnpack_cache")
            cache("gemma-4-E2B-it.LiteRTLM_mldrift_program_cache.bin")

            migration().run(nanoReady = false)

            assertEquals(emptySet(), files())
            assertTrue(dataStore.aiGemmaFilesDeleted.get())
        }
    }

    @Test
    fun `nothing else is deleted`() = runBlocking {
        with(phone) {
            val outside = File(root, "elsewhere/gemma-real.litertlm").apply { parentFile.mkdirs(); writeText("x") }
            Files.createSymbolicLink(File(modelsDir, "gemma-link.litertlm").toPath(), outside.toPath())
            put("my-gemma.litertlm")
            put("gemma-notes.txt")
            put("gemma.litertlm.part")
            put("gemma-folder.litertlm/gemma-inner.litertlm")
            put("catalog/gemma-catalog.litertlm")
            put(".download/gemma-half.litertlm.part")
            put(".import/gemma-import.litertlm")
            cache("my-gemma.litertlm.xnnpack_cache")
            // Not the cache of a file that is deleted
            cache("gemma")
            cache("gemma.litertlm.xnnpack_cache")
            cache("gemma3.litertlm-2.litertlm.xnnpack_cache")
            cache("gemma3.litertlm.folder/x")
            cache("catalog/gemma3.litertlm.xnnpack_cache")
            val before = files()
            put("gemma3.litertlm")
            cache("gemma3.litertlm.xnnpack_cache")

            migration().run(nanoReady = false)

            assertEquals(before, files())
            assertTrue(outside.exists())
        }
    }

    @Test
    fun `gemma was the only model shows one notice`() = runBlocking {
        with(phone) {
            put("gemma.litertlm")
            migration().run(nanoReady = false)
            assertEquals(listOf<AiNotice>(AiNotice.GemmaRemoved), shown())
            notices.shown(AiNotice.GemmaRemoved)
            migration().run(nanoReady = false)
            assertEquals(emptyList(), shown())
            assertEquals("", picked())
        }
    }

    @Test
    fun `no notice when another model is ready or nothing was deleted`() = runBlocking {
        with(Phone("nano")) {
            put("gemma.litertlm")
            migration().run(nanoReady = true)
            assertEquals(emptyList(), shown())
        }
        with(Phone("other file")) {
            put("gemma.litertlm")
            put("phi.litertlm")
            migration().run(nanoReady = false)
            assertEquals(emptyList(), shown())
        }
        with(Phone("other file, no answer")) {
            put("gemma.litertlm")
            put("phi.litertlm")
            migration().run(nanoReady = null)
            assertEquals(emptyList(), shown())
        }
        with(Phone("32-bit, no answer")) {
            put("gemma.litertlm")
            migration(runsLocalModels = false).run(nanoReady = null)
            assertEquals(emptyList(), shown())
        }
        with(Phone("nothing")) {
            migration().run(nanoReady = false)
            assertEquals(emptyList(), shown())
        }
    }

    @Test
    fun `a gemma file imported later survives restarts and restores`() = runBlocking {
        for (hadGemma in listOf(true, false)) with(Phone("had gemma $hadGemma")) {
            if (hadGemma) put("gemma.litertlm")
            models().start()

            import("gemma.litertlm")
            models().start()
            stored(preference = "Gemma", aiHelper = "gemma.litertlm")
            models().restored()

            assertEquals(setOf("models/gemma.litertlm"), files())
            assertEquals("gemma.litertlm", models().active()?.file?.name)
            assertEquals("Own", picked())
        }
    }

    @Test
    fun `gemma imported before a failed deletion is repeated survives`() = runBlocking {
        with(phone) {
            put("gemma.litertlm")
            modelsDir.setWritable(false)
            models().start()
            modelsDir.setWritable(true)

            import("Gemma-new.litertlm")
            models().start()

            assertEquals(setOf("models/Gemma-new.litertlm"), files())
        }
    }

    // The own file

    @Test
    fun `another file becomes the own model and stays in use`() = runBlocking {
        with(phone) {
            put("gemma.litertlm", modified = 5_000)
            val file = put("phi.litertlm")
            put("notes.txt", modified = 9_000)
            cache("phi.litertlm.xnnpack_cache")

            val models = models()

            assertEquals(InstalledModel(AiModelId.Own, file, RunMode.Slow), models.active())
            assertEquals("Own", picked())
            assertEquals(setOf("models/phi.litertlm", "models/notes.txt", "cache/phi.litertlm.xnnpack_cache"), files())
            assertEquals(InstalledModel(AiModelId.Own, file, RunMode.Slow), models().active())
        }
    }

    @Test
    fun `several files keep the one AI Helper used, else the newest`() = runBlocking {
        for ((aiHelper, expected) in listOf("a.litertlm" to "a.litertlm", "" to "b.litertlm", "gone.litertlm" to "b.litertlm", "gemma.litertlm" to "b.litertlm")) {
            with(Phone("ai helper $aiHelper")) {
                put("a.litertlm", modified = 1_000)
                put("b.litertlm", modified = 3_000)
                put("c.litertlm", modified = 2_000)
                put("gemma.litertlm", modified = 4_000)
                stored(aiHelper = aiHelper)
                migration().run(nanoReady = false)
                assertEquals(expected, own())
            }
        }
    }

    @Test
    fun `old file with an offered model's name keeps working and is not the download`() = runBlocking {
        with(phone) {
            val file = put(ModelCatalog.qwen3Light.fileName)
            val models = models()
            assertEquals(listOf(InstalledModel(AiModelId.Own, file, RunMode.Slow)), models.ready())
            assertNull(models.fileOf(AiModelId.Qwen3Light))
        }
    }

    @Test
    fun `file or download placed after the update is never claimed`() = runBlocking {
        with(phone) {
            models().start()
            put("later.litertlm")
            put("catalog/${ModelCatalog.qwen3.fileName}")
            val models = models()
            assertEquals(emptyList(), models.ready())
            assertNull(models.fileOf(AiModelId.Own))
            assertEquals("", own())
        }
    }

    @Test
    fun `32-bit phone deletes gemma and claims nothing`() = runBlocking {
        with(phone) {
            put("gemma.litertlm")
            val other = put("phi.litertlm")
            stored(preference = "Gemma")
            val models = models(runsLocalModels = false)
            models.start()
            assertEquals("", own())
            assertEquals("", picked())
            assertEquals(emptyList(), shown())
            assertEquals(listOf(other), UnusedModelFiles(listOf(modelsDir, cacheDir), models::filesInUse).list())
        }
    }

    // The pick

    @Test
    fun `prefer Nano picks Nano, prefer Gemma picks the remaining file, else nothing`() = runBlocking {
        suspend fun pickOf(preference: String, nano: Boolean, file: Boolean) = with(Phone("$preference $nano $file")) {
            put("gemma.litertlm")
            if (file) put("phi.litertlm")
            stored(preference)
            migration().run(nanoReady = nano)
            assertEquals("Automatic", dataStore.aiEnginePreference.get())
            picked()
        }
        assertEquals("Nano", pickOf("Nano", nano = true, file = true))
        assertEquals("", pickOf("Nano", nano = false, file = true))
        assertEquals("Own", pickOf("Gemma", nano = true, file = true))
        assertEquals("", pickOf("Gemma", nano = true, file = false))
    }

    @Test
    fun `preferred Nano that isn't ready leaves the first ready model running`() = runBlocking {
        with(phone) {
            val file = put("phi.litertlm")
            stored(preference = "Nano")
            assertEquals(file, models().active()?.file)
        }
    }

    @Test
    fun `automatic picks Nano when ready, else the existing file`() = runBlocking {
        with(Phone("nano")) {
            put("phi.litertlm")
            models(nanoReady = { true }).start()
            assertEquals("Nano", picked())
        }
        with(Phone("file")) {
            put("phi.litertlm")
            models(nanoReady = { false }).start()
            assertEquals("Own", picked())
        }
    }

    @Test
    fun `Nano is only asked about when it matters`() = runBlocking {
        // Asking can start its download
        val models = phone.models(nanoReady = { error("asked") })
        models.start()
        assertFalse(phone.migration().asksForNano())
        phone.stored(preference = "Gemma")
        assertFalse(phone.migration().asksForNano())
        phone.stored(preference = "Nano")
        assertTrue(phone.migration().asksForNano())

        suspend fun firstRunAsks(name: String, preference: String, runsLocalModels: Boolean = true, vararg files: String) = with(Phone(name)) {
            files.forEach { put(it) }
            stored(preference)
            migration(runsLocalModels).asksForNano()
        }
        // For the pick
        assertTrue(firstRunAsks("a", "Automatic", files = arrayOf("phi.litertlm")))
        // For the notice
        assertTrue(firstRunAsks("b", "Gemma", files = arrayOf("gemma.litertlm")))
        assertFalse(firstRunAsks("c", "Gemma", files = arrayOf("gemma.litertlm", "phi.litertlm")))
        assertFalse(firstRunAsks("d", "Automatic", runsLocalModels = false, "gemma.litertlm", "phi.litertlm"))
    }

    @Test
    fun `Nano that gives no answer is not taken for missing`() = runBlocking {
        with(Phone("file")) {
            val file = put("phi.litertlm")
            val models = models(nanoReady = { error("no AICore") })
            models.start()
            // Empty means Nano first, once it answers
            assertEquals("", picked())
            assertEquals(file, models.active()?.file)
            assertTrue(dataStore.aiGemmaFilesDeleted.get())
        }
        with(Phone("only gemma")) {
            put("gemma.litertlm")
            models(nanoReady = { error("no AICore") }).start()
            assertEquals(emptySet(), files())
            assertEquals("", picked())
            // Better one notice too many than AI that is gone without a word
            assertEquals(listOf<AiNotice>(AiNotice.GemmaRemoved), shown())
        }
    }

    @Test
    fun `restored prefer Gemma never picks an own file that is turned off`() = runBlocking {
        with(phone) {
            put("own.litertlm")
            put("catalog/${ModelCatalog.qwen3.fileName}")
            put("catalog/${ModelCatalog.qwen3Light.fileName}")
            fun health(pid: Int) = ModelHealthStore(File(dir, "health"), { _, _ -> ExitKind.Crash }, 1, pid) { 0 }
            health(2).run {
                passed(AiModelId.Qwen3, RunMode.Slow)
                passed(AiModelId.Qwen3Light, RunMode.Slow)
                begin(AiModelId.Own, RunMode.Slow, Stage.Use)
            }
            models().start()
            // Not the first in tile order
            dataStore.aiModel.set("Qwen3Light")
            stored(preference = "Gemma")

            models().restored()

            assertEquals("Qwen3Light", picked())
            assertEquals("Automatic", dataStore.aiEnginePreference.get())
        }
    }

    @Test
    fun `restore whose move fails still leaves a model that runs`() = runBlocking {
        with(phone) {
            put("catalog/${ModelCatalog.qwen3Light.fileName}")
            ModelHealthStore(File(dir, "health"), { _, _ -> ExitKind.Crash }, 1, 1) { 0 }.passed(AiModelId.Qwen3Light, RunMode.Slow)
            val models = models()
            models.start()
            dataStore.aiModel.set("Qwen3")
            stored(preference = "Gemma")
            failNextWrite = true

            models.restored()

            assertEquals("Qwen3Light", picked())
        }
    }

    @Test
    fun `notice stays when only some gemma files could be deleted`() = runBlocking {
        with(phone) {
            put("gemma-a.litertlm")
            put("gemma-b.litertlm")
            // Only this one has a cache, which can't be deleted
            cache("gemma-b.litertlm.xnnpack_cache")
            cacheDir.setWritable(false)

            models().start()

            assertEquals(setOf("models/gemma-b.litertlm", "cache/gemma-b.litertlm.xnnpack_cache"), files())
            assertEquals(listOf<AiNotice>(AiNotice.GemmaRemoved), shown())
            assertFalse(dataStore.aiGemmaFilesDeleted.get())
        }
    }

    @Test
    fun `restored old settings never replace a working pick with a missing file`() = runBlocking {
        with(phone) {
            put("catalog/${ModelCatalog.qwen3Light.fileName}")
            ModelHealthStore(File(dir, "health"), { _, _ -> ExitKind.Crash }, 1, 1) { 0 }.passed(AiModelId.Qwen3Light, RunMode.Slow)
            dataStore.aiModel.set("Qwen3Light")
            models().start()
            for (preference in listOf("Gemma", "Nano", "Automatic")) {
                stored(preference, aiHelper = "gemma.litertlm")
                models().restored()
                assertEquals("Qwen3Light", picked(), preference)
            }
            assertEquals(emptyList(), shown())
        }
    }

    @Test
    fun `restoring on a new phone without files changes nothing`() = runBlocking {
        with(phone) {
            models().start()
            stored(preference = "Gemma", aiHelper = "gemma.litertlm")
            val models = models()
            models.restored()
            assertEquals("", picked())
            assertEquals("", own())
            assertNull(models.active())
            assertEquals(emptyList(), shown())
            assertTrue(dataStore.aiGemmaFilesDeleted.get())
        }
    }

    // Cut off

    @Test
    fun `cut off at any write, the next start finishes`() = runBlocking {
        for (otherFile in listOf(true, false)) {
            var writes = 0
            do {
                val cutOff = with(Phone("cut $otherFile $writes")) {
                    put("gemma.litertlm")
                    cache("gemma.litertlm.xnnpack_cache")
                    if (otherFile) put("phi.litertlm")
                    stored(preference = "Gemma")
                    writesLeft = writes
                    val cutOff = runCatching { migration().run(nanoReady = false) }.isFailure
                    assertEquals(!cutOff, dataStore.aiGemmaFilesDeleted.get())
                    writesLeft = Int.MAX_VALUE

                    val models = models()
                    models.start()

                    assertTrue(dataStore.aiGemmaFilesDeleted.get())
                    assertEquals(if (otherFile) setOf("models/phi.litertlm") else emptySet(), files())
                    assertEquals(if (otherFile) "phi.litertlm" else null, models.active()?.file?.name)
                    assertEquals(if (otherFile) "Own" else "", picked())
                    assertEquals(if (otherFile) emptyList() else listOf<AiNotice>(AiNotice.GemmaRemoved), shown())
                    cutOff
                }
                writes++
            } while (cutOff)
            assertTrue(writes > 3)
        }
    }

    @Test
    fun `file that can't be deleted is tried again at the next start`() = runBlocking {
        with(phone) {
            put("gemma.litertlm")
            modelsDir.setWritable(false)
            val models = models()
            assertNull(models.active())
            // Nothing was removed yet
            assertEquals(emptyList(), shown())
            assertFalse(dataStore.aiGemmaFilesDeleted.get())

            modelsDir.setWritable(true)
            models().start()

            assertEquals(emptySet(), files())
            assertEquals(listOf<AiNotice>(AiNotice.GemmaRemoved), shown())
        }
    }

    @Test
    fun `full disk leaves AI usable`() = runBlocking {
        with(phone) {
            put("phi.litertlm")
            writesLeft = 0
            val models = models()
            assertNull(models.active())
            // Removing it now would delete the file the next start brings back
            assertEquals(emptyList(), UnusedModelFiles(listOf(modelsDir), models::filesInUse).list())
            writesLeft = Int.MAX_VALUE
            assertEquals("phi.litertlm", models().active()?.file?.name)
        }
    }

    // Unused files

    private fun Phone.unused(models: LocalModels = models()) = UnusedModelFiles(listOf(modelsDir, cacheDir), models::filesInUse)

    @Test
    fun `leftover files are listed as unused with their size`() = runBlocking {
        with(phone) {
            put("own.litertlm", modified = 5_000)
            cache("own.litertlm.xnnpack_cache")
            val old = put("old.litertlm")
            val oldCache = cache("old.litertlm.xnnpack_cache")
            // AI Helper's unfinished download
            val part = put("gemma.litertlm.part")
            put("catalog/${ModelCatalog.qwen3.fileName}")
            put(".download/${ModelCatalog.qwen3Light.fileName}.part")
            put(".import/new.litertlm.part")
            // Its check writes this before it is the own file
            cache("new.litertlm.xnnpack_cache")
            cache("catalog/${ModelCatalog.qwen3.fileName}.xnnpack_cache")
            put("notes.txt")
            val unused = unused()

            assertEquals(listOf(part, old, oldCache), unused.list())
            assertEquals("old.litertlm".length.toLong(), old.length())

            val kept = files() - setOf(old, oldCache, part).map { it.relativeTo(dir).path }.toSet()
            unused.removeAll()
            assertEquals(kept, files())
            assertEquals(emptyList(), unused.list())
        }
    }

    @Test
    fun `leftover that is removed after the own file is gone was never claimed`() = runBlocking {
        with(phone) {
            put("own.litertlm", modified = 5_000)
            val old = put("old.litertlm")
            val models = models()
            models.remove(AiModelId.Own)
            assertNull(models.active())
            assertEquals(listOf(old), unused(models).list())
        }
    }

    @Test
    fun `removeAll deletes what is unused at that moment`() = runBlocking {
        with(phone) {
            models().start()
            val file = put("a.litertlm")
            val models = models()
            val unused = unused(models)
            assertEquals(listOf(file), unused.list())
            import("a.litertlm", models)
            unused.removeAll()
            assertTrue(file.exists())
        }
    }

    @Test
    fun `desktop lists its old imported file`() = runBlocking {
        with(phone) {
            val file = put("gemma.litertlm")
            val cache = cache("gemma.litertlm.xnnpack_cache")
            assertEquals(listOf(file, cache), UnusedModelFiles(listOf(modelsDir, cacheDir, File(dir, "missing")), inUse = { emptySet() }).list())
        }
    }
}
