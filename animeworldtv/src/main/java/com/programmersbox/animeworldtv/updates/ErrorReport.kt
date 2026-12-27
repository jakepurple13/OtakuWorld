package com.programmersbox.animeworldtv.updates

import com.programmersbox.animeworldtv.details.onOneLine
import com.programmersbox.animeworldtv.ui.QrChoice
import com.programmersbox.animeworldtv.ui.cutForQr
import com.programmersbox.animeworldtv.ui.fitsInQr
import com.programmersbox.animeworldtv.ui.textForPhone

/** The code with what went wrong in a check. [headline] is its first line. */
internal fun errorsForPhone(headline: String, sources: List<SourceErrors>): QrChoice {
    val text = buildList {
        add(headline)
        sources.forEach { source ->
            // A source with a detail failed as a whole, and its titles say nothing else
            add(if (source.detail == null) source.name else "${source.name}: ${source.reason}${exceptionIn(source.detail)}")
            source.titles.forEach { (item, message) ->
                val title = item.title.onOneLine()
                add(if (item.sourceFailed) "- $title" else "- $title: $message${exceptionIn(item.detail)}")
            }
        }
    }.joinToString("\n")
    return textForPhone("Errors", text, cutLinesForQr(text))
}

/** As [cutForQr], but only ever leaves out whole lines. */
internal fun cutLinesForQr(text: String): String =
    if (fitsInQr(text)) text else cutForQr(text).substringBeforeLast("\n", missingDelimiterValue = "") + "\n…"

private val ClassName = Regex("[A-Za-z0-9_$]+")

/**
 * " (IOException)" for a [detail] of "IOException: message", or nothing. Never the message: an extension or a library wrote
 * it, so it can have addresses, tokens and names in it.
 */
private fun exceptionIn(detail: String): String {
    val name = detail.substringBefore(": ", missingDelimiterValue = "")
    // An exception without a name of its own is "null"
    return if (name != "null" && ClassName.matches(name)) " ($name)" else ""
}
