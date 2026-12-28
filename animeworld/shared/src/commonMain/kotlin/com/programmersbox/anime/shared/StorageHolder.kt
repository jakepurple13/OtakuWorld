package com.programmersbox.anime.shared

import com.programmersbox.kmpmodels.KmpChapterModel
import com.programmersbox.kmpmodels.KmpInfoModel
import com.programmersbox.kmpmodels.KmpStorage

class StorageHolder {
    var storageModel: KmpStorage? = null

    /** Show title and poster of [storageModel]'s episode, for casting from the player. */
    var showTitle: String? = null
    var posterUrl: String? = null

    /** URL of the show [storageModel]'s episode belongs to; keys the player's remembered picture size. */
    var showUrl: String? = null

    /** The episode's source service name, for analytics (named through TelemetrySourceNamer when sent). */
    var sourceName: String? = null

    /** The show and episode [storageModel] came from, for a player that offers other episodes. */
    var nowPlaying: NowPlaying? = null
}

data class NowPlaying(val show: KmpInfoModel, val episode: KmpChapterModel)
