package com.programmersbox.animeworldtv.player

import android.content.Context
import android.os.Looper
import androidx.datastore.core.DataStore
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.exoplayer.ExoPlayer
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.programmersbox.datastore.NewSettingsHandling
import com.programmersbox.datastore.Settings
import com.programmersbox.favoritesdatabase.ItemDao
import com.programmersbox.kmpmodels.SourceRepository
import com.programmersbox.kmpuiviews.SystemAlerter
import com.programmersbox.kmpuiviews.downloads.DownloadReadMarker
import com.programmersbox.kmpuiviews.repository.FavoritesRepository
import com.programmersbox.supabaseintegration.auth.AuthManager
import kotlinx.coroutines.flow.flowOf
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Proxy

/** Plays nothing. Time stands still in it until a test sets [positionMs]. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class TestPlayer(
    private val durationMs: Long = 600_000,
    private val seekable: Boolean = true,
    private val live: Boolean = false,
) : SimpleBasePlayer(Looper.getMainLooper()) {

    /** What it was told to do, in order. */
    val calls = mutableListOf<String>()
    val seeks = mutableListOf<Long>()
    var onRelease: () -> Unit = {}

    /** The error that preparing ends in. */
    var failure: String? = null

    var positionMs = 0L
    private var wantsToPlay = true
    private var state = Player.STATE_READY
    private var error: PlaybackException? = null
    private var tracks = TrackSelectionParameters.DEFAULT

    fun changeTo(state: Int) {
        this.state = state
        invalidateState()
    }

    fun fail(message: String) {
        error = PlaybackException(message, null, PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED)
        changeTo(Player.STATE_IDLE)
    }

    override fun getState(): State = State.Builder()
        .setAvailableCommands(Player.Commands.Builder().addAllCommands().build())
        .setPlayWhenReady(wantsToPlay, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
        .setPlaybackState(state)
        .setPlayerError(error)
        .setTrackSelectionParameters(tracks)
        .setPlaylist(
            listOf(
                MediaItemData.Builder("video")
                    .setDurationUs(if (durationMs == C.TIME_UNSET) C.TIME_UNSET else durationMs * 1_000)
                    .setIsSeekable(seekable)
                    .setIsDynamic(live)
                    .setLiveConfiguration(if (live) MediaItem.LiveConfiguration.UNSET else null)
                    .build()
            )
        )
        .setContentPositionMs { positionMs }
        .build()

    private fun done(call: String): ListenableFuture<*> {
        calls += call
        return Futures.immediateVoidFuture()
    }

    override fun handleSetPlayWhenReady(playWhenReady: Boolean): ListenableFuture<*> {
        wantsToPlay = playWhenReady
        return done(if (playWhenReady) "play" else "pause")
    }

    override fun handleSeek(mediaItemIndex: Int, positionMs: Long, seekCommand: Int): ListenableFuture<*> {
        this.positionMs = positionMs
        seeks += positionMs
        // As a real one, which plays on from there
        if (state == Player.STATE_ENDED) state = Player.STATE_READY
        return done("seek $positionMs")
    }

    override fun handlePrepare(): ListenableFuture<*> {
        if (state == Player.STATE_IDLE) state = Player.STATE_READY
        failure?.let(::fail)
        return done("prepare")
    }

    override fun handleStop(): ListenableFuture<*> {
        state = Player.STATE_IDLE
        return done("stop")
    }

    override fun handleSetTrackSelectionParameters(trackSelectionParameters: TrackSelectionParameters): ListenableFuture<*> {
        tracks = trackSelectionParameters
        return done("tracks")
    }

    override fun handleSetVideoOutput(videoOutput: Any): ListenableFuture<*> = Futures.immediateVoidFuture()
    override fun handleClearVideoOutput(videoOutput: Any?): ListenableFuture<*> = Futures.immediateVoidFuture()

    override fun handleRelease(): ListenableFuture<*> {
        onRelease()
        return done("release")
    }

    /** This player where only an ExoPlayer will do. */
    fun asExoPlayer(): ExoPlayer =
        Proxy.newProxyInstance(javaClass.classLoader, arrayOf(ExoPlayer::class.java)) { self, method, args ->
            when (method.name) {
                "setMediaSource" -> calls.add("source").let { }
                "equals" -> self === args[0]
                "hashCode" -> System.identityHashCode(self)
                "toString" -> "TestPlayer"
                else -> try {
                    Player::class.java.getMethod(method.name, *method.parameterTypes).invoke(this, *args.orEmpty())
                } catch (e: InvocationTargetException) {
                    throw e.targetException
                }
            }
        } as ExoPlayer
}

/** Saves nothing. [onWatched] is called on another thread for each episode marked as watched. */
fun idleReadMarker(context: Context, onWatched: () -> Unit = {}): DownloadReadMarker {
    fun <T> proxy(type: Class<T>, answer: (String) -> Any?): T =
        type.cast(Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { _, method, _ -> answer(method.name) })!!

    val itemDao = proxy(ItemDao::class.java) { if (it == "insertChapter") onWatched() else null }
    return DownloadReadMarker(
        FavoritesRepository(
            dao = itemDao,
            systemAlerter = SystemAlerter(itemDao, context, context.packageName),
            authManager = proxy(AuthManager::class.java) { error(it) },
            sourceRepository = SourceRepository(),
        ),
        NewSettingsHandling(
            object : DataStore<Settings> {
                override val data = flowOf(Settings())
                override suspend fun updateData(transform: suspend (Settings) -> Settings) = error("unused")
            }
        ),
    )
}
