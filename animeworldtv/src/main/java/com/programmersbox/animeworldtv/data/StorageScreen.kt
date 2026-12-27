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

/** What Kamel calls the files of an image. Its journal is in the same folder and has to stay: without it nothing is found again. */
private val IMAGE_FILE = Regex("""[a-z0-9_-]{1,120}\.\d+(\.tmp)?""")

/**
 * What can be deleted.
 *
 * @param episodes without those that are still downloading, as in the other two
 * @param leftovers what no episode belongs to, and installers that were used
 */
class StoredFiles(val images: List<File>, val episodes: List<SavedEpisode>, val subtitles: List<File>, val leftovers: List<File>)

class TvStorage(private val files: EpisodeFiles, private val cacheDir: File) {
    private val deletions = MutableStateFlow(0)

    /** Measured again after each change. */
    fun observe(): Flow<StoredFiles> = combine(files.observeAll(), deletions) { snapshot, _ ->
        val old = System.currentTimeMillis() - LEFT_MILLIS
        val episodes = snapshot.saved.filterNot { it.downloading }
        // Also those of a download that failed, which can try again
        val names = snapshot.queue.map { sanitizeFileName(it.key.substringAfterLast('/')) }
        val withVideo = snapshot.saved.flatMap { listOf(it.file) + OfflineSubtitles.filesOf(it.file) }.toSet()
        StoredFiles(
            images = images(),
            episodes = episodes,
            subtitles = episodes.flatMap { OfflineSubtitles.filesOf(it.file) - DownloadSidecars.videoFile(it.file) },
            leftovers = cacheDir.files { it.extension == "apk" && it.lastModified() < old } +
                snapshot.drives.flatMap { drive ->
                    drive.folder.files { file ->
                        file !in withVideo && file.extension.lowercase() !in videoExtensions && file.lastModified() < old &&
                            names.none { file.name.startsWith(it) }
                    }
                },
        )
    }.flowOn(Dispatchers.IO)

    /** False if some are still there. */
    suspend fun clearImages(): Boolean = withContext(Dispatchers.IO) { deleteAll(images()) }

    suspend fun delete(files: List<File>): Boolean = withContext(Dispatchers.IO) { deleteAll(files) }

    suspend fun deleteEpisodes(episodes: List<SavedEpisode>): Boolean = files.delete(episodes).isEmpty()

    private fun deleteAll(all: List<File>): Boolean {
        val left = all.filterNot { it.delete() || !it.exists() }
        deletions.update { it + 1 }
        return left.isEmpty()
    }

    private fun images() = cacheDir.files { IMAGE_FILE.matches(it.name) }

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
                ) { storage.delete(subtitles) }
            },
            row(
                "leftovers", "Leftovers", "Installers that were used, and files of episodes that are gone",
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
