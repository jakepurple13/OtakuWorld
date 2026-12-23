package com.programmersbox.kmpuiviews.domain.aimodel

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID

/** [Check] is the test before a model may be used, [Use] is a real answer. */
enum class Stage { Check, Use }

/** Why an earlier process ended. [Unknown] counts as a crash. */
enum class ExitKind { Crash, LowMemory, Other, Unknown }

fun interface ExitReasons {
    fun kindOf(pid: Int, sinceMillis: Long): ExitKind
}

@Serializable
data class Health(
    val checked: Boolean = false,
    val mode: RunMode,
    val checkCrashed: Boolean = false,
    val turnedOff: Boolean = false,
    /** Android ended the app for its memory during the last check, so that check has no result. */
    val checkStopped: Boolean = false,
) {
    /** The file was checked, or its check ended the app. */
    val hasResult: Boolean get() = checked || checkCrashed || checkStopped || turnedOff
}

/** What a model that isn't in [ModelHealthStore.changes] counts as. */
fun startingHealth(id: AiModelId) =
    Health(mode = if (ModelCatalog.spec(id)?.fastFirst == true) RunMode.Fast else RunMode.Slow)

/**
 * Remembers which models crash this phone. The native library can kill the whole app, so [begin] leaves a
 * marker on disk and [end] removes it. A marker from an earlier process means that step ended the app.
 */
class ModelHealthStore(
    private val dir: File,
    private val exits: ExitReasons,
    private val versionCode: Long,
    private val pid: Int,
    private val now: () -> Long,
) {
    @Serializable
    private data class Attempt(
        val id: AiModelId,
        val mode: RunMode,
        val stage: Stage,
        val newFile: Boolean,
        val pid: Int,
        /** [ModelHealthStore.run] of the process that wrote it. */
        val run: String,
        val startedAt: Long,
    )

    @Serializable
    private data class Settled(val attempt: Attempt, val notices: List<AiNotice>)

    @Serializable
    private data class Saved(
        val versionCode: Long,
        val models: Map<AiModelId, Health> = emptyMap(),
        val lowMemoryKills: Int = 0,
        /** The last marker that was counted, in case the app ends before that marker is deleted. */
        val settled: Settled? = null,
        val waitsForTap: Boolean = false,
    )

    private val attemptFile = File(dir, "attempt.json")
    private val healthFile = File(dir, "health.json")

    // Guards both files and [saved]. Not a Mutex, because begin and end can't suspend.
    private val lock = Any()
    private var saved: Saved? = null

    // Tells this process's markers from older ones. A pid can come back after a reboot.
    private val run = UUID.randomUUID().toString()

    /** The marker this process already told the user about, in case it couldn't be deleted. */
    private var reported: Attempt? = null

    private val _changes = MutableStateFlow<Map<AiModelId, Health>>(emptyMap())

    /** Only models that something is known about. Empty until [settle]. */
    val changes: StateFlow<Map<AiModelId, Health>> = _changes.asStateFlow()

    private val _waitsForTap = MutableStateFlow(false)

    /** After a crash, AI stays quiet until the user starts it or updates the app. Kept across restarts. */
    val waitsForTap: StateFlow<Boolean> = _waitsForTap.asStateFlow()

    /**
     * Call once per start, before any model runs. Returns what to tell the user about the last process.
     * [store] gets the same notices before the marker is deleted, so an app that ends here doesn't lose them.
     * It may get them again at the next start.
     */
    suspend fun settle(store: suspend (List<AiNotice>) -> Unit = {}): List<AiNotice> =
        withContext(NonCancellable + Dispatchers.IO) {
            val result = synchronized(lock) { countMarker() } ?: return@withContext emptyList()
            val stored = try {
                if (result.notices.isNotEmpty()) store(result.notices)
                true
            } catch (e: Exception) {
                e.printStackTrace()
                false
            }
            // Without a saved result the marker has to stay, or the crash would be forgotten.
            if (result.saved && stored) synchronized(lock) {
                // An answer may have started in the meantime, with a marker of its own.
                if (readAttempt() == result.attempt) deleteAttempt()
            }
            result.notices
        }

    private class Counted(val attempt: Attempt, val notices: List<AiNotice>, val saved: Boolean)

    /** Null when no earlier process left a marker that still has to be reported. */
    private fun countMarker(): Counted? {
        val before = load()
        // Before the marker is counted, so a crash just before the update still turns the model off.
        val current = if (before.versionCode == versionCode) before else before.copy(
            versionCode = versionCode,
            models = before.models.mapValues { it.value.copy(turnedOff = false) },
            waitsForTap = false,
        )
        val attempt = readAttempt()
        if (attempt == null || attempt.run == run || attempt == reported) {
            if (current != before) save(current)
            // Cut off while it was written, so the model never started.
            if (attempt == null) deleteAttempt()
            return null
        }

        val next = if (current.settled?.attempt == attempt) current else current.count(attempt)
        reported = attempt
        val notices = next.settled?.notices.orEmpty()
        return Counted(attempt, notices, save(next))
    }

    /**
     * On disk before this returns. If that fails the model still runs, just without protection.
     * [newFile] means the user's own file is being replaced by the one in this check, so a crash says
     * nothing about the current one.
     */
    fun begin(id: AiModelId, mode: RunMode, stage: Stage, newFile: Boolean = false) {
        if (id == AiModelId.Nano) return
        synchronized(lock) {
            try {
                dir.mkdirs()
                attemptFile.writeSynced(Json.encodeToString(Attempt(id, mode, stage, newFile, pid, run, now())))
            } catch (e: Exception) {
                e.printStackTrace()
                // An older marker would blame the wrong attempt.
                deleteAttempt()
            }
            val saved = load()
            val health = saved.models[id]
            if (stage == Stage.Check && !newFile && health?.checkStopped == true) {
                save(saved.copy(models = saved.models + (id to health.copy(checkStopped = false))))
            }
        }
    }

    /** The answer finished, failed normally or was cancelled. */
    fun end() = synchronized(lock) { deleteAttempt() }

    suspend fun passed(id: AiModelId, mode: RunMode) = change(id) { Health(checked = true, mode = mode) }

    suspend fun useSlowMode(id: AiModelId) = change(id) { it.copy(mode = RunMode.Slow) }

    suspend fun tryFastAgain(id: AiModelId) = change(id) { it.copy(mode = RunMode.Fast) }

    suspend fun forget(id: AiModelId) = change(id) { null }

    /** Also right before [settle]. */
    suspend fun isTurnedOff(id: AiModelId): Boolean = locked { load().models[id]?.turnedOff == true }

    suspend fun userStarted() = locked {
        val saved = load()
        if (saved.waitsForTap) save(saved.copy(waitsForTap = false))
        Unit
    }

    private suspend fun change(id: AiModelId, block: (Health) -> Health?) = locked {
        val saved = load()
        val health = block(saved.models[id] ?: startingHealth(id))
        save(saved.copy(models = if (health == null) saved.models - id else saved.models + (id to health)))
        Unit
    }

    private fun Saved.count(attempt: Attempt): Saved = when (exits.kindOf(attempt.pid, attempt.startedAt)) {
        ExitKind.Other -> copy(settled = Settled(attempt, emptyList()))
        ExitKind.LowMemory -> {
            // Nothing lighter to suggest for Light itself.
            val kills = if (attempt.id == AiModelId.Qwen3Light) lowMemoryKills else lowMemoryKills + 1
            val suggest = kills == 2 && lowMemoryKills == 1
            val stopped = if (attempt.stage == Stage.Check && !attempt.newFile) {
                mapOf(attempt.id to (models[attempt.id] ?: startingHealth(attempt.id)).copy(checkStopped = true))
            } else emptyMap()
            copy(
                models = models + stopped,
                lowMemoryKills = kills,
                settled = Settled(attempt, if (suggest) listOf(AiNotice.TryLight) else emptyList()),
            )
        }
        ExitKind.Crash, ExitKind.Unknown -> crashed(attempt).copy(waitsForTap = true)
    }

    private fun Saved.crashed(attempt: Attempt): Saved {
        val id = attempt.id
        if (attempt.newFile) {
            return copy(settled = Settled(attempt, listOf(AiNotice.OwnFileCrashed)))
        }
        val old = models[id] ?: startingHealth(id)
        val turnedOff = attempt.mode == RunMode.Slow
        val notice = when {
            turnedOff -> AiNotice.TurnedOff(id, switchedTo = null)
            // A model that passed before only failed to go back to fast mode.
            attempt.stage == Stage.Check && !old.checked -> AiNotice.CheckCrashed(id)
            else -> AiNotice.NowSlower(id)
        }
        val health = old.copy(
            mode = RunMode.Slow,
            checkCrashed = old.checkCrashed || attempt.stage == Stage.Check,
            turnedOff = old.turnedOff || turnedOff,
        )
        return copy(models = models + (id to health), settled = Settled(attempt, listOf(notice)))
    }

    private suspend fun <T> locked(block: () -> T): T = withContext(Dispatchers.IO) { synchronized(lock) { block() } }

    private fun load(): Saved = saved ?: (read<Saved>(healthFile) ?: Saved(versionCode)).also {
        saved = it
        _changes.value = it.models
        _waitsForTap.value = it.waitsForTap
    }

    /** Memory always gets [value], so this process acts on it even when the disk is full. */
    private fun save(value: Saved): Boolean {
        saved = value
        _changes.value = value.models
        _waitsForTap.value = value.waitsForTap
        return try {
            dir.mkdirs()
            val temp = File(dir, "health.json.tmp")
            temp.writeSynced(Json.encodeToString(value))
            Files.move(temp.toPath(), healthFile.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            true
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }

    private fun readAttempt(): Attempt? = read(attemptFile)

    private fun deleteAttempt() {
        try {
            Files.deleteIfExists(attemptFile.toPath())
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private inline fun <reified T> read(file: File): T? {
        if (!file.isFile) return null
        return try {
            Json.decodeFromString<T>(file.readText())
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    private fun File.writeSynced(text: String) = FileOutputStream(this).use {
        it.write(text.encodeToByteArray())
        it.fd.sync()
    }
}
