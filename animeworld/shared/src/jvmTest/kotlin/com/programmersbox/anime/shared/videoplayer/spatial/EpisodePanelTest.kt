package com.programmersbox.anime.shared.videoplayer.spatial

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import com.programmersbox.anime.shared.episodeload.EpisodeAction
import com.programmersbox.anime.shared.episodeload.EpisodeLoadState
import com.programmersbox.anime.shared.episodeload.EpisodeLoadStep
import com.programmersbox.kmpmodels.KmpApiService
import com.programmersbox.kmpmodels.KmpChapterModel
import com.programmersbox.kmpmodels.KmpInfoModel
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class EpisodePanelTest {
    private object Source : KmpApiService {
        override val baseUrl = "https://site"
        override val serviceName = "SITE"
    }

    private var loading by mutableStateOf<EpisodeLoadState?>(null)
    private var isStopping by mutableStateOf(false)
    private var watched by mutableStateOf(emptySet<String>())
    private val played = mutableListOf<KmpChapterModel>()

    private fun episode(name: String, url: String = "https://site/$name", date: String = "") =
        KmpChapterModel(name, url, date, "https://site/show", Source)

    private fun show(episodes: List<KmpChapterModel>) =
        KmpInfoModel("The Show", "", "https://site/show", "", episodes, emptyList(), emptyList(), Source)

    @Test
    fun the_current_episode_is_marked_and_in_view() = runComposeUiTest {
        // Details shows the newest first
        val episodes = (1000 downTo 1).map { episode("Episode $it") }
        show(episodes, current = episodes[500])

        onNodeWithText("Episode 500").assertIsDisplayed().assertIsSelected()
        // It has some before it, to show that there are more
        onNodeWithText("Episode 501").assertIsDisplayed().assertIsNotSelected()
        assertEquals(1, onAllNodes(hasContentDescription("Playing")).fetchSemanticsNodes().size)
        // Only what is in view is there
        onNodeWithText("Episode 1000").assertDoesNotExist()
    }

    @Test
    fun a_row_tells_the_date_and_whether_it_was_watched() = runComposeUiTest {
        val episodes = listOf(episode("Episode 2", date = "2 May"), episode("Episode 1"))
        show(episodes, current = episodes[0])
        onNodeWithText("2 May").assertIsDisplayed()
        onNode(hasContentDescription("Watched")).assertDoesNotExist()

        watched = setOf(episodes[1].url)

        onNode(hasText("Episode 1") and hasContentDescription("Watched")).assertIsDisplayed()
    }

    @Test
    fun picking_an_episode_plays_it() = runComposeUiTest {
        val episodes = listOf(episode("Episode 2"), episode("Episode 1"))
        show(episodes, current = episodes[1])

        onNodeWithText("Episode 2").performClick()

        assertEquals(listOf(episodes[0]), played)
    }

    @Test
    fun picking_the_current_episode_does_nothing() = runComposeUiTest {
        val episodes = listOf(episode("Episode 2"), episode("Episode 1"))
        // From a bookmark or History, so not the same object
        show(episodes, current = episodes[1].copy(uploaded = "yesterday"))

        onNodeWithText("Episode 1").assertIsSelected().performClick()

        assertEquals(emptyList(), played)
    }

    @Test
    fun other_rows_wait_while_one_is_loading() = runComposeUiTest {
        val episodes = listOf(episode("Episode 3"), episode("Episode 2"), episode("Episode 1"))
        show(episodes, current = episodes[2])
        loading = load(episodes[1])
        waitForIdle()

        onNodeWithText("Episode 3").performClick()
        onNodeWithText("Episode 2").performClick()
        assertEquals(emptyList(), played)
        onNode(hasContentDescription("Loading")).assertIsDisplayed()

        // The source of a cancelled one can take a while to notice
        isStopping = true
        onNodeWithText("Still stopping").assertIsDisplayed()
        onNodeWithText("Episode 3").performClick()
        assertEquals(emptyList(), played)

        loading = null
        isStopping = false
        waitForIdle()
        onNodeWithText("Episode 3").performClick()
        assertEquals(listOf(episodes[0]), played)
    }

    @Test
    fun duplicate_episode_links_do_not_crash() = runComposeUiTest {
        val episodes = listOf(
            episode("Dub", "https://site/1"),
            episode("Sub", "https://site/1"),
            episode("Sub", "https://site/1"),
            episode("Last", ""),
            episode("Extra", ""),
        )
        show(episodes, current = episodes[0])
        onNode(hasScrollToIndexAction()).performScrollToIndex(4)

        onNodeWithText("Dub").assertIsSelected()
        onAllNodes(hasText("Sub")).fetchSemanticsNodes().let { assertEquals(2, it.size) }
        onNodeWithText("Extra").performClick()
        assertEquals(listOf(episodes[4]), played)
    }

    @Test
    fun only_the_loading_one_of_episodes_with_the_same_link_shows_it() = runComposeUiTest {
        val episodes = listOf(episode("Dub", "https://site/1"), episode("Sub", "https://site/1"), episode("Next"))
        show(episodes, current = episodes[2])

        loading = load(episodes[1])
        waitForIdle()

        onNode(hasContentDescription("Loading")).assertIsDisplayed()
        onNode(hasText("Sub") and hasAnyDescendant(hasContentDescription("Loading"))).assertIsDisplayed()
    }

    private fun load(episode: KmpChapterModel) =
        EpisodeLoadState(EpisodeAction.Play, episode.url, episode.name, "The Show", null, EpisodeLoadStep.FetchingSources)

    private fun ComposeUiTest.show(episodes: List<KmpChapterModel>, current: KmpChapterModel) {
        val show = show(episodes)
        val listState: LazyListState = episodeListState(show, current)
        setContent {
            MaterialTheme {
                Box(Modifier.requiredSize(360.dp, 554.dp)) {
                    EpisodePanel(show, current, watched, loading, listState, onPlay = { played += it }, isStopping = isStopping)
                }
            }
        }
        waitForIdle()
    }
}
