package com.programmersbox.desktop

import com.programmersbox.anime.shared.downloads.SubtitleFormat
import com.programmersbox.anime.shared.downloads.sidecarName
import com.programmersbox.anime.shared.videoplayer.DesktopPlayer
import com.programmersbox.anime.shared.videoplayer.LocalStreamProxy
import com.programmersbox.anime.shared.videoplayer.PlayerSource
import com.programmersbox.anime.shared.videoplayer.VlcRuntime
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okio.Buffer
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.test.fail

class DesktopPlayerTest {
    private val factory by lazy { VlcRuntime.factory().getOrThrow() }

    @BeforeTest
    fun requireLibVlc() = assumeLibVlcBundled()

    private val proxy = LocalStreamProxy()
    private val players = mutableListOf<DesktopPlayer>()
    private val fixture = File(DesktopPlayerTest::class.java.getResource("/fixtures/tiny clip ü.mp4")!!.toURI())
    private val tsFixture = File(DesktopPlayerTest::class.java.getResource("/fixtures/hls-download.ts")!!.toURI())

    private fun newPlayer() = DesktopPlayer(factory, proxy).also(players::add)

    @AfterTest
    fun tearDown() {
        players.forEach { it.close() }
        proxy.close()
    }

    @Test
    fun playsLocalFileWithSpacesAndUnicode() {
        val player = newPlayer()
        player.open(PlayerSource.LocalFile(fixture.absolutePath))

        awaitTrue("duration ~3 s") { player.state.value.durationMs in 2900..3100 }
        awaitTrue("first frame") { player.frame.value != null }
        assertEquals(320, player.frame.value!!.width)
        // The decoder pads 180 lines to 192; frames are cropped once libVLC reports the video size.
        awaitTrue("frame cropped to 320x180") { player.frame.value.let { it != null && it.width == 320 && it.height == 180 } }

        val start = player.state.value.positionMs
        awaitTrue("position advances past $start") { player.state.value.positionMs > start }
        assertEquals(null, player.state.value.error)
    }

    /**
     * An HLS download is one `.ts` with subtitle sidecars beside it. libVLC must not autoload them: a sidecar's
     * ES makes it select program 0, so the TS program (1) never plays and no frame arrives.
     */
    @Test
    fun playsHlsDownloadWithSubtitleSidecars() {
        val dir = createTempDirectory("ts-sidecars").toFile()
        try {
            val video = tsFixture.copyTo(File(dir, "Ep 1.ts"))
            File(dir, sidecarName("Ep 1", 0, "English", SubtitleFormat.Vtt))
                .writeText("WEBVTT\n\n00:00:00.000 --> 00:00:02.000\nHello\n")

            val player = newPlayer()
            player.open(PlayerSource.LocalFile(video.absolutePath))

            awaitTrue("first frame") { player.frame.value != null }
            assertEquals(320, player.frame.value!!.width)
            assertEquals(null, player.state.value.error)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun seekByMovesPosition() {
        val player = newPlayer()
        player.open(PlayerSource.LocalFile(fixture.absolutePath))
        awaitTrue("first frame") { player.frame.value != null && player.state.value.playing }
        player.playPause()
        awaitTrue("paused") { !player.state.value.playing }
        val before = player.state.value.positionMs

        player.seekBy(2_000)
        player.playPause()

        // Plain playback from `before` cannot get 2.1 s further within 900 ms; only the seek can.
        awaitTrue("position past ${before + 2_100}", timeoutMs = 900) { player.state.value.positionMs >= before + 2_100 }
    }

    @Test
    fun playPauseToggles() {
        val player = newPlayer()
        player.open(PlayerSource.LocalFile(fixture.absolutePath))
        awaitTrue("playing") { player.state.value.playing && player.frame.value != null }

        player.playPause()
        awaitTrue("paused") { !player.state.value.playing }
        val pausedAt = player.state.value.positionMs
        Thread.sleep(400)
        assertTrue(player.state.value.positionMs - pausedAt < 100, "position moved while paused")

        player.playPause()
        awaitTrue("playing again") { player.state.value.playing }
    }

    @Test
    fun volumeIsKeptInState() {
        val player = newPlayer()
        player.setVolume(30)
        player.open(PlayerSource.LocalFile(fixture.absolutePath))
        awaitTrue("playing") { player.state.value.playing }
        assertEquals(30, player.state.value.volume)
    }

    @Test
    fun releaseWhilePlayingDoesNotCrash() {
        val player = newPlayer()
        player.open(PlayerSource.LocalFile(fixture.absolutePath))
        awaitTrue("first frame") { player.frame.value != null && player.state.value.playing }

        thread(name = "test-closer") { player.close() }.join()
        player.close()
        player.playPause() // no-op after close, must not touch the released native player

        val next = newPlayer()
        next.open(PlayerSource.LocalFile(fixture.absolutePath))
        awaitTrue("next player frame") { next.frame.value != null }
    }

    @Test
    fun embeddedSubtitleTrackListed() {
        val player = newPlayer()
        player.open(PlayerSource.LocalFile(fixture.absolutePath))

        // Under load the track can be listed before libVLC knows its language, so wait for the language too.
        awaitTrue("embedded English subtitle track", timeoutMs = 10_000) {
            player.spuTracks.value.singleOrNull()?.language == "eng"
        }
        assertEquals("Embedded (eng)", player.spuTracks.value.single().label)
    }

    @Test
    fun overlayPauseKeepsPositionAndResumes() {
        val player = newPlayer()
        player.setVolume(40)
        player.open(PlayerSource.LocalFile(fixture.absolutePath))
        awaitTrue("playing") { player.state.value.playing && player.frame.value != null }

        val resume = player.pauseForOverlay()
        awaitTrue("paused for overlay") { !player.state.value.playing }
        val pausedAt = player.state.value.positionMs
        Thread.sleep(400)
        assertTrue(player.state.value.positionMs - pausedAt < 100, "position moved while the overlay was open")

        resume()
        awaitTrue("playing again") { player.state.value.playing }
        val position = player.state.value.positionMs
        assertTrue(position in (pausedAt - 100)..(pausedAt + 2_000), "resumed at $position, paused at $pausedAt")
        assertEquals(40, player.state.value.volume)
        assertEquals(null, player.state.value.error)
    }

    @Test
    fun overlayPauseLeavesPausedPlayerPaused() {
        val player = newPlayer()
        player.open(PlayerSource.LocalFile(fixture.absolutePath))
        awaitTrue("playing") { player.state.value.playing && player.frame.value != null }
        player.playPause()
        awaitTrue("paused") { !player.state.value.playing }

        val resume = player.pauseForOverlay()
        resume()
        Thread.sleep(400)
        assertFalse(player.state.value.playing, "a paused video started playing after the overlay closed")
    }

    @Test
    fun streamGoesThroughProxy() {
        val bytes = fixture.readBytes()
        val requests = CopyOnWriteArrayList<RecordedRequest>()
        MockWebServer().use { server ->
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    requests += request
                    return rangeResponse(bytes, request.headers["Range"])
                }
            }
            server.start()
            proxy.start()

            val player = newPlayer()
            player.open(PlayerSource.Stream(server.url("/clip.mp4").toString(), mapOf("X-Test" to "1"), "video/mp4"))

            awaitTrue("frame through proxy") { player.frame.value != null }
            assertTrue(requests.isNotEmpty())
            requests.forEach { assertEquals("1", it.headers["X-Test"], "request ${it.url} lacked X-Test") }
        }
    }

    /** Opens a stream whose server says nothing before [whileOpening] is done. */
    private fun openSlowly(whileOpening: (DesktopPlayer) -> Unit, test: (DesktopPlayer) -> Unit) {
        val bytes = fixture.readBytes()
        val isAsked = CountDownLatch(1)
        val mayAnswer = CountDownLatch(1)
        MockWebServer().use { server ->
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    isAsked.countDown()
                    mayAnswer.await()
                    return rangeResponse(bytes, request.headers["Range"])
                }
            }
            server.start()
            val player = newPlayer()
            try {
                player.open(PlayerSource.Stream(server.url("/clip.mp4").toString(), emptyMap(), "video/mp4"))
                assertTrue(isAsked.await(5, TimeUnit.SECONDS), "the stream wasn't asked for")
                whileOpening(player)
            } finally {
                mayAnswer.countDown()
            }
            test(player)
        }
    }

    /** Casting pauses the player, also one that has just been opened. libVLC keeps the pause until the video could play. */
    @Test
    fun aPauseWhileOpeningIsNotLost() = openSlowly({ it.pause() }) { player ->
        awaitTrue("opened") { player.state.value.durationMs > 0 && !player.state.value.buffering }
        awaitTrue("paused") { !player.state.value.playing }
        val pausedAt = player.state.value.positionMs
        // The clip also stops at its end
        assertTrue(pausedAt < 500, "it played until $pausedAt ms")
        Thread.sleep(400)
        assertFalse(player.state.value.playing)
        assertTrue(player.state.value.positionMs - pausedAt < 100, "position moved while paused")

        player.playPause()
        awaitTrue("playing") { player.state.value.playing && player.frame.value != null }
    }

    @Test
    fun playingAgainWhileOpeningWins() = openSlowly({
        it.pause()
        it.playPause()
    }) { player ->
        awaitTrue("playing") { player.state.value.playing && player.state.value.positionMs > 400 }
        assertTrue(player.state.value.playing)
    }

    /**
     * HLS streams switch quality mid-episode. libVLC keeps reporting the old video size after the switch, so
     * cropping to it showed only the top-left of the new, larger frame (a 2x jump showed one quadrant).
     */
    @Test
    fun qualitySwitchShowsWholeFrame() {
        MockWebServer().use { server ->
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    val name = request.url.pathSegments.last()
                    val bytes = DesktopPlayerTest::class.java.getResource("/fixtures/hls-quality-switch/$name")?.readBytes()
                        ?: return MockResponse.Builder().code(404).build()
                    val type = if (name.endsWith(".m3u8")) "application/vnd.apple.mpegurl" else "video/mp2t"
                    return MockResponse.Builder().code(200).setHeader("Content-Type", type).body(Buffer().write(bytes)).build()
                }
            }
            server.start()

            val player = newPlayer()
            player.open(PlayerSource.Stream(server.url("/hls/index.m3u8").toString(), emptyMap(), null))

            // libVLC reports 320x180 for the 640x360 part; the decoder's padding rows (up to 368) may show.
            awaitTrue("whole 640x360 frame after the switch", timeoutMs = 10_000) {
                player.frame.value.let { it != null && it.width == 640 && it.height in 360..368 }
            }
            assertEquals(null, player.state.value.error)
        }
    }

    @Test
    fun httpErrorIsShown() {
        MockWebServer().use { server ->
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest) = MockResponse.Builder().code(403).body("no").build()
            }
            server.start()

            val player = newPlayer()
            player.open(PlayerSource.Stream(server.url("/clip.mp4").toString(), emptyMap(), "video/mp4"))

            awaitTrue("error shown") { player.state.value.error != null }
            val error = assertNotNull(player.state.value.error)
            assertTrue("403" in error, "error was: $error")
        }
    }

    private fun rangeResponse(bytes: ByteArray, range: String?): MockResponse {
        val match = range?.let { Regex("bytes=(\\d+)-(\\d*)").matchEntire(it.trim()) }
            ?: return MockResponse.Builder()
                .code(200)
                .setHeader("Content-Type", "video/mp4")
                .setHeader("Accept-Ranges", "bytes")
                .body(Buffer().write(bytes))
                .build()
        val start = match.groupValues[1].toInt()
        val end = match.groupValues[2].toIntOrNull()?.coerceAtMost(bytes.size - 1) ?: (bytes.size - 1)
        if (start >= bytes.size) {
            return MockResponse.Builder().code(416).setHeader("Content-Range", "bytes */${bytes.size}").build()
        }
        return MockResponse.Builder()
            .code(206)
            .setHeader("Content-Type", "video/mp4")
            .setHeader("Accept-Ranges", "bytes")
            .setHeader("Content-Range", "bytes $start-$end/${bytes.size}")
            .body(Buffer().write(bytes, start, end - start + 1))
            .build()
    }

    private fun awaitTrue(what: String, timeoutMs: Long = 5_000, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (condition()) return
            Thread.sleep(20)
        }
        if (!condition()) fail("timed out after $timeoutMs ms waiting for: $what")
    }
}
