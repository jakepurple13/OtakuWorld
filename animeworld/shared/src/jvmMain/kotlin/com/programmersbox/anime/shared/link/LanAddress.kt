package com.programmersbox.anime.shared.link

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.SocketException
import kotlin.time.Duration.Companion.seconds

private val LOOK_AGAIN = 5.seconds

/** VPNs, and networks that only exist between this computer and its virtual ones. Also bridge0, which joins the ports of a Mac. */
private val SkippedNames = listOf(
    "utun", "tun", "tap", "ppp", "wg", "ipsec", "vethernet", "docker", "vboxnet", "vmnet", "bridge", "br-", "veth", "virbr",
    "zt", "feth", "podman", "lxcbr", "lxdbr", "cni",
)

/**
 * On Windows only the longer name tells what it is, in the language of Windows. This also skips the external switch of
 * Hyper-V, which has the computer's address in the local network: it looks the same as the internal ones.
 */
private val SkippedDescriptions = listOf("virtu", "hyper-v", "vpn", "tap-windows", "wintun", "wireguard", "tunnel")

/** An address and how many of its bits are the network's. */
internal data class NetAddress(val address: InetAddress, val prefix: Int)

/** What counts of a [NetworkInterface]. */
internal data class NetInterface(
    val name: String,
    val displayName: String,
    val addresses: List<NetAddress>,
    val isUp: Boolean,
    val isLoopback: Boolean,
    val isPointToPoint: Boolean,
)

private fun NetInterface.canHaveTvs() = isUp && !isLoopback && !isPointToPoint &&
    SkippedNames.none { name.startsWith(it, ignoreCase = true) } &&
    SkippedDescriptions.none { displayName.contains(it, ignoreCase = true) }

private fun List<NetInterface>.lanAddresses(): List<NetAddress> =
    filter { it.canHaveTvs() }.flatMap { it.addresses }.filter { it.address is Inet4Address && it.address.isSiteLocalAddress }

internal fun List<NetInterface>.reachable(): List<InetAddress> = lanAddresses().map { it.address }

/** The address in the smallest network that [tv] is in too, otherwise the first one. */
internal fun List<NetInterface>.addressFor(tv: String?): String? {
    val addresses = lanAddresses()
    val tvAddress = tv?.takeIf(ipv4::matches)?.let(InetAddress::getByName)
    val ofTheTv = tvAddress?.let { addresses.filter { own -> own.isInNetworkOf(it) }.maxByOrNull { own -> own.prefix } }
    return (ofTheTv ?: addresses.firstOrNull())?.address?.hostAddress
}

private fun NetAddress.isInNetworkOf(other: InetAddress): Boolean {
    fun InetAddress.bits() = address.fold(0L) { bits, byte -> bits shl 8 or (byte.toLong() and 0xFF) }
    return address.bits() shr (32 - prefix) == other.bits() shr (32 - prefix)
}

private fun netInterfaces(): List<NetInterface> = try {
    NetworkInterface.getNetworkInterfaces()?.toList().orEmpty().mapNotNull {
        try {
            NetInterface(
                name = it.name,
                displayName = it.displayName.orEmpty(),
                addresses = it.interfaceAddresses.map { own -> NetAddress(own.address, own.networkPrefixLength.toInt()) },
                isUp = it.isUp,
                isLoopback = it.isLoopback,
                isPointToPoint = it.isPointToPoint,
            )
        } catch (_: SocketException) {
            // It went away meanwhile
            null
        }
    }
} catch (_: SocketException) {
    emptyList()
}

/** The private IPv4 addresses of this computer that a TV can reach. Again every 5 s while collected, and only when they change. */
fun lanAddresses(): Flow<List<InetAddress>> = flow {
    while (true) {
        emit(netInterfaces().reachable())
        delay(LOOK_AGAIN)
    }
}.distinctUntilChanged().flowOn(Dispatchers.IO)

/**
 * This computer's address in the network of [tv], or its first one if [tv] is somewhere else. Null without a local network.
 * Not for the main thread: Windows can take a while to list its networks.
 */
fun lanAddressFor(tv: String?): String? = netInterfaces().addressFor(tv)
