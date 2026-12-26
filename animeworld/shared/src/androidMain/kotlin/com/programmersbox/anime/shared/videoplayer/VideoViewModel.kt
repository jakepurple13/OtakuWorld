package com.programmersbox.anime.shared.videoplayer

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.util.Log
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
import androidx.media3.common.TrackSelectionOverride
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
import com.programmersbox.anime.shared.StorageHolder
import com.programmersbox.anime.shared.VideoScreen
import com.programmersbox.anime.shared.cast.CastRequest
import com.programmersbox.anime.shared.cast.castSourceHeaders
import com.programmersbox.anime.shared.cast.closestSubtitleIndex
import com.programmersbox.anime.shared.downloads.OfflineSubtitles
import com.programmersbox.anime.shared.subtitles.SubtitleSettingsRepository
import com.programmersbox.anime.shared.subtitles.SubtitleStyle
import com.programmersbox.helpfulutils.battery
import com.programmersbox.kmpmodels.KmpSubtitle
import com.programmersbox.kmpuiviews.downloads.DownloadReadMarker
import com.programmersbox.kmpuiviews.downloads.DownloadSidecar
import com.programmersbox.kmpuiviews.downloads.WatchProgressTracker
import com.programmersbox.uiviews.utils.BatteryInformation2
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.security.cert.X509Certificate
import java.util.Formatter
import java.util.Locale
import javax.net.ssl.X509TrustManager

class VideoViewModel(
    videoScreen: VideoScreen,
    context: Context,
    private val storageHolder: StorageHolder,
    val subtitleSettings: SubtitleSettingsRepository,
    private val downloadReadMarker: DownloadReadMarker,
) : ViewModel() {

    val showPath = storageHolder.storageModel?.link ?: videoScreen.showPath
    val showName = videoScreen.showName
    val downloadOrStream = videoScreen.downloadOrStream
    val requestHeaders = playerHeaders(storageHolder.storageModel?.headers.orEmpty(), videoScreen.referer)
    private val sourceOnlyHeaders = castSourceHeaders(storageHolder.storageModel?.headers.orEmpty(), videoScreen.referer)
    private val localFile = if (downloadOrStream) OfflineSubtitles.resolveVideoFile(context, showPath) else null
    val subtitles = if (downloadOrStream) {
        localFile?.let(OfflineSubtitles::find).orEmpty()
    } else {
        storageHolder.storageModel?.subtitles.orEmpty()
    }
    val mimeType = storageHolder.storageModel?.let(::streamMime)

    // Sidecar is read off the main thread; until it resolves the tracker's mark is a no-op.
    @Volatile
    private var watchTarget: DownloadSidecar? = null

    init {
        viewModelScope.launch(Dispatchers.IO) { watchTarget = videoScreen.watchTarget(localFile) }
    }

    // Marks the episode watched once, at 90%. Fed from the main thread only.
    private val watchTracker = WatchProgressTracker {
        val target = watchTarget ?: return@WatchProgressTracker
        // Own scope: leaving the player clears the ViewModel and must not cancel the write.
        CoroutineScope(Dispatchers.IO).launch {
            runCatching { downloadReadMarker.onFinishedReading(target) }
                .onFailure { if (it is CancellationException) throw it }
        }
    }

    fun onPlaybackProgress(positionMs: Long, durationMs: Long) {
        watchTracker.onProgress(positionMs, durationMs)
    }

    /** Where the resume position is kept: the episode URL for streams, since the resolved link is often signed and expires. */
    val resumeKey = if (downloadOrStream) showPath else videoScreen.episodeUrl ?: showPath

    /**
     * Style as of player start, null until DataStore loads it (the player waits for it); later changes arrive
     * through [subtitleSettings].
     */
    var initialSubtitleStyle by mutableStateOf<SubtitleStyle?>(null)
        private set

    /** Set together with [initialSubtitleStyle]. */
    var defaultSubtitle: Int? = null
        private set

    /** Text tracks the player currently exposes; drives the CC sheet. */
    var textTracks by mutableStateOf<List<TextTrackOption>>(emptyList())
    var subtitleSheetOpen by mutableStateOf(false)

    fun updateTextTracks(tracks: Tracks) {
        textTracks = tracks.groups
            .filter { it.type == C.TRACK_TYPE_TEXT }
            .map { group ->
                val format = group.getTrackFormat(0)
                TextTrackOption(group, embeddedTrackLabel(format.label, format.language), group.isSelected)
            }
        Log.d(TAG, "textTracks=${textTracks.map { "${it.group.getTrackFormat(0).language}|${it.label}|selected=${it.selected}" }}")
    }

    fun selectTextTrack(option: TextTrackOption?) {
        val player = exoPlayer ?: return
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .apply {
                if (option == null) {
                    setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                } else {
                    setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                    setOverrideForType(TrackSelectionOverride(option.group.mediaTrackGroup, 0))
                }
            }
            .build()
    }

    var exoPlayer: ExoPlayer? by mutableStateOf(null)

    /** Whether [exoPlayer] was built with the upscaling effects pipeline; kept with it across a rotation. */
    var exoPlayerHasUpscalingPipeline = false

    /** What is playing now, at the current position, with the selected subtitle carried over. Main thread only. */
    fun castRequest(): CastRequest {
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
        return CastRequest(
            showTitle = storageHolder.showTitle.orEmpty(),
            episodeName = showName,
            posterUrl = storageHolder.posterUrl,
            url = localFile?.path ?: showPath,
            mimeType = mimeType,
            headers = if (downloadOrStream) emptyMap() else requestHeaders,
            sourceHeaders = if (downloadOrStream) emptyMap() else sourceOnlyHeaders,
            subtitles = subtitles,
            selectedSubtitle = selected,
            startPositionMs = exoPlayer?.currentPosition ?: 0L,
            localFile = localFile,
            subtitleOrigin = if (downloadOrStream) "downloaded" else "source",
        )
    }

    fun playPause() {
        quickSeekAction = if (exoPlayer?.isPlaying == true) {
            exoPlayer?.pause()
            QuickSeekAction.pause()
        } else {
            exoPlayer?.play()
            QuickSeekAction.play()
        }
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

    var batteryColor by mutableStateOf(Color.White)
    var batteryIcon by mutableStateOf(BatteryInformation2.BatteryViewType.UNKNOWN)
    var batteryPercent by mutableFloatStateOf(0f)
    val batteryInformation by lazy { BatteryInformation2(context) }

    /** Picture size and pan; kept here so a rotation keeps them. */
    val pictureZoom = PinchZoomState(storageHolder.showUrl)

    init {
        viewModelScope.launch { pictureZoom.persist() }
        viewModelScope.launch {
            val style = subtitleSettings.style.first()
            defaultSubtitle = defaultSubtitleIndex(
                subtitles,
                Locale.getDefault().language,
                Locale.getDefault().getDisplayLanguage(Locale.ENGLISH),
                style.preferredLanguages,
                style.skipSignsAndSongs,
            )
            initialSubtitleStyle = style
            Log.d(TAG, "subtitles=${subtitles.map { it.lang + "|" + it.url }} default=$defaultSubtitle")
        }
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
        // Normally released when the player leaves composition; kept across a rotation, so released here otherwise.
        exoPlayer?.release()
        exoPlayer = null
        storageHolder.storageModel = null
        storageHolder.showTitle = null
        storageHolder.posterUrl = null
        storageHolder.showUrl = null
        storageHolder.nowPlaying = null
    }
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
        val listener = object : Player.Listener {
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

private const val TAG = "AnimeWorldPlayer"

/** Resume positions of streams, keyed by episode URL. Downloads keep theirs in the "videos" prefs, keyed by path. */
fun Context.streamPositions(): SharedPreferences = getSharedPreferences("stream_positions", Context.MODE_PRIVATE)

/** The saved position for [viewModel]'s video: "videos" holds downloads (by path), [streamPositions] holds streams. */
internal fun Context.loadPosition(viewModel: VideoViewModel): Long {
    val videos = getSharedPreferences("videos", Context.MODE_PRIVATE)
    if (viewModel.downloadOrStream) return videos.getLong(viewModel.resumeKey, 0)
    // Older versions saved stream positions in "videos" under the resolved link.
    return streamPositions().getLong(viewModel.resumeKey, -1L).takeIf { it >= 0 } ?: videos.getLong(viewModel.showPath, 0)
}

internal fun Context.savePosition(viewModel: VideoViewModel, positionMs: Long) {
    val videos = getSharedPreferences("videos", Context.MODE_PRIVATE)
    if (viewModel.downloadOrStream) {
        videos.edit().putLong(viewModel.resumeKey, positionMs).apply()
    } else {
        streamPositions().edit().putLong(viewModel.resumeKey, positionMs).apply()
        // Drop the stream positions older versions left in "videos" under resolved, usually expired, links.
        val stale = videos.all.keys.filter { it.startsWith("http://") || it.startsWith("https://") }
        if (stale.isNotEmpty()) videos.edit().apply { stale.forEach(::remove) }.apply()
    }
}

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
                    .setMimeType(subtitleMime(it.url))
                    .setLanguage(it.lang)
                    .setLabel(it.lang)
                    // Unflagged sidecar tracks whose language doesn't match a preference are never auto-selected.
                    .setSelectionFlags(if (index == defaultSubtitle) C.SELECTION_FLAG_DEFAULT else 0)
                    .build()
            }
        )
        .build()
    // Only DefaultMediaSourceFactory merges sidecar subtitle configurations.
    return DefaultMediaSourceFactory(dataSourceFactory).createMediaSource(mediaItem)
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
