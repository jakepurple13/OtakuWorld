package com.programmersbox.anime.shared

import androidx.navigation3.runtime.NavKey
import com.programmersbox.kmpmodels.KmpChapterModel
import com.programmersbox.kmpmodels.KmpInfoModel
import com.programmersbox.kmpmodels.KmpStorage
import com.programmersbox.kmpuiviews.presentation.navactions.Navigation3Actions
import com.programmersbox.kmpuiviews.presentation.navactions.NavigationActions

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

/** Only the type counts for [NavigationActions.isOnTop]. */
private val AnyPlayer = VideoScreen("", "", false, "")

/** Opens [page], in place of the player if that is on top, so that Back still leads to where the first episode was picked. */
fun NavigationActions.openInsteadOfPlayer(page: NavKey) {
    if (isOnTop(AnyPlayer)) popBackStack()
    navigate(page)
}

/** Whether [player] itself is on top, and not another episode's. */
fun NavigationActions.isShowing(player: VideoScreen): Boolean = (this as? Navigation3Actions)?.backStack?.lastOrNull() == player

/** Opens [page] in place of [player]. Does nothing if something else is on top by now. */
fun NavigationActions.openInsteadOf(player: VideoScreen, page: NavKey) {
    if (!isShowing(player)) return
    popBackStack()
    navigate(page)
}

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
