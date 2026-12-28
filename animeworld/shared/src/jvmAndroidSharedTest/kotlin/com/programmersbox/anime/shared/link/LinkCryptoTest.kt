package com.programmersbox.anime.shared.link

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull

class LinkCryptoTest {

    /** RFC 5869, appendix A.1. */
    @Test
    fun known_answer() {
        val okm = hkdf(
            ikm = ByteArray(22) { 0x0b },
            salt = "000102030405060708090a0b0c".hexToByteArray(),
            info = "f0f1f2f3f4f5f6f7f8f9".hexToByteArray(),
            size = 42,
        )
        assertEquals("3cb25f25faacd57a90434f64d0362f2a2d2d0a90cf1a5a4c5db02d56ecc4c5bf34007208d5b887185865", okm.toHexString())
    }

    /** RFC 5869, appendix A.3: neither salt nor info. */
    @Test
    fun known_answer_without_a_salt() {
        val okm = hkdf(ikm = ByteArray(22) { 0x0b }, salt = ByteArray(0), info = ByteArray(0), size = 42)
        assertEquals("8da4e775a563c18f715f802a063c5a31b8a11f5c5ee1879ec3454e5f3c738d2d9d201395faa4b61a96c8", okm.toHexString())
        assertEquals(32, loginKey("secret", "").size)
    }

    @Test
    fun a_sealed_message_opens_only_with_its_key_and_place() {
        val key = ByteArray(32) { 1 }
        val sealed = seal(key, 7, "hello".encodeToByteArray())
        assertContentEquals("hello".encodeToByteArray(), unseal(key, 7, sealed))
        assertNull(unseal(key, 8, sealed))
        assertNull(unseal(ByteArray(32) { 2 }, 7, sealed))
        assertNull(unseal(key, 7, sealed.copyOf(sealed.size - 1)))
        assertNull(unseal(key, 7, ByteArray(0)))
        assertNull(unseal(key, 7, ByteArray(15)))
    }

    @Test
    fun the_login_key_needs_both_secret_and_token() {
        val key = loginKey("secret", "token")
        assertContentEquals(key, loginKey("secret", "token"))
        assertFalse(key.contentEquals(loginKey("secret", "other")))
        assertFalse(key.contentEquals(loginKey("other", "token")))
        assertFalse(key.contentEquals(pairingKey("secret")))
    }

    @Test
    fun new_secrets_are_long_and_differ() {
        assertEquals(43, newLinkSecret().length)
        assertNotEquals(newLinkSecret(), newLinkSecret())
    }
}
