package com.programmersbox.anime.shared.cast

import com.programmersbox.anime.shared.link.FakeFinder
import com.programmersbox.anime.shared.link.LinkChannel
import com.programmersbox.anime.shared.link.LinkMessage
import com.programmersbox.anime.shared.link.LinkPlayRequest
import com.programmersbox.anime.shared.link.LinkStatus
import com.programmersbox.anime.shared.link.LinkedTvs
import com.programmersbox.anime.shared.link.Play
import com.programmersbox.anime.shared.link.TestPreferences
import com.programmersbox.anime.shared.link.TestTv
import com.programmersbox.anime.shared.link.TvLink
import com.programmersbox.kmpmodels.KmpSubtitle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import okhttp3.OkHttpClient
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import kotlin.test.AfterTest
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/** A player with a real link to TVs that the test runs. */
internal abstract class TvLinkPlayerHarness {

    @get:Rule
    val folder = TemporaryFolder()

    /** In place of the main thread, which waits for the test. */
    val main = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val tvs = LinkedTvs(TestPreferences().let { store -> { store } })
    val finder = FakeFinder()

    /** Runs when an episode was sent, before the player knows it. */
    @Volatile
    var afterPlay: suspend () -> Unit = {}
    val link: TvLink = object : TvLink(tvs, finder, scope, { "Pixel 9" }, retryAfter = listOf(50.milliseconds), localAddress = { it }) {
        override suspend fun send(message: LinkMessage) = super.send(message).also { if (message is Play) afterPlay() }

        // With real time, also for a test in virtual time. That could otherwise run out while the TV still takes the message
        override suspend fun send(message: LinkMessage, to: LinkStatus.Connected) = withContext(Dispatchers.Default) { super.send(message, to) }
    }
    val http = OkHttpClient()
    var wifi: String? = "127.0.0.1"
    val server = CastMediaServer(http, { wifi }, onlyOnHost = true)
    var isIncognito: suspend (String) -> Boolean = { it == "Secret source" || it == "https://hoshi.example/secret" }
    val errors = CopyOnWriteArrayList<String>()
    val tv = TestTv(scope)
    val bedroom = TestTv(scope, "bedroom", "Bedroom")

    /** What the player said about its sessions: each start with the TV's name, and the one that goes on. */
    val started = CopyOnWriteArrayList<String>()

    @Volatile
    var session: String? = null

    fun player(patience: Duration = 1.hours, openingTime: Duration = 1.hours, goneFor: Duration = 1.hours) = TvLinkPlayer(
        link, server, { isIncognito(it) }, CoroutineScope(scope.coroutineContext + main),
        onSession = { device ->
            session = device
            device?.let { started += it }
        },
        patience, openingTime, goneFor,
    ).also { player -> scope.launch(Dispatchers.Unconfined) { player.playbackErrors.collect { errors += it } } }

    val player by lazy { player() }

    @AfterTest
    fun tearDown() {
        scope.cancel()
        listOf(tv, bedroom).forEach(TestTv::stop)
        server.stop()
        main.close()
    }

    fun test(block: suspend CoroutineScope.() -> Unit) = runBlocking(Dispatchers.Default) { withTimeout(60.seconds, block) }

    suspend fun <T> TvLinkPlayer.onMain(block: suspend TvLinkPlayer.() -> T): T = withContext(main) { block() }
    suspend fun TvLinkPlayer.until(what: (CastUiState) -> Boolean) = state.first(what)
    /** The state changes first. */
    suspend fun untilError() {
        while (errors.isEmpty()) yield()
    }

    suspend fun TvLinkPlayer.untilEnded() = until { it.connection == CastConnection.Disconnected }

    /** The end of the link to [player], which was chosen. */
    suspend fun connect(player: TvLinkPlayer = this.player, tv: TestTv = this.tv): LinkChannel {
        tv.start()
        tvs.add(tv.linked)
        finder.tvs.update { it + tv.open }
        // Collects from the start, as in the app
        player.onMain { }
        link.setForeground(true)
        player.onMain { choose(tv.id) }
        player.until { it.connection == CastConnection.Connected }
        return tv.phones.first { it.isNotEmpty() }.single()
    }

    val stream = CastRequest(
        showTitle = "Hoshi",
        episodeName = "Episode 1",
        posterUrl = "https://hoshi.example/hoshi.jpg",
        url = "https://hoshi.example/1.m3u8",
        mimeType = "application/x-mpegURL",
        headers = mapOf("referer" to "https://hoshi.example/", "X-Key" to "7"),
        sourceHeaders = mapOf("X-Key" to "7"),
        subtitles = listOf(
            KmpSubtitle("https://hoshi.example/en.vtt", "English", mapOf("X-Sub" to "1")),
            KmpSubtitle("https://hoshi.example/de.ass", "Deutsch"),
        ),
        selectedSubtitle = 1,
        startPositionMs = 30_000,
        itemUrl = "https://hoshi.example",
        episodeUrl = "https://hoshi.example/episode/1",
        source = "Hoshi source",
    )

    suspend fun receive(tv: TestTv = this.tv): LinkMessage = tv.received.receive()
    suspend fun received(tv: TestTv = this.tv): LinkPlayRequest = assertIs<Play>(receive(tv)).request

    suspend fun cast(request: CastRequest, player: TvLinkPlayer = this.player): LinkPlayRequest {
        assertEquals(CastResult.Started, player.onMain { cast(request) })
        return received()
    }
}

