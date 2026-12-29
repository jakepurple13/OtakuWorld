package com.programmersbox.anime.shared.link

import com.programmersbox.anime.shared.link.LinkChannelTest.Connection
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import java.math.BigInteger
import java.nio.ByteBuffer
import java.security.AlgorithmParameters
import java.security.KeyFactory
import java.security.KeyPair
import java.security.MessageDigest
import java.security.spec.ECGenParameterSpec
import java.security.spec.ECParameterSpec
import java.security.spec.ECPoint
import java.security.spec.ECPrivateKeySpec
import java.security.spec.ECPublicKeySpec
import java.util.Base64
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LinkMatchTest {

    // The two key pairs and the ECDH secret of RFC 5903, section 8.1
    private val desktopScalar = "c88f01f510d9ac3f70a292daa2316de544e9aab8afe84049c62a9c57862d1433"
    private val desktopPoint = "04dad0b65394221cf9b051e1feca5787d098dfe637fc90b9ef945d0c37725811805271a0461cdb8252d61f1c456fa3e59ab1f45b33accf5f58389e0577b8990bb3"
    private val tvScalar = "c6ef9c5d78ae012a011164acb397ce2088685d8f06bf9be0b283ab46476bee53"
    private val tvPoint = "04d12dfb5289c8d4f81208b70270398c342296970a0bccb74c736fc7554494bf6356fbf3ca366cc23e8157854c13c58d6aac23f046ada30f8353e74f33039872ab"
    private val agreed = "d6840f6b42f6edafd13116e0e12565202fef8e9ece7dce03812464d04b9442de"

    // p of the curve, and the y of its point with x = 0
    private val p = "ffffffff00000001000000000000000000000000ffffffffffffffffffffffff"
    private val yOfZero = "66485c780e2f83d72433bd5d84a06bb6541c2af31dae871728bf856a174f93f4"
    private val zeros = "00".repeat(32)

    private fun bytes(from: Int) = ByteArray(32) { (from + it).toByte() }

    private fun keyPair(scalar: String, point: String): KeyPair {
        val curve = AlgorithmParameters.getInstance("EC").apply { init(ECGenParameterSpec("secp256r1")) }.getParameterSpec(ECParameterSpec::class.java)
        val at = ECPoint(BigInteger(point.substring(2, 66), 16), BigInteger(point.substring(66), 16))
        val keys = KeyFactory.getInstance("EC")
        return KeyPair(keys.generatePublic(ECPublicKeySpec(at, curve)), keys.generatePrivate(ECPrivateKeySpec(BigInteger(scalar, 16), curve)))
    }

    /** The desktop's and the TV's result. */
    private suspend fun exchange(
        pair: Connection,
        desktop: OpeningRandom = OpeningRandom(),
        tv: OpeningRandom = OpeningRandom(),
    ): Pair<OpenResult?, OpenResult?> = coroutineScope {
        val tvSide = async { openAsTv(pair.tv, tv) { _, _ -> TvAnswer.Match } }
        val desktopSide = async { openAsPhone(pair.phone, "desktop-1", LinkMode.Match, null, desktop) }
        desktopSide.await() to tvSide.await()
    }

    private fun match(result: OpenResult?): LinkMatch = assertNotNull(assertIs<OpenResult.Open>(result).match)

    private fun changed(at: Int, change: (ByteArray) -> ByteArray) = { index: Int, frame: ByteArray -> listOf(if (index == at) change(frame) else frame) }

    private fun flip(frame: ByteArray, at: Int) = frame.copyOf().also { it[at] = (it[at].toInt() xor 1).toByte() }

    // Which frame is what
    private val desktopKeyFrame = 1
    private val desktopNonceFrame = 2
    private val tvKeyFrame = 2
    private val tvNonceFrame = 3

    @Test
    fun bothSidesGetTheSameNumberAndKeys() = runTest {
        val pair = Connection()
        val (desktopSide, tvSide) = coroutineScope {
            val tv = async { openAsTv(pair.tv) { id, mode -> TvAnswer.Match.also { assertEquals("desktop-1" to LinkMode.Match, id to mode) } } }
            openAsPhone(pair.phone, "desktop-1", LinkMode.Match, null) to tv.await()
        }
        val onDesktop = match(desktopSide)
        val onTv = match(tvSide)
        assertTrue(Regex("[0-9]{6}").matches(onDesktop.number))
        assertEquals(onDesktop.number, onTv.number)
        assertEquals(32, onDesktop.baseKey.size)
        assertContentEquals(onDesktop.baseKey, onTv.baseKey)
        assertEquals(43, onDesktop.secret.length)
        assertEquals(onDesktop.secret, onTv.secret)

        val desktop = (desktopSide as OpenResult.Open).channel
        val tv = (tvSide as OpenResult.Open).channel
        assertTrue(desktop.send(MatchRequest("MacBook")))
        assertTrue(desktop.send(MatchConfirmed))
        assertEquals(MatchRequest("MacBook"), tv.incoming.first())
        assertEquals(MatchConfirmed, tv.incoming.first())
        assertTrue(tv.send(Welcome("Living room", "token")))
        assertEquals(Welcome("Living room", "token"), desktop.incoming.first())
    }

    /** The expected values come from a script without any of this code, and once more from the formulas of the design. */
    @Test
    fun knownKeysGiveAKnownNumber() = runTest {
        val pair = Connection()
        val (desktopSide, tvSide) = exchange(
            pair,
            desktop = OpeningRandom(hello = bytes(32), nonce = bytes(64)) { keyPair(desktopScalar, desktopPoint) },
            tv = OpeningRandom(hello = bytes(0), nonce = bytes(96)) { keyPair(tvScalar, tvPoint) },
        )
        fun sha256(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes)
        fun hmac(key: ByteArray, data: ByteArray) = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(key, "HmacSHA256")) }.doFinal(data)

        val d = desktopPoint.hexToByteArray()
        val t = tvPoint.hexToByteArray()
        val frames = listOf(
            byteArrayOf(1) + bytes(0),
            byteArrayOf(1, 2) + bytes(32) + "desktop-1".encodeToByteArray(),
            byteArrayOf(0),
            d,
            t + sha256("animeworld link commit".encodeToByteArray() + t + d + bytes(96)),
            bytes(64),
            bytes(96),
        )
        // What went over the network is what the design says
        assertEquals(listOf(1, 3, 5).map { frames[it].toHexString() }, pair.phone.sent.map { it.toHexString() })
        assertEquals(listOf(0, 2, 4, 6).map { frames[it].toHexString() }, pair.tv.sent.map { it.toHexString() })

        val transcript = sha256(frames.fold(ByteArray(0)) { all, frame -> all + ByteBuffer.allocate(4).putInt(frame.size).array() + frame })
        val number = BigInteger(1, sha256("animeworld link number".encodeToByteArray() + transcript).copyOf(8)).mod(BigInteger("1000000"))
        fun derived(info: String) = hmac(hmac(transcript, agreed.hexToByteArray()), info.encodeToByteArray() + 1)

        listOf(match(desktopSide), match(tvSide)).forEach {
            assertEquals("011099", it.number)
            assertEquals(number.toString().padStart(6, '0'), it.number)
            assertEquals("b506ccc49cbc27468d713e86735eabe82b1637c3b59934e33a70d19ad599a748", it.baseKey.toHexString())
            assertContentEquals(derived("animeworld link match"), it.baseKey)
            assertEquals("cPDVaPS1-utGuApRmMX2Ao21O9wfY2CfwlL-71N8rQE", it.secret)
            assertEquals(Base64.getUrlEncoder().withoutPadding().encodeToString(derived("animeworld link secret")), it.secret)
        }
        assertEquals(
            "2effd0c32b762a7dfb61677286f865c832f68ab698fdee59149d7fddefd17b77",
            directionKey(match(tvSide).baseKey, bytes(0), bytes(32), 1, LinkMode.Match, "desktop-1", toTv = true).toHexString(),
        )
    }

    /** Recorded before there was a third mode. Another key would lock out every phone that is linked. */
    @Test
    fun loginAndPairingKeysAreUnchanged() {
        listOf(
            Triple(LinkMode.Login, false, "4091f649d1d1e4bd6d3e1bdf76a6e4f49c70890f748d81b1fde6e642935082fe"),
            Triple(LinkMode.Login, true, "458ca229e2042ea5e044325543f0d9477768cefd31045c04740216bedf5be400"),
            Triple(LinkMode.Pair, false, "1163890729a4c8dc741dcffb38916cfb5a67e8e383a09a08462e3cc83cbda263"),
            Triple(LinkMode.Pair, true, "57b2bf0b09c3fe4e51b9a92d3bac8d2b06c8a2124e4c006ea54adc83f3969712"),
        ).forEach { (mode, toTv, key) ->
            assertEquals(key, directionKey("base-key".encodeToByteArray(), bytes(0), bytes(32), 1, mode, "phone-1", toTv).toHexString())
        }
        assertEquals(listOf(LinkMode.Login, LinkMode.Pair, LinkMode.Match), LinkMode.entries)
    }

    @Test
    fun aRelayedConnectionShowsTwoNumbers() = runTest {
        val toDesktop = Connection()
        val toTv = Connection()
        val desktop = async { openAsPhone(toDesktop.phone, "desktop-1", LinkMode.Match, null) }
        val tv = async { openAsTv(toTv.tv) { _, _ -> TvAnswer.Match } }
        val asTv = async { openAsTv(toDesktop.tv) { _, _ -> TvAnswer.Match } }
        val asDesktop = openAsPhone(toTv.phone, "desktop-1", LinkMode.Match, null)
        // The relay can talk to both, but not make them show the same
        assertEquals(match(desktop.await()).number, match(asTv.await()).number)
        assertEquals(match(tv.await()).number, match(asDesktop).number)
        assertNotEquals(match(desktop.await()).number, match(tv.await()).number)
    }

    /** Otherwise somebody in the middle could try nonces until the numbers are the same. */
    @Test
    fun theTvKeepsItsNonceUntilItHasTheOther() = runTest {
        val pair = Connection()
        val tv = async { openAsTv(pair.tv) { _, _ -> TvAnswer.Match } }
        pair.phone.send(byteArrayOf(1, 2) + bytes(0) + "desktop-1".encodeToByteArray())
        pair.phone.send(desktopPoint.hexToByteArray())
        runCurrent()
        assertEquals(listOf(33, 1, 97), pair.tv.sent.map { it.size })
        pair.phone.send(ByteArray(31))
        assertNull(tv.await())
        assertEquals(3, pair.tv.sent.size)
    }

    @Test
    fun aChangedCommitmentEndsIt() = runTest {
        listOf(65, 80, 96).forEach { at ->
            val pair = Connection()
            pair.tv.change = changed(tvKeyFrame) { flip(it, at) }
            assertNull(exchange(pair).first, "byte $at")
        }
        // Another key that is fine by itself, on either way
        val otherKey = Connection()
        otherKey.tv.change = changed(tvKeyFrame) { tvPoint.hexToByteArray() + it.copyOfRange(65, 97) }
        assertNull(exchange(otherKey).first)
        val otherDesktop = Connection()
        otherDesktop.phone.change = changed(desktopKeyFrame) { desktopPoint.hexToByteArray() }
        assertNull(exchange(otherDesktop).first)
    }

    @Test
    fun aChangedNonceEndsIt() = runTest {
        val changes = listOf<(ByteArray) -> ByteArray>({ flip(it, 0) }, { flip(it, 31) }, { it.copyOf(31) }, { it + 0 }, { ByteArray(0) })
        changes.forEach { change ->
            val pair = Connection()
            pair.tv.change = changed(tvNonceFrame, change)
            assertNull(exchange(pair).first)
            assertNull(pair.tv.receive())
        }
        changes.drop(2).forEach { change ->
            val pair = Connection()
            pair.phone.change = changed(desktopNonceFrame, change)
            val (desktop, tv) = exchange(pair)
            assertNull(desktop)
            assertNull(tv)
        }
    }

    /** Nothing vouches for the desktop's nonce and the hellos, but they are part of the number and of the keys. */
    @Test
    fun anyOtherChangeGivesTwoNumbersAndNoLink() = runTest {
        suspend fun check(change: Connection.() -> Unit) {
            val pair = Connection().apply(change)
            val (desktop, tv) = exchange(pair)
            assertNotEquals(match(desktop).number, match(tv).number)
            assertFalse(match(desktop).baseKey.contentEquals(match(tv).baseKey))
            assertNotEquals(match(desktop).secret, match(tv).secret)
            (desktop as OpenResult.Open).channel.send(MatchRequest("MacBook"))
            assertEquals(emptyList(), (tv as OpenResult.Open).channel.incoming.toList())
        }
        check { phone.change = changed(desktopNonceFrame) { flip(it, 0) } }
        check { phone.change = changed(0) { flip(it, 2) } }
        check { phone.change = changed(0) { it.copyOf(it.size - 1) } }
        check { tv.change = changed(0) { flip(it, 1) } }
    }

    private suspend fun assertRefused(point: ByteArray, what: String) {
        assertNull(publicKey(point), what)

        val toTv = Connection()
        toTv.phone.change = changed(desktopKeyFrame) { point }
        val (desktop, tv) = exchange(toTv)
        assertNull(desktop, what)
        assertNull(tv, what)
        // The TV hung up without a key of its own
        assertEquals(2, toTv.tv.sent.size, what)

        val toDesktop = Connection()
        toDesktop.tv.change = changed(tvKeyFrame) { point + it.copyOfRange(65, 97) }
        assertNull(exchange(toDesktop).first, what)
        // It didn't even wait for the nonce that would show the wrong commitment
        assertEquals(2, toDesktop.phone.sent.size, what)
    }

    @Test
    fun aPointOffTheCurveEndsIt() = runTest {
        val good = tvPoint.hexToByteArray()
        assertNotNull(publicKey(good))
        assertNotNull(publicKey("04$zeros$yOfZero".hexToByteArray()))
        mapOf(
            "another x" to flip(good, 32),
            "another y" to flip(good, 64),
            "zeros" to "04$zeros$zeros".hexToByteArray(),
            "x is p" to "04$p$yOfZero".hexToByteArray(),
            "y is p" to "04$zeros$p".hexToByteArray(),
            "the biggest numbers" to byteArrayOf(4) + ByteArray(64) { -1 },
            "x and y swapped" to byteArrayOf(4) + good.copyOfRange(33, 65) + good.copyOfRange(1, 33),
            "a compressed point's mark" to good.copyOf().also { it[0] = 3 },
            "a hybrid point's mark" to good.copyOf().also { it[0] = 7 },
        ).forEach { (what, point) -> assertRefused(point, what) }
    }

    @Test
    fun anEmptyOrShortKeyEndsIt() = runTest {
        val good = tvPoint.hexToByteArray()
        listOf(ByteArray(0), byteArrayOf(0), byteArrayOf(4), byteArrayOf(3) + good.copyOfRange(1, 33), good.copyOf(64), good + 0)
            .forEach { assertRefused(it, "${it.size} bytes") }
    }

    /** Its first byte is zero here, which must not be left out. */
    @Test
    fun theAgreedSecretAlwaysHas32Bytes() {
        val tv = keyPair(tvScalar, tvPoint)
        val desktop = keyPair(desktopScalar, desktopPoint)
        assertEquals(agreed, agree(desktop.private, tv.public).toHexString())
        assertEquals(agreed, agree(tv.private, desktop.public).toHexString())
        val small = keyPair("c4", desktopPoint).private
        assertEquals("0095a7aacad904297245fef3033ecfcdd3b717b1157b433a6a1756a269980e97", agree(small, tv.public).toHexString())
    }

    @Test
    fun everyConnectionHasNewKeys() = runTest {
        val pairs = List(2) { Connection() }
        val (one, two) = pairs.map { match(exchange(it).first) }
        assertFalse(one.baseKey.contentEquals(two.baseKey))
        assertNotEquals(one.secret, two.secret)
        // Nothing of the first is in the second, except "go on"
        val (first, second) = pairs.map { pair -> (pair.phone.sent + pair.tv.sent).map { it.toHexString() } }
        assertEquals(setOf("00"), first.intersect(second.toSet()))
    }

    @Test
    fun theFirstMessageMustBeAMatchRequest() = runTest {
        suspend fun received(first: LinkMessage): List<LinkMessage> {
            val (desktopSide, tvSide) = exchange(Connection())
            val desktop = assertIs<OpenResult.Open>(desktopSide).channel
            desktop.send(first)
            desktop.send(MatchConfirmed)
            desktop.close()
            return assertIs<OpenResult.Open>(tvSide).channel.incoming.toList()
        }
        assertEquals(listOf(MatchRequest("MacBook"), MatchConfirmed), received(MatchRequest("MacBook")))
        listOf(MatchConfirmed, Login("token"), PairRequest("482913", "Pixel"), Control(LinkAction.Stop)).forEach {
            assertEquals(emptyList(), received(it), "${it::class.simpleName}")
        }
    }

    /** A key from the exchange is no proof of being linked, so it must never open a login. */
    @Test
    fun onlyAMatchGoesThroughTheExchange() = runTest {
        listOf(LinkMode.Login to TvAnswer.Match, LinkMode.Pair to TvAnswer.Match, LinkMode.Match to TvAnswer.Accept(bytes(0))).forEach { (mode, answer) ->
            val pair = Connection()
            pair.phone.send(byteArrayOf(1, mode.ordinal.toByte()) + bytes(0) + "phone-1".encodeToByteArray())
            assertFailsWith<IllegalStateException> { openAsTv(pair.tv) { _, _ -> answer } }
            assertEquals(1, pair.tv.sent.size)
        }
        assertFailsWith<IllegalArgumentException> { openAsPhone(Connection().phone, "phone-1", LinkMode.Match, bytes(0)) }
        assertFailsWith<IllegalArgumentException> { openAsPhone(Connection().phone, "phone-1", LinkMode.Login, null) }
    }

    @Test
    fun toStringShowsNothing() = runTest {
        val random = OpeningRandom()
        val (desktop, _) = exchange(Connection(), desktop = random)
        val match = match(desktop)
        val private = listOf(match.number, match.secret, match.baseKey.toHexString(), match.baseKey.contentToString(), random.nonce.toHexString())
        listOf(match, desktop, random).forEach { shown -> private.forEach { assertFalse(it in shown.toString()) } }
    }
}
