package com.programmersbox.anime.shared

import com.programmersbox.kmpmodels.KmpChapterModel
import com.programmersbox.kmpmodels.KmpInfoModel
import com.programmersbox.kmpmodels.KmpStorage

/** The player entry that streams [storage], the resolved stream of [model]. */
fun episodeVideoScreen(
    storage: KmpStorage,
    model: KmpChapterModel,
    infoModel: KmpInfoModel,
    seedColor: Int?,
): VideoScreen = VideoScreen(
    showPath = storage.link.orEmpty(),
    showName = model.name,
    downloadOrStream = false,
    referer = storage.headers["referer"] ?: storage.source.orEmpty(),
    seedColor = seedColor,
    episodeUrl = model.url,
    itemUrl = infoModel.url,
    episodeName = model.name,
    source = runCatching { model.source.serviceName }.getOrNull(),
)

/** Keeps what the player needs but [VideoScreen] can't carry. Call before navigating to it. */
fun StorageHolder.hold(storage: KmpStorage, model: KmpChapterModel, infoModel: KmpInfoModel) {
    storageModel = storage
    sourceName = runCatching { model.source.serviceName }.getOrNull()
    showTitle = infoModel.title
    posterUrl = infoModel.imageUrl
    showUrl = infoModel.url
    nowPlaying = NowPlaying(infoModel, model)
    start = null
}

/**
 * Forgets what [hold] kept, so the next player doesn't take it for its own. [episode] and [storage] are what was held
 * when the player that closes was opened. Not for a download, which holds nothing. Does nothing if another episode is
 * held by now.
 */
fun StorageHolder.clear(episode: NowPlaying?, storage: KmpStorage?) {
    // Both, because a source may answer with the same storage twice
    if (storageModel !== storage || nowPlaying !== episode) return
    storageModel = null
    sourceName = null
    showTitle = null
    posterUrl = null
    showUrl = null
    nowPlaying = null
    start = null
}
