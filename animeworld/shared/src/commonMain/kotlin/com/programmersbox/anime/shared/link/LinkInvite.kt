package com.programmersbox.anime.shared.link

/** What the TV's QR code says. */
data class LinkInvite(
    val address: String,
    val port: Int,
    val deviceId: String,
    val tvName: String,
    val code: String,
    val secret: String,
    /** The TV waits to be set up, so the phone asks at once what to send. */
    val forSetup: Boolean = false,
) {
    fun encode(): String = START + listOfNotNull(
        "v" to LINK_VERSION.toString(),
        "a" to address,
        "p" to port.toString(),
        "d" to deviceId,
        "n" to tvName,
        "c" to code,
        "s" to secret,
        // Older phones ignore it
        ("f" to "setup").takeIf { forSetup },
    ).joinToString("&") { (key, value) -> "$key=${percentEncode(value)}" }

    override fun toString() = "LinkInvite(address=$address, port=$port, deviceId=$deviceId, tvName=$tvName)"

    companion object {
        private const val START = "animeworld-tv://link?"

        /**
         * Null if [text] isn't an invite. One of another version is read if it has every part: the opening then says
         * which app to update.
         */
        fun decode(text: String): LinkInvite? {
            if (!text.startsWith(START)) return null
            val parts = text.removePrefix(START).split("&").associate { it.substringBefore("=") to it.substringAfter("=", "") }
            fun part(key: String) = parts[key]?.let(::percentDecode)?.ifEmpty { null }
            if (part("v")?.toIntOrNull() == null) return null
            return LinkInvite(
                address = part("a") ?: return null,
                port = part("p")?.toIntOrNull()?.takeIf { it in 1..65535 } ?: return null,
                deviceId = part("d") ?: return null,
                tvName = part("n") ?: return null,
                code = part("c") ?: return null,
                secret = part("s") ?: return null,
                forSetup = part("f") == "setup",
            )
        }
    }
}

private const val UNRESERVED = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-._~"

private fun percentEncode(text: String): String = buildString {
    text.encodeToByteArray().forEach { byte ->
        val char = (byte.toInt() and 0xFF).toChar()
        if (char in UNRESERVED) append(char) else append('%').append(byte.toHexString(HexFormat.UpperCase))
    }
}

/** Null if an escape is damaged, or the bytes aren't UTF-8. */
private fun percentDecode(text: String): String? = try {
    val pieces = text.split("%")
    val bytes = pieces.drop(1).fold(pieces.first().encodeToByteArray()) { bytes, piece ->
        bytes + piece.substring(0, 2).hexToByte() + piece.substring(2).encodeToByteArray()
    }
    bytes.decodeToString(throwOnInvalidSequence = true)
} catch (_: IllegalArgumentException) {
    null
} catch (_: IndexOutOfBoundsException) {
    null
} catch (_: CharacterCodingException) {
    null
}
