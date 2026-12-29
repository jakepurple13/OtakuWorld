package com.programmersbox.animeworldtv.link

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.programmersbox.anime.shared.cast.ipv4
import com.programmersbox.anime.shared.link.mayUseLocalNetwork
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.seconds

private const val TAG = "LinkHost"
private const val SERVICE_TYPE = "_animeworld._tcp"

/** The longest name that DNS allows. */
private const val MAX_SERVICE_NAME = 63

/** After the server has ended by itself, or something couldn't start. Each failure that follows doubles it. */
private val TRY_AGAIN = 1.seconds
private const val MAX_DOUBLINGS = 5

/** Tells the local network that a TV is open. Closing the result ends that. */
fun interface LinkAnnouncer {
    /** @param onResult whether phones can find the TV, on any thread. Android only knows after a while. */
    fun announce(name: String, deviceId: String, address: String, port: Int, onResult: (Boolean) -> Unit): AutoCloseable
}

/** Runs the [server] and its announcement while the app is in the foreground and has a network address. */
class LinkHost(
    context: Context,
    private val server: LinkServer,
    private val isAllowed: () -> Boolean = { mayUseLocalNetwork(context) },
    private val addressIn: (LinkProperties) -> String? = LinkProperties::ipv4,
    dispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val announcer: LinkAnnouncer = NsdAnnouncer(context),
) {
    private val connectivity = context.getSystemService(ConnectivityManager::class.java)
    private val scope = CoroutineScope(SupervisorJob() + dispatcher)

    // One after the other, and only the last one counts
    private val checks = Channel<Unit>(Channel.CONFLATED)

    // What the checks know, and only they use
    private var wanted: String? = null
    private var failures = 0
    private var pause: Job? = null

    // On the main thread. Two for a moment, when a new activity starts before the old one has stopped
    private var activitiesInFront = 0

    /** Null in the background. */
    @Volatile
    private var networks: Networks? = null
    private var announcement: Announcement? = null

    private class Announcement {
        /** Null until Android knows. */
        @Volatile
        var isPublic: Boolean? = null
        var registration: AutoCloseable? = null
    }

    private val _address = MutableStateFlow<String?>(null)

    /** Where phones can connect now. Null without a local network, and without the permission for it. */
    val address: StateFlow<String?> = _address.asStateFlow()

    val tvName: String get() = server.tvName

    /** Wi-Fi and Ethernet, without VPNs. Only what Android reports: when asked, it can still name a network that is lost. */
    private inner class Networks : ConnectivityManager.NetworkCallback() {
        @Volatile
        private var known = emptyMap<Network, LinkProperties>()

        fun address(): String? = known.values.firstNotNullOfOrNull(addressIn)

        override fun onLinkPropertiesChanged(network: Network, linkProperties: LinkProperties) {
            known += network to linkProperties
            checkAgain()
        }

        override fun onLost(network: Network) {
            known -= network
            checkAgain()
        }
    }

    init {
        scope.launch { for (check in checks) check() }
    }

    fun follow(lifecycle: Lifecycle) {
        lifecycle.addObserver(
            LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_START -> if (activitiesInFront++ == 0) {
                        // Not in start: a network that comes back starts the server too
                        server.forgetFailures()
                        val request = NetworkRequest.Builder()
                            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                            .addTransportType(NetworkCapabilities.TRANSPORT_ETHERNET)
                            .build()
                        networks = Networks().also { connectivity.registerNetworkCallback(request, it) }
                    }

                    Lifecycle.Event.ON_STOP -> if (--activitiesInFront == 0) {
                        networks?.let(connectivity::unregisterNetworkCallback)
                        networks = null
                    }
                    // After the dialog for the permission, which only pauses the app
                    Lifecycle.Event.ON_RESUME -> Unit
                    else -> return@LifecycleEventObserver
                }
                checkAgain()
            }
        )
    }

    private fun checkAgain() {
        checks.trySend(Unit)
    }

    private fun check() {
        val now = if (isAllowed()) networks?.address() else null
        if (now != wanted) {
            wanted = now
            failures = 0
            pause?.cancel()
        }
        try {
            if (announcement?.isPublic == true) failures = 0
            val hasEnded = _address.value != null && server.port == null
            if (now != _address.value || hasEnded) close()
            // Whatever ended it may need a moment to pass
            if (hasEnded) tryAgainLater()
            // The server stays on, because the QR code works without the announcement
            if (announcement?.isPublic == false) {
                closeAnnouncement()
                tryAgainLater()
            }
            if (now == null || pause?.isActive == true) return
            if (_address.value == null) {
                server.start(now)
                _address.value = now
                checkOnceEnded(server.port)
            }
            if (announcement == null) announce(now)
        } catch (e: Exception) {
            Log.w(TAG, if (server.port == null) "Phones can't connect" else "Phones can't find this TV", e)
            tryAgainLater()
        }
    }

    /** The server can also end by itself. Waits for another port than [port], because an end right after the start would else go unseen. */
    private fun checkOnceEnded(port: Int?) {
        scope.launch {
            server.openPort.first { it == null || it != port }
            checkAgain()
        }
    }

    private fun announce(address: String) {
        val tvId = server.tvId
        val port = server.port
        // It can have ended again already, too soon for openPort to tell
        if (tvId == null || port == null) return tryAgainLater()
        val new = Announcement()
        new.registration = announcer.announce(tvName, tvId, address, port) {
            new.isPublic = it
            checkAgain()
        }
        announcement = new
    }

    private fun closeAnnouncement() {
        announcement?.also { announcement = null }?.registration?.close()
    }

    private fun close() {
        closeAnnouncement()
        _address.value = null
        server.stop()
    }

    /** Until then only another address starts anything: stopping the server tells openPort, which asks for a check at once. */
    private fun tryAgainLater() {
        val wait = TRY_AGAIN * (1 shl failures.coerceAtMost(MAX_DOUBLINGS))
        failures++
        pause?.cancel()
        pause = scope.launch { delay(wait) }.also {
            it.invokeOnCompletion { cancelled -> if (cancelled == null) checkAgain() }
        }
    }
}

/** What the user called this TV, or its model. */
fun tvName(context: Context): String =
    Settings.Global.getString(context.contentResolver, Settings.Global.DEVICE_NAME)?.trim().orEmpty().ifEmpty { Build.MODEL }

internal fun linkServiceInfo(name: String, deviceId: String, address: String, port: Int) = NsdServiceInfo().apply {
    serviceName = generateSequence(name) { it.dropLast(1) }.first { it.toByteArray().size <= MAX_SERVICE_NAME }
    serviceType = SERVICE_TYPE
    setPort(port)
    setAttribute("id", deviceId)
    // Before Android 14 phones may only get to know the IPv6 address, where the server doesn't listen
    setAttribute("ip", address)
}

private class NsdAnnouncer(private val context: Context) : LinkAnnouncer {
    override fun announce(name: String, deviceId: String, address: String, port: Int, onResult: (Boolean) -> Unit): AutoCloseable {
        val nsd = context.getSystemService(NsdManager::class.java)
        // Some TVs drop the questions of phones without it
        val lock = context.applicationContext.getSystemService(WifiManager::class.java)?.createMulticastLock(TAG)
        val listener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(info: NsdServiceInfo) = onResult(true)
            override fun onServiceUnregistered(info: NsdServiceInfo) = Unit
            override fun onUnregistrationFailed(info: NsdServiceInfo, error: Int) = Unit
            override fun onRegistrationFailed(info: NsdServiceInfo, error: Int) {
                Log.w(TAG, "Phones can't find this TV: error $error")
                onResult(false)
            }
        }
        // First, or its failure would leave the registration behind
        lock?.acquire()
        try {
            nsd.registerService(linkServiceInfo(name, deviceId, address, port), NsdManager.PROTOCOL_DNS_SD, listener)
        } catch (e: Exception) {
            lock?.release()
            throw e
        }
        return AutoCloseable {
            try {
                nsd.unregisterService(listener)
            } catch (_: IllegalArgumentException) {
                // The registration had failed
            }
            lock?.release()
        }
    }
}
