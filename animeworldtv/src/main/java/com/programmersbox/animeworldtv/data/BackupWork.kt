package com.programmersbox.animeworldtv.data

import android.util.Log
import com.programmersbox.animeworldtv.setup.SetupRestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

sealed interface BackupTask {
    /** @param placeKey of the [BackupPlace] */
    data class Save(val placeKey: String) : BackupTask
    data class Restore(val path: String) : BackupTask
}

/**
 * @param running what is being done now
 * @param isWaiting whether a restore can't begin yet, because a sync still runs
 * @param last what was done before that
 * @param message how [last] ended, for the user
 */
data class BackupWorkState(
    val running: BackupTask? = null,
    val isWaiting: Boolean = false,
    val last: BackupTask? = null,
    val message: String? = null,
) {
    /** For the user, while a restore is [running]. */
    val restoringText get() = if (isWaiting) "Waiting for the sync to finish…" else "Restoring…"

    fun messageFor(task: BackupTask) = message.takeIf { last == task }
}

/**
 * How something ended.
 *
 * @param message for the user
 * @param restored the names of the parts that had something, and came in. If it isn't complete, also those of restores before.
 * @param isComplete whether something came in, and nothing that the user chose or that can't be read is missing
 */
data class BackupResult(val message: String, val restored: List<String> = emptyList(), val isComplete: Boolean = false)

/**
 * Saves and restores backups, one thing at a time. It goes on when the page is closed: a restore that stops halfway would leave
 * the TV with half of it.
 *
 * @param work for what isn't finished. It is only there while a restore runs, or if the app ended during one.
 * @param withoutSending runs the restore while no sync sends anything, and `onWait` before that if it has to wait for one
 */
class BackupWork(
    private val places: BackupPlaces,
    private val restore: SetupRestore,
    private val work: File,
    private val withoutSending: suspend (onWait: () -> Unit, restore: suspend (tablesRead: Set<String>) -> Unit) -> Unit,
    private val onRestored: () -> Unit,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) {
    private val _state = MutableStateFlow(BackupWorkState())
    val state: StateFlow<BackupWorkState> = _state.asStateFlow()

    /** Whether the app ended during a restore, before this one started. */
    val wasCutOff = work.exists()

    private val _lastRestore = MutableStateFlow<BackupResult?>(null)

    /** Since the app started. Unlike [state] it stays when the user goes on. */
    val lastRestore: StateFlow<BackupResult?> = _lastRestore.asStateFlow()
    private val restoredBefore get() = _lastRestore.value?.restored.orEmpty()

    fun save(place: BackupPlace, keys: Set<String>) = start(BackupTask.Save(place.key)) {
        BackupResult("Saved as ${places.save(place, keys).getOrThrow().name}", isComplete = true)
    }

    fun restore(path: String, keys: Set<String>) = start(BackupTask.Restore(path)) {
        val file = places.find(path)?.file ?: throw BackupException("This backup isn't there any more")
        val contents = restore.contents(file)
        var failed = emptyList<String>()
        try {
            // What was left when the app ended in the middle
            work.deleteRecursively()
            work.mkdirs()
            withoutSending({ _state.update { it.copy(isWaiting = true) } }) { tablesRead ->
                _state.update { it.copy(isWaiting = false) }
                failed = restore.backup(file, keys, work, onPurpose = true, tablesRead)
            }
        } finally {
            work.deleteRecursively()
            // Part of it may be here
            onRestored()
        }
        // Also those that the page couldn't offer, because they can't be read
        failed = BackupParts.filter { (key, name) -> name in failed || key in contents.counts && contents.counts[key] == null }.values.toList()
        val restored = BackupParts.filterKeys { it in keys && contents.counts[it] != 0 }.values - failed.toSet()
        // What came in before is still here
        val restoredSoFar = BackupParts.values.filter { it in restored || it in restoredBefore && it !in failed }
        // The sync doesn't have to wait for them
        val repos = if (TV_SETTINGS_KEY in keys) restore.repos(restore.repoLinks(file)).size else 0
        if (repos > 0) failed = failed + if (repos == 1) "1 repo link" else "$repos repo links"
        if (contents.isCutShort) failed = failed + "the rest of the file"
        when {
            failed.isNotEmpty() -> BackupResult("Couldn't restore: ${failed.joinToString()}", restoredSoFar)
            restored.isEmpty() -> BackupResult("There was nothing in it", restoredSoFar)
            else -> BackupResult("Restored", restored, isComplete = true)
        }
    }

    /** The user has changed something, so the last answer is out of date. */
    fun forgetLast() = _state.update { BackupWorkState(it.running, it.isWaiting) }

    private fun start(task: BackupTask, block: suspend () -> BackupResult) {
        val before = _state.value
        if (before.running != null || !_state.compareAndSet(before, BackupWorkState(running = task))) return
        scope.launch {
            val result = try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: BackupException) {
                BackupResult(e.message, restoredBefore)
            } catch (e: Exception) {
                // The message of the exception could show what is in the file
                Log.w("BackupWork", "Failed: ${e::class.simpleName}")
                BackupResult("Something went wrong. Try again.", restoredBefore)
            }
            if (task is BackupTask.Restore) _lastRestore.value = result
            _state.value = BackupWorkState(last = task, message = result.message)
        }
    }
}
