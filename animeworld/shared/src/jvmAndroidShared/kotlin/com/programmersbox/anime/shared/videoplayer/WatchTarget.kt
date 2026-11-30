package com.programmersbox.anime.shared.videoplayer

import com.programmersbox.anime.shared.VideoScreen
import com.programmersbox.kmpuiviews.downloads.DownloadSidecar
import com.programmersbox.kmpuiviews.downloads.DownloadSidecars
import java.io.File

/**
 * What to mark watched once this player passes 90%: a download's sidecar (null without one), or, for a stream,
 * the episode the screen was opened with (null when any piece is missing).
 */
fun VideoScreen.watchTarget(localVideo: File?): DownloadSidecar? {
    if (downloadOrStream) {
        return localVideo?.let { DownloadSidecars.read(DownloadSidecars.videoFile(it)) }
    }
    return DownloadSidecar(
        chapterUrl = episodeUrl ?: return null,
        chapterName = episodeName ?: return null,
        itemUrl = itemUrl ?: return null,
        source = source ?: return null,
    )
}
