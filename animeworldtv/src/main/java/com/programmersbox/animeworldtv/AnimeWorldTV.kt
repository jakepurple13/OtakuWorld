package com.programmersbox.animeworldtv

import com.programmersbox.animeworldtv.ai.TvAi
import com.programmersbox.animeworldtv.shell.tvNavGraph
import com.programmersbox.uiviews.OtakuApp
import org.koin.android.ext.android.get
import org.koin.core.module.Module
import org.koin.dsl.module

class AnimeWorldTV : OtakuApp() {
    override val buildModules: Module = module { includes(tvAppModule) }

    // The last of the modules, so what is in here wins
    override val navigationGraph: Module get() = module { includes(tvNavGraph(), tvSyncModule, tvHistoryModule, tvAiModule, tvUpdateModule) }

    override val startsAi: Boolean get() = get<TvAi>().fits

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
