package com.programmersbox.lnreader.runtime

import java.nio.charset.Charset
import java.nio.charset.UnsupportedCharsetException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class WebCharsetTest {
    /** A platform without [missing]. */
    private fun without(vararg missing: String): (String) -> Charset =
        { if (it.lowercase() in missing) throw UnsupportedCharsetException(it) else Charset.forName(it) }

    @Test
    fun `a label gives the charset that browsers use`() {
        assertEquals("GB18030", webCharset(" GBK ").name())
        assertEquals("windows-1252", webCharset("latin1").name())
    }

    @Test
    fun `a missing charset is replaced by the one with the label, or else by UTF-8`() {
        assertEquals("EUC-KR", webCharset("euc-kr", without("windows-949")).name())
        assertEquals(Charsets.UTF_8, webCharset("euc-kr", without("windows-949", "euc-kr")))
        // Not a name that Java allows
        assertEquals(Charsets.UTF_8, webCharset("x-x-big5", without("big5-hkscs")))
    }

    @Test
    fun `a label that no browser knows fails`() {
        assertFailsWith<IllegalArgumentException> { webCharset("nonsense") }
    }
}
