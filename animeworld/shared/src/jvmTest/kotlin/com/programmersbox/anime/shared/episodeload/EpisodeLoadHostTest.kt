package com.programmersbox.anime.shared.episodeload

import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import com.programmersbox.kmpmodels.KmpApiService
import com.programmersbox.kmpmodels.KmpChapterModel
import com.programmersbox.kmpmodels.KmpInfoModel
import com.programmersbox.kmpmodels.KmpStorage
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import java.util.concurrent.CountDownLatch
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class EpisodeLoadHostTest {

    private fun state(
        step: EpisodeLoadStep,
        action: EpisodeAction = EpisodeAction.Play,
    ) = EpisodeLoadState(
        action = action,
        episodeUrl = "https://example.com/ep1",
        episodeName = "Episode 1",
        showTitle = "Show",
        posterUrl = null,
        step = step,
    )

    @Test
    fun showsChecklistWhileFetching() = runComposeUiTest {
        setContent { EpisodeLoadingOverlay(state(EpisodeLoadStep.FetchingSources)) {} }
        onNodeWithText("Fetching sources").assertExists()
        onNodeWithText("Resolving stream").assertExists()
        onNodeWithText("Cancel").assertExists()
    }

    @Test
    fun enteringWithoutIndicatorStillShowsChecklistAndCancel() = runComposeUiTest {
        val enter = MutableTransitionState(false).apply { targetState = true }
        setContent {
            EpisodeLoadingOverlay(state(EpisodeLoadStep.FetchingSources), showIndicator = false, contentEnter = enter) {}
        }
        onNodeWithText("Fetching sources").assertExists()
        onNodeWithText("Cancel").assertExists()
        assertTrue(enter.isIdle && enter.currentState)
    }

    @Test
    fun cancelSendsCancel() = runComposeUiTest {
        val decisions = mutableListOf<EpisodeLoadDecision>()
        setContent { EpisodeLoadingOverlay(state(EpisodeLoadStep.FetchingSources)) { decisions += it } }
        onNodeWithText("Cancel").performClick()
        assertEquals(listOf<EpisodeLoadDecision>(EpisodeLoadDecision.Cancel), decisions)
    }

    @Test
    fun failedShowsActions() = runComposeUiTest {
        setContent {
            EpisodeLoadingOverlay(state(EpisodeLoadStep.Failed("Couldn't load Episode 1", "boom", true))) {}
        }
        onNodeWithText("Retry").assertExists()
        onNodeWithText("Try another source").assertExists()
        onNodeWithText("Back").assertExists()
    }

    @Test
    fun failedWithoutPickOtherHidesIt() = runComposeUiTest {
        setContent {
            EpisodeLoadingOverlay(state(EpisodeLoadStep.Failed("Couldn't load Episode 1", null, false))) {}
        }
        onNodeWithText("Retry").assertExists()
        onNodeWithText("Try another source").assertDoesNotExist()
    }

    @Test
    fun downloadShowsNoOverlay() = runComposeUiTest {
        setContent {
            EpisodeLoadingOverlay(state(EpisodeLoadStep.FetchingSources, EpisodeAction.Download)) {}
        }
        onNodeWithText("Fetching sources").assertDoesNotExist()
    }

    @Test
    fun openingPlayerHidesCancel() = runComposeUiTest {
        setContent { EpisodeLoadingOverlay(state(EpisodeLoadStep.OpeningPlayer)) {} }
        onNodeWithText("Cancel").assertDoesNotExist()
        onNodeWithText("Resolving stream").assertExists()
    }

    @Test
    fun diveAfterHandoff() {
        val opening = state(EpisodeLoadStep.OpeningPlayer)
        assertEquals(opening, coverDiveFrom(opening, null))
    }

    @Test
    fun noDiveAfterCancel() {
        assertNull(coverDiveFrom(state(EpisodeLoadStep.Resolving(null)), null))
        assertNull(coverDiveFrom(state(EpisodeLoadStep.Failed("Couldn't load Episode 1", null, true)), null))
    }

    @Test
    fun noDiveForDownload() {
        assertNull(coverDiveFrom(state(EpisodeLoadStep.OpeningPlayer, EpisodeAction.Download), null))
    }

    @Test
    fun noDiveWhileStillShowing() {
        assertNull(coverDiveFrom(state(EpisodeLoadStep.OpeningPlayer), state(EpisodeLoadStep.OpeningPlayer)))
    }

    @Test
    fun closingCallsOnClosedAfterDive() = runComposeUiTest {
        mainClock.autoAdvance = false
        var closed = false
        setContent {
            EpisodeLoadingOverlay(state(EpisodeLoadStep.OpeningPlayer), closing = true, onClosed = { closed = true }) {}
        }
        mainClock.advanceTimeBy(300)
        assertFalse(closed)
        mainClock.advanceTimeBy(400)
        assertTrue(closed)
    }

    private object OneSource : KmpApiService {
        override val baseUrl = "http://test"
        override suspend fun chapterInfo(chapterModel: KmpChapterModel) = listOf(KmpStorage(link = "http://v/1", source = "src"))
    }

    @Test
    fun hostDropsOverlayWhenDiveNeverEnds() = runComposeUiTest {
        mainClock.autoAdvance = false
        val loader = EpisodeLoader()
        // A dive far longer than the failsafe stands in for one that never reports its end.
        setContent { EpisodeLoadHost(loader, diveMs = 60_000) }
        runBlocking {
            loader.load(
                EpisodeAction.Play,
                KmpChapterModel("Ep 1", "u", "", "u", OneSource),
                KmpInfoModel("Show", "", "u", "", emptyList(), emptyList(), emptyList(), OneSource),
                onResolved = {},
            )
        }
        mainClock.advanceTimeByFrame()
        onNodeWithText("Ep 1").assertExists()

        loader.finishHandoff()
        mainClock.advanceTimeBy(COVER_DIVE_MS.toLong())
        onNodeWithText("Ep 1").assertExists()

        mainClock.advanceTimeBy(DIVE_FAILSAFE_MARGIN_MS + 100L)
        onNodeWithText("Ep 1").assertDoesNotExist()
    }

    /** Doesn't notice that it is cancelled. */
    private class BlockingSource : KmpApiService {
        override val baseUrl = "http://test"
        val answer = CountDownLatch(1)
        override suspend fun chapterInfo(chapterModel: KmpChapterModel): List<KmpStorage> {
            answer.await()
            return emptyList()
        }
    }

    private fun shownAfterCancel(hidesStopping: Boolean): Boolean {
        val source = BlockingSource()
        val loader = EpisodeLoader()
        var shown = false
        runComposeUiTest {
            setContent { EpisodeLoadHost(loader, hidesStopping) }
            val load = CoroutineScope(Dispatchers.Default).launch {
                loader.load(
                    EpisodeAction.Play,
                    KmpChapterModel("Ep 1", "u", "", "u", source),
                    KmpInfoModel("Show", "", "u", "", emptyList(), emptyList(), emptyList(), source),
                    onResolved = {},
                )
            }
            waitUntil { onAllNodesWithText("Ep 1").fetchSemanticsNodes().isNotEmpty() }
            onNodeWithText("Cancel").performClick()
            waitForIdle()
            shown = onAllNodesWithText("Ep 1").fetchSemanticsNodes().isNotEmpty()
            source.answer.countDown()
            runBlocking { load.join() }
        }
        return shown
    }

    @Test
    fun aCancelledLoadStaysUntilItsSourceLetsGo() = assertTrue(shownAfterCancel(hidesStopping = false))

    @Test
    fun aCancelledLoadCanGoAtOnce() = assertFalse(shownAfterCancel(hidesStopping = true))

    /** Answers when it is told to. */
    private class WaitingSource : KmpApiService {
        override val baseUrl = "http://test"
        val answer = CompletableDeferred<Unit>()
        override suspend fun chapterInfo(chapterModel: KmpChapterModel): List<KmpStorage> {
            answer.await()
            return listOf(KmpStorage(link = "http://v/1", source = "src"))
        }
    }

    private val waiting = WaitingSource()
    private val loader = EpisodeLoader()
    private var isTooSmall by mutableStateOf(true)

    /** Starts a load in a window that is too small, and runs [block] once the loader has it. */
    private fun whileTooSmall(block: ComposeUiTest.() -> Unit) = runComposeUiTest {
        setContent { EpisodeLoadHost(loader, isTooSmall = isTooSmall) }
        val load = CoroutineScope(Dispatchers.Default).launch {
            loader.load(
                EpisodeAction.Play,
                KmpChapterModel("Ep 1", "u", "", "u", waiting),
                KmpInfoModel("Show", "", "u", "", emptyList(), emptyList(), emptyList(), waiting),
                onResolved = {},
            )
        }
        waitUntil { loader.state != null }
        waitForIdle()
        onNodeWithText("Ep 1").assertDoesNotExist()
        block()
        loader.decide(EpisodeLoadDecision.Cancel)
        runBlocking { load.join() }
    }

    @Test
    fun aLoadShowsOnceTheWindowIsLargeEnough() = whileTooSmall {
        isTooSmall = false
        waitForIdle()
        onNodeWithText("Ep 1").assertExists()

        // The window gets small again for the player
        isTooSmall = true
        waitForIdle()
        onNodeWithText("Ep 1").assertExists()
    }

    @Test
    fun aLoadThatIsOverBeforeThatNeverShows() = whileTooSmall {
        mainClock.autoAdvance = false
        waiting.answer.complete(Unit)
        waitUntil { loader.state?.step == EpisodeLoadStep.OpeningPlayer }
        // The size it asked for comes late
        isTooSmall = false
        repeat(3) { mainClock.advanceTimeByFrame() }
        onNodeWithText("Ep 1").assertDoesNotExist()

        loader.finishHandoff()
        repeat(3) { mainClock.advanceTimeByFrame() }
        onNodeWithText("Ep 1").assertDoesNotExist()
    }

    @Test
    fun aLoadCanBeCancelledBeforeItShows() = whileTooSmall {
        loader.decide(EpisodeLoadDecision.Cancel)
        waitUntil { loader.state == null }
        isTooSmall = false
        waitForIdle()
        onNodeWithText("Ep 1").assertDoesNotExist()
    }
}
