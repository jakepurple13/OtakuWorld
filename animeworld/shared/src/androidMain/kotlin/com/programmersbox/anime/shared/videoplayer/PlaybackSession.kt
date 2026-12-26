package com.programmersbox.anime.shared.videoplayer

import android.content.Context
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.net.toUri
import androidx.media3.common.C
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.upstream.DefaultBandwidthMeter
import com.programmersbox.anime.shared.VideoScreen
import com.programmersbox.anime.shared.downloads.OfflineSubtitles
import com.programmersbox.anime.shared.subtitles.SubtitleSettingsRepository
import com.programmersbox.anime.shared.subtitles.SubtitleStyle
import com.programmersbox.kmpmodels.KmpStorage
import com.programmersbox.kmpmodels.KmpSubtitle
import com.programmersbox.kmpuiviews.downloads.DownloadReadMarker
import com.programmersbox.kmpuiviews.downloads.DownloadSidecar
import com.programmersbox.kmpuiviews.downloads.WatchProgressTracker
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.io.File
import java.security.SecureRandom
import java.util.Locale
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSession

/**
 * What the phone and TV players share about playing one episode: the stream, its subtitles, the resume position and
 * the watched mark. [storage] is only read here, at the start. The owner builds and releases [player], and passes an
 * application [context] when it outlives the Activity.
 */
class PlaybackSession(
    videoScreen: VideoScreen,
    private val context: Context,
    storage: KmpStorage?,
    val subtitleSettings: SubtitleSettingsRepository,
    private val downloadReadMarker: DownloadReadMarker,
    scope: CoroutineScope,
) {

    val showPath: String = storage?.link ?: videoScreen.showPath
    val downloadOrStream: Boolean = videoScreen.downloadOrStream
    val requestHeaders: Map<String, String> = playerHeaders(storage?.headers.orEmpty(), videoScreen.referer)
    val localFile: File? = if (downloadOrStream) OfflineSubtitles.resolveVideoFile(context, showPath) else null
    val subtitles: List<KmpSubtitle> = if (downloadOrStream) {
        localFile?.let(OfflineSubtitles::find).orEmpty()
    } else {
        storage?.subtitles.orEmpty()
    }
    val mimeType: String? = storage?.let(::streamMime)

    // Sidecar is read off the main thread; until it resolves the tracker's mark is a no-op.
    @Volatile
    private var watchTarget: DownloadSidecar? = null

    init {
        scope.launch(Dispatchers.IO) { watchTarget = videoScreen.watchTarget(localFile) }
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
    val resumeKey: String = if (downloadOrStream) showPath else videoScreen.episodeUrl ?: showPath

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
        private set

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
        val player = player ?: return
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

    /** The current player; null before it is built and once it is released. */
    var player: ExoPlayer? by mutableStateOf(null)

    init {
        scope.launch {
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
    }

    /** The saved position for this video: "videos" holds downloads (by path), [streamPositions] holds streams. */
    fun loadPosition(): Long {
        val videos = context.getSharedPreferences("videos", Context.MODE_PRIVATE)
        if (downloadOrStream) return videos.getLong(resumeKey, 0)
        // Older versions saved stream positions in "videos" under the resolved link.
        return context.streamPositions().getLong(resumeKey, -1L).takeIf { it >= 0 } ?: videos.getLong(showPath, 0)
    }

    fun savePosition(positionMs: Long) {
        val videos = context.getSharedPreferences("videos", Context.MODE_PRIVATE)
        if (downloadOrStream) {
            videos.edit().putLong(resumeKey, positionMs).apply()
        } else {
            context.streamPositions().edit().putLong(resumeKey, positionMs).apply()
            // Drop the stream positions older versions left in "videos" under resolved, usually expired, links.
            val stale = videos.all.keys.filter { it.startsWith("http://") || it.startsWith("https://") }
            if (stale.isNotEmpty()) videos.edit().apply { stale.forEach(::remove) }.apply()
        }
    }

    /** The source to play. Call it once [initialSubtitleStyle] is set: the style picks the default track. */
    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    fun mediaSource(ignoreSsl: Boolean): MediaSource =
        if (downloadOrStream) {
            //download
            context.getMediaSource(
                showPath.toUri(),
                false,
                DefaultBandwidthMeter.Builder(context).build(),
                emptyMap(),
                subtitles,
                null,
                defaultSubtitle,
            )
        } else {
            //stream
            if (ignoreSsl) {
                val sslContext: SSLContext = SSLContext.getInstance("TLS")
                sslContext.init(null, arrayOf(SSLTrustManager()), SecureRandom())
                sslContext.createSSLEngine()
                HttpsURLConnection.setDefaultHostnameVerifier { _: String, _: SSLSession -> true }
                HttpsURLConnection.setDefaultSSLSocketFactory(sslContext.socketFactory)
            }

            context.getMediaSource(
                showPath.toUri(),
                false,
                DefaultBandwidthMeter.Builder(context).build(),
                requestHeaders,
                subtitles,
                mimeType,
                defaultSubtitle
            )
        }
}

private const val TAG = "AnimeWorldPlayer"
