package com.programmersbox.lnreader.runtime

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.SocketEffect
import okhttp3.OkHttpClient
import okio.Buffer
import okio.GzipSink
import okio.buffer
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class OkHttpLnFetcherTest {
    private val server = MockWebServer()
    private val client = OkHttpClient()
    private val fetcher = OkHttpLnFetcher(client, "Agent/1")

    @BeforeTest
    fun start() = server.start()

    @AfterTest
    fun stop() {
        server.close()
        client.dispatcher.executorService.shutdown()
    }

    @Test
    fun `default headers are sent`() = runBlocking {
        server.enqueue(MockResponse())
        fetcher.fetch(get())
        val headers = server.takeRequest().headers
        assertEquals("*/*", headers["Accept"])
        assertEquals("*", headers["Accept-Language"])
        assertEquals("cors", headers["Sec-Fetch-Mode"])
        assertEquals("max-age=0", headers["Cache-Control"])
        assertEquals("Agent/1", headers["User-Agent"])
    }

    @Test
    fun `a header of the plugin wins whatever its case`() = runBlocking {
        server.enqueue(MockResponse())
        fetcher.fetch(get(headers = mapOf("user-agent" to "Mine", "ACCEPT" to "text/html", "X-Other" to "1")))
        val headers = server.takeRequest().headers
        assertEquals(listOf("Mine"), headers.values("User-Agent"))
        assertEquals(listOf("text/html"), headers.values("Accept"))
        assertEquals("1", headers["X-Other"])
    }

    @Test
    fun `a compressed answer is unpacked even if the plugin asks for compression itself`() = runBlocking {
        server.enqueue(MockResponse.Builder().addHeader("Content-Encoding", "gzip").body(gzip("hello".encodeToByteArray())).build())
        val response = fetcher.fetch(get(headers = mapOf("accept-encoding" to "gzip, deflate, br", "connection" to "close")))
        assertEquals("hello", response.body.decodeToString())
        assertEquals("gzip", server.takeRequest().headers["Accept-Encoding"])
    }

    @Test
    fun `the request and the answer are passed on`() = runBlocking {
        server.enqueue(MockResponse.Builder().code(302).addHeader("Location", "/end").build())
        server.enqueue(MockResponse.Builder().status("HTTP/1.1 404 Gone away").addHeader("X-A", "1").addHeader("X-A", "2").body("no").build())
        val response = fetcher.fetch(LnRequest(url("/start"), "PUT", mapOf("Content-Type" to "text/x"), byteArrayOf(0, -1)))

        val sent = server.takeRequest()
        assertEquals("PUT", sent.method)
        assertEquals("text/x", sent.headers["Content-Type"])
        assertContentEquals(byteArrayOf(0, -1), sent.body?.toByteArray())

        assertEquals(404, response.status)
        assertEquals("Gone away", response.statusText)
        assertEquals(url("/end"), response.url)
        assertEquals(listOf("1", "2"), response.headers.filter { it.first == "X-A" }.map { it.second })
        assertEquals("no", response.body.decodeToString())
    }

    @Test
    fun `a POST without a body is sent`() = runBlocking {
        server.enqueue(MockResponse())
        fetcher.fetch(LnRequest(url("/"), "POST", emptyMap(), null))
        assertEquals("POST", server.takeRequest().method)
    }

    @Test
    fun `cookies stay with one fetcher`() = runBlocking {
        server.enqueue(MockResponse.Builder().addHeader("Set-Cookie", "a=1").addHeader("Set-Cookie", "b=2").build())
        server.enqueue(MockResponse.Builder().addHeader("Set-Cookie", "a=3").addHeader("Set-Cookie", "b=; Max-Age=0").build())
        repeat(3) { server.enqueue(MockResponse()) }

        repeat(3) { fetcher.fetch(get()) }
        OkHttpLnFetcher(client, "Agent/1").fetch(get())

        assertEquals(listOf(null, "a=1; b=2", "a=3", null), List(4) { server.takeRequest().headers["Cookie"] })
    }

    @Test
    fun `cookies of the plugin are merged with the stored ones`() = runBlocking {
        server.enqueue(MockResponse.Builder().addHeader("Set-Cookie", "a=1").addHeader("Set-Cookie", "b=2").build())
        repeat(3) { server.enqueue(MockResponse()) }

        fetcher.fetch(get(headers = mapOf("Cookie" to "x=0")))
        fetcher.fetch(get(headers = mapOf("cookie" to "b=mine; c=3=4")))
        fetcher.fetch(get())
        assertFailsWith<IllegalArgumentException> { fetcher.fetch(get(headers = mapOf("Cookie" to "a=\n"))) }

        assertEquals(listOf("x=0", "a=1; b=mine; c=3=4", "a=1; b=2"), List(3) { server.takeRequest().headers["Cookie"] })
    }

    @Test
    fun `a redirect to another host does not get the cookies of the plugin`() = runBlocking {
        val other = MockWebServer()
        other.start()
        try {
            // The same address under another name, so that it is another host.
            val otherUrl = other.url("/").newBuilder().host(if (server.hostName == "127.0.0.1") "localhost" else "127.0.0.1").build()
            server.enqueue(MockResponse.Builder().code(302).addHeader("Location", "/same").build())
            server.enqueue(MockResponse.Builder().code(302).addHeader("Location", otherUrl.toString()).build())
            other.enqueue(MockResponse())
            assertEquals(200, fetcher.fetch(get(headers = mapOf("Cookie" to "login=1"))).status)
            assertEquals(listOf("login=1", "login=1"), List(2) { server.takeRequest().headers["Cookie"] })
            assertEquals(null, other.takeRequest().headers["Cookie"])
        } finally {
            other.close()
        }
    }

    @Test
    fun `only http and https are fetched`() = runBlocking<Unit> {
        listOf("file:///etc/hosts", "content://a/b", "data:text/plain,hi", "/relative").forEach {
            assertFailsWith<IOException>(it) { fetcher.fetch(LnRequest(it, "GET", emptyMap(), null)) }
        }
    }

    @Test
    fun `an answer that is too large fails`() = runBlocking {
        val limit = MAX_BODY_BYTES.toInt()
        server.enqueue(MockResponse.Builder().body(Buffer().write(ByteArray(limit))).build())
        assertEquals(limit, fetcher.fetch(get()).body.size)

        // Small when compressed, and without a length up front.
        server.enqueue(MockResponse.Builder().addHeader("Content-Encoding", "gzip").chunkedBody(gzip(ByteArray(limit + 1)), 8192).build())
        val error = assertFailsWith<IOException> { fetcher.fetch(get()) }
        assertTrue("too large" in error.message!!, error.message)
    }

    @Test
    fun `cancelling ends the request`() = runBlocking {
        server.enqueue(MockResponse.Builder().onRequestStart(SocketEffect.Stall).build())
        val request = async(Dispatchers.Default) { fetcher.fetch(get()) }
        awaitRunningCalls(1)
        request.cancelAndJoin()
        awaitRunningCalls(0)
    }

    private fun awaitRunningCalls(count: Int) {
        val end = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
        while (client.dispatcher.runningCallsCount() != count && System.nanoTime() < end) Thread.sleep(5)
        assertEquals(count, client.dispatcher.runningCallsCount())
    }

    private fun url(path: String) = server.url(path).toString()

    private fun get(headers: Map<String, String> = emptyMap()) = LnRequest(url("/"), "GET", headers, null)

    private fun gzip(bytes: ByteArray) = Buffer().also { out -> GzipSink(out).buffer().use { it.write(bytes) } }
}
