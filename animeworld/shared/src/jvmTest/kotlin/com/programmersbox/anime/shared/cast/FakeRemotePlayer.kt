package com.programmersbox.anime.shared.cast

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/** Remembers what it was told. Only jumps show at once, as in [TvLinkPlayer]. */
internal class FakeRemotePlayer(state: CastUiState = onTv) : RemotePlayer {
    override val state = MutableStateFlow(state)
    override val playbackErrors = MutableSharedFlow<String>()
    val told = mutableListOf<String>()
    val volumes = mutableListOf<Float>()

    override suspend fun cast(request: CastRequest) = CastResult.Unsupported

    override fun togglePlay() {
        told += "toggle"
    }

    override fun seekBy(deltaMs: Long) {
        told += "by $deltaMs"
    }

    override fun seekTo(ms: Long) {
        told += "to $ms"
        state.update { it.copy(positionMs = ms) }
    }

    override fun selectTrack(id: Long?) {
        told += "track $id"
    }

    override fun setVolume(v: Float) {
        told += "volume"
        volumes += v
    }

    override fun stop() {
        told += "stop"
    }

    companion object {
        val english = CastTrack(0, "English", "en", "source")
        val german = CastTrack(3, "Deutsch", "de", "source")
        val onTv = CastUiState(
            connection = CastConnection.Connected,
            deviceName = "Living room TV",
            showTitle = "Frieren",
            episodeName = "Episode 1",
            positionMs = 60_000,
            durationMs = 1_440_000,
            playing = true,
            tracks = listOf(english, german),
            activeTrackId = 3,
            volume = 0.5f,
            canSetVolume = true,
            canStyleSubtitles = false,
        )
    }
}
