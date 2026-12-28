package com.programmersbox.animeworldtv.link

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import com.programmersbox.anime.shared.link.Control
import com.programmersbox.anime.shared.link.LinkAction
import com.programmersbox.anime.shared.link.LINK_PATH
import com.programmersbox.anime.shared.link.LinkChannel
import com.programmersbox.anime.shared.link.LinkInvite
import com.programmersbox.anime.shared.link.LinkMessage
import com.programmersbox.anime.shared.link.LinkMode
import com.programmersbox.anime.shared.link.LinkRefusal
import com.programmersbox.anime.shared.link.LinkTransport
import com.programmersbox.anime.shared.link.Login
import com.programmersbox.anime.shared.link.OpenResult
import com.programmersbox.anime.shared.link.PairRequest
import com.programmersbox.anime.shared.link.PlayFailed
import com.programmersbox.anime.shared.link.SetupEnd
import com.programmersbox.anime.shared.link.Welcome
import com.programmersbox.anime.shared.link.loginKey
import com.programmersbox.anime.shared.link.openAsPhone
import com.programmersbox.anime.shared.link.pairingKey
import com.programmersbox.animeworldtv.player.TestPreferences
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.webSocketSession
import io.ktor.network.sockets.ServerSocket
import io.ktor.websocket.Frame
import io.ktor.websocket.WebSocketSession
import io.ktor.websocket.close
import io.ktor.websocket.readBytes
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.net.InetAddress
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.random.Random
import kotlin.time.Clock
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/** A real server on 127.0.0.1, with the client library that the phone uses. */
@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class, sdk = [34])
class LinkServerTest {

    private var now = Instant.fromEpochSeconds(1_800_000_000)
    private val clock = object : Clock {
        override fun now() = this@LinkServerTest.now
    }
    private val phones = LinkedPhones(TestPreferences().let { store -> { store } })
    private val server = LinkServer(phones, "Living room", clock)
    private val client = HttpClient(CIO) { install(WebSockets) }
    private val received = CopyOnWriteArrayList<FromPhone>()
    private val scope = CoroutineScope(Dispatchers.Default)
    private val sockets = CopyOnWriteArrayList<Socket>()

    @After
    fun tearDown() {
        server.stop()
        client.close()
        scope.cancel()
        sockets.forEach(Socket::close)
    }

    private class KtorTransport(val session: WebSocketSession) : LinkTransport {
        override suspend fun send(frame: ByteArray) = session.send(Frame.Binary(true, frame))
        override suspend fun receive() = (session.incoming.receiveCatching().getOrNull() as? Frame.Binary)?.readBytes()
        override suspend fun close() = session.close()
    }

    private class Phone(val channel: LinkChannel, val welcome: Welcome, val session: WebSocketSession)

    /** Waits for conditions, and never forever. */
    private fun test(block: suspend CoroutineScope.() -> Unit) = runBlocking(Dispatchers.Default) {
        // Undispatched: it listens before the first message
        scope.launch(start = CoroutineStart.UNDISPATCHED) { server.messages.collect { received += it } }
        withTimeout(60.seconds, block)
    }

    private fun startServer() = server.start("127.0.0.1")

    private suspend fun transport(server: LinkServer = this.server) =
        KtorTransport(client.webSocketSession(host = "127.0.0.1", port = server.port!!, path = LINK_PATH))

    private suspend fun open(id: String, key: ByteArray, pairing: Boolean, server: LinkServer = this.server): Pair<OpenResult?, KtorTransport> {
        val transport = transport(server)
        return openAsPhone(transport, id, if (pairing) LinkMode.Pair else LinkMode.Login, key) to transport
    }

    /** Null if the TV doesn't let it in. */
    private suspend fun enter(id: String, key: ByteArray, first: LinkMessage, server: LinkServer = this.server): Phone? {
        val (opened, transport) = open(id, key, first is PairRequest, server)
        val channel = (opened as? OpenResult.Open)?.channel ?: return null
        channel.send(first)
        val welcome = channel.incoming.firstOrNull() as Welcome? ?: return null
        return Phone(channel, welcome, transport.session)
    }

    private suspend fun pair(id: String, invite: LinkInvite = server.invite()!!, on: LinkServer = server, code: String = invite.code) =
        enter(id, pairingKey(invite.secret), PairRequest(code, "Phone $id"), on)

    private suspend fun login(id: String, token: String) =
        enter(id, loginKey(phones.find(id)?.secret ?: "none", token), Login(token))

    private suspend fun refusal(id: String, key: ByteArray, pairing: Boolean) =
        (open(id, key, pairing).first as? OpenResult.Refused)?.why

    private suspend fun untilConnected(vararg ids: String, server: LinkServer = this.server) =
        server.connected.first { it == ids.toSet() }

    /** A connection without any library. */
    private fun rawSocket(server: LinkServer = this.server) =
        Socket(InetAddress.getByName("127.0.0.1"), server.port!!).also {
            it.soTimeout = 30_000
            sockets += it
        }

    private fun Socket.write(bytes: ByteArray) = getOutputStream().run {
        write(bytes)
        flush()
    }

    private fun Socket.upgrade() {
        write("GET $LINK_PATH HTTP/1.1\r\nHost: tv\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Key: dGhlIHNhbXBsZSBub25jZQ==\r\nSec-WebSocket-Version: 13\r\n\r\n".toByteArray())
        val answer = StringBuilder()
        while (!answer.endsWith("\r\n\r\n")) answer.append(getInputStream().read().also { check(it >= 0) }.toChar())
        // The example of RFC 6455
        assertTrue(answer.toString(), "Sec-WebSocket-Accept: s3pPLMBiTxaQ9kYGzzhZRbK+xOo=\r\n" in answer)
    }

    /** Reads until the TV closes it. A reset counts too. */
    private fun Socket.awaitEnd() = try {
        do {
            val byte = getInputStream().read()
        } while (byte >= 0)
    } catch (e: java.net.SocketTimeoutException) {
        throw AssertionError("Still open", e)
    } catch (_: java.io.IOException) {
    }

    // region Pairing

    // An older phone wouldn't know what to do with one
    @Test
    fun only_a_phone_that_says_so_takes_backups() = test {
        startServer()
        val invite = server.invite()!!
        val token = enter("new", pairingKey(invite.secret), PairRequest(invite.code, "New", takesBackups = true))!!.welcome.token!!
        pair("old")
        untilConnected("new", "old")
        assertEquals(setOf("new"), server.takeBackups.value)

        // It went back to an older version
        val back = login("new", token)!!
        server.takeBackups.first { it.isEmpty() }
        back.session.close()
        enter("new", loginKey(phones.find("new")!!.secret, token), Login(token, takesBackups = true))!!
        server.takeBackups.first { it == setOf("new") }
        server.stop()
        assertEquals(emptySet<String>(), server.takeBackups.value)
    }

    @Test
    fun pairing_gives_a_token_that_works() = test {
        startServer()
        val invite = server.invite()!!
        assertEquals("127.0.0.1", invite.address)
        assertEquals(server.port, invite.port)
        assertEquals("Living room", invite.tvName)
        assertEquals(phones.tvId(), invite.deviceId)

        val paired = pair("pixel", invite)!!
        assertEquals("Living room", paired.welcome.tvName)
        val token = paired.welcome.token!!
        untilConnected("pixel")
        val known = phones.find("pixel")!!
        assertEquals("Phone pixel", known.name)
        assertEquals(now.toEpochMilliseconds(), known.linkedAt)
        paired.channel.close()
        untilConnected()

        val again = login("pixel", token)!!
        assertNull(again.welcome.token)
        untilConnected("pixel")
        again.channel.send(Control(LinkAction.TogglePlay))
        again.channel.send(SetupEnd)
        while (received.size < 2) yield()
        assertEquals(listOf(Control(LinkAction.TogglePlay), SetupEnd), received.map { it.message })
        assertEquals(listOf("pixel", "pixel"), received.map { it.phoneId })
    }

    @Test
    fun a_code_works_once() = test {
        startServer()
        val invite = server.invite()!!
        assertNotNull(pair("one", invite))
        assertEquals(LinkRefusal.CodeExpired, refusal("two", pairingKey(invite.secret), pairing = true))
        assertNull(phones.find("two"))
    }

    @Test
    fun two_phones_at_once_with_one_code() = test {
        startServer()
        val invite = server.invite()!!
        val let = List(6) { async { pair("phone-$it", invite) } }.awaitAll().filterNotNull()
        assertEquals(1, let.size)
        assertEquals(1, phones.phones.first().size)
    }

    @Test
    fun a_code_expires() = test {
        startServer()
        val invite = server.invite()!!
        now += 5.minutes - 1.seconds
        val (opened, _) = open("slow", pairingKey(invite.secret), pairing = true)
        now += 1.seconds
        assertEquals(LinkRefusal.CodeExpired, refusal("late", pairingKey(invite.secret), pairing = true))
        // Also for a phone that was in time with its opening, but not with its code
        val channel = (opened as OpenResult.Open).channel
        channel.send(PairRequest(invite.code, "Slow"))
        assertEquals(emptyList<LinkMessage>(), channel.incoming.toList())
        assertEquals(emptyList<LinkedPhone>(), phones.phones.first())
    }

    @Test
    fun without_an_invite_nobody_can_pair() = test {
        assertNull(server.invite())
        startServer()
        assertEquals(LinkRefusal.CodeExpired, refusal("early", pairingKey("anything"), pairing = true))
        val invite = server.invite()!!
        server.stop()
        startServer()
        assertEquals(LinkRefusal.CodeExpired, refusal("old", pairingKey(invite.secret), pairing = true))
    }

    // The page then shows a new one
    @Test
    fun an_expired_code_is_dropped_when_somebody_tries_it() = test {
        startServer()
        val invite = server.invite()!!
        assertTrue(server.hasInvite.value)
        now += 5.minutes
        assertEquals(LinkRefusal.CodeExpired, refusal("late", pairingKey(invite.secret), pairing = true))
        assertFalse(server.hasInvite.value)
    }

    @Test
    fun a_new_code_replaces_the_old() = test {
        startServer()
        val old = server.invite()!!
        val new = server.invite()!!
        assertNotEquals(old.secret, new.secret)
        // The old secret can't open the new code's connection, so the TV has nothing to say to it
        assertNull(pair("old", old))
        assertNotNull(pair("new", new))
        assertEquals(listOf("new"), phones.phones.first().map { it.id })
    }

    @Test
    fun a_code_cannot_be_guessed() = test {
        startServer()
        val invite = server.invite()!!
        val wrong = if (invite.code == "000000") "000001" else "000000"
        repeat(9) { assertNull(pair("guesser", invite, code = wrong)) }
        assertNotNull(pair("good", invite))

        val other = server.invite()!!
        repeat(10) { assertNull(pair("guesser", other, code = if (other.code == "000000") "000001" else "000000")) }
        assertEquals(LinkRefusal.CodeExpired, refusal("good-2", pairingKey(other.secret), pairing = true))
    }

    @Test
    fun a_phones_name_is_cut_and_cleaned() = test {
        startServer()
        val invite = server.invite()!!
        enter("pixel", pairingKey(invite.secret), PairRequest(invite.code, "  Pixel\n\u0000 9" + "x".repeat(3_000)))!!
        val name = phones.find("pixel")!!.name
        assertTrue(name, name.startsWith("Pixel 9x"))
        assertEquals(40, name.length)
    }

    @Test
    fun a_phone_that_got_no_token_is_not_linked() = test {
        val inner = TestPreferences()
        var isStuck = false
        val saved = object : DataStore<Preferences> by inner {
            override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences {
                val new = inner.updateData(transform)
                // Saved, but the time is over before anybody hears of it
                if (isStuck) {
                    isStuck = false
                    awaitCancellation()
                }
                return new
            }
        }
        val list = LinkedPhones { saved }
        val impatient = LinkServer(list, "Living room", clock, patience = 2.seconds)
        impatient.start("127.0.0.1")
        try {
            isStuck = true
            assertNull(pair("pixel", impatient.invite()!!, impatient))
            list.phones.first { it.isEmpty() }

            // One that was linked before still is
            val before = LinkedPhone("pixel", "Pixel", "token", "secret", 1)
            list.add(before)
            isStuck = true
            assertNull(pair("pixel", impatient.invite()!!, impatient))
            list.phones.first { it == listOf(before) }
        } finally {
            impatient.stop()
        }
    }

    // endregion

    // region Strangers

    @Test
    fun strangers_get_nothing() = test {
        startServer()
        val good = pair("known")!!
        untilConnected("known")
        assertEquals(LinkRefusal.NotPaired, refusal("unknown", loginKey("a", "b"), pairing = false))

        val (opened, _) = open("known", loginKey(phones.find("known")!!.secret, "wrong"), pairing = false)
        val stranger = (opened as OpenResult.Open).channel
        stranger.send(Login("wrong"))
        stranger.send(Control(LinkAction.Stop))
        assertEquals(emptyList<LinkMessage>(), stranger.incoming.toList())

        // The right key, but another token in the message
        assertNull(enter("known", loginKey(phones.find("known")!!.secret, good.welcome.token!!), Login("wrong")))

        // The real one is still there, and only its message arrived
        good.channel.send(SetupEnd)
        while (received.isEmpty()) yield()
        assertEquals(setOf("known"), server.connected.value)
        assertEquals(listOf<LinkMessage>(SetupEnd), received.map { it.message })
    }

    @Test
    fun a_phone_counts_only_after_its_welcome() = test {
        startServer()
        val token = pair("pixel")!!.also { it.channel.close() }.welcome.token!!
        untilConnected()
        val (opened, _) = open("pixel", loginKey(phones.find("pixel")!!.secret, token), pairing = false)
        val channel = (opened as OpenResult.Open).channel
        server.send(PlayFailed("too early"))
        assertEquals(emptySet<String>(), server.connected.value)
        channel.send(Login(token))
        assertEquals(Welcome("Living room"), channel.incoming.first())
        untilConnected("pixel")
        server.send(PlayFailed("now"))
        assertEquals(PlayFailed("now"), channel.incoming.first())
    }

    @Test
    fun garbage_is_ignored() = test {
        startServer()
        rawSocket().apply { write("GET / HTTP/1.1\r\nHost: tv\r\n\r\n".toByteArray()) }.awaitEnd()
        rawSocket().apply { write("GET $LINK_PATH HTTP/1.1\r\nHost: tv\r\n\r\n".toByteArray()) }.awaitEnd()
        rawSocket().apply { write("POST $LINK_PATH HTTP/1.1\r\n\r\n".toByteArray()) }.awaitEnd()
        repeat(20) { seed ->
            rawSocket().apply { write(Random(seed).nextBytes(20_000)) }.awaitEnd()
        }
        // A header without an end, and headers without an end
        fun endless(part: String) = rawSocket().apply {
            runCatching { write("GET $LINK_PATH HTTP/1.1\r\n".toByteArray()); repeat(100_000) { write(part.toByteArray()) } }
        }.awaitEnd()
        endless("x".repeat(100))
        endless("A: ${"x".repeat(100)}\r\n")
        // Random bytes after the upgrade
        repeat(20) { seed ->
            rawSocket().apply { upgrade(); write(Random(seed).nextBytes(20_000)) }.awaitEnd()
        }
        // 10 MB in one frame
        val huge = transport()
        runCatching { huge.session.send(Frame.Binary(true, ByteArray(10_000_000))) }
        huge.receive()
        assertNull(huge.receive())

        assertNotNull(pair("good"))
        assertTrue(received.isEmpty())
    }

    @Test
    fun a_computer_that_wants_to_compare_a_number_is_hung_up_on() = test {
        startServer()
        server.invite()
        assertNull(openAsPhone(transport(), "computer", LinkMode.Match, null))
        assertNotNull(pair("good"))
    }

    @Test
    fun who_never_speaks_is_closed() = test {
        val impatient = LinkServer(phones, "Living room", clock, patience = 300.milliseconds)
        impatient.start("127.0.0.1")
        try {
            rawSocket(impatient).awaitEnd()
            rawSocket(impatient).apply { upgrade() }.awaitEnd()
            val invite = impatient.invite()!!
            val (opened, _) = open("silent", pairingKey(invite.secret), pairing = true, server = impatient)
            // The opening went well, the first message never comes
            (opened as? OpenResult.Open)?.let { assertEquals(emptyList<LinkMessage>(), it.channel.incoming.toList()) }
        } finally {
            impatient.stop()
        }
    }

    @Test
    fun strangers_cannot_use_up_the_connections() = test {
        startServer()
        val good = pair("good")!!
        untilConnected("good")
        val idle = List(30) { rawSocket() }
        // The oldest ones have to go, long before their time is over
        withTimeout(8.seconds) { idle.take(22).map { async(Dispatchers.IO) { it.awaitEnd() } }.awaitAll() }
        assertNotNull(pair("late"))
        untilConnected("good", "late")
        server.send(SetupEnd)
        assertEquals(SetupEnd, good.channel.incoming.first())
    }

    @Test
    fun whoever_holds_the_most_places_loses_one() {
        val places = listOf("phone" to 1, "flood" to 2, "tablet" to 3, "flood" to 4, "flood" to 5)
        assertEquals("flood" to 2, places.firstOfMost { it.first })
        // Nobody holds more than another: the oldest
        assertEquals("phone" to 1, places.take(3).firstOfMost { it.first })
    }

    @Test
    fun a_server_that_cannot_accept_anymore_stops() = test {
        startServer()
        val phone = pair("pixel")!!
        untilConnected("pixel")
        // What the system does when it takes the socket away
        fun Any.field(name: String): Any = javaClass.getDeclaredField(name).apply { isAccessible = true }.get(this)!!
        (server.field("run").field("socket") as ServerSocket).close()
        server.openPort.first { it == null }
        assertNull(server.port)
        assertEquals(emptyList<LinkMessage>(), phone.channel.incoming.toList())
        startServer()
        assertEquals(server.port, server.openPort.value)
        assertNotNull(login("pixel", phone.welcome.token!!))
    }

    // endregion

    // region Linked phones

    @Test
    fun removing_a_phone_disconnects_it() = test {
        startServer()
        val phone = pair("pixel")!!
        val other = pair("other")!!
        untilConnected("pixel", "other")
        val secret = phones.find("pixel")!!.secret
        phones.remove("pixel")
        assertEquals(emptyList<LinkMessage>(), phone.channel.incoming.toList())
        untilConnected("other")
        assertEquals(LinkRefusal.NotPaired, refusal("pixel", loginKey(secret, phone.welcome.token!!), pairing = false))
        server.send(SetupEnd)
        assertEquals(SetupEnd, other.channel.incoming.first())
    }

    @Test
    fun two_phones_get_the_state() = test {
        startServer()
        val one = pair("one")!!
        val two = pair("two")!!
        untilConnected("one", "two")
        server.send(PlayFailed("both"))
        server.send(PlayFailed("two"), phoneId = "two")
        server.send(PlayFailed("nobody"), phoneId = "three")
        server.send(PlayFailed("last"))
        assertEquals(PlayFailed("both"), one.channel.incoming.first())
        assertEquals(PlayFailed("last"), one.channel.incoming.first())
        assertEquals(listOf("both", "two", "last"), List(3) { (two.channel.incoming.first() as PlayFailed).message })
    }

    @Test
    fun a_phone_that_does_not_read_holds_up_nobody() = test {
        startServer()
        val good = pair("good")!!
        val token = pair("stuck")!!.also { it.channel.close() }.welcome.token!!
        untilConnected("good")
        val key = loginKey(phones.find("stuck")!!.secret, token)
        val stuck = StuckPhone(rawSocket().apply { receiveBufferSize = 4_096; upgrade() })
        val channel = (openAsPhone(stuck, "stuck", LinkMode.Login, key) as OpenResult.Open).channel
        channel.send(Login(token))
        untilConnected("good", "stuck")
        // From here on nobody reads from this connection
        val big = "x".repeat(100_000)
        var sent = 0
        while ("stuck" in server.connected.value) {
            server.send(PlayFailed("$sent$big"))
            // In step with the good phone, so its own messages never pile up
            assertEquals("$sent$big", (good.channel.incoming.first() as PlayFailed).message)
            sent++
        }
        assertEquals(setOf("good"), server.connected.value)
    }

    /** Speaks WebSocket over a plain socket, and reads only when asked. */
    private class StuckPhone(private val socket: Socket) : LinkTransport {
        override suspend fun send(frame: ByteArray) {
            check(frame.size < 65_536)
            val head = if (frame.size < 126) byteArrayOf(0x82.toByte(), (0x80 or frame.size).toByte())
            else byteArrayOf(0x82.toByte(), 0xFE.toByte(), (frame.size shr 8).toByte(), frame.size.toByte())
            // A mask of zeros changes nothing
            socket.getOutputStream().run { write(head + ByteArray(4) + frame); flush() }
        }

        override suspend fun receive(): ByteArray? {
            val input = java.io.DataInputStream(socket.getInputStream())
            check(input.readUnsignedByte() == 0x82)
            return ByteArray(input.readUnsignedByte()).also(input::readFully)
        }

        override suspend fun close() = socket.close()
    }

    @Test
    fun a_phone_that_is_gone_is_noticed() = test {
        val quick = LinkServer(phones, "Living room", clock, pingEvery = 200.milliseconds)
        quick.start("127.0.0.1")
        try {
            val alive = pair("alive", quick.invite()!!, quick)!!
            val invite = quick.invite()!!
            // It never answers a ping, like a phone that left the Wi-Fi
            val gone = (openAsPhone(StuckPhone(rawSocket(quick).apply { upgrade() }), "gone", LinkMode.Pair, pairingKey(invite.secret)) as OpenResult.Open).channel
            gone.send(PairRequest(invite.code, "Gone"))
            untilConnected("alive", "gone", server = quick)
            untilConnected("alive", server = quick)
            quick.send(SetupEnd)
            assertEquals(SetupEnd, alive.channel.incoming.first())
        } finally {
            quick.stop()
        }
    }

    @Test
    fun the_newer_connection_of_a_phone_wins() = test {
        startServer()
        val old = pair("pixel")!!
        untilConnected("pixel")
        val joined = async(start = CoroutineStart.UNDISPATCHED) { server.joined.first() }
        val new = login("pixel", old.welcome.token!!)!!
        assertEquals(emptyList<LinkMessage>(), old.channel.incoming.toList())
        assertEquals("pixel", joined.await())
        assertEquals(setOf("pixel"), server.connected.value)
        server.send(SetupEnd)
        assertEquals(SetupEnd, new.channel.incoming.first())
    }

    @Test
    fun stopping_ends_everything() = test {
        startServer()
        val port = server.port!!
        val phone = pair("pixel")!!
        untilConnected("pixel")
        server.stop()
        assertNull(server.port)
        assertEquals(emptySet<String>(), server.connected.value)
        assertEquals(emptyList<LinkMessage>(), phone.channel.incoming.toList())
        assertTrue(runCatching { Socket(InetAddress.getByName("127.0.0.1"), port).close() }.isFailure)

        startServer()
        assertNotNull(login("pixel", phone.welcome.token!!))
    }

    // endregion
}
