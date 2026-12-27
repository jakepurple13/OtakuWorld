package com.programmersbox.animeworldtv.updates

import com.programmersbox.animeworldtv.details.onOneLine
import com.programmersbox.animeworldtv.ui.QrChoice
import com.programmersbox.animeworldtv.ui.cutForQr
import com.programmersbox.animeworldtv.ui.fitsInQr
import com.programmersbox.animeworldtv.ui.textForPhone

private const val MAX_ERROR = 200

/** An extension can put a whole page into its message. */
private const val MAX_READ = 500

/** The code with what went wrong in a check. [headline] is its first line. */
internal fun errorsForPhone(headline: String, sources: List<SourceErrors>): QrChoice {
    val text = buildList {
        add(headline)
        sources.forEach { source ->
            // A source with a detail failed as a whole, and its titles say nothing else
            add(if (source.detail == null) source.name else "${source.name}: ${source.reason}")
            source.detail?.let(::addError)
            source.titles.forEach { (item, message) ->
                val title = item.title.onOneLine()
                add(if (item.sourceFailed) "- $title" else "- $title: $message")
                addError(item.detail)
            }
        }
    }.joinToString("\n")
    return textForPhone("Errors", text, cutLinesForQr(text))
}

private fun MutableList<String>.addError(detail: String) {
    val error = cleanError(detail)
    if (error.isNotEmpty()) add("  $error")
}

/** As [cutForQr], but only ever leaves out whole lines. */
internal fun cutLinesForQr(text: String): String =
    if (fitsInQr(text)) text else cutForQr(text).substringBeforeLast("\n", missingDelimiterValue = "") + "\n…"

/** An address, or else a path up to the next colon or quote, because it can have spaces. */
private val AddressOrPath = Regex("""[a-z][a-z0-9+.-]*://[^\s"'<>()]+|(?<!\w)/[^\s:'"][^:'"]*""", RegexOption.IGNORE_CASE)
private val AfterPath = Regex("[?#;]|%3F", RegexOption.IGNORE_CASE)

/** From a header, a named secret or the body of an answer on, nothing is safe to show. */
private val Private = Regex(
    """\b(?:[\w-]*(?:token|secret|passw|signature|session|api-?_?key|csrf|credential|auth)[\w-]*["']?\s*[=:]""" +
        """|authorization|bearer|(?:set-)?cookie|text: ["'<]|json input).*""",
    RegexOption.IGNORE_CASE,
)
private val NamedValue = Regex("""[\w-]+=[^\s,;)]+""")
private val LongCode = Regex("""[\w+-]{32,}""")

/**
 * The first line of what an extension threw, as "exception: message", without what can be private in it. The message is
 * whatever the extension or a library wrote.
 */
internal fun cleanError(detail: String): String {
    val line = detail.lineSequence().first().trim().take(MAX_READ)
    val exception = line.substringBefore(": ")
    val message = line.substringAfter(": ", missingDelimiterValue = "")
        .replace(AddressOrPath) { withoutQuery(it.value) }
        .replace(Private, "…")
        .replace(NamedValue, "…")
        .replace(LongCode, "…")
    return if (message.isEmpty() || message == "null") exception.take(MAX_ERROR) else "$exception: $message".take(MAX_ERROR)
}

private fun withoutQuery(addressOrPath: String): String {
    val scheme = addressOrPath.substringBefore("://", missingDelimiterValue = "")
    if (scheme.lowercase() !in setOf("http", "https")) return "…"
    val address = addressOrPath.substringAfter("://").split(AfterPath, limit = 2).first()
    val host = address.substringBefore("/")
    return "$scheme://${host.substringAfterLast("@")}${address.removePrefix(host)}"
}
