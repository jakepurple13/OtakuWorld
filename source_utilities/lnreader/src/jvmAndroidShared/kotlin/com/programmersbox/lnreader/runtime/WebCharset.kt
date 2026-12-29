package com.programmersbox.lnreader.runtime

import java.nio.charset.Charset

/** Labels that browsers read as a larger charset than the one Java has by that name (WHATWG Encoding Standard). */
private val WEB_CHARSETS = listOf(
    "GB18030" to listOf("gb2312", "gb_2312", "gb_2312-80", "csgb2312", "chinese", "x-gbk", "gbk"),
    "windows-1252" to listOf("iso-8859-1", "iso8859-1", "iso_8859-1", "latin1", "l1", "ascii", "us-ascii"),
    "windows-1254" to listOf("iso-8859-9", "iso8859-9", "iso_8859-9", "latin5", "l5"),
    "windows-31j" to listOf("shift_jis", "shift-jis", "sjis", "x-sjis", "ms_kanji"),
    "windows-949" to listOf("euc-kr", "ks_c_5601-1987", "ksc5601", "korean"),
    "Big5-HKSCS" to listOf("big5", "big5-hkscs", "cn-big5", "x-x-big5"),
).flatMap { (charset, labels) -> labels.map { it to charset } }.toMap()

/**
 * The charset a browser uses for [label], or the closest one that this platform has. Throws an
 * [IllegalArgumentException] when no browser knows the label.
 */
internal fun webCharset(label: String, forName: (String) -> Charset = Charset::forName): Charset {
    val name = label.trim()
    val larger = WEB_CHARSETS[name.lowercase()] ?: return forName(name)
    return listOf(larger, name).firstNotNullOfOrNull { charset ->
        try {
            forName(charset)
        } catch (_: IllegalArgumentException) {
            null
        }
    } ?: Charsets.UTF_8
}
