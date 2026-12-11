package com.programmersbox.manga.pagetranslate.readers

import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

/**
 * A reader's dictionary file [name] with contents [text]: a `.json` array of strings, or a `.txt`
 * file with one entry per line. A `.txt` file may start with a BOM, use CRLF line ends, and end
 * with one newline; none of these become entries. Throws on malformed JSON.
 */
fun parseReaderDictionary(name: String, text: String): List<String> {
    val body = text.removePrefix("\uFEFF")
    if (name.endsWith(".json", ignoreCase = true)) {
        return Json.decodeFromString(ListSerializer(String.serializer()), body)
    }
    val lines = body.split("\n").map { it.removeSuffix("\r") }
    return if (lines.last().isEmpty()) lines.dropLast(1) else lines
}
