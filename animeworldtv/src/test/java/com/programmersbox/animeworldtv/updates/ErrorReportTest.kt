package com.programmersbox.animeworldtv.updates

import com.programmersbox.animeworldtv.ui.fitsInQr
import com.programmersbox.kmpuiviews.domain.updatecheck.FailureKind
import com.programmersbox.kmpuiviews.domain.updatecheck.ItemFailure
import org.junit.Assert.assertEquals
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
            Kitsune TV: HTTP 404 (IOException)
            - Ember
            - Lantern
            Hoshi Stream
            - Harbor: No response (TimeoutException)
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

    // An extension or a library writes them, so anything can be in there
    @Test
    fun no_message_is_in_the_report() {
        listOf(
            "failed to connect to hoshi.example/2001:db8::17 (port 443) from /2001:db8:85a3::8a2e:370:7334 (port 40122) after 10000ms",
            "GET https://hoshi.example/v/k7Qx9/master.m3u8 failed",
            "https://someone:pa/ss?word@hoshi.example/ is gone",
            "Failed to connect to /192.168.1.7:80",
            "No account for someone@mail.example",
            "Unexpected header Cookie: a=SECRET",
            "null",
            "one line\nand another: SECRET",
        ).forEach { message ->
            val detail = "ConnectException: $message\nat a.B.c(D.kt:1)"
            val report = errorsForPhone("Checked", listOf(source("Hoshi Stream", detail, title("Harbor", detail)), source("Kitsune TV", null, title("Ember", detail))))
            assertEquals(
                """
                Checked
                Hoshi Stream: HTTP 404 (ConnectException)
                - Harbor: No response (ConnectException)
                Kitsune TV
                - Ember: No response (ConnectException)
                """.trimIndent(),
                report.text,
            )
        }
    }

    @Test
    fun only_a_name_of_a_class_is_added() {
        listOf("", "SECRET", "a SECRET: b", "https://SECRET", "a.SECRET: b", "SECRET\nb: c", ": SECRET", "null: SECRET", "sécret: b").forEach {
            assertEquals("Checked\nHoshi: HTTP 404", errorsForPhone("Checked", listOf(source("Hoshi", it))).text)
        }
        assertEquals("Checked\nHoshi: HTTP 404 (Http_Error\$1)", errorsForPhone("Checked", listOf(source("Hoshi", "Http_Error\$1: SECRET"))).text)
    }
}
