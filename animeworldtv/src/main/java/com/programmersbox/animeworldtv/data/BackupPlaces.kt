package com.programmersbox.animeworldtv.data

import com.programmersbox.anime.shared.downloads.uniqueBaseName
import com.programmersbox.anime.shared.link.forBackup
import com.programmersbox.animeworldtv.downloads.DownloadDrive
import com.programmersbox.animeworldtv.downloads.EpisodeFiles
import com.programmersbox.animeworldtv.setup.SetupParts
import com.programmersbox.kmpuiviews.utils.Backup
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.time.LocalDate
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

/**
 * What a backup of this TV has, with its names for the user. The phone's settings aren't here, and neither is its part with
 * keys: a backup is a file that anybody can read.
 */
internal val BackupParts: Map<String, String> = SetupParts + (TV_SETTINGS_KEY to "Settings")

sealed interface BackupPlace {
    /** Not used by another place. */
    val key: String
    val name: String

    /** The app's own folder on a drive, so it needs no permission. */
    data class Drive(val drive: DownloadDrive) : BackupPlace {
        override val key get() = "drive:${drive.id}"
        override val name get() = drive.name
        internal val folder get() = File(drive.folder.parentFile, "Backups")
    }

    /** A linked phone that is connected and can take a backup. */
    data class Phone(val id: String, override val name: String) : BackupPlace {
        override val key get() = "phone:$id"
    }
}

/** @param file null for one on a phone */
data class SavedBackup(val name: String, val place: BackupPlace, val sizeBytes: Long, val savedAt: Long, val file: File?)

/** @param message for the user */
class BackupException(override val message: String) : Exception(message)

/** What a drive needs besides the file itself. */
private const val SPARE_BYTES = 1024 * 1024L
internal const val UNFINISHED = ".part"

/**
 * Where backups can be: the app's own folder on each drive, and a linked phone.
 *
 * @param work for what isn't finished
 * @param rowsOnly copies a backup without the rows that are deleted, and returns the parts that a restore can read
 * @param sendToPhone throws a [BackupException] if the phone didn't save it
 */
class BackupPlaces(
    private val files: EpisodeFiles,
    private val backup: Backup,
    private val work: File,
    scope: CoroutineScope,
    private val rowsOnly: suspend (from: File, to: File) -> Set<String>,
    phones: Flow<List<BackupPlace.Phone>>,
    private val sendToPhone: suspend (file: File, name: String, phone: BackupPlace.Phone) -> Unit,
    private val today: () -> LocalDate = LocalDate::now,
) {
    private val oneAtATime = Mutex()

    /** The keys of the phones that get something now. A phone takes one file at a time, and another one would end the first. */
    private val sending = ConcurrentHashMap.newKeySet<String>()
    private val isCleaned = AtomicBoolean(false)

    /** The TV's own storage first. Empty until it is known. */
    val places: StateFlow<List<BackupPlace>> =
        // Reading the linked phones can take long or fail, and the drives don't need them
        combine(files.observeDrives(), phones.onStart { emit(emptyList()) }) { drives, phones -> drives.map(BackupPlace::Drive) + phones }
            .stateIn(scope, SharingStarted.WhileSubscribed(), emptyList())

    /** Those that are connected now. */
    fun drives(): List<BackupPlace.Drive> = files.drives().map(BackupPlace::Drive)

    /** Newest first, from all drives. */
    suspend fun backups(): List<SavedBackup> = saved("zip")

    /** [backups], again when a drive comes or goes. */
    fun observeBackups(): Flow<List<SavedBackup>> = observeSaved("zip")

    internal fun observeSaved(extension: String): Flow<List<SavedBackup>> =
        files.observeDrives().map { saved(extension) }.distinctUntilChanged()

    /** The backup at this [path]. Null if it is gone, or was never one of the [backups]. */
    suspend fun find(path: String): SavedBackup? = backups().find { it.file?.path == path }

    /** Deletes the backup at this [path]. False if it is still there. */
    suspend fun delete(path: String): Boolean = withContext(Dispatchers.IO) {
        val isDeleted = find(path)?.file?.delete() == true
        files.refresh()
        isDeleted
    }

    /** The files with this [extension], whatever their names: some come from a computer. */
    internal suspend fun saved(extension: String): List<SavedBackup> = withContext(Dispatchers.IO) {
        drives().flatMap { place ->
            place.folder.listFiles().orEmpty()
                .filter { it.isFile && it.extension.equals(extension, ignoreCase = true) }
                .map { SavedBackup(it.name, place, it.length(), it.lastModified(), it) }
        }.sortedByDescending { it.savedAt }
    }

    /** Saves the [BackupParts] with these [keys]. Fails with a [BackupException], and leaves nothing behind then. */
    suspend fun save(place: BackupPlace, keys: Set<String>): Result<SavedBackup> = save(place, "animeworld-tv-${today()}", "zip") { file ->
        val all = File("${file.path}.all")
        try {
            // Needs a file to begin with
            all.createNewFile()
            val done = backup.createBackup(all.forBackup(), keys intersect BackupParts.keys) {}
                .filter { it.success }.map { it.key }
            nameOfMissing(keys, done)?.let { throw BackupException("“$it” couldn't be read, so nothing was saved") }
            nameOfMissing(keys, rowsOnly(all, file))?.let { throw BackupException("“$it” is too big for a backup, so nothing was saved") }
        } finally {
            all.delete()
        }
    }

    private fun nameOfMissing(keys: Set<String>, parts: Collection<String>) = (BackupParts - parts.toSet()).entries.find { it.key in keys }?.value

    /** Saves what [write] puts into a file as [name], or with a number if there is one with that name. */
    internal suspend fun save(place: BackupPlace, name: String, extension: String, write: suspend (File) -> Unit): Result<SavedBackup> =
        withContext(Dispatchers.IO) {
            if (place is BackupPlace.Phone && !sending.add(place.key)) {
                return@withContext Result.failure(BackupException("A file is still being sent to ${place.name}"))
            }
            val made = File(work, UUID.randomUUID().toString())
            // What was left when the app ended in the middle
            if (!isCleaned.getAndSet(true)) work.deleteRecursively()
            try {
                work.mkdirs()
                try {
                    write(made)
                } catch (_: IOException) {
                    throw BackupException("Couldn't write to this TV. It may be full.")
                }
                Result.success(
                    when (place) {
                        is BackupPlace.Drive -> oneAtATime.withLock { copy(made, place, name, extension) }
                        is BackupPlace.Phone -> {
                            sendToPhone(made, "$name.$extension", place)
                            SavedBackup("$name.$extension", place, made.length(), System.currentTimeMillis(), file = null)
                        }
                    }
                )
            } catch (e: BackupException) {
                Result.failure(e)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                Result.failure(BackupException("Couldn't save to ${place.name}"))
            } finally {
                made.delete()
                sending -= place.key
            }
        }

    /** Under another name until it is complete. Only a rename in the same folder is sure to work on every drive. */
    private fun copy(made: File, place: BackupPlace.Drive, name: String, extension: String): SavedBackup {
        // Making it took time, and the drive can be gone since
        val drive = find(place) ?: throw BackupException("${place.name} isn't connected")
        val folder = place.folder
        folder.listFiles { file -> file.name.endsWith(UNFINISHED) }.orEmpty().forEach(File::delete)
        if (drive.drive.freeBytes < made.length() + SPARE_BYTES) throw BackupException("There isn't enough space on ${place.name}")
        val unfinished = File(folder, "$name.$extension$UNFINISHED")
        try {
            folder.mkdirs()
            unfinished.outputStream().use { out ->
                made.inputStream().use { it.copyTo(out) }
                // Or a USB drive that is pulled out now would have a file with the right name and nothing in it
                out.fd.sync()
            }
            val base = uniqueBaseName(name) { File(folder, "$it.$extension").exists() }
            val file = File(folder, "$base.$extension")
            if (!unfinished.renameTo(file)) throw IOException()
            return SavedBackup(file.name, place, file.length(), file.lastModified(), file)
        } catch (_: IOException) {
            throw BackupException(if (find(place) == null) "${place.name} isn't connected" else "Couldn't write to ${place.name}")
        } finally {
            unfinished.delete()
        }
    }

    private fun find(place: BackupPlace.Drive) = drives().find { it.key == place.key }
}
