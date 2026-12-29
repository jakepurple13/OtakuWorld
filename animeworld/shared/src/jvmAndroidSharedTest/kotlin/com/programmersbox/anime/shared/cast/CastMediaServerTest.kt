package com.programmersbox.anime.shared.cast

import com.programmersbox.kmpmodels.KmpSubtitle
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.Assume.assumeTrue
import java.io.DataInputStream
import java.io.File
import java.io.IOException
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket
import java.net.SocketTimeoutException
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

class CastMediaServerTest {

    private val client = OkHttpClient()
    private lateinit var upstream: MockWebServer
    private lateinit var server: CastMediaServer
    private lateinit var folder: File

    @BeforeTest
    fun setUp() {
        upstream = MockWebServer().also { it.start() }
        // On all addresses macOS may give it a port that another program has on this one, and that would answer
        server = CastMediaServer(client, { "127.0.0.1" }, port = 0, userAgent = "AnimeWorld/test", onlyOnHost = true)
        assertEquals(CastResult.Started, server.start())
        folder = createTempDirectory("cast-server").toFile()
    }

    @AfterTest
    fun tearDown() {
        sockets.forEach(Socket::close)
        server.stop()
        upstream.close()
        folder.deleteRecursively()
    }

    private fun get(url: String, headers: Map<String, String> = emptyMap()) =
        client.newCall(Request.Builder().url(url).apply { headers.forEach { (k, v) -> header(k, v) } }.build()).execute()

    @Test
    fun subtitleServedAsVttWithCors() = runTest {
        upstream.enqueue(MockResponse.Builder().body("1\n00:00:01,000 --> 00:00:02,000\nHello\n").build())

        val reg = assertNotNull(server.registerSubtitle(KmpSubtitle(upstream.url("/a.srt").toString(), "en")))

        assertEquals(listOf("Hello"), reg.cues.map { it.text })
        get(reg.url).use {
            assertEquals(200, it.code)
            assertEquals("*", it.header("Access-Control-Allow-Origin"))
            assertTrue(it.header("Content-Type").orEmpty().startsWith("text/vtt"))
            assertTrue(it.body.string().startsWith("WEBVTT"))
        }
    }

    @Test
    fun extensionlessAssSubtitleIsConverted() = runTest {
        upstream.enqueue(
            MockResponse.Builder().body("[Script Info]\n\n[Events]\nDialogue: 0,0:00:01.00,0:00:02.00,Default,,0,0,0,,Hello\n").build()
        )

        val reg = assertNotNull(server.registerSubtitle(KmpSubtitle(upstream.url("/subs/42").toString(), "en")))

        assertEquals(listOf(VttCue(1_000, 2_000, "Hello")), reg.cues)
        assertEquals("RegisteredSubtitle(id=${reg.id}, cues=1)", reg.toString())
        get(reg.url).use { assertTrue(it.body.string().startsWith("WEBVTT")) }
    }

    @Test
    fun subtitleFetchUsesSubtitleHeaders() = runTest {
        upstream.enqueue(MockResponse.Builder().body("WEBVTT\n\n00:00:01.000 --> 00:00:02.000\nHi\n").build())

        server.registerSubtitle(KmpSubtitle(upstream.url("/a.vtt").toString(), "en", mapOf("Referer" to "https://r.example")))

        assertEquals("https://r.example", upstream.takeRequest().headers["Referer"])
    }

    @Test
    fun failedSubtitleReturnsNull() = runTest {
        upstream.enqueue(MockResponse.Builder().code(404).build())

        assertNull(server.registerSubtitle(KmpSubtitle(upstream.url("/a.vtt").toString(), "en")))
    }

    @Test
    fun proxyForwardsHeadersUpstream() {
        upstream.enqueue(MockResponse.Builder().body("video-bytes").build())

        val proxied = server.registerStream(upstream.url("/v.mp4").toString(), mapOf("Referer" to "https://r.example"))

        assertFalse(proxied.contains("r.example"))
        get(proxied).use {
            assertEquals("video-bytes", it.body.string())
            assertEquals("*", it.header("Access-Control-Allow-Origin"))
        }
        assertEquals("https://r.example", upstream.takeRequest().headers["Referer"])
    }

    @Test
    fun proxyRewritesHlsChildrenThroughProxy() {
        upstream.enqueue(
            MockResponse.Builder()
                .addHeader("Content-Type", "application/vnd.apple.mpegurl")
                .body("#EXTM3U\n#EXTINF:4,\nseg1.ts\n")
                .build()
        )
        upstream.enqueue(MockResponse.Builder().body("segment").build())

        val proxied = server.registerStream(upstream.url("/dir/index.m3u8").toString(), mapOf("Referer" to "https://r.example"))
        val playlist = get(proxied).use { it.body.string() }

        val child = playlist.lines().first { it.startsWith("http") }
        assertTrue(child.startsWith(server.baseUrl!! + "/p/"))
        assertEquals("segment", get(child).use { it.body.string() })
        upstream.takeRequest()
        val childRequest = upstream.takeRequest()
        assertEquals("/dir/seg1.ts", childRequest.url.encodedPath)
        assertEquals("https://r.example", childRequest.headers["Referer"])
    }

    @Test
    fun fileServedWithRange() {
        val file = File(folder, "ep.mp4").also { it.writeText("0123456789") }
        val url = server.registerFile(file)

        get(url, mapOf("Range" to "bytes=2-5")).use {
            assertEquals(206, it.code)
            assertEquals("bytes 2-5/10", it.header("Content-Range"))
            assertEquals("2345", it.body.string())
        }
        get(url).use { assertEquals("0123456789", it.body.string()) }
    }

    @Test
    fun subtitlesAreNotGuessable() = runTest {
        val srt = File(folder, "Ep 1.en.srt").also { it.writeText("1\n00:00:01,000 --> 00:00:02,000\nOffline\n") }
        val url = server.registerSubtitle(KmpSubtitle(srt.toURI().toString(), "en"))!!.url
        assertTrue(Regex("/sub/[0-9a-f-]{36}\\.vtt").matches(url.removePrefix(server.baseUrl!!)), url)
        get("${server.baseUrl}/sub/1.vtt").use { assertEquals(404, it.code) }
    }

    /** Whether a server for this computer's loopback address answers at another one too. */
    private fun answersElsewhere(onlyOnHost: Boolean): Boolean {
        val server = CastMediaServer(client, { "127.0.0.1" }, onlyOnHost = onlyOnHost)
        assertEquals(CastResult.Started, server.start())
        val port = server.baseUrl!!.substringAfterLast(':').toInt()
        // Another address of this computer, which a server for all of them would have too
        val other = NetworkInterface.getNetworkInterfaces().toList().flatMap { it.inetAddresses.toList() }
            .find { it is Inet4Address && !it.isLoopbackAddress }
        assumeTrue("Only loopback here", other != null)
        return try {
            get("${server.baseUrl}/").use { assertEquals(404, it.code) }
            Socket().use { it.connect(InetSocketAddress(other, port), 2_000) }
            true
        } catch (_: IOException) {
            false
        } finally {
            server.stop()
        }
    }

    @Test
    fun onlyItsOwnAddressIsServedIfAskedFor() = assertFalse(answersElsewhere(onlyOnHost = true))

    // On a phone, a socket of one address is gone for good when Wi-Fi drops for a moment
    @Test
    fun everyAddressIsServedOtherwise() = assertTrue(answersElsewhere(onlyOnHost = false))

    @Test
    fun startFailsWithoutWifiHost() {
        val noWifi = CastMediaServer(client, { null }, port = 0)

        assertEquals(CastResult.NoWifi, noWifi.start())
        assertNull(noWifi.baseUrl)
    }

    @Test
    fun hlsWithCharsetContentTypeIsRewritten() {
        upstream.enqueue(
            MockResponse.Builder()
                .addHeader("Content-Type", "application/vnd.apple.mpegurl; charset=UTF-8")
                .body("#EXTM3U\n#EXTINF:4,\nseg1.ts\n")
                .build()
        )

        val playlist = get(server.registerStream(upstream.url("/playlist").toString(), emptyMap())).use { it.body.string() }

        assertTrue(playlist.lines().any { it.startsWith(server.baseUrl!! + "/p/") })
    }

    @Test
    fun startFailsWhenPortBusy() {
        val busyPort = server.baseUrl!!.substringAfterLast(':').toInt()
        val second = CastMediaServer(client, { "127.0.0.1" }, port = busyPort, onlyOnHost = true)

        assertEquals(CastResult.Failed("Couldn't start local server"), second.start())
        assertNull(second.baseUrl)
    }

    @Test
    fun downloadedFileSubtitleIsServed() = runTest {
        val srt = File(folder, "Ep 1.en.srt").also { it.writeText("1\n00:00:01,000 --> 00:00:02,000\nOffline\n") }

        val reg = assertNotNull(server.registerSubtitle(KmpSubtitle(srt.toURI().toString(), "English")))

        assertEquals(listOf("Offline"), reg.cues.map { it.text })
        get(reg.url).use { assertTrue(it.body.string().startsWith("WEBVTT")) }
    }

    @Test
    fun optionsPreflightAnswered() {
        val request = Request.Builder().url(server.baseUrl!! + "/p/anything").method("OPTIONS", null).build()

        client.newCall(request).execute().use {
            assertEquals(204, it.code)
            assertEquals("*", it.header("Access-Control-Allow-Origin"))
            assertEquals("GET, HEAD, OPTIONS", it.header("Access-Control-Allow-Methods"))
            assertEquals("Range, Content-Type", it.header("Access-Control-Allow-Headers"))
        }
    }

    @Test
    fun proxySendsPlayerUserAgentUnlessSourceSetsOne() {
        upstream.enqueue(MockResponse.Builder().body("a").build())
        upstream.enqueue(MockResponse.Builder().body("b").build())

        get(server.registerStream(upstream.url("/a.mp4").toString(), mapOf("Referer" to "r"))).use { it.body.string() }
        get(server.registerStream(upstream.url("/b.mp4").toString(), mapOf("user-agent" to "Source/1"))).use { it.body.string() }

        assertEquals("AnimeWorld/test", upstream.takeRequest().headers["User-Agent"])
        assertEquals("Source/1", upstream.takeRequest().headers["User-Agent"])
    }

    // region Many connections

    private val sockets = mutableListOf<Socket>()

    private fun connect() = Socket("127.0.0.1", server.baseUrl!!.substringAfterLast(':').toInt()).also {
        it.soTimeout = 15_000
        sockets += it
    }

    /** Whether the server closes it, rather than say nothing for [time]. */
    private fun Socket.isClosedWithin(time: Int): Boolean = try {
        soTimeout = time
        getInputStream().read() < 0
    } catch (_: SocketTimeoutException) {
        false
    } catch (_: IOException) {
        true
    }

    /** Asks for [url] and reads the start of the answer. */
    private fun Socket.ask(url: String) {
        getOutputStream().write("GET ${url.removePrefix(server.baseUrl!!)} HTTP/1.1\r\nHost: phone\r\n\r\n".toByteArray())
        assertEquals("HTTP/1.1 200", String(ByteArray(12).also { DataInputStream(getInputStream()).readFully(it) }))
    }

    /** Fails if the ended connections haven't given their places back in a few seconds. */
    private fun assertAnswersSoon(url: String) {
        val end = TimeSource.Monotonic.markNow() + 4.seconds
        while (true) {
            val answer = runCatching { get(url, mapOf("Range" to "bytes=0-3", "Connection" to "close")).use { it.body.string() } }
            if (answer.getOrNull() == "0123") return
            assertTrue(end.hasNotPassedNow(), "$answer")
            Thread.yield()
        }
    }

    /** More than fits into the buffers of a connection. */
    private fun bigFile() = File(folder, "big.mp4").also { file -> file.writeText("0123456789".repeat(2_000_000)) }

    @Test
    fun aFloodOfConnectionsIsClosedAndGivesItsPlacesBack() {
        val url = server.registerFile(bigFile())
        val first = List(32) { connect() }
        val more = List(20) { connect() }
        assertTrue(more.all { it.isClosedWithin(3_000) })
        // The others are still served
        first.last().ask(url)
        first.forEach(Socket::close)
        assertAnswersSoon(url)
    }

    @Test
    fun whoSaysNothingGivesThePlaceBack() {
        val url = server.registerFile(bigFile())
        val silent = List(32) { connect() }
        // NanoHTTPD waits 5 s for a request
        assertTrue(silent.all { it.isClosedWithin(15_000) })
        assertAnswersSoon(url)
    }

    @Test
    fun seekingGivesThePlacesBack() {
        val file = server.registerFile(bigFile())
        repeat(3) { upstream.enqueue(MockResponse.Builder().body("0123456789".repeat(2_000_000)).build()) }
        val stream = server.registerStream(upstream.url("/v.mp4").toString(), emptyMap())
        // Each leaves in the middle of its answer, which waits for it.
        repeat(3) {
            List(29) { connect().apply { ask(file) } }.plus(connect().apply { ask(stream) }).forEach(Socket::close)
            assertAnswersSoon(file)
        }
    }

    @Test
    fun aPlayerCanSeekWhileOthersAreOpen() {
        val url = server.registerFile(bigFile())
        val open = List(8) { connect().apply { ask(url) } }
        repeat(100) { get(url, mapOf("Range" to "bytes=${it * 10}-${it * 10 + 3}")).use { answer -> assertEquals("0123", answer.body.string()) } }
        // They get the rest too
        open.forEach { DataInputStream(it.getInputStream().buffered()).readFully(ByteArray(20_000_000)) }
    }

    // endregion

    @Test
    fun webmFileServedAsWebm() {
        val url = server.registerFile(File(folder, "ep.webm").also { it.writeText("webm") })

        get(url).use { assertEquals("video/webm", it.header("Content-Type")) }
    }

    @Test
    fun refetchingPlaylistReusesChildUrls() {
        repeat(2) {
            upstream.enqueue(
                MockResponse.Builder()
                    .addHeader("Content-Type", "application/vnd.apple.mpegurl")
                    .body("#EXTM3U\n#EXTINF:4,\nseg1.ts\n")
                    .build()
            )
        }
        val proxied = server.registerStream(upstream.url("/index.m3u8").toString(), mapOf("Referer" to "r"))

        val first = get(proxied).use { it.body.string() }
        val second = get(proxied).use { it.body.string() }

        assertEquals(first, second)
    }
}
