package com.programmersbox.anime.shared.link

import android.content.ActivityNotFoundException
import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.programmersbox.anime.shared.downloads.sanitizeFileName
import com.programmersbox.sharedcomponents.notifier.InAppNotifier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.IOException
import java.io.OutputStream
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private const val TAG = "BackupFromTv"
private const val LIST_EXTENSION = ".json"

/** As much as a TV takes from a phone. */
private const val MAX_BACKUP_BYTES = 200_000_000L

/** What has to stay free. The user saves a second copy of it. */
private const val MIN_FREE_BYTES = 100_000_000L

/**
 * A backup of the TV called [tvName] that is here, and that nobody has saved yet.
 *
 * @param name without its extension
 * @param isList it is one of its lists, as a file for the import of lists
 */
class BackupOfTv internal constructor(val tvName: String, val name: String, val isList: Boolean, internal val tvId: String, internal val id: Long, internal val file: File)

/**
 * Takes a backup that the connected TV sends, and keeps it until the user has said where to save it. Listens from the start.
 *
 * @param folder its own, for the backup until then
 * @param patience how long the TV may send nothing
 */
class BackupFromTv(
    private val link: TvLink,
    private val folder: File,
    private val scope: CoroutineScope,
    private val freeBytes: () -> Long = { folder.usableSpace },
    private val patience: Duration = 60.seconds,
) {
    private class Transfer(val connection: LinkStatus.Connected, val start: BackupStart, val file: File) {
        val out: OutputStream = file.outputStream()
        val received = MutableStateFlow(0L)
        var watch: List<Job> = emptyList()
    }

    // One after the other. All that changes is only used here.
    private val oneByOne = Dispatchers.IO.limitedParallelism(1) +
        CoroutineExceptionHandler { _, e -> Log.e(TAG, "Failed: ${e::class.simpleName}") }
    private var transfer: Transfer? = null

    private val _state = MutableStateFlow<BackupOfTv?>(null)

    /** The one to ask about. */
    val state: StateFlow<BackupOfTv?> = _state.asStateFlow()

    init {
        // The app may have been killed before it was saved
        scope.launch(oneByOne) { folder.deleteRecursively() }
        scope.launch(oneByOne, start = CoroutineStart.UNDISPATCHED) {
            link.messages.collect { message ->
                withContext(oneByOne) {
                    try {
                        handle(message)
                    } catch (_: IOException) {
                        fail()
                    }
                }
            }
        }
    }

    private suspend fun handle(message: LinkMessage) {
        when (message) {
            is BackupStart -> start(message)
            is BackupData -> transfer?.let { save(it, message.bytes) }
            is BackupEnd -> transfer?.takeIf { it.start.id == message.id }?.let { finish(it) }
            else -> Unit
        }
    }

    private suspend fun start(start: BackupStart) {
        val connection = link.status.value as? LinkStatus.Connected ?: return
        // It starts over
        drop()
        folder.mkdirs()
        val problem = when {
            _state.value != null -> BackupStatus.Busy
            !link.inForeground.value -> BackupStatus.Background
            start.bytes !in 1..MAX_BACKUP_BYTES -> BackupStatus.TooBig
            start.bytes * 2 + MIN_FREE_BYTES > freeBytes() -> BackupStatus.Full
            else -> null
        }
        if (problem != null) {
            link.send(BackupReply(start.id, problem), connection)
            return
        }
        val started = try {
            Transfer(connection, start, File(folder, "${start.id}.zip"))
        } catch (_: IOException) {
            link.send(BackupReply(start.id, BackupStatus.Failed), connection)
            return
        }
        transfer = started
        started.watch = listOf(
            scope.launch(oneByOne) {
                link.status.first { it !== connection }
                if (transfer === started) drop()
            },
            scope.launch(oneByOne) {
                started.received.collectLatest {
                    delay(patience)
                    if (transfer === started) fail()
                }
            },
        )
        link.send(BackupReply(start.id, BackupStatus.Receiving), connection)
    }

    private suspend fun save(transfer: Transfer, piece: ByteArray) {
        // Nothing, so it doesn't count as progress either
        if (piece.isEmpty()) return
        val received = transfer.received.value + piece.size
        // Never more than there was space for
        if (received > transfer.start.bytes) return fail()
        transfer.out.write(piece)
        transfer.received.value = received
        link.send(BackupReply(transfer.start.id, BackupStatus.Receiving, received), transfer.connection)
    }

    private suspend fun finish(transfer: Transfer) {
        if (transfer.received.value != transfer.start.bytes) return fail()
        transfer.out.close()
        transfer.watch.forEach(Job::cancel)
        this.transfer = null
        val tv = transfer.connection.tv
        link.send(BackupReply(transfer.start.id, BackupStatus.Asking, transfer.start.bytes), transfer.connection)
        _state.value = BackupOfTv(
            tvName = tv.name,
            name = sanitizeFileName(transfer.start.name.removeSuffix(".zip").removeSuffix(LIST_EXTENSION)),
            isList = transfer.start.name.endsWith(LIST_EXTENSION),
            tvId = tv.deviceId,
            id = transfer.start.id,
            file = transfer.file,
        )
    }

    private suspend fun fail() {
        val failed = transfer ?: return
        drop()
        link.send(BackupReply(failed.start.id, BackupStatus.Failed), failed.connection)
    }

    private fun drop() {
        val dropped = transfer ?: return
        transfer = null
        try {
            dropped.out.close()
        } catch (_: IOException) {
        }
        dropped.file.delete()
        // Last, because one of them can be what runs this
        dropped.watch.forEach(Job::cancel)
    }

    /** Writes the backup of the [state] to where the user wants it, and tells the TV. False if that failed. */
    suspend fun save(open: () -> OutputStream): Boolean {
        val backup = _state.getAndUpdate { null } ?: return false
        val isSaved = withContext(Dispatchers.IO) {
            try {
                open().use { out -> backup.file.inputStream().use { it.copyTo(out) } }
                true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Another app writes it, so it can be anything
                Log.w(TAG, "Can't be saved: ${e::class.simpleName}")
                false
            }
        }
        end(backup, if (isSaved) BackupStatus.Saved else BackupStatus.Failed)
        return isSaved
    }

    /** As [save], also when the page closes meanwhile. */
    fun saveTo(uri: Uri, context: Context, notifier: InAppNotifier) {
        val resolver = context.applicationContext.contentResolver
        scope.launch {
            // The user can also choose a file that is there already, such as an older backup
            var isOurs = false
            val isSaved = save {
                val wasEmpty = resolver.isEmpty(uri)
                // "wt" also cuts off the rest of a longer file that was there
                (resolver.openOutputStream(uri, "wt") ?: throw IOException()).also { isOurs = wasEmpty }
            }
            if (isSaved) {
                notifier.success("What the TV sent was saved")
            } else {
                if (isOurs) try {
                    DocumentsContract.deleteDocument(resolver, uri)
                } catch (e: Exception) {
                    // Not every place lets the app do that
                    Log.w(TAG, "Not deleted: ${e::class.simpleName}")
                }
                notifier.error("Couldn't save what the TV sent")
            }
        }
    }

    /** False if nobody knows. */
    private fun ContentResolver.isEmpty(uri: Uri): Boolean = try {
        query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { it.moveToFirst() && !it.isNull(0) && it.getLong(0) == 0L } == true
    } catch (e: Exception) {
        // Another app answers. It may still take the file.
        Log.w(TAG, "No size: ${e::class.simpleName}")
        false
    }

    /** The user doesn't want it. */
    fun decline() {
        val backup = _state.getAndUpdate { null } ?: return
        scope.launch { end(backup, BackupStatus.Declined) }
    }

    private suspend fun end(backup: BackupOfTv, status: BackupStatus) {
        withContext(Dispatchers.IO) { backup.file.delete() }
        // The file picker is another app, and the link comes back a moment after it
        scope.launch {
            withTimeoutOrNull(1.minutes) {
                link.status.first { it is LinkStatus.Connected && it.tv.deviceId == backup.tvId && link.send(BackupReply(backup.id, status), it) }
            }
        }
    }
}

/** Asks whether and where to save a backup that a TV has sent. For the root of the app: the TV can send one at any time. */
@Composable
fun BackupFromTvDialog(backups: BackupFromTv, notifier: InAppNotifier) {
    val context = LocalContext.current
    val backup by backups.state.collectAsStateWithLifecycle()
    var isChoosing by remember(backup) { mutableStateOf(false) }
    val isList = backup?.isList == true
    val contract = remember(isList) { ActivityResultContracts.CreateDocument(if (isList) "application/json" else "application/zip") }
    val picker = rememberLauncherForActivityResult(contract) { uri ->
        if (uri == null) isChoosing = false else backups.saveTo(uri, context, notifier)
    }
    val asked = backup ?: return
    if (!isChoosing) AlertDialog(
        // Not by a touch beside it: it took a while to get here
        onDismissRequest = {},
        icon = { Icon(Icons.Default.Tv, contentDescription = null) },
        title = { Text(if (asked.isList) "Save the list “${asked.name}”?" else "Save the backup of ${asked.tvName}?") },
        text = {
            Text(
                if (asked.isList) "${asked.tvName} has sent it to this phone. You can import it here or on another device."
                else "The TV has sent it to this phone. Anybody who can open the file sees your lists and what you watched."
            )
        },
        confirmButton = {
            TextButton(
                onClick = {
                    try {
                        picker.launch(asked.name + if (asked.isList) LIST_EXTENSION else ".zip")
                        isChoosing = true
                    } catch (_: ActivityNotFoundException) {
                        notifier.error("This phone has no app to choose a folder with")
                    }
                }
            ) { Text("Choose where") }
        },
        dismissButton = { TextButton(onClick = backups::decline) { Text("Don't save") } },
    )
}
