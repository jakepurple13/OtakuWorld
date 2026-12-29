package com.programmersbox.anime.shared.cast

import com.programmersbox.anime.shared.link.LinkedTv
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow

/** A player somewhere else that the picker, the mini bar and the remote control. */
interface RemotePlayer {
    val state: StateFlow<CastUiState>

    /** One message each time playing fails after it started. */
    val playbackErrors: SharedFlow<String>

    suspend fun cast(request: CastRequest): CastResult

    fun togglePlay()
    fun seekBy(deltaMs: Long)
    fun seekTo(ms: Long)

    /** Selects subtitle track [id]; null turns subtitles off. */
    fun selectTrack(id: Long?)
    fun setVolume(v: Float)

    /** Stops playback and ends the session. */
    fun stop()
}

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
