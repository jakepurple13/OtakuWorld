package com.programmersbox.anime.shared.cast

import com.programmersbox.anime.shared.link.LinkedTv
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalForInheritanceCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.shareIn

/** The linked TVs, as one player. */
interface TvTarget : RemotePlayer {
    val openTvs: StateFlow<List<LinkedTv>>

    /**
     * Starts a session with a TV. When this returns, [state] is `Connecting` or `Connected`, and it stays one of them until
     * the session is over: any other state gives the controls back to Chromecast.
     */
    fun choose(deviceId: String)
}

/** The one everything uses: the linked TV while it is chosen, otherwise Chromecast. */
class PlaybackTargets(
    private val chromecast: RemotePlayer,
    private val tv: TvTarget,
    scope: CoroutineScope,
) : RemotePlayer {
    val openTvs: StateFlow<List<LinkedTv>> get() = tv.openTvs

    /** From [chooseTv] until [stop]. Stays true when the TV ends the session, whose error may still be on its way. */
    private val tvChosen = MutableStateFlow(false)
    private val usesTv get() = tvChosen.value && tv.state.value.connection.isActive
    private val current get() = if (usesTv) tv else chromecast

    /**
     * Not a `stateIn`: the value must be right at once, as Chromecast's own is, and Chromecast's state must not be read before
     * somebody reads this one, because that starts the Cast SDK.
     */
    @OptIn(ExperimentalForInheritanceCoroutinesApi::class)
    override val state: StateFlow<CastUiState> = object : StateFlow<CastUiState> {
        override val value: CastUiState
            get() {
                if (usesTv) return tv.state.value
                val state = chromecast.state.value
                val isHidden = state.connection == CastConnection.Unavailable || state.connection == CastConnection.NoDevices
                return if (isHidden && openTvs.value.isNotEmpty()) state.copy(connection = CastConnection.Disconnected) else state
            }
        override val replayCache get() = listOf(value)

        // The flows only say when to look again, so a switch never shows a mix of old and new
        override suspend fun collect(collector: FlowCollector<CastUiState>): Nothing {
            merge(tvChosen, tv.state, chromecast.state, openTvs).map { value }.distinctUntilChanged().collect(collector)
            awaitCancellation()
        }
    }

    override val playbackErrors: SharedFlow<String> = merge(
        chromecast.playbackErrors.filter { !usesTv },
        tv.playbackErrors.filter { tvChosen.value },
    ).shareIn(scope, SharingStarted.Eagerly)

    /** Ends a Chromecast session first. */
    fun chooseTv(deviceId: String) {
        chromecast.stop()
        tvChosen.value = true
        tv.choose(deviceId)
    }

    override suspend fun cast(request: CastRequest) = current.cast(request)
    override fun togglePlay() = current.togglePlay()
    override fun seekBy(deltaMs: Long) = current.seekBy(deltaMs)
    override fun seekTo(ms: Long) = current.seekTo(ms)
    override fun selectTrack(id: Long?) = current.selectTrack(id)
    override fun setVolume(v: Float) = current.setVolume(v)

    override fun stop() {
        val player = current
        tvChosen.value = false
        player.stop()
    }
}

private val CastConnection.isActive get() = this == CastConnection.Connecting || this == CastConnection.Connected

/** No TV app can be reached. */
object NoTvs : TvTarget {
    override val openTvs = MutableStateFlow(emptyList<LinkedTv>())
    override val state = MutableStateFlow(CastUiState())
    override val playbackErrors = MutableSharedFlow<String>()
    override fun choose(deviceId: String) = Unit
    override suspend fun cast(request: CastRequest) = CastResult.Failed("No TV connected")
    override fun togglePlay() = Unit
    override fun seekBy(deltaMs: Long) = Unit
    override fun seekTo(ms: Long) = Unit
    override fun selectTrack(id: Long?) = Unit
    override fun setVolume(v: Float) = Unit
    override fun stop() = Unit
}
