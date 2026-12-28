package com.programmersbox.anime.shared.downloads

import com.programmersbox.anime.shared.videoplayer.playerHeaders
import com.programmersbox.kmpmodels.KmpChapterModel
import com.programmersbox.kmpmodels.KmpInfoModel
import com.programmersbox.kmpmodels.KmpStorage
import com.programmersbox.kmpuiviews.downloads.DownloadSidecar

/** Saves [storage], the resolved stream of [episode], in [folder]. */
fun episodeDownloadRequest(
    storage: KmpStorage,
    episode: KmpChapterModel,
    show: KmpInfoModel,
    folder: String,
): EpisodeDownloadRequest = EpisodeDownloadRequest(
    url = storage.link.orEmpty(),
    headers = playerHeaders(storage.headers, storage.headers["referer"] ?: storage.source),
    mimeType = storage.mimeType,
    qualityHint = storage.quality,
    subtitles = storage.subtitles,
    title = "${show.title} - ${episode.name}",
    folder = folder,
    sidecar = DownloadSidecar(
        chapterUrl = episode.url,
        chapterName = episode.name,
        itemUrl = show.url,
        source = episode.source.serviceName,
    ),
)
