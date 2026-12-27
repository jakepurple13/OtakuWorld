package com.programmersbox.kmpuiviews.domain.aimodel

import com.programmersbox.kmpuiviews.domain.aitext.modelimport.ModelImporter
import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.HttpTimeoutConfig
import io.ktor.client.request.header
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentLength
import io.ktor.utils.io.readAvailable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest

/** A download can take any time, but one that stalls fails. */
fun HttpClientConfig<*>.installModelDownloadTimeouts() {
    install(HttpTimeout) {
        connectTimeoutMillis = 30_000
        socketTimeoutMillis = 60_000
        requestTimeoutMillis = HttpTimeoutConfig.INFINITE_TIMEOUT_MS
    }
}

/**
 * Downloads a model into [DOWNLOAD_DIR], verifies it, moves it into place and loads it once. Can be cut off
 * anywhere and run again: it goes on from what is on disk.
 */
class ModelDownloader(
    private val http: HttpClient,
    private val modelsDir: File,
    private val models: LocalModels,
    private val health: ModelHealthStore,
    private val usableSpace: (File) -> Long = { it.usableSpace },
    /** Waits until a model may be loaded, which takes a lot of memory. */
    private val beforeCheck: suspend () -> Unit = {},
) {
    private class DownloadFailed(val reason: DownloadError) : Exception(reason.name)

    private val downloadDir = File(modelsDir, DOWNLOAD_DIR)

    // A cancelled job can still be finishing when its successor starts.
    private val locks = AiModelId.entries.associateWith { Mutex() }

    /**
     * Returns whether [spec] is ready and in use now. If not, the last state is the [DownloadState.Failed], or there
     * is none: the model was removed meanwhile, or an earlier check ended the app and only the user may repeat it.
     */
    suspend fun install(spec: ModelSpec, onState: (DownloadState) -> Unit): Boolean = withContext(Dispatchers.IO) {
        locks.getValue(spec.id).withLock {
            ensureActive()
            // Settles a crash from last time before anything is decided.
            models.start()
            val installed = models.fileOf(spec.id)
            if (installed != null && isChecked(spec.id)) return@withLock models.pick(spec.id)
            try {
                if (installed != null) onState(DownloadState.Checking)
                if (installed == null || !matches(installed, spec)) {
                    // With its weight cache, which is of no use to the new file
                    if (installed != null) models.remove(spec.id)
                    download(spec, onState)
                    onState(DownloadState.Checking)
                    putInPlace(spec)
                }
                check(spec)
            } catch (e: DownloadFailed) {
                onState(DownloadState.Failed(e.reason))
                false
            }
        }
    }

    /** Deletes what a stopped [install] left, once it has stopped. A model that was checked stays. */
    suspend fun discard(spec: ModelSpec) = withContext(Dispatchers.IO) {
        locks.getValue(spec.id).withLock {
            partFile(spec).delete()
            models.start()
            if (models.fileOf(spec.id) != null && !isChecked(spec.id)) models.remove(spec.id)
        }
    }

    /** Cleans up after the user cancelled or dismissed a job that was [before]. Null means there was none. */
    suspend fun clear(spec: ModelSpec, before: DownloadJob.Status?) = when (before) {
        DownloadJob.Status.Waiting, DownloadJob.Status.Running -> discard(spec)
        // A finished file is not this job's any more.
        DownloadJob.Status.Failed -> discardPartial(spec)
        DownloadJob.Status.Ended, null -> Unit
    }

    /** Deletes only the partial file. One that is already in place stays, checked or not. */
    suspend fun discardPartial(spec: ModelSpec) = withContext(Dispatchers.IO) {
        locks.getValue(spec.id).withLock { partFile(spec).delete() }
        Unit
    }

    /** How much of [spec] is on disk while it isn't complete. */
    fun partialBytes(spec: ModelSpec): Long = partFile(spec).length()

    private fun partFile(spec: ModelSpec) = File(downloadDir, "${spec.fileName}.part")

    /** True when a check of the file in place had a result, or ended the app. */
    private fun isChecked(id: AiModelId) = health.changes.value[id]?.hasResult == true

    private suspend fun download(spec: ModelSpec, onState: (DownloadState) -> Unit) {
        val part = partFile(spec)
        downloadDir.mkdirs()
        if (part.length() > spec.sizeBytes) part.delete()
        if (part.length() == spec.sizeBytes) return
        // The check writes the weight cache of the mode it starts in
        val cache = spec.cacheBytes[startingHealth(spec.id).mode] ?: 0
        val needed = spec.sizeBytes - part.length() + cache + ModelImporter.HEADROOM_BYTES
        if (usableSpace(downloadDir) < needed) throw DownloadFailed(DownloadError.NoSpace)
        onState(DownloadState.Running(part.length(), spec.sizeBytes))
        try {
            if (!request(spec, part, onState)) {
                part.delete()
                if (!request(spec, part, onState)) throw IOException("The server only sends parts")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: DownloadFailed) {
            throw e
        } catch (e: Exception) {
            e.printStackTrace()
            throw DownloadFailed(DownloadError.Network)
        }
    }

    /** Fetches what [part] is missing. Returns false when the server can't go on from there. */
    private suspend fun request(spec: ModelSpec, part: File, onState: (DownloadState) -> Unit): Boolean {
        val have = part.length()
        return http.prepareGet(spec.url) {
            // Compressed bytes would not line up with the file on disk.
            header(HttpHeaders.AcceptEncoding, "identity")
            if (have > 0) header(HttpHeaders.Range, "bytes=$have-")
        }.execute { response ->
            val status = response.status
            val start = when {
                status == HttpStatusCode.OK -> 0L
                status == HttpStatusCode.PartialContent -> if (response.rangeStart() == have) have else return@execute false
                status == HttpStatusCode.RequestedRangeNotSatisfiable && have > 0 -> return@execute false
                status.value in 400..499 && status != HttpStatusCode.RequestTimeout && status != HttpStatusCode.TooManyRequests ->
                    throw DownloadFailed(DownloadError.Unavailable)
                else -> throw IOException("HTTP ${status.value}")
            }
            // Not this model, e.g. a Wi-Fi login page. Checked before it can overwrite the partial file.
            val length = response.contentLength()
            if (length != null && start + length != spec.sizeBytes) throw IOException("Got $length bytes from $start")
            if (length == null && start < have) throw IOException("Got a whole file of unknown length")
            save(response, part, start, spec, onState)
            true
        }
    }

    private fun HttpResponse.rangeStart(): Long? =
        headers[HttpHeaders.ContentRange]?.removePrefix("bytes ")?.substringBefore('-')?.toLongOrNull()

    private suspend fun save(response: HttpResponse, part: File, start: Long, spec: ModelSpec, onState: (DownloadState) -> Unit) {
        val total = spec.sizeBytes
        val body = response.bodyAsChannel()
        val buffer = ByteArray(CHUNK_BYTES)
        var done = start
        var percent = done * 100 / total
        disk { FileOutputStream(part, start > 0) }.use { output ->
            while (true) {
                val read = body.readAvailable(buffer)
                if (read == -1) break
                // What is on disk stays: once complete, its hash decides.
                if (done + read > total) throw IOException("More than $total bytes")
                disk { output.write(buffer, 0, read) }
                done += read
                if (done * 100 / total != percent) {
                    percent = done * 100 / total
                    onState(DownloadState.Running(done, total))
                }
            }
            disk { output.fd.sync() }
        }
        if (done < total) throw IOException("The connection ended at $done of $total bytes")
    }

    private suspend fun putInPlace(spec: ModelSpec) {
        val part = partFile(spec)
        if (!matches(part, spec)) {
            part.delete()
            throw DownloadFailed(DownloadError.BadFile)
        }
        // What is known about an earlier copy must not make this one ready before its check.
        health.forget(spec.id)
        val target = LocalModels.catalogFile(modelsDir, spec)
        disk {
            target.parentFile?.mkdirs()
            Files.move(part.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
    }

    private suspend fun matches(file: File, spec: ModelSpec): Boolean {
        if (file.length() != spec.sizeBytes) return false
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(CHUNK_BYTES)
        return try {
            file.inputStream().use { input ->
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val read = input.read(buffer)
                    if (read == -1) break
                    digest.update(buffer, 0, read)
                }
            }
            digest.digest().toHexString() == spec.sha256
        } catch (e: IOException) {
            e.printStackTrace()
            false
        }
    }

    private suspend fun check(spec: ModelSpec): Boolean {
        beforeCheck()
        val file = LocalModels.catalogFile(modelsDir, spec)
        val modes = if (spec.fastFirst) listOf(RunMode.Fast, RunMode.Slow) else listOf(RunMode.Slow)
        for (mode in modes) {
            try {
                models.check(spec.id, file, mode)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                e.printStackTrace()
                continue
            }
            return models.pick(spec.id)
        }
        // Without its file the user removed it.
        if (models.fileOf(spec.id) == null) return false
        models.remove(spec.id)
        throw DownloadFailed(DownloadError.WontLoad)
    }

    /** Runs a write. The network can't be why it fails, so the disk is full or as good as. */
    private inline fun <T> disk(block: () -> T): T = try {
        block()
    } catch (e: IOException) {
        e.printStackTrace()
        throw DownloadFailed(DownloadError.NoSpace)
    }

    companion object {
        const val DOWNLOAD_DIR = ".download"
        private const val CHUNK_BYTES = 256 * 1024
    }
}
