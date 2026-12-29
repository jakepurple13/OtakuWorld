package com.programmersbox.jsextensionloader

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** What a script's requests and an import from a link may load. */
class WebTextTest {
    private val requested = mutableListOf<String>()

    private fun client(body: ByteArray, contentType: String = "text/html") = HttpClient(
        MockEngine {
            requested += it.url.toString()
            respond(body, headers = headersOf(HttpHeaders.ContentType, contentType))
        }
    )

    private fun discovery(client: HttpClient) = ExtensionDiscovery({ File("unused") }, "unused", client)

    @Test
    fun aRequestOnlyLoadsWebLinks() = runTest {
        val bridge = KtorHostBridge(client("page".encodeToByteArray()))

        listOf("file:///etc/hosts", "data:text/plain,a", "ftp://example.com/a", "ws://example.com/a", "example.com/a", "").forEach {
            val e = assertFailsWith<IllegalArgumentException>(it) { bridge.httpGet(it, "{}") }
            assertEquals("Only http:// and https:// links can be loaded", e.message)
        }
        assertEquals(emptyList(), requested)

        assertEquals("page", bridge.httpGet("https://example.com/a", "{}"))
        assertEquals("page", bridge.httpGet("HTTP://example.com/b", "{}"))
    }

    // The network layer follows redirects, and on iOS it could open a file.
    @Test
    fun aRedirectToAnythingElseIsRefused() = runTest {
        val client = HttpClient(MockEngine {
            if (it.url.protocol.name == "http") {
                respond("", HttpStatusCode.Found, headersOf(HttpHeaders.Location, "file:///etc/hosts"))
            } else {
                respond("secret")
            }
        })

        assertFailsWith<IllegalArgumentException> { KtorHostBridge(client).httpGet("http://example.com/a", "{}") }
    }

    @Test
    fun aRequestStopsAtTheLimit() = runTest {
        val limit = MAX_PAGE_BYTES.toInt()
        assertEquals(limit, KtorHostBridge(client(ByteArray(limit) { 'a'.code.toByte() })).httpGet("https://example.com/", "{}").length)

        val e = assertFailsWith<DownloadTooLargeException> {
            KtorHostBridge(client(ByteArray(limit + 1))).httpGet("https://example.com/", "{}")
        }
        assertEquals("The download is larger than 16 MB", e.message)
    }

    @Test
    fun aScriptStopsAtTheLimit() = runTest {
        val limit = MAX_SCRIPT_BYTES.toInt()
        assertEquals(limit, discovery(client(ByteArray(limit) { 'a'.code.toByte() })).fetchRemote("https://example.com/a.js").scriptText.length)

        val e = assertFailsWith<DownloadTooLargeException> {
            discovery(client(ByteArray(limit + 1))).fetchRemote("https://example.com/a.js")
        }
        assertEquals("The download is larger than 4 MB", e.message)
    }

    @Test
    fun theDeclaredCharsetIsUsed() = runTest {
        val latin1 = "café".toByteArray(Charsets.ISO_8859_1)

        assertEquals("café", KtorHostBridge(client(latin1, "text/html; charset=ISO-8859-1")).httpGet("https://example.com/", "{}"))
    }

    @Test
    fun theHeadersAreSent() = runTest {
        val client = HttpClient(MockEngine { respond(it.headers["Referer"].orEmpty()) })

        assertEquals("https://example.com/", KtorHostBridge(client).httpGet("https://example.com/a", """{"Referer":"https://example.com/"}"""))
    }
}
