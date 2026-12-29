package com.programmersbox.lnreader

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private const val SITE = "https://site.com/"

class LnUrlTest {
    @Test
    fun buildsTheWebAddressWithThePathInTheFragment() {
        assertEquals("https://site.com/novel/foo#lnr=novel%2Ffoo", LnUrl.build(SITE, "novel/foo", null))
        assertEquals("https://site.com/s/foo#lnr=novel%2Ffoo", LnUrl.build(SITE, "novel/foo", "https://site.com/s/foo"))
        assertEquals("https://site.com/s/foo#lnr=novel%2Ffoo", LnUrl.build(SITE, "novel/foo", "https://site.com/s/foo#top"))
    }

    @Test
    fun siteAndPathAreJoinedWithOneSlash() {
        listOf("https://site.com", "https://site.com/").forEach { site ->
            listOf("a", "/a").forEach { path ->
                assertEquals("https://site.com/a", LnUrl.build(site, path, null).substringBefore('#'))
            }
        }
    }

    @Test
    fun anAbsolutePathIsTheAddress() =
        assertEquals("http://other.com/a#lnr=http%3A%2F%2Fother.com%2Fa", LnUrl.build(SITE, "http://other.com/a", null))

    @Test
    fun onlyWebAddressesAreUsed() {
        listOf("javascript:alert(1)", "intent://x#Intent;end", "file:///etc/hosts", "/relative", "https://", "").forEach {
            assertEquals("https://site.com/a#lnr=a", LnUrl.build(SITE, "a", it), it)
        }
        assertEquals("#lnr=a", LnUrl.build("javascript:alert(1)//", "a", null))
        assertEquals("#lnr=javascript%3Aalert%281%29", LnUrl.build("", "javascript:alert(1)", null))
    }

    @Test
    fun theAddressHasNoWhitespace() =
        assertEquals("https://site.com/a%20b%0Ac#lnr=a%20b%0Ac", LnUrl.build(SITE, "a b\nc", null))

    @Test
    fun thePathIsReadBackExactly() {
        val paths = listOf(
            "novel/foo", "a#b", "a?x=1&y=2", "100%", "a%2Fb", "a b", "a+b", "小说/1", "𝒜", "/lead", "a#lnr=b", "-._~",
            "https://other.com/a?b=c#d",
        )
        paths.forEach { path ->
            assertEquals(path, LnUrl.pathOf(LnUrl.build(SITE, path, null), SITE))
            assertEquals(path, LnUrl.pathOf(LnUrl.build(SITE, path, "https://site.com/x#y"), "https://moved.com"))
        }
    }

    @Test
    fun theFragmentHasOnlyUnreservedCharacters() {
        val fragment = LnUrl.build(SITE, "小/!*'()~", null).substringAfter("#lnr=")
        assertEquals("%E5%B0%8F%2F%21%2A%27%28%29~", fragment)
    }

    @Test
    fun aPlainAddressFallsBackToThePartAfterTheSite() {
        assertEquals("novel/foo?a=1", LnUrl.pathOf("https://site.com/novel/foo?a=1", SITE))
        assertEquals("/novel/foo", LnUrl.pathOf("https://site.com/novel/foo", "https://site.com"))
        assertEquals("https://other.com/a", LnUrl.pathOf("https://other.com/a", SITE))
        assertEquals("https://site.community/a", LnUrl.pathOf("https://site.community/a", "https://site.com"))
    }

    @Test
    fun aMalformedFragmentFallsBackToo() {
        listOf("", "%", "%4", "%zz", "a%+1", "%FF", "%E5%B0").forEach {
            assertEquals("novel/foo", LnUrl.pathOf("https://site.com/novel/foo#lnr=$it", SITE), it)
        }
        assertTrue(LnUrl.pathOf("", SITE).isEmpty())
    }
}
