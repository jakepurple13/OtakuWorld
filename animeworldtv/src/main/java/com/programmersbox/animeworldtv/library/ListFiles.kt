package com.programmersbox.animeworldtv.library

import android.util.Log
import com.programmersbox.anime.shared.downloads.sanitizeFileName
import com.programmersbox.animeworldtv.data.BackupPlace
import com.programmersbox.animeworldtv.data.BackupPlaces
import com.programmersbox.animeworldtv.data.SavedBackup
import com.programmersbox.animeworldtv.titles.titles
import com.programmersbox.favoritesdatabase.CustomList
import com.programmersbox.kmpuiviews.repository.ListRepository
import com.programmersbox.sharedcomponents.notifier.InAppNotifier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import java.util.UUID

/** Far more than the largest list. All of it is in memory while it is read. */
private const val MAX_FILE_BYTES = 4 * 1024 * 1024
private const val MAX_TEXT = 8_192

/** Lists in a file. [name] says nothing about one that is locked, whose file has its name. */
internal data class ListFile(val file: File, val name: String, val titles: Int, val place: BackupPlace)

/**
 * Lists as files, as the phone app has them, in the [places] of backups. It goes on when the page closes, and says at the
 * end how it went.
 */
class ListFiles(
    private val places: BackupPlaces,
    private val lists: ListRepository,
    private val notifier: InAppNotifier,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) {
    private val json = Json { ignoreUnknownKeys = true }

    val exportPlaces: Flow<List<BackupPlace>> = places.places

    /** Those that can be read, newest first. Again when a drive comes or goes. */
    internal val files: Flow<List<ListFile>> = places.observeSaved("json")
        .map { files -> files.mapNotNull { it.toListFile() } }
        .flowOn(Dispatchers.IO)

    private fun SavedBackup.toListFile(): ListFile? {
        val lists = read(file!!) ?: return null
        val isLocked = lists.any { it.item.useBiometric }
        return ListFile(file, if (isLocked) "Locked list" else name, lists.sumOf { it.titles.size }, place)
    }

    /** Nothing happens once the list [uuid] is locked or deleted. */
    fun export(uuid: String, place: BackupPlace) {
        launch("Couldn't export the list") {
            val list = lists.getCustomListItemFlow(uuid).first()?.takeUnless { it.item.useBiometric } ?: return@launch
            val saved = places.save(place, sanitizeFileName(list.item.name), "json") { file ->
                // Without the marks of this TV's account
                val item = list.item.copy(supabaseId = null, isDirty = true)
                val titles = list.titles.map { it.copy(supabaseId = null, isDirty = true) }
                file.writeText(Json.encodeToString(listOf(CustomList(item, titles))))
            }
            saved
                .onSuccess { notifier.success("The list was exported", "${it.name} · ${place.name}") }
                .onFailure { notifier.error("Couldn't export the list", it.message) }
        }
    }

    /** Adds them as new lists, also if they are here already. */
    internal fun import(file: ListFile) {
        launch("Couldn't import the list") {
            val found = read(file.file)
            if (found == null) {
                notifier.error("Couldn't import the list", "Its file can't be read any more")
                return@launch
            }
            found.forEach { add(it) }
            if (found.any { it.item.useBiometric }) {
                notifier.success("Imported", "A locked list doesn't show on a TV")
            } else {
                notifier.success("The list was imported", found.singleOrNull()?.item?.name)
            }
        }
    }

    private fun launch(problem: String, block: suspend () -> Unit) {
        scope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // The message could name a locked list
                Log.w("ListFiles", "Failed: ${e::class.simpleName}")
                notifier.error(problem, "Something went wrong. Try again.")
            }
        }
    }

    private suspend fun add(list: CustomList) {
        val uuid = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        // Not as the row of an account that it may have been, or the sync would take it for that one
        lists.createList(list.item.copy(uuid = uuid, time = now, supabaseId = null, updatedAt = now, isDirty = true, isDeleted = false))
        list.titles.forEach {
            lists.addItem(it.copy(uniqueId = UUID.randomUUID().toString(), uuid = uuid, supabaseId = null, updatedAt = now, isDirty = true))
        }
    }

    /** Null if there are no lists in it, or if it is too big. */
    private fun read(file: File): List<CustomList>? = try {
        // By what is read and not by the size of the file, which can change
        val bytes = file.inputStream().use { input ->
            val buffer = ByteArray(MAX_FILE_BYTES + 1)
            var count = 0
            while (count < buffer.size) {
                val more = input.read(buffer, count, buffer.size - count)
                if (more < 0) break
                count += more
            }
            if (count > MAX_FILE_BYTES) null else buffer.decodeToString(0, count)
        }
        bytes?.let { json.decodeFromString<List<CustomList>>(it) }
            ?.filterNot { it.item.isDeleted }
            ?.map { it.usable() }
            ?.takeIf { it.isNotEmpty() }
    } catch (e: IOException) {
        Log.w("ListFiles", "Can't be read: ${e::class.simpleName}")
        null
    } catch (_: IllegalArgumentException) {
        // Not a list. The message would show what is in it.
        null
    }

    /** Android can't read a row that is too big, and then the whole list is gone. */
    private fun CustomList.usable() = CustomList(
        item = item.copy(name = item.name.take(MAX_TEXT), description = item.description.take(MAX_TEXT)),
        list = list.filter { title -> !title.isDeleted && listOf(title.title, title.url, title.imageUrl, title.source).all { it.length <= MAX_TEXT } }
            .map { it.copy(description = it.description.take(MAX_TEXT)) },
    )
}
