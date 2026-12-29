package com.programmersbox.anime.shared.cast

import com.programmersbox.anime.shared.link.LinkedTv
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalForInheritanceCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.shareIn

/** The linked TVs, as one player. */
interface TvTarget : RemotePlayer {
    /** A search for more goes on while this is collected. */
    val openTvs: StateFlow<List<LinkedTv>>

    /** As [openTvs], as far as it is known without that search. */
    val knownTvs: StateFlow<List<LinkedTv>>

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
    /** A search for more goes on while this is collected. */
    val openTvs: StateFlow<List<LinkedTv>> get() = tv.openTvs

    private val _chosenTv = MutableStateFlow<String?>(null)

    /** From [chooseTv] until [stop]. Stays when the TV ends the session, whose error may still be on its way. */
    val chosenTv: StateFlow<String?> = _chosenTv.asStateFlow()

    /** Only of the linked TV. Unlike [state], it leaves the Cast SDK alone. */
    val tvState: StateFlow<CastUiState> get() = tv.state

    /** Null while the TV isn't used. */
    private val activeTv get() = if (chosenTv.value == null) null else tv.state.value.takeIf { it.connection.isActive }
    private val current get() = if (activeTv != null) tv else chromecast

    /**
     * Not a `stateIn`: the value must be right at once, as Chromecast's own is, and Chromecast's state must not be read before
     * somebody reads this one, because that starts the Cast SDK.
     */
    @OptIn(ExperimentalForInheritanceCoroutinesApi::class)
    override val state: StateFlow<CastUiState> = object : StateFlow<CastUiState> {
        override val value: CastUiState
            get() {
                activeTv?.let { return it }
                val state = chromecast.state.value
                val isHidden = state.connection == CastConnection.Unavailable || state.connection == CastConnection.NoDevices
                return if (isHidden && tv.knownTvs.value.isNotEmpty()) state.copy(connection = CastConnection.Disconnected) else state
            }
        override val replayCache get() = listOf(value)

        // The flows only say when to look again, so a switch never shows a mix of old and new
        override suspend fun collect(collector: FlowCollector<CastUiState>): Nothing {
            merge(chosenTv, tv.state, chromecast.state, tv.knownTvs).map { value }.distinctUntilChanged().collect(collector)
            awaitCancellation()
        }
    }

    override val playbackErrors: SharedFlow<String> = merge(
        chromecast.playbackErrors.filter { activeTv == null },
        tv.playbackErrors.filter { chosenTv.value != null },
    ).shareIn(scope, SharingStarted.Eagerly)

    /** Ends a Chromecast session first. */
    fun chooseTv(deviceId: String) {
        chromecast.stop()
        _chosenTv.value = deviceId
        tv.choose(deviceId)
    }

    /** [select] picks it. Ends the session of a TV first, which would otherwise play beside it. */
    fun chooseChromecast(select: () -> Unit) {
        leaveTv()
        select()
    }

    private fun leaveTv() {
        if (chosenTv.value == null) return
        _chosenTv.value = null
        tv.stop()
    }

    override suspend fun cast(request: CastRequest) = current.cast(request)
    override fun togglePlay() = current.togglePlay()
    override fun seekBy(deltaMs: Long) = current.seekBy(deltaMs)
    override fun seekTo(ms: Long) = current.seekTo(ms)
    override fun selectTrack(id: Long?) = current.selectTrack(id)
    override fun setVolume(v: Float) = current.setVolume(v)

    override fun stop() {
        val player = current
        _chosenTv.value = null
        player.stop()
    }
}

private val CastConnection.isActive get() = this == CastConnection.Connecting || this == CastConnection.Connected
