package com.programmersbox.animeworldtv.player

import android.app.ActivityManager
import android.content.Context
import androidx.annotation.OptIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.unit.IntSize
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.RenderersFactory
import androidx.media3.exoplayer.source.MediaSource
import com.programmersbox.anime.shared.ContinueWatchingLog
import com.programmersbox.anime.shared.NowPlaying
import com.programmersbox.anime.shared.PlaybackStart
import com.programmersbox.anime.shared.StorageHolder
import com.programmersbox.anime.shared.VideoScreen
import com.programmersbox.anime.shared.subtitles.SubtitleSettingsRepository
import com.programmersbox.anime.shared.subtitles.SubtitleStyle
import com.programmersbox.anime.shared.videoplayer.PlaybackSession
import com.programmersbox.anime.shared.videoplayer.UpscalingApplier
import com.programmersbox.anime.shared.videoplayer.hasHdrVideo
import com.programmersbox.anime.shared.videoplayer.upscaling.RedrawableRenderersFactory
import com.programmersbox.anime.shared.videoplayer.upscaling.Upscaling
import com.programmersbox.anime.shared.videoplayer.upscaling.UpscalingSupport
import com.programmersbox.anime.shared.videoplayer.upscaling.UpscalingSwitch
import com.programmersbox.anime.shared.videoplayer.upscaling.effective
import com.programmersbox.anime.shared.videoplayer.upscaling.needsPipeline
import com.programmersbox.anime.shared.videoplayer.upscaling.upscalingSwitch
import com.programmersbox.anime.shared.videoplayer.videoPlayerUpscaling
import com.programmersbox.anime.shared.videoplayer.watchTarget
import com.programmersbox.animeworldtv.link.PlayerRemote
import com.programmersbox.datastore.DataStoreHandler
import com.programmersbox.kmpuiviews.downloads.DownloadReadMarker
import com.programmersbox.kmpuiviews.repository.FavoritesRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLSocketFactory

private const val PROGRESS_MILLIS = 500L

/** The phone's setting. The phone's code for it can't be used from here. */
internal fun ignoreSslSetting() = DataStoreHandler(key = booleanPreferencesKey("ignore_ssl"), defaultValue = true)

/**
 * Plays one episode and remembers where it was left.
 *
 * @param context the application's, because this outlives the activity
 * @param buildPlayer gets the renderers for a player with video effects, or null for a normal one
 */
class TvPlayerViewModel(
    val videoScreen: VideoScreen,
    private val context: Context,
    private val storageHolder: StorageHolder,
    subtitleSettings: SubtitleSettingsRepository,
    downloadReadMarker: DownloadReadMarker,
    private val favoritesRepository: FavoritesRepository,
    continueWatching: ContinueWatchingLog,
    private val remote: PlayerRemote,
    private val upscalingProbe: UpscalingProbe,
    private val buildPlayer: (RenderersFactory?) -> ExoPlayer = { buildExoPlayer(context, it) },
) : ViewModel() {

    // By the time this closes, the holder may already have the next episode, or this one from another server
    private val storage = storageHolder.storageModel

    /** The show and episode that play. Null when the player was opened with only a link. */
    val nowPlaying: NowPlaying? = storageHolder.nowPlaying

    /** Set when a phone sent this episode, or one before it that this one follows. */
    val start: PlaybackStart? = storageHolder.start
    val showTitle: String? = storageHolder.showTitle
    val posterUrl: String? = storageHolder.posterUrl
    val episodeName: String = videoScreen.showName

    /** The `CastTrack.origin` of the subtitles that don't come from the video itself. */
    val subtitleOrigin: String = start?.subtitleOrigin ?: if (videoScreen.downloadOrStream) "downloaded" else "source"

    /** Its player is null until the settings are read, and after [close]. */
    val session = PlaybackSession(
        videoScreen, context, storage, subtitleSettings, downloadReadMarker, viewModelScope, nowPlaying, continueWatching,
        chosenSubtitle = start?.subtitle?.takeIf { it != PlaybackStart.NO_SUBTITLE },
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

    /** Another server was chosen for this episode, which goes on where it was, even near its end. Until the user leaves it. */
    var changesServer = false

    /** Something else is about to take the place of this one, unless [stay] is called. */
    var isSwitching = false
        private set

    /** Whether linked phones may not learn what plays. True until it is known. */
    var isPrivate by mutableStateOf(true)
        private set

    private val _leaveRequests = Channel<Unit>(Channel.CONFLATED)

    /** From a phone. The page closes for each. */
    val leaveRequests: Flow<Unit> = _leaveRequests.receiveAsFlow()

    /** Whether the player starts by itself when it is ready. */
    private var autoPlay = true

    /** Whether the player loads by itself when it is ready. If not, playing makes it load. */
    private var autoLoad = true

    /** The mode that this episode plays with. Off when the stored one failed. */
    var upscaling by mutableStateOf(Upscaling.Off)
        private set

    /** Null until something needed to know. */
    var upscalingSupport by mutableStateOf<UpscalingSupport?>(null)
        private set

    /** An HDR video plays without effects, whatever [upscaling] is: they would cut its colors. */
    var isHdr by mutableStateOf(false)
        private set

    /** Sets the effects of the player. Null for a normal player, which can't have any: Media3 only takes them before it loads. */
    private var effects by mutableStateOf<UpscalingApplier?>(null)
    val hasEffects get() = effects != null

    private val _upscalingFailures = Channel<Unit>(Channel.CONFLATED)

    /** The effects failed, and the episode goes on without them. */
    val upscalingFailures: Flow<Unit> = _upscalingFailures.receiveAsFlow()

    /** The setting when this began to play. Null until then. */
    private var ignoreSsl: Boolean? = null
    private var isClosed = false

    // What the last player knew about the video. The one that takes its place doesn't at first.
    private var lastDurationMs = C.TIME_UNSET
    private var wasLive = false
    private var wasSeekable = false

    /** Whether the position to start at is known to be before the end. */
    private var isInside = start?.positionMs == null

    private val listener = object : Player.Listener {
        override fun onTracksChanged(tracks: Tracks) {
            session.updateTextTracks(tracks)
            // Those of a stopped player say nothing about the video
            if (tracks.isEmpty) return
            isHdr = tracks.hasHdrVideo()
            // Only known now, but before the first picture
            if (isHdr && hasEffects) replacePlayer(upscaling)
        }

        override fun onPlayerError(error: PlaybackException) {
            if (!hasEffects || !error.isFromVideo()) return
            replacePlayer(Upscaling.Off)
            _upscalingFailures.trySend(Unit)
        }

        // Also when another app takes the sound
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (!isPlaying) session.player?.let(::savePosition)
        }

        // The length is known from here on
        override fun onTimelineChanged(timeline: Timeline, reason: Int) {
            session.player?.let(::stayInside)
        }
    }

    private val playing = viewModelScope.launch {
        val ignoreSsl = ignoreSslSetting().get()
        // The source needs the default subtitle, which comes with it
        snapshotFlow { session.initialSubtitleStyle }.filterNotNull().first()
        launch {
            // Doesn't come again for the same mode, so one that failed stays off
            videoPlayerUpscaling.asFlow().distinctUntilChanged().collectLatest { stored ->
                val mode = stored.playable()
                if (this@TvPlayerViewModel.ignoreSsl == null) start(ignoreSsl, mode) else show(mode)
            }
        }
        while (true) {
            delay(PROGRESS_MILLIS)
            session.player?.let(::reportProgress)
        }
    }

    init {
        viewModelScope.launch {
            isPrivate = start?.incognito == true || runCatching { isMarkedIncognito() }.getOrDefault(true)
        }
        remote.attach(this)
    }

    private suspend fun isMarkedIncognito(): Boolean {
        val file = withContext(Dispatchers.IO) { videoScreen.watchTarget(session.localFile) }
        return listOfNotNull(file?.source ?: videoScreen.source, file?.itemUrl ?: videoScreen.itemUrl)
            .any { favoritesRepository.isIncognito(it) }
    }

    fun requestLeave() {
        _leaveRequests.trySend(Unit)
    }

    /** Tells whoever sent this episode. */
    fun onError(message: String?) {
        start?.onError(message)
    }

    private fun start(ignoreSsl: Boolean, mode: Upscaling) {
        this.ignoreSsl = ignoreSsl
        val player = newPlayer(mode)
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .apply {
                session.defaultSubtitle?.let { setPreferredTextLanguage(session.subtitles[it].lang) }
                val hasSubtitle = when (start?.subtitle) {
                    null -> session.initialSubtitleStyle?.autoEnable != false
                    else -> start.subtitle != PlaybackStart.NO_SUBTITLE
                }
                if (!hasSubtitle) setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
            }
            .build()
        load(player, start?.positionMs ?: session.loadPosition(), autoPlay, autoLoad)
    }

    /** With the effects for [mode], if it needs any. */
    @OptIn(UnstableApi::class)
    private fun newPlayer(mode: Upscaling): ExoPlayer {
        val needsEffects = needsPipeline(mode, upscalingSupport ?: UpscalingSupport.None, isHdr)
        val player = buildPlayer(if (needsEffects) RedrawableRenderersFactory(context) else null)
        player.addListener(listener)
        effects = if (needsEffects) UpscalingApplier() else null
        effects?.apply(player, mode, screenSize(), hdr = false, redrawIfPaused = false)
        upscaling = mode
        return player
    }

    @OptIn(UnstableApi::class)
    private fun load(player: ExoPlayer, positionMs: Long, playWhenReady: Boolean, prepare: Boolean) {
        player.setMediaSource(newSource())
        // Without a position a live stream starts at what is on now
        if (positionMs > 0) player.seekTo(positionMs)
        stayInside(player)
        player.playWhenReady = playWhenReady
        session.player = player
        // The last one, because what it finds can already replace the player
        if (prepare) player.prepare()
    }

    /** One for each player. The thread of a player that is slow to release may still have the last one. */
    private fun newSource(): MediaSource {
        val ignoreSsl = ignoreSsl == true
        if (ignoreSsl) CertificateChecks.hold(this)
        return session.mediaSource(ignoreSsl)
    }

    /**
     * That of the display. A 4K TV often draws its UI at 1080p, so a view would say less. The pictures of 4K need more
     * memory than a TV with little of it can spare.
     */
    @OptIn(UnstableApi::class)
    private fun screenSize(): IntSize {
        val size = Util.getCurrentDisplayModeSize(context)
        val hasLittleMemory = context.getSystemService(ActivityManager::class.java).isLowRamDevice
        return if (hasLittleMemory) IntSize(size.x.coerceAtMost(1920), size.y.coerceAtMost(1080)) else IntSize(size.x, size.y)
    }

    /** This mode, or what the TV can do instead. Off doesn't wait for the answer. */
    private suspend fun Upscaling.playable() = if (this == Upscaling.Off) this else effective(findUpscalingSupport())

    suspend fun findUpscalingSupport(): UpscalingSupport = upscalingProbe.support().also { upscalingSupport = it }

    fun changeUpscaling(mode: Upscaling) {
        viewModelScope.launch {
            videoPlayerUpscaling.set(mode)
            // It may be the stored one, and only off because it failed
            show(mode.playable())
        }
    }

    private fun show(mode: Upscaling) {
        val player = session.player ?: return
        if (mode == upscaling) return
        // The phone keeps the effects until the next episode. A TV has less power to spare for nothing.
        if (mode == Upscaling.Off && hasEffects) return replacePlayer(mode)
        when (upscalingSwitch(hasEffects, mode, upscalingSupport ?: UpscalingSupport.None, isHdr)) {
            UpscalingSwitch.Live -> effects?.apply(player, mode, screenSize(), hdr = false)
            UpscalingSwitch.Rebuild -> replacePlayer(mode)
            UpscalingSwitch.Snap -> Unit
        }
        upscaling = mode
    }

    /** Goes on with the same stream in another player, which has effects if [mode] needs them. */
    private fun replacePlayer(mode: Upscaling) {
        val old = session.player ?: return
        pendingJump.finish(old)
        lastDurationMs = old.knownDuration()
        wasLive = old.isLive()
        wasSeekable = old.canSeek()
        val position = old.currentPosition
        val playWhenReady = old.playWhenReady
        val wasLoaded = old.playbackState != Player.STATE_IDLE || old.playerError != null
        val tracks = old.trackSelectionParameters
        val speed = old.playbackParameters
        // As a pause would. The page can close before the next player is there.
        savePosition(old)
        old.removeListener(listener)
        // First, because it tells its listeners when it is too slow to release. That is no error of this episode anymore.
        session.player = null
        // Before the next one is built, because a TV may have only one decoder
        old.release()
        if (isClosed) return
        val player = newPlayer(mode)
        player.trackSelectionParameters = tracks
        player.playbackParameters = speed
        load(player, position, playWhenReady, prepare = wasLoaded)
    }

    /** The length, also while a new player goes on with the video and doesn't know it yet. 0 or less means unknown. */
    internal fun Player.knownDuration() = duration.takeIf { it > 0 } ?: lastDurationMs
    internal fun Player.isLive() = isCurrentMediaItemLive || (duration <= 0 && wasLive)
    internal fun Player.canSeek() = isCurrentMediaItemSeekable || (duration <= 0 && wasSeekable)

    /** A phone can ask for any position. Past the end the page would close at once. */
    private fun stayInside(player: Player) {
        if (isInside || player.duration <= 0) return
        isInside = true
        if (player.currentPosition >= player.duration) player.seekTo(0)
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
     * @param changesServer the same episode is loaded again. One that has ended starts over all the same.
     */
    fun prepareToSwitch(changesServer: Boolean = false) {
        this.changesServer = changesServer && session.player?.playbackState != Player.STATE_ENDED
        isSwitching = true
        autoLoad = false
        pause()
        session.player?.let {
            reportProgress(it)
            it.stop()
        }
    }

    /** For when what [prepareToSwitch] was called for doesn't come. */
    fun stay() {
        isSwitching = false
    }

    /** Saves the position and ends playback for good. Call it before going back, because Details shows the position. */
    fun close() {
        release()
        // Both, because a source may answer with the same storage twice
        if (storageHolder.storageModel === storage && storageHolder.nowPlaying === nowPlaying) {
            storageHolder.clear()
        }
    }

    private fun release() {
        isClosed = true
        playing.cancel()
        remote.detach(this)
        session.player?.let { player ->
            pendingJump.finish(player)
            reportProgress(player)
            savePosition(player)
            session.player = null
            player.removeListener(listener)
            player.release()
        }
        // After the player, which may still load until then
        CertificateChecks.letGo(this)
    }

    // Android can end the activity while the process and the page live on. The page is then built again, and what a phone
    // sent, incognito above all, is only in the holder. When the page is gone for good, the next episode replaces it there.
    override fun onCleared() = if (start == null) close() else release()

    // A live stream is always near the end of what it has so far, which would count as watched
    private fun reportProgress(player: Player) {
        if (!player.isLive() && start?.incognito != true) session.onPlaybackProgress(player.currentPosition, player.knownDuration())
    }

    /** What is live or near its end starts from the beginning next time. There, the next episode would soon take its place. */
    private fun savePosition(player: Player) {
        val position = player.currentPosition
        val isAtEnd = player.playbackState == Player.STATE_ENDED || isUpNext(position, player.knownDuration())
        val toSave = if (player.isLive() || (isAtEnd && !changesServer)) 0 else position
        start?.positionMs = toSave
        // The link of an episode without its own URL is another one each time
        if (start == null || (!start.incognito && videoScreen.episodeUrl != null)) session.savePosition(toSave)
    }
}

/** Forgets the stream. The next player would take it for its own. */
internal fun StorageHolder.clear() {
    storageModel = null
    showTitle = null
    posterUrl = null
    showUrl = null
    nowPlaying = null
    start = null
}

private const val RELEASE_MILLIS = 1_500L

/** The phone's player. It has the [renderers] only for video effects. */
@OptIn(UnstableApi::class)
internal fun buildExoPlayer(context: Context, renderers: RenderersFactory?): ExoPlayer = ExoPlayer.Builder(context)
    .apply { if (renderers != null) setRenderersFactory(renderers) }
    .setHandleAudioBecomingNoisy(true)
    .setAudioAttributes(
        AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .build(),
        /* handleAudioFocus = */ true,
    )
    // Upscaling can need more than the usual 500 ms, and its decoder should be free before the next player wants one. The
    // main thread waits for it, but far less than Android allows.
    .setReleaseTimeoutMs(RELEASE_MILLIS)
    .build()

/**
 * How the process checks certificates. [PlaybackSession.mediaSource] turns that off for everything in the process, and
 * never on again. The next episode begins before the last one is released, so they come back when nobody needs them off.
 */
private object CertificateChecks {
    private val holders = mutableSetOf<Any>()
    private var kept: Pair<SSLSocketFactory, HostnameVerifier>? = null

    /** Call it before they are turned off. As often as you like. */
    fun hold(holder: Any) {
        if (holders.isEmpty()) kept = HttpsURLConnection.getDefaultSSLSocketFactory() to HttpsURLConnection.getDefaultHostnameVerifier()
        holders += holder
    }

    fun letGo(holder: Any) {
        if (!holders.remove(holder) || holders.isNotEmpty()) return
        val (factory, verifier) = kept ?: return
        HttpsURLConnection.setDefaultSSLSocketFactory(factory)
        HttpsURLConnection.setDefaultHostnameVerifier(verifier)
        kept = null
    }
}
