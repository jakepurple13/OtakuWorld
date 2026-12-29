package com.programmersbox.jsextensionloader

import io.ktor.client.HttpClient
import io.ktor.client.request.header
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsChannel
import io.ktor.client.statement.request
import io.ktor.http.charset
import io.ktor.http.isSuccess
import io.ktor.utils.io.charsets.Charsets
import io.ktor.utils.io.charsets.MalformedInputException
import io.ktor.utils.io.charsets.decode
import io.ktor.utils.io.readRemaining
import kotlinx.io.Buffer
import kotlinx.io.readByteArray

/**
 * The most that one request of a script may load. Pages and API answers are far smaller, and a page is copied
 * several times on its way into QuickJs, whose heap is limited to 128 MB.
 */
internal const val MAX_PAGE_BYTES = 16L * 1024 * 1024

/** The most that a script imported from a link may have. A bundled one with libraries inside is well under 1 MB. */
internal const val MAX_SCRIPT_BYTES = 4L * 1024 * 1024

class DownloadTooLargeException(maxBytes: Long) : Exception("The download is larger than ${maxBytes / (1024 * 1024)} MB")

/** Loads [url] as text. Refuses anything but a web link, and stops reading after [maxBytes]. */
internal suspend fun HttpClient.webText(
    url: String,
    maxBytes: Long,
    headers: Map<String, String> = emptyMap(),
    checkResponse: (HttpResponse) -> Unit = {},
): String {
    requireWebScheme(url.trimStart().substringBefore("://", missingDelimiterValue = ""))
    return prepareGet(url) { headers.forEach { (key, value) -> header(key, value) } }.execute { response ->
        // Again, because redirects were followed. The Darwin engine would open a file.
        requireWebScheme(response.request.url.protocol.name)
        checkResponse(response)
        val bytes = response.bodyAsChannel().readRemaining(maxBytes + 1).readByteArray()
        if (bytes.size > maxBytes) throw DownloadTooLargeException(maxBytes)
        try {
            (response.charset() ?: Charsets.UTF_8).newDecoder().decode(Buffer().apply { write(bytes) })
        } catch (_: MalformedInputException) {
            // Only iOS throws for bytes that aren't text, such as an image. Android and desktop replace them.
            // The limit: one invalid byte makes the whole body decode as UTF-8, which garbles a page in
            // another charset.
            bytes.decodeToString()
        }
    }
}

/** The script that [url] links to. */
internal suspend fun HttpClient.scriptText(url: String): String = webText(url, MAX_SCRIPT_BYTES) {
    if (!it.status.isSuccess()) throw ExtensionDownloadException(it.status.value)
}

private fun requireWebScheme(scheme: String) =
    require(scheme.lowercase() in setOf("http", "https")) { "Only http:// and https:// links can be loaded" }
