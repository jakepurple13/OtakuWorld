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

    fun save(place: BackupPlace, keys: Set<String>) = start(BackupTask.Save(place.key)) {
        "Saved as ${places.save(place, keys).getOrThrow().name}"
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
        // The sync doesn't have to wait for them
        val repos = if (TV_SETTINGS_KEY in keys) restore.repos(restore.repoLinks(file)).size else 0
        if (repos > 0) failed = failed + if (repos == 1) "1 repo link" else "$repos repo links"
        if (failed.isEmpty()) "Restored" else "Couldn't restore: ${failed.joinToString()}"
    }

    /** The user has changed something, so the last answer is out of date. */
    fun forgetLast() = _state.update { BackupWorkState(running = it.running) }

    private fun start(task: BackupTask, block: suspend () -> String) {
        val before = _state.value
        if (before.running != null || !_state.compareAndSet(before, BackupWorkState(running = task))) return
        scope.launch {
            val message = try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: BackupException) {
                e.message
            } catch (e: Exception) {
                // The message of the exception could show what is in the file
                Log.w("BackupWork", "Failed: ${e::class.simpleName}")
                "Something went wrong. Try again."
            }
            _state.value = BackupWorkState(last = task, message = message)
        }
    }
}
