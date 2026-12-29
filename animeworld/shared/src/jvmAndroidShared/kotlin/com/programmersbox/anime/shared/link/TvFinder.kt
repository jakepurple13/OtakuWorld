package com.programmersbox.anime.shared.link

import kotlinx.coroutines.flow.Flow
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.UnknownHostException

/** A TV on the local network whose app is open. Anybody can claim to be one: only the login proves it. */
data class OpenTv(val deviceId: String, val name: String, val address: String, val port: Int)

private const val MAX_TV_NAME = 40
private val NotInNames = setOf(CharCategory.FORMAT, CharCategory.LINE_SEPARATOR, CharCategory.PARAGRAPH_SEPARATOR)

/** On one line, not too long, and without format characters: some of them turn around the text that follows. */
internal fun cleanTvName(name: String) = cleanDeviceName(name).ifEmpty { "TV" }

internal fun cleanDeviceName(name: String) =
    name.filterNot { it.isISOControl() || it.category in NotInNames }.trim().take(MAX_TV_NAME)
        // The cut can go through the middle of an emoji
        .dropLastWhile(Char::isHighSurrogate)

/** Whether its ID and port can be those of a TV. Says nothing about the address. */
internal fun OpenTv.isWellFormed() = linkIds.matches(deviceId) && port in 1..65535

interface TvFinder {
    /** Searches while it is collected. Completes if searching isn't possible now. */
    val open: Flow<List<OpenTv>>
}

private const val BYTE = """(25[0-5]|2[0-4]\d|1\d\d|[1-9]?\d)"""
internal val ipv4 = Regex("""$BYTE(\.$BYTE){3}""")
private val ipv4AtTheEnd = Regex("""(?<=:)$BYTE(\.$BYTE){3}$""")
private val ipv6Group = Regex("[0-9A-Fa-f]{1,4}")

/** Strict, because Android asks the DNS server about everything that it can't read as an address. */
internal fun isIpAddress(text: String): Boolean {
    if (ipv4.matches(text)) return true
    if ('%' in text) {
        val network = text.substringAfter('%')
        if (NetworkInterface.getNetworkInterfaces()?.asSequence().orEmpty().none { it.name == network || "${it.index}" == network }) return false
    }
    val halves = text.substringBefore('%').replace(ipv4AtTheEnd, "0:0").split("::")
    val groups = halves.filter(String::isNotEmpty).flatMap { it.split(':') }
    val isLongEnough = if (halves.size == 1) groups.size == 8 else halves.size == 2 && groups.size < 8
    return isLongEnough && groups.all(ipv6Group::matches)
}

/**
 * [text] if it is an IP address that only exists in a local network: a private or a link-local one. Null for anything else,
 * names included, so that nothing is ever looked up.
 */
internal fun localAddress(text: String): String? {
    if (!isIpAddress(text)) return null
    val address = try {
        InetAddress.getByName(text)
    } catch (_: UnknownHostException) {
        return null
    }
    val isLocal = when (address) {
        is Inet4Address -> address.isSiteLocalAddress || address.isLinkLocalAddress
        // fc00::/7 are the private ones
        is Inet6Address -> address.isLinkLocalAddress || address.address[0].toInt() and 0xFE == 0xFC
        else -> false
    }
    return if (isLocal) address.hostAddress else null
}
