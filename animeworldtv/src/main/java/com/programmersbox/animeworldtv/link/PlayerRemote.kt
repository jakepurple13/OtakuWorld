package com.programmersbox.animeworldtv.link

import android.content.Context
import android.media.AudioManager
import android.util.Log
import androidx.annotation.OptIn
import androidx.compose.runtime.snapshotFlow
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import com.programmersbox.anime.shared.VideoScreen
import com.programmersbox.anime.shared.cast.CastTrack
import com.programmersbox.anime.shared.link.Control
import com.programmersbox.anime.shared.link.LinkAction
import com.programmersbox.anime.shared.link.LinkPlayerState
import com.programmersbox.animeworldtv.player.TvPlayerViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.transform
import kotlinx.coroutines.flow.transformLatest
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private val StateEvery = 1.seconds

/** The least time between two changes of the subtitle. Karaoke has many a second, more than a slow phone can follow. */
private val CueEvery = 250.milliseconds

/** The state must fit in one message, whatever the video holds. */
private const val MAX_CUE = 500
private const val MAX_LABEL = 100
private const val MAX_TRACKS = 200

private val Shown = intArrayOf(
    Player.EVENT_IS_PLAYING_CHANGED,
    Player.EVENT_PLAYBACK_STATE_CHANGED,
    Player.EVENT_POSITION_DISCONTINUITY,
    Player.EVENT_TIMELINE_CHANGED,
    Player.EVENT_TRACKS_CHANGED,
)

/** The player that is open, for whoever controls it from outside. For the main thread only. */
@OptIn(UnstableApi::class)
@kotlin.OptIn(ExperimentalCoroutinesApi::class)
class PlayerRemote(context: Context) {
    private val audio = context.getSystemService(AudioManager::class.java)
    private val open = MutableStateFlow<TvPlayerViewModel?>(null)
    private val volumeChanges = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    /**
     * Null while no player is open. Begins with the state of now. After that at once on a change and every second, but only
     * what differs, so nothing while it is paused.
     */
    val state: Flow<LinkPlayerState?> = open
        .flatMapLatest<TvPlayerViewModel?, LinkPlayerState?> { viewModel ->
            if (viewModel == null) flowOf(null) else viewModel.changes().transformLatest {
                while (true) {
                    emit(viewModel.linkState())
                    delay(StateEvery)
                }
            }
        }
        .distinctUntilChanged()

    /** A page that was stopped before it had its player. */
    private var stopped: VideoScreen? = null

    /** From now on [player] is the open one. The page of the one before may still be there for a moment. */
    fun attach(player: TvPlayerViewModel) {
        open.value = player
        if (player.videoScreen == stopped) player.requestLeave()
        stopped = null
    }

    /** Does nothing when another player is open by now. */
    fun detach(player: TvPlayerViewModel) {
        open.compareAndSet(player, null)
    }

    /** Saves the position and stops, because another episode takes the place of this one. */
    fun prepareToSwitch() {
        open.value?.prepareToSwitch()
    }

    /**
     * While another episode is on its way, only stopping and the volume work: anything else would wake up the old one.
     *
     * @param page the player's page that is on top, if there is one. Its player may not be there yet.
     */
    fun control(message: Control, page: VideoScreen? = null) {
        val viewModel = open.value
        if (message.action == LinkAction.Stop && page != null && page != viewModel?.videoScreen) stopped = page
        if (viewModel == null) return
        if (viewModel.isSwitching && message.action != LinkAction.Stop && message.action != LinkAction.SetVolume) return
        val player = viewModel.session.player
        when (message.action) {
            LinkAction.TogglePlay -> Util.handlePlayPauseButtonAction(player)
            LinkAction.SeekTo -> if (player != null) seek(viewModel, player, message.positionMs ?: return)
            LinkAction.SelectTrack -> {
                val id = message.trackId
                val option = id?.let { viewModel.session.textTracks.getOrNull(it.toIntOrNull() ?: return) ?: return }
                viewModel.session.selectTextTrack(option)
            }

            LinkAction.SetVolume -> setVolume(message.volume ?: return)
            LinkAction.Stop -> viewModel.requestLeave()
        }
    }

    private fun Long.toIntOrNull() = takeIf { it in 0..Int.MAX_VALUE }?.toInt()

    private fun seek(viewModel: TvPlayerViewModel, player: Player, positionMs: Long) {
        // Without a length there is no telling whether it is inside the video
        if (!player.isCurrentMediaItemSeekable || player.duration <= 0) return
        // A jump of the remote that still waits would undo this one
        viewModel.pendingJump.targetMs = null
        player.seekTo(positionMs.coerceIn(0, player.duration))
    }

    private fun setVolume(volume: Float) {
        if (!volume.isFinite() || audio.isVolumeFixed) return
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        try {
            audio.setStreamVolume(AudioManager.STREAM_MUSIC, (volume.coerceIn(0f, 1f) * max).roundToInt(), AudioManager.FLAG_SHOW_UI)
        } catch (e: SecurityException) {
            Log.w("PlayerRemote", "The volume can't be changed while the TV doesn't disturb", e)
        }
        volumeChanges.tryEmit(Unit)
    }

    /** Whenever something may have changed, except the position. The first one comes at once. */
    private fun TvPlayerViewModel.changes(): Flow<Unit> = merge(
        snapshotFlow { session.player }.flatMapLatest { it?.on(*Shown) ?: emptyFlow() },
        snapshotFlow { session.player }.flatMapLatest { it?.on(Player.EVENT_CUES) ?: emptyFlow() }.conflate().transform {
            emit(it)
            delay(CueEvery)
        },
        snapshotFlow { Triple(session.player, session.textTracks, isPrivate) }.map { },
        volumeChanges,
    ).onStart { emit(Unit) }.conflate()

    private fun Player.on(vararg wanted: Int): Flow<Unit> = callbackFlow {
        val listener = object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) {
                if (events.containsAny(*wanted)) trySend(Unit)
            }
        }
        addListener(listener)
        awaitClose { removeListener(listener) }
    }

    private fun TvPlayerViewModel.linkState(): LinkPlayerState {
        val player = session.player
        val tracks = session.textTracks
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        return LinkPlayerState(
            showTitle = showTitle.takeUnless { isPrivate },
            episodeName = episodeName.takeUnless { isPrivate },
            posterUrl = posterUrl.takeUnless { isPrivate },
            positionMs = player?.currentPosition?.coerceAtLeast(0) ?: 0,
            durationMs = player?.takeUnless { it.isCurrentMediaItemLive }?.duration?.coerceAtLeast(0) ?: 0,
            playing = player?.isPlaying == true,
            tracks = tracks.mapIndexedNotNull { index, option ->
                val format = option.group.getTrackFormat(0)
                val isOwn = session.subtitles.any { it.lang == format.label }
                CastTrack(
                    id = index.toLong(),
                    label = option.label.take(MAX_LABEL),
                    language = format.language.takeUnless { isOwn },
                    origin = if (isOwn) subtitleOrigin else "stream",
                ).takeIf { option.group.isSupported }
            }.take(MAX_TRACKS),
            activeTrackId = tracks.indexOfFirst { it.selected }.takeIf { it >= 0 }?.toLong(),
            volume = if (max > 0) audio.getStreamVolume(AudioManager.STREAM_MUSIC) / max.toFloat() else 0f,
            // What is said can tell what it is
            currentCue = player?.takeUnless { isPrivate }?.currentCues?.cues?.mapNotNull { it.text }
                ?.joinToString("\n")?.take(MAX_CUE)?.ifBlank { null },
            canSetVolume = !audio.isVolumeFixed,
            requestId = start?.requestId,
            isNext = start?.isNext == true,
        )
    }
}
