package com.programmersbox.animeworldtv.link

import com.programmersbox.anime.shared.cast.CastConnection
import com.programmersbox.anime.shared.cast.CastRequest
import com.programmersbox.anime.shared.cast.CastUiState
import com.programmersbox.anime.shared.cast.PlaybackTargets
import com.programmersbox.anime.shared.cast.RemotePlayer
import com.programmersbox.anime.shared.cast.TvTarget
import com.programmersbox.anime.shared.link.LinkedTv
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow

/** What the phone plays on a TV is in [tvState]. */
internal class FakeTargets(scope: CoroutineScope) {
    val tvState = MutableStateFlow(CastUiState(CastConnection.Disconnected))
    val targets = PlaybackTargets(Player(MutableStateFlow(CastUiState(CastConnection.NoDevices))), Tv(), scope)

    private open class Player(override val state: MutableStateFlow<CastUiState>) : RemotePlayer {
        override val playbackErrors = MutableSharedFlow<String>()
        override suspend fun cast(request: CastRequest) = error("unused")
        override fun togglePlay() = Unit
        override fun seekBy(deltaMs: Long) = Unit
        override fun seekTo(ms: Long) = Unit
        override fun selectTrack(id: Long?) = Unit
        override fun setVolume(v: Float) = Unit
        override fun stop() = Unit
    }

    private inner class Tv : Player(tvState), TvTarget {
        override val openTvs = MutableStateFlow(emptyList<LinkedTv>())
        override val knownTvs = MutableStateFlow(emptyList<LinkedTv>())
        override fun choose(deviceId: String) = Unit
    }
}
