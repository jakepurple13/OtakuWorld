package com.programmersbox.lnreader.runtime

import kotlinx.coroutines.test.runTest
import java.nio.charset.Charset
import java.util.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** The globals and modules that the runtime supplies to plugins. */
class LnRuntimeGlobalsTest : InlinePluginTest() {
    private val requests = mutableListOf<LnRequest>()

    @Test
    fun `URL resolves relative links`() = runTest {
        assertEquals("https://a.com/b?x=1", evaluate("new URL('../b?x=1', 'https://a.com/c/d').href"))
    }

    @Test
    fun `form bodies are encoded with their content type`() = runTest {
        recordRequests()
        val rt = runtime(
            """
            var query = new URLSearchParams({ a: '1 2', b: 'é' });
            var form = new FormData();
            form.append('a', '1 2');
            return Promise.all([query, form].map(function (body) { return fetch('https://a.com', { method: 'POST', body: body }); }))
                .then(function () { return 'ok'; });
            """,
        )
        rt.parseChapter("")

        val (form, query) = requests.partition { it.contentType().startsWith("multipart/") }.let { (a, b) -> a.single() to b.single() }
        assertEquals("application/x-www-form-urlencoded;charset=UTF-8", query.contentType())
        assertEquals("a=1+2&b=%C3%A9", query.body!!.decodeToString())
        val boundary = form.contentType().substringAfter("multipart/form-data; boundary=")
        assertEquals(
            "--$boundary\r\nContent-Disposition: form-data; name=\"a\"\r\n\r\n1 2\r\n--$boundary--\r\n",
            form.body!!.decodeToString(),
        )
    }

    @Test
    fun `Buffer decodes base64`() = runTest {
        assertEquals("hi", evaluate("Buffer.from('aGk=', 'base64').toString()"))
    }

    @Test
    fun `a cloned response can be read twice`() = runTest {
        val rt = runtime(
            """
            return fetch('https://a.com').then(function (r) { return Promise.all([r.clone().text(), r.text()]); })
                .then(function (texts) { return texts.join(); });
            """,
        )
        assertEquals("https://a.com,https://a.com", rt.parseChapter(""))
    }

    @Test
    fun `fetchText decodes the charset it is given`() = runTest {
        fetcher = LnFetcher { LnResponse(200, "", it.url, emptyList(), "中文".toByteArray(Charset.forName("GBK"))) }
        fun fetchText(charset: String) = runtime("return require('@libs/fetch').fetchText('https://a.com', {}, '$charset');")

        assertEquals("中文", fetchText("gbk").parseChapter(""))
        // As in LNReader, any failure is an empty text.
        assertEquals("", fetchText("no such charset").parseChapter(""))
    }

    @Test
    fun `charset labels mean what they mean in a browser`() = runTest {
        // Each text has characters that the charset Java knows by that name lacks.
        mapOf(
            "gb2312" to ("朱镕基" to "GBK"),
            " GB2312 " to ("朱镕基" to "GBK"),
            "iso-8859-1" to ("“é”" to "windows-1252"),
            "latin1" to ("€" to "windows-1252"),
            "shift_jis" to ("①" to "windows-31j"),
            "euc-kr" to ("똠방" to "x-windows-949"),
            "big5" to ("著者" to "Big5"),
            "windows-1251" to ("Глава" to "windows-1251"),
            "utf8" to ("中" to "UTF-8"),
        ).forEach { (label, sample) ->
            val (text, charset) = sample
            fetcher = LnFetcher { LnResponse(200, "", it.url, emptyList(), text.toByteArray(Charset.forName(charset))) }
            assertEquals(text, runtime("return require('@libs/fetch').fetchText('https://a.com', {}, '$label');").parseChapter(""), label)
        }
    }

    @Test
    fun `aes decrypts a known vector`() = runTest {
        // Test case 2 of the GCM specification: key, nonce and text are all zero.
        val sealed = "0388dace60b6a392f328c2b971b2fe78ab6e47d42cec13bdf53a67b21257bddf"
        assertEquals(
            "0".repeat(32),
            evaluate(
                "Buffer.from(require('@libs/aes').gcm(new Uint8Array(16), new Uint8Array(12))" +
                    ".decrypt(new Uint8Array(Buffer.from('$sealed', 'hex')))).toString('hex')",
            ),
        )
    }

    @Test
    fun `written dates are parsed as local time`() = runTest {
        val dates = mapOf(
            "January 2, 2024" to "2024-0-2 0:0:0",
            "Jan 2, 2024" to "2024-0-2 0:0:0",
            " jan  2, 2024 " to "2024-0-2 0:0:0",
            "2 January 2024" to "2024-0-2 0:0:0",
            "2 Jan 2024" to "2024-0-2 0:0:0",
            "January 2, 2024 3:04 PM" to "2024-0-2 15:4:0",
            "Jan 2, 2024 12:04 am" to "2024-0-2 0:4:0",
            "2 January 2024 15:04" to "2024-0-2 15:4:0",
            "2 Dec 2024 12:04:05 PM" to "2024-11-2 12:4:5",
            "01/02/2024" to "2024-0-2 0:0:0",
            "12/31/2024" to "2024-11-31 0:0:0",
            "2024/01/02" to "2024-0-2 0:0:0",
        )
        dates.forEach { (text, expected) ->
            val fields = "d.getFullYear() + '-' + d.getMonth() + '-' + d.getDate() + ' ' + " +
                "d.getHours() + ':' + d.getMinutes() + ':' + d.getSeconds()"
            assertEquals(expected, evaluate("(function (d) { return $fields; })(new Date('$text'))"), text)
            assertEquals("true", evaluate("Date.parse('$text') === new Date('$text').getTime()"), text)
        }
    }

    @Test
    fun `RFC 2822 dates keep their zone`() = runTest {
        val dates = mapOf(
            "Tue, 02 Jan 2024 03:04:05 GMT" to "2024-01-02T03:04:05.000Z",
            "Tue, 2 Jan 2024 03:04 +0130" to "2024-01-02T01:34:00.000Z",
            "2 Jan 2024 03:04:05 -0700" to "2024-01-02T10:04:05.000Z",
        )
        dates.forEach { (text, expected) -> assertEquals(expected, evaluate("new Date('$text').toISOString()"), text) }
    }

    @Test
    fun `other text stays an invalid date`() = runTest {
        listOf(
            "", "foo", "1 day ago", "Jan 2", "Foo 2, 2024", "Janu 2, 2024", "February 30, 2024", "13/01/2024", "2024/13/01",
            "Jan 2, 2024 25:00", "Jan 2, 2024 13:00 PM", "Jan 2, 2024 3 PM", "Jan 2, 2024 and more",
        ).forEach { assertEquals("NaN", evaluate("new Date('$it').getTime()"), it) }
    }

    @Test
    fun `Date is otherwise unchanged`() = runTest {
        val checks = listOf(
            "new Date('Jan 2, 2024') instanceof Date",
            "new Date().constructor === Date",
            "Math.abs(Date.now() - new Date().getTime()) < 1000",
            "Date.UTC(2024, 0, 2) === 1704153600000",
            "new Date(1704153600000).toISOString() === '2024-01-02T00:00:00.000Z'",
            "new Date(new Date(5)).getTime() === 5",
            "new Date(2024, 0, 2).getDate() === 2",
            "typeof Date() === 'string'",
            "new Date('2024-01-02T03:04:05Z').getTime() === 1704164645000",
            "require('dayjs')('January 2, 2024').format('YYYY-MM-DD') === '2024-01-02'",
            "require('dayjs')('2024-01-02').add(1, 'day').format('YYYY-MM-DD') === '2024-01-03'",
        )
        checks.forEach { assertEquals("true", evaluate(it), it) }
    }

    @Test
    fun `an invalid date from a plugin becomes null`() = runTest {
        val rt = plugin(
            """
            exports.default = { parseNovel: function () { return Promise.resolve({ chapters: [
                { path: 'a', releaseTime: new Date('foo') }, { path: 'b', releaseTime: new Date(0) }
            ] }); } };
            """,
        )
        assertEquals(listOf(null, "1970-01-01T00:00:00.000Z"), rt.parseNovel("").chapters.map { it.releaseTime })
    }

    @Test
    fun `Intl gives the time zone of the host`() = runTest {
        val expected = TimeZone.getDefault().id
        assertEquals(expected, evaluate("Intl.DateTimeFormat().resolvedOptions().timeZone"))
        assertEquals(expected, evaluate("new Intl.DateTimeFormat('en').resolvedOptions().timeZone"))
    }

    @Test
    fun `an expired storage value is gone`() = runTest {
        assertEquals("undefined", evaluate("(function (s) { s.set('k', 1, Date.now() - 1); return s.get('k'); })(require('@libs/storage').storage)"))
    }

    @Test
    fun `stored text has the shape LNReader uses`() = runTest {
        evaluate("require('@libs/storage').storage.set('k', [1], 5)")
        val stored = storage.values.getValue("k")
        assertTrue(Regex("""\{"created":"\d{4}-\d\d-\d\dT[\d:.]+Z","value":\[1],"expires":5}""").matches(stored), stored)
    }

    @Test
    fun `checkResponse explains a Cloudflare block`() = runTest {
        fetcher = LnFetcher { LnResponse(403, "", it.url, emptyList(), ByteArray(0)) }
        val rt = runtime("return fetch('https://a.com').then(require('@libs/pluginError').checkResponse);")
        val error = assertFailsWith<LnPluginException> { rt.parseChapter("") }
        assertEquals("Cloudflare is blocking requests. Try again later.", error.message)
    }

    @Test
    fun `unsupported fetches say so`() = runTest {
        listOf("fetchProto", "fetchViaWebview").forEach {
            val error = assertFailsWith<LnPluginException> { runtime("return require('@libs/fetch').$it({}, '');").parseChapter("") }
            assertTrue("not supported" in error.message!!, error.message)
        }
    }

    private suspend fun evaluate(expression: String): String = runtime("return Promise.resolve(String($expression));").parseChapter("")

    private fun recordRequests() {
        fetcher = LnFetcher {
            synchronized(requests) { requests += it }
            LnResponse(200, "", it.url, emptyList(), ByteArray(0))
        }
    }

    private fun LnRequest.contentType() = headers.getValue("Content-Type")
}
