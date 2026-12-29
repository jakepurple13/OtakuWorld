package com.programmersbox.anime.shared

import com.programmersbox.kmpmodels.KmpApiService
import com.programmersbox.kmpmodels.KmpChapterModel
import com.programmersbox.kmpmodels.KmpInfoModel
import com.programmersbox.kmpmodels.KmpStorage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame

class EpisodeVideoScreenTest {

    private object Source : KmpApiService {
        override val baseUrl = "https://site"
        override val serviceName = "SITE"
    }

    private val episode = KmpChapterModel("Episode 3", "https://site/show/3", "", "https://site/show", Source)
    private val show = KmpInfoModel("Show", "", "https://site/show", "https://site/cover.jpg", listOf(episode), emptyList(), emptyList(), Source)
    private val storage = KmpStorage(source = "https://server", link = "https://cdn/x.m3u8")

    @Test
    fun episodeVideoScreen_carries_the_resume_and_watched_keys() {
        storage.headers["referer"] = "https://site"

        assertEquals(
            VideoScreen(
                showPath = "https://cdn/x.m3u8",
                showName = "Episode 3",
                downloadOrStream = false,
                referer = "https://site",
                seedColor = 7,
                episodeUrl = "https://site/show/3",
                itemUrl = "https://site/show",
                episodeName = "Episode 3",
                source = "SITE",
            ),
            episodeVideoScreen(storage, episode, show, seedColor = 7),
        )
    }

    @Test
    fun episodeVideoScreen_without_a_referer_header_uses_the_storage_source() {
        assertEquals("https://server", episodeVideoScreen(storage, episode, show, seedColor = null).referer)
    }

    @Test
    fun hold_keeps_what_the_player_reads() {
        val holder = StorageHolder()

        holder.hold(storage, episode, show)

        assertSame(storage, holder.storageModel)
        assertEquals("SITE", holder.sourceName)
        assertEquals("Show", holder.showTitle)
        assertEquals("https://site/cover.jpg", holder.posterUrl)
        assertEquals("https://site/show", holder.showUrl)
        assertEquals(NowPlaying(show, episode), holder.nowPlaying)
    }
}
