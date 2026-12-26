package com.programmersbox.animeworldtv.player

import android.content.Context
import androidx.annotation.OptIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.programmersbox.anime.shared.ContinueWatchingLog
import com.programmersbox.anime.shared.NowPlaying
import com.programmersbox.anime.shared.StorageHolder
import com.programmersbox.anime.shared.VideoScreen
import com.programmersbox.anime.shared.subtitles.SubtitleSettingsRepository
import com.programmersbox.anime.shared.subtitles.SubtitleStyle
import com.programmersbox.anime.shared.videoplayer.PlaybackSession
import com.programmersbox.datastore.otakuDataStore
import com.programmersbox.kmpuiviews.downloads.DownloadReadMarker
import com.programmersbox.kmpuiviews.repository.FavoritesRepository
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

private const val PROGRESS_MILLIS = 500L

/** The phone's setting. The phone's code for it can't be used from here. */
private val IGNORE_SSL = booleanPreferencesKey("ignore_ssl")

/**
 * Plays one episode and remembers where it was left.
 *
 * @param context the application's, because this outlives the activity
 */
class TvPlayerViewModel(
    videoScreen: VideoScreen,
    private val context: Context,
    private val storageHolder: StorageHolder,
    subtitleSettings: SubtitleSettingsRepository,
    downloadReadMarker: DownloadReadMarker,
    favoritesRepository: FavoritesRepository,
    continueWatching: ContinueWatchingLog,
    private val buildPlayer: (Context) -> ExoPlayer = ::buildExoPlayer,
) : ViewModel() {

    // By the time this closes, the holder may already have the next episode, or this one from another server
    private val storage = storageHolder.storageModel

    /** The show and episode that play. Null when the player was opened with only a link. */
    val nowPlaying: NowPlaying? = storageHolder.nowPlaying

    /** Its player is null until the settings are read, and after [close]. */
    val session = PlaybackSession(
        videoScreen, context, storage, subtitleSettings, downloadReadMarker, viewModelScope, nowPlaying, continueWatching,
    )

    val pendingJump = PendingJump()

    /** The URLs of the show's watched episodes. */
    val watched: StateFlow<Set<String>> = (nowPlaying?.let { favoritesRepository.getChapters(it.show.url) } ?: emptyFlow())
        .map { episodes -> episodes.mapTo(mutableSetOf()) { it.url } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())

    /** Such as "Vidwave 1080p". Null when the source says nothing about its stream. */
    val server: String? = listOfNotNull(storage?.server, storage?.quality)
        .filter { it.isNotBlank() }
        .joinToString(" ")
        .ifEmpty { null }

    var pictureSize by mutableStateOf(TvPictureSize.Fit)

    /** Whether the next episode may still be offered here. False once the user has answered, or the time for that was over. */
    var offersNext by mutableStateOf(true)

    /** The next episode follows this one, so it starts from the beginning next time. Unless the user goes on with this one. */
    private var isOver = false

    /** Whether the player starts by itself when it is ready. */
    private var autoPlay = true

    /** Whether the player loads by itself when it is ready. If not, playing makes it load. */
    private var autoLoad = true

    private val listener = object : Player.Listener {
        override fun onTracksChanged(tracks: Tracks) = session.updateTextTracks(tracks)

        // Also when another app takes the sound
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (!isPlaying) session.player?.let(::savePosition)
        }

        // These two are for when the next episode couldn't load
        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            if (playWhenReady) isOver = false
        }

        override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
            if (reason == Player.DISCONTINUITY_REASON_SEEK) isOver = false
        }
    }

    private val playing = viewModelScope.launch {
        val ignoreSsl = otakuDataStore.data.first()[IGNORE_SSL] ?: true
        // The source needs the default subtitle, which comes with it
        snapshotFlow { session.initialSubtitleStyle }.filterNotNull().first()
        val player = start(ignoreSsl)
        while (true) {
            delay(PROGRESS_MILLIS)
            reportProgress(player)
        }
    }

    @OptIn(UnstableApi::class)
    private fun start(ignoreSsl: Boolean): ExoPlayer {
        val source = session.mediaSource(ignoreSsl)
        val player = buildPlayer(context)
        player.addListener(listener)
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .apply {
                session.defaultSubtitle?.let { setPreferredTextLanguage(session.subtitles[it].lang) }
                if (session.initialSubtitleStyle?.autoEnable == false) setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
            }
            .build()
        player.setMediaSource(source)
        // Without a position a live stream starts at what is on now
        session.loadPosition().takeIf { it > 0 }?.let(player::seekTo)
        player.playWhenReady = autoPlay
        if (autoLoad) player.prepare()
        session.player = player
        return player
    }

    fun changeSubtitles(transform: (SubtitleStyle) -> SubtitleStyle) {
        viewModelScope.launch { session.subtitleSettings.update(transform) }
    }

    /** For when nothing on screen can control it anymore. It stays paused after that. */
    fun pause() {
        autoPlay = false
        session.player?.let {
            it.pause()
            pendingJump.finish(it)
            savePosition(it)
        }
    }

    /**
     * Saves the position and stops playback. Call before loading another episode or server.
     *
     * The old player stays until its page is gone, so this also frees its decoder: a TV may have only one. If the load is
     * cancelled, playing again continues from the same position.
     *
     * @param isOver this episode counts as finished, although its last seconds may not have played
     */
    fun prepareToSwitch(isOver: Boolean = false) {
        autoLoad = false
        pause()
        session.player?.let {
            reportProgress(it)
            it.stop()
            if (isOver) {
                this.isOver = true
                savePosition(it)
            }
        }
    }

    /** Saves the position and ends playback for good. Call it before going back, because Details shows the position. */
    fun close() {
        playing.cancel()
        // Both, because a source may answer with the same storage twice
        if (storageHolder.storageModel === storage && storageHolder.nowPlaying === nowPlaying) {
            storageHolder.storageModel = null
            storageHolder.showTitle = null
            storageHolder.posterUrl = null
            storageHolder.showUrl = null
            storageHolder.nowPlaying = null
        }
        val player = session.player ?: return
        pendingJump.finish(player)
        reportProgress(player)
        savePosition(player)
        session.player = null
        player.removeListener(listener)
        player.release()
    }

    override fun onCleared() = close()

    // A live stream is always near the end of what it has so far, which would count as watched
    private fun reportProgress(player: Player) {
        if (!player.isCurrentMediaItemLive) session.onPlaybackProgress(player.currentPosition, player.duration)
    }

    /** What is over, or live, starts from the beginning next time. */
    private fun savePosition(player: Player) {
        val startsOver = isOver || player.playbackState == Player.STATE_ENDED || player.isCurrentMediaItemLive
        session.savePosition(if (startsOver) 0 else player.currentPosition)
    }
}

/** The phone's player without its upscaling. */
internal fun buildExoPlayer(context: Context): ExoPlayer = ExoPlayer.Builder(context)
    .setHandleAudioBecomingNoisy(true)
    .setAudioAttributes(
        AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .build(),
        /* handleAudioFocus = */ true,
    )
    .build()
