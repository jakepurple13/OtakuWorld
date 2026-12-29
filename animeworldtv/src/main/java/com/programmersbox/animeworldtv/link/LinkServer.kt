package com.programmersbox.animeworldtv.link

import android.util.Log
import com.programmersbox.anime.shared.link.Control
import com.programmersbox.anime.shared.link.LinkChannel
import com.programmersbox.anime.shared.link.LinkInvite
import com.programmersbox.anime.shared.link.LinkMessage
import com.programmersbox.anime.shared.link.LinkMode
import com.programmersbox.anime.shared.link.LinkRefusal
import com.programmersbox.anime.shared.link.Login
import com.programmersbox.anime.shared.link.MatchConfirmed
import com.programmersbox.anime.shared.link.MatchRequest
import com.programmersbox.anime.shared.link.OpenResult
import com.programmersbox.anime.shared.link.PairRequest
import com.programmersbox.anime.shared.link.Play
import com.programmersbox.anime.shared.link.PlayFailed
import com.programmersbox.anime.shared.link.PlayerState
import com.programmersbox.anime.shared.link.TvAnswer
import com.programmersbox.anime.shared.link.TypeText
import com.programmersbox.anime.shared.link.Typing
import com.programmersbox.anime.shared.link.Welcome
import com.programmersbox.anime.shared.link.loginKey
import com.programmersbox.anime.shared.link.newLinkSecret
import com.programmersbox.anime.shared.link.openAsTv
import com.programmersbox.anime.shared.link.pairingKey
import io.ktor.network.selector.SelectorManager
import io.ktor.network.sockets.InetSocketAddress
import io.ktor.network.sockets.ServerSocket
import io.ktor.network.sockets.Socket
import io.ktor.network.sockets.aSocket
import io.ktor.network.sockets.isClosed
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.security.MessageDigest
import java.security.SecureRandom
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

private const val TAG = "LinkServer"

/** Connections that haven't logged in. For one more, the oldest of the device with the most has to go. */
private const val MAX_STRANGERS = 8
private const val MAX_WRONG_CODES = 10
private const val MAX_NAME = 40

/** Exchanges of keys with computers, one after the other, that didn't end in a link. */
private const val MAX_FAILED_MATCHES = 3

/** What waits for a phone. One that falls further behind is disconnected. */
private const val MAX_WAITING_MESSAGES = 64

internal val CODE_LIFETIME = 5.minutes

private val NotInNames = setOf(CharCategory.FORMAT, CharCategory.LINE_SEPARATOR, CharCategory.PARAGRAPH_SEPARATOR)

/** How long an address has to wait after "Don't link" or no answer. */
private val WAIT_AFTER_NO = 1.minutes

class FromPhone(val phoneId: String, val message: LinkMessage)

/** A computer that wants to be linked. The user has to see the same [number] there. */
class LinkQuestion(val name: String, val number: String) {
    private val _isConfirmed = MutableStateFlow(false)

    /** False until the computer said that the numbers match. */
    val isConfirmed: StateFlow<Boolean> = _isConfirmed.asStateFlow()

    /** Whether the user has said yes, and not taken it back. */
    @get:Synchronized
    internal var isAccepted = false
        private set

    /** True once both have said yes, or false after the user's no. Only decided here, so that no two answers can both count. */
    internal val decision = CompletableDeferred<Boolean>()

    /** A no is final. A yes can be taken back until the computer has confirmed too. Nothing counts once the question is gone. */
    @Synchronized
    fun answer(link: Boolean) {
        if (decision.isCompleted) return
        isAccepted = link
        if (link) decideIfBothAgree() else decision.complete(false)
    }

    /** False if it had said so already. */
    @Synchronized
    internal fun confirm(): Boolean = _isConfirmed.compareAndSet(expect = false, update = true).also { decideIfBothAgree() }

    private fun decideIfBothAgree() {
        if (isAccepted && isConfirmed.value) decision.complete(true)
    }

    override fun toString() = "LinkQuestion(…)"
}

/**
 * The TV's side of the link: one WebSocket on the local network. Whoever connects is a stranger until they have shown the
 * code of [invite] or the token of a linked phone, or the user has said yes to the [question]. Until then they get nothing
 * but a reason to go.
 *
 * Ktor's own server isn't used: it has no limit for connections, and keeps one open as long as the other side wants.
 *
 * @param patience how long a stranger has to log in, from the first byte to [Welcome]. For a computer that wants to be
 * linked, until its [MatchRequest]
 * @param answerTime how long the [question] stays after that
 */
class LinkServer(
    private val phones: LinkedPhones,
    val tvName: String,
    private val clock: Clock = Clock.System,
    private val patience: Duration = 10.seconds,
    private val pingEvery: Duration = 15.seconds,
    private val answerTime: Duration = 60.seconds,
) {
    private class Run(val address: String, val port: Int, val tvId: String, val socket: ServerSocket, val scope: CoroutineScope) {
        /** The computer that has an exchange or its question, from the start of the exchange. There is only one at a time. */
        var matching: Stranger? = null
    }

    private class Invite(val code: String, val secret: String, val until: Instant) {
        var wrongCodes = 0
    }

    /** [number] counts up, so that of two connections of one phone the newer one is known. */
    private class Stranger(val socket: Socket, val number: Int) {
        // Null if it is gone already
        val address = runCatching { (socket.remoteAddress as InetSocketAddress).resolveAddress()?.toList() }.getOrNull()
    }

    private sealed interface Arrival

    private class Guest(val phone: LinkedPhone, val channel: LinkChannel, val takesBackups: Boolean) : Arrival

    /** Has a channel, but nobody has compared the [number] yet. */
    private class Computer(val phone: LinkedPhone, val number: String, val channel: LinkChannel) : Arrival

    private enum class Outcome { BothSure, Declined, Left }

    private class Connection(val number: Int, val phone: LinkedPhone, val takesBackups: Boolean, val job: Job) {
        val waiting = Channel<LinkMessage>(MAX_WAITING_MESSAGES)
    }

    // Guards everything that changes, except in start and stop themselves
    private val lock = Any()
    private val strangers = mutableListOf<Stranger>()
    private val connections = mutableMapOf<String, Connection>()

    // These two stay when the server stops: whoever can interrupt the network could otherwise go on trying

    /** Exchanges in a row. Each counts from its start, so it doesn't matter how it ends. */
    private var failedMatches = 0

    /** Until when an address has to wait. */
    private val waits = mutableMapOf<List<Byte>?, Instant>()
    private val _hasInvite = MutableStateFlow(false)
    private var invite: Invite? = null
        set(value) {
            field = value
            _hasInvite.value = value != null
        }

    @Volatile
    private var run: Run? = null

    /** Null while stopped. */
    val port: Int? get() = run?.port

    private val _openPort = MutableStateFlow<Int?>(null)

    /** As [port]. It also turns null when the server ends by itself. */
    val openPort: StateFlow<Int?> = _openPort.asStateFlow()

    /** The ID that phones know this TV by. Null while stopped. */
    val tvId: String? get() = run?.tvId

    /** Whether a phone can still use the last [invite]. One that ran out only counts as gone once a phone tried it. */
    val hasInvite: StateFlow<Boolean> = _hasInvite.asStateFlow()

    private val _question = MutableStateFlow<LinkQuestion?>(null)

    /** What the user has to answer now, if anything. */
    val question: StateFlow<LinkQuestion?> = _question.asStateFlow()

    /** Whether a question may be shown now. Asked on the server's threads. No, as long as nothing can show one. */
    @Volatile
    var mayAsk: () -> Boolean = { false }

    private val _connected = MutableStateFlow(emptySet<String>())

    /** The IDs of the phones that are let in. */
    val connected: StateFlow<Set<String>> = _connected.asStateFlow()

    private val _takeBackups = MutableStateFlow(emptySet<String>())

    /** Those of [connected] that know what to do with a backup. */
    val takeBackups: StateFlow<Set<String>> = _takeBackups.asStateFlow()

    private val _joined = MutableSharedFlow<String>(extraBufferCapacity = MAX_WAITING_MESSAGES)

    /** The ID of each phone that is let in, also of one that comes back before its old connection has ended. */
    val joined: SharedFlow<String> = _joined.asSharedFlow()

    private val _messages = MutableSharedFlow<FromPhone>(extraBufferCapacity = MAX_WAITING_MESSAGES)

    /** Without what a computer may not send. A collector that takes long holds up the phones. */
    val messages: SharedFlow<FromPhone> = _messages.asSharedFlow()

    /**
     * Listens on a free port of [address], and only there. Not for the main thread.
     *
     * @throws IOException if that isn't possible
     */
    @Synchronized
    fun start(address: String) {
        if (run?.address == address) return
        stop()
        val started = runBlocking {
            val tvId = phones.tvId()
            val selector = SelectorManager(Dispatchers.IO)
            val socket = try {
                aSocket(selector).tcp().bind(address, 0)
            } catch (e: Throwable) {
                selector.close()
                throw e
            }
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + quietly)
            // After the last connection
            scope.coroutineContext.job.invokeOnCompletion { selector.close() }
            Run(address, (socket.localAddress as InetSocketAddress).port, tvId, socket, scope)
        }
        run = started
        _openPort.value = started.port
        started.scope.launch {
            try {
                acceptAll(started)
            } finally {
                // Nobody can connect anymore, whatever the reason. The next start makes a new one.
                stop(started)
            }
        }
        started.scope.launch { phones.phones.collect { dropRemoved() } }
    }

    /** Computers may ask again, whatever failed before. Only for when the user opens the app. */
    fun forgetFailures() = synchronized(lock) {
        // One that is under way still counts
        failedMatches = if (run?.matching == null) 0 else 1
        waits.clear()
    }

    fun stop() {
        run?.let(::stop)
    }

    @Synchronized
    private fun stop(stopped: Run) {
        if (run !== stopped) return
        synchronized(lock) {
            run = null
            invite = null
            _question.value = null
            connections.clear()
            showConnected()
            _openPort.value = null
        }
        stopped.socket.close()
        stopped.scope.cancel()
    }

    /**
     * A new code, for five minutes and one phone. The one before stops working. Null while stopped.
     *
     * @param forSetup the phone asks at once what to send
     */
    fun invite(forSetup: Boolean = false): LinkInvite? {
        val new = Invite(
            code = SecureRandom().nextInt(1_000_000).toString().padStart(6, '0'),
            secret = newLinkSecret(),
            until = clock.now() + CODE_LIFETIME,
        )
        val now = synchronized(lock) { run?.also { invite = new } } ?: return null
        return LinkInvite(now.address, now.port, now.tvId, tvName, new.code, new.secret, forSetup)
    }

    /**
     * Doesn't wait for the phones. Without [phoneId], it goes to all of them. A computer only gets what is for one: it can
     * have come under the ID of the phone that this was meant for.
     */
    suspend fun send(message: LinkMessage, phoneId: String? = null) {
        val to = synchronized(lock) { connections.values.filter { (phoneId == null || it.phone.id == phoneId) && message.isAllowedTo(it.phone) } }
        to.forEach { if (it.waiting.trySend(message).isFailure) drop(it) }
    }

    // region Strangers

    private suspend fun acceptAll(run: Run) {
        var accepted = 0
        while (true) {
            val stranger = try {
                Stranger(run.socket.accept(), accepted++)
            } catch (_: IOException) {
                if (run.socket.isClosed) return
                // Such as too many open files
                delay(100.milliseconds)
                continue
            }
            val tooMany = synchronized(lock) {
                strangers += stranger
                // Not the computer that the user is asked about, or a flood could end that
                if (strangers.size > MAX_STRANGERS) (strangers - setOfNotNull(run.matching)).firstOfMost { it.address }.also { strangers -= it }
                else null
            }
            tooMany?.socket?.cut()
            run.scope.launch { serve(run, stranger) }.invokeOnCompletion {
                synchronized(lock) { strangers -= stranger }
                stranger.socket.cut()
            }
        }
    }

    private suspend fun serve(run: Run, stranger: Stranger) {
        var link: LinkSocket? = null
        try {
            val arrival = withTimeoutOrNull(patience) {
                LinkSocket.accept(stranger.socket, Dispatchers.IO + quietly, silence = pingEvery * 3)?.let {
                    link = it
                    letIn(run, stranger, it)
                }
            }
            val guest = when (arrival) {
                is Computer -> ask(run, stranger, link!!, arrival)
                is Guest -> arrival
                null -> null
            }
            if (guest != null) talk(run, stranger, link!!, guest)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Mostly somebody who left, or doesn't speak HTTP
            Log.d(TAG, "Connection ended: ${e::class.simpleName}")
        } finally {
            endMatching(run, stranger)
            withContext(NonCancellable) { link?.finish() }
        }
    }

    /** Null if there is no reason to let them in, nor to ask the user. */
    private suspend fun letIn(run: Run, stranger: Stranger, link: LinkSocket): Arrival? {
        var invited: Invite? = null
        var known: LinkedPhone? = null
        val opened = openAsTv(link) { phoneId, mode ->
            when (mode) {
                LinkMode.Pair -> {
                    invited = synchronized(lock) { usableInvite() }
                    invited?.let { TvAnswer.Accept(pairingKey(it.secret)) } ?: TvAnswer.Refuse(LinkRefusal.CodeExpired)
                }

                LinkMode.Login -> {
                    known = phones.find(phoneId)
                    known?.let { TvAnswer.Accept(loginKey(it.secret, it.token)) } ?: TvAnswer.Refuse(LinkRefusal.NotPaired)
                }

                LinkMode.Match -> when {
                    !mayAsk() -> TvAnswer.Refuse(LinkRefusal.InUse)
                    !startMatching(run, stranger) -> TvAnswer.Refuse(LinkRefusal.Busy)
                    else -> TvAnswer.Match
                }
            }
        } as? OpenResult.Open ?: return null

        // Only somebody with the key gets this far. After an exchange that proves nothing
        val first = opened.channel.incoming.firstOrNull()
        opened.match?.let { match ->
            val name = cleanName((first as? MatchRequest ?: return null).name, "Computer")
            val phone = LinkedPhone(opened.phoneId, name, newLinkSecret(), match.secret, clock.now().toEpochMilliseconds(), isComputer = true)
            return Computer(phone, match.number, opened.channel)
        }
        val invite = invited
        return when {
            first is PairRequest && invite != null && useUp(invite, first.code) ->
                link(LinkedPhone(opened.phoneId, cleanName(first.phoneName, "Phone"), newLinkSecret(), invite.secret, clock.now().toEpochMilliseconds()), opened.channel)

            first is Login -> known?.takeIf { isSame(first.token, it.token) && opened.channel.send(Welcome(tvName)) }
            else -> null
        }?.let { Guest(it, opened.channel, takesBackups = (first as? Login)?.takesBackups ?: (first as PairRequest).takesBackups) }
    }

    /** Takes the only place for a computer. Every exchange has to come through here, or somebody could repeat it unseen. */
    private fun startMatching(run: Run, stranger: Stranger): Boolean = synchronized(lock) {
        val hasToWait = waits[stranger.address]?.let { clock.now() < it } == true
        if (run.matching != null || hasToWait || failedMatches >= MAX_FAILED_MATCHES) return false
        run.matching = stranger
        failedMatches++
        true
    }

    private fun endMatching(run: Run, stranger: Stranger) = synchronized(lock) {
        if (run.matching === stranger) run.matching = null
    }

    /** Null unless the user has said yes both here and there. */
    private suspend fun ask(run: Run, stranger: Stranger, link: LinkSocket, computer: Computer): Guest? {
        // Something may play since the exchange began
        if (!mayAsk()) return null
        val question = LinkQuestion(computer.phone.name, computer.number)
        synchronized(lock) {
            if (this.run !== run) return null
            _question.value = question
        }
        val outcome = try {
            withTimeoutOrNull(answerTime) { outcome(question, link, computer.channel) }
        } finally {
            _question.compareAndSet(question, null)
        }
        if (outcome == Outcome.Declined || outcome == null) synchronized(lock) { waits[stranger.address] = clock.now() + WAIT_AFTER_NO }
        if (outcome != Outcome.BothSure) return null

        val phone = withTimeoutOrNull(patience) { link(computer.phone, computer.channel) } ?: return null
        synchronized(lock) { failedMatches = 0 }
        return Guest(phone, computer.channel, takesBackups = false)
    }

    private suspend fun outcome(question: LinkQuestion, link: LinkSocket, channel: LinkChannel): Outcome = coroutineScope {
        launch { keepPinging(link) }
        // Ends when the computer hangs up, or says anything but one MatchConfirmed
        val listening = launch { channel.incoming.takeWhile { it is MatchConfirmed && question.confirm() }.collect() }
        val answer = async { question.decision.await() }
        select {
            // The first one wins if both are there
            listening.onJoin { Outcome.Left }
            answer.onAwait { if (it) Outcome.BothSure else Outcome.Declined }
        }.also { coroutineContext.cancelChildren() }
    }

    /** Null if the phone didn't get its token. Then it isn't linked either. */
    private suspend fun link(phone: LinkedPhone, channel: LinkChannel): LinkedPhone? {
        val before = phones.find(phone.id)
        var isWelcome = false
        try {
            phones.add(phone)
            isWelcome = channel.send(Welcome(tvName, phone.token, tvId))
        } finally {
            if (!isWelcome) withContext(NonCancellable) { phones.undo(phone, before) }
        }
        return phone.takeIf { isWelcome }
    }

    /** Drops one that has run out, so that [hasInvite] tells. Needs the [lock]. */
    private fun usableInvite(): Invite? {
        if (invite?.let { clock.now() >= it.until } == true) invite = null
        return invite
    }

    private fun useUp(invite: Invite, code: String): Boolean = synchronized(lock) {
        when {
            // Replaced, or used by a phone that was faster
            usableInvite() !== invite -> false
            isSame(code, invite.code) -> true.also { this.invite = null }
            else -> false.also { if (++invite.wrongCodes >= MAX_WRONG_CODES) this.invite = null }
        }
    }

    /** Takes as long for a wrong one as for the right one, so nobody can find it letter by letter. */
    private fun isSame(one: String, other: String) = MessageDigest.isEqual(one.toByteArray(), other.toByteArray())

    /** On one line, and without format characters: some of them turn around the text that follows. */
    private fun cleanName(name: String, fallback: String) =
        name.filterNot { it.isISOControl() || it.category in NotInNames }.trim().take(MAX_NAME).ifEmpty { fallback }

    // endregion

    // region Phones that are let in

    private suspend fun talk(run: Run, stranger: Stranger, link: LinkSocket, guest: Guest) {
        // A computer gets no backup, whatever it says
        val connection = Connection(stranger.number, guest.phone, guest.takesBackups && !guest.phone.isComputer, currentCoroutineContext().job)
        val older = synchronized(lock) {
            if (this.run !== run) return
            // A phone logs in as soon as it is linked, which can be before the connection that linked it gets here
            if (connections[guest.phone.id]?.let { it.number > stranger.number } == true) return
            strangers -= stranger
            endMatching(run, stranger)
            connections.put(guest.phone.id, connection).also { showConnected() }
        }
        older?.job?.cancel()
        // Not children of this one: a send that is stuck only ends when the connection does
        val helpers = listOf(
            run.scope.launch { for (message in connection.waiting) if (!pass(message, guest.channel)) break },
            run.scope.launch { keepPinging(link) },
        )
        try {
            // It may have been removed since its login
            if (!isLinked(guest.phone)) return
            _joined.tryEmit(guest.phone.id)
            guest.channel.incoming.collect { message ->
                if (message.isAllowedFrom(guest.phone)) _messages.emit(FromPhone(guest.phone.id, message))
            }
        } finally {
            helpers.forEach(Job::cancel)
            forget(connection)
            guest.channel.close()
        }
    }

    /** Of a computer only what is listed here, so that a new kind of message isn't allowed by accident. */
    private fun LinkMessage.isAllowedFrom(phone: LinkedPhone) =
        if (phone.isComputer) this is Play || this is Control || this is TypeText
        else this !is PairRequest && this !is Login && this !is MatchRequest && this !is MatchConfirmed

    /** As [isAllowedFrom], in the other direction. */
    private fun LinkMessage.isAllowedTo(phone: LinkedPhone) =
        !phone.isComputer || this is PlayerState || this is PlayFailed || this is Typing

    private suspend fun keepPinging(link: LinkSocket) {
        while (true) {
            delay(pingEvery)
            link.ping()
        }
    }

    private suspend fun pass(message: LinkMessage, channel: LinkChannel): Boolean = try {
        channel.send(message)
    } catch (e: IllegalArgumentException) {
        Log.e(TAG, "A ${message::class.simpleName} can't be sent", e)
        true
    }

    private suspend fun isLinked(phone: LinkedPhone) = phones.find(phone.id)?.token == phone.token

    private suspend fun dropRemoved() {
        synchronized(lock) { connections.values.toList() }.filterNot { isLinked(it.phone) }.forEach(::drop)
    }

    private fun drop(connection: Connection) {
        forget(connection)
        connection.job.cancel()
    }

    private fun forget(connection: Connection) = synchronized(lock) {
        // A newer connection of the same phone stays
        if (connections.remove(connection.phone.id, connection)) showConnected()
    }

    /** Needs the [lock]. */
    private fun showConnected() {
        _connected.value = connections.keys.toSet()
        _takeBackups.value = connections.values.filter { it.takesBackups }.mapTo(mutableSetOf()) { it.phone.id }
    }

    // endregion

    private companion object {
        /** What goes wrong in one connection must not end the app. The connection ends by itself. */
        val quietly = CoroutineExceptionHandler { _, e -> Log.w(TAG, "Connection failed: ${e::class.simpleName}") }
    }
}

/** The first of those that share a [key] with the most others. */
internal fun <T, K> List<T>.firstOfMost(key: (T) -> K): T = groupBy(key).values.maxBy { it.size }.first()
