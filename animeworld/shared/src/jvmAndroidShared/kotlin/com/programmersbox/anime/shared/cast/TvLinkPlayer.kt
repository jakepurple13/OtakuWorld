package com.programmersbox.anime.shared.cast

import com.programmersbox.anime.shared.link.Control
import com.programmersbox.anime.shared.link.LinkAction
import com.programmersbox.anime.shared.link.LinkMessage
import com.programmersbox.anime.shared.link.LinkPlayRequest
import com.programmersbox.anime.shared.link.LinkPlayerState
import com.programmersbox.anime.shared.link.LinkRefusal
import com.programmersbox.anime.shared.link.LinkStatus
import com.programmersbox.anime.shared.link.Play
import com.programmersbox.anime.shared.link.PlayFailed
import com.programmersbox.anime.shared.link.PlayerState
import com.programmersbox.anime.shared.link.TvLink
import com.programmersbox.anime.shared.link.explainToPhone
import com.programmersbox.anime.shared.link.tv
import com.programmersbox.kmpmodels.KmpSubtitle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

private val MOVE_EVERY = 500.milliseconds

/** How long the TV may take to jump, and how far from it the TV can say it is by then. */
private val JUMP_TIME = 2.seconds
private const val NEAR_MS = 1_500L

internal const val DISCONNECTED_FROM_TV = "Disconnected from TV"
internal const val NOT_CONNECTED = "The TV isn't connected"
internal const val NOT_PLAYED = "Couldn't play on TV"

/**
 * Plays on a linked TV and follows what it does. For the main thread only.
 *
 * @param server only for this player, since it stops with the session
 * @param isIncognito asked with the name of a source and with the URL of a title
 * @param patience how long a chosen TV may take to connect
 * @param openingTime how long the TV may take to open an episode, in which it first looks for the show
 * @param goneFor how long a TV may be away while the app is in the background
 */
class TvLinkPlayer(
    private val link: TvLink,
    private val server: CastMediaServer,
    private val isIncognito: suspend (String) -> Boolean,
    private val scope: CoroutineScope,
    /**
     * Told the TV's name with every episode that was started there, and null once nothing there is from this device anymore,
     * which can repeat. Android keeps its service alive with it.
     */
    private val onSession: (String?) -> Unit,
    private val patience: Duration = 20.seconds,
    private val openingTime: Duration = 10.seconds,
    private val goneFor: Duration = 10.minutes,
    /** Why the TV doesn't let this device in, for the user. */
    private val explain: (LinkRefusal) -> String = LinkRefusal::explainToPhone,
) : TvTarget {

    /** An episode from this phone. [before] is the one that goes on if the TV doesn't open this one. */
    private class Sent(val request: CastRequest) {
        var before: Sent? = null

        /** The TV repeats it for as long as it plays this, or what follows it. */
        val id = UUID.randomUUID().toString()

        /** Until the TV shows it, or had its time to. */
        var isOpening = true
        var limit: Job? = null

        /** What came of it, for [play]. */
        val opened = CompletableDeferred<CastResult>()
    }

    /** From choosing a TV until it stops or the user leaves it. It goes on while the TV can't be reached. */
    private class Session(val tvId: String) {
        /** The last one. Null until the TV was reached. */
        var connection: LinkStatus.Connected? = null
        var isLossTold = false

        /** Whether the TV has played something, so that nothing means it was stopped. */
        var hasPlayed = false
        var sent: Sent? = null

        /** Ends the wait for the TV. */
        var limit: Job? = null

        /** The user is done with it. */
        var isLeft = false
    }

    /** What the TV said last over [connection]. */
    private class Told(val connection: LinkStatus.Connected, val state: LinkPlayerState?)

    private var session: Session? = null
    private var told: Told? = null

    /** Only its failures count. It can fail after the session: the end of the page can come first. */
    private var lastSent: Sent? = null

    private val _state = MutableStateFlow(CastUiState(CastConnection.Disconnected))
    override val state: StateFlow<CastUiState> = _state.asStateFlow()

    private val _playbackErrors = MutableSharedFlow<String>(extraBufferCapacity = 4)
    override val playbackErrors: SharedFlow<String> = _playbackErrors.asSharedFlow()

    override val openTvs get() = link.openTvs
    override val knownTvs get() = link.knownTvs

    /** In the order of the taps, each with the ID of its TV. */
    private val controls = Channel<Pair<String, Control>>(Channel.UNLIMITED)

    private val _own = MutableStateFlow(false)

    /** Whether the TV has an episode from this device, as far as is known. Also while it can't be reached. */
    val own: StateFlow<Boolean> = _own.asStateFlow()

    /** [own] now. For any thread. */
    val hasOwn get() = own.value

    private var positionMs = 0L
    private var positionSince = TimeSource.Monotonic.markNow()

    /** Runs while the TV hasn't answered a jump. What it says until then can be from before. */
    private var jump: Job? = null

    init {
        scope.launch { link.status.collect(::follow) }
        // From right now, because what is said before that is lost, and the main thread can be busy
        scope.launch(start = CoroutineStart.UNDISPATCHED) { link.messages.collect(::onMessage) }
        scope.launch {
            // The TV was removed, or the user linked another one, which is connected now
            link.chosen.collect { tvId -> session?.let { if (it.tvId != tvId) end() } }
        }
        scope.launch {
            for ((tvId, control) in controls) if (link.connectedTo(tvId) != null) link.send(control)
        }
        scope.launch {
            _state.map { it.playing }.distinctUntilChanged().collectLatest { isPlaying ->
                while (isPlaying) {
                    delay(MOVE_EVERY)
                    _state.update { if (it.playing) it.copy(positionMs = positionNow(it.durationMs)) else it }
                }
            }
        }
        scope.launch {
            combine(_state, link.inForeground) { state, inForeground -> state.isLost && !inForeground }
                .distinctUntilChanged()
                .collectLatest { isGone ->
                    if (isGone) {
                        delay(goneFor)
                        end()
                    }
                }
        }
    }

    private fun TvLink.connectedTo(tvId: String) = (status.value as? LinkStatus.Connected)?.takeIf { it.tv.deviceId == tvId }

    // region The session

    override fun choose(deviceId: String) {
        session?.isLeft = true
        session?.let(::release)
        val name = link.knownTvs.value.find { it.deviceId == deviceId }?.name ?: "the TV"
        val chosen = Session(deviceId)
        session = chosen
        // Until the TV has said something, the volume isn't known
        _state.value = CastUiState(CastConnection.Connecting, name, canSetVolume = false, canStyleSubtitles = false)
        chosen.limit = scope.launch {
            delay(patience)
            end("Couldn't connect to $name")
        }
        link.choose(deviceId)
        follow(link.status.value)
    }

    /** Whether the TV is there. False too while it is lost. */
    private val isConnected get() = session?.let { link.connectedTo(it.tvId) } != null && !state.value.isLost

    private fun follow(status: LinkStatus) {
        val session = session ?: return
        val isAboutIt = status.tv?.deviceId == session.tvId
        when {
            isAboutIt && status is LinkStatus.Connected -> {
                if (session.connection === status) return
                if (session.connection == null) session.limit?.cancel()
                session.connection = status
                session.isLossTold = false
                _state.update { it.copy(connection = CastConnection.Connected, deviceName = status.tv.name, isLost = false) }
                told?.let { if (it.connection === status) show(session, it.state) }
            }

            isAboutIt && status is LinkStatus.Refused ->
                end(explain(status.why))

            session.connection != null -> {
                _state.update {
                    if (it.isLost) it
                    else it.copy(isLost = true, playing = false, positionMs = positionNow(it.durationMs), currentCue = null)
                }
                // Not when only this app was left
                if (status is LinkStatus.Lost && !session.isLossTold) {
                    session.isLossTold = true
                    _playbackErrors.tryEmit(DISCONNECTED_FROM_TV)
                }
            }
        }
    }

    override fun stop() {
        control(LinkAction.Stop, evenWhileOpening = true)
        session?.isLeft = true
        end()
    }

    /** As [stop], but the TV plays on. */
    fun leave() {
        session?.isLeft = true
        end()
    }

    private fun end(reason: String? = null) {
        session?.let(::release) ?: return
        _state.value = CastUiState(CastConnection.Disconnected)
        reason?.let(_playbackErrors::tryEmit)
    }

    /** The TV may play on, but not for this phone. */
    private fun release(ended: Session) {
        session = null
        ended.limit?.cancel()
        letGo(ended)
        link.choose(null)
    }

    /** Nothing on the TV is from this phone anymore. */
    private fun letGo(session: Session) {
        session.sent?.limit?.cancel()
        session.sent?.opened?.complete(CastResult.Cancelled)
        session.sent = null
        _own.value = false
        server.stop()
        onSession(null)
        link.keep(false)
    }

    // endregion

    // region What the TV says

    private fun onMessage(message: LinkMessage) {
        val connection = link.status.value as? LinkStatus.Connected ?: return
        when (message) {
            is PlayerState -> {
                told = Told(connection, message.state)
                val session = session?.takeIf { it.tvId == connection.tv.deviceId } ?: return
                // It can be here before the status is
                if (session.connection !== connection) follow(connection) else show(session, message.state)
            }

            is PlayFailed -> {
                val failed = lastSent?.takeIf { it.id == message.requestId } ?: return
                _playbackErrors.tryEmit("$NOT_PLAYED: ${message.message}")
                failed.opened.complete(CastResult.Cancelled)
                val session = session?.takeIf { it.sent === failed && failed.isOpening } ?: return
                failed.isOpening = false
                // Without anything else there, also if the TV hasn't said so
                if (stateOf(session) == null) end() else showWhatIsTold(session)
            }

            else -> Unit
        }
    }

    /** What the TV plays, as far as it has said. */
    private fun stateOf(session: Session) = told?.takeIf { it.connection === session.connection }?.state

    private fun showWhatIsTold(session: Session) {
        told?.let { if (it.connection === session.connection) show(session, it.state) }
    }

    private fun show(session: Session, tv: LinkPlayerState?) {
        val sent = session.sent
        if (tv == null) {
            if (sent?.isOpening != true && session.hasPlayed) end()
            return
        }
        if (sent != null) {
            if (sent.id == tv.requestId) {
                sent.isOpening = false
                sent.limit?.cancel()
                sent.opened.complete(CastResult.Started)
                sent.before = null
            } else if (sent.isOpening) {
                // It is still the one before
                _state.update { it.copy(volume = tv.volume, canSetVolume = tv.canSetVolume) }
                return
            } else goBack(session, sent.before?.takeIf { it.id == tv.requestId })
        }
        session.hasPlayed = true
        // The TV keeps the names of an incognito title to itself, also from the phone that sent it. What it goes on to is of
        // the same show, but which episode it is stays unknown.
        val request = session.sent?.request
        val episodeName = tv.episodeName ?: request?.episodeName?.takeUnless { tv.isNext }
        val expectedMs = positionNow(tv.durationMs)
        val isBeforeJump = jump?.isActive == true && episodeName == state.value.episodeName &&
            tv.durationMs == state.value.durationMs && tv.positionMs !in positionMs - NEAR_MS..expectedMs + NEAR_MS
        if (!isBeforeJump) jump?.cancel()
        startPosition(if (isBeforeJump) expectedMs else tv.positionMs)
        _state.value = CastUiState(
            connection = CastConnection.Connected,
            deviceName = state.value.deviceName,
            showTitle = tv.showTitle ?: request?.showTitle?.ifBlank { null },
            episodeName = episodeName,
            posterUrl = tv.posterUrl ?: request?.posterUrl,
            positionMs = positionMs,
            durationMs = tv.durationMs,
            playing = tv.playing,
            tracks = tv.tracks,
            activeTrackId = tv.activeTrackId,
            volume = tv.volume,
            currentCue = tv.currentCue,
            canSetVolume = tv.canSetVolume,
            canStyleSubtitles = false,
        )
    }

    /** From the episode sent last to the one before it, if that is there. */
    private fun goBack(session: Session, before: Sent?) {
        if (before == null) return letGo(session)
        session.sent?.limit?.cancel()
        session.sent = before
        before.isOpening = false
        lastSent = before
    }

    // endregion

    // region Playing

    override suspend fun cast(request: CastRequest): CastResult = cast(Sent(request))

    /**
     * As [cast], but only [CastResult.Started] once the TV shows it. It is [CastResult.Cancelled] too if [playbackErrors] or
     * the user has said why not.
     */
    suspend fun play(request: CastRequest): CastResult {
        val sent = Sent(request)
        val result = cast(sent)
        return if (result == CastResult.Started) sent.opened.await() else result
    }

    private suspend fun cast(sent: Sent): CastResult {
        val request = sent.request
        val session = session?.takeIf { isConnected } ?: return CastResult.Failed(NOT_CONNECTED)
        if (request.localFile != null || request.subtitles.any { !it.isOnline() }) {
            val host = withContext(Dispatchers.IO) { server.findHost() }
            if (this.session !== session || !isConnected) return notSent(session)
            server.start(host).takeIf { it != CastResult.Started }?.let { return it }
        }
        // What only this phone can read comes from its server
        val subtitles = coroutineScope {
            request.subtitles.map { subtitle ->
                async {
                    if (subtitle.isOnline()) subtitle
                    else server.registerSubtitle(subtitle)?.let { KmpSubtitle(it.url, subtitle.lang) }
                }
            }.awaitAll()
        }.withIndex().filter { it.value != null }
        val isSecret = isSecret(request)
        if (this.session !== session || !isConnected) {
            // Nothing else needs it
            if (this.session === session && session.sent == null) server.stop()
            return notSent(session)
        }

        val before = session.sent
        // One that is still opening gives way at once, and what plays is the one before it
        sent.before = if (before?.isOpening == true) before.before else before
        val play = LinkPlayRequest(
            showTitle = request.showTitle,
            episodeName = request.episodeName,
            posterUrl = request.posterUrl,
            url = request.localFile?.let(server::registerFile) ?: request.url,
            mimeType = request.mimeType,
            headers = request.headers,
            subtitles = subtitles.mapNotNull { it.value },
            selectedSubtitle = subtitles.indexOfFirst { it.index == request.selectedSubtitle }.takeIf { it >= 0 },
            startPositionMs = request.startPositionMs,
            subtitleOrigin = request.subtitleOrigin,
            itemUrl = request.itemUrl,
            episodeUrl = request.episodeUrl,
            source = request.source,
            incognito = isSecret,
            id = sent.id,
        )
        val shownBefore = state.value
        session.sent = sent
        val lastSentBefore = lastSent
        lastSent = sent
        startPosition(request.startPositionMs)
        _state.update {
            CastUiState(
                connection = CastConnection.Connected,
                deviceName = it.deviceName,
                showTitle = request.showTitle.ifBlank { null },
                episodeName = request.episodeName,
                posterUrl = request.posterUrl,
                positionMs = request.startPositionMs,
                volume = it.volume,
                canSetVolume = it.canSetVolume,
                canStyleSubtitles = false,
                isOpening = true,
            )
        }
        _own.value = true
        link.keep(true)
        val problem = try {
            if (link.send(Play(play))) null else NOT_CONNECTED
        } catch (_: IllegalArgumentException) {
            "The link is too long"
        }
        // The TV can have answered by now, and that can have ended the session
        val isAnswered = problem == null && !sent.isOpening
        if (this.session !== session) return if (isAnswered && !session.isLeft) CastResult.Started else notSent(session)
        // While it was sent, something newer can have taken its place
        if (session.sent !== sent) return if (problem == null) CastResult.Started else CastResult.Failed(problem)
        if (problem != null) {
            lastSent = lastSentBefore
            session.sent = before
            if (before == null) letGo(session)
            _state.update { shownBefore.copy(isLost = it.isLost) }
            showWhatIsTold(session)
            return CastResult.Failed(problem)
        }
        if (isAnswered && stateOf(session) == null) {
            // It was refused, which the user knows, and nothing else plays there
            end()
            return CastResult.Started
        }
        before?.limit?.cancel()
        before?.opened?.complete(CastResult.Cancelled)
        session.hasPlayed = true
        onSession(state.value.deviceName.orEmpty())
        // The TV may have answered already
        if (sent.isOpening) sent.limit = scope.launch {
            delay(openingTime)
            sent.isOpening = false
            if (session.sent !== sent) return@launch
            val tv = stateOf(session)
            // Otherwise the user knows
            if (isConnected && tv != null) sent.opened.complete(CastResult.Failed("The TV plays something else"))
            sent.opened.complete(CastResult.Cancelled)
            // It says what it plays when it is back
            if (!isConnected) return@launch
            if (tv == null) end(NOT_PLAYED) else show(session, tv)
        }
        return CastResult.Started
    }

    /** For a cast whose [session] is gone, or lost. */
    private fun notSent(session: Session) = if (session.isLeft) CastResult.Cancelled else CastResult.Failed(NOT_CONNECTED)

    private fun KmpSubtitle.isOnline() = url.startsWith("http://", ignoreCase = true) || url.startsWith("https://", ignoreCase = true)

    private suspend fun isSecret(request: CastRequest): Boolean = try {
        listOfNotNull(request.source, request.itemUrl).any { isIncognito(it) }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        // Better none of it is kept than what must not be
        true
    }

    // endregion

    // region Controls

    /** While an episode is on its way, the TV would do it to the one before. */
    private fun control(
        action: LinkAction,
        positionMs: Long? = null,
        trackId: Long? = null,
        volume: Float? = null,
        evenWhileOpening: Boolean = false,
    ) {
        val session = session?.takeIf { isConnected } ?: return
        if (session.sent?.isOpening == true && !evenWhileOpening) return
        controls.trySend(session.tvId to Control(action, positionMs, trackId, volume))
    }

    override fun togglePlay() = control(LinkAction.TogglePlay)

    override fun seekBy(deltaMs: Long) = seekTo(positionNow(state.value.durationMs) + deltaMs)

    override fun seekTo(ms: Long) {
        val durationMs = state.value.durationMs
        if (durationMs <= 0 || !isConnected) return
        val target = ms.coerceIn(0, durationMs)
        control(LinkAction.SeekTo, positionMs = target)
        // The next jump starts from there, also before the TV has answered
        startPosition(target)
        _state.update { it.copy(positionMs = target) }
        jump?.cancel()
        jump = scope.launch {
            delay(JUMP_TIME)
            jump = null
            // It didn't
            if (isConnected) session?.let(::showWhatIsTold)
        }
    }

    override fun selectTrack(id: Long?) = control(LinkAction.SelectTrack, trackId = id)

    override fun setVolume(v: Float) {
        if (v.isFinite()) control(LinkAction.SetVolume, volume = v.coerceIn(0f, 1f), evenWhileOpening = true)
    }

    private fun startPosition(ms: Long) {
        positionMs = ms
        positionSince = TimeSource.Monotonic.markNow()
    }

    private fun positionNow(durationMs: Long): Long {
        if (!state.value.playing) return positionMs
        val now = positionMs + positionSince.elapsedNow().inWholeMilliseconds
        return if (durationMs > 0) now.coerceAtMost(durationMs) else now
    }

    // endregion
}
