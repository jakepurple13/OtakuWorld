package com.programmersbox.anime.shared.link

import com.programmersbox.anime.shared.logDebug
import com.programmersbox.anime.shared.logWarning
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.engine.cio.endpoint
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.websocket.CloseReason
import io.ktor.websocket.DefaultWebSocketSession
import io.ktor.websocket.Frame
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.produceIn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

private const val TAG = "TvLink"

/** Frames that wait in either direction. Whoever is there may not be the TV, so there has to be a limit. */
private const val WAITING_FRAMES = 4
private const val WAITING_MESSAGES = 64

/** Dead connections are noticed after three of them. */
private val PING_EVERY = 15.seconds
private val GOODBYE = 1.seconds

/** How long the TV used last may take to show up after another one was found. */
private val HEAD_START = 2.seconds
private val SEARCH_AGAIN = 8.seconds

/** So many entries of one TV are tried without a pause, and before a new search. Anybody can announce more of them. */
private const val ENTRIES_AT_ONCE = 4
private const val ENTRIES_A_ROUND = 16

/** The most that [TvLink.newTvs] shows. The first ones, so that more of them can't push out a real one. */
private const val MAX_NEW_TVS = 50

/** A real one is a third of it. It is saved, so there has to be a limit. */
private const val MAX_TOKEN = 128

sealed interface LinkStatus {
    /** Not connected, and nothing to say about it: in the background, without a linked TV, or no TV is open. */
    data object Off : LinkStatus
    class Connecting(val tv: LinkedTv) : LinkStatus

    /** [address] is the one the TV was reached at. */
    class Connected(val tv: LinkedTv, val address: String? = null) : LinkStatus

    /** It comes back by itself when the TV does. */
    class Lost(val tv: LinkedTv) : LinkStatus

    /** The TV isn't tried again until the app comes back or links it again. Without a [tv], it was about a new one. */
    class Refused(val tv: LinkedTv?, val why: LinkRefusal) : LinkStatus
}

internal val LinkStatus.tv: LinkedTv?
    get() = when (this) {
        LinkStatus.Off -> null
        is LinkStatus.Connecting -> tv
        is LinkStatus.Connected -> tv
        is LinkStatus.Lost -> tv
        is LinkStatus.Refused -> tv
    }

/** Why a TV couldn't be linked. The [message] is for the user. */
class LinkException(override val message: String, val why: LinkRefusal? = null) : Exception(message)

/**
 * The phone's side of the link, or the desktop app's. Connects to a linked TV while the app is in the foreground, and again
 * after the connection was lost. Of several open TVs it takes the chosen one, or else the one that was linked or used last,
 * unless that can't be reached. Without a linked TV it does nothing, unless somebody collects [newTvs].
 *
 * @param phoneName what the TV calls this device. Asked in the background, because it can take a moment
 * @param patience for the connection, the opening and the TV's [Welcome] together, and then for each frame that the TV takes
 * @param retryAfter how long to wait before each new try; the last one counts for all that follow
 * @param answerTime how long [match] waits for the people. The TV stops asking after 60 s and may take 10 s more to save. A TV
 * that stops reading can add one [patience]
 * @param takesBackups whether this device knows what to do with a backup of the TV
 * @param localAddress null for an address that must not be connected to; only tests need another one
 */
open class TvLink(
    private val tvs: LinkedTvs,
    private val finder: TvFinder,
    scope: CoroutineScope,
    private val phoneName: () -> String,
    private val patience: Duration = 10.seconds,
    private val retryAfter: List<Duration> = listOf(1.seconds, 2.seconds, 4.seconds, 8.seconds),
    private val answerTime: Duration = 70.seconds,
    private val takesBackups: Boolean = true,
    private val localAddress: (String) -> String? = ::localAddress,
) {
    /**
     * As long as the app is in the foreground or somebody collects [newTvs], or until another TV is linked, which is then
     * connected [first].
     */
    private class Run(val first: OpenTv? = null)

    private val run = MutableStateFlow<Run?>(null)
    private val _inForeground = MutableStateFlow(false)
    val inForeground: StateFlow<Boolean> = _inForeground.asStateFlow()
    private var keepOn = false
    private var looksForNew = false

    private val found = MutableStateFlow(emptyList<OpenTv>())

    /** What the search before this one found, until this one had time to find it too. */
    private val foundBefore = MutableStateFlow(emptyList<OpenTv>())
    private val searches = MutableStateFlow(0)
    private val refused = MutableStateFlow(emptySet<String>())

    /** The linked TVs that said they don't know this device, until they let it in again. */
    private val forgotten = MutableStateFlow(emptySet<String>())

    private class Connection(val status: LinkStatus.Connected, val channel: LinkChannel)

    @Volatile
    private var connection: Connection? = null

    private val _openTvs = MutableStateFlow(emptyList<LinkedTv>())

    /**
     * The linked TVs that are open now. While one is connected, others are only looked for if somebody collects this. While
     * somebody collects [newTvs], a TV that doesn't know this device anymore is in there instead.
     */
    val openTvs: StateFlow<List<LinkedTv>> = _openTvs.asStateFlow()

    private val _knownTvs = MutableStateFlow(emptyList<LinkedTv>())

    /** As [openTvs], but whoever collects this keeps no search going. */
    val knownTvs: StateFlow<List<LinkedTv>> = _knownTvs.asStateFlow()

    private val _newTvs = MutableStateFlow(emptyList<OpenTv>())

    /**
     * TVs that are open and not linked yet, or that don't know this device anymore. Whoever collects it keeps a search going,
     * also in the background. Then a linked TV is connected too. Anybody in the network can be in here under any name: only
     * [match] shows who it is.
     */
    val newTvs: StateFlow<List<OpenTv>> = _newTvs.asStateFlow()

    private val _isUnreadable = MutableStateFlow(false)

    /** Whether the linked TVs couldn't be read the last time. Then nothing is searched until [readAgain]. */
    val isUnreadable: StateFlow<Boolean> = _isUnreadable.asStateFlow()

    private val _chosen = MutableStateFlow<String?>(null)

    /** The ID of the only TV to connect to. Null for any, also after that TV was removed or another one was linked. */
    val chosen: StateFlow<String?> = _chosen.asStateFlow()

    /** Changes when the tries have to start over with another TV. */
    private val turns = MutableStateFlow(0)

    private val _status = MutableStateFlow<LinkStatus>(LinkStatus.Off)
    val status: StateFlow<LinkStatus> = _status.asStateFlow()

    private val _messages = MutableSharedFlow<LinkMessage>(extraBufferCapacity = WAITING_MESSAGES)

    /** No replay. A collector that takes long holds up the TV, and after 45 s it ends the connection. */
    val messages: SharedFlow<LinkMessage> = _messages.asSharedFlow()

    init {
        scope.launch { _newTvs.subscriptionCount.map { it > 0 }.distinctUntilChanged().collect(::lookForNew) }
        scope.launch {
            run.collectLatest { run ->
                try {
                    if (run != null) stayConnected(run.first)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // Such as a key store that doesn't work. The next run tries again.
                    _isUnreadable.value = true
                    logWarning(TAG, "The linked TVs can't be read", e)
                } finally {
                    // Also if the next run follows at once: it has to start from here
                    _status.value = LinkStatus.Off
                }
            }
        }
    }

    @Synchronized
    fun setForeground(foreground: Boolean) {
        _inForeground.value = foreground
        follow()
    }

    /** Stays connected in the background, while the TV plays something for this phone. */
    @Synchronized
    fun keep(on: Boolean) {
        keepOn = on
        follow()
    }

    @Synchronized
    private fun lookForNew(on: Boolean) {
        looksForNew = on
        follow()
    }

    /** Connects to this linked TV and to no other, also after the connection was lost. Null leaves the connection as it is. */
    @Synchronized
    fun choose(deviceId: String?) {
        _chosen.value = deviceId
        val status = _status.value
        val isUnderWay = status.tv?.deviceId == deviceId && (status is LinkStatus.Connected || status is LinkStatus.Connecting)
        if (deviceId == null || isUnderWay) return
        // The reason was about an earlier try
        _status.update { if (it is LinkStatus.Refused) LinkStatus.Off else it }
        turns.update { it + 1 }
    }

    /** A search doesn't notice when it is allowed on the local network. */
    fun searchAgain() = searches.update { it + 1 }

    /** Tries it again if [isUnreadable]. */
    @Synchronized
    fun readAgain() {
        if (_isUnreadable.value && run.value != null) run.value = Run()
    }

    private fun follow() {
        if (!_inForeground.value && !keepOn && !looksForNew) run.value = null else if (run.value == null) run.value = Run()
    }

    @Synchronized
    private fun connectNow(tv: OpenTv) {
        _chosen.update { id -> id?.takeIf { it == tv.deviceId } }
        if (run.value != null) run.value = Run(tv)
    }

    /** False if no TV is connected. True only says that the message is on its way. */
    open suspend fun send(message: LinkMessage): Boolean = connection?.channel?.send(message) ?: false

    /** As above, but only while [to] is still the [status]. So it can't get to another TV, or to the same one after a break. */
    open suspend fun send(message: LinkMessage, to: LinkStatus.Connected): Boolean =
        connection?.takeIf { it.status === to }?.channel?.send(message) ?: false

    // region Linking

    /** Links the TV that showed [invite]. Fails with a [LinkException]. */
    suspend fun pair(invite: LinkInvite): Result<LinkedTv> = linking(thisDevice = "phone") { link(invite) }

    /**
     * Links [tv]. [compare] gets the number once both sides have it, and returns whether the user says it matches. It is called
     * on a background thread, and cancelled when the TV hangs up. Fails with a [LinkException]. Cancelling hangs up.
     */
    suspend fun match(tv: OpenTv, compare: suspend (number: String) -> Boolean): Result<LinkedTv> =
        linking(thisDevice = "computer") { link(tv, compare) }

    private suspend fun linking(thisDevice: String, link: suspend () -> LinkedTv): Result<LinkedTv> = withContext(Dispatchers.IO) {
        try {
            Result.success(link())
        } catch (e: LinkException) {
            // While a linked TV is connected or tried, the status stays about that one
            if (e.why != null) _status.update {
                if (it is LinkStatus.Off || it is LinkStatus.Refused) LinkStatus.Refused(null, e.why) else it
            }
            Result.failure(e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logWarning(TAG, "The TV can't be saved", e)
            Result.failure(LinkException("Couldn't save the TV on this $thisDevice."))
        }
    }

    private suspend fun link(invite: LinkInvite): LinkedTv {
        val address = localAddress(invite.address) ?: throw LinkException("This code isn't from a TV in your network.")
        return dial(address, invite.port, LinkMode.Pair, pairingKey(invite.secret), PairRequest(invite.code, phoneName(), takesBackups)) { answer ->
            val welcome = when (answer) {
                is Answer.Welcomed -> answer.welcome
                is Answer.Refused -> throw LinkException(answer.why.explain(), answer.why)
                Answer.Ended, is Answer.Unproven -> null
                Answer.Unreachable -> throw LinkException("Couldn't reach the TV. Are both on the same Wi-Fi?")
            }
            // The TV hangs up without a reason if the code or its secret is an old one
            val token = welcome?.usableToken() ?: throw LinkException(OLD_CODE)
            LinkedTv(invite.deviceId, welcome.tvName, token, invite.secret).also { remember(it, address, invite.port) }
        }
    }

    private suspend fun link(tv: OpenTv, compare: suspend (String) -> Boolean): LinkedTv {
        val address = localAddress(tv.address)?.takeIf { tv.isWellFormed() } ?: throw LinkException(LINKING_FAILED)
        return dial(address, tv.port, LinkMode.Match, null, MatchRequest(phoneName())) { answer ->
            val open = when (answer) {
                is Answer.Unproven -> answer
                is Answer.Refused -> throw LinkException(answer.why.explainMatch(), answer.why)
                Answer.Unreachable -> throw LinkException("Couldn't reach the TV. Are both on the same network?")
                Answer.Ended, is Answer.Welcomed -> throw LinkException(LINKING_FAILED)
            }
            // The TV doesn't say whether its user declined or didn't answer
            val welcome = withTimeoutOrNull(answerTime) { confirm(open, compare) } ?: throw LinkException("The TV wasn't linked.")
            val token = welcome.usableToken() ?: throw LinkException(LINKING_FAILED)
            // Anybody can announce this TV's address under another ID. An older TV doesn't say its own
            val tvId = welcome.tvId ?: tv.deviceId
            // Nor may a TV take the place of another one by saying that one's ID
            val isAnothers = tvId != tv.deviceId && tvs.tvs.first().any { it.deviceId == tvId }
            if (!linkIds.matches(tvId) || isAnothers) throw LinkException(LINKING_FAILED)
            LinkedTv(tvId, cleanTvName(welcome.tvName), token, open.match.secret).also { remember(it, address, tv.port) }
        }
    }

    /** What the TV says once the user has said yes here. Null if either side doesn't want to, or the TV has hung up. */
    private suspend fun confirm(open: Answer.Unproven, compare: suspend (String) -> Boolean): Welcome? = coroutineScope {
        val messages = open.channel.incoming.produceIn(this)
        val answer = async {
            try {
                compare(open.match.number)
            } catch (e: Exception) {
                // Its own failure, also its own cancellation, is no yes. Its message could have the number
                ensureActive()
                logWarning(TAG, "The number wasn't compared: ${e::class.simpleName}")
                false
            }
        }
        val isSame = select {
            // First, so that a yes doesn't count if the TV has hung up by then. A real TV says nothing before it knows the
            // answer: one that does wants to be linked without anybody comparing the numbers
            messages.onReceiveCatching { if (it.isSuccess) throw LinkException(LINKING_FAILED) else false }
            answer.onAwait { it }
        }
        val welcome = if (isSame && open.channel.send(MatchConfirmed)) messages.receiveCatching().getOrNull() else null
        coroutineContext.cancelChildren()
        welcome?.let { it as? Welcome ?: throw LinkException(LINKING_FAILED) }
    }

    private fun Welcome.usableToken() = token?.takeIf { it.length in 1..MAX_TOKEN }

    /** The TV has let this device in, so this is done to the end even if nobody waits for the answer anymore. */
    private suspend fun remember(tv: LinkedTv, address: String, port: Int) = withContext(NonCancellable) {
        tvs.add(tv)
        forgotten.update { it - tv.deviceId }
        connectNow(OpenTv(tv.deviceId, tv.name, address, port))
    }

    // endregion

    // region Staying connected

    private suspend fun stayConnected(first: OpenTv?): Unit = coroutineScope {
        val linked = tvs.tvs.stateIn(this)
        _isUnreadable.value = false
        launch { search(linked) }
        // Only where they can be linked again: a phone can't, and still lists them
        val movedTvs = combine(forgotten, _newTvs.subscriptionCount) { tvs, lookers -> if (lookers > 0) tvs else emptySet() }
        launch {
            combine(linked, found, foundBefore, _status) { tvs, _, _, _ ->
                val open = allFound()
                // Read last: the search ends because a TV is connected
                val connected = (_status.value as? LinkStatus.Connected)?.tv?.deviceId
                tvs.filter { tv -> tv.deviceId == connected || open.any { it.deviceId == tv.deviceId } }
            }.combine(movedTvs) { open, moved -> open to open.filter { it.deviceId !in moved } }.collect { (known, open) ->
                _openTvs.value = open
                _knownTvs.value = known
            }
        }
        launch {
            combine(linked, found, foundBefore, forgotten) { tvs, _, _, forgotten ->
                val known = tvs.map { it.deviceId } - forgotten
                // Of several entries of one TV, the last one is the newest
                allFound().filter { tv -> tv.isWellFormed() && tv.deviceId !in known }
                    .associateBy { it.deviceId }.values.take(MAX_NEW_TVS).map { it.copy(name = cleanTvName(it.name)) }
            }.collect { _newTvs.value = it }
        }
        launch {
            linked.collect { tvs ->
                _status.update { status ->
                    val tv = status.tv
                    if (tv != null && tvs.none { it.deviceId == tv.deviceId }) LinkStatus.Off else status
                }
                _chosen.update { id -> id?.takeIf { tvs.any { it.deviceId == id } } }
            }
        }

        try {
            var next = first
            turns.collectLatest {
                _status.value = LinkStatus.Off
                refused.value = emptySet()
                keepTrying(next.also { next = null }, linked)
            }
        } finally {
            found.value = emptyList()
            foundBefore.value = emptyList()
            _openTvs.value = emptyList()
            _knownTvs.value = emptyList()
            _newTvs.value = emptyList()
        }
    }

    private suspend fun keepTrying(first: OpenTv?, linked: StateFlow<List<LinkedTv>>) {
        var next = first
        var tries = 0
        // The entries of one TV that didn't lead to it, with what they answered
        val failed = mutableMapOf<OpenTv, LinkRefusal?>()
        // Each TV has its turn before the first one of them has another
        val failedTvs = mutableSetOf<String>()
        suspend fun pause() = delay(retryAfter[tries++.coerceAtMost(retryAfter.lastIndex)])
        while (true) {
            val at = next ?: nextTv(linked, failedTvs).also { failed.clear() }
            next = null
            val tv = linked.value.find { it.deviceId == at.deviceId } ?: continue
            val answer = connect(tv, at, linked)
            var refusal: LinkRefusal? = null
            if (answer is Answer.Welcomed) {
                tries = 0
                failedTvs.clear()
            } else {
                failed[at] = (answer as? Answer.Refused)?.why
                // Beside the TV there can be an old entry of it, or one of somebody else
                // The first one, so that new ones can't keep it from having its turn
                val untried = found.value.find { it.deviceId == tv.deviceId && it !in failed }
                if (untried != null && failed.size < ENTRIES_A_ROUND) {
                    next = untried
                    if (failed.size % ENTRIES_AT_ONCE == 0) {
                        show(LinkStatus.Lost(tv), linked)
                        pause()
                    }
                    continue
                }
                if (untried == null && null !in failed.values) refusal = failed[at]
                // Also if another entry of it leads nowhere
                if (LinkRefusal.NotPaired in failed.values) forgotten.update { it + tv.deviceId }
                if (!failedTvs.add(tv.deviceId)) {
                    failedTvs.clear()
                    failedTvs += tv.deviceId
                }
            }
            if (refusal != null) {
                // Nobody can vouch for a refusal, so the TV stays linked
                refused.update { it + tv.deviceId }
                show(LinkStatus.Refused(tv, refusal), linked)
            } else show(LinkStatus.Lost(tv), linked)
            // The TV may have a new address
            searches.update { it + 1 }
            if (refusal == null) pause()
        }
    }

    /**
     * What this search and the one before it found. A new search moves it from [found] to [foundBefore], so in this order nothing
     * is missed. The values that [combine] passes on can be from before and after that move.
     */
    private fun allFound(): List<OpenTv> {
        val now = found.value
        return foundBefore.value + now
    }

    private suspend fun search(linked: StateFlow<List<LinkedTv>>) {
        val lookers = _openTvs.subscriptionCount
        val lookersForNew = _newTvs.subscriptionCount
        val wanted = combine(linked, refused, _status, lookers, lookersForNew) { tvs, refused, status, lookers, lookersForNew ->
            val wantsOne = status !is LinkStatus.Connected && tvs.any { it.deviceId !in refused }
            lookersForNew > 0 || tvs.isNotEmpty() && (wantsOne || lookers > 0)
        }
        combine(wanted, searches) { isWanted, search -> search.takeIf { isWanted } }.distinctUntilChanged().collectLatest { search ->
            foundBefore.update { before -> if (search == null) emptyList() else (before + found.value).distinct() }
            found.value = emptyList()
            if (search != null) coroutineScope {
                launch {
                    delay(HEAD_START)
                    foundBefore.value = emptyList()
                }
                while (true) {
                    finder.open.collect { tvs -> found.value = tvs.filter { localAddress(it.address) != null } }
                    // It isn't possible now, for example without the permission
                    found.value = emptyList()
                    delay(SEARCH_AGAIN)
                }
            }
        }
    }

    private suspend fun nextTv(linked: StateFlow<List<LinkedTv>>, failedTvs: Set<String>): OpenTv {
        // In the order of preference; null for one that isn't open
        val choices = combine(linked, refused, found, _chosen) { tvs, refused, found, chosen ->
            tvs.filter { it.deviceId !in refused && (chosen == null || it.deviceId == chosen) }
                .sortedBy { it.deviceId in failedTvs }
                .map { tv -> found.findLast { it.deviceId == tv.deviceId } }
        }
        choices.first { tvs -> tvs.any { it != null } }
        withTimeoutOrNull(HEAD_START) { choices.first { it.firstOrNull() != null } }
        return choices.first { tvs -> tvs.any { it != null } }.firstNotNullOf { it }
    }

    /** Says [status] of a TV, unless that was removed in the meantime. */
    private fun show(status: LinkStatus, linked: StateFlow<List<LinkedTv>>) {
        fun isLinked() = linked.value.any { it.deviceId == status.tv?.deviceId }
        if (isLinked()) _status.value = status
        // Again, because it can be removed right now
        if (!isLinked()) _status.value = LinkStatus.Off
    }

    /** Returns when the connection has ended, or with the reason why there was none. */
    private suspend fun connect(tv: LinkedTv, at: OpenTv, linked: StateFlow<List<LinkedTv>>): Answer {
        show(LinkStatus.Connecting(tv), linked)
        return dial(at.address, at.port, LinkMode.Login, loginKey(tv.secret, tv.token), Login(tv.token, takesBackups)) { answer ->
            if (answer is Answer.Welcomed) {
                forgotten.update { it - tv.deviceId }
                talk(tv.copy(name = answer.welcome.tvName), at.address, answer.channel, linked)
            }
            answer
        }
    }

    private suspend fun talk(tv: LinkedTv, address: String, channel: LinkChannel, linked: StateFlow<List<LinkedTv>>) = coroutineScope {
        val removed = launch {
            linked.first { tvs -> tvs.none { it.deviceId == tv.deviceId && it.token == tv.token } }
            channel.close()
        }
        try {
            val connected = LinkStatus.Connected(tv, address)
            connection = Connection(connected, channel)
            _status.value = connected
            try {
                tvs.used(tv, tv.name)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Only the order and the name are lost
                logWarning(TAG, "The TV can't be saved", e)
            }
            channel.incoming.collect { if (it !is Welcome) _messages.emit(it) }
        } finally {
            connection = null
            removed.cancel()
        }
    }

    // endregion

    // region One connection

    private sealed interface Answer {
        class Welcomed(val channel: LinkChannel, val welcome: Welcome) : Answer

        /** After [LinkMode.Match]. Whoever is there is only the TV if the user has seen the number there. */
        class Unproven(val channel: LinkChannel, val match: LinkMatch) : Answer
        class Refused(val why: LinkRefusal) : Answer

        /** Somebody was there, but hung up. */
        data object Ended : Answer
        data object Unreachable : Answer
    }

    /** Connects and says [first]. The connection lasts as long as [talk], which gets the TV's answer. */
    private suspend fun <T> dial(
        address: String,
        port: Int,
        mode: LinkMode,
        baseKey: ByteArray?,
        first: LinkMessage,
        talk: suspend (Answer) -> T,
    ): T = coroutineScope {
        val phoneId = tvs.phoneId()
        val answer = CompletableDeferred<Answer>()
        val connection = launch {
            try {
                // One for each connection, so nothing of it is left afterwards
                newClient().use { client ->
                    client.webSocket(host = if (':' in address) "[$address]" else address, port = port, path = LINK_PATH) {
                        val transport = SocketTransport(this, patience)
                        try {
                            answer.complete(introduce(transport, phoneId, mode, baseKey, first))
                            awaitCancellation()
                        } finally {
                            withContext(NonCancellable) { transport.finish() }
                        }
                    }
                }
            } catch (e: Exception) {
                ensureActive()
                logDebug(TAG, "No connection: ${e::class.simpleName}")
                answer.complete(Answer.Unreachable)
            }
        }
        try {
            talk(withTimeoutOrNull(patience) { answer.await() } ?: Answer.Unreachable)
        } finally {
            connection.cancel()
        }
    }

    private suspend fun introduce(
        transport: SocketTransport,
        phoneId: String,
        mode: LinkMode,
        baseKey: ByteArray?,
        first: LinkMessage,
    ): Answer = when (val opened = openAsPhone(transport, phoneId, mode, baseKey)) {
        null -> when {
            mode != LinkMode.Match -> Answer.Ended
            transport.received == 0 -> Answer.Unreachable
            transport.hungUpAtHello -> Answer.Refused(LinkRefusal.TvTooOld)
            else -> Answer.Ended
        }

        is OpenResult.Refused -> Answer.Refused(opened.why)
        is OpenResult.Open -> {
            opened.channel.send(first)
            opened.match?.let { Answer.Unproven(opened.channel, it) }
                ?: (opened.channel.incoming.firstOrNull() as? Welcome)?.let { Answer.Welcomed(opened.channel, it.copy(tvName = cleanTvName(it.tvName))) }
                ?: Answer.Ended
        }
    }

    private fun newClient() = HttpClient(CIO) {
        // A redirect could lead out of the local network
        followRedirects = false
        engine { endpoint { connectTimeout = patience.inWholeMilliseconds } }
        install(WebSockets) {
            pingIntervalMillis = PING_EVERY.inWholeMilliseconds
            maxFrameSize = LINK_MAX_FRAME.toLong()
            // Outgoing too: the answers to the TV's pings wait there
            channels {
                incoming = bounded(WAITING_FRAMES)
                outgoing = bounded(WAITING_FRAMES)
            }
        }
    }

    private class SocketTransport(private val session: DefaultWebSocketSession, private val patience: Duration) : LinkTransport {
        private var sent = 0
        var received = 0
            private set

        /** The TV said goodbye instead of answering the hello, as an app does that doesn't know the [LinkMode] in it. */
        var hungUpAtHello = false
            private set

        override suspend fun send(frame: ByteArray) {
            sent++
            // Nothing else ends a send to a TV that doesn't read
            withTimeoutOrNull(patience) {
                session.send(Frame.Binary(true, frame))
                // Waits for a slow TV, so that a big backup doesn't pile up in memory
                session.flush()
            } ?: throw IOException("The TV doesn't read")
        }

        override suspend fun receive(): ByteArray? {
            val frame = session.incoming.receiveCatching().getOrNull() as? Frame.Binary
            if (frame != null) received++
            else if (sent == 1 && received == 1) {
                // Now, because closing this side can give a reason too. It is another one if the connection broke
                val reason = withTimeoutOrNull(GOODBYE) { session.closeReason.await() }
                hungUpAtHello = reason?.knownReason == CloseReason.Codes.NORMAL
            }
            return frame?.data
        }

        override suspend fun close() {
            session.outgoing.trySend(Frame.Close(CloseReason(CloseReason.Codes.NORMAL, "")))
            session.incoming.cancel()
        }

        /** Gives what was sent last a moment to arrive. */
        suspend fun finish() {
            close()
            withTimeoutOrNull(GOODBYE) { session.coroutineContext.job.join() }
        }
    }

    // endregion
}

internal const val UNKNOWN_PHONE = "This TV doesn't know this phone anymore. Scan its code again."
private const val OLD_COMPUTER = "Update AnimeWorld on this computer first."
private const val UNKNOWN_COMPUTER = "This TV doesn't know this computer anymore. Link it again."
private const val LINKING_FAILED = "Linking failed. Try again."
private const val OLD_CODE = "This code doesn't work anymore. Scan the one on the TV now."

/** For the user. */
internal fun LinkRefusal.explain(): String = when (this) {
    LinkRefusal.PhoneTooOld -> "Update AnimeWorld on this phone first."
    LinkRefusal.TvTooOld -> "Update AnimeWorld on the TV first."
    LinkRefusal.Busy -> "The TV is busy. Try again in a moment."
    LinkRefusal.InUse -> "The TV is busy. Go to its home screen, then try again."
    LinkRefusal.NotPaired, LinkRefusal.CodeExpired -> OLD_CODE
}

/** Why the TV doesn't let in a phone that is linked. */
internal fun LinkRefusal.explainToPhone(): String = if (this == LinkRefusal.NotPaired) UNKNOWN_PHONE else explain()

/** As above, for a computer. */
fun LinkRefusal.explainToComputer(): String = when (this) {
    LinkRefusal.PhoneTooOld -> OLD_COMPUTER
    LinkRefusal.NotPaired, LinkRefusal.CodeExpired -> UNKNOWN_COMPUTER
    LinkRefusal.TvTooOld, LinkRefusal.Busy, LinkRefusal.InUse -> explain()
}

/** As [explain], for a computer that asks to be linked. */
private fun LinkRefusal.explainMatch(): String = when (this) {
    LinkRefusal.PhoneTooOld -> OLD_COMPUTER
    LinkRefusal.Busy -> "The TV isn't taking a new computer now. Wait a minute, or close and open AnimeWorld on the TV, then try again."
    LinkRefusal.TvTooOld, LinkRefusal.InUse -> explain()
    // They are about a code or an older link, so no real TV says them here
    LinkRefusal.NotPaired, LinkRefusal.CodeExpired -> LINKING_FAILED
}
