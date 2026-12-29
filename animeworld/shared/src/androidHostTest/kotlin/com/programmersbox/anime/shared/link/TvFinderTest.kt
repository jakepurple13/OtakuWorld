package com.programmersbox.anime.shared.link

import android.app.Application
import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadow.api.Shadow
import java.net.InetAddress
import java.net.NetworkInterface
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [33])
class TvFinderTest {

    private fun entry(address: String?, id: String?, ip: String? = null) = NsdServiceInfo().apply {
        serviceName = "Living room (2)"
        port = 4711
        host = address?.let(InetAddress::getByName)
        if (id != null) setAttribute("id", id)
        if (ip != null) setAttribute("ip", ip)
    }

    @Test
    fun an_entry_is_known_by_its_id() {
        val tv = entry("192.168.1.20", "the-id").toOpenTv()!!
        assertEquals("the-id", tv.deviceId)
        assertEquals("Living room (2)", tv.name)
        assertEquals("192.168.1.20", tv.address)
        assertEquals(4711, tv.port)
    }

    @Test
    fun an_entry_without_an_id_or_an_address_is_no_tv() {
        assertNull(entry("192.168.1.20", null).toOpenTv())
        assertNull(entry(null, "the-id").toOpenTv())
    }

    // Before Android 14 there is only one address, and the TV doesn't listen on its IPv6 one
    @Test
    fun an_entry_with_an_ipv6_address_says_the_other_one() {
        fun address(address: String?, ip: String?) = entry(address, "the-id", ip).toOpenTv()?.address
        assertEquals("192.168.1.20", address("fd12:3456::1", "192.168.1.20"))
        assertEquals("192.168.1.20", address(null, "192.168.1.20"))
        assertEquals("192.168.1.21", address("192.168.1.21", "192.168.1.20"))
        val ipv6 = address("fd12:3456::1", null)
        listOf("8.8.8.8", "example.com", "127.0.0.1", "fd12:3456::2", "").forEach { assertEquals(ipv6, address("fd12:3456::1", it), it) }
        assertNull(address(null, "8.8.8.8"))
    }

    // Android asks the DNS server about anything else
    @Test
    fun what_is_no_ip_address() {
        listOf("1.2.3.4", "255.255.255.255", "::", "::1", "fe80::1", "fe80::", "1:2:3:4:5:6:7:8", "::ffff:8.8.8.8", "1:2:3:4:5:6:1.2.3.4")
            .forEach { assertTrue(isIpAddress(it), it) }
        listOf(
            "999.1.1.1", "256.1.1.1", "1.2.3", "01.2.3.4", "1:2.3", "1:2", "1::2::3", ":::", ":", "1:", ":1", "12345::", "1:2:3:4:5:6:7:8:9",
            "1:2:3:4:5:6:7::8", "::999.1.1.1", "1.2.3.4::", "fe80::1%no-such-network", "fe80::1%", "a.b.c.d", "abc", "",
        ).forEach { assertFalse(isIpAddress(it), it) }
        val network = NetworkInterface.getNetworkInterfaces().nextElement()
        assertTrue(isIpAddress("fe80::1%${network.name}"))
        assertTrue(isIpAddress("fe80::1%${network.index}"))
    }

    @Test
    fun only_addresses_of_the_local_network() {
        val local = listOf(
            "10.0.0.5" to "10.0.0.5",
            "172.16.0.1" to "172.16.0.1",
            "172.31.255.1" to "172.31.255.1",
            "192.168.1.20" to "192.168.1.20",
            "169.254.3.4" to "169.254.3.4",
            "fe80::1" to "fe80:0:0:0:0:0:0:1",
            "fd12:3456::1" to "fd12:3456:0:0:0:0:0:1",
        )
        // Android and the JVM shorten addresses differently, so both are read again
        local.forEach { (text, full) -> assertEquals(InetAddress.getByName(full), InetAddress.getByName(localAddress(text)!!), text) }
        listOf(
            "8.8.8.8", "172.32.0.1", "192.169.1.1", "100.64.0.1", "0.0.0.0", "127.0.0.1", "224.0.0.251", "255.255.255.255",
            "2001:4860:4860::8888", "::1", "::", "ff02::fb", "::ffff:8.8.8.8",
            "example.com", "localhost", "tv.local", "10.1", "167772165", "0x0a000005", "010.0.0.5", "10.0.0.256", "10.0.0.5:80",
            "10.0.0.5@example.com", "10.0.0.5/x", " 10.0.0.5", "[fe80::1]", "fe80::1/x", "fe80::zz", ":", "",
        ).forEach { assertNull(localAddress(it), it) }
    }

    // region Lookups

    /** Android 12: one at a time, and it can't be stopped. Android 14 [canStop], and takes several. */
    private class FakeNsd(private val canStop: Boolean = false) {
        val managers = AtomicInteger()
        val open = ConcurrentHashMap<String, (NsdServiceInfo?) -> Unit>()
        val stopped = CopyOnWriteArrayList<String>()

        fun manager(): Resolver {
            managers.incrementAndGet()
            var isBusy = false
            return Resolver { service, answered ->
                val name = service.serviceName
                if (isBusy && !canStop) answered(null) else {
                    isBusy = true
                    open[name] = {
                        isBusy = false
                        open -= name
                        answered(it)
                    }
                }
                if (canStop) ({
                    stopped += name
                    open -= name
                }) else null
            }
        }
    }

    private fun service(name: String) = NsdServiceInfo().apply { serviceName = name }

    @Test
    fun a_silent_tv_does_not_hold_up_the_others() = runTest(UnconfinedTestDispatcher()) {
        val nsd = FakeNsd()
        val lookups = Lookups(nsd::manager)
        // Many searches, while the old announcement of a TV is still around
        repeat(20) {
            val silent = launch { lookups.lookUp(service("silent")) }
            val other = async { lookups.lookUp(service("other")) }
            nsd.open.getValue("other")(service("other"))
            assertEquals("other", other.await()?.serviceName)
            silent.cancel()
        }
        assertEquals(2, nsd.managers.get())

        // It is back
        val silent = async { lookups.lookUp(service("silent")) }
        nsd.open.getValue("silent")(service("silent"))
        assertEquals("silent", silent.await()?.serviceName)
        assertEquals(emptySet(), nsd.open.keys.toSet())
        assertEquals(2, nsd.managers.get())
    }

    @Test
    fun a_lookup_ends_with_the_search_if_android_can() = runTest(UnconfinedTestDispatcher()) {
        val nsd = FakeNsd(canStop = true)
        val lookups = Lookups(nsd::manager)
        val search = launch { lookups.lookUp(service("silent")) }
        assertEquals(emptyList(), nsd.stopped.toList())
        search.cancel()
        assertEquals(listOf("silent"), nsd.stopped.toList())

        val answered = async { lookups.lookUp(service("other")) }
        nsd.open.getValue("other")(service("other"))
        answered.await()
        assertEquals(listOf("silent"), nsd.stopped.toList())
    }

    @Test
    fun a_failed_lookup_is_tried_again_after_a_pause() = runTest(UnconfinedTestDispatcher()) {
        val tries = mutableListOf<Long>()
        val lookups = Lookups { Resolver { _, answered -> tries += currentTime; answered(null); null } }
        assertNull(lookups.lookUp(service("broken")))
        assertEquals(3, tries.size)
        assertTrue(tries.zipWithNext().all { (one, next) -> next - one >= 1000 }, "$tries")
    }

    @Test
    fun a_lookup_that_throws_has_failed() = runTest(UnconfinedTestDispatcher()) {
        var isBroken = true
        val lookups = Lookups {
            Resolver { service, answered ->
                require(!isBroken)
                answered(service)
                null
            }
        }
        assertNull(lookups.lookUp(service("a")))
        isBroken = false
        assertEquals("a", lookups.lookUp(service("a"))?.serviceName)
    }

    // Anybody can announce any number of TVs
    @Test
    fun there_is_a_limit() = runTest(UnconfinedTestDispatcher()) {
        val nsd = FakeNsd()
        val lookups = Lookups(nsd::manager)
        val all = List(100) { launch { lookups.lookUp(service("$it")) } }
        advanceUntilIdle()
        assertTrue(nsd.managers.get() <= 16)
        all.forEach { it.cancel() }
    }

    // endregion

    // region The search

    @Implements(NsdManager::class)
    class ShadowNsd {
        val searches = MutableStateFlow(emptyList<NsdManager.DiscoveryListener>())
        val lookups = MutableStateFlow(emptyMap<String, NsdManager.ResolveListener>())

        @Implementation
        fun discoverServices(type: String, protocol: Int, listener: NsdManager.DiscoveryListener) = searches.update { it + listener }

        @Implementation
        fun stopServiceDiscovery(listener: NsdManager.DiscoveryListener) = searches.update { it - listener }

        @Implementation
        fun resolveService(service: NsdServiceInfo, listener: NsdManager.ResolveListener) =
            lookups.update { it + (service.serviceName to listener) }

        @Implementation
        fun stopServiceResolution(listener: NsdManager.ResolveListener) =
            lookups.update { all -> all.filterValues { it !== listener } }
    }

    private suspend fun ShadowNsd.answer(name: String, id: String) {
        val listener = lookups.first { name in it }.getValue(name)
        lookups.update { it - name }
        listener.onServiceResolved(service(name).apply {
            setHostAddresses(listOf(InetAddress.getByName("192.168.1.20")))
            setAttribute("id", id)
        })
    }

    @Test
    @Config(sdk = [34], shadows = [ShadowNsd::class])
    fun the_list_follows_what_is_announced() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val manager = Shadow.newInstanceOf(NsdManager::class.java)
        shadowOf(context).setSystemService(Context.NSD_SERVICE, manager)
        val nsd = Shadow.extract<ShadowNsd>(manager)
        val lists = Channel<List<String>>(Channel.UNLIMITED)
        val collecting = launch(Dispatchers.Default) {
            NsdTvFinder(context).open.collect { tvs -> lists.send(tvs.map { it.deviceId }) }
            lists.close()
        }
        withTimeout(30.seconds) {
            val search = nsd.searches.first { it.isNotEmpty() }.single()
            search.onServiceFound(service("silent"))
            search.onServiceFound(service("a"))
            search.onServiceFound(service("b"))
            nsd.answer("b", "id-b")
            assertEquals(listOf("id-b"), lists.receive())
            nsd.answer("a", "id-a")
            assertEquals(listOf("id-b", "id-a"), lists.receive())
            search.onServiceLost(service("b"))
            assertEquals(listOf("id-a"), lists.receive())
            // Gone before it answered
            search.onServiceLost(service("silent"))
            nsd.lookups.first { it.isEmpty() }
            search.onStartDiscoveryFailed("", 0)
            assertTrue(lists.receiveCatching().isClosed)
            collecting.join()
            assertEquals(emptyList(), nsd.searches.value)
        }
    }

    @Test
    @Config(sdk = [34], shadows = [ShadowNsd::class])
    fun ending_the_search_ends_its_lookups() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val manager = Shadow.newInstanceOf(NsdManager::class.java)
        shadowOf(context).setSystemService(Context.NSD_SERVICE, manager)
        val nsd = Shadow.extract<ShadowNsd>(manager)
        val collecting = launch(Dispatchers.Default) { NsdTvFinder(context).open.collect() }
        withTimeout(30.seconds) {
            nsd.searches.first { it.isNotEmpty() }.single().onServiceFound(service("silent"))
            nsd.lookups.first { it.isNotEmpty() }
            collecting.cancelAndJoin()
            assertEquals(emptyMap(), nsd.lookups.value)
            assertEquals(emptyList(), nsd.searches.value)
        }
    }

    // endregion
}
