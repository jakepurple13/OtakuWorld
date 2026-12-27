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
import com.programmersbox.anime.shared.downloads.DownloadQueueSource
import com.programmersbox.anime.shared.downloads.OfflineSubtitles
import com.programmersbox.anime.shared.downloads.QueuedDownload
import com.programmersbox.anime.shared.downloads.splitEpisodeTitle
import com.programmersbox.anime.shared.downloads.videoExtensions
import com.programmersbox.kmpuiviews.downloads.DownloadSidecar
import com.programmersbox.kmpuiviews.downloads.DownloadSidecars
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import java.io.File

/** @param id the volume's UUID, or "" for the TV's own storage */
data class DownloadDrive(val id: String, val name: String, val folder: File, val freeBytes: Long, val totalBytes: Long)

data class SavedEpisode(
    val file: File,
    val show: String,
    val episode: String?,
    val sidecar: DownloadSidecar?,
    val sizeBytes: Long,
    val savedAt: Long,
    val driveId: String,
)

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
    private val queue: () -> Flow<List<QueuedDownload>> = DownloadQueueSource(context)::observe,
) {
    private val refreshes = MutableStateFlow(0)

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

    /** Newest first. */
    fun observe(): Flow<List<SavedEpisode>> = merge(
        refreshes,
        driveChanges(),
        // Not every percent of a download
        queue().map { downloads -> downloads.map { it.key to it.state } }.distinctUntilChanged(),
    )
        .conflate()
        .map { read() }
        .distinctUntilChanged()
        .flowOn(Dispatchers.IO)

    fun refresh() = refreshes.update { it + 1 }

    /**
     * Deletes [episodes] with their subtitles, sidecars and saved positions. Only videos right in the folder of a connected
     * drive are deleted, whatever the files beside them say. An episode that can't be deleted keeps everything.
     */
    suspend fun delete(episodes: List<SavedEpisode>) = withContext(Dispatchers.IO) {
        val folders = drives().map { it.folder }
        val positions = context.getSharedPreferences("videos", Context.MODE_PRIVATE).edit()
        episodes.filter { it.file.parentFile in folders && it.file.isVideo() && !it.file.isDirectory }.forEach { episode ->
            val files = OfflineSubtitles.filesOf(episode.file)
            episode.file.delete()
            if (!episode.file.exists()) {
                files.forEach(File::delete)
                positions.remove(episode.toVideoScreen().showPath)
            }
        }
        positions.apply()
        refresh()
    }

    private fun read(): List<SavedEpisode> = drives().flatMap { drive ->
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
    }.sortedByDescending { it.savedAt }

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
