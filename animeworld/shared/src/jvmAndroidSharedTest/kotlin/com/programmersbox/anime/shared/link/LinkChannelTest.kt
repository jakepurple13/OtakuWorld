package com.programmersbox.anime.shared.link

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LinkChannelTest {

    /** One end of a connection in memory. [change] rewrites, drops or repeats what this end sends. */
    internal class MemoryTransport(private val out: Channel<ByteArray>, private val into: Channel<ByteArray>) : LinkTransport {
        val sent = CopyOnWriteArrayList<ByteArray>()
        var change: (index: Int, frame: ByteArray) -> List<ByteArray> = { _, frame -> listOf(frame) }

        override suspend fun send(frame: ByteArray) {
            val index = sent.size
            sent += frame
            change(index, frame).forEach { out.send(it) }
        }

        override suspend fun receive(): ByteArray? = into.receiveCatching().getOrNull()

        override suspend fun close() {
            out.close()
            into.close()
        }
    }

    internal class Connection {
        private val toTv = Channel<ByteArray>(Channel.UNLIMITED)
        private val toPhone = Channel<ByteArray>(Channel.UNLIMITED)
        val phone = MemoryTransport(out = toTv, into = toPhone)
        val tv = MemoryTransport(out = toPhone, into = toTv)
    }

    private val secret = "qr-secret"
    private val token = "very-secret-token"
    private val accept: suspend (String, LinkMode) -> TvAnswer = { _, mode ->
        TvAnswer.Accept(if (mode == LinkMode.Pair) pairingKey(secret) else loginKey(secret, token))
    }

    private suspend fun open(
        pair: Connection,
        pairing: Boolean = false,
        phoneId: String = "phone-1",
        phoneKey: ByteArray = if (pairing) pairingKey(secret) else loginKey(secret, token),
        answer: suspend (String, LinkMode) -> TvAnswer = accept,
    ): Pair<OpenResult?, OpenResult?> = coroutineScope {
        val tv = async { openAsTv(pair.tv, answer) }
        val phone = async { openAsPhone(pair.phone, phoneId, if (pairing) LinkMode.Pair else LinkMode.Login, phoneKey) }
        phone.await() to tv.await()
    }

    /** The phone's and the TV's channel. */
    private suspend fun channels(pair: Connection, pairing: Boolean = false): Pair<LinkChannel, LinkChannel> {
        val (phone, tv) = open(pair, pairing)
        return assertIs<OpenResult.Open>(phone).channel to assertIs<OpenResult.Open>(tv).channel
    }

    private fun flip(frame: ByteArray, at: Int) = frame.copyOf().also { it[at] = (it[at].toInt() xor 1).toByte() }

    // region Talking

    @Test
    fun both_sides_understand_each_other() = runTest {
        val pair = Connection()
        val asked = CompletableDeferred<Pair<String, LinkMode>>()
        val (phoneSide, tvSide) = open(pair, pairing = true) { id, mode ->
            asked.complete(id to mode)
            accept(id, mode)
        }
        val phone = assertIs<OpenResult.Open>(phoneSide).channel
        val tv = assertIs<OpenResult.Open>(tvSide)
        assertEquals("phone-1" to LinkMode.Pair, asked.await())
        assertEquals("phone-1", tv.phoneId)

        assertTrue(phone.send(PairRequest("482913", "Pixel")))
        assertEquals(PairRequest("482913", "Pixel"), tv.channel.incoming.first())
        assertTrue(tv.channel.send(Welcome("Living room", token)))
        assertTrue(tv.channel.send(PlayerState(null)))
        assertEquals(Welcome("Living room", token), phone.incoming.first())
        assertEquals(PlayerState(null), phone.incoming.first())

        // Reading goes on where the last collector stopped.
        phone.send(Control(LinkAction.Stop))
        phone.send(SetupEnd)
        phone.close()
        assertEquals(listOf(Control(LinkAction.Stop), SetupEnd), tv.channel.incoming.toList())
        assertFalse(tv.channel.send(SetupEnd))
        assertFalse(phone.send(SetupEnd))
    }

    @Test
    fun a_newer_kind_of_message_is_skipped() = runTest {
        val pair = Connection()
        val (phone, tv) = channels(pair)
        phone.send(Login(token))
        phone.sendBytes("""{"type":"Teleport"}""".encodeToByteArray())
        phone.send(SetupEnd)
        phone.close()
        assertEquals(listOf(Login(token), SetupEnd), tv.incoming.toList())
    }

    @Test
    fun a_message_that_is_too_big_is_not_sent() = runTest {
        val pair = Connection()
        val (phone, tv) = channels(pair)
        phone.send(Login(token))
        assertFailsWith<IllegalArgumentException> { phone.send(TypeText(1, "x".repeat(LINK_MAX_FRAME), done = true)) }
        phone.send(SetupEnd)
        phone.close()
        assertEquals(listOf(Login(token), SetupEnd), tv.incoming.toList())
    }

    @Test
    fun many_callers_send_at_once() = runTest {
        val pair = Connection()
        val (phone, tv) = channels(pair)
        phone.send(Login(token))
        withContext(Dispatchers.Default) {
            List(20) { caller ->
                launch { repeat(50) { assertTrue(phone.send(TypeText(caller, "$it", done = false))) } }
            }.joinAll()
        }
        phone.close()
        val texts = tv.incoming.toList().filterIsInstance<TypeText>()
        assertEquals(1000, texts.size)
        texts.groupBy { it.fieldId }.values.forEach { assertEquals(List(50, Int::toString), it.map(TypeText::text)) }
    }

    @Test
    fun a_cancelled_sender_leaves_the_link_whole() = runTest {
        val pair = Connection()
        val sending = CompletableDeferred<Unit>()
        val go = CompletableDeferred<Unit>()
        val slowTransport = object : LinkTransport by pair.phone {
            var slow = false
            override suspend fun send(frame: ByteArray) {
                if (slow) {
                    sending.complete(Unit)
                    go.await()
                }
                pair.phone.send(frame)
            }
        }
        val tvSide = async { openAsTv(pair.tv, accept) }
        val phone = assertIs<OpenResult.Open>(openAsPhone(slowTransport, "phone-1", LinkMode.Login, loginKey(secret, token))).channel
        val tv = assertIs<OpenResult.Open>(tvSide.await()).channel
        phone.send(Login(token))

        // The first sender is cancelled inside the transport, the second while it waits its turn.
        slowTransport.slow = true
        val first = launch(start = CoroutineStart.UNDISPATCHED) { phone.send(TypeText(1, "first", done = false)) }
        sending.await()
        val second = launch(start = CoroutineStart.UNDISPATCHED) { phone.send(TypeText(1, "second", done = false)) }
        second.cancelAndJoin()
        first.cancel()
        go.complete(Unit)
        first.join()
        assertTrue(phone.send(SetupEnd))
        phone.close()
        assertEquals(listOf(Login(token), TypeText(1, "first", done = false), SetupEnd), tv.incoming.toList())
    }

    @Test
    fun closing_frees_a_stuck_send_and_the_one_behind_it() = runTest {
        val pair = Connection()
        val sending = CompletableDeferred<Unit>()
        val closed = CompletableDeferred<Unit>()
        val stuckTransport = object : LinkTransport by pair.phone {
            var stuck = false
            override suspend fun send(frame: ByteArray) {
                if (!stuck) return pair.phone.send(frame)
                sending.complete(Unit)
                closed.await()
                throw IOException("closed")
            }

            override suspend fun close() {
                closed.complete(Unit)
                pair.phone.close()
            }
        }
        val tvSide = async { openAsTv(pair.tv, accept) }
        val phone = assertIs<OpenResult.Open>(openAsPhone(stuckTransport, "phone-1", LinkMode.Login, loginKey(secret, token))).channel
        tvSide.await()
        stuckTransport.stuck = true
        val first = async(start = CoroutineStart.UNDISPATCHED) { phone.send(Login(token)) }
        sending.await()
        val second = async(start = CoroutineStart.UNDISPATCHED) { phone.send(SetupEnd) }
        phone.close()
        assertFalse(first.await())
        assertFalse(second.await())
    }

    @Test
    fun a_slow_collector_gets_everything_in_order() = runTest {
        val pair = Connection()
        val (phone, tv) = channels(pair)
        phone.send(Login(token))
        repeat(200) { phone.send(TypeText(1, "$it", done = false)) }
        phone.close()
        val texts = mutableListOf<String>()
        tv.incoming.collect {
            yield()
            if (it is TypeText) texts += it.text!!
        }
        assertEquals(List(200, Int::toString), texts)
    }

    @Test
    fun a_broken_transport_ends_it_quietly() = runTest {
        val pair = Connection()
        val broken = object : LinkTransport by pair.phone {
            var gone = false
            override suspend fun send(frame: ByteArray) = if (gone) throw IOException("gone") else pair.phone.send(frame)
            override suspend fun receive() = if (gone) throw IOException("gone") else pair.phone.receive()
            override suspend fun close(): Unit = throw IOException("gone")
        }
        val tv = async { openAsTv(pair.tv, accept) }
        val phone = assertIs<OpenResult.Open>(openAsPhone(broken, "phone-1", LinkMode.Login, loginKey(secret, token))).channel
        tv.await()
        broken.gone = true
        assertFalse(phone.send(Login(token)))
        assertEquals(emptyList(), phone.incoming.toList())
    }

    // endregion

    // region Someone else on the Wi-Fi

    @Test
    fun recorded_traffic_is_useless() = runTest {
        val recorded = Connection()
        val (phone, _) = channels(recorded)
        phone.send(Login(token))
        phone.send(Control(LinkAction.Stop))
        assertEquals(3, recorded.phone.sent.size)

        val replay = Connection()
        val tv = async { openAsTv(replay.tv, accept) }
        recorded.phone.sent.forEach { replay.phone.send(it) }
        assertEquals(emptyList(), assertIs<OpenResult.Open>(tv.await()).channel.incoming.toList())
        // The hello and "go on", nothing else.
        assertEquals(2, replay.tv.sent.size)

        // The same for a phone that meets a recorded TV.
        val recordedTv = Connection()
        val (goodPhone, goodTv) = channels(recordedTv)
        goodPhone.send(Login(token))
        goodTv.incoming.first()
        goodTv.send(Welcome("Living room"))
        val fake = Connection()
        recordedTv.tv.sent.forEach { fake.tv.send(it) }
        val fooled = assertIs<OpenResult.Open>(openAsPhone(fake.phone, "phone-1", LinkMode.Login, loginKey(secret, token)))
        assertEquals(emptyList(), fooled.channel.incoming.toList())
    }

    @Test
    fun a_changed_byte_ends_it() = runTest {
        // Frame 0 is the phone's hello, 1 the login, 2 the one that is changed.
        val size = Connection().let { pair ->
            val (phone, _) = channels(pair)
            phone.send(Login(token))
            phone.send(SetupEnd)
            pair.phone.sent.last().size
        }
        repeat(size) { at ->
            val pair = Connection()
            val (phone, tv) = channels(pair)
            pair.phone.change = { index, frame -> listOf(if (index == 2) flip(frame, at) else frame) }
            phone.send(Login(token))
            phone.send(SetupEnd)
            phone.send(Control(LinkAction.Stop))
            assertEquals(listOf<LinkMessage>(Login(token)), tv.incoming.toList())
            assertFalse(tv.send(SetupEnd))
            assertEquals(emptyList(), tv.incoming.toList())
            assertNull(pair.phone.receive())
        }
    }

    @Test
    fun a_repeated_message_ends_it() = runTest {
        val pair = Connection()
        val (phone, tv) = channels(pair)
        pair.phone.change = { index, frame -> if (index == 2) listOf(frame, frame) else listOf(frame) }
        phone.send(Login(token))
        phone.send(Control(LinkAction.TogglePlay))
        phone.send(SetupEnd)
        assertEquals(listOf(Login(token), Control(LinkAction.TogglePlay)), tv.incoming.toList())
    }

    @Test
    fun a_late_message_ends_it() = runTest {
        val pair = Connection()
        val (phone, tv) = channels(pair)
        var held: ByteArray? = null
        pair.phone.change = { index, frame ->
            when (index) {
                2 -> emptyList<ByteArray>().also { held = frame }
                3 -> listOf(frame, held!!)
                else -> listOf(frame)
            }
        }
        phone.send(Login(token))
        phone.send(Control(LinkAction.TogglePlay))
        phone.send(SetupEnd)
        assertEquals(listOf<LinkMessage>(Login(token)), tv.incoming.toList())
    }

    @Test
    fun a_message_sent_back_to_its_sender_ends_it() = runTest {
        val pair = Connection()
        val (phone, _) = channels(pair)
        phone.send(Login(token))
        pair.tv.send(pair.phone.sent.last())
        assertEquals(emptyList(), phone.incoming.toList())
    }

    @Test
    fun nothing_readable_is_sent() = runTest {
        val pair = Connection()
        val (phone, tv) = channels(pair)
        val sync = LinkSync("https://project.supabase.co", "anon", 1, 1, 1, 1, "me@example.com", "the-password")
        phone.send(Login(token))
        phone.send(SetupStart(SetupOffer(emptySet(), 0, emptyList(), emptyList(), emptyList(), sync)))
        phone.send(TypeText(1, "the-title", done = true))
        tv.incoming.first()
        tv.send(PlayerState(LinkPlayerState(showTitle = "the-title")))
        val raw = (pair.phone.sent + pair.tv.sent).joinToString("\n") { it.toString(Charsets.ISO_8859_1) }
        listOf(token, secret, "the-password", "the-title", "type").forEach { assertFalse(it in raw, it) }
        // Equal messages don't look equal.
        phone.send(SetupEnd)
        phone.send(SetupEnd)
        val (one, two) = pair.phone.sent.takeLast(2)
        assertFalse(one.contentEquals(two))
    }

    @Test
    fun a_wrong_key_learns_only_that_it_ended() = runTest {
        val pair = Connection()
        val (phoneSide, tvSide) = open(pair, phoneKey = loginKey(secret, "wrong"))
        val phone = assertIs<OpenResult.Open>(phoneSide).channel
        val tv = assertIs<OpenResult.Open>(tvSide).channel
        phone.send(Login(token))
        // Not even a sealed message goes to somebody who hasn't shown the key.
        assertFalse(tv.send(PlayerState(null)))
        assertEquals(emptyList(), tv.incoming.toList())
        assertEquals(emptyList(), phone.incoming.toList())
        assertEquals(2, pair.tv.sent.size)
    }

    @Test
    fun the_first_message_must_pair_or_log_in() = runTest {
        suspend fun received(pairing: Boolean, first: LinkMessage): List<LinkMessage> {
            val (phone, tv) = channels(Connection(), pairing)
            phone.send(first)
            phone.send(SetupEnd)
            phone.close()
            return tv.incoming.toList()
        }
        assertEquals(listOf(PairRequest("1", "Pixel"), SetupEnd), received(pairing = true, PairRequest("1", "Pixel")))
        assertEquals(listOf(Login(token), SetupEnd), received(pairing = false, Login(token)))
        assertEquals(emptyList(), received(pairing = true, Login(token)))
        assertEquals(emptyList(), received(pairing = false, PairRequest("1", "Pixel")))
        assertEquals(emptyList(), received(pairing = false, Control(LinkAction.Stop)))
        assertEquals(emptyList(), received(pairing = false, Login("x".repeat(5_000))))
    }

    // endregion

    // region The opening

    /** The byte that says "pairing" and the phone's ID are both part of the keys; so are the random values. */
    @Test
    fun a_changed_opening_ends_with_the_first_message() = runTest {
        val sameKey = pairingKey(secret)
        val helloSize = Connection().also { open(it, phoneId = "bdf") }.phone.sent.first().size
        // Each letter of the ID is still a letter after the change.
        (1 until helloSize).forEach { at ->
            val pair = Connection()
            pair.phone.change = { index, frame -> listOf(if (index == 0) flip(frame, at) else frame) }
            val (phoneSide, tvSide) = open(pair, phoneId = "bdf", phoneKey = sameKey) { _, _ -> TvAnswer.Accept(sameKey) }
            val phone = assertIs<OpenResult.Open>(phoneSide, "byte $at").channel
            phone.send(Login(token))
            phone.close()
            assertEquals(emptyList(), assertIs<OpenResult.Open>(tvSide, "byte $at").channel.incoming.toList(), "byte $at")
        }
        val pair = Connection()
        pair.tv.change = { index, frame -> listOf(if (index == 0) flip(frame, 5) else frame) }
        val (phone, tv) = channels(pair)
        phone.send(Login(token))
        assertEquals(emptyList(), tv.incoming.toList())
    }

    @Test
    fun the_version_is_part_of_the_keys() {
        val key = pairingKey(secret)
        val random = ByteArray(32)
        val now = directionKey(key, random, random, LINK_VERSION, LinkMode.Pair, phoneId = "a", toTv = true)
        assertContentEquals(now, directionKey(key, random, random, LINK_VERSION, LinkMode.Pair, phoneId = "a", toTv = true))
        assertFalse(now.contentEquals(directionKey(key, random, random, LINK_VERSION + 1, LinkMode.Pair, phoneId = "a", toTv = true)))
        assertFalse(now.contentEquals(directionKey(key, random, random, LINK_VERSION, LinkMode.Login, phoneId = "a", toTv = true)))
        assertFalse(now.contentEquals(directionKey(key, random, random, LINK_VERSION, LinkMode.Pair, phoneId = "b", toTv = true)))
        assertFalse(now.contentEquals(directionKey(key, random, random, LINK_VERSION, LinkMode.Pair, phoneId = "a", toTv = false)))
    }

    @Test
    fun versions() = runTest {
        suspend fun tvMeets(phoneVersion: Int): OpenResult? {
            val pair = Connection()
            // A hello of another version may be longer or shorter than ours.
            pair.phone.send(byteArrayOf(phoneVersion.toByte()) + ByteArray(phoneVersion * 40))
            return openAsTv(pair.tv) { _, _ -> error("No key for another version") }.also { assertEquals(1, pair.tv.sent.last().size) }
        }
        assertEquals(LinkRefusal.PhoneTooOld, assertIs<OpenResult.Refused>(tvMeets(LINK_VERSION - 1)).why)
        assertEquals(LinkRefusal.TvTooOld, assertIs<OpenResult.Refused>(tvMeets(LINK_VERSION + 1)).why)

        suspend fun phoneMeets(tvVersion: Int): OpenResult? {
            val pair = Connection()
            pair.tv.send(byteArrayOf(tvVersion.toByte()) + ByteArray(tvVersion * 40))
            return openAsPhone(pair.phone, "phone-1", LinkMode.Login, pairingKey(secret))
        }
        assertEquals(LinkRefusal.TvTooOld, assertIs<OpenResult.Refused>(phoneMeets(LINK_VERSION - 1)).why)
        assertEquals(LinkRefusal.PhoneTooOld, assertIs<OpenResult.Refused>(phoneMeets(LINK_VERSION + 1)).why)
    }

    @Test
    fun the_tv_refuses_with_a_reason_and_nothing_more() = runTest {
        LinkRefusal.entries.forEach { why ->
            val pair = Connection()
            val (phone, tv) = open(pair) { _, _ -> TvAnswer.Refuse(why) }
            assertEquals(why, assertIs<OpenResult.Refused>(phone).why)
            assertEquals(why, assertIs<OpenResult.Refused>(tv).why)
            assertEquals(1, pair.tv.sent.last().size)
            assertNull(pair.tv.receive())
        }
    }

    @Test
    fun garbage_instead_of_an_opening_ends_it() = runTest {
        val random = Random(1)
        val v = LINK_VERSION.toByte()
        val hello = byteArrayOf(v, 0) + ByteArray(32)
        val garbage = listOf(
            ByteArray(0), byteArrayOf(v), byteArrayOf(v, 0), ByteArray(33) { v }, ByteArray(10_000_000) { v }, hello,
            byteArrayOf(v, 3) + ByteArray(32) + "phone-1".encodeToByteArray(),
            hello + "phone 1\n".encodeToByteArray(), hello + byteArrayOf(-1, -2), hello + ByteArray(65) { 'a'.code.toByte() },
        ) + List(200) { byteArrayOf(v) + random.nextBytes(random.nextInt(300)) }
        garbage.forEach { frame ->
            val asTv = Connection()
            asTv.phone.send(frame)
            assertNull(openAsTv(asTv.tv) { _, _ -> error("Asked for a key") }, "TV, ${frame.size} bytes")
            assertEquals(1, asTv.tv.sent.size)
        }
        garbage.filter { it.size != 33 }.forEach { frame ->
            val asPhone = Connection()
            asPhone.tv.send(frame)
            assertNull(openAsPhone(asPhone.phone, "phone-1", LinkMode.Login, pairingKey(secret)), "phone, ${frame.size} bytes")
            assertEquals(0, asPhone.phone.sent.size)
        }
        // A good hello, then an answer that is neither "go on" nor a reason.
        listOf(ByteArray(0), byteArrayOf(99), byteArrayOf(-1), byteArrayOf(0, 0)).forEach { answer ->
            val asPhone = Connection()
            asPhone.tv.send(byteArrayOf(v) + ByteArray(32))
            asPhone.tv.send(answer)
            assertNull(openAsPhone(asPhone.phone, "phone-1", LinkMode.Login, pairingKey(secret)))
        }
    }

    @Test
    fun an_opening_that_is_cancelled_or_fails_closes_the_connection() = runTest {
        val silent = Connection()
        val tv = launch(start = CoroutineStart.UNDISPATCHED) { openAsTv(silent.tv, accept) }
        tv.cancelAndJoin()
        silent.phone.receive()
        assertNull(silent.phone.receive())

        val other = Connection()
        val phone = launch(start = CoroutineStart.UNDISPATCHED) { openAsPhone(other.phone, "phone-1", LinkMode.Login, pairingKey(secret)) }
        phone.cancelAndJoin()
        assertNull(other.tv.receive())

        val failing = Connection()
        launch { openAsPhone(failing.phone, "phone-1", LinkMode.Login, pairingKey(secret)) }
        assertFailsWith<IllegalStateException> { openAsTv(failing.tv) { _, _ -> error("No storage") } }
        assertNull(failing.tv.receive())
    }

    @Test
    fun a_connection_that_drops_during_the_opening_ends_it() = runTest {
        val pair = Connection()
        pair.phone.close()
        assertNull(openAsTv(pair.tv, accept))
        val other = Connection()
        other.tv.close()
        assertNull(openAsPhone(other.phone, "phone-1", LinkMode.Login, pairingKey(secret)))
    }

    // endregion
}
