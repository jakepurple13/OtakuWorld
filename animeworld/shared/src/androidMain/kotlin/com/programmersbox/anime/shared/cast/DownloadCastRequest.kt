package com.programmersbox.anime.shared.cast

import android.content.Context
import com.programmersbox.anime.shared.downloads.OfflineSubtitles
import com.programmersbox.anime.shared.videos.SharedVideoContent
import com.programmersbox.kmpmodels.KmpSubtitle
import com.programmersbox.kmpuiviews.downloads.DownloadSidecars
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** What there is to play of a downloaded episode, from where it was left. */
suspend fun downloadCastRequest(
    context: Context,
    content: SharedVideoContent,
    defaultSubtitle: suspend (List<KmpSubtitle>) -> Int?,
): CastRequest {
    val (file, subtitles, sidecar) = withContext(Dispatchers.IO) {
        val file = OfflineSubtitles.resolveVideoFile(context, content.path) ?: File(content.path)
        Triple(file, OfflineSubtitles.find(file), DownloadSidecars.read(DownloadSidecars.videoFile(file)))
    }
    return CastRequest(
        showTitle = "",
        episodeName = content.videoName,
        posterUrl = null,
        url = file.path,
        mimeType = null,
        headers = emptyMap(),
        sourceHeaders = emptyMap(),
        subtitles = subtitles,
        selectedSubtitle = defaultSubtitle(subtitles),
        startPositionMs = context.getSharedPreferences("videos", Context.MODE_PRIVATE).getLong(content.path, 0L),
        localFile = file,
        subtitleOrigin = "downloaded",
    ).about(sidecar)
}
