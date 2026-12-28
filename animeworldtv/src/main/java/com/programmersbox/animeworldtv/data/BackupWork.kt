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
 * @param last what was done before that
 * @param message how [last] ended, for the user
 */
data class BackupWorkState(val running: BackupTask? = null, val last: BackupTask? = null, val message: String? = null) {
    fun messageFor(task: BackupTask) = message.takeIf { last == task }
}

/**
 * How something ended.
 *
 * @param message for the user
 * @param restored the names of the parts that came in
 * @param isComplete whether nothing of what the user chose is missing
 */
data class BackupResult(val message: String, val restored: List<String> = emptyList(), val isComplete: Boolean = false)

/**
 * Saves and restores backups, one thing at a time. It goes on when the page is closed: a restore that stops halfway would leave
 * the TV with half of it.
 *
 * @param work for what isn't finished
 * @param withoutSending runs the restore while no sync sends anything
 */
class BackupWork(
    private val places: BackupPlaces,
    private val restore: SetupRestore,
    private val work: File,
    private val withoutSending: suspend (suspend () -> Unit) -> Unit,
    private val onRestored: () -> Unit,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) {
    private val _state = MutableStateFlow(BackupWorkState())
    val state: StateFlow<BackupWorkState> = _state.asStateFlow()

    private val _lastRestore = MutableStateFlow<BackupResult?>(null)

    /** Since the app started. Unlike [state] it stays when the user goes on. */
    val lastRestore: StateFlow<BackupResult?> = _lastRestore.asStateFlow()

    fun save(place: BackupPlace, keys: Set<String>) = start(BackupTask.Save(place.key)) {
        BackupResult("Saved as ${places.save(place, keys).getOrThrow().name}", isComplete = true)
    }

    fun restore(path: String, keys: Set<String>) = start(BackupTask.Restore(path)) {
        val file = places.find(path)?.file ?: throw BackupException("This backup isn't there any more")
        var failed = emptyList<String>()
        try {
            // What was left when the app ended in the middle
            work.deleteRecursively()
            work.mkdirs()
            withoutSending { failed = restore.backup(file, keys, work, onPurpose = true) }
        } finally {
            work.deleteRecursively()
            // Part of it may be here
            onRestored()
        }
        val restored = BackupParts.filterKeys { it in keys }.values - failed.toSet()
        // The sync doesn't have to wait for them
        val repos = if (TV_SETTINGS_KEY in keys) restore.repos(restore.repoLinks(file)).size else 0
        if (repos > 0) failed = failed + if (repos == 1) "1 repo link" else "$repos repo links"
        BackupResult(if (failed.isEmpty()) "Restored" else "Couldn't restore: ${failed.joinToString()}", restored, isComplete = failed.isEmpty())
    }

    /** The user has changed something, so the last answer is out of date. */
    fun forgetLast() = _state.update { BackupWorkState(running = it.running) }

    private fun start(task: BackupTask, block: suspend () -> BackupResult) {
        val before = _state.value
        if (before.running != null || !_state.compareAndSet(before, BackupWorkState(running = task))) return
        scope.launch {
            val result = try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: BackupException) {
                BackupResult(e.message)
            } catch (e: Exception) {
                // The message of the exception could show what is in the file
                Log.w("BackupWork", "Failed: ${e::class.simpleName}")
                BackupResult("Something went wrong. Try again.")
            }
            if (task is BackupTask.Restore) _lastRestore.value = result
            _state.value = BackupWorkState(last = task, message = result.message)
        }
    }
}
