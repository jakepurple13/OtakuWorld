package com.programmersbox.anime.shared.cast

import com.programmersbox.anime.shared.VideoScreen
import com.programmersbox.anime.shared.downloads.OfflineSubtitles
import com.programmersbox.anime.shared.videoplayer.playerHeaders
import com.programmersbox.anime.shared.videoplayer.streamMime
import com.programmersbox.kmpmodels.KmpStorage
import com.programmersbox.kmpuiviews.downloads.DownloadSidecar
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
