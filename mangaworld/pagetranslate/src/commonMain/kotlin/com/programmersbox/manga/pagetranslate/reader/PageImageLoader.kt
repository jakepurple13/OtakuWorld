package com.programmersbox.manga.pagetranslate.reader

import com.programmersbox.manga.pagetranslate.cache.readFileBytes
import com.programmersbox.manga.pagetranslate.model.PixelImage
import com.programmersbox.manga.pagetranslate.model.decodePng
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.readRawBytes
import io.ktor.http.isSuccess

/**
 * Fetches a page the way the reader's Kamel loader does: `file://` URLs (downloaded chapters,
 * spaces as `%20`) from disk, anything else over HTTP with the reader's headers.
 */
class PageImageLoader(private val client: HttpClient) {
    suspend fun load(url: String, headers: Map<String, String>): PixelImage = decodePng(bytes(url, headers))

    private suspend fun bytes(url: String, headers: Map<String, String>): ByteArray {
        if (url.startsWith("file:")) {
            val path = url.removePrefix("file://").removePrefix("file:").replace("%20", " ")
            return readFileBytes(path) ?: error("Can't read page file $path")
        }
        val response = client.get(url) { headers.forEach { (k, v) -> header(k, v) } }
        check(response.status.isSuccess()) { "Page request failed: ${response.status}" }
        return response.readRawBytes()
    }
}
