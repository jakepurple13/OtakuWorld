package com.programmersbox.animeworldtv.downloads

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Environment
import android.os.StatFs
import android.os.storage.StorageManager
import androidx.core.content.ContextCompat
import com.programmersbox.anime.shared.VideoScreen
import com.programmersbox.anime.shared.downloads.OfflineSubtitles
import com.programmersbox.anime.shared.downloads.QueuedDownload
import com.programmersbox.anime.shared.downloads.QueuedDownloadState
import com.programmersbox.anime.shared.downloads.episodeDownloadsDir
import com.programmersbox.anime.shared.downloads.readRequestFile
import com.programmersbox.anime.shared.downloads.requestFileFor
import com.programmersbox.anime.shared.downloads.sanitizeFileName
import com.programmersbox.anime.shared.downloads.splitEpisodeTitle
import com.programmersbox.anime.shared.downloads.videoExtensions
import com.programmersbox.kmpuiviews.downloads.DownloadSidecar
import com.programmersbox.kmpuiviews.downloads.DownloadSidecars
import com.programmersbox.sharedcomponents.notifier.InAppNotifier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/** @param id the volume's UUID, or "" for the TV's own storage */
data class DownloadDrive(val id: String, val name: String, val folder: File, val freeBytes: Long, val totalBytes: Long)

/** @param downloading its download is still in the queue. More files may be written for it, so it can't be deleted yet. */
data class SavedEpisode(
    val file: File,
    val show: String,
    val episode: String?,
    val sidecar: DownloadSidecar?,
    val sizeBytes: Long,
    val savedAt: Long,
    val driveId: String,
    val downloading: Boolean = false,
)

/** Whether the download with this [key] saved it. The folder and the name are all that the two have in common. */
internal fun SavedEpisode.isFrom(key: String): Boolean {
    val folder = "${file.parent}/"
    if (!key.startsWith(folder)) return false
    val name = Regex.escape(sanitizeFileName(key.removePrefix(folder)))
    // The number is there when the name was taken
    return Regex("""$name( \(\d+\))?""").matches(file.nameWithoutExtension)
}

/** Says that [count] episodes are still there after a delete. */
internal fun InAppNotifier.sayNotDeleted(count: Int) =
    error(if (count == 1) "Couldn't delete the episode" else "Couldn't delete $count episodes")

/** Whether it still waits or runs. One that failed is over. */
internal val QueuedDownload.isLive get() = state != QueuedDownloadState.Failed

/**
 * @param queue the downloads when the drives were read. For how far they are, ask [EpisodeFiles.queue].
 * @param episodeUrls those of the [queue] that are known, by the keys of the downloads
 */
data class DownloadsSnapshot(
    val drives: List<DownloadDrive>,
    val queue: List<QueuedDownload>,
    val saved: List<SavedEpisode>,
    val episodeUrls: Map<String, String>,
)

/** How long a download that was cancelled may take to delete its files. */
private const val CLEAN_UP_MILLIS = 2_000L

/** Open it with `GenericAnimeTv.playSaved`. */
fun SavedEpisode.toVideoScreen(): VideoScreen = VideoScreen(
    showPath = Uri.fromFile(file).toString(),
    showName = file.nameWithoutExtension,
    downloadOrStream = true,
    referer = "",
)

/**
 * The episodes saved in this app's own folders. Android's list of videos leaves those folders out, so they are read here.
 *
 * @param queue the downloads, which add files when they are done
 */
class EpisodeFiles(
    private val context: Context,
    val queue: () -> Flow<List<QueuedDownload>>,
) {
    private val refreshes = MutableStateFlow(0)
    private val episodeUrls = ConcurrentHashMap<String, String>()

    /** The drives that are connected, the TV's own storage first. */
    fun drives(): List<DownloadDrive> {
        val volumes = context.getSystemService(StorageManager::class.java)
        return context.getExternalFilesDirs(null).mapIndexedNotNull { index, dir ->
            if (dir == null || Environment.getExternalStorageState(dir) != Environment.MEDIA_MOUNTED) return@mapIndexedNotNull null
            val space = try {
                StatFs(dir.path)
            } catch (_: IllegalArgumentException) {
                // Pulled out a moment ago
                return@mapIndexedNotNull null
            }
            // The first folder is always the one on the TV's own storage
            val volume = if (index == 0) null else volumes.getStorageVolume(dir)
            DownloadDrive(
                id = if (index == 0) "" else volume?.uuid ?: dir.path,
                name = if (index == 0) "This TV" else volume?.getDescription(context) ?: "USB drive",
                folder = File(dir, "Episodes"),
                freeBytes = space.availableBytes,
                totalBytes = space.totalBytes,
            )
        }
    }

    /** [drives] now, and when one comes or goes. */
    fun observeDrives(): Flow<List<DownloadDrive>> = merge(refreshes, driveChanges()).conflate().map { drives() }.flowOn(Dispatchers.IO)

    /** Newest first. */
    fun observe(): Flow<List<SavedEpisode>> = observeAll().map { it.saved }.distinctUntilChanged()

    /** In one flow, so that a finished download and its file change places at once. */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeAll(): Flow<DownloadsSnapshot> = combine(
        merge(refreshes, driveChanges()),
        queue()
            // Not every percent of a download
            .distinctUntilChangedBy { downloads -> downloads.map { Triple(it.key, it.state, it.error) } }
            .transformLatest {
                emit(it)
                delay(CLEAN_UP_MILLIS)
                emit(it)
            },
    ) { _, queue -> queue }
        .conflate()
        .map { queue ->
            val drives = drives()
            DownloadsSnapshot(
                drives = drives,
                queue = queue,
                saved = read(drives, queue.live()),
                episodeUrls = buildMap { queue.forEach { row -> episodeUrl(row.key)?.let { put(row.key, it) } } },
            )
        }
        .distinctUntilChanged()
        .flowOn(Dispatchers.IO)

    fun refresh() = refreshes.update { it + 1 }

    /**
     * Deletes [episodes] with their subtitles, sidecars and saved positions. Only videos right in the folder of a connected
     * drive are deleted, whatever the files beside them say. An episode that can't be deleted keeps everything, and so does
     * one that is still downloading: what is written after this would stay behind.
     *
     * @return those that were not deleted
     */
    suspend fun delete(episodes: List<SavedEpisode>): List<SavedEpisode> = withContext(Dispatchers.IO) {
        val folders = drives().map { it.folder }
        val live = queue().first().live()
        val positions = context.getSharedPreferences("videos", Context.MODE_PRIVATE).edit()
        val left = episodes.filterNot { episode ->
            val file = episode.file
            if (file.parentFile !in folders || !file.isVideo() || file.isDirectory || live.any(episode::isFrom)) return@filterNot false
            val files = OfflineSubtitles.filesOf(file)
            // One that is gone already counts as deleted. With its folder gone too, the drive was pulled out.
            val isDeleted = file.delete() || (!file.exists() && file.parentFile?.isDirectory == true)
            if (isDeleted) {
                files.forEach(File::delete)
                positions.remove(episode.toVideoScreen().showPath)
            }
            isDeleted
        }
        positions.apply()
        refresh()
        left
    }

    /**
     * The URL of the episode that the download with this [key] saves. Two episodes can have the same name. Null when its
     * request never said so. Reads a file.
     */
    fun episodeUrl(key: String): String? {
        val request = readRequestFile(requestFileFor(episodeDownloadsDir(context), key))
        // Remembered, because the worker deletes the request a moment before the download leaves the queue
        request?.sidecar?.let { episodeUrls[key] = it.chapterUrl }
        return episodeUrls[key]
    }

    /** The keys of those that aren't over. */
    private fun List<QueuedDownload>.live() = filter { it.isLive }.map { it.key }

    private fun read(drives: List<DownloadDrive>, live: List<String>): List<SavedEpisode> = drives.flatMap { drive ->
        drive.folder.listFiles().orEmpty().filter { it.isVideo() && it.isFile }.map { file ->
            val title = splitEpisodeTitle(file.nameWithoutExtension)
            SavedEpisode(
                file = file,
                show = title.show,
                episode = title.episode,
                sidecar = DownloadSidecars.read(DownloadSidecars.videoFile(file)),
                sizeBytes = file.length(),
                savedAt = file.lastModified(),
                driveId = drive.id,
            )
        }
    }
        .map { episode -> episode.copy(downloading = live.any(episode::isFrom)) }
        .sortedByDescending { it.savedAt }

    private fun File.isVideo() = extension.lowercase() in videoExtensions

    private fun driveChanges(): Flow<Unit> = callbackFlow {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                trySend(Unit)
            }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_MEDIA_MOUNTED)
            addAction(Intent.ACTION_MEDIA_EJECT)
            addAction(Intent.ACTION_MEDIA_REMOVED)
            // They come with the path of the drive, and only a filter with its scheme gets them
            addDataScheme("file")
        }
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        // Something may have changed before the receiver was there
        trySend(Unit)
        awaitClose { context.unregisterReceiver(receiver) }
    }
}
