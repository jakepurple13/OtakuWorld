package com.programmersbox.anime.shared.videoplayer

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.core.net.toUri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.util.Util
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.upstream.BandwidthMeter
import com.programmersbox.anime.shared.ContinueWatchingLog
import com.programmersbox.anime.shared.StorageHolder
import com.programmersbox.anime.shared.VideoScreen
import com.programmersbox.anime.shared.cast.CastRequest
import com.programmersbox.anime.shared.cast.about
import com.programmersbox.anime.shared.cast.castSourceHeaders
import com.programmersbox.anime.shared.cast.closestSubtitleIndex
import com.programmersbox.anime.shared.clear
import com.programmersbox.anime.shared.downloads.subtitleFormatFromUrl
import com.programmersbox.anime.shared.subtitles.SubtitleSettingsRepository
import com.programmersbox.helpfulutils.audioManager
import com.programmersbox.helpfulutils.battery
import com.programmersbox.kmpmodels.KmpSubtitle
import com.programmersbox.kmpuiviews.downloads.DownloadReadMarker
import com.programmersbox.uiviews.utils.BatteryInformation2
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.security.cert.X509Certificate
import java.util.Formatter
import java.util.Locale
import javax.net.ssl.X509TrustManager

class VideoViewModel(
    private val videoScreen: VideoScreen,
    context: Context,
    private val storageHolder: StorageHolder,
    val subtitleSettings: SubtitleSettingsRepository,
    downloadReadMarker: DownloadReadMarker,
    continueWatching: ContinueWatchingLog,
) : ViewModel() {

    // The episode that is this player's own: by the time it closes, the holder may have the next one. A download holds
    // nothing, so what is there belongs to another player.
    private val storage = storageHolder.storageModel.takeUnless { videoScreen.downloadOrStream }
    internal val nowPlaying = storageHolder.nowPlaying.takeUnless { videoScreen.downloadOrStream }
    private val showUrl = storageHolder.showUrl.takeUnless { videoScreen.downloadOrStream }
    val showTitle = storageHolder.showTitle.takeUnless { videoScreen.downloadOrStream }
    val posterUrl = storageHolder.posterUrl.takeUnless { videoScreen.downloadOrStream }
    val sourceName = storageHolder.sourceName.takeUnless { videoScreen.downloadOrStream }

    internal val session = PlaybackSession(
        videoScreen,
        context,
        storage,
        subtitleSettings,
        downloadReadMarker,
        viewModelScope,
        nowPlaying,
        continueWatching,
    )

    val showPath get() = session.showPath
    val showName = videoScreen.showName
    val downloadOrStream get() = session.downloadOrStream
    val requestHeaders get() = session.requestHeaders
    private val sourceOnlyHeaders = castSourceHeaders(storage?.headers.orEmpty(), videoScreen.referer)
    private val localFile get() = session.localFile
    val subtitles get() = session.subtitles
    val mimeType get() = session.mimeType
    val resumeKey get() = session.resumeKey
    val initialSubtitleStyle get() = session.initialSubtitleStyle
    val defaultSubtitle get() = session.defaultSubtitle
    val textTracks get() = session.textTracks
    var subtitleSheetOpen by mutableStateOf(false)

    fun onPlaybackProgress(positionMs: Long, durationMs: Long) = session.onPlaybackProgress(positionMs, durationMs)
    fun updateTextTracks(tracks: Tracks) = session.updateTextTracks(tracks)
    fun selectTextTrack(option: TextTrackOption?) = session.selectTextTrack(option)
    fun loadPosition(): Long = session.loadPosition()
    fun mediaSource(ignoreSsl: Boolean): MediaSource = session.mediaSource(ignoreSsl)

    val upscalingApplier = UpscalingApplier()

    /** Whether the video that plays is HDR; false until its tracks are known. */
    var hdrVideo by mutableStateOf(false)

    /** The picture's shape as the video track tells it; null until its tracks are known, or if it doesn't say. */
    var trackAspectRatio by mutableStateOf<Float?>(null)

    private var lastAspectRatio = 16 / 9f

    /** The picture's width divided by its height. 16:9 until it is known. */
    internal val videoAspectRatio: Float
        get() = trackAspectRatio
            ?: pictureZoom.video.takeIf { it.minDimension > 0f }?.let { it.width / it.height }
            ?: lastAspectRatio

    /** For before a rebuilt player takes over, which may not tell its picture's shape at first, or at all. */
    internal fun keepAspectRatio() {
        lastAspectRatio = videoAspectRatio
    }

    internal val originalVolume = OriginalVolume(context.audioManager)

    val playerHolder = PlayerHolder(session) { request ->
        hdrVideo = false
        buildExoPlayer(context, session, request, upscalingApplier)
    }

    val exoPlayer: ExoPlayer? get() = playerHolder.player

    /** Whether a player that takes the place of this one after the system destroyed the activity finds its episode still held. */
    internal var keepsEpisode = false

    /** What is playing now, at the current position, with the selected subtitle carried over. Main thread only. */
    suspend fun castRequest(): CastRequest {
        val selected = textTracks.firstOrNull { it.selected }?.group?.getTrackFormat(0)?.let { format ->
            // Sidecar tracks are labelled with their KmpSubtitle.lang; anything else is embedded in the video.
            subtitles.indexOfFirst { it.lang == format.label }.takeIf { it >= 0 }
                ?: closestSubtitleIndex(
                    format.language,
                    format.label,
                    subtitles,
                    format.language?.let { Locale.forLanguageTag(it).getDisplayLanguage(Locale.ENGLISH) }?.ifBlank { null },
                )
                ?: defaultSubtitle
        }
        val request = CastRequest(
            showTitle = showTitle.orEmpty(),
            episodeName = showName,
            posterUrl = posterUrl,
            url = localFile?.path ?: showPath,
            mimeType = mimeType,
            headers = if (downloadOrStream) emptyMap() else requestHeaders,
            sourceHeaders = if (downloadOrStream) emptyMap() else sourceOnlyHeaders,
            subtitles = subtitles,
            selectedSubtitle = selected,
            startPositionMs = exoPlayer?.currentPosition ?: 0L,
            localFile = localFile,
            subtitleOrigin = if (downloadOrStream) "downloaded" else "source",
            itemUrl = videoScreen.itemUrl,
            episodeUrl = videoScreen.episodeUrl,
            source = videoScreen.source,
        )
        return if (downloadOrStream) request.about(session.sidecar()) else request
    }

    fun playPause(inFullSpace: Boolean = false) {
        quickSeekAction = if (exoPlayer?.playPause(inFullSpace) == true) QuickSeekAction.pause() else QuickSeekAction.play()
    }

    fun fastForward() {
        exoPlayer?.let { p -> p.seekTo(p.currentPosition + 30000) }
        quickSeekAction = QuickSeekAction.forward()
    }

    fun skipAhead() {
        exoPlayer?.let { p -> p.seekTo(p.currentPosition + 90_000) }
        quickSeekAction = QuickSeekAction.forward()
    }

    fun rewind() {
        exoPlayer?.let { p -> p.seekTo(p.currentPosition - 30000) }
        quickSeekAction = QuickSeekAction.rewind()
    }

    var speed by mutableFloatStateOf(1f)
        private set

    /** Steps the playback speed by 0.25x up to 2x, then wraps to 0.5x. */
    fun cycleSpeed() {
        speed = if (speed >= 2f) 0.5f else speed + 0.25f
        exoPlayer?.setPlaybackSpeed(speed)
    }

    var visibility by mutableStateOf(VideoPlayerVisibility.Gone)
    var quickSeekAction by mutableStateOf(QuickSeekAction.none())

    var videoInfo by mutableStateOf(VideoInfo(0L, 0L, 0L))

    var isPlaying by mutableStateOf(false)

    /** Whether it plays or will as soon as it can. Unlike [isPlaying], it is true while buffering and before there is a player. */
    var isPlayingOrBuffering by mutableStateOf(true)

    /** Why playback stopped, while Full Space shows that instead of closing the player. */
    var playbackError by mutableStateOf<String?>(null)

    var batteryColor by mutableStateOf(Color.White)
    var batteryIcon by mutableStateOf(BatteryInformation2.BatteryViewType.UNKNOWN)
    var batteryPercent by mutableFloatStateOf(0f)
    val batteryInformation by lazy { BatteryInformation2(context) }

    /** Picture size and pan; kept here so a recreated activity keeps them. */
    val pictureZoom = PinchZoomState(showUrl)

    init {
        viewModelScope.launch { pictureZoom.persist() }
        viewModelScope.launch(Dispatchers.IO) {
            batteryInformation.composeSetupFlow(
                Color.White
            ) {
                batteryColor = it.first
                batteryIcon = it.second
            }
        }
    }

    val currentTime by derivedStateOf { stringForTime(videoInfo.currentPosition) }
    val totalTime by derivedStateOf { stringForTime(videoInfo.duration) }

    private fun stringForTime(milliseconded: Long): String {
        var milliseconds = milliseconded
        if (milliseconds < 0 || milliseconds >= 24 * 60 * 60 * 1000) {
            return "00:00"
        }
        milliseconds /= 1000
        var minute = (milliseconds / 60).toInt()
        val hour = minute / 60
        val second = (milliseconds % 60).toInt()
        minute %= 60
        val stringBuilder = StringBuilder()
        val mFormatter = Formatter(stringBuilder, Locale.getDefault())
        return if (hour > 0) {
            mFormatter.format("%02d:%02d:%02d", hour, minute, second).toString()
        } else {
            mFormatter.format("%02d:%02d", minute, second).toString()
        }
    }

    override fun onCleared() {
        super.onCleared()
        // Normally closed when the player leaves composition; kept when the activity is recreated, so closed here otherwise.
        playerHolder.close()
        originalVolume.leave()
        if (!downloadOrStream && !keepsEpisode) storageHolder.clear(nowPlaying, storage)
    }
}

/** Whether [Player.play] would change nothing. */
@get:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal val Player.isPlayingOrBuffering: Boolean get() = !Util.shouldShowPlayButton(this)

/**
 * Pauses or plays on.
 *
 * @param inFullSpace Whether it can also pause while it waits for data, and try again from the same place after an error,
 * which only closes the player elsewhere.
 * @return Whether it paused.
 */
internal fun Player.playPause(inFullSpace: Boolean): Boolean {
    val pauses = if (inFullSpace) isPlayingOrBuffering else isPlaying
    if (pauses) {
        pause()
    } else {
        if (inFullSpace && playerError != null) prepare()
        play()
    }
    return pauses
}

/** [pollPosition]: whether the progress bar is showing; the position is only polled while it is. */
@Composable
fun ExoPlayerAttributes(exoPlayer: ExoPlayer, viewModel: VideoViewModel, pollPosition: Boolean) {
    LaunchedEffect(exoPlayer, pollPosition) {
        while (pollPosition) {
            viewModel.videoInfo = VideoInfo(exoPlayer.currentPosition, exoPlayer.duration, exoPlayer.bufferedPosition)
            delay(100)
        }
    }

    // Independent of pollPosition: the 90% mark has to be seen while the controls are hidden too.
    LaunchedEffect(exoPlayer) {
        while (true) {
            viewModel.onPlaybackProgress(exoPlayer.currentPosition, exoPlayer.duration)
            delay(500)
        }
    }

    DisposableEffect(exoPlayer) {
        viewModel.isPlaying = exoPlayer.isPlaying
        viewModel.isPlayingOrBuffering = exoPlayer.isPlayingOrBuffering
        val listener = object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) {
                viewModel.isPlayingOrBuffering = player.isPlayingOrBuffering
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                viewModel.isPlaying = isPlaying
            }
        }
        exoPlayer.addListener(listener)
        onDispose { exoPlayer.removeListener(listener) }
    }

    /*val playing by flow {
        while (true) {
            emit(exoPlayer.isPlaying)
            delay(100)
        }
    }
        .filter { viewModel.visibility == VideoPlayerVisibility.Visible }
        .collectAsState(initial = VideoInfo(0L, 0L))*/

    val context = LocalContext.current

    DisposableEffect(context) {
        val batteryInfo = context.battery {
            viewModel.batteryPercent = it.percent
            viewModel.batteryInformation.batteryLevel.tryEmit(it.percent)
            viewModel.batteryInformation.batteryInfo.tryEmit(it)
        }
        onDispose { context.unregisterReceiver(batteryInfo) }
    }
}

enum class VideoPlayerVisibility {
    Visible, Gone;

    operator fun not() = when (this) {
        Visible -> Gone
        Gone -> Visible
    }
}

data class TextTrackOption(val group: Tracks.Group, val label: String, val selected: Boolean)

/** Resume positions of streams, keyed by episode URL. Downloads keep theirs in the "videos" prefs, keyed by path. */
fun Context.streamPositions(): SharedPreferences = getSharedPreferences("stream_positions", Context.MODE_PRIVATE)

data class VideoInfo(val currentPosition: Long, val duration: Long, val buffered: Long)

class SSLTrustManager : X509TrustManager {
    override fun checkClientTrusted(p0: Array<out X509Certificate>?, p1: String?) {
    }

    override fun checkServerTrusted(p0: Array<out X509Certificate>?, p1: String?) {
    }

    override fun getAcceptedIssuers(): Array<X509Certificate> {
        return arrayOf()
    }
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
fun Context.getMediaSource(
    url: Uri,
    preview: Boolean,
    bandwidthMeter: BandwidthMeter,
    headers: Map<String, String>,
    subtitles: List<KmpSubtitle> = emptyList(),
    mimeType: String? = null,
    defaultSubtitle: Int? = null,
): MediaSource {
    val subtitleHeaders = subtitles.filter { it.headers.isNotEmpty() }.associate { it.url to it.headers }
    val httpFactory = getHttpDataSourceFactory(preview, bandwidthMeter, headers)
    // Subtitle-specific headers (e.g. CloudStream SubtitleFile.headers) layered over the shared ones.
    // DefaultDataSource routes file:// and content:// (local sidecars) as well as http(s).
    val dataSourceFactory = if (subtitleHeaders.isEmpty()) {
        DefaultDataSource.Factory(this, httpFactory)
    } else {
        ResolvingDataSource.Factory(DefaultDataSource.Factory(this, httpFactory)) { spec ->
            subtitleHeaders[spec.uri.toString()]?.let(spec::withAdditionalHeaders) ?: spec
        }
    }
    val mediaItem = MediaItem.Builder()
        .setUri(url)
        .setMimeType(
            when (mimeType?.lowercase()) {
                "application/x-mpegurl" -> MimeTypes.APPLICATION_M3U8
                "application/dash+xml" -> MimeTypes.APPLICATION_MPD
                "video/mp4" -> MimeTypes.VIDEO_MP4
                else -> null
            }
        )
        .setSubtitleConfigurations(
            subtitles.mapIndexed { index, it ->
                MediaItem.SubtitleConfiguration.Builder(it.url.toUri())
                    .setMimeType(subtitleFormatFromUrl(it.url)?.mime ?: UNKNOWN_SUBTITLE_MIME)
                    .setLanguage(it.lang)
                    .setLabel(it.lang)
                    // Unflagged sidecar tracks whose language doesn't match a preference are never auto-selected.
                    .setSelectionFlags(if (index == defaultSubtitle) C.SELECTION_FLAG_DEFAULT else 0)
                    .build()
            }
        )
        .build()
    // Only DefaultMediaSourceFactory merges sidecar subtitle configurations.
    return DefaultMediaSourceFactory(dataSourceFactory)
        .setSubtitleParserFactory(SidecarSubtitleParserFactory())
        .createMediaSource(mediaItem)
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
private fun Context.getDataSourceFactory(
    preview: Boolean,
    bandwidthMeter: BandwidthMeter,
    headers: Map<String, String>,
): DataSource.Factory =
    DefaultDataSource.Factory(
        this,
        getHttpDataSourceFactory(preview, bandwidthMeter, headers)
    )

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
private fun Context.getHttpDataSourceFactory(
    preview: Boolean,
    bandwidthMeter: BandwidthMeter,
    headers: Map<String, String>,
): DataSource.Factory = DefaultHttpDataSource.Factory().apply {
    if (headers.keys.none { it.equals("user-agent", ignoreCase = true) }) {
        setUserAgent(Util.getUserAgent(this@getHttpDataSourceFactory, "AnimeWorld"))
    }
    //setTransferListener(if (preview) null else bandwidthMeter)
    setDefaultRequestProperties(headers)
}
