package com.programmersbox.anime.shared.link

import android.app.Application
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import okio.ByteString.Companion.toByteString
import org.junit.After
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class TvLinkTest {

    private val store = TestPreferences()
    private val tvs = LinkedTvs { store }
    private val finder = FakeFinder()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val servers = CopyOnWriteArrayList<TestTv>()
    private val sockets = CopyOnWriteArrayList<ServerSocket>()

    // Nothing is found on 127.0.0.1 in the app
    private fun link(patience: Duration = 10.seconds, retryAfter: List<Duration> = listOf(1.milliseconds, 20.milliseconds)) =
        TvLink(tvs, finder, scope, "Pixel 9", patience, retryAfter, localAddress = { it })

    private val link by lazy { link() }

    @After
    fun tearDown() {
        scope.cancel()
        servers.forEach(TestTv::stop)
        sockets.forEach(ServerSocket::close)
    }

    private class FakeFinder : TvFinder {
        val tvs = MutableStateFlow(emptyList<OpenTv>())
        val searches = MutableStateFlow(0)
        val started = AtomicInteger()
        override val open: Flow<List<OpenTv>> = flow {
            started.incrementAndGet()
            searches.update { it + 1 }
            emitAll(tvs)
        }.onCompletion { searches.update { it - 1 } }
    }

    /** What a TV says over a real WebSocket. */
    private inner class TestTv(val id: String = "living-room", val name: String = "Living room") {
        val secret = "the-secret-of-$id"
        var token: String? = "the-token-of-$id"
        var refusal: LinkRefusal? = null
        var version = LINK_VERSION

        /** Before the TV says whether it knows the phone. */
        var opening: suspend () -> Unit = {}

        /** What the TV does with the code; true lets the phone in. */
        var welcome: suspend (PairRequest) -> Welcome? = { if (it.code == "123456") Welcome(name, token) else null }
        val attempts = MutableStateFlow(0)
        val phones = MutableStateFlow(emptyList<LinkChannel>())
        val firsts = CopyOnWriteArrayList<LinkMessage>()
        val received = Channel<LinkMessage>(Channel.UNLIMITED)
        private var server: MockWebServer? = null

        init {
            servers += this
        }

        fun start(): TestTv {
            server = MockWebServer().apply {
                dispatcher = object : Dispatcher() {
                    override fun dispatch(request: RecordedRequest): MockResponse {
                        if (request.url.encodedPath != LINK_PATH) return MockResponse(code = 404)
                        attempts.update { it + 1 }
                        val transport = OkTransport()
                        scope.launch { serve(transport) }
                        return MockResponse.Builder().webSocketUpgrade(transport).build()
                    }
                }
                start(InetAddress.getByName("127.0.0.1"), 0)
            }
            return this
        }

        fun stop() {
            server?.close()
            server = null
        }

        val open get() = OpenTv(id, name, "127.0.0.1", server!!.port)
        val linked get() = LinkedTv(id, name, token!!, secret)
        fun invite(code: String = "123456") = LinkInvite("127.0.0.1", server!!.port, id, name, code, secret)

        private suspend fun serve(transport: OkTransport) {
            if (version != LINK_VERSION) return transport.send(byteArrayOf(version.toByte()) + ByteArray(32))
            val opened = openAsTv(transport) { _, pairing ->
                opening()
                refusal?.let(TvAnswer::Refuse) ?: TvAnswer.Accept(if (pairing) pairingKey(secret) else loginKey(secret, token!!))
            }
            val channel = (opened as? OpenResult.Open)?.channel ?: return
            val first = channel.incoming.firstOrNull() ?: return
            firsts += first
            val answer = when (first) {
                is PairRequest -> welcome(first)
                is Login -> Welcome(name).takeIf { first.token == token }
                else -> null
            }
            if (answer == null) return channel.close()
            channel.send(answer)
            phones.update { it + channel }
            channel.incoming.collect(received::send)
            phones.update { it - channel }
        }
    }

    private class OkTransport : WebSocketListener(), LinkTransport {
        private val frames = Channel<ByteArray>(Channel.UNLIMITED)
        private val opened = Channel<WebSocket>(1)

        @Volatile
        var socket: WebSocket? = null

        override fun onOpen(webSocket: WebSocket, response: Response) {
            socket = webSocket
            opened.trySend(webSocket)
        }

        override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
            frames.trySend(bytes.toByteArray())
        }

        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
            webSocket.close(1000, null)
            frames.close()
        }

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
            frames.close()
        }

        override suspend fun send(frame: ByteArray) {
            check((socket ?: opened.receive()).send(frame.toByteString()))
        }

        override suspend fun receive() = frames.receiveCatching().getOrNull()
        override suspend fun close() {
            socket?.close(1000, null)
            frames.close()
        }
    }

    private fun test(block: suspend CoroutineScope.() -> Unit) = runBlocking(Dispatchers.Default) { withTimeout(60.seconds, block) }

    /** An address where nobody listens. */
    private fun dead(tv: TestTv) =
        OpenTv(tv.id, tv.name, "127.0.0.1", ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { it.localPort })

    private suspend inline fun <reified T : LinkStatus> until(link: TvLink = this.link): T = link.status.first { it is T } as T

    // region Pairing

    @Test
    fun pairs_and_remembers() = test {
        val tv = TestTv().start()
        assertEquals(tv.linked, link.pair(tv.invite()).getOrThrow())
        assertEquals(listOf(tv.linked), tvs.tvs.first())
        assertEquals("Pixel 9", (tv.firsts.single() as PairRequest).phoneName)

        tv.token = "a-newer-token"
        assertTrue(link.pair(tv.invite()).isSuccess)
        assertEquals(listOf("a-newer-token"), tvs.tvs.first().map { it.token })
        // The app isn't in the foreground
        assertEquals(0, finder.started.get())
        assertIs<LinkStatus.Off>(link.status.value)
    }

    @Test
    fun a_paired_tv_is_connected_without_a_search() = test {
        val tv = TestTv().start()
        link.setForeground(true)
        assertTrue(link.pair(tv.invite()).isSuccess)
        assertEquals("living-room", until<LinkStatus.Connected>().tv.deviceId)
        assertIs<Login>(tv.firsts.last())
    }

    @Test
    fun a_new_tv_takes_the_place_of_the_connected_one() = test {
        val old = TestTv("old").start()
        val new = TestTv("new").start()
        tvs.add(old.linked)
        finder.tvs.value = listOf(old.open, new.open)
        link.setForeground(true)
        until<LinkStatus.Connected>()
        assertTrue(link.pair(new.invite()).isSuccess)
        link.status.first { it is LinkStatus.Connected && it.tv.deviceId == "new" }
        old.phones.first { it.isEmpty() }
    }

    private suspend fun failure(invite: LinkInvite, link: TvLink = this.link) = link.pair(invite).exceptionOrNull()!!.message

    @Test
    fun an_unreachable_tv_gives_up_in_time() = test {
        val closed = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { it.localPort }
        val message = "Couldn't reach the TV. Are both on the same Wi-Fi?"
        assertEquals(message, withTimeout(10.seconds) { failure(TestTv().start().invite().copy(port = closed)) })

        // Takes the connection and says nothing
        val silent = ServerSocket(0, 5, InetAddress.getByName("127.0.0.1")).also { sockets += it }
        assertEquals(message, withTimeout(10.seconds) { failure(TestTv().start().invite().copy(port = silent.localPort), link(300.milliseconds)) })
        assertEquals(emptyList(), tvs.tvs.first())
    }

    @Test
    fun an_opening_without_a_welcome_gives_up_in_time() = test {
        val tv = TestTv().start()
        tv.welcome = { awaitCancellation() }
        assertTrue(withTimeout(10.seconds) { link(1.seconds).pair(tv.invite()) }.isFailure)
    }

    @Test
    fun a_code_that_does_not_work_anymore() = test {
        val message = "This code doesn't work anymore. Scan the one on the TV now."
        val tv = TestTv().start()
        // The TV just hangs up
        assertEquals(message, failure(tv.invite(code = "000000")))
        assertEquals(message, failure(tv.invite().copy(secret = "an-older-secret")))
        tv.welcome = { Welcome("Living room", token = null) }
        assertEquals(message, failure(tv.invite()))
        tv.welcome = { Welcome("Living room", token = "") }
        assertEquals(message, failure(tv.invite()))
        tv.refusal = LinkRefusal.CodeExpired
        assertEquals(message, failure(tv.invite()))
        assertEquals(LinkRefusal.CodeExpired, assertIs<LinkStatus.Refused>(link.status.value).why)
        assertEquals(emptyList(), tvs.tvs.first())
    }

    @Test
    fun an_invite_from_elsewhere_is_not_followed() = test {
        val tv = TestTv().start()
        // As in the app
        val link = TvLink(tvs, finder, scope, "Pixel 9")
        assertTrue(link.pair(tv.invite()).isFailure)
        assertTrue(link.pair(tv.invite().copy(address = "localhost")).isFailure)
        assertEquals(0, tv.attempts.value)
    }

    // Otherwise whoever answers there could send the phone to any address
    @Test
    fun a_redirect_is_not_followed() = test {
        val elsewhere = TestTv().start()
        val fake = MockWebServer().apply {
            dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest) =
                    MockResponse.Builder().code(302).addHeader("Location", "http://127.0.0.1:${elsewhere.open.port}$LINK_PATH").build()
            }
            start(InetAddress.getByName("127.0.0.1"), 0)
        }
        fake.use {
            assertTrue(link.pair(elsewhere.invite().copy(port = fake.port)).isFailure)
            assertEquals(1, fake.requestCount)
        }
        assertEquals(0, elsewhere.attempts.value)
    }

    // endregion

    // region Staying connected

    @Test
    fun no_linked_tv_no_search() = test {
        finder.tvs.value = listOf(TestTv().start().open)
        link.setForeground(true)
        link.openTvs.launchIn(scope)
        // Shows that the link has looked at the list, and still searches as soon as there is a TV
        tvs.remove("nobody")
        assertEquals(0, finder.started.get())
        val tv = TestTv("bedroom").start()
        tvs.add(tv.linked)
        finder.searches.first { it == 1 }
        tvs.remove("bedroom")
        finder.searches.first { it == 0 }
        assertEquals(1, finder.started.get())
        assertIs<LinkStatus.Off>(link.status.value)
    }

    @Test
    fun connects_in_the_foreground_only() = test {
        val tv = TestTv().start()
        tvs.add(tv.linked)
        finder.tvs.value = listOf(tv.open)
        assertFalse(link.send(SetupEnd))

        link.setForeground(true)
        until<LinkStatus.Connected>()
        assertTrue(link.send(SetupEnd))
        assertEquals(SetupEnd, tv.received.receive())
        // Nobody looks anymore
        finder.searches.first { it == 0 }

        link.setForeground(false)
        until<LinkStatus.Off>()
        tv.phones.first { it.isEmpty() }
        assertFalse(link.send(SetupEnd))

        link.setForeground(true)
        until<LinkStatus.Connected>()
        link.keep(true)
        link.setForeground(false)
        assertTrue(link.send(TypeText(1, "still here", false)))
        assertEquals(TypeText(1, "still here", false), tv.received.receive())
        assertEquals(2, tv.attempts.value)

        link.keep(false)
        until<LinkStatus.Off>()
        finder.searches.first { it == 0 }
    }

    @Test
    fun leaving_and_coming_back_at_once_connects_again() = test {
        val tv = TestTv().start()
        tvs.add(tv.linked)
        finder.tvs.value = listOf(tv.open)
        link.setForeground(true)
        until<LinkStatus.Connected>()
        repeat(10) { round ->
            link.setForeground(false)
            if (round % 2 == 0) link.setForeground(true) else link.keep(true)
            tv.attempts.first { it == round + 2 }
            until<LinkStatus.Connected>()
            // For the next round. The connection stays, because one of both is always on.
            link.setForeground(true)
            link.keep(false)
        }
    }

    @Test
    fun a_connection_does_not_need_the_store() = test {
        val tv = TestTv().start()
        tvs.add(tv.linked.copy(name = "Its old name"))
        tvs.phoneId()
        store.isFull = true
        finder.tvs.value = listOf(tv.open)
        link.setForeground(true)
        val phone = tv.phones.first { it.isNotEmpty() }.single()
        until<LinkStatus.Connected>()
        val message = async(start = CoroutineStart.UNDISPATCHED) { link.messages.first() }
        phone.send(PlayFailed("no"))
        assertEquals(PlayFailed("no"), message.await())
        assertEquals(1, tv.attempts.value)
    }

    @Test
    fun messages_arrive() = test {
        val tv = TestTv().start()
        tvs.add(tv.linked)
        finder.tvs.value = listOf(tv.open)
        val message = async(start = CoroutineStart.UNDISPATCHED) { link.messages.first() }
        link.setForeground(true)
        tv.phones.first { it.isNotEmpty() }.single().send(PlayFailed("no"))
        assertEquals(PlayFailed("no"), message.await())
    }

    @Test
    fun finds_a_moved_tv() = test {
        val tv = TestTv().start()
        tvs.add(tv.linked)
        finder.tvs.value = listOf(tv.open)
        link.setForeground(true)
        until<LinkStatus.Connected>()
        val before = tv.open.port

        tv.stop()
        finder.tvs.value = emptyList()
        assertEquals("living-room", until<LinkStatus.Lost>().tv.deviceId)
        finder.searches.first { it == 1 }

        tv.start()
        assertTrue(before != tv.open.port)
        finder.tvs.value = listOf(tv.open)
        until<LinkStatus.Connected>()
    }

    // A TV that lost its power is still announced for a while
    @Test
    fun keeps_trying_an_address_that_is_dead() = test {
        val tv = TestTv().start()
        tvs.add(tv.linked)
        finder.tvs.value = listOf(dead(tv))
        link.setForeground(true)
        until<LinkStatus.Lost>()
        // Each try is with a new search
        while (finder.started.get() < 4) finder.searches.first { it == 1 }
        finder.tvs.value = listOf(tv.open)
        until<LinkStatus.Connected>()
    }

    @Test
    fun a_tv_that_forgot_this_phone() = test {
        val tv = TestTv().start()
        tvs.add(tv.linked)
        finder.tvs.value = listOf(tv.open)
        tv.refusal = LinkRefusal.NotPaired
        link.setForeground(true)
        val refused = until<LinkStatus.Refused>()
        assertEquals(LinkRefusal.NotPaired, refused.why)
        assertEquals("living-room", refused.tv?.deviceId)
        // Neither a search nor a try, although the TV is there
        finder.searches.first { it == 0 }
        finder.tvs.value = listOf(tv.open)
        assertEquals(1, tv.attempts.value)
        // Anybody can refuse
        assertEquals(listOf(tv.linked), tvs.tvs.first())

        link.setForeground(false)
        until<LinkStatus.Off>()
        link.setForeground(true)
        until<LinkStatus.Refused>()
        assertEquals(2, tv.attempts.value)

        tv.refusal = null
        assertTrue(link.pair(tv.invite()).isSuccess)
        until<LinkStatus.Connected>()
    }

    // An old announcement, and somebody who claims to be the TV
    @Test
    fun other_entries_do_not_hide_the_real_tv() = test {
        val tv = TestTv().start()
        val fake = TestTv().start()
        fake.refusal = LinkRefusal.NotPaired
        tvs.add(tv.linked)
        listOf(
            listOf(tv.open, dead(tv), fake.open),
            listOf(tv.open, fake.open, dead(tv)),
            listOf(fake.open, tv.open, fake.open),
        ).forEach { entries ->
            finder.tvs.value = entries
            link.setForeground(true)
            until<LinkStatus.Connected>()
            link.setForeground(false)
            until<LinkStatus.Off>()
        }
        assertEquals(3, tv.attempts.value)
    }

    @Test
    fun many_entries_are_not_tried_all_at_once() = test {
        val tv = TestTv().start()
        val fake = TestTv().start()
        fake.refusal = LinkRefusal.NotPaired
        tvs.add(tv.linked)
        val fakes = List(12) { OpenTv(tv.id, "Fake $it", "127.0.0.1", fake.open.port) }
        finder.tvs.value = fakes.take(6) + tv.open + fakes.drop(6)

        val patient = link(retryAfter = listOf(1.hours))
        patient.setForeground(true)
        patient.status.first { it is LinkStatus.Lost || it is LinkStatus.Refused || it is LinkStatus.Connected }
        assertEquals(4, fake.attempts.value)
        assertIs<LinkStatus.Lost>(patient.status.value)
        patient.setForeground(false)
        until<LinkStatus.Off>(patient)

        // The real one has its turn after some waits
        link.setForeground(true)
        until<LinkStatus.Connected>()
    }

    @Test
    fun a_refusal_does_not_end_the_search_while_an_entry_is_silent() = test {
        val tv = TestTv().start()
        val fake = TestTv().start()
        fake.refusal = LinkRefusal.NotPaired
        tvs.add(tv.linked)
        finder.tvs.value = listOf(fake.open, dead(tv))
        link.setForeground(true)
        fake.attempts.first { it >= 2 }
        finder.tvs.value = listOf(fake.open, tv.open)
        until<LinkStatus.Connected>()
        link.setForeground(false)
        until<LinkStatus.Off>()
        // Now all of them refuse
        tv.refusal = LinkRefusal.NotPaired
        link.setForeground(true)
        until<LinkStatus.Refused>()
        finder.searches.first { it == 0 }
    }

    @Test
    fun a_tv_that_is_removed_while_it_refuses() = test {
        val tv = TestTv().start()
        val bedroom = TestTv("bedroom", "Bedroom").start()
        val asked = CompletableDeferred<Unit>()
        val removed = CompletableDeferred<Unit>()
        tv.refusal = LinkRefusal.NotPaired
        tv.opening = {
            asked.complete(Unit)
            removed.await()
        }
        tvs.add(tv.linked)
        finder.tvs.value = listOf(tv.open)
        link.setForeground(true)
        asked.await()
        tvs.remove(tv.id)
        until<LinkStatus.Off>()

        val seen = CopyOnWriteArrayList<LinkStatus>()
        val watching = launch(Dispatchers.Unconfined) { link.status.collect(seen::add) }
        removed.complete(Unit)
        finder.tvs.value = listOf(bedroom.open)
        tvs.add(bedroom.linked)
        until<LinkStatus.Connected>()
        watching.cancel()
        assertEquals(emptyList(), seen.filter { it is LinkStatus.Refused || it is LinkStatus.Lost })
    }

    @Test
    fun wrong_version() = test {
        val tv = TestTv().start()
        tv.version = LINK_VERSION + 1
        assertTrue(link.pair(tv.invite()).isFailure)
        assertIs<LinkStatus.Refused>(link.status.value).let {
            assertEquals(LinkRefusal.PhoneTooOld, it.why)
            assertNull(it.tv)
        }
        tvs.add(tv.linked)
        finder.tvs.value = listOf(tv.open)
        link.setForeground(true)
        link.status.first { it is LinkStatus.Refused && it.tv != null && it.why == LinkRefusal.PhoneTooOld }
        link.setForeground(false)
        until<LinkStatus.Off>()
        tv.version = LINK_VERSION - 1
        link.setForeground(true)
        link.status.first { it is LinkStatus.Refused && it.tv != null && it.why == LinkRefusal.TvTooOld }
    }

    @Test
    fun a_removed_tv_is_disconnected() = test {
        val tv = TestTv().start()
        tvs.add(tv.linked)
        finder.tvs.value = listOf(tv.open)
        link.setForeground(true)
        until<LinkStatus.Connected>()
        tvs.remove(tv.id)
        until<LinkStatus.Off>()
        tv.phones.first { it.isEmpty() }
        assertFalse(link.send(SetupEnd))
    }

    @Test
    fun the_tv_used_last_is_preferred() = test {
        val bedroom = TestTv("bedroom", "Bedroom").start()
        val livingRoom = TestTv().start()
        tvs.add(bedroom.linked)
        tvs.add(livingRoom.linked)
        // The other one is found first
        finder.tvs.value = listOf(bedroom.open)
        link.setForeground(true)
        launch {
            finder.searches.first { it == 1 }
            finder.tvs.value = listOf(bedroom.open, livingRoom.open)
        }
        assertEquals("living-room", until<LinkStatus.Connected>().tv.deviceId)

        // Without it, the other one will do, and is the one used last from then on
        livingRoom.stop()
        finder.tvs.value = listOf(bedroom.open)
        link.status.first { it is LinkStatus.Connected && it.tv.deviceId == "bedroom" }
        tvs.tvs.first { it.first().deviceId == "bedroom" }
    }

    @Test
    fun a_refusal_leaves_the_other_tvs() = test {
        val bedroom = TestTv("bedroom", "Bedroom").start()
        val livingRoom = TestTv().start()
        livingRoom.refusal = LinkRefusal.NotPaired
        tvs.add(bedroom.linked)
        tvs.add(livingRoom.linked)
        finder.tvs.value = listOf(bedroom.open, livingRoom.open)
        link.setForeground(true)
        assertEquals("bedroom", until<LinkStatus.Connected>().tv.deviceId)
        assertEquals(1, livingRoom.attempts.value)
    }

    @Test
    fun open_tvs_are_the_linked_ones() = test {
        val bedroom = TestTv("bedroom", "Bedroom").start()
        val livingRoom = TestTv().start()
        tvs.add(bedroom.linked)
        tvs.add(livingRoom.linked)
        finder.tvs.value = listOf(livingRoom.open, OpenTv("a-neighbor", "Living room", "127.0.0.1", 1))
        link.setForeground(true)
        until<LinkStatus.Connected>()
        assertEquals(listOf("living-room"), link.openTvs.first { it.isNotEmpty() }.map { it.deviceId })
        // Someone looks, so the search goes on although a TV is connected
        val both = async { link.openTvs.first { it.size == 2 } }
        finder.searches.first { it == 1 }
        finder.tvs.update { it + bedroom.open }
        assertEquals(listOf("living-room", "bedroom"), both.await().map { it.deviceId })
        finder.searches.first { it == 0 }
    }

    @Test
    fun a_failed_try_does_not_hide_open_tvs() = test {
        val bedroom = TestTv("bedroom", "Bedroom").start()
        val livingRoom = TestTv().start()
        tvs.add(bedroom.linked)
        tvs.add(livingRoom.linked)
        val seen = CopyOnWriteArrayList<Int>()
        val watching = launch(Dispatchers.Unconfined) { link.openTvs.collect { seen += it.size } }
        finder.tvs.value = listOf(bedroom.open, dead(livingRoom))
        link.setForeground(true)
        while (finder.started.get() < 10) finder.searches.first { it == 1 }
        link.openTvs.first { it.size == 2 }
        watching.cancel()
        assertEquals(listOf(0, 2), seen)
    }

    // endregion
}
