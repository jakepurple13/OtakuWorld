package com.programmersbox.anime.shared.link

import java.math.BigInteger
import java.nio.ByteBuffer
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.PublicKey
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.security.spec.ECPoint
import java.security.spec.ECPublicKeySpec
import java.util.Base64
import javax.crypto.KeyAgreement

private const val COORDINATE_BYTES = 32
private const val POINT_BYTES = 1 + 2 * COORDINATE_BYTES
private const val UNCOMPRESSED: Byte = 4
private const val HASH_BYTES = 32

// The curve P-256: y² = x³ - 3x + b, modulo p
private val p = BigInteger("ffffffff00000001000000000000000000000000ffffffffffffffffffffffff", 16)
private val b = BigInteger("5ac635d8aa3a93e7b3ebbd55769886bc651d06b0cc53b0f63bce3c3e27d2604b", 16)

/** What both sides know after the exchange. Doesn't print anything. */
class LinkMatch(
    /** Six digits. The other side is the right one only if a person has seen the same number there. */
    val number: String,
    /** For the keys of this connection. */
    val baseKey: ByteArray,
    /** To keep, for the [loginKey] of later connections. */
    val secret: String,
)

/** What one side makes up for one opening. Never use one twice, and set its values only in tests. */
internal class OpeningRandom(
    val hello: ByteArray = randomBytes(RANDOM_BYTES),
    val nonce: ByteArray = randomBytes(RANDOM_BYTES),
    val keyPair: () -> KeyPair = ::newKeyPair,
)

/**
 * The desktop's side of the exchange for [LinkMode.Match], after the TV's "go on". [opening] has the frames until then. Null
 * if the connection has to end. Each line is one frame:
 *
 * ```
 *   desktop to TV   D (65 bytes)
 *   TV to desktop   T (65 bytes) | SHA-256("animeworld link commit" | T | D | nT) (32 bytes)
 *   desktop to TV   nD (32 bytes)
 *   TV to desktop   nT (32 bytes)
 * ```
 *
 * D and T are P-256 points, uncompressed: the byte 4, x and y, each with 32 bytes. nD and nT are random. All of it is made
 * for this connection only. The TV is bound to nT before it sees nD, and the desktop to nD before it sees nT. So within one
 * exchange, somebody in the middle can't try values until both sides show the same number: the chance is one in a million.
 * Each further exchange gives another chance, so the TV has to limit them ([TvAnswer.Match]).
 *
 * ```
 *   transcript = SHA-256 of all seven frames: the TV's hello, the desktop's hello, "go on" and the four above. In front of
 *                each is its length, as 4 bytes with the highest first.
 *   number     = the first 8 bytes of SHA-256("animeworld link number" | transcript), the highest first and without a sign,
 *                modulo 1,000,000, as six digits
 *   base key   = HKDF-SHA256(x of the ECDH point (32 bytes), salt = transcript, info = "animeworld link match"), 32 bytes
 *   secret     = the same with info = "animeworld link secret", as Base64 for URLs without padding
 * ```
 */
internal suspend fun LinkTransport.matchAsPhone(opening: List<ByteArray>, random: OpeningRandom): LinkMatch? {
    val own = random.keyPair()
    val ownPoint = own.point()
    if (!trySend(ownPoint)) return null

    val tvFrame = receiveOpening()?.takeIf { it.size == POINT_BYTES + HASH_BYTES } ?: return null
    val tvPoint = tvFrame.copyOf(POINT_BYTES)
    val tvKey = publicKey(tvPoint) ?: return null
    if (!trySend(random.nonce)) return null

    val tvNonce = receiveOpening()?.takeIf { it.size == RANDOM_BYTES } ?: return null
    val promised = tvFrame.copyOfRange(POINT_BYTES, tvFrame.size)
    if (!MessageDigest.isEqual(promised, commitment(tvPoint, ownPoint, tvNonce))) return null
    return linkMatch(agree(own.private, tvKey), opening + listOf(ownPoint, tvFrame, random.nonce, tvNonce))
}

/** The TV's side of [matchAsPhone]. */
internal suspend fun LinkTransport.matchAsTv(opening: List<ByteArray>, random: OpeningRandom): LinkMatch? {
    val phonePoint = receiveOpening() ?: return null
    val phoneKey = publicKey(phonePoint) ?: return null

    val own = random.keyPair()
    val ownPoint = own.point()
    val ownFrame = ownPoint + commitment(ownPoint, phonePoint, random.nonce)
    if (!trySend(ownFrame)) return null

    // Only now may the other side learn this one's nonce.
    val phoneNonce = receiveOpening()?.takeIf { it.size == RANDOM_BYTES } ?: return null
    if (!trySend(random.nonce)) return null
    return linkMatch(agree(own.private, phoneKey), opening + listOf(phonePoint, ownFrame, phoneNonce, random.nonce))
}

private fun linkMatch(agreed: ByteArray, frames: List<ByteArray>): LinkMatch {
    val transcript = sha256(*frames.flatMap { listOf(ByteBuffer.allocate(4).putInt(it.size).array(), it) }.toTypedArray())
    val number = ByteBuffer.wrap(sha256("animeworld link number".encodeToByteArray(), transcript)).getLong().toULong() % 1_000_000u
    fun derive(info: String) = hkdf(ikm = agreed, salt = transcript, info = info.encodeToByteArray(), size = KEY_BYTES)
    return LinkMatch(
        number = number.toString().padStart(6, '0'),
        baseKey = derive("animeworld link match"),
        secret = Base64.getUrlEncoder().withoutPadding().encodeToString(derive("animeworld link secret")),
    )
}

private fun commitment(tvPoint: ByteArray, phonePoint: ByteArray, tvNonce: ByteArray) =
    sha256("animeworld link commit".encodeToByteArray(), tvPoint, phonePoint, tvNonce)

private fun sha256(vararg parts: ByteArray): ByteArray =
    MessageDigest.getInstance("SHA-256").apply { parts.forEach(::update) }.digest()

private fun newKeyPair(): KeyPair =
    KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()

private fun KeyPair.point(): ByteArray = (public as ECPublicKey).w.let {
    byteArrayOf(UNCOMPRESSED) + it.affineX.toCoordinate() + it.affineY.toCoordinate()
}

/** BigInteger leaves out zeros in front, and adds one if the highest bit is set. */
private fun BigInteger.toCoordinate(): ByteArray = toByteArray().let {
    if (it.size > COORDINATE_BYTES) it.copyOfRange(it.size - COORDINATE_BYTES, it.size) else ByteArray(COORDINATE_BYTES - it.size) + it
}

/**
 * Null if [point] isn't a point of the curve in the form that [KeyPair.point] gives. A secret that is agreed on with another
 * one could be guessed. It is checked here, because Android and the JDK have different providers. Every point of this
 * curve is in the right group.
 */
internal fun publicKey(point: ByteArray): PublicKey? {
    if (point.size != POINT_BYTES || point[0] != UNCOMPRESSED) return null
    val x = BigInteger(1, point.copyOfRange(1, 1 + COORDINATE_BYTES))
    val y = BigInteger(1, point.copyOfRange(1 + COORDINATE_BYTES, POINT_BYTES))
    if (x >= p || y >= p) return null
    val right = x.pow(3) - x * BigInteger.valueOf(3) + b
    if ((y * y - right).mod(p).signum() != 0) return null
    return KeyFactory.getInstance("EC").generatePublic(ECPublicKeySpec(ECPoint(x, y), curve))
}

private val curve by lazy { (newKeyPair().public as ECPublicKey).params }

/** The x of the ECDH point, always with 32 bytes. */
internal fun agree(own: PrivateKey, other: PublicKey): ByteArray {
    val x = KeyAgreement.getInstance("ECDH").run {
        init(own)
        doPhase(other, true)
        generateSecret()
    }
    return BigInteger(1, x).toCoordinate()
}
