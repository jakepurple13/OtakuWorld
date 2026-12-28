package com.programmersbox.anime.shared.link

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assume.assumeTrue
import java.io.IOException
import java.net.DatagramPacket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.MulticastSocket
import java.net.NetworkInterface
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import javax.jmdns.JmDNS
import javax.jmdns.ServiceInfo
import javax.jmdns.impl.DNSOutgoing
import javax.jmdns.impl.JmDNSImpl
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/**
 * With the real jmDNS, but only on loopback. Other test processes and the TVs of whoever runs this may be heard too, so
 * each test only looks at the IDs that it made up.
 */
class JmdnsTvFinderTest {

    private val loopback: InetAddress = InetAddress.getByAddress("localhost", byteArrayOf(127, 0, 0, 1))
    private val patience = 30.seconds
    private val id = "test-${UUID.randomUUID()}"

    /** Some containers don't let loopback have multicast. */
    private fun needsMulticast() = assumeTrue(
        "no multicast on loopback",
        runCatching {
            val network = NetworkInterface.getByInetAddress(loopback)
            MulticastSocket(0).use { socket ->
                val group = InetSocketAddress(InetAddress.getByName("224.0.0.251"), socket.localPort)
                socket.networkInterface = network
                socket.joinGroup(group, network)
                socket.soTimeout = 2_000
                socket.send(DatagramPacket(byteArrayOf(1), 1, group))
                socket.receive(DatagramPacket(ByteArray(1), 1))
            }
        }.isSuccess,
    )

    private fun service(port: Int, name: String = "Living room $id") =
        ServiceInfo.create("_animeworld._tcp.local.", name, port, 0, 0, mapOf("id" to id, "ip" to "192.168.1.20"))

    private fun <T> withTv(use: suspend CoroutineScope.(JmDNS) -> T): T {
        needsMulticast()
        return JmDNS.create(loopback, id).use { dns -> runBlocking { withTimeout(patience * 2) { use(dns) } } }
    }

    private fun JmdnsTvFinder.mine(): Flow<List<OpenTv>> = open.map { tvs -> tvs.filter { it.deviceId == id } }

    private fun jmdnsThreads() = Thread.getAllStackTraces().keys.map { it.name }
        .filter { "JmDNS" in it || it.startsWith("SocketListener(") || it.endsWith(".recover()") }

    private suspend fun awaitNoThreads() {
        try {
            withTimeout(patience) { while (jmdnsThreads().isNotEmpty()) delay(20.milliseconds) }
        } finally {
            assertEquals(emptyList(), jmdnsThreads())
        }
    }

    @Test
    fun findsAnAnnouncedTv() = withTv { dns ->
        dns.registerService(service(4711))
        val tv = JmdnsTvFinder(flowOf(listOf(loopback))).mine().first { it.isNotEmpty() }.single()
        assertEquals(OpenTv(id, cleanTvName("Living room $id"), "192.168.1.20", 4711), tv)
    }

    @Test
    fun findsATvThatOpensLater() = withTv { dns ->
        val tvs = MutableStateFlow(emptyList<OpenTv>())
        val search = JmdnsTvFinder(flowOf(listOf(loopback))).mine().onEach { tvs.value = it }.launchIn(this)
        dns.registerService(service(4711))
        tvs.first { it.isNotEmpty() }
        search.cancelAndJoin()
    }

    @Test
    fun aTvThatLeavesIsGone() = withTv { dns ->
        dns.registerService(service(4711))
        val tvs = MutableStateFlow<List<OpenTv>?>(null)
        val search = JmdnsTvFinder(flowOf(listOf(loopback))).mine().onEach { tvs.value = it }.launchIn(this)
        tvs.first { !it.isNullOrEmpty() }
        dns.unregisterAllServices()
        tvs.first { it!!.isEmpty() }
        search.cancelAndJoin()
    }

    /** The TV app gets another port each time it comes to the front. The listeners of jmDNS don't tell. */
    @Test
    fun aTvThatOpensAgainHasItsNewPort() = withTv { dns ->
        dns.registerService(service(4711))
        val tvs = MutableStateFlow(emptyList<OpenTv>())
        val search = JmdnsTvFinder(flowOf(listOf(loopback))).mine().onEach { tvs.value = it }.launchIn(this)
        tvs.first { it.singleOrNull()?.port == 4711 }
        dns.unregisterAllServices()
        dns.registerService(service(4712))
        tvs.first { it.singleOrNull()?.port == 4712 }
        search.cancelAndJoin()
    }

    @Test
    fun oneTvOnTwoNetworksIsOne() = withTv { dns ->
        dns.registerService(service(4711))
        val tvs = MutableStateFlow(emptyList<OpenTv>())
        // Both get the same announcement
        val search = JmdnsTvFinder(flowOf(listOf(loopback, loopback))).mine().onEach { tvs.value = it }.launchIn(this)
        tvs.first { it.isNotEmpty() }
        delay(2.seconds)
        assertEquals(1, tvs.value.size)
        search.cancelAndJoin()
    }

    @Test
    fun startsAgainOnANewAddress() = withTv { dns ->
        dns.registerService(service(4711))
        val addresses = MutableStateFlow(emptyList<InetAddress>())
        val tvs = MutableStateFlow<List<OpenTv>?>(null)
        val search = JmdnsTvFinder(addresses).mine().onEach { tvs.value = it }.launchIn(this)
        assertEquals(emptyList(), tvs.first { it != null })
        repeat(2) {
            addresses.value = listOf(loopback)
            tvs.first { !it.isNullOrEmpty() }
            addresses.value = emptyList()
            tvs.first { it!!.isEmpty() }
        }
        search.cancelAndJoin()
    }

    /** As on macOS before the user has allowed the local network: nothing can be sent. */
    @Test
    fun startsAgainAfterAnError() = withTv { dns ->
        dns.registerService(service(4711))
        val searches = AtomicInteger()
        val finder = JmdnsTvFinder(flowOf(listOf(loopback))) { address ->
            when (searches.incrementAndGet()) {
                1 -> throw IOException("No network")
                2 -> MuteJmdns(address)
                else -> JmDNSImpl(address, "test-finder")
            }
        }
        assertEquals(id, finder.mine().first { it.isNotEmpty() }.single().deviceId)
        assertEquals(3, searches.get())
        awaitNoOtherThreadsThan(dns)
    }

    private suspend fun awaitNoOtherThreadsThan(dns: JmDNS) {
        dns.close()
        awaitNoThreads()
    }

    @Test
    fun endsWhenNobodyCollects() = runBlocking {
        needsMulticast()
        awaitNoThreads()
        val hasStarted = MutableStateFlow(false)
        val search = JmdnsTvFinder(flowOf(listOf(loopback))) { address ->
            JmDNSImpl(address, "test-finder").also { hasStarted.value = true }
        }.open.launchIn(CoroutineScope(Dispatchers.Default))
        withTimeout(patience) { hasStarted.first { it } }
        // jmDNS itself takes two seconds to close
        withTimeout(1.5.seconds) { search.cancelAndJoin() }
        awaitNoThreads()
    }

    @Test
    fun endsWhileJmdnsRecovers() = runBlocking {
        needsMulticast()
        awaitNoThreads()
        val dns = JmDNSImpl(loopback, "test-recovers")
        dns.recover()
        dns.end()
        awaitNoThreads()

        // This one can never recover
        val mute = MuteJmdns(loopback)
        mute.recover()
        mute.end()
        awaitNoThreads()
    }

    private class MuteJmdns(address: InetAddress) : JmDNSImpl(address, "test-mute") {
        override fun send(out: DNSOutgoing) = throw IOException("No route to host")
    }

    private fun announced(
        id: String? = "tv1", ip: String? = null, vararg addresses: String, port: Int = 4711, name: String = "Living room",
    ) = announcedTv(name, id, ip, addresses.map(InetAddress::getByName), port)

    @Test
    fun takesTheAddressWhereTheTvListens() {
        assertEquals("192.168.1.20", announced(ip = "192.168.1.20", addresses = arrayOf("10.0.0.3"))?.address)
        assertEquals("10.0.0.3", announced(addresses = arrayOf("8.8.8.8", "10.0.0.3"))?.address)
        assertEquals("10.0.0.3", announced(ip = "tv.example", addresses = arrayOf("10.0.0.3"))?.address)
        assertEquals("10.0.0.3", announced(ip = "8.8.8.8", addresses = arrayOf("10.0.0.3"))?.address)
    }

    @Test
    fun ignoresWhatCannotBeATv() {
        assertNull(announced(ip = "8.8.8.8"))
        assertNull(announced(ip = "127.0.0.1", addresses = arrayOf("127.0.0.1", "8.8.8.8")))
        assertNull(announced(id = null, ip = "192.168.1.20"))
        assertNull(announced(id = "", ip = "192.168.1.20"))
        assertNull(announced(id = "x".repeat(65), ip = "192.168.1.20"))
        assertNull(announced(ip = "192.168.1.20", port = 0))
        assertEquals("Fake TV", announced(ip = "192.168.1.20", name = "Fake\u202E TV\n")?.name)
    }
}
