package com.programmersbox.lnreader

/**
 * The links that the app saves and opens. Plugins address novels and chapters by a path, so a link is the web address
 * with that path in its fragment: `https://site.com/novel/foo#lnr=novel%2Ffoo`.
 */
object LnUrl {
    private const val MARKER = "#lnr="
    private val WEB_ADDRESS = Regex("^https?://[^/?#\\s]", RegexOption.IGNORE_CASE)

    /** [resolved] is the plugin's own web address for [path]. Anything that is not http or https is not used. */
    fun build(site: String, path: String, resolved: String?): String {
        val address = listOfNotNull(resolved?.trim(), path, "${site.trimEnd('/')}/${path.trimStart('/')}")
            .firstOrNull(::isWebAddress)
            .orEmpty()
        return address.substringBefore('#').encode { it <= ' '.code || it == 0x7F } + MARKER + path.encode { !isUnreserved(it) }
    }

    /** The path in [url]. Without a readable one, it is the part after [site], or all of [url] on another site. */
    fun pathOf(url: String, site: String): String {
        savedPath(url)?.let { return it }
        val address = url.substringBefore(MARKER)
        if (site.isEmpty() || !address.startsWith(site)) return address
        val path = address.substring(site.length)
        // https://site.community is not a page of https://site.com.
        return if (site.endsWith('/') || path.isEmpty() || path[0] in "/?#") path else address
    }

    /** The path in the fragment of [url], or null when there is none that can be read. */
    internal fun savedPath(url: String): String? {
        val encoded = url.substringAfter(MARKER, "").encodeToByteArray()
        if (encoded.isEmpty()) return null
        val decoded = ByteArray(encoded.size)
        var length = 0
        var i = 0
        while (i < encoded.size) {
            if (encoded[i] == '%'.code.toByte()) {
                val high = encoded.hexDigit(i + 1) ?: return null
                val low = encoded.hexDigit(i + 2) ?: return null
                decoded[length++] = (high * 16 + low).toByte()
                i += 3
            } else {
                decoded[length++] = encoded[i++]
            }
        }
        return try {
            decoded.decodeToString(0, length, throwOnInvalidSequence = true)
        } catch (_: CharacterCodingException) {
            null
        }
    }

    internal fun isWebAddress(url: String): Boolean = WEB_ADDRESS.containsMatchIn(url)

    private fun ByteArray.hexDigit(index: Int): Int? = getOrNull(index)?.toInt()?.toChar()?.digitToIntOrNull(16)

    private fun isUnreserved(byte: Int): Boolean =
        byte.toChar().let { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it in "-._~" }

    /** Percent-encodes the UTF-8 bytes (0 to 255) that [mustEncode] picks. It has to pick all or none above 127. */
    private inline fun String.encode(mustEncode: (byte: Int) -> Boolean): String {
        val bytes = encodeToByteArray()
        val encoded = StringBuilder(bytes.size)
        var kept = 0
        bytes.forEachIndexed { i, byte ->
            val value = byte.toInt() and 0xFF
            if (mustEncode(value)) {
                encoded.append(bytes.decodeToString(kept, i))
                encoded.append('%').append(value.toString(16).uppercase().padStart(2, '0'))
                kept = i + 1
            }
        }
        return encoded.append(bytes.decodeToString(kept, bytes.size)).toString()
    }
}
