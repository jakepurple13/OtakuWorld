package com.programmersbox.animeworldtv.link

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.seconds

private const val TAG = "LinkHost"
private const val SERVICE_TYPE = "_animeworld._tcp"

/** The longest name that DNS allows. */
private const val MAX_SERVICE_NAME = 63

/** After the server has ended by itself. */
private val START_AGAIN = 1.seconds

/** Tells the local network that a TV is open. Closing the result ends that. */
fun interface LinkAnnouncer {
    fun announce(name: String, deviceId: String, address: String, port: Int): AutoCloseable
}

/** Runs the [server] and its announcement while the app is in the foreground and has a network address. */
class LinkHost(
    context: Context,
    private val server: LinkServer,
    private val isAllowed: () -> Boolean = { mayUseLocalNetwork(context) },
    private val addressIn: (LinkProperties) -> String? = LinkProperties::ipv4,
    private val announcer: LinkAnnouncer = NsdAnnouncer(context),
) {
    private val connectivity = context.getSystemService(ConnectivityManager::class.java)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    // One after the other, and only the last one counts
    private val checks = Channel<Unit>(Channel.CONFLATED)

    // On the main thread. Two for a moment, when a new activity starts before the old one has stopped
    private var activitiesInFront = 0

    /** Null in the background. */
    @Volatile
    private var networks: Networks? = null
    private var announcement: AutoCloseable? = null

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
        // The server can also end by itself
        scope.launch { server.openPort.collect { if (it == null) checkAgain() } }
    }

    fun follow(lifecycle: Lifecycle) {
        lifecycle.addObserver(
            LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_START -> if (activitiesInFront++ == 0) {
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

    private suspend fun check() {
        try {
            val now = if (isAllowed()) networks?.address() else null
            val hasEnded = _address.value != null && server.port == null
            if (now == _address.value && !hasEnded) return
            announcement?.close()
            announcement = null
            _address.value = null
            server.stop()
            if (hasEnded) {
                // Whatever ended it may need a moment to pass
                delay(START_AGAIN)
                return checkAgain()
            }
            if (now == null) return
            server.start(now)
            val tvId = server.tvId
            val port = server.port
            if (tvId != null && port != null) announcement = announcer.announce(tvName, tvId, now, port)
            _address.value = now
            // It can have ended again already, too soon for openPort to tell
            if (server.port == null) checkAgain()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // The next change of the network, or coming back to the app, tries again
            Log.w(TAG, "Phones can't connect", e)
            server.stop()
        }
    }
}

/** What the user called this TV, or its model. */
fun tvName(context: Context): String =
    Settings.Global.getString(context.contentResolver, Settings.Global.DEVICE_NAME)?.trim().orEmpty().ifEmpty { Build.MODEL }

/** Android 17 keeps apps off the local network until the user allows it. */
private fun mayUseLocalNetwork(context: Context) = Build.VERSION.SDK_INT < Build.VERSION_CODES.CINNAMON_BUN ||
    context.checkSelfPermission(Manifest.permission.ACCESS_LOCAL_NETWORK) == PackageManager.PERMISSION_GRANTED

internal fun linkServiceInfo(name: String, deviceId: String, address: String, port: Int) = NsdServiceInfo().apply {
    serviceName = generateSequence(name) { it.dropLast(1) }.first { it.toByteArray().size <= MAX_SERVICE_NAME }
    serviceType = SERVICE_TYPE
    setPort(port)
    setAttribute("id", deviceId)
    // Before Android 14 phones may only get to know the IPv6 address, where the server doesn't listen
    setAttribute("ip", address)
}

private class NsdAnnouncer(private val context: Context) : LinkAnnouncer {
    override fun announce(name: String, deviceId: String, address: String, port: Int): AutoCloseable {
        val nsd = context.getSystemService(NsdManager::class.java)
        // Some TVs drop the questions of phones without it
        val lock = context.applicationContext.getSystemService(WifiManager::class.java)?.createMulticastLock(TAG)
        val listener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(info: NsdServiceInfo) = Unit
            override fun onServiceUnregistered(info: NsdServiceInfo) = Unit
            override fun onUnregistrationFailed(info: NsdServiceInfo, error: Int) = Unit
            override fun onRegistrationFailed(info: NsdServiceInfo, error: Int) {
                Log.w(TAG, "Phones can't find this TV: error $error")
            }
        }
        nsd.registerService(linkServiceInfo(name, deviceId, address, port), NsdManager.PROTOCOL_DNS_SD, listener)
        lock?.acquire()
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
