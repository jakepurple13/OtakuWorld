package com.programmersbox.anime.shared.link

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.util.Log
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.UnknownHostException
import kotlin.time.Duration.Companion.seconds

private const val TAG = "TvFinder"
private const val SERVICE_TYPE = "_animeworld._tcp"
private const val LOOKUP_TRIES = 3
private val LOOKUP_PAUSE = 1.seconds

/** Each can hold a thread before Android 14, and anybody can announce TVs that don't answer. */
private const val MAX_LOOKUPS = 16

/** A TV on the local network whose app is open. Anybody can claim to be one: only the login proves it. */
data class OpenTv(val deviceId: String, val name: String, val address: String, val port: Int)

interface TvFinder {
    /** Searches while it is collected. Completes if searching isn't possible now. */
    val open: Flow<List<OpenTv>>
}

/** Finds what the TV app announces. */
class NsdTvFinder(private val context: Context) : TvFinder {

    private sealed interface Event {
        class Found(val service: NsdServiceInfo) : Event
        class LookedUp(val name: String, val tv: OpenTv, val lookup: Job) : Event
        class Lost(val name: String) : Event
        data object Failed : Event
    }

    /** Outlives a search, because what it began can't always be stopped. */
    private val lookups = Lookups(::newResolver)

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
            val running = HashMap<String, Job>()
            coroutineScope {
                for (event in events) {
                    when (event) {
                        // A TV that doesn't answer mustn't hold up the others
                        is Event.Found -> {
                            val name = event.service.serviceName
                            running.remove(name)?.cancel()
                            running[name] = launch {
                                val tv = lookups.lookUp(event.service)?.toOpenTv() ?: return@launch
                                events.trySend(Event.LookedUp(name, tv, coroutineContext.job))
                            }
                            continue
                        }

                        is Event.LookedUp -> {
                            if (running[event.name] !== event.lookup) continue
                            tvs.remove(event.name)
                            tvs[event.name] = event.tv
                        }

                        is Event.Lost -> {
                            running.remove(event.name)?.cancel()
                            tvs.remove(event.name) ?: continue
                        }

                        Event.Failed -> break
                    }
                    emit(tvs.values.toList())
                }
                coroutineContext.cancelChildren()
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

    @Suppress("DEPRECATION") // The replacement needs Android 14
    private fun newResolver(): Resolver {
        val canStop = Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE
        // Android has one manager for each context
        val owner = if (canStop) context else context.createConfigurationContext(context.resources.configuration)
        val nsd = owner.getSystemService(NsdManager::class.java)
        return Resolver { service, answered ->
            val listener = object : NsdManager.ResolveListener {
                override fun onServiceResolved(info: NsdServiceInfo) = answered(info)
                override fun onResolveFailed(info: NsdServiceInfo, error: Int) = answered(null)
            }
            nsd.resolveService(service, listener)
            if (!canStop) null else ({
                try {
                    nsd.stopServiceResolution(listener)
                } catch (_: IllegalArgumentException) {
                    // It was answered at the same moment
                }
            })
        }
    }
}

/** One [NsdManager]. */
internal fun interface Resolver {
    /** Starts a lookup. Returns how to stop it, or null if Android can't. */
    fun resolve(service: NsdServiceInfo, answered: (NsdServiceInfo?) -> Unit): (() -> Unit)?
}

/**
 * Looks up the address and the ID of what was found. Before Android 14 a lookup goes on until it is answered, maybe
 * forever, and its [NsdManager] refuses all others meanwhile. So each one that is open has a manager of its own, and is
 * shared by all who ask for the same name.
 */
internal class Lookups(private val newResolver: () -> Resolver) {

    private class Lookup(val resolver: Resolver) {
        val answer = CompletableDeferred<NsdServiceInfo?>()
        var stop: (() -> Unit)? = null
    }

    // Those without an open lookup
    private val free = ArrayDeque<Resolver>()
    private val open = HashMap<String, Lookup>()

    /** Waits as long as it takes. Null if it isn't possible. */
    suspend fun lookUp(service: NsdServiceInfo): NsdServiceInfo? {
        repeat(LOOKUP_TRIES) { tries ->
            if (tries > 0) delay(LOOKUP_PAUSE)
            val lookup = start(service) ?: return@repeat
            try {
                lookup.answer.await()?.let { return it }
            } finally {
                lookup.stop?.takeIf { !lookup.answer.isCompleted }?.let { stop ->
                    stop()
                    end(service.serviceName, lookup, null)
                }
            }
        }
        return null
    }

    @Synchronized
    private fun start(service: NsdServiceInfo): Lookup? {
        val name = service.serviceName
        open[name]?.let { return it }
        if (open.size >= MAX_LOOKUPS) return null
        val lookup = Lookup(free.removeLastOrNull() ?: newResolver())
        open[name] = lookup
        try {
            lookup.stop = lookup.resolver.resolve(service) { end(name, lookup, it) }
        } catch (e: RuntimeException) {
            Log.w(TAG, "Can't look up a TV", e)
            end(name, lookup, null)
        }
        return lookup
    }

    @Synchronized
    private fun end(name: String, lookup: Lookup, answer: NsdServiceInfo?) {
        if (!lookup.answer.complete(answer)) return
        open -= name
        free += lookup.resolver
    }
}

internal fun NsdServiceInfo.toOpenTv(): OpenTv? {
    val id = attributes["id"]?.decodeToString() ?: return null
    @Suppress("DEPRECATION")
    val addresses = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) hostAddresses else listOfNotNull(host)
    // The TV only listens on its IPv4 address. Before Android 14 there is one address, which can be another one.
    val address = addresses.firstOrNull { it is Inet4Address }?.hostAddress
        ?: attributes["ip"]?.decodeToString()?.takeIf(ipv4::matches)?.let(::localAddress)
        ?: addresses.firstOrNull()?.hostAddress
        ?: return null
    return OpenTv(id, serviceName, address, port)
}

private const val BYTE = """(25[0-5]|2[0-4]\d|1\d\d|[1-9]?\d)"""
private val ipv4 = Regex("""$BYTE(\.$BYTE){3}""")
private val ipv4AtTheEnd = Regex("""(?<=:)$BYTE(\.$BYTE){3}$""")
private val ipv6Group = Regex("[0-9A-Fa-f]{1,4}")

/** Strict, because Android asks the DNS server about everything that it can't read as an address. */
internal fun isIpAddress(text: String): Boolean {
    if (ipv4.matches(text)) return true
    if ('%' in text) {
        val network = text.substringAfter('%')
        if (NetworkInterface.getNetworkInterfaces()?.asSequence().orEmpty().none { it.name == network || "${it.index}" == network }) return false
    }
    val halves = text.substringBefore('%').replace(ipv4AtTheEnd, "0:0").split("::")
    val groups = halves.filter(String::isNotEmpty).flatMap { it.split(':') }
    val isLongEnough = if (halves.size == 1) groups.size == 8 else halves.size == 2 && groups.size < 8
    return isLongEnough && groups.all(ipv6Group::matches)
}

/**
 * [text] if it is an IP address that only exists in a local network: a private or a link-local one. Null for anything else,
 * names included, so that nothing is ever looked up.
 */
internal fun localAddress(text: String): String? {
    if (!isIpAddress(text)) return null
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
