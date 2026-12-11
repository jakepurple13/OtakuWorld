package com.programmersbox.manga.shared.downloads

import com.programmersbox.manga.pagetranslate.cache.ChapterStore
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.createDirectories
import io.github.vinceglb.filekit.delete
import io.github.vinceglb.filekit.div
import io.github.vinceglb.filekit.write
import io.ktor.client.HttpClient
import io.ktor.client.request.headers
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsBytes
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

internal data class DownloadRequest(
    val chapterUrl: String,
    val chapterName: String,
    val mangaTitle: String,
    val imageUrls: List<String>,
    val headers: Map<String, String>,
    val itemUrl: String? = null,
    val source: String = "",
)

internal suspend fun executeDownload(
    client: HttpClient,
    request: DownloadRequest,
    maxRetries: Int = 3,
    onProgress: suspend (imagesDownloaded: Int, totalImages: Int) -> Unit,
    writeBytes: suspend (index: Int, bytes: ByteArray) -> Unit,
) {
    val urls = request.imageUrls
    onProgress(0, urls.size)

    urls.forEachIndexed { index, url ->
        var handled = false
        var attempt = 0

        while (!handled) {
            try {
                client.prepareGet(url) {
                    headers { request.headers.forEach { (k, v) -> append(k, v) } }
                }.execute { response ->
                    when {
                        response.status.isSuccess() -> {
                            writeBytes(index, response.bodyAsBytes())
                            handled = true
                        }
                        response.status.value in 400..499 -> {
                            handled = true // image unavailable, skip without retry
                        }
                        else -> throw Exception("HTTP ${response.status.value} for $url")
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                attempt++
                if (attempt > maxRetries) throw e
                delay((1L shl (attempt - 1)) * 1000L) // 1s, 2s, 4s
            }
        }

        onProgress(index + 1, urls.size)
    }
}

internal fun String.sanitize(): String = replace(Regex("[/\\\\:*?\"<>|]"), "_")

/** Written into a chapter folder before its pages download and removed once they all finished. */
internal const val INCOMPLETE_MARKER = ".downloading"

/**
 * True when [path] sits inside a hidden folder below [root], such as a chapter's `.translated/` store.
 * Those files aren't downloaded pages, so the Downloads listing skips them.
 */
internal fun isInHiddenFolder(path: String, root: String): Boolean =
    path.removePrefix(root).split('/').dropLast(1).any { it.startsWith(".") }

/**
 * A chapter folder is downloaded once it holds pages and no [INCOMPLETE_MARKER]. Folders saved
 * before the marker existed have none, so they still count.
 */
internal fun isCompleteChapter(fileNames: Array<String>?): Boolean =
    fileNames != null && INCOMPLETE_MARKER !in fileNames && fileNames.any { !it.startsWith(".") }

/**
 * Readies [destDir] for a (re-)download: creates it, writes the [INCOMPLETE_MARKER], then drops any
 * old translation store (it belongs to the old pages). The marker goes first, so a failed delete
 * still leaves the folder marked and the sweep never sees it pageless and unmarked.
 */
internal suspend fun startChapterFolder(destDir: String) {
    val dir = PlatformFile(destDir)
    dir.createDirectories()
    (dir / INCOMPLETE_MARKER).write(ByteArray(0))
    (dir / ChapterStore.DIR).delete(mustExist = false, recursively = true)
}
