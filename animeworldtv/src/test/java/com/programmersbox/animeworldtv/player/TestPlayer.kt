package com.programmersbox.animeworldtv.player

import android.content.Context
import android.os.Looper
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.media3.common.C
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.common.TrackGroup
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.Tracks
import androidx.media3.common.VideoFrameProcessor
import androidx.media3.common.VideoSize
import androidx.media3.common.text.Cue
import androidx.media3.common.text.CueGroup
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.MediaSource
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.programmersbox.anime.shared.ContinueWatchingLog
import com.programmersbox.anime.shared.videoplayer.upscaling.UpscalingSupport
import com.programmersbox.datastore.NewSettingsHandling
import com.programmersbox.datastore.Settings
import com.programmersbox.favoritesdatabase.ChapterWatched
import com.programmersbox.favoritesdatabase.ContinueWatching
import com.programmersbox.favoritesdatabase.HistoryDao
import com.programmersbox.favoritesdatabase.ItemDao
import com.programmersbox.kmpmodels.SourceRepository
import com.programmersbox.kmpuiviews.SystemAlerter
import com.programmersbox.kmpuiviews.downloads.DownloadReadMarker
import com.programmersbox.kmpuiviews.repository.FavoritesRepository
import com.programmersbox.supabaseintegration.auth.AuthManager
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Proxy

/**
 * Plays nothing. Time stands still in it until a test sets [positionMs].
 *
 * @param groups its tracks once it is prepared, each group with one or more formats. A format without a MIME type can't be played.
 * @param adaptive whether it can switch between the formats of a group while it plays, so that it selects more than one
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class TestPlayer(
    private val durationMs: Long = 600_000,
    private val seekable: Boolean = true,
    private val live: Boolean = false,
    private val groups: List<TrackGroup> = emptyList(),
    private val adaptive: Boolean = false,
) : SimpleBasePlayer(Looper.getMainLooper()) {

    /** What it was told to do, in order. */
    val calls = mutableListOf<String>()
    val seeks = mutableListOf<Long>()
    var onRelease: () -> Unit = {}

    /** Its playback thread hangs, so releasing it ends in an error, as in a real player. */
    var isSlowToRelease = false

    /** What it was given to play. */
    var source: MediaSource? = null

    /** Its video effects. Null for a player that was never given any, not even none. */
    var effects: List<Effect>? = null

    /** The subtitle on screen. */
    var cue: String? = null
        set(value) {
            field = value
            invalidateState()
        }

    /** The error that preparing ends in. */
    var failure: String? = null

    var positionMs = 0L
    private var wantsToPlay = true
    private var state = Player.STATE_READY
    private var error: PlaybackException? = null
    private var selection = TrackSelectionParameters.DEFAULT
    private var speed = PlaybackParameters.DEFAULT

    /** A real player doesn't know its tracks until it has loaded some of the video. */
    var knowsTracks = true
        set(value) {
            field = value
            invalidateState()
        }

    var picture: VideoSize = VideoSize.UNKNOWN
        set(value) {
            field = value
            invalidateState()
        }

    /** What a real player selects by itself: one format, or all that differ only in quality if it can switch. */
    private fun TrackGroup.default(): TrackSelectionOverride? {
        val playable = (0 until length).filter { getFormat(it).sampleMimeType != null }
        val first = getFormat(playable.firstOrNull() ?: return null)
        val same = playable.filter { getFormat(it).language == first.language && getFormat(it).label == first.label }
        return TrackSelectionOverride(this, if (adaptive) same else same.take(1))
    }

    /** The first of each type unless something else was chosen, as a real player does for these. */
    private fun tracks(): Tracks {
        if ("prepare" !in calls || !knowsTracks) return Tracks.EMPTY
        val selected = mutableMapOf<Int, TrackSelectionOverride>()
        groups.forEach { group ->
            if (group.type in selection.disabledTrackTypes) return@forEach
            val override = selection.overrides[group]
            val default = group.default() ?: return@forEach
            if (override != null || group.type !in selected) selected[group.type] = override ?: default
        }
        return Tracks(
            groups.map { group ->
                Tracks.Group(
                    group,
                    /* adaptiveSupported = */ adaptive,
                    IntArray(group.length) { if (group.getFormat(it).sampleMimeType == null) C.FORMAT_UNSUPPORTED_TYPE else C.FORMAT_HANDLED },
                    BooleanArray(group.length) { index ->
                        selected[group.type]?.let { it.mediaTrackGroup == group && index in it.trackIndices } == true
                    },
                )
            }
        )
    }

    fun changeTo(state: Int) {
        this.state = state
        invalidateState()
    }

    fun fail(message: String) = fail(PlaybackException(message, null, PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED))

    fun fail(error: PlaybackException) {
        this.error = error
        changeTo(Player.STATE_IDLE)
    }

    override fun getState(): State = State.Builder()
        .setAvailableCommands(Player.Commands.Builder().addAllCommands().build())
        .setPlayWhenReady(wantsToPlay, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
        .setPlaybackState(state)
        .setPlayerError(error)
        .setTrackSelectionParameters(selection)
        .setPlaybackParameters(speed)
        .setVideoSize(picture)
        .setCurrentCues(CueGroup(listOfNotNull(cue?.let { Cue.Builder().setText(it).build() }), 0))
        .setPlaylist(
            listOf(
                MediaItemData.Builder("video")
                    .setDurationUs(if (durationMs == C.TIME_UNSET) C.TIME_UNSET else durationMs * 1_000)
                    .setTracks(tracks())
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
        selection = trackSelectionParameters
        return done("tracks")
    }

    override fun handleSetPlaybackParameters(playbackParameters: PlaybackParameters): ListenableFuture<*> {
        speed = playbackParameters
        return done("speed ${playbackParameters.speed}")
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
                "setMediaSource" -> {
                    source = args[0] as MediaSource
                    calls.add("source").let { }
                }
                "release" -> {
                    if (isSlowToRelease) fail(PlaybackException("Player release timed out.", null, PlaybackException.ERROR_CODE_TIMEOUT))
                    release()
                }
                "setVideoEffects" -> {
                    if (args[0] === VideoFrameProcessor.REDRAW) {
                        calls += "redraw"
                    } else {
                        @Suppress("UNCHECKED_CAST")
                        effects = args[0] as List<Effect>
                        calls += "effects"
                    }
                }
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

/** A TV that can't upscale, or what [support] says. */
fun testUpscaling(support: UpscalingSupport = UpscalingSupport.None) = UpscalingProbe { support }

/** Settings that last as long as the test. */
class TestPreferences : DataStore<Preferences> {
    override val data = MutableStateFlow(emptyPreferences())
    override suspend fun updateData(transform: suspend (Preferences) -> Preferences) =
        transform(data.value).also { data.value = it }
}

/** Knows only what is [watched]. [onWatched] is called on another thread for each episode marked as watched. */
fun testFavorites(
    context: Context,
    watched: Flow<List<ChapterWatched>> = flowOf(emptyList()),
    onWatched: () -> Unit = {},
): FavoritesRepository {
    fun <T> proxy(type: Class<T>, answer: (String) -> Any?): T =
        type.cast(Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { _, method, _ -> answer(method.name) })!!

    val itemDao = proxy(ItemDao::class.java) {
        when (it) {
            "getAllChapters" -> watched
            "getAllFavorites" -> flowOf(emptyList<Any>())
            "insertChapter" -> onWatched()
            else -> null
        }
    }
    return FavoritesRepository(
        dao = itemDao,
        systemAlerter = SystemAlerter(itemDao, context, context.packageName),
        authManager = proxy(AuthManager::class.java) { error(it) },
        sourceRepository = SourceRepository(),
    )
}

/** [onSave] is called on another thread for each row that is written. */
fun testContinueWatchingLog(context: Context, onSave: (ContinueWatching) -> Unit = {}): ContinueWatchingLog {
    val historyDao = Proxy.newProxyInstance(HistoryDao::class.java.classLoader, arrayOf(HistoryDao::class.java)) { _, method, args ->
        if (method.name == "saveContinueWatching") onSave(args[0] as ContinueWatching) else error(method.name)
    } as HistoryDao
    return ContinueWatchingLog(historyDao, testFavorites(context))
}

/** Saves nothing. [onWatched] is called on another thread for each episode marked as watched. */
fun idleReadMarker(context: Context, onWatched: () -> Unit = {}) = DownloadReadMarker(
    testFavorites(context, onWatched = onWatched),
    NewSettingsHandling(
        object : DataStore<Settings> {
            override val data = flowOf(Settings())
            override suspend fun updateData(transform: suspend (Settings) -> Settings) = error("unused")
        }
    ),
)
