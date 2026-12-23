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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.update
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
 * never in [ready] or [active]. It only counts here when it is picked or has to take over the pick.
 */
class LocalModels(
    private val modelsDir: File,
    /** Where the runtime writes its weight cache, named after the model file. */
    private val cacheDir: File,
    private val dataStore: DataStoreHandling,
    private val health: ModelHealthStore,
    private val notices: AiNotices,
    private val runner: LocalModelRunner,
    private val oldFiles: ModelFileMigration,
    /** Moves old AI settings. Runs before anything here looks at them. */
    private val moveSettings: suspend () -> Unit,
    /** Throws when Android can't tell. */
    private val nanoReady: suspend () -> Boolean,
    /** [DeviceSpecs.runsLocalModels]. When false, the runtime is never touched. */
    private val runsLocalModels: Boolean,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    private val startLock = Mutex()

    // Held while the own file and its stored name don't match.
    private val ownFileLock = Mutex()

    @Volatile
    private var started = false

    private val _fileChanges = MutableStateFlow(0)

    /** Counts files that were added or deleted here. */
    val fileChanges: StateFlow<Int> = _fileChanges.asStateFlow()

    /** After a crash, AI stays quiet until the user starts it. */
    suspend fun waitsForTap(): Boolean {
        start()
        return health.waitsForTap.value
    }

    /** [waitsForTap] as it changes. */
    val waiting: Flow<Boolean> = flow {
        start()
        emitAll(health.waitsForTap)
    }

    suspend fun userStarted() {
        start()
        health.userStarted()
    }

    /**
     * Moves settings and files from older versions, counts a crash from last time, then moves the pick off a
     * model that can't run. Every other call runs this first if nobody has yet. A failure is only logged, so
     * it can't take AI down with it.
     */
    suspend fun start() {
        if (started) return
        startLock.withLock {
            if (started) return
            logged { moveSettings() }
            logged { moveOldFiles() }
            logged { health.settle { found -> found.forEach { notices.add(it.withSuccessor()) } } }
            logged { dropOldCaches() }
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
            when (id) {
                AiModelId.Nano -> null
                AiModelId.Qwen3, AiModelId.Qwen3Light ->
                    ModelCatalog.spec(id)?.let { catalogFile(modelsDir, it) }?.takeIf { it.isFile }
                // Never a guess: any other file here was not picked or not checked.
                AiModelId.Own -> modelsDir.modelFiles().firstOrNull { it.name == ownName }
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
                    if (mode == RunMode.Slow) dropFastCache(model.id, model.file)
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
        val before = health.changes.value[id]?.mode
        withContext(io) {
            runner.check(
                file = file,
                fast = mode == RunMode.Fast,
                onLoad = {
                    // Removed while this waited, and the native library may abort on a bad path.
                    if (!file.isFile) throw FileNotFoundException(file.name)
                    if (mode == RunMode.Slow) dropFastCache(id, file)
                    health.begin(id, mode, Stage.Check, newFile)
                },
                onSettled = { health.end() },
            )
        }
        if (newFile) return
        health.passed(id, mode)
        if (before == RunMode.Slow && mode == RunMode.Fast) {
            runner.whileUnloaded { withContext(io) { dropCache(file, RunMode.Slow) } }
        }
    }

    /**
     * Puts the user's [checked] file in place as [AiModelId.Own] and the model in use, after the running answer.
     * Deletes the own file before it, never a downloaded model. Cancelling while it waits changes nothing.
     */
    suspend fun install(checked: File) {
        start()
        runner.whileUnloaded {
            withContext(NonCancellable + io) {
                val old = fileOf(AiModelId.Own)
                ownFileLock.withLock {
                    Files.move(checked.toPath(), File(modelsDir, checked.name).toPath(), StandardCopyOption.REPLACE_EXISTING)
                    dataStore.aiOwnModelFile.set(checked.name)
                }
                health.passed(AiModelId.Own, RunMode.Slow)
                if (old != null && old.name != checked.name) delete(old)
                dataStore.aiModel.set(AiModelId.Own.name)
                _fileChanges.update { it + 1 }
            }
        }
    }

    /** Makes [id] the model in use, after the running answer. Returns false when it isn't ready, e.g. removed by now. */
    suspend fun pick(id: AiModelId): Boolean {
        start()
        var ready = false
        runner.whileUnloaded {
            currentCoroutineContext().ensureActive()
            ready = id == AiModelId.Nano || readyFiles().any { it.id == id }
            if (ready) dataStore.aiModel.set(id.name)
        }
        return ready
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
                _fileChanges.update { it + 1 }
            }
        }
        movePick()
    }

    /** Call after a backup was restored and [AiSettingsMigration] ran: moves the old model choice it may have brought. */
    suspend fun restored() {
        start()
        logged { ownFileLock.withLock { moveOldFiles() } }
        logged { movePick() }
    }

    /** Names of the files [UnusedModelFiles] must keep: the own file and one being imported. */
    suspend fun filesInUse(): Set<String> {
        start()
        return ownFileLock.withLock {
            withContext(io) {
                // Until the old files were moved over, nobody knows which one is the user's.
                if (!dataStore.aiGemmaFilesDeleted.get()) return@withContext modelsDir.modelFiles().mapTo(mutableSetOf()) { it.name }
                val importing = File(modelsDir, ModelImporter.STAGING_DIR).list().orEmpty().mapNotNull(::modelNameOf)
                (importing + dataStore.aiOwnModelFile.get()).toSet()
            }
        }
    }

    // The functions below are also used by start(), so they must not wait for it.

    private suspend fun moveOldFiles() = oldFiles.run(
        nanoReady = if (oldFiles.asksForNano()) askNano() else false,
        ownTurnedOff = health.isTurnedOff(AiModelId.Own),
    )

    private fun delete(file: File) {
        file.delete()
        cachesOf(file).forEach { it.deleteRecursively() }
    }

    private fun cachesOf(file: File) = cacheDirOf(file, cacheDir).listFiles().orEmpty().filter { it.name.startsWith(file.name) }

    /** Deletes the weight cache [file] has for [mode]. Only while no model is loaded. */
    private fun dropCache(file: File, mode: RunMode) =
        cachesOf(file).filter { cacheMode(it.name.removePrefix(file.name)) == mode }.forEach { it.deleteRecursively() }

    /** Before a load in slower mode. Keeps the cache of a model whose fast mode may still work next time. */
    private fun dropFastCache(id: AiModelId, file: File) {
        val known = health.changes.value[id]
        if (known?.checked != true || known.mode == RunMode.Slow) dropCache(file, RunMode.Fast)
    }

    /** For models that moved to slower mode because of a crash. Nothing is loaded before [start] ends. */
    private suspend fun dropOldCaches() = withContext(io) {
        AiModelId.entries.forEach { id ->
            val file = fileOf(id) ?: return@forEach
            if ((health.changes.value[id] ?: startingHealth(id)).mode == RunMode.Slow) dropCache(file, RunMode.Fast)
        }
    }

    private suspend fun readyFiles(): List<InstalledModel> {
        if (!runsLocalModels) return emptyList()
        return AiModelId.entries.mapNotNull { id ->
            val file = fileOf(id) ?: return@mapNotNull null
            val state = health.changes.value[id] ?: startingHealth(id)
            // The user's own file is only put in place after its check, or it already ran in an older version.
            val checked = state.checked || id == AiModelId.Own
            InstalledModel(id, file, state.mode).takeIf { checked && !state.turnedOff }
        }
    }

    private suspend fun picked(): AiModelId? = aiModelIdOf(dataStore.aiModel.get())

    /** Moves the pick to the first ready model when the picked file can't run, or clears it when none can. */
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

    private suspend fun nanoIsReady(): Boolean = askNano() == true

    /** Asks Android. Null when it doesn't answer. */
    private suspend fun askNano(): Boolean? = try {
        withTimeoutOrNull(NANO_TIMEOUT) { nanoReady() }
    } catch (e: Exception) {
        currentCoroutineContext().ensureActive()
        e.printStackTrace()
        null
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

        /** Downloaded models live here, so the user's own file can have the same name. */
        private const val CATALOG_DIR = "catalog"

        fun catalogFile(modelsDir: File, spec: ModelSpec) = File(modelsDir, "$CATALOG_DIR/${spec.fileName}")

        /** The mode that wrote a weight cache, by what LiteRT-LM puts after the model's file name. Null for any other file. */
        private fun cacheMode(ending: String): RunMode? = when {
            "mldrift" in ending -> RunMode.Fast
            "xnnpack" in ending -> RunMode.Slow
            else -> null
        }

        /** Where the weight cache of [file] goes. It is named after the file, so it needs the same split. */
        fun cacheDirOf(file: File, cacheDir: File) =
            if (file.parentFile?.name == CATALOG_DIR) File(cacheDir, CATALOG_DIR) else cacheDir
    }
}
