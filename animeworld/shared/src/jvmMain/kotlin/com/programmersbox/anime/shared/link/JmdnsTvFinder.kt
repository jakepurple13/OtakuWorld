package com.programmersbox.anime.shared.link

import com.programmersbox.anime.shared.logWarning
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.net.InetAddress
import java.util.UUID
import javax.jmdns.ServiceEvent
import javax.jmdns.ServiceListener
import javax.jmdns.impl.DNSRecord
import javax.jmdns.impl.DNSTaskStarter
import javax.jmdns.impl.JmDNSImpl
import javax.jmdns.impl.constants.DNSRecordClass
import javax.jmdns.impl.constants.DNSRecordType
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private const val TAG = "JmdnsTvFinder"
private const val SERVICE_TYPE = "_animeworld._tcp.local."

/** Between two looks at what jmDNS has heard. */
private val LOOK = 500.milliseconds

/** An answer can get lost, and jmDNS itself only asks when it starts. */
private const val LOOKS_UNTIL_ASKED_AGAIN = 30

/** After an error, for example because the user hasn't allowed the local network yet. */
private val TRY_AGAIN = 5.seconds

/** The first ones. Anybody in the network can announce as many as they like. */
private const val MAX_TVS = 100

/** jmDNS keeps what anybody announces, of any kind, some of it for good. With more than this it starts anew. */
private const val MAX_RECORDS = 10_000

/** Longer than jmDNS takes to recover from an error, which is about 5 s. */
private val RECOVERY = 20.seconds
private val RECOVERY_STEP = 100.milliseconds

/**
 * Finds what the TV app announces, on each of the [addresses]. Never completes: without an address, or after an error, it
 * has no TVs until it works again. When nobody collects it anymore, jmDNS takes a few seconds more to close.
 */
class JmdnsTvFinder internal constructor(
    private val addresses: Flow<List<InetAddress>>,
    private val maxRecords: Int = MAX_RECORDS,
    private val create: (InetAddress) -> JmDNSImpl,
) : TvFinder {

    constructor(addresses: Flow<List<InetAddress>> = lanAddresses()) : this(addresses, create = ::newJmdns)

    /** Outlives a search: closing takes seconds, and nobody should wait for that. */
    private val closing = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @OptIn(ExperimentalCoroutinesApi::class)
    override val open: Flow<List<OpenTv>> = addresses.distinctUntilChanged().flatMapLatest { all ->
        if (all.isEmpty()) flowOf(emptyList())
        // With Wi-Fi and Ethernet the same TV is found twice
        else combine(all.map(::tvsFrom)) { found -> found.flatMap { it }.distinct() }
    }.distinctUntilChanged().flowOn(Dispatchers.IO)

    private fun tvsFrom(address: InetAddress): Flow<List<OpenTv>> = flow {
        while (true) {
            emit(emptyList())
            val dns = triedOrNull { create(address) }
            if (dns != null) {
                try {
                    search(dns)
                } finally {
                    closing.launch { dns.end() }
                }
                emit(emptyList())
            }
            delay(TRY_AGAIN)
        }
    }

    /** Until jmDNS has an error. It would recover from some, but not ask again. */
    private suspend fun FlowCollector<List<OpenTv>>.search(dns: JmDNSImpl) {
        val added = AddedServices()
        // Makes jmDNS ask for TVs, and for the address of each one
        triedOrNull { dns.addServiceListener(SERVICE_TYPE, added) } ?: return
        var looks = 0
        while (!dns.isCanceling && !dns.isCanceled) {
            if (dns.isFull(added)) return logWarning(TAG, "Too many announcements in the network")
            emit(dns.tvs())
            delay(LOOK)
            if (++looks % LOOKS_UNTIL_ASKED_AGAIN == 0) triedOrNull { dns.renewServiceCollector(SERVICE_TYPE) } ?: return
        }
        logWarning(TAG, "The search for TVs had an error")
    }

    /**
     * Its cache forgets what has expired, but the types never go away, even those that were only announced as gone, and
     * neither does something of each service that was [added].
     */
    private fun JmDNSImpl.isFull(added: AddedServices) = added.count > maxRecords || serviceTypes.size > maxRecords ||
        serviceTypes.values.sumOf { it.size } > maxRecords || cache.allValues().size > maxRecords
}

/** Null after an error. jmDNS also throws an [IllegalStateException] when its timer has ended. */
private fun <T : Any> triedOrNull(action: () -> T): T? = try {
    action()
} catch (e: Exception) {
    logWarning(TAG, "Can't search for TVs", e)
    null
}

/** Counts them, also those that come back. */
private class AddedServices : ServiceListener {
    @Volatile
    var count = 0
        private set

    // jmDNS calls it on one thread only
    override fun serviceAdded(event: ServiceEvent) {
        count++
    }

    override fun serviceRemoved(event: ServiceEvent) = Unit
    override fun serviceResolved(event: ServiceEvent) = Unit
}

private fun newJmdns(address: InetAddress): JmDNSImpl {
    // jmDNS announces this name with the address, so it isn't the computer's
    val name = "animeworld-${UUID.randomUUID()}"
    // With a name in the address, jmDNS doesn't ask a DNS server for it
    return JmDNSImpl(InetAddress.getByAddress(name, address.address), name)
}

/**
 * The open TVs, the newest last. From the records themselves, because the listeners of jmDNS (3.6.5) don't tell when only the
 * port has changed, as each time the TV app comes back to the front, and tell up to 10 s late that a TV has left.
 */
private fun JmDNSImpl.tvs(): List<OpenTv> {
    val now = System.currentTimeMillis()
    fun records(name: String, type: DNSRecordType) = cache.getDNSEntryList(name, type, DNSRecordClass.CLASS_IN)
        .filterIsInstance<DNSRecord>().filterNot { it.isExpired(now) }

    return records(SERVICE_TYPE, DNSRecordType.TYPE_PTR).asSequence().mapNotNull { pointer ->
        val service = (pointer as DNSRecord.Pointer).alias
        try {
            val server = records(service, DNSRecordType.TYPE_SRV).lastOrNull()?.serviceInfo ?: return@mapNotNull null
            val text = records(service, DNSRecordType.TYPE_TXT).lastOrNull()?.serviceInfo ?: return@mapNotNull null
            announcedTv(
                name = service.dropLast(SERVICE_TYPE.length + 1),
                id = text.getPropertyString("id"),
                ip = text.getPropertyString("ip"),
                addresses = records(server.server, DNSRecordType.TYPE_A).flatMap { it.serviceInfo.inet4Addresses.toList() },
                port = server.port,
            )
        } catch (_: RuntimeException) {
            // jmDNS keeps some malformed records and fails when they are read
            null
        }
    }.take(MAX_TVS).toList()
}

/** Null if it can't be a TV in the local network. The TV only listens on [ip], and can have other [addresses]. */
internal fun announcedTv(name: String, id: String?, ip: String?, addresses: List<InetAddress>, port: Int): OpenTv? {
    val address = ip?.takeIf(ipv4::matches)?.let(::localAddress)
        ?: addresses.firstNotNullOfOrNull { localAddress(it.hostAddress) }
        ?: return null
    return OpenTv(id ?: return null, cleanTvName(name), address, port).takeIf { it.isWellFormed() }
}

/** Closes it for good. While jmDNS recovers from an error, [JmDNSImpl.close] does nothing, and its threads would stay. */
internal suspend fun JmDNSImpl.end() {
    withTimeoutOrNull(RECOVERY) {
        while (true) {
            try {
                close()
            } catch (e: RuntimeException) {
                logWarning(TAG, "jmDNS didn't close", e)
            }
            // Recovering closes the socket too, and opens another one at once
            if (socket == null) {
                delay(RECOVERY_STEP)
                if (socket == null) break
            }
            delay(RECOVERY_STEP)
        }
    }
    if (isCanceled) return
    // It gave up in the middle
    cancelTimer()
    cancelStateTimer()
    DNSTaskStarter.Factory.getInstance().disposeStarter(this)
}
