package com.programmersbox.anime.shared.link

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LinkInviteTest {

    private val invite = LinkInvite(
        address = "192.168.1.20",
        port = 40123,
        deviceId = "tv-1",
        tvName = "Mum & Dad's #1 TV = 100% 📺+",
        code = "482913",
        secret = "s3cret_-value",
    )

    @Test
    fun invite_round_trip() {
        val text = invite.encode()
        assertTrue(text.startsWith("animeworld-tv://link?v=1&a=192.168.1.20&p=40123&d=tv-1&n="), text)
        assertEquals(invite, LinkInvite.decode(text))
    }

    @Test
    fun a_code_can_ask_for_the_setup() {
        val forSetup = invite.copy(forSetup = true)
        assertEquals(forSetup, LinkInvite.decode(forSetup.encode()))
        // Those of older TVs say nothing about it, and older phones ignore it
        assertFalse(LinkInvite.decode(invite.encode())!!.forSetup)
        assertTrue(forSetup.encode().startsWith(invite.encode()))
    }

    @Test
    fun other_text_is_not_an_invite() {
        listOf(
            "", "hello", "https://example.com/link?v=1", "animeworld-tv://link", "animeworld-tv://link?",
            invite.encode().replace("animeworld-tv", "animeworld"),
        ).forEach { assertNull(LinkInvite.decode(it), it) }
    }

    @Test
    fun a_missing_part_is_not_an_invite() {
        val (start, query) = invite.encode().split("?")
        val parts = query.split("&")
        assertEquals(7, parts.size)
        parts.forEach { part ->
            assertNull(LinkInvite.decode("$start?" + (parts - part).joinToString("&")), "without $part")
            val empty = part.substringBefore("=") + "="
            assertNull(LinkInvite.decode("$start?" + parts.joinToString("&") { if (it == part) empty else it }), "empty $part")
        }
    }

    @Test
    fun a_wrong_port_is_not_an_invite() {
        listOf("70000", "0", "-1", "tv", "99999999999").forEach {
            assertNull(LinkInvite.decode(invite.encode().replace("p=40123", "p=$it")), it)
        }
    }

    @Test
    fun damaged_escapes_are_not_an_invite() {
        listOf("%", "%4", "%zz", "%+1", "%FF").forEach {
            assertNull(LinkInvite.decode(invite.encode().replace("d=tv-1", "d=$it")), it)
        }
    }

    /** The opening then says which app to update. */
    @Test
    fun an_invite_of_a_newer_tv_is_still_read() {
        assertEquals(invite, LinkInvite.decode(invite.encode().replace("v=1", "v=2") + "&x=new"))
    }

    @Test
    fun printing_an_invite_shows_no_secret() {
        assertFalse(invite.code in invite.toString())
        assertFalse(invite.secret in invite.toString())
    }
}
