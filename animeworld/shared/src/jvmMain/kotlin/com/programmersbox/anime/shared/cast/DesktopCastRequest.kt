package com.programmersbox.anime.shared.cast

import com.programmersbox.anime.shared.StorageHolder
import com.programmersbox.anime.shared.VideoScreen
import com.programmersbox.anime.shared.downloads.OfflineSubtitles
import com.programmersbox.anime.shared.subtitlegen.SubtitleFallbackDirs
import com.programmersbox.anime.shared.videoplayer.playerHeaders
import com.programmersbox.anime.shared.videoplayer.streamMime
import com.programmersbox.kmpmodels.KmpStorage
import com.programmersbox.kmpmodels.KmpSubtitle
import com.programmersbox.kmpuiviews.downloads.DownloadSidecar
import com.programmersbox.kmpuiviews.downloads.DownloadSidecars
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** The stream that [screen] plays here. [subtitle] is the index of the one to show, of those in [storage]. */
fun streamCastRequest(
    storage: KmpStorage,
    screen: VideoScreen,
    showTitle: String,
    posterUrl: String?,
    positionMs: Long,
    subtitle: Int?,
): CastRequest = CastRequest(
    showTitle = showTitle,
    episodeName = screen.showName,
    posterUrl = posterUrl,
    url = storage.link ?: screen.showPath,
    mimeType = streamMime(storage),
    headers = playerHeaders(storage.headers, screen.referer),
    sourceHeaders = castSourceHeaders(storage.headers, screen.referer),
    subtitles = storage.subtitles,
    selectedSubtitle = subtitle,
    startPositionMs = positionMs,
    itemUrl = screen.itemUrl,
    episodeUrl = screen.episodeUrl,
    source = screen.source,
)

/**
 * A video on this computer, with the subtitles next to it and those in [moreSubtitles], but none selected. It reads files: not
 * for the main thread.
 */
fun downloadCastRequest(file: File, sidecar: DownloadSidecar?, positionMs: Long, moreSubtitles: File? = null): CastRequest =
    CastRequest(
        showTitle = "",
        episodeName = file.nameWithoutExtension,
        posterUrl = null,
        url = file.path,
        mimeType = null,
        headers = emptyMap(),
        sourceHeaders = emptyMap(),
        subtitles = OfflineSubtitles.find(file, moreSubtitles),
        selectedSubtitle = null,
        startPositionMs = positionMs,
        localFile = file,
        subtitleOrigin = "downloaded",
    ).about(sidecar)

/**
 * Makes the request for what the player of [screen] plays, from a position and with the subtitle that is shown. Of [holder] it
 * keeps what is there now, because another tab can take that over.
 */
internal fun playerCastRequest(
    screen: VideoScreen,
    holder: StorageHolder,
    generatedSubtitles: SubtitleFallbackDirs,
): suspend (positionMs: Long, subtitle: KmpSubtitle?) -> CastRequest {
    val storage = holder.storageModel ?: KmpStorage()
    val showTitle = holder.showTitle.orEmpty()
    val posterUrl = holder.posterUrl
    return { positionMs, subtitle ->
        val request = if (screen.downloadOrStream) withContext(Dispatchers.IO) {
            val video = File(screen.showPath)
            downloadCastRequest(video, DownloadSidecars.read(video), positionMs, generatedSubtitles.forVideo(video))
        } else streamCastRequest(storage, screen, showTitle, posterUrl, positionMs, null)
        request.copy(selectedSubtitle = request.subtitles.indexOf(subtitle).takeIf { it >= 0 })
    }
}
