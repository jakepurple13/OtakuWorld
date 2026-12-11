package com.programmersbox.manga.pagetranslate.readers

import com.programmersbox.manga.pagetranslate.models.ByteSink
import com.programmersbox.manga.pagetranslate.models.deleteFile
import com.programmersbox.manga.pagetranslate.models.moveAtomically
import com.programmersbox.manga.pagetranslate.models.openSink
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.source
import io.ktor.client.HttpClient
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.HttpHeaders
import io.ktor.http.contentLength
import io.ktor.http.isSuccess
import io.ktor.utils.io.readAvailable
import kotlinx.io.buffered

/** What a pasted link holds. */
sealed interface LinkLookup {
    /** A Hugging Face folder: its models and dictionaries, with one dictionary pre-picked when it can tell. */
    data class Folder(val models: List<RemoteFile>, val dictionaries: List<RemoteFile>, val suggestedDictionary: RemoteFile?) : LinkLookup

    /** A link to one `.onnx` model; the dictionary comes next. */
    data class SingleModel(val model: RemoteFile) : LinkLookup

    data class Failed(val message: String) : LinkLookup
}

/** A file to download: [bytes] is its size when the listing gave one; over [MAX_READER_FILE_BYTES] it can't be used. */
data class RemoteFile(val name: String, val url: String, val bytes: Long?)

sealed interface InstallProgress {
    /** [done] of [file]'s bytes copied; [total] when known. */
    data class Bytes(val file: String, val done: Long, val total: Long?) : InstallProgress

    data class Staged(val reader: StagedReader) : InstallProgress

    data class Failed(val message: String) : InstallProgress
}

/**
 * A reader's files waiting in [dir] (an absolute staging folder) for its checks and the user's
 * Save: [model] and [dictionary] are file names in [dir].
 */
data class StagedReader(
    val dir: String,
    val model: String,
    val dictionary: String,
    val source: ReaderSource,
    val guessedLanguages: List<String>,
)

/** The response validators of a download, for later update checks. */
internal class Fetched(val etag: String?, val lastModified: String?, val bytes: Long)

internal fun tooBig(name: String, max: Long) = "$name is over ${max shr 20} MB."

/**
 * Streams [url] into [target] through `<target>.part`, reporting bytes to [onBytes]. Throws with
 * a message to show on HTTP errors and files over [max] bytes; the part file is deleted on any
 * failure or cancellation.
 */
internal suspend fun HttpClient.fetchTo(
    url: String,
    name: String,
    target: String,
    max: Long,
    onBytes: suspend (done: Long, total: Long?) -> Unit,
): Fetched {
    val part = "$target.part"
    try {
        val fetched = prepareGet(url).execute { response ->
            if (!response.status.isSuccess()) error("Download failed (HTTP ${response.status.value}).")
            val total = response.contentLength()
            if (total != null && total > max) error(tooBig(name, max))
            val channel = response.bodyAsChannel()
            val done = openSink(part).copyFrom(name, total, max, onBytes) { buf -> channel.readAvailable(buf, 0, buf.size) }
            Fetched(response.headers[HttpHeaders.ETag], response.headers[HttpHeaders.LastModified], done)
        }
        moveAtomically(part, target)
        return fetched
    } catch (e: Throwable) {
        deleteFile(part)
        throw e
    }
}

/** Copies a picked [file] into [target] through `<target>.part`, like [fetchTo]. */
internal suspend fun PlatformFile.copyTo(
    name: String,
    target: String,
    total: Long?,
    max: Long,
    onBytes: suspend (done: Long, total: Long?) -> Unit,
) {
    if (total != null && total > max) error(tooBig(name, max))
    val part = "$target.part"
    try {
        source().buffered().use { input ->
            openSink(part).copyFrom(name, total, max, onBytes) { buf -> input.readAtMostTo(buf, 0, buf.size) }
        }
        moveAtomically(part, target)
    } catch (e: Throwable) {
        deleteFile(part)
        throw e
    }
}

/** Writes what [read] gives (-1 at the end) into this sink in 64 KiB steps, up to [max] bytes, then closes it; returns the byte count. */
private suspend fun ByteSink.copyFrom(
    name: String,
    total: Long?,
    max: Long,
    onBytes: suspend (done: Long, total: Long?) -> Unit,
    read: suspend (ByteArray) -> Int,
): Long {
    try {
        val buf = ByteArray(64 * 1024)
        var done = 0L
        onBytes(0, total)
        while (true) {
            val n = read(buf)
            if (n < 0) break
            if (n == 0) continue
            done += n
            if (done > max) error(tooBig(name, max))
            write(buf, 0, n)
            onBytes(done, total)
        }
        return done
    } finally {
        close()
    }
}
