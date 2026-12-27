package com.programmersbox.animeworldtv.data

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.NavKey
import com.programmersbox.anime.shared.downloads.OfflineSubtitles
import com.programmersbox.anime.shared.downloads.sanitizeFileName
import com.programmersbox.anime.shared.downloads.sidecarIndexName
import com.programmersbox.anime.shared.downloads.videoExtensions
import com.programmersbox.animeworldtv.account.AccountPage
import com.programmersbox.animeworldtv.downloads.EpisodeFiles
import com.programmersbox.animeworldtv.downloads.SavedEpisode
import com.programmersbox.animeworldtv.downloads.sizeText
import com.programmersbox.animeworldtv.extensions.Question
import com.programmersbox.animeworldtv.extensions.QuestionPanel
import com.programmersbox.animeworldtv.settings.OpenRow
import com.programmersbox.animeworldtv.settings.rememberSave
import com.programmersbox.kmpuiviews.downloads.DownloadSidecars
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import org.koin.compose.koinInject
import java.io.File

@Serializable
data object StorageKey : NavKey

/** How old something has to be to be left over. What is younger may still be in use. */
private const val LEFT_MILLIS = 60 * 60 * 1_000L

/** What [sidecarName][com.programmersbox.anime.shared.downloads.sidecarName] gives, after the name of the episode. */
private val SUBTITLE = Regex("""\.\d{1,9}\..+\.(vtt|srt|ass|ssa)""", RegexOption.IGNORE_CASE)
private val INDEX = sidecarIndexName("")
private val OTHER_ENDINGS = listOf(INDEX, DownloadSidecars.CHAPTER_FILE) + videoExtensions.map { ".$it.part" }

/**
 * The names of the episodes that a file called [name] can belong to. More than one if there are numbers in the name of the
 * episode, and none if the app doesn't write such files.
 */
private fun episodesOf(name: String): List<String> =
    OTHER_ENDINGS.find { name.endsWith(it) }?.let { listOf(name.removeSuffix(it)) }
        ?: name.indices.filter { it > 0 && name[it] == '.' && SUBTITLE.matches(name.substring(it)) }.map { name.substring(0, it) }

/**
 * What can be deleted.
 *
 * @param episodes without those that are still downloading, as in the other two
 * @param subtitleLists says which subtitles there are. Useless without them.
 * @param leftovers what the app wrote for episodes that are gone, what isn't finished, and installers that were used
 */
class StoredFiles(
    val images: List<File>,
    val episodes: List<SavedEpisode>,
    val subtitles: List<File>,
    val subtitleLists: List<File>,
    val leftovers: List<File>,
)

/**
 * @param imageFolder where the image loader keeps what it loaded
 * @param clearImageCache the loader's own way, because it keeps a journal of the files
 */
class TvStorage(
    private val files: EpisodeFiles,
    private val cacheDir: File,
    private val imageFolder: File,
    private val clearImageCache: () -> Unit,
) {
    private val deletions = MutableStateFlow(0)

    /** Measured again after each change. */
    fun observe(): Flow<StoredFiles> = combine(files.observeAll(), deletions) { snapshot, _ ->
        val old = System.currentTimeMillis() - LEFT_MILLIS
        val episodes = snapshot.saved.filterNot { it.downloading }
        // Also those of a download that failed, which can try again
        val names = snapshot.queue.map { sanitizeFileName(it.key.substringAfterLast('/')) }
        val (subtitleLists, subtitles) = episodes
            .flatMap { OfflineSubtitles.filesOf(it.file) - DownloadSidecars.videoFile(it.file) }
            .filter { it.isFile }
            .partition { it.name.endsWith(INDEX) }
        StoredFiles(
            images = images(),
            episodes = episodes,
            subtitles = subtitles,
            subtitleLists = subtitleLists,
            leftovers = cacheDir.files { it.extension == "apk" && it.lastModified() < old } +
                listOf("restore", "backups").flatMap { folder -> File(cacheDir, folder).files { it.lastModified() < old } } +
                snapshot.drives.flatMap { drive ->
                    val unfinished = BackupPlace.Drive(drive).folder.files { it.name.endsWith(UNFINISHED) && it.lastModified() < old }
                    unfinished + leftOf(drive.folder).filter { file -> file.lastModified() < old && names.none { file.name.startsWith(it) } }
                },
        )
    }.flowOn(Dispatchers.IO)

    /** False if some are still there. */
    suspend fun clearImages(): Boolean = withContext(Dispatchers.IO) {
        clearImageCache()
        deletions.update { it + 1 }
        images().isEmpty()
    }

    suspend fun delete(files: List<File>): Boolean = withContext(Dispatchers.IO) { deleteAll(files) }

    suspend fun deleteEpisodes(episodes: List<SavedEpisode>): Boolean = files.delete(episodes).isEmpty()

    private fun deleteAll(all: List<File>): Boolean {
        val left = all.filterNot { it.delete() || !it.exists() }
        deletions.update { it + 1 }
        return left.isEmpty()
    }

    private fun images() = imageFolder.files { !it.name.startsWith("journal") }

    /** What the app wrote for episodes that aren't there. Everything else in the [folder] is the user's, and may be a video of any kind. */
    private fun leftOf(folder: File): List<File> {
        val (own, others) = folder.files { true }.map { it to episodesOf(it.name) }.partition { it.second.isNotEmpty() }
        val names = others.map { it.first.nameWithoutExtension }.toSet()
        return own.filter { (_, episodes) -> episodes.none { it in names } }.map { it.first }
    }

    private fun File.files(filter: (File) -> Boolean) = listFiles().orEmpty().filter { it.isFile && filter(it) }
}

@Composable
fun StorageScreen(storage: TvStorage = koinInject()) {
    val stored by remember(storage) { storage.observe() }.collectAsStateWithLifecycle(null)
    val save = rememberSave()
    var running by remember { mutableStateOf<String?>(null) }
    // The key of the row where something couldn't be deleted
    var failed by remember { mutableStateOf<String?>(null) }
    var question by remember { mutableStateOf<Question?>(null) }

    fun delete(key: String, action: suspend () -> Boolean) = save {
        running = key
        failed = null
        try {
            if (!action()) failed = key
        } finally {
            running = null
        }
    }

    fun row(key: String, title: String, detail: String, icon: ImageVector, bytes: Long?, onClick: () -> Unit) = OpenRow(
        key = key,
        title = title,
        detail = if (failed == key) "Some of it couldn't be deleted" else detail,
        icon = icon,
        value = when {
            running == key -> "Deleting…"
            bytes == null -> null
            else -> if (bytes == 0L) "Nothing" else sizeText(bytes)
        },
        busy = running != null,
        announces = true,
    ) { if (bytes != null && bytes > 0) onClick() }

    fun ask(key: String, count: Int, one: String, many: String, bytes: Long, text: String, action: suspend () -> Boolean) {
        question = Question(
            title = "Delete ${if (count == 1) one else "$count $many"}?",
            text = "$text ${sizeText(bytes)} will be free.",
            yes = "Delete",
            icon = Icons.Default.Delete,
            onYes = { delete(key, action) },
        )
    }

    val episodeBytes = stored?.episodes?.sumOf { it.sizeBytes }
    val subtitleBytes = stored?.subtitles?.bytes()
    AccountPage(
        title = "Free up space",
        text = "On this TV and on its USB drives",
        rows = listOf(
            row("images", "Images", "Covers load again when they are shown", Icons.Default.Image, stored?.images?.bytes()) {
                delete("images") { storage.clearImages() }
            },
            row("episodes", "Downloaded episodes", "Without those that are still downloading", Icons.Default.Download, episodeBytes) {
                val episodes = stored?.episodes.orEmpty()
                ask("episodes", episodes.size, "1 episode", "episodes", episodeBytes ?: 0, "Their subtitles are deleted too.") {
                    storage.deleteEpisodes(episodes)
                }
            },
            row("subtitles", "Subtitles", "Those of the downloaded episodes", Icons.Default.Subtitles, subtitleBytes) {
                val subtitles = stored?.subtitles.orEmpty()
                ask(
                    "subtitles", subtitles.size, "1 subtitle file", "subtitle files", subtitleBytes ?: 0,
                    "The episodes stay, but without a network they have no subtitles then.",
                ) { storage.delete(subtitles + stored?.subtitleLists.orEmpty()) }
            },
            row(
                "leftovers", "Leftovers", "Installers that were used, files of episodes that are gone, and what wasn't finished",
                Icons.Default.CleaningServices, stored?.leftovers?.bytes(),
            ) {
                val leftovers = stored?.leftovers.orEmpty()
                delete("leftovers") { storage.delete(leftovers) }
            },
        ),
    ) {
        QuestionPanel(question, onDismiss = { question = null })
    }
}

private fun List<File>.bytes() = sumOf { it.length() }
