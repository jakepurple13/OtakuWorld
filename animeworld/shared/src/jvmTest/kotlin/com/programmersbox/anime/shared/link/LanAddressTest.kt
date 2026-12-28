package com.programmersbox.anime.shared.link

import java.net.InetAddress
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class LanAddressTest {

    private fun network(
        name: String,
        vararg addresses: String,
        displayName: String = name,
        isUp: Boolean = true,
        isLoopback: Boolean = false,
        isPointToPoint: Boolean = false,
    ) = NetInterface(
        name = name,
        displayName = displayName,
        addresses = addresses.map { NetAddress(InetAddress.getByName(it.substringBefore('/')), it.substringAfter('/', "24").toInt()) },
        isUp = isUp,
        isLoopback = isLoopback,
        isPointToPoint = isPointToPoint,
    )

    private fun List<NetInterface>.found() = reachable().map { it.hostAddress }

    @Test
    fun skipsVpnsAndVirtualOnes() {
        val skipped = listOf(
            "utun4", "tun0", "tap0", "ppp0", "wg0", "ipsec0", "vEthernet (WSL)", "docker0", "vboxnet0", "vmnet8", "bridge100",
            "br-3f2a", "veth12", "virbr0", "ztabc123", "feth1234", "podman0", "lxcbr0", "lxdbr0", "cni0",
        ).map { network(it, "10.8.0.2") } + listOf(
            network("lo0", "192.168.7.1", isLoopback = true),
            network("en7", "192.168.7.2", isPointToPoint = true),
            network("en8", "192.168.7.3", isUp = false),
            // Windows calls them ethernet_32775 or eth5
            network("eth5", "172.20.0.1", displayName = "Hyper-V Virtual Ethernet Adapter"),
            network("eth6", "192.168.56.1", displayName = "VirtualBox Host-Only Ethernet Adapter"),
            network("eth8", "172.20.1.1", displayName = "Virtueller Hyper-V-Ethernet-Adapter"),
            network("eth9", "172.20.2.1", displayName = "Carte Ethernet virtuelle"),
            network("eth7", "10.9.0.2", displayName = "TAP-Windows Adapter V9"),
            network("net3", "10.9.0.3", displayName = "WireGuard Tunnel"),
        )
        assertEquals(emptyList(), skipped.found())

        val real = listOf(
            network("en0", "192.168.1.5"),
            network("eth0", "172.16.0.9", displayName = "Intel(R) Ethernet Controller"),
            // The only one of a Windows that runs inside Hyper-V
            network("eth1", "192.168.3.4", displayName = "Microsoft Hyper-V Network Adapter"),
        )
        assertEquals(listOf("192.168.1.5", "172.16.0.9", "192.168.3.4"), (skipped + real).found())
    }

    @Test
    fun onlyPrivateIpv4Addresses() {
        val network = network("en0", "8.8.8.8", "fe80::1/64", "fd00::1/64", "169.254.3.4/16", "100.64.0.3/10", "192.168.1.5")
        assertEquals(listOf("192.168.1.5"), listOf(network).found())
    }

    @Test
    fun prefersTheTvsNetwork() {
        val networks = listOf(network("en0", "10.0.0.5/8"), network("en1", "192.168.1.5"), network("en2", "10.1.2.5"))
        assertEquals("192.168.1.5", networks.addressFor("192.168.1.77"))
        assertEquals("10.0.0.5", networks.addressFor("10.9.9.9"))
        // In both, and this one is closer
        assertEquals("10.1.2.5", networks.addressFor("10.1.2.77"))
    }

    @Test
    fun anotherNetworkOrNoTvGetsTheFirstAddress() {
        val networks = listOf(network("en0", "192.168.1.5"), network("en1", "192.168.2.5"))
        assertEquals("192.168.1.5", networks.addressFor("172.16.0.3"))
        assertEquals("192.168.1.5", networks.addressFor(null))
        // Nothing is looked up
        assertEquals("192.168.1.5", networks.addressFor("tv.example"))
    }

    @Test
    fun noAddressWithoutALocalNetwork() {
        assertNull(emptyList<NetInterface>().addressFor("192.168.1.77"))
        assertNull(listOf(network("utun4", "192.168.1.5"), network("en0", "8.8.8.8")).addressFor("192.168.1.77"))
    }
}
