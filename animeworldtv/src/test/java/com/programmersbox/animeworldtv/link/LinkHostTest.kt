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
import org.junit.After
import org.junit.Assert.assertEquals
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
    private var network: String? = null

    private val announced = CopyOnWriteArrayList<Triple<String, String, Int>>()
    private val host = LinkHost(context, server, { network }) { name, id, port ->
        val entry = Triple(name, id, port)
        announced += entry
        AutoCloseable { announced -= entry }
    }

    private val owner = object : LifecycleOwner {
        override val lifecycle = LifecycleRegistry.createUnsafe(this)
    }

    @After
    fun tearDown() = server.stop()

    private fun until(address: String?) = runBlocking(Dispatchers.Default) {
        withTimeout(30.seconds) { host.address.first { it == address } }
    }

    private fun networkChanged(to: String?) {
        network = to
        val some: Network = ShadowNetwork.newInstance(7)
        val callbacks = shadowOf(context.getSystemService(ConnectivityManager::class.java)).networkCallbacks
        assertEquals(1, callbacks.size)
        callbacks.forEach { if (to == null) it.onLost(some) else it.onLinkPropertiesChanged(some, LinkProperties()) }
    }

    @Test
    fun follows_the_app() {
        network = "127.0.0.1"
        host.follow(owner.lifecycle)
        assertNull(host.address.value)

        owner.lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_START)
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
        assertNull(server.port)
        assertEquals(emptyList<Any>(), announced.toList())
        assertEquals(0, shadowOf(context.getSystemService(ConnectivityManager::class.java)).networkCallbacks.size)

        owner.lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_START)
        until("127.0.0.1")
    }

    // The permission's dialog only pauses the app
    @Test
    fun looks_again_when_the_app_is_back_in_front() {
        host.follow(owner.lifecycle)
        owner.lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        owner.lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
        assertNull(host.address.value)
        network = "127.0.0.1"
        owner.lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        until("127.0.0.1")
    }

    @Test
    fun an_address_that_cannot_be_used_is_no_crash() {
        network = "192.0.2.1"
        host.follow(owner.lifecycle)
        owner.lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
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
    fun the_announcement_says_the_name_and_the_id() {
        val info = linkServiceInfo("Living room", "the-id", 4711)
        assertEquals("Living room", info.serviceName)
        assertEquals("_animeworld._tcp", info.serviceType)
        assertEquals(4711, info.port)
        assertEquals(mapOf("id" to "the-id"), info.attributes.mapValues { it.value.decodeToString() })
        // DNS allows 63 bytes
        assertEquals("é".repeat(31), linkServiceInfo("é".repeat(50), "the-id", 4711).serviceName)
    }
}
