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

    /** Set when the player's own settings don't decide how [storageModel] plays. */
    var start: PlaybackStart? = null
}

/** How an episode plays that another device sent. */
class PlaybackStart(
    /** Null for the saved position. The player keeps here where it was left. */
    var positionMs: Long?,
    /** The index of the subtitle to show, or [NO_SUBTITLE]. Null for the default one. */
    val subtitle: Int? = null,
    /** `CastTrack.origin` of the subtitles that came with the episode. */
    val subtitleOrigin: String = "source",
    /** Nothing about this episode is kept, nor told to anyone. */
    val incognito: Boolean = false,
    /** Gets the reason when it can't be played. */
    val onError: (String?) -> Unit = {},
    /** What the other device calls its request. */
    val requestId: String? = null,
    /** Another episode than the one that was sent, which the player went on to. */
    val isNext: Boolean = false,
) {
    companion object {
        const val NO_SUBTITLE = -1
    }
}

data class NowPlaying(val show: KmpInfoModel, val episode: KmpChapterModel)
