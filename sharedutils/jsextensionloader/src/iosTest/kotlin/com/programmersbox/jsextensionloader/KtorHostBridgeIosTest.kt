package com.programmersbox.jsextensionloader

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

class KtorHostBridgeIosTest {
    private fun bridge(body: ByteArray, contentType: String) = KtorHostBridge(
        HttpClient(MockEngine { respond(body, headers = headersOf(HttpHeaders.ContentType, contentType)) })
    )

    // An extension can ask for a page image itself, as the bundled examples do. These are a JPEG's first bytes.
    @Test
    fun aBodyThatIsNotTextIsReadLikeOnAndroid() = runTest {
        val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 'J'.code.toByte())

        assertEquals("\uFFFD\uFFFDJ", bridge(jpeg, "image/jpeg").httpGet("https://example.com/page", "{}"))
    }

    @Test
    fun theDeclaredCharsetIsUsed() = runTest {
        val latin1 = byteArrayOf('c'.code.toByte(), 'a'.code.toByte(), 'f'.code.toByte(), 0xE9.toByte())

        assertEquals("café", bridge(latin1, "text/html; charset=ISO-8859-1").httpGet("https://example.com/", "{}"))
    }
}
