package com.programmersbox.anime.shared.subtitlegen

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.security.MessageDigest

/** Streams [url] into [part]; returns its sha256 as lowercase hex. [onFraction] is throttled to percent changes or 100 ms. */
internal suspend fun downloadVerified(client: OkHttpClient, url: String, part: File, onFraction: (Float) -> Unit): String {
    val digest = MessageDigest.getInstance("SHA-256")
    val request = Request.Builder().url(url).build()
    client.newCall(request).execute().use { response ->
        if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
        val body = response.body
        val total = body.contentLength()
        var written = 0L
        var lastPercent = -1
        var lastAt = 0L
        body.byteStream().use { input ->
            part.outputStream().use { output ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val read = input.read(buffer)
                    if (read < 0) break
                    output.write(buffer, 0, read)
                    digest.update(buffer, 0, read)
                    written += read
                    val fraction = if (total > 0) (written.toFloat() / total).coerceIn(0f, 1f) else 0f
                    // Throttle: publish when the percent changes or 100 ms passed.
                    val percent = (fraction * 100).toInt()
                    val now = System.nanoTime()
                    if (percent != lastPercent || now - lastAt >= 100_000_000L) {
                        lastPercent = percent
                        lastAt = now
                        onFraction(fraction)
                    }
                }
            }
        }
    }
    return digest.digest().joinToString("") { "%02x".format(it) }
}

/**
 * Replaces [target] with [tmp]. Antivirus scanners (Windows Defender) briefly hold handles on freshly written
 * .exe/.dll files, which makes the delete or rename fail, so this retries with a growing delay before giving up.
 */
internal suspend fun moveIntoPlace(tmp: File, target: File, rename: (File, File) -> Boolean) {
    repeat(5) { attempt ->
        if (attempt > 0) delay(200L * attempt)
        if (target.deleteRecursively() && rename(tmp, target)) return
    }
    throw IOException("Couldn't move ${tmp.name} into place")
}
