package com.programmersbox.anime.shared

import com.programmersbox.kmpmodels.KmpApiService
import com.programmersbox.kmpmodels.KmpChapterModel
import com.programmersbox.kmpmodels.KmpInfoModel
import com.programmersbox.kmpmodels.KmpStorage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame

class StorageHolderTest {

    private object Source : KmpApiService {
        override val baseUrl = "https://site"
        override val serviceName = "SITE"
    }

    private val episodes = (1..2).map { KmpChapterModel("Episode $it", "https://site/show/$it", "", "https://site/show", Source) }
    private val show = KmpInfoModel("Show", "", "https://site/show", "https://site/cover.jpg", episodes, emptyList(), emptyList(), Source)
    private val holder = StorageHolder()

    /** What a player that opens now would remember as its own. */
    private fun held() = holder.nowPlaying to holder.storageModel

    private fun assertEmpty() {
        assertNull(holder.storageModel)
        assertNull(holder.showTitle)
        assertNull(holder.posterUrl)
        assertNull(holder.showUrl)
        assertNull(holder.sourceName)
        assertNull(holder.nowPlaying)
        assertNull(holder.start)
    }

    @Test
    fun clearing_forgets_everything_about_the_episode() {
        holder.hold(KmpStorage(link = "a"), episodes[0], show)
        holder.start = PlaybackStart(positionMs = 5)
        val (episode, storage) = held()

        holder.clear(episode, storage)

        assertEmpty()
    }

    @Test
    fun clearing_keeps_the_next_episode() {
        holder.hold(KmpStorage(link = "a"), episodes[0], show)
        val (episode, storage) = held()
        val next = KmpStorage(link = "b")
        holder.hold(next, episodes[1], show)

        holder.clear(episode, storage)

        assertSame(next, holder.storageModel)
        assertEquals("Show", holder.showTitle)
        assertEquals("https://site/cover.jpg", holder.posterUrl)
        assertEquals("https://site/show", holder.showUrl)
        assertEquals("SITE", holder.sourceName)
        assertEquals(NowPlaying(show, episodes[1]), holder.nowPlaying)
    }

    @Test
    fun clearing_keeps_the_same_episode_opened_again() {
        // A source may answer with the same storage twice
        val storage = KmpStorage(link = "a")
        holder.hold(storage, episodes[0], show)
        val (episode, _) = held()
        holder.hold(storage, episodes[0], show)

        holder.clear(episode, storage)

        assertSame(storage, holder.storageModel)
        assertEquals("Show", holder.showTitle)
    }

    @Test
    fun a_download_clears_nothing_of_a_stream_opened_after_it() {
        // The Videos screen holds nothing for a download
        val (episode, storage) = held()
        val stream = KmpStorage(link = "a")
        holder.hold(stream, episodes[0], show)

        holder.clear(episode, storage)

        assertSame(stream, holder.storageModel)
        assertEquals("SITE", holder.sourceName)
    }
}
