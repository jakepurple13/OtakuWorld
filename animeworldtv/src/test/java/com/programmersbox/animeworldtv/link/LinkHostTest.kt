package com.programmersbox.animeworldtv.link

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.provider.Settings
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import com.programmersbox.animeworldtv.player.TestPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowNetwork
import java.net.InetAddress
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.time.Duration.Companion.seconds

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class LinkHostTest {

    private val context: Context = RuntimeEnvironment.getApplication()
    private val phones = LinkedPhones(TestPreferences().let { store -> { store } })
    private val server = LinkServer(phones, "Living room")

    @Volatile
    private var isAllowed = true

    private val announced = CopyOnWriteArrayList<Triple<String, String, Int>>()
    private val host = LinkHost(context, server, { isAllowed }, { it.interfaceName }) { name, id, _, port ->
        val entry = Triple(name, id, port)
        announced += entry
        AutoCloseable { announced -= entry }
    }

    private class Owner : LifecycleOwner {
        override val lifecycle = LifecycleRegistry.createUnsafe(this)
    }

    private val owner = Owner()
    private val wifi: Network = ShadowNetwork.newInstance(7)
    private val ethernet: Network = ShadowNetwork.newInstance(8)

    @After
    fun tearDown() = server.stop()

    private fun until(address: String?) = runBlocking(Dispatchers.Default) {
        withTimeout(30.seconds) { host.address.first { it == address } }
    }

    private fun callbacks() = shadowOf(context.getSystemService(ConnectivityManager::class.java)).networkCallbacks

    /** The address stands in the interface's name, because Android's own way leaves out 127.0.0.1. */
    private fun networkChanged(to: String?, network: Network = wifi) {
        val callback = callbacks().single()
        if (to == null) callback.onLost(network)
        else callback.onLinkPropertiesChanged(network, LinkProperties().apply { interfaceName = to })
    }

    @Test
    fun follows_the_app() {
        host.follow(owner.lifecycle)
        assertNull(host.address.value)

        owner.lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_START)
        networkChanged("127.0.0.1")
        until("127.0.0.1")
        val port = server.port!!
        assertEquals("127.0.0.1", server.invite()!!.address)
        assertEquals(listOf(Triple("Living room", runBlocking { phones.tvId() }, port)), announced.toList())

        // Another network
        networkChanged("localhost")
        until("localhost")
        assertEquals("localhost", server.invite()!!.address)
        assertEquals(listOf(server.port!!), announced.map { it.third })
        assertTrue(port == server.port || runCatching { Socket(InetAddress.getByName("127.0.0.1"), port).close() }.isFailure)

        networkChanged(null)
        until(null)
        networkChanged("127.0.0.1")
        until("127.0.0.1")

        owner.lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
        until(null)
        runBlocking { withTimeout(10.seconds) { server.openPort.first { it == null } } }
        assertEquals(emptyList<Any>(), announced.toList())
        assertEquals(0, callbacks().size)

        owner.lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_START)
        networkChanged("127.0.0.1")
        until("127.0.0.1")
    }

    // Back finishes the activity, and a new one can be in front before the old one has stopped
    @Test
    fun the_old_activity_stops_after_the_new_one_has_started() {
        val new = Owner()
        host.follow(owner.lifecycle)
        owner.lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        networkChanged("127.0.0.1")
        until("127.0.0.1")
        host.follow(new.lifecycle)
        new.lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_START)
        new.lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        owner.lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_STOP)

        networkChanged("localhost")
        until("localhost")
        new.lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
        until(null)
        assertEquals(0, callbacks().size)
    }

    @Test
    fun a_lost_network_leaves_the_other_one() {
        host.follow(owner.lifecycle)
        owner.lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_START)
        networkChanged("127.0.0.1", wifi)
        until("127.0.0.1")
        networkChanged("localhost", ethernet)
        networkChanged(null, wifi)
        until("localhost")
        networkChanged(null, ethernet)
        until(null)
    }

    @Test
    fun a_server_that_ended_by_itself_starts_again() {
        host.follow(owner.lifecycle)
        owner.lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        networkChanged("127.0.0.1")
        until("127.0.0.1")
        val before = announced.single()
        // Nothing else tells the host
        server.stop()
        runBlocking(Dispatchers.Default) {
            withTimeout(30.seconds) {
                val port = server.openPort.first { it != null }
                while (announced.singleOrNull()?.third != port) yield()
            }
        }
        until("127.0.0.1")
        assertFalse(before in announced)
    }

    // The permission's dialog only pauses the app
    @Test
    fun looks_again_when_the_app_is_back_in_front() {
        isAllowed = false
        host.follow(owner.lifecycle)
        owner.lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        networkChanged("127.0.0.1")
        owner.lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
        assertNull(host.address.value)
        isAllowed = true
        owner.lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        until("127.0.0.1")
    }

    @Test
    fun an_address_that_cannot_be_used_is_no_crash() {
        host.follow(owner.lifecycle)
        owner.lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        networkChanged("192.0.2.1")
        networkChanged("127.0.0.1")
        until("127.0.0.1")
    }

    @Test
    fun the_tv_has_the_name_from_its_settings() {
        assertEquals(android.os.Build.MODEL, tvName(context))
        Settings.Global.putString(context.contentResolver, Settings.Global.DEVICE_NAME, "Wohnzimmer")
        assertEquals("Wohnzimmer", tvName(context))
        assertEquals("Living room", host.tvName)
    }

    @Test
    fun the_announcement_says_the_name_the_id_and_the_address() {
        val info = linkServiceInfo("Living room", "the-id", "192.168.1.20", 4711)
        assertEquals("Living room", info.serviceName)
        assertEquals("_animeworld._tcp", info.serviceType)
        assertEquals(4711, info.port)
        assertEquals(mapOf("id" to "the-id", "ip" to "192.168.1.20"), info.attributes.mapValues { it.value.decodeToString() })
        // DNS allows 63 bytes
        assertEquals("é".repeat(31), linkServiceInfo("é".repeat(50), "the-id", "192.168.1.20", 4711).serviceName)
    }
}
