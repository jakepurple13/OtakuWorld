package com.programmersbox.animeworldtv.link

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.provider.Settings
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import com.programmersbox.anime.shared.link.LINK_PATH
import com.programmersbox.anime.shared.link.LinkMode
import com.programmersbox.anime.shared.link.LinkRefusal
import com.programmersbox.anime.shared.link.LinkTransport
import com.programmersbox.anime.shared.link.OpenResult
import com.programmersbox.anime.shared.link.openAsPhone
import com.programmersbox.animeworldtv.player.TestPreferences
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.webSocketSession
import io.ktor.websocket.Frame
import io.ktor.websocket.close
import io.ktor.websocket.readBytes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowNetwork
import java.io.IOException
import java.net.InetAddress
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class LinkHostTest {

    private val context: Context = RuntimeEnvironment.getApplication()
    private val preferences = TestPreferences()

    /** The server can't start then. */
    @Volatile
    private var isBroken = false
    private val store = object : DataStore<Preferences> {
        override val data = preferences.data
        override suspend fun updateData(transform: suspend (Preferences) -> Preferences) =
            if (isBroken) throw IOException("Broken") else preferences.updateData(transform)
    }
    private val phones = LinkedPhones { store }
    private val server = LinkServer(phones, "Living room")

    @Volatile
    private var isAllowed = true

    private val announced = CopyOnWriteArrayList<Triple<String, String, Int>>()
    private val host = LinkHost(context, server, { isAllowed }, { it.interfaceName }) { name, id, _, port, _ ->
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

    /** The address is there first. */
    private fun untilAnnounced(port: Int) = runBlocking(Dispatchers.Default) {
        withTimeout(30.seconds) { while (announced.none { it.third == port }) yield() }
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
        untilAnnounced(port)
        assertEquals(listOf(Triple("Living room", runBlocking { phones.tvId() }, port)), announced.toList())

        // Another network
        networkChanged("localhost")
        until("localhost")
        assertEquals("localhost", server.invite()!!.address)
        untilAnnounced(server.port!!)
        assertEquals(1, announced.size)
        // The system can take a moment to close it
        runBlocking(Dispatchers.Default) {
            withTimeout(30.seconds) {
                while (port != server.port && runCatching { Socket(InetAddress.getByName("127.0.0.1"), port).close() }.isSuccess) yield()
            }
        }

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
        untilAnnounced(server.port!!)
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

    /** A computer that hangs up after the exchange of keys. */
    private suspend fun HttpClient.compare(): OpenResult? {
        val session = webSocketSession(host = "127.0.0.1", port = server.port!!, path = LINK_PATH)
        val transport = object : LinkTransport {
            override suspend fun send(frame: ByteArray) = session.send(Frame.Binary(true, frame))
            override suspend fun receive() = (session.incoming.receiveCatching().getOrNull() as? Frame.Binary)?.readBytes()
            override suspend fun close() = session.close()
        }
        return openAsPhone(transport, "computer", LinkMode.Match, null).also { transport.close() }
    }

    // Or somebody who can interrupt the network could go on trying
    @Test
    fun only_opening_the_app_forgets_the_computers_that_failed() {
        server.mayAsk = { true }
        host.follow(owner.lifecycle)
        owner.lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_START)
        networkChanged("127.0.0.1")
        until("127.0.0.1")
        HttpClient(CIO) { install(WebSockets) }.use { client ->
            fun compare() = runBlocking(Dispatchers.Default) { withTimeout(30.seconds) { client.compare() } }
            // Busy until the TV is done with the one before
            repeat(3) { while (compare() !is OpenResult.Open) Thread.yield() }

            // The new server has nobody else, so it can only be the count
            networkChanged(null)
            until(null)
            networkChanged("127.0.0.1")
            until("127.0.0.1")
            // After the dialog for the permission
            owner.lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
            assertEquals(LinkRefusal.Busy, (compare() as OpenResult.Refused).why)

            owner.lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
            until(null)
            owner.lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_START)
            networkChanged("127.0.0.1")
            until("127.0.0.1")
            assertTrue(compare() is OpenResult.Open)
        }
    }

    private val time = TestCoroutineScheduler()

    /** Runs only while [time] does. */
    private fun followSlowly(announcer: LinkAnnouncer) = LinkHost(
        context, server, { isAllowed }, { it.interfaceName }, StandardTestDispatcher(time), announcer,
    ).also {
        it.follow(owner.lifecycle)
        owner.lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        networkChanged("127.0.0.1")
        time.runCurrent()
    }

    private fun pass(duration: Duration) {
        time.advanceTimeBy(duration)
        time.runCurrent()
    }

    // The QR code works without it
    @Test
    fun a_failed_announcement_leaves_the_server_on() {
        var isFailing = true
        var tries = 0
        var isAnnounced = false
        val host = followSlowly { _, _, _, _, onResult ->
            tries++
            if (isFailing) throw SecurityException("No")
            isAnnounced = true
            onResult(true)
            AutoCloseable { isAnnounced = false }
        }
        val port = server.port
        assertNotNull(port)
        assertEquals("127.0.0.1", host.address.value)
        assertEquals(1, tries)
        pass(60.seconds)
        assertTrue("$tries tries", tries in 2..10)
        assertEquals(port, server.port)

        isFailing = false
        pass(60.seconds)
        assertTrue(isAnnounced)
        assertEquals(port, server.port)
        val enough = tries
        pass(600.seconds)
        assertEquals(enough, tries)

        owner.lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
        time.runCurrent()
        assertNull(server.port)
        assertFalse(isAnnounced)
    }

    // Android's usual way to say it
    @Test
    fun a_late_failure_of_the_announcement_is_tried_again() {
        val results = mutableListOf<(Boolean) -> Unit>()
        val open = mutableSetOf<Int>()
        followSlowly { _, _, _, _, onResult ->
            val number = results.size
            results += onResult
            open += number
            AutoCloseable { open -= number }
        }
        val port = server.port
        assertNotNull(port)
        // Each wait is twice as long as the one before
        for ((number, wait) in listOf(1, 2, 4).withIndex()) {
            results[number](false)
            time.runCurrent()
            assertEquals(emptySet<Int>(), open)
            pass(wait.seconds - 1.milliseconds)
            assertEquals(number + 1, results.size)
            pass(1.milliseconds)
            assertEquals(setOf(number + 1), open)
        }
        assertEquals(port, server.port)

        // An older one has no say anymore
        results[3](true)
        time.runCurrent()
        results[0](false)
        pass(60.seconds)
        assertEquals(setOf(3), open)
        assertEquals(4, results.size)

        // It had worked, so the waits begin anew
        results[3](false)
        pass(1.seconds)
        assertEquals(setOf(4), open)
    }

    @Test
    fun a_late_failure_after_the_app_has_left_starts_nothing() {
        val results = mutableListOf<(Boolean) -> Unit>()
        followSlowly { _, _, _, _, onResult ->
            results += onResult
            AutoCloseable {}
        }
        owner.lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
        time.runCurrent()
        results.single()(false)
        pass(60.seconds)
        assertEquals(1, results.size)
        assertNull(server.port)
    }

    @Test
    fun a_failed_start_is_tried_again() {
        isBroken = true
        val host = followSlowly { _, _, _, _, _ -> AutoCloseable {} }
        assertNull(server.port)
        assertNull(host.address.value)
        isBroken = false
        pass(1.seconds)
        assertNotNull(server.port)
        assertEquals("127.0.0.1", host.address.value)
    }

    @Test
    fun nothing_starts_after_the_app_has_left() {
        isBroken = true
        var tries = 0
        followSlowly { _, _, _, _, _ ->
            tries++
            throw SecurityException("No")
        }
        owner.lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
        isBroken = false
        pass(60.seconds)
        assertNull(server.port)

        // Also while only the announcement is missing
        owner.lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_START)
        networkChanged("127.0.0.1")
        time.runCurrent()
        assertNotNull(server.port)
        assertEquals(1, tries)
        owner.lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
        time.runCurrent()
        assertNull(server.port)
        pass(60.seconds)
        assertNull(server.port)
        assertEquals(1, tries)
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
