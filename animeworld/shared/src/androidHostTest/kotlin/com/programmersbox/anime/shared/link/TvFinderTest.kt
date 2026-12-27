package com.programmersbox.anime.shared.link

import android.app.Application
import android.net.nsd.NsdServiceInfo
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.net.InetAddress
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [33])
class TvFinderTest {

    private fun entry(address: String?, id: String?) = NsdServiceInfo().apply {
        serviceName = "Living room (2)"
        port = 4711
        host = address?.let(InetAddress::getByName)
        if (id != null) setAttribute("id", id)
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
}
