package com.programmersbox.animeworldtv.updates

import com.programmersbox.animeworldtv.ui.fitsInQr
import com.programmersbox.kmpuiviews.domain.updatecheck.FailureKind
import com.programmersbox.kmpuiviews.domain.updatecheck.ItemFailure
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ErrorReportTest {

    private fun source(name: String, detail: String?, vararg titles: Pair<ItemFailure, String>) =
        SourceErrors(name, name, "HTTP 404", detail, titles.toList())

    private fun title(title: String, detail: String = "", sourceFailed: Boolean = false) =
        ItemFailure("https://x.example/$title?token=1", title, "https://x.example/i", "x", FailureKind.Http, 404, detail, sourceFailed) to "No response"

    @Test
    fun the_error_report() {
        val report = errorsForPhone(
            "38 of 42 favorites were checked",
            listOf(
                source("Kitsune TV", "IOException: HTTP 404\nat a.B.c(D.kt:1)", title("Ember", sourceFailed = true), title("Lantern", sourceFailed = true)),
                source("Hoshi Stream", null, title("Harbor", "TimeoutException: https://hoshi.example/h?key=1 is slow\nat a.B.c(D.kt:1)"), title("Two\nlines")),
            ),
        )
        assertEquals(
            """
            38 of 42 favorites were checked
            Kitsune TV: HTTP 404
              IOException: HTTP 404
            - Ember
            - Lantern
            Hoshi Stream
            - Harbor: No response
              TimeoutException: https://hoshi.example/h is slow
            - Two lines: No response
            """.trimIndent(),
            report.text,
        )
        assertEquals("Scan with any camera", report.hint)
    }

    @Test
    fun a_long_report_is_cut_on_a_whole_line() {
        val titles = List(200) { title("Title number $it") }
        val report = errorsForPhone("Checked", listOf(source("Hoshi Stream", null, *titles.toTypedArray())))
        val lines = report.text.lines()
        assertTrue(fitsInQr(report.text) && report.text.length in 1_100..1_200)
        assertEquals("…", lines.last())
        assertEquals(List(lines.size - 3) { "- Title number $it: No response" }, lines.drop(2).dropLast(1))
        assertEquals("Scan with any camera. The end is cut off.", report.hint)

        assertTrue(fitsInQr(cutLinesForQr("灯籠の名前\n".repeat(500))))
        assertEquals("a\nb", cutLinesForQr("a\nb"))
    }

    @Test
    fun errors_hold_nothing_private() {
        mapOf(
            "IOException: GET https://user:pass@a.example/v/1?token=SECRET&x=1#SECRET failed" to "IOException: GET https://a.example/v/1 failed",
            "IOException: https://a.example/p/https%3A%2F%2Fb.example%3Fsig%3DSECRET" to "IOException: https://a.example/p/https%3A%2F%2Fb.example",
            "FileNotFoundException: /data/user/0/SECRET app/files/x.db: open failed: ENOENT" to "FileNotFoundException: …: open failed: ENOENT",
            "IOException: file:///storage/SECRET/x.mp4 is gone" to "IOException: … is gone",
            "IOException: Unexpected header Cookie: a=SECRET; b=SECRET" to "IOException: Unexpected header …",
            "IOException: Authorization: Bearer SECRET" to "IOException: …",
            "InvalidTokenException: got {\"access_token\": \"SECRET\"}" to "InvalidTokenException: got {\"…",
            "IOException: cf_clearance=SECRET was refused" to "IOException: … was refused",
            "IOException: refused 0123456789abcdef0123456789abcdef" to "IOException: refused …",
            "ConnectException: Failed to connect to /192.168.1.7:80" to "ConnectException: Failed to connect to …:80",
            "ClientRequestException: Client request(GET https://a.example/x?a=SECRET) invalid: 404. Text: \"<html>SECRET\"" to
                "ClientRequestException: Client request(GET https://a.example/x) invalid: 404. …",
            "SerializationException: Unexpected JSON token at offset 4: Expected a string\nJSON input: SECRET" to
                "SerializationException: Unexpected JSON token at offset 4: Expected a string",
            "NullPointerException: null\nat a.B.c(SECRET.kt:1)" to "NullPointerException",
            "" to "",
        ).forEach { (detail, clean) ->
            assertEquals(clean, cleanError(detail))
            assertFalse("SECRET" in cleanError(detail))
        }
        assertTrue(cleanError("IOException: " + "word ".repeat(200)).length <= 200)
    }
}
