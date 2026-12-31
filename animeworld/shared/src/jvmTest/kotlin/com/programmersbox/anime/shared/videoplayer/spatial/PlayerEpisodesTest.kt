package com.programmersbox.anime.shared.videoplayer.spatial

import com.programmersbox.anime.shared.NowPlaying
import com.programmersbox.anime.shared.episodeload.EpisodeAction
import com.programmersbox.anime.shared.episodeload.EpisodeLoadDecision
import com.programmersbox.anime.shared.episodeload.EpisodeLoadStep
import com.programmersbox.anime.shared.episodeload.EpisodeLoader
import com.programmersbox.anime.shared.episodeload.isAboutToPlay
import com.programmersbox.anime.shared.episodeload.showsInWindow
import com.programmersbox.kmpmodels.KmpApiService
import com.programmersbox.kmpmodels.KmpChapterModel
import com.programmersbox.kmpmodels.KmpInfoModel
import com.programmersbox.kmpmodels.KmpStorage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.util.concurrent.CountDownLatch
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PlayerEpisodesTest {
    /** Blocks its thread, so it doesn't notice that it is cancelled. */
    private class BlockingSource : KmpApiService {
        override val baseUrl = "https://site"
        val answer = CountDownLatch(1)
        override suspend fun chapterInfo(chapterModel: KmpChapterModel): List<KmpStorage> {
            answer.await()
            return listOf(KmpStorage(link = "https://cdn/1.mp4"))
        }
    }

    private val source = BlockingSource()
    private val scope = CoroutineScope(Dispatchers.Default)
    private val loader = EpisodeLoader(scope)
    private val episodes = List(3) { KmpChapterModel("Episode $it", "https://site/$it", "", "https://site/show", source) }
    private val show = KmpInfoModel("Show", "", "https://site/show", "", episodes, emptyList(), emptyList(), source)
    private val asked = mutableListOf<String>()
    private val opened = mutableListOf<String>()
    private val panel = PlayerEpisodes(NowPlaying(show, episodes[0]), loader, scope) { episode ->
        asked += episode.name
        loader.load(EpisodeAction.Play, episode, show, onResolved = { opened += episode.name })
    }

    @AfterTest
    fun tearDown() {
        source.answer.countDown()
        scope.cancel()
    }

    @Test
    fun a_pick_loads_and_the_others_wait() = runBlocking {
        panel.play(episodes[1])
        panel.play(episodes[2])
        until { loader.state != null }

        assertEquals("https://site/1", panel.loading?.episodeUrl)
        assertTrue(loader.showsInWindow)
        assertTrue(loader.isAboutToPlay)
        assertFalse(panel.isStopping)

        source.answer.countDown()
        until { opened.isNotEmpty() }
        assertEquals(EpisodeLoadStep.OpeningPlayer, loader.state?.step)
        // The next player has the window to itself from here
        assertFalse(loader.showsInWindow)
        assertTrue(loader.isAboutToPlay)
        assertEquals(listOf("Episode 1"), asked)
    }

    @Test
    fun a_cancelled_pick_gives_the_window_back_while_its_source_still_blocks() = runBlocking {
        panel.play(episodes[1])
        until { loader.state?.step == EpisodeLoadStep.FetchingSources }

        loader.decide(EpisodeLoadDecision.Cancel)

        assertFalse(loader.showsInWindow)
        assertFalse(loader.isAboutToPlay)
        assertTrue(panel.isStopping)
        assertEquals("https://site/1", panel.loading?.episodeUrl)
        panel.play(episodes[2])
        assertEquals(listOf("Episode 1"), asked)

        source.answer.countDown()
        until { !loader.isBusy }
        assertNull(panel.loading)
        assertFalse(panel.isStopping)
        assertEquals(emptyList(), opened)
    }

    private suspend fun until(condition: () -> Boolean) = withTimeout(10_000) { while (!condition()) delay(5) }
}
