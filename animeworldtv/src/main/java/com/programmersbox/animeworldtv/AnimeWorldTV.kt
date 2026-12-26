package com.programmersbox.animeworldtv

import com.programmersbox.animeworldtv.shell.tvNavGraph
import com.programmersbox.uiviews.OtakuApp
import org.koin.core.module.Module
import org.koin.dsl.module

class AnimeWorldTV : OtakuApp() {
    override val buildModules: Module = module { includes(tvAppModule) }

    override val navigationGraph: Module get() = tvNavGraph()

    // The phone app's rows, so both show the same synced data
    override val syncAppId: String get() = "animeworld"

    override fun createFirebaseIds(): FirebaseIds = FirebaseIds(
        documentId = "favoriteShows",
        chaptersId = "episodesWatched",
        collectionId = "animeworld",
        itemId = "showUrl",
        readOrWatchedId = "numEpisodes"
    )
}
