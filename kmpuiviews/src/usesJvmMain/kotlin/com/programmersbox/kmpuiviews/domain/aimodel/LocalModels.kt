package com.programmersbox.kmpuiviews.domain.aimodel

import com.programmersbox.datastore.DataStoreHandling
import com.programmersbox.kmpuiviews.domain.aitext.aiModelIdOf
import com.programmersbox.kmpuiviews.domain.aitext.modelimport.ModelImporter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.FileNotFoundException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlin.time.Duration.Companion.seconds

data class InstalledModel(val id: AiModelId, val file: File, val mode: RunMode)

/**
 * Decides which model file answers, and remembers the ones that crash. Gemini Nano has no file, so it is
 * never in [ready] or [active]. It only counts here when another model has to take over the pick.
 */
class LocalModels(
    private val modelsDir: File,
    /** Where the runtime writes its weight cache, named after the model file. */
    private val cacheDir: File,
    private val dataStore: DataStoreHandling,
    private val health: ModelHealthStore,
    private val notices: AiNotices,
    private val runner: LocalModelRunner,
    private val nanoReady: suspend () -> Boolean,
    /** [DeviceSpecs.runsLocalModels]. When false, the runtime is never touched. */
    private val runsLocalModels: Boolean,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    private val startLock = Mutex()

    @Volatile
    private var started = false

    /** After a crash, AI stays quiet until the user starts it. */
    suspend fun waitsForTap(): Boolean {
        start()
        return health.waitsForTap.value
    }

    suspend fun userStarted() {
        start()
        health.userStarted()
    }

    /**
     * Counts a crash from last time, then moves the pick off a model that can't run. Every other call runs
     * this first if nobody has yet. A failure is only logged, so it can't take AI down with it.
     */
    suspend fun start() {
        if (started) return
        startLock.withLock {
            if (started) return
            logged { findOldFile() }
            logged { health.settle { found -> found.forEach { notices.add(it.withSuccessor()) } } }
            logged { movePick() }
            started = true
        }
    }

    /** The model files that can answer now, in tile order. */
    suspend fun ready(): List<InstalledModel> {
        start()
        return readyFiles()
    }

    /** The picked model file when it is ready, else the first ready one. Null when there is none. */
    suspend fun active(): InstalledModel? {
        val ready = ready()
        val picked = picked()
        return ready.firstOrNull { it.id == picked } ?: ready.firstOrNull()
    }

    /** The file of [id] on this phone, whether or not it can run. */
    suspend fun fileOf(id: AiModelId): File? {
        val ownName = dataStore.aiOwnModelFile.get()
        return withContext(io) {
            val files = modelFiles()
            when (id) {
                AiModelId.Nano -> null
                // The user's own file can have an offered model's name.
                AiModelId.Qwen3, AiModelId.Qwen3Light ->
                    files.firstOrNull { it.name == ModelCatalog.spec(id)?.fileName && it.name != ownName }
                AiModelId.Own -> files.firstOrNull { it.name == ownName }
                    ?: files.filter { catalogIdOf(it) == null }.maxByOrNull { it.lastModified() }
            }
        }
    }

    /** Answers with the [active] model. Throws on collect when there is none. */
    fun generate(system: String, user: String): Flow<String> = flow {
        val model = active() ?: error("No model file is ready")
        val fastFirst = model.mode == RunMode.Fast
        var marked = false
        var mode = model.mode
        emitAll(
            runner.generate(
                file = model.file,
                fast = fastFirst,
                system = system,
                user = user,
                onLoad = { fast ->
                    // The file can be gone by now, and the native library may abort on a bad path.
                    if (!model.file.isFile) throw FileNotFoundException(model.file.name)
                    mode = if (fast) RunMode.Fast else RunMode.Slow
                    health.begin(model.id, mode, Stage.Use)
                    marked = true
                },
                onSettled = { answered ->
                    if (marked) health.end()
                    // Text that fails in both modes says nothing about fast mode, so only an answer counts.
                    if (answered && fastFirst && mode == RunMode.Slow) health.useSlowMode(model.id)
                },
            )
        )
    }.flowOn(io)

    /**
     * Loads [file] once in [mode]. Throws when it doesn't work. When it is the installed file of [id], this also
     * remembers that [id] works. A file that isn't in place yet says nothing about [id] until [install].
     */
    suspend fun check(id: AiModelId, file: File, mode: RunMode) {
        if (!runsLocalModels) throw UnsupportedOperationException("This phone can't run model files")
        start()
        val newFile = file.absoluteFile != fileOf(id)?.absoluteFile
        withContext(io) {
            runner.check(
                file = file,
                fast = mode == RunMode.Fast,
                onLoad = { health.begin(id, mode, Stage.Check, newFile) },
                onSettled = { health.end() },
            )
        }
        if (!newFile) health.passed(id, mode)
    }

    /**
     * Puts the user's [checked] file in place as [AiModelId.Own], after the running answer, and deletes the file
     * named [replacing]. Cancelling while it waits changes nothing.
     */
    suspend fun install(checked: File, replacing: String?) {
        start()
        runner.whileUnloaded {
            withContext(NonCancellable + io) {
                // A downloaded model goes away when its file is deleted or overwritten.
                val replaced = AiModelId.entries.filter {
                    val name = fileOf(it)?.name
                    name != null && (name == replacing || name == checked.name)
                }
                Files.move(checked.toPath(), File(modelsDir, checked.name).toPath(), StandardCopyOption.REPLACE_EXISTING)
                replaced.forEach { health.forget(it) }
                dataStore.aiOwnModelFile.set(checked.name)
                health.passed(AiModelId.Own, RunMode.Slow)
                if (replacing != null && replacing != checked.name) delete(File(modelsDir, replacing))
                // The new file takes the place of the one it replaced, also as the pick.
                dataStore.aiModel.update { if (aiModelIdOf(it) in replaced) AiModelId.Own.name else it }
            }
        }
    }

    /** Deletes [id] and its weight cache, after the running answer. Another ready model takes over the pick. */
    suspend fun remove(id: AiModelId) {
        start()
        runner.whileUnloaded {
            withContext(NonCancellable + io) {
                // Forgotten first, so a file that is still there afterwards needs a new check.
                health.forget(id)
                val file = fileOf(id) ?: return@withContext
                delete(file)
                if (id == AiModelId.Own) dataStore.aiOwnModelFile.set("")
            }
        }
        movePick()
    }

    /** Moves the pick to the first ready model when the picked file can't run, or clears it when none can. */
    suspend fun reconcile() {
        start()
        movePick()
    }

    // The functions below are also used by start(), so they must not wait for it.

    /**
     * Older versions ran the newest file whatever its name, so it becomes the user's own file. Only looked for
     * once, before anything can be downloaded. A stored name without a file is dropped, e.g. one from a restored
     * backup, or a later download with that name would count as the user's file.
     */
    private suspend fun findOldFile() {
        val files = withContext(io) { modelFiles().sortedByDescending { it.lastModified() } }
        val stored = dataStore.aiOwnModelFile.get()
        val old = if (dataStore.aiOwnModelClaimed.get()) null else files.firstOrNull()
        if (files.none { it.name == stored }) dataStore.aiOwnModelFile.set(old?.name.orEmpty())
        dataStore.aiOwnModelClaimed.set(true)
    }

    private fun modelFiles(): List<File> = modelsDir.listFiles().orEmpty()
        .filter { it.isFile && it.name.endsWith(ModelImporter.EXTENSION, ignoreCase = true) }

    private fun delete(file: File) {
        file.delete()
        cacheDir.listFiles().orEmpty().filter { it.name.startsWith(file.name) }.forEach { it.deleteRecursively() }
    }

    private suspend fun readyFiles(): List<InstalledModel> {
        if (!runsLocalModels) return emptyList()
        return AiModelId.entries.mapNotNull { id ->
            val file = fileOf(id) ?: return@mapNotNull null
            val state = health.changes.value[id] ?: startingHealth(id)
            // The user's own file is only put in place after its check.
            val checked = state.checked || id == AiModelId.Own
            InstalledModel(id, file, state.mode).takeIf { checked && !state.turnedOff }
        }
    }

    private suspend fun picked(): AiModelId? = aiModelIdOf(dataStore.aiModel.get())

    private suspend fun movePick() {
        val picked = picked()
        // Nano can be not ready for a moment, e.g. while Android downloads it.
        if (picked == null || picked == AiModelId.Nano || readyFiles().any { it.id == picked }) return
        val next = firstReady()?.name.orEmpty()
        dataStore.aiModel.update { if (it == picked.name) next else it }
    }

    private suspend fun firstReady(): AiModelId? =
        if (nanoIsReady()) AiModelId.Nano else readyFiles().firstOrNull()?.id

    private suspend fun AiNotice.withSuccessor(): AiNotice {
        if (this !is AiNotice.TurnedOff) return this
        val picked = picked()
        // It was not the model in use when another one is picked, or when one before it is ready.
        val next = firstReady()?.takeIf { picked == id || (picked == null && it > id) }
        return copy(switchedTo = next)
    }

    /** Asks Android, which may not answer. */
    private suspend fun nanoIsReady(): Boolean = try {
        withTimeoutOrNull(NANO_TIMEOUT) { nanoReady() } ?: false
    } catch (e: Exception) {
        currentCoroutineContext().ensureActive()
        e.printStackTrace()
        false
    }

    private suspend fun logged(block: suspend () -> Unit) {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    companion object {
        private val NANO_TIMEOUT = 5.seconds

        /** The offered model that [file] is, going by its name. */
        fun catalogIdOf(file: File): AiModelId? =
            AiModelId.entries.firstOrNull { ModelCatalog.spec(it)?.fileName == file.name }
    }
}
