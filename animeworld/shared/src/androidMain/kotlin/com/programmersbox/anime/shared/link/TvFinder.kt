package com.programmersbox.anime.shared.link

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.util.Log
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withTimeoutOrNull
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.UnknownHostException
import kotlin.time.Duration.Companion.seconds

private const val TAG = "TvFinder"
private const val SERVICE_TYPE = "_animeworld._tcp"
private const val RESOLVE_TRIES = 3
private val RESOLVE_PATIENCE = 5.seconds

/** A TV on the local network whose app is open. Anybody can claim to be one: only the login proves it. */
class OpenTv(val deviceId: String, val name: String, val address: String, val port: Int)

interface TvFinder {
    /** Searches while it is collected. Completes if searching isn't possible now. */
    val open: Flow<List<OpenTv>>
}

/** Finds what the TV app announces. */
class NsdTvFinder(private val context: Context) : TvFinder {

    private sealed interface Event {
        class Found(val service: NsdServiceInfo) : Event
        class Lost(val name: String) : Event
        data object Failed : Event
    }

    override val open: Flow<List<OpenTv>> = flow {
        val nsd = context.getSystemService(NsdManager::class.java) ?: return@flow
        val events = Channel<Event>(Channel.UNLIMITED)
        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(type: String) = Unit
            override fun onDiscoveryStopped(type: String) = Unit
            override fun onStopDiscoveryFailed(type: String, error: Int) = Unit
            override fun onStartDiscoveryFailed(type: String, error: Int) {
                Log.w(TAG, "Can't search for TVs: error $error")
                events.trySend(Event.Failed)
            }

            override fun onServiceFound(service: NsdServiceInfo) {
                events.trySend(Event.Found(service))
            }

            override fun onServiceLost(service: NsdServiceInfo) {
                events.trySend(Event.Lost(service.serviceName))
            }
        }
        // Some phones drop the answers of TVs without it
        val lock = context.applicationContext.getSystemService(WifiManager::class.java)?.createMulticastLock(TAG)
        try {
            nsd.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener)
        } catch (e: SecurityException) {
            Log.w(TAG, "Can't search for TVs", e)
            return@flow
        }
        try {
            lock?.acquire()
            val tvs = LinkedHashMap<String, OpenTv>()
            // One after the other: Android refuses to look up two at once
            for (event in events) {
                when (event) {
                    is Event.Found -> {
                        val tv = nsd.lookUp(event.service) ?: continue
                        tvs.remove(event.service.serviceName)
                        tvs[event.service.serviceName] = tv
                    }

                    is Event.Lost -> tvs.remove(event.name) ?: continue
                    Event.Failed -> return@flow
                }
                emit(tvs.values.toList())
            }
        } finally {
            if (lock?.isHeld == true) lock.release()
            try {
                nsd.stopServiceDiscovery(listener)
            } catch (_: IllegalArgumentException) {
                // It had failed to start
            }
        }
    }

    /** The address and the ID are only known after this. */
    @Suppress("DEPRECATION") // The replacement needs Android 14
    private suspend fun NsdManager.lookUp(service: NsdServiceInfo): OpenTv? {
        repeat(RESOLVE_TRIES) {
            val answer = CompletableDeferred<NsdServiceInfo?>()
            resolveService(service, object : NsdManager.ResolveListener {
                override fun onServiceResolved(info: NsdServiceInfo) {
                    answer.complete(info)
                }

                override fun onResolveFailed(info: NsdServiceInfo, error: Int) {
                    answer.complete(null)
                }
            })
            withTimeoutOrNull(RESOLVE_PATIENCE) { answer.await() }?.let { return it.toOpenTv() }
        }
        return null
    }
}

internal fun NsdServiceInfo.toOpenTv(): OpenTv? {
    val id = attributes["id"]?.decodeToString() ?: return null
    @Suppress("DEPRECATION")
    val addresses = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) hostAddresses else listOfNotNull(host)
    // The TV listens on its IPv4 address
    val address = addresses.firstOrNull { it is Inet4Address } ?: addresses.firstOrNull() ?: return null
    return OpenTv(id, serviceName, address.hostAddress ?: return null, port)
}

private val ipv4 = Regex("""(0|[1-9]\d{0,2})(\.(0|[1-9]\d{0,2})){3}""")
private val ipv6 = Regex("""[0-9A-Fa-f:.]*:[0-9A-Fa-f:.]*(%[A-Za-z0-9_.-]+)?""")

/**
 * [text] if it is an IP address that only exists in a local network: a private or a link-local one. Null for anything else,
 * names included, so that nothing is ever looked up.
 */
internal fun localAddress(text: String): String? {
    if (!ipv4.matches(text) && !ipv6.matches(text)) return null
    val address = try {
        InetAddress.getByName(text)
    } catch (_: UnknownHostException) {
        return null
    }
    val isLocal = when (address) {
        is Inet4Address -> address.isSiteLocalAddress || address.isLinkLocalAddress
        // fc00::/7 are the private ones
        is Inet6Address -> address.isLinkLocalAddress || address.address[0].toInt() and 0xFE == 0xFC
        else -> false
    }
    return if (isLocal) address.hostAddress else null
}
