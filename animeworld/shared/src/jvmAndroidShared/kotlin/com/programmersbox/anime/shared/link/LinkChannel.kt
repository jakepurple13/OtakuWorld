package com.programmersbox.anime.shared.link

import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** The biggest frame either side sends. The transport should refuse bigger ones before it has read them. */
const val LINK_MAX_FRAME = 128 * 1024

/** Where the TV's WebSocket is. It closes everything else without an answer. */
const val LINK_PATH = "/link"

/** Nobody has shown a key yet: a hello has less than 100 bytes, a pair request or login a few hundred. */
private const val MAX_OPENING_FRAME = 256
private const val MAX_FIRST_MESSAGE = 4 * 1024

private const val RANDOM_BYTES = 32
private const val GO_ON: Byte = 0

// It comes from a stranger, so nothing that could do harm in a log or a list.
private val phoneIds = Regex("[A-Za-z0-9_-]{1,64}")

/** Whole binary frames, in order. What it throws counts as the end of the connection. */
interface LinkTransport {
    suspend fun send(frame: ByteArray)

    /** Null when the connection has ended. */
    suspend fun receive(): ByteArray?

    /**
     * Frames that [send] has accepted still go out first. Makes a [send] or [receive] that still waits end too, and
     * doesn't wait for the other side. May be called several times.
     */
    suspend fun close()
}

/** What the TV says to a phone that introduced itself. */
sealed interface TvAnswer {
    /** [baseKey] is a [pairingKey] or a [loginKey]. */
    class Accept(val baseKey: ByteArray) : TvAnswer
    class Refuse(val why: LinkRefusal) : TvAnswer
}

sealed interface OpenResult {
    class Open(val channel: LinkChannel, val phoneId: String) : OpenResult
    class Refused(val why: LinkRefusal) : OpenResult
}

/**
 * The TV's side of the opening. [answer] gets the phone's ID and whether it wants to pair. Null if the connection ended
 * or the other side doesn't speak this language. [transport] is closed unless the result is [OpenResult.Open].
 *
 * An open channel doesn't prove anything yet: whoever is there has shown the right key only when
 * [LinkChannel.incoming] gives its first message. There is no timeout here, but it can be cancelled.
 */
suspend fun openAsTv(transport: LinkTransport, answer: suspend (phoneId: String, pairing: Boolean) -> TvAnswer): OpenResult? =
    transport.closeIfItThrows { welcomePhone(transport, answer) }

private suspend fun welcomePhone(transport: LinkTransport, answer: suspend (phoneId: String, pairing: Boolean) -> TvAnswer): OpenResult? {
    suspend fun refuse(why: LinkRefusal): OpenResult {
        transport.trySend(byteArrayOf((why.ordinal + 1).toByte()))
        transport.end()
        return OpenResult.Refused(why)
    }

    val tvRandom = randomBytes(RANDOM_BYTES)
    if (!transport.trySend(byteArrayOf(LINK_VERSION.toByte()) + tvRandom)) return transport.end()

    val hello = transport.receiveOpening() ?: return transport.end()
    // The version comes first, because the rest may look different in another one.
    val version = hello.version()
    if (version != LINK_VERSION) return refuse(if (version < LINK_VERSION) LinkRefusal.PhoneTooOld else LinkRefusal.TvTooOld)
    if (hello.size <= 2 + RANDOM_BYTES || hello[1] !in 0..1) return transport.end()
    val pairing = hello[1] == true.toByte()
    val phoneRandom = hello.copyOfRange(2, 2 + RANDOM_BYTES)
    val phoneId = hello.decodeToString(startIndex = 2 + RANDOM_BYTES)
    if (!phoneIds.matches(phoneId)) return transport.end()

    val baseKey = when (val said = answer(phoneId, pairing)) {
        is TvAnswer.Refuse -> return refuse(said.why)
        is TvAnswer.Accept -> said.baseKey
    }
    if (!transport.trySend(byteArrayOf(GO_ON))) return transport.end()
    fun key(toTv: Boolean) = directionKey(baseKey, tvRandom, phoneRandom, LINK_VERSION, pairing, phoneId, toTv)
    val channel = LinkChannel(transport, sendKey = key(toTv = false), receiveKey = key(toTv = true)) {
        if (pairing) it is PairRequest else it is Login
    }
    return OpenResult.Open(channel, phoneId)
}

/**
 * The phone's side of the opening, with a [pairingKey] if it is [pairing] and a [loginKey] if not. The first message must
 * then be a [PairRequest] or a [Login]. Null if the connection ended or the other side doesn't speak this language.
 * [transport] is closed unless the result is [OpenResult.Open].
 *
 * Nobody can vouch for a refusal, because there is no key yet: don't delete anything because of one.
 */
suspend fun openAsPhone(transport: LinkTransport, phoneId: String, pairing: Boolean, baseKey: ByteArray): OpenResult? =
    transport.closeIfItThrows { greetTv(transport, phoneId, pairing, baseKey) }

private suspend fun greetTv(transport: LinkTransport, phoneId: String, pairing: Boolean, baseKey: ByteArray): OpenResult? {
    require(phoneIds.matches(phoneId)) { "A phone ID has 1 to 64 letters, digits, - and _" }

    val hello = transport.receiveOpening() ?: return transport.end()
    val version = hello.version()
    if (version != LINK_VERSION) {
        transport.end()
        return OpenResult.Refused(if (version < LINK_VERSION) LinkRefusal.TvTooOld else LinkRefusal.PhoneTooOld)
    }
    if (hello.size != 1 + RANDOM_BYTES) return transport.end()
    val tvRandom = hello.copyOfRange(1, hello.size)
    val phoneRandom = randomBytes(RANDOM_BYTES)
    val sent = transport.trySend(byteArrayOf(LINK_VERSION.toByte(), pairing.toByte()) + phoneRandom + phoneId.encodeToByteArray())
    if (!sent) return transport.end()

    val answer = transport.receiveOpening()?.singleOrNull() ?: return transport.end()
    if (answer != GO_ON) {
        transport.end()
        return LinkRefusal.entries.getOrNull(answer - 1)?.let(OpenResult::Refused)
    }
    fun key(toTv: Boolean) = directionKey(baseKey, tvRandom, phoneRandom, LINK_VERSION, pairing, phoneId, toTv)
    return OpenResult.Open(LinkChannel(transport, sendKey = key(toTv = true), receiveKey = key(toTv = false)), phoneId)
}

/** The encrypted connection, the same on both sides. A damaged, repeated or late message ends it. */
class LinkChannel internal constructor(
    private val transport: LinkTransport,
    private val sendKey: ByteArray,
    private val receiveKey: ByteArray,
    /** What the first message has to be; null if the other side has nothing to prove. */
    private val isFirst: ((LinkMessage?) -> Boolean)? = null,
) {
    private val sending = Mutex()
    private var sent = 0L
    private var received = 0L

    @Volatile
    private var trusted = isFirst == null

    @Volatile
    private var ended = false

    /**
     * False if the link has ended, or on the TV if the phone hasn't said its first message. Any number of callers may send
     * at once. True only says that the message is on its way. Cancelling doesn't end a send that waits for the
     * connection, only [close] does.
     *
     * @throws IllegalArgumentException if [message] doesn't fit into [LINK_MAX_FRAME], or holds a number that JSON
     * doesn't know (NaN, infinite); the link stays open
     */
    suspend fun send(message: LinkMessage): Boolean = sendBytes(message.encode())

    internal suspend fun sendBytes(plain: ByteArray): Boolean {
        val sealed = plain.size + 16
        require(sealed <= LINK_MAX_FRAME) { "The message has $sealed bytes, more than $LINK_MAX_FRAME" }
        return sending.withLock {
            // A message that has its number must go out, or the other side would miss it and end the link.
            withContext(NonCancellable) {
                if (ended || !trusted) return@withContext false
                transport.trySend(seal(sendKey, sent++, plain)).also { if (!it) close() }
            }
        }
    }

    /**
     * Completes when the link has ended, for whatever reason. Collect it once, for the life of the link, after taking the
     * first message if need be: a collector that is cancelled may take a message with it. Messages this version doesn't
     * know are left out.
     */
    val incoming: Flow<LinkMessage> = flow {
        while (!ended) {
            val frame = transport.tryReceive()
            val plain = frame?.takeIf { !ended && it.size <= if (trusted) LINK_MAX_FRAME else MAX_FIRST_MESSAGE }
                ?.let { unseal(receiveKey, received++, it) }
            val message = plain?.let(::decodeLinkMessage)
            if (plain == null || !trusted && isFirst?.invoke(message) == false) {
                close()
                break
            }
            trusted = true
            if (message != null) emit(message)
        }
    }

    suspend fun close() {
        ended = true
        transport.end()
    }
}

private fun ByteArray.version() = first().toInt() and 0xFF

private suspend fun LinkTransport.receiveOpening() = tryReceive()?.takeIf { it.size in 1..MAX_OPENING_FRAME }

// A closed WebSocket can throw a CancellationException although nobody cancelled this coroutine.

private suspend fun LinkTransport.trySend(frame: ByteArray): Boolean = try {
    send(frame)
    true
} catch (_: Exception) {
    currentCoroutineContext().ensureActive()
    false
}

private suspend fun LinkTransport.tryReceive(): ByteArray? = try {
    receive()
} catch (_: Exception) {
    currentCoroutineContext().ensureActive()
    null
}

private suspend fun LinkTransport.closeIfItThrows(opening: suspend () -> OpenResult?): OpenResult? = try {
    opening()
} catch (e: Throwable) {
    end()
    throw e
}

/** Closes it, also in a cancelled coroutine. Returns null as the result of an opening. */
private suspend fun LinkTransport.end(): OpenResult? {
    withContext(NonCancellable) {
        try {
            close()
        } catch (_: Exception) {
            // It is gone already.
        }
    }
    return null
}
