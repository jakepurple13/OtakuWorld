package com.programmersbox.anime.shared.cast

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
