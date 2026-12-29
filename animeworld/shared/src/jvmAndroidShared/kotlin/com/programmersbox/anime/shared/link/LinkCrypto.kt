package com.programmersbox.anime.shared.link

import java.nio.ByteBuffer
import java.security.GeneralSecurityException
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

internal const val KEY_BYTES = 32
private const val TAG_BYTES = 16

private val random = SecureRandom()

internal fun randomBytes(size: Int): ByteArray = ByteArray(size).also(random::nextBytes)

/** 256 random bits as text: for an invite's secret, a token, and a phone's or a TV's ID. */
fun newLinkSecret(): String = Base64.getUrlEncoder().withoutPadding().encodeToString(randomBytes(KEY_BYTES))

/** The base key of a phone that pairs with the [secret] of the QR code. */
fun pairingKey(secret: String): ByteArray = secret.encodeToByteArray()

/** The base key of a linked phone, which needs both the [secret] of the QR code and the [token] it got for it. */
fun loginKey(secret: String, token: String): ByteArray = hkdf(
    ikm = secret.encodeToByteArray(),
    salt = token.encodeToByteArray(),
    info = "animeworld link login".encodeToByteArray(),
    size = KEY_BYTES,
)

/**
 * The key for the messages in one direction. Everything that was said in the opening is part of it, so a change on the
 * way gives the two sides different keys.
 */
internal fun directionKey(
    baseKey: ByteArray,
    tvRandom: ByteArray,
    phoneRandom: ByteArray,
    version: Int,
    mode: LinkMode,
    phoneId: String,
    toTv: Boolean,
): ByteArray = hkdf(
    ikm = baseKey,
    salt = tvRandom + phoneRandom,
    // The ID comes last, because it is the only part whose length varies.
    info = "animeworld link".encodeToByteArray() + version.toByte() + mode.ordinal.toByte() + toTv.toByte() + phoneId.encodeToByteArray(),
    size = KEY_BYTES,
)

internal fun Boolean.toByte(): Byte = if (this) 1 else 0

/** HKDF-SHA256, RFC 5869. */
internal fun hkdf(ikm: ByteArray, salt: ByteArray, info: ByteArray, size: Int): ByteArray {
    // Without a salt it is zeros, says the RFC. An empty key would throw.
    val key = hmac(if (salt.isEmpty()) ByteArray(KEY_BYTES) else salt, ikm)
    var block = ByteArray(0)
    var output = ByteArray(0)
    var count = 0
    while (output.size < size) {
        block = hmac(key, block + info + (++count).toByte())
        output += block
    }
    return output.copyOf(size)
}

private fun hmac(key: ByteArray, data: ByteArray): ByteArray =
    Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(key, "HmacSHA256")) }.doFinal(data)

/** AES-256-GCM. A [key] must never seal two messages with the same [counter]. */
internal fun seal(key: ByteArray, counter: Long, plain: ByteArray): ByteArray = cipher(Cipher.ENCRYPT_MODE, key, counter).doFinal(plain)

/** Null if [sealed] isn't exactly what [seal] made with this [key] and [counter]. */
internal fun unseal(key: ByteArray, counter: Long, sealed: ByteArray): ByteArray? {
    if (sealed.size < TAG_BYTES) return null
    return try {
        cipher(Cipher.DECRYPT_MODE, key, counter).doFinal(sealed)
    } catch (_: GeneralSecurityException) {
        null
    }
}

private fun cipher(mode: Int, key: ByteArray, counter: Long): Cipher {
    val nonce = ByteBuffer.allocate(12).putInt(0).putLong(counter).array()
    return Cipher.getInstance("AES/GCM/NoPadding").apply { init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BYTES * 8, nonce)) }
}
