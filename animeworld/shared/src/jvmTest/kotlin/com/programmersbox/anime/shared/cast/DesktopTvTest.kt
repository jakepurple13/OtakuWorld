package com.programmersbox.anime.shared.cast

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.runComposeUiTest
import com.programmersbox.anime.shared.VideoScreen
import com.programmersbox.anime.shared.link.Control
import com.programmersbox.anime.shared.link.LinkAction
import com.programmersbox.anime.shared.link.LinkChannel
import com.programmersbox.anime.shared.link.LinkPlayRequest
import com.programmersbox.anime.shared.link.LinkPlayerState
import com.programmersbox.anime.shared.link.LinkRefusal
import com.programmersbox.anime.shared.link.LinkStatus
import com.programmersbox.anime.shared.link.LinkedTv
import com.programmersbox.anime.shared.link.Login
import com.programmersbox.anime.shared.link.OpenResult
import com.programmersbox.anime.shared.link.OpenTv
import com.programmersbox.anime.shared.link.Play
import com.programmersbox.anime.shared.link.PlayFailed
import com.programmersbox.anime.shared.link.PlayerState
import com.programmersbox.anime.shared.link.RawTransport
import com.programmersbox.anime.shared.link.SetupEnd
import com.programmersbox.anime.shared.link.TvAnswer
import com.programmersbox.anime.shared.link.TypeText
import com.programmersbox.anime.shared.link.TvTextField
import com.programmersbox.anime.shared.link.TypeOnTv
import com.programmersbox.anime.shared.link.Typing
import com.programmersbox.anime.shared.link.TypingField
import com.programmersbox.anime.shared.link.Welcome
import com.programmersbox.anime.shared.link.explainToComputer
import com.programmersbox.anime.shared.link.loginKey
import com.programmersbox.anime.shared.link.openAsTv
import com.programmersbox.anime.shared.link.replaceText
import com.programmersbox.kmpmodels.KmpStorage
import com.programmersbox.kmpmodels.KmpSubtitle
import com.programmersbox.kmpuiviews.downloads.DownloadSidecar
import com.programmersbox.sharedcomponents.notifier.BannerKind
import com.programmersbox.sharedcomponents.notifier.DefaultInAppNotifier
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.yield
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.measureTime

/** Over a real link. */
@OptIn(ExperimentalTestApi::class)
internal class DesktopTvTest : TvLinkPlayerHarness() {

    // As in the app, everything of these is on the main thread
    private val mainScope = CoroutineScope(scope.coroutineContext + main)
    private val notifier = DefaultInAppNotifier(mainScope)
    private val desktop by lazy { DesktopTv(link, player, notifier, mainScope) }

    private fun errorsShown() = notifier.banners.value.filter { it.kind == BannerKind.Error }.map { it.title to it.subtitle }

    /** The TV's end of the link, which is there although nobody has chosen the TV yet. */
    private suspend fun connected(): LinkChannel {
        tv.start()
        tvs.add(tv.linked)
        finder.tvs.value = listOf(tv.open)
        withContext(main) { desktop.windowFocus("window", true) }
        link.status.first { it is LinkStatus.Connected }
        return tv.phones.first { it.isNotEmpty() }.single()
    }

    private fun playAsync(request: CastRequest = stream, tvId: String? = null): Deferred<Boolean> =
        scope.async(start = CoroutineStart.UNDISPATCHED) { desktop.play(tvId, request) }

    private fun LinkPlayRequest.playing() = PlayerState(LinkPlayerState(playing = true, durationMs = 1_400_000, requestId = id))

    /** What the TV was sent, which it plays now. */
    private suspend fun LinkChannel.plays(request: CastRequest = stream): LinkPlayRequest {
        val result = playAsync(request)
        val sent = received()
        send(sent.playing())
        assertTrue(result.await())
        return sent
    }

    private fun get(url: String): String? = try {
        http.newCall(Request.Builder().url(url).build()).execute().use { if (it.isSuccessful) it.body.string() else null }
    } catch (_: IOException) {
        null
    }

    // region What it plays

    @Test
    fun aStreamKeepsItsHeadersAndPosition() = test {
        val storage = KmpStorage(
            link = "https://hoshi.example/1.m3u8",
            source = "Server",
            mimeType = "application/x-mpegURL",
            subtitles = listOf(KmpSubtitle("https://hoshi.example/en.vtt", "English", mapOf("X-Sub" to "1"))),
        )
        storage.headers["X-Key"] = "7"
        val screen = VideoScreen(
            showPath = "https://hoshi.example/1.m3u8",
            showName = "Episode 1",
            downloadOrStream = false,
            referer = "https://hoshi.example/",
            episodeUrl = "https://hoshi.example/episode/1",
            itemUrl = "https://hoshi.example",
            source = "Hoshi source",
        )
        val request = streamCastRequest(storage, screen, "Hoshi", "https://hoshi.example/hoshi.jpg", positionMs = 61_000, subtitle = 0)
        assertEquals(mapOf("X-Key" to "7", "referer" to "https://hoshi.example/"), request.sourceHeaders)

        val sent = connected().plays(request)
        assertEquals("https://hoshi.example/1.m3u8", sent.url)
        assertEquals("application/x-mpegURL", sent.mimeType)
        assertEquals("7", sent.headers["X-Key"])
        assertEquals("https://hoshi.example/", sent.headers["referer"])
        // What the player here sends too
        assertEquals("video", sent.headers["sec-fetch-dest"])
        assertEquals(61_000, sent.startPositionMs)
        assertEquals(storage.subtitles, sent.subtitles)
        assertEquals(0, sent.selectedSubtitle)
        assertEquals(listOf("Hoshi", "Episode 1", "https://hoshi.example/hoshi.jpg"), listOf(sent.showTitle, sent.episodeName, sent.posterUrl))
        assertEquals(
            listOf("https://hoshi.example", "https://hoshi.example/episode/1", "Hoshi source"),
            listOf(sent.itemUrl, sent.episodeUrl, sent.source),
        )
    }

    @Test
    fun aDownloadIsServedWithItsSubtitles() = test {
        val video = folder.newFile("Episode 1.mp4").apply { writeText("the video") }
        folder.newFile("Episode 1.0.English.srt").writeText("1\n00:00:01,000 --> 00:00:02,000\nHello\n")
        val generated = folder.newFolder("generated")
        File(generated, "Episode 1.1.Deutsch.srt").writeText("1\n00:00:01,000 --> 00:00:02,000\nHallo\n")
        val sidecar = DownloadSidecar(
            chapterUrl = "https://hoshi.example/episode/1", chapterName = "Episode 1", itemUrl = "https://hoshi.example", source = "Hoshi source",
        )
        val request = downloadCastRequest(video, sidecar, positionMs = 5_000, moreSubtitles = generated).copy(selectedSubtitle = 1)

        val phone = connected()
        val sent = phone.plays(request)
        assertEquals("the video", get(sent.url))
        assertEquals(listOf("English", "Deutsch"), sent.subtitles.map { it.lang })
        assertTrue("Hallo" in get(sent.subtitles[1].url)!!)
        assertEquals(1, sent.selectedSubtitle)
        assertEquals("downloaded", sent.subtitleOrigin)
        assertEquals("Episode 1", sent.episodeName)
        assertEquals(5_000, sent.startPositionMs)
        assertEquals(
            listOf("https://hoshi.example", "https://hoshi.example/episode/1", "Hoshi source"),
            listOf(sent.itemUrl, sent.episodeUrl, sent.source),
        )
        // Not what is beside it, and nothing once it is over
        assertNull(get(sent.url.substringBeforeLast('/') + "/Episode 1.mp4"))
        phone.send(PlayerState(null))
        player.untilEnded()
        assertNull(get(sent.url))
    }

    // endregion

    // region Playing

    @Test
    fun isCastingWhileTheTvPlays() = test {
        val phone = connected()
        assertFalse(desktop.isCasting)
        phone.plays()
        assertTrue(desktop.isCasting)
        assertTrue(errorsShown().isEmpty())
        assertTrue(notifier.banners.value.isEmpty())
        phone.close()
        player.until { it.isLost }
        assertFalse(desktop.isCasting)
    }

    @Test
    fun aChosenTvIsConnectedFirst() = test {
        connected()
        openBedroom()
        val result = playAsync(tvId = "bedroom")
        val sent = received(bedroom)
        bedroom.phones.value.single().send(sent.playing())
        assertTrue(result.await())
        assertEquals("Bedroom", desktop.state.value.deviceName)
    }

    /** Another TV that is open too. */
    private suspend fun openBedroom() {
        bedroom.start()
        tvs.add(bedroom.linked)
        finder.tvs.value = listOf(tv.open, bedroom.open)
    }

    @Test
    fun theTvBeforeIsStoppedFirst() = test {
        val phone = connected()
        phone.plays()
        openBedroom()
        val result = playAsync(tvId = "bedroom")
        assertEquals(Control(LinkAction.Stop), receive())
        // It is still connected, so that nothing gets lost
        assertEquals("living-room", assertIs<LinkStatus.Connected>(link.status.value).tv.deviceId)
        phone.send(PlayerState(null))
        val sent = received(bedroom)
        bedroom.phones.value.single().send(sent.playing())
        assertTrue(result.await())
        assertEquals("Bedroom", desktop.state.value.deviceName)
        assertTrue(errorsShown().isEmpty())
    }

    @Test
    fun aTvThatDoesNotStopHoldsUpNothing() = test {
        connected().plays()
        openBedroom()
        val result = playAsync(tvId = "bedroom")
        val sent = received(bedroom)
        assertEquals(Control(LinkAction.Stop), receive())
        bedroom.phones.value.single().send(sent.playing())
        assertTrue(result.await())
    }

    @Test
    fun somebodyElsesVideoGoesOnWhenAnotherTvIsChosen() = test {
        val phone = connected()
        phone.send(PlayerState(LinkPlayerState(showTitle = "Lantern Road", playing = true)))
        player.onMain { choose(tv.id) }
        player.until { it.playing }
        openBedroom()
        val result = playAsync(tvId = "bedroom")
        bedroom.phones.first { it.isNotEmpty() }.single().send(received(bedroom).playing())
        assertTrue(result.await())
        assertTrue(tv.received.isEmpty)
    }

    @Test
    fun anEpisodeThatCannotBePreparedSaysSo() = test {
        val phone = connected()
        assertFalse(desktop.play(null) { throw IOException("/videos/Hoshi 1.mp4") })
        assertEquals(listOf<Pair<String, String?>>("Couldn't play on TV" to null), errorsShown())
        assertTrue(notifier.banners.value.none { it.kind == BannerKind.Progress })
        phone.plays()
    }

    @Test
    fun aFailureSaysWhy() = test {
        assertFalse(desktop.play(null, stream))
        assertEquals(listOf<Pair<String, String?>>("Couldn't play on TV" to "The TV isn't connected"), errorsShown())
        withContext(main) { notifier.dismissAll() }

        val phone = connected()
        wifi = null
        val video = folder.newFile("Episode 1.mp4")
        assertFalse(desktop.play(null, downloadCastRequest(video, null, 0)))
        assertEquals(
            listOf<Pair<String, String?>>("Couldn't play on TV" to "Connect this computer to the same network as your TV."),
            errorsShown(),
        )
        assertFalse(desktop.isCasting)
        withContext(main) { notifier.dismissAll() }

        val result = playAsync()
        phone.send(PlayFailed("The TV can't open this link", received().id))
        assertFalse(result.await())
        val shown = notifier.banners.first { banners -> banners.any { it.kind == BannerKind.Error } && banners.none { it.kind == BannerKind.Progress } }
        assertEquals(listOf("Couldn't play on TV: The TV can't open this link"), shown.map { it.title })
        // The next episode opens here again
        assertFalse(desktop.isCasting)
    }

    // What plays there isn't from this computer
    @Test
    fun aFailureLeavesTheTvAlone() = test {
        val phone = connected()
        phone.send(PlayerState(LinkPlayerState(showTitle = "Lantern Road", playing = true)))
        val result = playAsync()
        phone.send(PlayFailed("The TV can't open this link", received().id))
        assertFalse(result.await())
        assertFalse(desktop.isCasting)
        link.send(SetupEnd)
        assertEquals(SetupEnd, receive())
    }

    @Test
    fun aDoublePressPlaysOnce() = test {
        val phone = connected()
        val first = playAsync()
        assertFalse(desktop.play(null, stream))
        phone.send(received().playing())
        assertTrue(first.await())
        assertTrue(tv.received.isEmpty)
        assertTrue(errorsShown().isEmpty())
        // And again after that
        phone.plays()
    }

    @Test
    fun theTextsAreForAComputer() {
        assertEquals("This TV doesn't know this computer anymore. Link it again.", LinkRefusal.NotPaired.explainToComputer())
        LinkRefusal.entries.map { it.explainToComputer() }.forEach { assertFalse("phone" in it || "can its code" in it, it) }
    }

    // endregion

    @Test
    fun inFrontWhileAnyWindowHasTheFocus() = test {
        val seen = CopyOnWriteArrayList<Boolean>()
        scope.launch(Dispatchers.Unconfined) { link.inForeground.collect { seen += it } }
        suspend fun focus(window: String, focused: Boolean) = withContext(main) { desktop.windowFocus(window, focused) }
        focus("one", true)
        // Either of them can say so first
        focus("two", true)
        focus("one", false)
        focus("two", false)
        focus("one", true)
        focus("one", false)
        focus("one", false)
        link.inForeground.first { !it }
        assertEquals(listOf(false, true, false), seen.toList())
    }

    @Test
    fun aWindowTellsAboutItsFocus() {
        var isFocused by mutableStateOf(true)
        var isOpen by mutableStateOf(true)
        val info = object : WindowInfo {
            override val isWindowFocused get() = isFocused
        }
        runComposeUiTest {
            setContent { CompositionLocalProvider(LocalWindowInfo provides info) { if (isOpen) TvWindowFocus(desktop, "window") } }
            waitForIdle()
            assertTrue(link.inForeground.value)
            isFocused = false
            waitUntil(timeoutMillis = 10_000) { !link.inForeground.value }
            assertTrue(desktop.isLastFocused("window"))
            isFocused = true
            waitUntil(timeoutMillis = 10_000) { link.inForeground.value }
            isOpen = false
            waitUntil(timeoutMillis = 10_000) { !link.inForeground.value }
            assertFalse(desktop.isLastFocused("window"))
        }
    }

    // region Typing while another app has the focus

    /** In virtual time, except for the connection. The TV waits for text. */
    private inner class TypingTest(val test: TestScope) {
        val notifier = DefaultInAppNotifier(test.backgroundScope)
        val desktop = DesktopTv(link, player, notifier, test.backgroundScope)
        val typeOnTv = TypeOnTv(link, notifier, test.backgroundScope, onComputer = true) { false }

        init {
            desktop.follow(typeOnTv)
        }

        suspend fun until(condition: () -> Boolean) {
            while (!condition()) {
                Snapshot.sendApplyNotifications()
                test.runCurrent()
                yield()
            }
        }

        fun focus(focused: Boolean) {
            desktop.windowFocus("window", focused)
            test.runCurrent()
        }

        suspend fun offered() {
            tv.start()
            tvs.add(tv.linked)
            finder.tvs.value = listOf(tv.open)
            focus(true)
            until { link.status.value is LinkStatus.Connected && tv.phones.value.size == 1 }
            say()
            until { notifier.banners.value.isNotEmpty() }
        }

        suspend fun say() = tv.phones.value.single().send(Typing(TypingField(1, "Password", "", isPassword = true, isSingleLine = true)))

        suspend fun open(): TvTextField {
            offered()
            notifier.performAction(notifier.banners.value.single().id)
            test.runCurrent()
            return assertNotNull(typeOnTv.sheet.value)
        }

        suspend fun type(field: TvTextField, text: String): String? {
            field.text.replaceText(text)
            var got: TypeText? = null
            until {
                test.advanceTimeBy(100.milliseconds)
                got = got ?: tv.received.tryReceive().getOrNull() as TypeText?
                got != null
            }
            return got?.text
        }

        fun assertGoes(inTime: Duration) {
            test.advanceTimeBy(inTime - 1.milliseconds)
            test.runCurrent()
            assertTrue(link.inForeground.value)
            test.advanceTimeBy(1.milliseconds)
            test.runCurrent()
            assertFalse(link.inForeground.value)
        }
    }

    private fun typing(block: suspend TypingTest.() -> Unit) = runTest { TypingTest(this).block() }

    @Test
    fun typingGoesOnAfterAMomentInAnotherApp() = typing {
        val field = open()
        assertEquals("hid", type(field, "hid"))
        focus(false)
        test.advanceTimeBy(59.seconds)
        focus(true)
        test.advanceTimeBy(5.minutes)
        test.runCurrent()
        assertTrue(link.inForeground.value)
        assertSame(field, typeOnTv.sheet.value)
        assertEquals("hidden", type(field, "hidden"))
    }

    @Test
    fun typingEndsAfterAMinuteInAnotherApp() = typing {
        open()
        focus(false)
        assertGoes(inTime = 1.minutes)
        until { typeOnTv.sheet.value == null && tv.phones.value.isEmpty() }
        focus(true)
        until { link.status.value is LinkStatus.Connected && tv.phones.value.size == 1 }
        say()
        until { notifier.banners.value.isNotEmpty() }
        assertNull(typeOnTv.sheet.value)
    }

    @Test
    fun aWindowThatHadNoFocusDoesNotKeepTheLinkLonger() = typing {
        open()
        focus(false)
        test.advanceTimeBy(30.seconds)
        desktop.windowFocus("second", false)
        assertGoes(inTime = 30.seconds)
    }

    @Test
    fun theLinkEndsIfNoWindowEverHadTheFocus() = typing {
        link.setForeground(true)
        focus(false)
        assertGoes(inTime = 1.seconds)
    }

    @Test
    fun theLinkEndsWithThePanelInAnotherApp() = typing {
        open()
        focus(false)
        test.advanceTimeBy(20.seconds)
        test.runCurrent()
        assertTrue(link.inForeground.value)
        typeOnTv.close()
        test.runCurrent()
        assertFalse(link.inForeground.value)
    }

    @Test
    fun aPanelThatClosesAtOnceLeavesTheUsualSecond() = typing {
        open()
        focus(false)
        typeOnTv.close()
        assertGoes(inTime = 1.seconds)
    }

    @Test
    fun onlyThePanelKeepsTheLinkLonger() = typing {
        offered()
        focus(false)
        assertGoes(inTime = 1.seconds)
    }

    /** Such as while the app starts. */
    @Test
    fun aBusyMainThreadMissesNothing() = runTest {
        val notifier = DefaultInAppNotifier(backgroundScope)
        TypeOnTv(link, notifier, backgroundScope, onComputer = true) { false }
        val player = TvLinkPlayer(link, server, { false }, backgroundScope, {})
        tv.start()
        tvs.add(tv.linked)
        finder.tvs.value = listOf(tv.open)
        // The thread of the test is the main thread here, and does nothing else until all of it was said
        runBlocking {
            val said = launch(Dispatchers.Unconfined) { link.messages.first { it == SetupEnd } }
            link.setForeground(true)
            val phone = tv.phones.first { it.isNotEmpty() }.single()
            phone.send(PlayerState(LinkPlayerState(showTitle = "Lantern Road", playing = true)))
            phone.send(Typing(TypingField(1, "Search", "", isPassword = false, isSingleLine = true)))
            phone.send(SetupEnd)
            said.join()
        }
        runCurrent()
        assertEquals("Living room is waiting for text", notifier.banners.value.singleOrNull()?.title)
        player.choose(tv.id)
        runCurrent()
        assertEquals("Lantern Road", player.state.value.showTitle)
    }

    // endregion

    // region Quitting

    /** Quits while the main thread is gone. */
    private fun quit(): Duration {
        val gone = CountDownLatch(1)
        main.executor.execute { gone.await() }
        try {
            return measureTime { desktop.stopOnQuit() }
        } finally {
            gone.countDown()
        }
    }

    @Test
    fun quittingSendsStop() = test {
        val phone = connected()
        phone.plays()
        scope.launch {
            assertEquals(Control(LinkAction.Stop), receive())
            phone.send(PlayerState(null))
        }
        // It doesn't wait longer than the TV needs
        val took = quit()
        assertTrue(took < 900.milliseconds, "$took")
        assertTrue(tv.received.isEmpty)
    }

    @Test
    fun quittingSendsNothingIfNothingIsFromHere() = test {
        val phone = connected()
        quit()
        phone.send(PlayerState(LinkPlayerState(showTitle = "Lantern Road", playing = true)))
        player.onMain { choose(tv.id) }
        player.until { it.playing }
        quit()
        link.send(SetupEnd)
        assertEquals(SetupEnd, receive())
    }

    @Test
    fun quittingTakesASecondAtMost() = test {
        connected().plays()
        // It gets the message, but says nothing
        val took = quit()
        assertTrue(took < 1_300.milliseconds, "$took")
        assertEquals(Control(LinkAction.Stop), receive())
    }

    @Test
    fun quittingDoesNotWaitForAStuckMessage() = test {
        val server = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))
        // Nothing else holds it once the TV stops reading, and Java closes a socket that is garbage
        val accepted = CompletableDeferred<Socket>()
        try {
            scope.launch(Dispatchers.IO) {
                val transport = RawTransport(server.accept().also(accepted::complete)).also { it.upgrade() }
                val channel = assertIs<OpenResult.Open>(openAsTv(transport) { _, _ -> TvAnswer.Accept(loginKey("secret", "token")) }).channel
                assertIs<Login>(channel.incoming.first())
                channel.send(Welcome("Living room"))
                channel.send(assertIs<Play>(channel.incoming.first()).request.playing())
                // From here on it reads nothing
                awaitCancellation()
            }
            tvs.add(LinkedTv("frozen", "Living room", "token", "secret"))
            finder.tvs.value = listOf(OpenTv("frozen", "Living room", "127.0.0.1", server.localPort))
            withContext(main) { desktop.windowFocus("window", true) }
            link.status.first { it is LinkStatus.Connected }
            assertTrue(desktop.play(null, stream))
            val isStuck = CompletableDeferred<Unit>()
            scope.launch {
                val message = TypeText(1, "a".repeat(80_000), done = false)
                while (true) {
                    val sending = scope.async { link.send(message) }
                    if (withTimeoutOrNull(1.seconds) { sending.await() } == null) isStuck.complete(Unit)
                    if (!sending.await()) break
                }
            }
            isStuck.await()
            val took = quit()
            assertTrue(took < 1_300.milliseconds, "$took")
            accepted.await().close()
        } finally {
            server.close()
        }
    }

    // endregion
}
