package com.programmersbox.anime.shared.episodeload

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.runComposeUiTest
import com.programmersbox.kmpmodels.KmpApiService
import com.programmersbox.kmpmodels.KmpChapterModel
import com.programmersbox.kmpmodels.KmpInfoModel
import com.programmersbox.kmpmodels.KmpStorage
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class NeedsWindowTest {
    /** Answers when it is told to, with this many streams. */
    private class Source : KmpApiService {
        override val baseUrl = "http://test"
        val streams = CompletableDeferred<Int>()
        override suspend fun chapterInfo(chapterModel: KmpChapterModel) =
            List(streams.await()) { KmpStorage(link = "http://v/$it", source = "$it") }
    }

    private val scope = CoroutineScope(Dispatchers.Default)
    private val loader = EpisodeLoader(scope)
    private var needsWindow = false

    @AfterTest
    fun tearDown() = scope.cancel()

    private fun ComposeUiTest.show() {
        mainClock.autoAdvance = false
        setContent { needsWindow = loader.needsWindow() }
        // Longer than the wait, which must not have begun yet
        mainClock.advanceTimeBy(1_000)
    }

    private fun ComposeUiTest.load(): Source {
        val source = Source()
        val number = loader.loadNumber
        scope.launch {
            loader.load(
                EpisodeAction.Play,
                KmpChapterModel("Ep", "u", "", "u", source),
                KmpInfoModel("Show", "", "u", "", emptyList(), emptyList(), emptyList(), source),
                onResolved = {},
            )
        }
        waitUntil { loader.loadNumber > number && loader.state != null }
        frames()
        return source
    }

    private fun ComposeUiTest.frames() = repeat(3) { mainClock.advanceTimeByFrame() }

    private fun ComposeUiTest.answer(source: Source, streams: Int, step: (EpisodeLoadStep?) -> Boolean) {
        source.streams.complete(streams)
        waitUntil { step(loader.state?.step) }
        frames()
    }

    @Test
    fun a_fast_source_never_needs_the_window() = runComposeUiTest {
        show()
        val source = load()
        assertFalse(needsWindow)
        mainClock.advanceTimeBy(200)
        assertFalse(needsWindow)

        answer(source, streams = 1) { it == EpisodeLoadStep.OpeningPlayer }
        assertFalse(needsWindow)
        mainClock.advanceTimeBy(1_000)
        assertFalse(needsWindow)
    }

    @Test
    fun a_slow_source_needs_it_after_the_wait_until_the_player_opens() = runComposeUiTest {
        show()
        val source = load()
        assertFalse(needsWindow)
        mainClock.advanceTimeBy(QuickLoad.inWholeMilliseconds)
        frames()
        assertTrue(needsWindow)

        answer(source, streams = 1) { it == EpisodeLoadStep.OpeningPlayer }
        assertFalse(needsWindow)
    }

    @Test
    fun a_choice_or_a_failure_does_not_wait() {
        val asking = listOf<Pair<Int, (EpisodeLoadStep?) -> Boolean>>(
            2 to { it is EpisodeLoadStep.ChooseSource },
            0 to { it is EpisodeLoadStep.Failed },
        )
        asking.forEach { (streams, asks) ->
            runComposeUiTest {
                show()
                val source = load()
                assertFalse(needsWindow)
                answer(source, streams, asks)
                assertTrue(needsWindow)
                loader.decide(EpisodeLoadDecision.Cancel)
                waitUntil { !loader.isBusy }
            }
        }
    }

    @Test
    fun each_load_waits_anew() = runComposeUiTest {
        show()
        load()
        mainClock.advanceTimeBy(1_000)
        assertTrue(needsWindow)
        loader.decide(EpisodeLoadDecision.Cancel)
        waitUntil { !loader.isBusy }

        load()
        assertFalse(needsWindow)
        mainClock.advanceTimeBy(1_000)
        assertTrue(needsWindow)
    }
}
