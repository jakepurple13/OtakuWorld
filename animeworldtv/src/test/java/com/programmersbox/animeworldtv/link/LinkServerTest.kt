package com.programmersbox.animeworldtv.link

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import com.programmersbox.anime.shared.link.BackupData
import com.programmersbox.anime.shared.link.BackupEnd
import com.programmersbox.anime.shared.link.BackupReply
import com.programmersbox.anime.shared.link.BackupStart
import com.programmersbox.anime.shared.link.BackupStatus
import com.programmersbox.anime.shared.link.Control
import com.programmersbox.anime.shared.link.LinkAction
import com.programmersbox.anime.shared.link.LINK_PATH
import com.programmersbox.anime.shared.link.LinkChannel
import com.programmersbox.anime.shared.link.LinkInvite
import com.programmersbox.anime.shared.link.LinkMessage
import com.programmersbox.anime.shared.link.LinkMode
import com.programmersbox.anime.shared.link.LinkPlayRequest
import com.programmersbox.anime.shared.link.LinkRefusal
import com.programmersbox.anime.shared.link.LinkTransport
import com.programmersbox.anime.shared.link.Login
import com.programmersbox.anime.shared.link.MatchConfirmed
import com.programmersbox.anime.shared.link.MatchRequest
import com.programmersbox.anime.shared.link.OpenResult
import com.programmersbox.anime.shared.link.PairRequest
import com.programmersbox.anime.shared.link.Play
import com.programmersbox.anime.shared.link.PlayFailed
import com.programmersbox.anime.shared.link.PlayerState
import com.programmersbox.anime.shared.link.SetupData
import com.programmersbox.anime.shared.link.SetupEnd
import com.programmersbox.anime.shared.link.SetupOffer
import com.programmersbox.anime.shared.link.SetupPassword
import com.programmersbox.anime.shared.link.SetupProgress
import com.programmersbox.anime.shared.link.SetupRefused
import com.programmersbox.anime.shared.link.SetupStart
import com.programmersbox.anime.shared.link.TypeText
import com.programmersbox.anime.shared.link.Typing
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
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.yield
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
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

private const val WEB_SOCKET_KEY = "Sec-WebSocket-Key: dGhlIHNhbXBsZSBub25jZQ=="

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

    internal class KtorTransport(val session: WebSocketSession) : LinkTransport {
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
    private fun rawSocket(server: LinkServer = this.server, host: String = "127.0.0.1") =
        Socket(InetAddress.getByName(host), server.port!!).also {
            it.soTimeout = 30_000
            sockets += it
        }

    private fun Socket.write(bytes: ByteArray) = getOutputStream().run {
        write(bytes)
        flush()
    }

    private fun Socket.upgrade() {
        write("GET $LINK_PATH HTTP/1.1\r\nHost: tv\r\nUpgrade: websocket\r\nConnection: Upgrade\r\n$WEB_SOCKET_KEY\r\nSec-WebSocket-Version: 13\r\n\r\n".toByteArray())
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
        assertFalse(known.isComputer)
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
        enter("pixel", pairingKey(invite.secret), PairRequest(invite.code, "\u202E  Pi\u2028x\u2029el\n\u0000 9" + "x".repeat(3_000)))!!
        val name = phones.find("pixel")!!.name
        assertTrue(name, name.startsWith("Pixel 9x"))
        assertEquals(40, name.length)
    }

    @Test
    fun a_phone_that_got_no_token_is_not_linked() = test {
        val saved = StuckStore()
        val list = LinkedPhones { saved }
        val impatient = LinkServer(list, "Living room", clock, patience = 2.seconds)
        impatient.start("127.0.0.1")
        try {
            saved.isStuck = true
            assertNull(pair("pixel", impatient.invite()!!, impatient))
            list.phones.first { it.isEmpty() }

            // One that was linked before still is
            val before = LinkedPhone("pixel", "Pixel", "token", "secret", 1)
            list.add(before)
            saved.isStuck = true
            assertNull(pair("pixel", impatient.invite()!!, impatient))
            list.phones.first { it == listOf(before) }
        } finally {
            impatient.stop()
        }
    }

    /** Saves once more when [isStuck], but the time is over before anybody hears of it. */
    private class StuckStore(private val inner: DataStore<Preferences> = TestPreferences()) : DataStore<Preferences> by inner {
        @Volatile
        var isStuck = false

        override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences {
            val new = inner.updateData(transform)
            if (isStuck) {
                isStuck = false
                awaitCancellation()
            }
            return new
        }
    }

    // endregion

    // region Computers

    private fun startForComputers(server: LinkServer = this.server, address: String = "127.0.0.1") {
        server.mayAsk = { true }
        server.start(address)
    }

    private suspend fun compare(id: String = "computer", server: LinkServer = this.server) =
        openAsPhone(transport(server), id, LinkMode.Match, null)

    private class Asking(val channel: LinkChannel, val secret: String, val question: LinkQuestion)

    /** Until the TV shows its question. */
    private suspend fun ask(id: String = "computer", name: String = "Mac", server: LinkServer = this.server): Asking {
        val opened = compare(id, server) as OpenResult.Open
        opened.channel.send(MatchRequest(name))
        val question = server.question.filterNotNull().first()
        assertEquals(opened.match!!.number, question.number)
        return Asking(opened.channel, opened.match!!.secret, question)
    }

    private suspend fun Asking.assertNotLinked(phones: LinkedPhones = this@LinkServerTest.phones, server: LinkServer = this@LinkServerTest.server) {
        assertEquals(emptyList<LinkMessage>(), channel.incoming.toList())
        assertNull(server.question.value)
        assertEquals(emptyList<LinkedPhone>(), phones.phones.first())
        assertEquals(emptySet<String>(), server.connected.value)
    }

    /** Hangs up right after the TV's last frame. Returns once the TV is done with it. */
    private suspend fun exchangeAndLeave(host: String = "127.0.0.1"): OpenResult? {
        val socket = rawSocket(host = host).apply { upgrade() }
        val result = openAsPhone(StuckPhone(socket), "stranger", LinkMode.Match, null)
        if (result is OpenResult.Open) socket.shutdownOutput()
        socket.awaitEnd()
        untilNoComputer()
        return result
    }

    /** The place for a computer is free. Ktor ends a connection that the other side has left before the TV gives the place back. */
    private suspend fun untilNoComputer(server: LinkServer = this.server) {
        while (server.field("run")!!.field("matching") != null) yield()
    }

    private fun Any.field(name: String): Any? = javaClass.getDeclaredField(name).apply { isAccessible = true }.get(this)

    private fun assertRefused(why: LinkRefusal, result: OpenResult?) = assertEquals(why, (result as? OpenResult.Refused)?.why)

    private fun assertStarted(result: OpenResult?) = assertTrue("$result", result is OpenResult.Open)

    private fun linksWhenBothConfirm(isComputerFirst: Boolean) = test {
        startForComputers()
        val asking = ask(name = "Mac")
        assertEquals("Mac", asking.question.name)
        assertFalse(asking.question.isConfirmed.value)
        val answers = listOf<suspend () -> Unit>(
            { asking.channel.send(MatchConfirmed); asking.question.isConfirmed.first { it } },
            { asking.question.answer(link = true) },
        ).let { if (isComputerFirst) it else it.reversed() }
        answers.first()()
        assertEquals(emptyList<LinkedPhone>(), phones.phones.first())
        assertEquals(emptySet<String>(), server.connected.value)
        answers.last()()

        val welcome = asking.channel.incoming.first() as Welcome
        assertEquals("Living room", welcome.tvName)
        untilConnected("computer")
        assertNull(server.question.value)
        assertEquals(emptySet<String>(), server.takeBackups.value)
        assertEquals(server.tvId, welcome.tvId)
        val token = welcome.token!!
        assertEquals(LinkedPhone("computer", "Mac", token, asking.secret, now.toEpochMilliseconds(), isComputer = true), phones.find("computer"))
        asking.channel.send(Control(LinkAction.Stop))
        while (received.isEmpty()) yield()
        assertEquals("computer", received.single().phoneId)
        asking.channel.close()
        untilConnected()

        assertNull(enter("computer", loginKey(asking.secret, token), Login(token))!!.welcome.token)
        untilConnected("computer")
    }

    @Test
    fun links_when_both_confirm_the_computer_first() = linksWhenBothConfirm(isComputerFirst = true)

    @Test
    fun links_when_both_confirm_the_tv_first() = linksWhenBothConfirm(isComputerFirst = false)

    /** Both say yes. */
    private suspend fun Asking.link(): Welcome {
        channel.send(MatchConfirmed)
        question.answer(link = true)
        return channel.incoming.first() as Welcome
    }

    private val play = Play(LinkPlayRequest("Hoshi", "1", null, "https://hoshi.example/1.mp4", null, emptyMap(), emptyList(), null, 0))

    /** A whole setup, a backup's answer, and what only the TV says. */
    private val notForComputers = listOf(
        SetupStart(SetupOffer(setOf("favorites.json"), 3, emptyList(), emptyList(), emptyList(), null, id = 1)),
        SetupData(ByteArray(3)),
        SetupEnd,
        SetupPassword("password", id = 1),
        BackupReply(1, BackupStatus.Saved),
        BackupStart(1, "backup.zip", 3),
        PlayerState(null),
        Welcome("Bedroom"),
    )

    /** Sends everything, and returns what the TV took. The connection has to survive it. */
    private suspend fun taken(channel: LinkChannel): List<LinkMessage> {
        received.clear()
        val last = Control(LinkAction.SeekTo, positionMs = Random.nextLong())
        (notForComputers + play + Control(LinkAction.TogglePlay) + TypeText(1, "ho", done = false) + last).forEach { assertTrue(channel.send(it)) }
        while (received.lastOrNull()?.message != last) yield()
        return received.map { it.message }.dropLast(1)
    }

    private val forComputers = listOf(play, Control(LinkAction.TogglePlay), TypeText(1, "ho", done = false))

    @Test
    fun a_computer_only_plays_controls_and_types() = test {
        startForComputers()
        val asking = ask()
        val token = asking.link().token!!
        untilConnected("computer")
        assertEquals(forComputers, taken(asking.channel))
        asking.channel.close()
        untilConnected()

        // Whatever its login says
        val again = enter("computer", loginKey(asking.secret, token), Login(token, takesBackups = true))!!
        untilConnected("computer")
        assertEquals(forComputers, taken(again.channel))
        assertEquals(emptySet<String>(), server.takeBackups.value)
    }

    // The user has shown the code to it
    @Test
    fun a_computer_that_scans_a_code_is_a_phone_from_then_on() = test {
        startForComputers()
        ask().link()
        val invite = server.invite()!!
        val phone = enter("computer", pairingKey(invite.secret), PairRequest(invite.code, "Mac", takesBackups = true))!!
        server.takeBackups.first { it == setOf("computer") }
        assertFalse(phones.phones.first().single().isComputer)
        assertEquals(notForComputers + forComputers, taken(phone.channel))
    }

    @Test
    fun a_phone_that_compares_a_number_is_a_computer_from_then_on() = test {
        startForComputers()
        val invite = server.invite()!!
        val before = enter("pixel", pairingKey(invite.secret), PairRequest(invite.code, "Pixel", takesBackups = true))!!
        server.takeBackups.first { it == setOf("pixel") }
        val asking = ask("pixel")
        asking.link()
        server.takeBackups.first { it.isEmpty() }
        assertTrue(phones.phones.first().single().isComputer)
        assertEquals(forComputers, taken(asking.channel))
        // Nor does it get what is still on its way to the phone
        val forPhones = listOf(SetupProgress(emptyList()), SetupRefused(LinkRefusal.Busy), BackupStart(1, "backup.zip", 3), BackupData(ByteArray(3)), BackupEnd(1))
        val forAll = listOf(PlayerState(null), PlayFailed("no"), Typing(null))
        (forPhones + forAll).forEach { server.send(it, "pixel") }
        assertEquals(forAll, asking.channel.incoming.take(forAll.size).toList())
        // Its older connection has ended, and its key opens nothing anymore
        assertEquals(emptyList<LinkMessage>(), before.channel.incoming.toList())
        val token = before.welcome.token!!
        assertNull(enter("pixel", loginKey(invite.secret, token), Login(token)))
    }

    @Test
    fun not_without_the_computers_confirmation() = test {
        val impatient = LinkServer(phones, "Living room", clock, answerTime = 2.seconds)
        startForComputers(impatient)
        try {
            val asking = ask(server = impatient)
            asking.question.answer(link = true)
            asking.assertNotLinked(server = impatient)
        } finally {
            impatient.stop()
        }
    }

    // Nor does it get in later, by an answer that comes too late
    @Test
    fun not_without_the_tvs_answer() = test {
        val impatient = LinkServer(phones, "Living room", clock, answerTime = 2.seconds)
        startForComputers(impatient)
        try {
            val asking = ask(server = impatient)
            asking.channel.send(MatchConfirmed)
            asking.question.isConfirmed.first { it }
            asking.assertNotLinked(server = impatient)
            asking.question.answer(link = true)
            asking.assertNotLinked(server = impatient)

            // As after "Don't link"
            assertRefused(LinkRefusal.Busy, compare(server = impatient))
            now += 1.minutes
            assertStarted(compare(server = impatient))
        } finally {
            impatient.stop()
        }
    }

    @Test
    fun declining_closes_and_saves_nothing() = test {
        startForComputers()
        val asking = ask()
        asking.channel.send(MatchConfirmed)
        asking.question.isConfirmed.first { it }
        asking.question.answer(link = false)
        // Only the first answer counts
        asking.question.answer(link = true)
        asking.assertNotLinked()
    }

    @Test
    fun a_yes_can_be_taken_back_until_the_computer_confirms() = test {
        startForComputers()
        val asking = ask()
        asking.question.answer(link = true)
        asking.question.answer(link = false)
        // Not again
        asking.question.answer(link = true)
        asking.assertNotLinked()
        // As after "Don't link"
        assertRefused(LinkRefusal.Busy, compare())
        now += 1.minutes

        // Its confirmation is already under way. The TV may have closed the connection by then.
        val late = ask()
        late.question.answer(link = true)
        late.question.answer(link = false)
        runCatching { late.channel.send(MatchConfirmed) }
        late.assertNotLinked()
        now += 1.minutes

        // Both count as failed ones
        assertStarted(exchangeAndLeave())
        assertRefused(LinkRefusal.Busy, exchangeAndLeave())
    }

    @Test
    fun a_question_has_one_outcome() = test {
        fun outcome(vararg steps: LinkQuestion.() -> Unit) = LinkQuestion("Mac", "482 913").let { question ->
            steps.forEach { question.it() }
            if (question.decision.isCompleted) question.decision.getCompleted() else null
        }
        val yes: LinkQuestion.() -> Unit = { answer(link = true) }
        val no: LinkQuestion.() -> Unit = { answer(link = false) }
        val confirm: LinkQuestion.() -> Unit = { confirm() }
        assertEquals(listOf(null, null), listOf(outcome(yes), outcome(confirm)))
        assertFalse(LinkQuestion("Mac", "482 913").apply { yes(); no(); yes() }.isAccepted)
        assertEquals(listOf(true, true), listOf(outcome(yes, confirm, no), outcome(confirm, yes, no)))
        assertEquals(listOf(false, false, false), listOf(outcome(yes, no, confirm), outcome(no, yes, confirm), outcome(confirm, no, yes)))
    }

    @Test
    fun the_question_goes_when_the_computer_hangs_up() = test {
        startForComputers()
        val asking = ask()
        asking.channel.send(MatchConfirmed)
        asking.question.isConfirmed.first { it }
        asking.channel.close()
        server.question.first { it == null }
        asking.question.answer(link = true)
        assertEquals(emptyList<LinkedPhone>(), phones.phones.first())
    }

    @Test
    fun a_computer_that_says_anything_else_has_to_go() = test {
        startForComputers()
        val early = ask()
        early.question.answer(link = true)
        early.channel.send(Control(LinkAction.Stop))
        early.assertNotLinked()

        val twice = ask()
        repeat(2) { twice.channel.send(MatchConfirmed) }
        twice.assertNotLinked()
        assertTrue(received.isEmpty())
    }

    // It would keep the only place for a computer
    @Test
    fun a_computer_that_never_asks_has_to_go() = test {
        val impatient = LinkServer(phones, "Living room", clock, patience = 2.seconds)
        startForComputers(impatient)
        try {
            val silent = compare(server = impatient) as OpenResult.Open
            assertRefused(LinkRefusal.Busy, compare("second", impatient))
            assertEquals(emptyList<LinkMessage>(), silent.channel.incoming.toList())
            assertStarted(compare("second", impatient))
        } finally {
            impatient.stop()
        }
    }

    // The question takes longer than a connection may be silent
    @Test
    fun a_computer_that_waits_quietly_stays_and_one_that_is_gone_is_noticed() = test {
        val quick = LinkServer(phones, "Living room", clock, pingEvery = 200.milliseconds)
        startForComputers(quick)
        try {
            val asking = ask(server = quick)
            assertNull(withTimeoutOrNull(2.seconds) { quick.question.first { it == null } ?: "gone" })
            asking.channel.close()
            quick.question.first { it == null }
            untilNoComputer(quick)

            // It never answers a ping
            val gone = openAsPhone(StuckPhone(rawSocket(quick).apply { upgrade() }), "gone", LinkMode.Match, null) as OpenResult.Open
            val question = async(start = CoroutineStart.UNDISPATCHED) { quick.question.filterNotNull().first() }
            gone.channel.send(MatchRequest("Gone"))
            question.await()
            quick.question.first { it == null }
        } finally {
            quick.stop()
        }
    }

    @Test
    fun a_computer_that_got_no_token_is_not_linked() = test {
        val saved = StuckStore()
        val list = LinkedPhones { saved }
        val impatient = LinkServer(list, "Living room", clock, patience = 2.seconds)
        startForComputers(impatient)
        try {
            val asking = ask(server = impatient)
            saved.isStuck = true
            asking.question.answer(link = true)
            asking.channel.send(MatchConfirmed)
            asking.assertNotLinked(list, impatient)
        } finally {
            impatient.stop()
        }
    }

    @Test
    fun a_second_computer_is_busy() = test {
        startForComputers()
        val asking = ask()
        repeat(5) { assertRefused(LinkRefusal.Busy, compare("second")) }
        assertEquals(asking.question, server.question.value)

        // Also while the first one hasn't got to its question
        asking.channel.close()
        server.stop()
        startForComputers()
        assertStarted(compare())
        assertRefused(LinkRefusal.Busy, compare("second"))
        assertNull(server.question.value)
    }

    /** Some containers don't have it. */
    private fun needsIpv6() = assumeTrue(
        "no IPv6 on loopback",
        runCatching { java.net.ServerSocket(0, 1, InetAddress.getByName("::1")).close() }.isSuccess,
    )

    // On all addresses, so that this computer has two: IPv4 and IPv6
    @Test
    fun the_same_address_waits_a_minute() = test {
        needsIpv6()
        startForComputers(address = "::")
        val asking = ask()
        asking.question.answer(link = false)
        asking.assertNotLinked()
        now += 1.minutes - 1.seconds
        assertRefused(LinkRefusal.Busy, compare("another-id"))
        assertStarted(exchangeAndLeave(host = "::1"))
        now += 1.seconds
        assertStarted(compare("another-id"))
    }

    @Test
    fun after_three_nobody_may_ask() = test {
        needsIpv6()
        startForComputers(address = "::")
        repeat(3) {
            val asking = ask()
            asking.question.answer(link = false)
            asking.assertNotLinked()
            now += 1.minutes
        }
        now += 1.minutes
        assertRefused(LinkRefusal.Busy, exchangeAndLeave())
        assertRefused(LinkRefusal.Busy, exchangeAndLeave(host = "::1"))
        // A QR code still does
        assertNotNull(pair("pixel"))
        assertRefused(LinkRefusal.Busy, exchangeAndLeave())
    }

    // Somebody in the middle could otherwise repeat them until the TV has the number that the computer shows
    @Test
    fun exchanges_that_end_before_the_question_count() = test {
        needsIpv6()
        startForComputers(address = "::")
        val questions = CopyOnWriteArrayList<LinkQuestion>()
        scope.launch(start = CoroutineStart.UNDISPATCHED) { server.question.filterNotNull().collect { questions += it } }
        repeat(3) { assertStarted(exchangeAndLeave()) }
        repeat(3) { assertRefused(LinkRefusal.Busy, exchangeAndLeave()) }
        assertRefused(LinkRefusal.Busy, exchangeAndLeave(host = "::1"))
        assertTrue(questions.isEmpty())
    }

    // Before its own keys the TV hasn't shown anything, but it has started
    @Test
    fun exchanges_that_end_early_count() = test {
        startForComputers()
        repeat(3) {
            val socket = rawSocket().apply { upgrade() }
            val leaving = object : LinkTransport by StuckPhone(socket) {
                var frames = 0
                override suspend fun send(frame: ByteArray) {
                    // Its hello is the first, its public key the second
                    if (++frames == 2) socket.shutdownOutput() else StuckPhone(socket).send(frame)
                }

                // Leaves the end to the TV
                override suspend fun close() = Unit
            }
            assertNull(openAsPhone(leaving, "stranger", LinkMode.Match, null))
            socket.awaitEnd()
            untilNoComputer()
        }
        assertRefused(LinkRefusal.Busy, exchangeAndLeave())
    }

    @Test
    fun exchanges_at_the_same_time_cannot_pass_the_limit() = test {
        startForComputers()
        var started = 0
        suspend fun burst() {
            started += List(6) { async(Dispatchers.IO) { exchangeAndLeave() } }.awaitAll().count { it is OpenResult.Open }
        }
        while (started < 3) burst()
        repeat(3) { burst() }
        assertEquals(3, started)
    }

    @Test
    fun a_link_sets_the_count_back() = test {
        startForComputers()
        repeat(2) { assertStarted(exchangeAndLeave()) }
        val asking = ask()
        asking.channel.send(MatchConfirmed)
        asking.question.answer(link = true)
        assertTrue(asking.channel.incoming.first() is Welcome)
        untilConnected("computer")
        repeat(3) { assertStarted(exchangeAndLeave()) }
        assertRefused(LinkRefusal.Busy, exchangeAndLeave())
    }

    // Such as after a network change, which somebody else can cause
    @Test
    fun a_restart_keeps_them() = test {
        startForComputers()
        repeat(2) { assertStarted(exchangeAndLeave()) }
        // Still under way when the server stops
        assertStarted(compare())
        server.stop()
        startForComputers()
        assertRefused(LinkRefusal.Busy, compare())

        // Also the address that has to wait
        server.forgetFailures()
        ask().run { question.answer(link = false); assertNotLinked() }
        server.stop()
        startForComputers()
        assertRefused(LinkRefusal.Busy, compare())
        now += 1.minutes
        val asking = ask()
        server.stop()
        assertNull(server.question.value)
        asking.question.answer(link = true)
        asking.assertNotLinked()
    }

    @Test
    fun opening_the_app_forgets_them() = test {
        startForComputers()
        ask().run { question.answer(link = false); assertNotLinked() }
        assertRefused(LinkRefusal.Busy, compare())
        server.forgetFailures()
        repeat(3) { assertStarted(exchangeAndLeave()) }
        assertRefused(LinkRefusal.Busy, exchangeAndLeave())

        // One that is under way still counts
        server.forgetFailures()
        val asking = ask()
        server.forgetFailures()
        asking.question.answer(link = false)
        asking.assertNotLinked()
        now += 1.minutes
        repeat(2) { assertStarted(exchangeAndLeave()) }
        assertRefused(LinkRefusal.Busy, exchangeAndLeave())
    }

    @Test
    fun in_use_while_it_may_not_ask() = test {
        startServer()
        // Nothing has said yet that it can show the question
        assertRefused(LinkRefusal.InUse, compare())
        server.mayAsk = { false }
        repeat(5) { assertRefused(LinkRefusal.InUse, compare()) }
        server.mayAsk = { true }

        // A video has started since the exchange
        val opened = compare() as OpenResult.Open
        server.mayAsk = { false }
        opened.channel.send(MatchRequest("Mac"))
        assertEquals(emptyList<LinkMessage>(), opened.channel.incoming.toList())
        assertNull(server.question.value)
    }

    @Test
    fun a_computers_name_is_cut_and_cleaned() = test {
        startForComputers()
        val asking = ask(name = "  \u202EM\u2028a\u2029c\n\u0000 9" + "x".repeat(3_000))
        assertTrue(asking.question.name, asking.question.name.startsWith("Mac 9x"))
        assertEquals(40, asking.question.name.length)
        asking.question.toString().let { assertFalse(it, "Mac" in it || asking.question.number in it) }
        asking.channel.close()
        server.question.first { it == null }

        server.stop()
        startForComputers()
        assertEquals("Computer", ask(name = " \n\u202E").question.name)
    }

    @Test
    fun qr_codes_still_work_while_a_computer_asks() = test {
        startForComputers()
        val asking = ask()
        assertNotNull(pair("pixel"))
        untilConnected("pixel")
        assertEquals(asking.question, server.question.value)
    }

    @Test
    fun strangers_cannot_drive_out_the_computer_that_asks() = test {
        startForComputers()
        val asking = ask()
        val idle = List(30) { rawSocket() }
        // One place less than without the computer
        withTimeout(8.seconds) { idle.take(23).map { async(Dispatchers.IO) { it.awaitEnd() } }.awaitAll() }
        assertEquals(asking.question, server.question.value)
        asking.channel.send(MatchConfirmed)
        asking.question.answer(link = true)
        assertTrue(asking.channel.incoming.first() is Welcome)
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

    // Only a web page sends one, whatever it is
    @Test
    fun a_web_page_is_refused_before_the_upgrade() = test {
        startServer()
        listOf("Origin: https://hoshi.example", "origin: null", "ORIGIN:").forEach { origin ->
            for (headers in listOf(listOf(origin, WEB_SOCKET_KEY), listOf(WEB_SOCKET_KEY, origin))) {
                val socket = rawSocket()
                socket.write("GET $LINK_PATH HTTP/1.1\r\nHost: tv\r\n${headers.joinToString("\r\n")}\r\n\r\n".toByteArray())
                val answer = try {
                    socket.getInputStream().read()
                } catch (_: java.net.SocketException) {
                    -1
                }
                assertEquals(origin, -1, answer)
            }
        }
        rawSocket().upgrade()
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
        (server.field("run")!!.field("socket") as ServerSocket).close()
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

    // A phone logs in right after it was linked. The TV can be done with that login before it is done with the link
    @Test
    fun an_older_connection_that_is_let_in_late_does_not_end_the_newer_one() = test {
        // It waits for the older one as long as the test does
        val patient = LinkServer(phones, "Living room", clock, patience = 1.minutes)
        patient.start("127.0.0.1")
        try {
            val token = pair("pixel", patient.invite()!!, patient)!!.also { it.channel.close() }.welcome.token!!
            untilConnected(server = patient)
            val key = loginKey(phones.find("pixel")!!.secret, token)
            val older = (open("pixel", key, pairing = false, patient).first as OpenResult.Open).channel
            val newer = enter("pixel", key, Login(token), patient)!!
            untilConnected("pixel", server = patient)
            older.send(Login(token))
            assertEquals(listOf(Welcome("Living room")), older.incoming.toList())
            assertEquals(setOf("pixel"), patient.connected.value)
            patient.send(SetupEnd)
            assertEquals(SetupEnd, newer.channel.incoming.first())
        } finally {
            patient.stop()
        }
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
        // The system can take a moment to close it
        while (runCatching { Socket(InetAddress.getByName("127.0.0.1"), port).close() }.isSuccess) yield()

        startServer()
        assertNotNull(login("pixel", phone.welcome.token!!))
    }

    // endregion
}
