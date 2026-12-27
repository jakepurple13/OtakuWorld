package com.programmersbox.anime.shared.cast

import android.content.Context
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
import com.programmersbox.anime.shared.link.UNKNOWN_PHONE
import com.programmersbox.anime.shared.link.asLinkTitle
import com.programmersbox.anime.shared.link.explain
import com.programmersbox.anime.shared.link.tv
import com.programmersbox.kmpmodels.KmpSubtitle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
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
import kotlin.math.abs
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

private val MOVE_EVERY = 500.milliseconds

/** The length of one video can still change a little while it loads. */
private const val SAME_LENGTH_MS = 2_000L
internal const val DISCONNECTED_FROM_TV = "Disconnected from TV"
private const val NOT_CONNECTED = "The TV isn't connected"
private const val NOT_PLAYED = "Couldn't play on TV"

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
    private val context: Context,
    private val link: TvLink,
    private val server: CastMediaServer,
    private val isIncognito: suspend (String) -> Boolean,
    private val scope: CoroutineScope,
    private val patience: Duration = 20.seconds,
    private val openingTime: Duration = 10.seconds,
    private val goneFor: Duration = 10.minutes,
) : TvTarget {

    /** An episode from this phone. [before] is what the TV played until then. */
    private class Sent(val request: CastRequest, val incognito: Boolean, val before: LinkPlayerState?) {
        /** Until the TV shows it, or had its time to. */
        var isOpening = true
        var durationMs = 0L
    }

    /** From choosing a TV until it stops or the user leaves it. It goes on while the TV can't be reached. */
    private class Session(val tvId: String) {
        /** The last one. Null until the TV was reached. */
        var connection: LinkStatus.Connected? = null
        var isLossTold = false

        /** Whether the TV has played something, so that nothing means it was stopped. */
        var hasPlayed = false
        var sent: Sent? = null

        /** Ends the wait for the TV, or for the episode. */
        var limit: Job? = null
    }

    /** What the TV said last over [connection]. */
    private class Told(val connection: LinkStatus.Connected, val state: LinkPlayerState?)

    private var session: Session? = null
    private var told: Told? = null

    private val _state = MutableStateFlow(CastUiState(CastConnection.Disconnected))
    override val state: StateFlow<CastUiState> = _state.asStateFlow()

    private val _playbackErrors = MutableSharedFlow<String>(extraBufferCapacity = 4)
    override val playbackErrors: SharedFlow<String> = _playbackErrors.asSharedFlow()

    override val openTvs get() = link.openTvs
    override val knownTvs get() = link.knownTvs

    /** In the order of the taps, each with the ID of its TV. */
    private val controls = Channel<Pair<String, Control>>(Channel.UNLIMITED)

    private var positionMs = 0L
    private var positionSince = TimeSource.Monotonic.markNow()

    init {
        scope.launch { link.status.collect(::follow) }
        scope.launch { link.messages.collect(::onMessage) }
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
        session?.let(::release)
        val name = link.knownTvs.value.find { it.deviceId == deviceId }?.name ?: "the TV"
        val chosen = Session(deviceId)
        session = chosen
        _state.value = CastUiState(CastConnection.Connecting, name)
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
                end(if (status.why == LinkRefusal.NotPaired) UNKNOWN_PHONE else status.why.explain())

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
        letGo(ended)
        link.choose(null)
    }

    /** Nothing on the TV is from this phone anymore. */
    private fun letGo(session: Session) {
        session.sent = null
        session.limit?.cancel()
        server.stop()
        CastSessionService.stop(context, this)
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

            // Also when the session is over: the end of the page can come first
            is PlayFailed -> {
                _playbackErrors.tryEmit("$NOT_PLAYED: ${message.message}")
                val session = session ?: return
                if (session.sent?.isOpening != true) return
                letGo(session)
                showWhatIsTold(session)
            }

            else -> Unit
        }
    }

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
            if (sent.isOpening) {
                if (!sent.isShownBy(tv)) return
                sent.isOpening = false
                session.limit?.cancel()
            } else if (sent.isReplacedBy(tv)) letGo(session)
            if (tv.durationMs > 0) sent.durationMs = tv.durationMs
        }
        session.hasPlayed = true
        // The TV keeps the names of an incognito title to itself
        val own = session.sent?.takeIf { it.incognito }?.request
        startPosition(tv.positionMs)
        _state.value = CastUiState(
            connection = CastConnection.Connected,
            deviceName = state.value.deviceName,
            showTitle = if (own != null) own.showTitle.ifBlank { null } else tv.showTitle,
            episodeName = if (own != null) own.episodeName else tv.episodeName,
            posterUrl = if (own != null) own.posterUrl else tv.posterUrl,
            positionMs = tv.positionMs,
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

    private val LinkPlayerState.hasNames get() = showTitle != null || episodeName != null

    private fun Sent.hasNamesOf(tv: LinkPlayerState) =
        request.showTitle.asLinkTitle() == tv.showTitle.orEmpty() && request.episodeName.asLinkTitle() == tv.episodeName.orEmpty()

    /** Whether the TV has opened it. Before that it goes on with [Sent.before]. */
    private fun Sent.isShownBy(tv: LinkPlayerState) = when {
        !incognito -> hasNamesOf(tv)
        tv.hasNames -> false
        else -> before == null || before.hasNames || before.durationMs != tv.durationMs
    }

    /** Only if it is certain: a download would stop on the TV. */
    private fun Sent.isReplacedBy(tv: LinkPlayerState) =
        if (tv.hasNames) incognito || !hasNamesOf(tv)
        else durationMs > 0 && (tv.playing || tv.durationMs > 0) && abs(tv.durationMs - durationMs) > SAME_LENGTH_MS

    // endregion

    // region Playing

    override suspend fun cast(request: CastRequest): CastResult {
        val session = session?.takeIf { isConnected } ?: return CastResult.Failed(NOT_CONNECTED)
        if (request.localFile != null || request.subtitles.any { !it.isOnline() }) {
            server.start().takeIf { it != CastResult.Started }?.let { return it }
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
        if (this.session !== session || !isConnected) return CastResult.Failed(NOT_CONNECTED)

        val play = LinkPlayRequest(
            showTitle = request.showTitle,
            episodeName = request.episodeName,
            posterUrl = request.posterUrl,
            url = request.localFile?.let(server::registerFile) ?: request.url,
            mimeType = request.mimeType,
            headers = request.headers,
            sourceHeaders = request.sourceHeaders,
            subtitles = subtitles.mapNotNull { it.value },
            selectedSubtitle = subtitles.indexOfFirst { it.index == request.selectedSubtitle }.takeIf { it >= 0 },
            startPositionMs = request.startPositionMs,
            subtitleOrigin = request.subtitleOrigin,
            itemUrl = request.itemUrl,
            episodeUrl = request.episodeUrl,
            source = request.source,
            incognito = isSecret,
        )
        val shownBefore = state.value
        val sent = Sent(request, isSecret, told?.takeIf { it.connection === session.connection }?.state)
        session.limit?.cancel()
        session.sent = sent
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
            )
        }
        link.keep(true)
        val problem = try {
            if (link.send(Play(play))) null else NOT_CONNECTED
        } catch (_: IllegalArgumentException) {
            "The link is too long"
        }
        if (this.session !== session) return CastResult.Failed(NOT_CONNECTED)
        if (problem != null) {
            letGo(session)
            _state.update { shownBefore.copy(isLost = it.isLost) }
            showWhatIsTold(session)
            return CastResult.Failed(problem)
        }
        session.hasPlayed = true
        CastSessionService.start(context, state.value.deviceName.orEmpty(), this)
        // The TV may have answered already
        if (session.sent === sent && sent.isOpening) session.limit = scope.launch {
            delay(openingTime)
            sent.isOpening = false
            // Otherwise it says what it plays when it is back
            if (!isConnected) return@launch
            val tv = told?.takeIf { it.connection === session.connection }?.state
            if (tv == null) end(NOT_PLAYED) else show(session, tv)
        }
        return CastResult.Started
    }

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
