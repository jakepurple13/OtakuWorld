package com.programmersbox.anime.shared.episodeload

import androidx.compose.runtime.snapshotFlow
import com.programmersbox.anime.shared.VideoScreen
import com.programmersbox.telemetry.events.EpisodePlayRequested
import com.programmersbox.telemetry.AnalyticsEvent
import com.programmersbox.telemetry.Analytics
import com.programmersbox.kmpmodels.KmpApiService
import com.programmersbox.kmpmodels.KmpChapterModel
import com.programmersbox.kmpmodels.KmpInfoModel
import com.programmersbox.kmpmodels.KmpStorage
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield
import kotlin.coroutines.CoroutineContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class EpisodeLoaderTest {

    private class FakeSource(
        var storages: List<KmpStorage>,
        var resolveError: Exception? = null,
        var resolveLink: ((KmpStorage) -> String?)? = null,
        var gate: CompletableDeferred<Unit>? = null,
        var onResolve: () -> Unit = {},
    ) : KmpApiService {
        override val baseUrl = "http://test"

        // The default flow hops to Dispatchers.IO, which escapes the test scheduler's virtual time.
        override fun getChapterInfoFlow(chapterModel: KmpChapterModel): Flow<List<KmpStorage>> = flow {
            gate?.await()
            emit(storages)
        }

        override suspend fun resolve(storage: KmpStorage): KmpStorage {
            onResolve()
            resolveError?.let { throw it }
            val link = resolveLink?.invoke(storage) ?: (storage.link + "?resolved")
            return storage.copy(link = link).also { it.headers.putAll(storage.headers) }
        }
    }

    private class Resolved(val action: EpisodeAction, val storage: KmpStorage)

    private class Harness(val source: FakeSource, handoffScope: CoroutineScope) {
        val resolved = mutableListOf<Resolved>()
        val stateAtResolve = mutableListOf<EpisodeLoadState?>()
        val failures = mutableListOf<Pair<KmpStorage?, Throwable?>>()
        val steps = mutableListOf<EpisodeLoadStep>()
        lateinit var loader: EpisodeLoader
        val events = mutableListOf<AnalyticsEvent>()

        init {
            // snapshotFlow can miss steps that change within one dispatch, so also capture at resolve time.
            source.onResolve = { loader.state?.step?.let(steps::add) }
            loader = EpisodeLoader(handoffScope, analytics = { RecordingAnalytics(events) })
        }

        suspend fun load(
            action: EpisodeAction,
            chapter: KmpChapterModel = chapter(),
            info: KmpInfoModel = info(),
            preferredStream: StreamKey? = null,
        ) =
            loader.load(
                action, chapter, info,
                onResolved = { storage ->
                    stateAtResolve += loader.state
                    resolved += Resolved(action, storage)
                },
                onDownloadFailed = { storage, e -> failures += storage to e },
                preferredStream = preferredStream,
            )

        fun chapter(name: String = "Ep 1", url: String = "u") = KmpChapterModel(name, url, "", url, source)
        fun info() = KmpInfoModel("Show", "", "u", "http://img", emptyList(), emptyList(), emptyList(), source)
        fun step() = loader.state?.step
    }

    /** The hand-off runs on the test scheduler, so its timeout uses virtual time. */
    private fun TestScope.harness(source: FakeSource) = Harness(source, backgroundScope)

    private fun storage(quality: String) = KmpStorage(link = "http://v/$quality", quality = quality, source = "src")

    private fun TestScope.record(h: Harness) {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            snapshotFlow { h.loader.state?.step }.collect { it?.let(h.steps::add) }
        }
    }

    private fun TestScope.startLoad(h: Harness, action: EpisodeAction, chapter: KmpChapterModel = h.chapter()): Job =
        launch { h.load(action, chapter) }

    @Test
    fun singleSourcePlaysWithoutSheet() = runTest {
        val h = harness(FakeSource(listOf(storage("720p"))))
        record(h)
        h.load(EpisodeAction.Play, h.chapter())
        advanceUntilIdle()
        assertEquals(1, h.resolved.size)
        assertEquals(EpisodeAction.Play, h.resolved[0].action)
        assertEquals("http://v/720p?resolved", h.resolved[0].storage.link)
        assertTrue(h.steps.none { it is EpisodeLoadStep.ChooseSource })
        assertEquals(EpisodeLoadStep.OpeningPlayer, h.step())
    }

    /** Runs one step at a time, to look in between. */
    private class Steps : CoroutineDispatcher() {
        private val steps = ArrayDeque<Runnable>()
        override fun dispatch(context: CoroutineContext, block: Runnable) {
            steps += block
        }

        fun runUntil(condition: () -> Boolean) {
            while (!condition()) steps.removeFirst().run()
        }

        fun runAll() = runUntil { steps.isEmpty() }
    }

    // The player stops for the next episode when there is no state, so that one must not be refused then
    @Test
    fun aCancelledLoadLetsTheNextOneInAsSoonAsItsStateIsGone() {
        val steps = Steps()
        val scope = CoroutineScope(steps)
        val h = Harness(FakeSource(listOf(storage("720p"), storage("1080p"))), scope)
        scope.launch { h.load(EpisodeAction.Play) }
        steps.runUntil { h.step() is EpisodeLoadStep.ChooseSource }

        h.loader.decide(EpisodeLoadDecision.Cancel)
        steps.runUntil { h.step() == null }
        scope.launch(Dispatchers.Unconfined) { h.load(EpisodeAction.Play) }

        assertEquals(2, h.loader.loadNumber)
        scope.cancel()
    }

    // As when an episode replaces the player page that asked for it
    @Test
    fun theStreamIsKnownWhenOpeningThePlayerCancelsTheLoad() = runTest {
        val h = harness(FakeSource(listOf(storage("720p"))))
        lateinit var load: Job
        load = launch {
            h.loader.load(EpisodeAction.Play, h.chapter(), h.info(), onResolved = {
                load.cancel()
                yield()
            })
        }
        load.join()

        assertEquals("720p", h.loader.playedStream?.quality)
        assertFalse(h.loader.isBusy)
    }

    @Test
    fun aLoadThatIsCancelledWhileItsSourceBlocksKeepsTheLastStream() = runTest {
        val h = harness(FakeSource(listOf(storage("720p"))))
        h.load(EpisodeAction.Play)
        h.loader.finishHandoff()

        h.source.storages = listOf(storage("480p"))
        // The source doesn't notice it, and answers
        h.source.onResolve = { h.loader.decide(EpisodeLoadDecision.Cancel) }
        h.loader.load(EpisodeAction.Play, h.chapter(), h.info(), onResolved = { yield() })

        assertNull(h.loader.state)
        assertEquals("720p", h.loader.playedStream?.quality)
    }

    @Test
    fun theEndOfALoadLeavesTheNextOneCancellable() {
        val steps = Steps()
        val scope = CoroutineScope(steps)
        val h = Harness(FakeSource(listOf(storage("720p"))), scope)
        // The player is up before the load has returned, so the loader is free while the load still has steps to run
        scope.launch {
            h.loader.load(EpisodeAction.Play, h.chapter(), h.info(), onResolved = { h.loader.finishHandoff() })
        }
        steps.runUntil { h.loader.loadNumber == 1 && !h.loader.isBusy }

        h.source.storages = listOf(storage("720p"), storage("1080p"))
        scope.launch(Dispatchers.Unconfined) { h.load(EpisodeAction.Play) }
        assertIs<EpisodeLoadStep.ChooseSource>(h.step())
        steps.runAll()
        h.loader.decide(EpisodeLoadDecision.Cancel)
        steps.runAll()

        assertNull(h.loader.state)
        assertFalse(h.loader.isBusy)
        scope.cancel()
    }

    @Test
    fun aFinishedHandoffLetsTheNextLoadInAtOnce() = runTest {
        val h = harness(FakeSource(listOf(storage("720p"))))
        h.load(EpisodeAction.Play)
        assertEquals(EpisodeLoadStep.OpeningPlayer, h.step())

        h.loader.finishHandoff()
        launch(UnconfinedTestDispatcher(testScheduler)) { h.load(EpisodeAction.Play) }

        assertEquals(2, h.loader.loadNumber)
        h.loader.finishHandoff()
    }

    @Test
    fun loadNumberCountsTheLoadsThatStarted() = runTest {
        val h = harness(FakeSource(listOf(storage("720p"), storage("1080p"))))
        assertEquals(0, h.loader.loadNumber)
        val first = startLoad(h, EpisodeAction.Play)
        runCurrent()
        assertEquals(1, h.loader.loadNumber)

        // Ignored, because the first one still runs
        h.load(EpisodeAction.Play)
        assertEquals(1, h.loader.loadNumber)

        h.loader.decide(EpisodeLoadDecision.Cancel)
        first.join()
        val second = startLoad(h, EpisodeAction.Play)
        runCurrent()
        assertEquals(2, h.loader.loadNumber)
        second.cancel()
    }

    @Test
    fun playEntersOpeningPlayerBeforeOnResolved() = runTest {
        val h = harness(FakeSource(listOf(storage("720p"))))
        val job = startLoad(h, EpisodeAction.Play)
        runCurrent()
        assertEquals(listOf<EpisodeLoadStep?>(EpisodeLoadStep.OpeningPlayer), h.stateAtResolve.map { it?.step })
        h.loader.finishHandoff()
        advanceUntilIdle()
        job.join()
    }

    @Test
    fun playHoldsStateUntilHandoff() = runTest {
        val h = harness(FakeSource(listOf(storage("720p"))))
        val job = startLoad(h, EpisodeAction.Play)
        runCurrent()
        assertEquals(1, h.resolved.size)
        assertEquals(EpisodeLoadStep.OpeningPlayer, h.step())
        // load() returns to the caller right after onResolved; the hand-off is held by the loader.
        assertTrue(job.isCompleted)
        h.load(EpisodeAction.Play, h.chapter("Ep 2", "u2"))
        assertEquals(1, h.resolved.size)
        h.loader.finishHandoff()
        assertNull(h.loader.state)
        runCurrent()
        h.load(EpisodeAction.Download, h.chapter())
        assertEquals(2, h.resolved.size)
    }

    @Test
    fun callerCancelledDuringHandoffKeepsStateUntilFinish() = runTest {
        val h = harness(FakeSource(listOf(storage("720p"))))
        // Stands in for the details screen's scope, which goes away when the activity rotates for the player.
        val caller = Job()
        var afterLoad = false
        launch(caller) {
            h.load(EpisodeAction.Play)
            afterLoad = true
        }
        runCurrent()
        assertTrue(afterLoad)
        assertEquals(EpisodeLoadStep.OpeningPlayer, h.step())
        caller.cancel()
        advanceTimeBy(5_000)
        runCurrent()
        assertEquals(EpisodeLoadStep.OpeningPlayer, h.step())
        h.loader.finishHandoff()
        assertNull(h.loader.state)
        runCurrent()
        h.load(EpisodeAction.Download, h.chapter())
        assertEquals(2, h.resolved.size)
    }

    @Test
    fun handoffTimesOut() = runTest {
        val h = harness(FakeSource(listOf(storage("720p"))))
        val job = startLoad(h, EpisodeAction.Play)
        runCurrent()
        assertEquals(EpisodeLoadStep.OpeningPlayer, h.step())
        advanceTimeBy(9_999)
        runCurrent()
        assertEquals(EpisodeLoadStep.OpeningPlayer, h.step())
        advanceTimeBy(2)
        runCurrent()
        assertNull(h.loader.state)
        assertTrue(job.isCompleted)
    }

    @Test
    fun cancelDuringHandoffClearsWithoutCancellingResolved() = runTest {
        val h = harness(FakeSource(listOf(storage("720p"))))
        var cancelled = false
        var completed = false
        val gate = CompletableDeferred<Unit>()
        val job = launch {
            h.loader.load(EpisodeAction.Play, h.chapter(), h.info(), onResolved = {
                try {
                    gate.await()
                    completed = true
                } catch (e: kotlinx.coroutines.CancellationException) {
                    cancelled = true
                    throw e
                }
            })
        }
        runCurrent()
        assertEquals(EpisodeLoadStep.OpeningPlayer, h.step())
        h.loader.decide(EpisodeLoadDecision.Cancel)
        assertNull(h.loader.state)
        gate.complete(Unit)
        advanceUntilIdle()
        assertTrue(completed)
        assertFalse(cancelled)
        assertTrue(job.isCompleted)
        h.load(EpisodeAction.Play, h.chapter())
        assertEquals(1, h.resolved.size)
    }

    @Test
    fun downloadDoesNotHandoff() = runTest {
        val h = harness(FakeSource(listOf(storage("720p"))))
        h.load(EpisodeAction.Download, h.chapter())
        assertEquals(listOf<EpisodeLoadState?>(null), h.stateAtResolve)
        assertNull(h.loader.state)
    }

    @Test
    fun multipleSourcesWaitForPick() = runTest {
        val sources = listOf(storage("720p"), storage("1080p"))
        val h = harness(FakeSource(sources))
        record(h)
        val job = startLoad(h, EpisodeAction.Play)
        advanceUntilIdle()
        val step = assertIs<EpisodeLoadStep.ChooseSource>(h.step())
        assertEquals(sources, step.sources)
        h.loader.decide(EpisodeLoadDecision.Pick(sources[1]))
        advanceUntilIdle()
        job.join()
        assertEquals("http://v/1080p?resolved", h.resolved.single().storage.link)
        assertTrue(EpisodeLoadStep.Resolving("src 1080p") in h.steps)
    }

    @Test
    fun dismissingSheetEndsLoad() = runTest {
        val h = harness(FakeSource(listOf(storage("720p"), storage("1080p"))))
        val job = startLoad(h, EpisodeAction.Play)
        advanceUntilIdle()
        assertIs<EpisodeLoadStep.ChooseSource>(h.step())
        h.loader.decide(EpisodeLoadDecision.Cancel)
        advanceUntilIdle()
        assertTrue(job.isCompleted)
        assertNull(h.loader.state)
        assertTrue(h.resolved.isEmpty())
    }

    @Test
    fun cancelClearsStateAndAllowsNextLoad() = runTest {
        val gate = CompletableDeferred<Unit>()
        val h = harness(FakeSource(listOf(storage("720p")), gate = gate))
        val job = startLoad(h, EpisodeAction.Play)
        advanceUntilIdle()
        assertIs<EpisodeLoadStep.FetchingSources>(h.step())
        job.cancel()
        advanceUntilIdle()
        assertNull(h.loader.state)
        gate.complete(Unit)
        h.load(EpisodeAction.Play, h.chapter())
        assertEquals(1, h.resolved.size)
    }

    @Test
    fun cancelDuringFetchStopsLoad() = runTest {
        val gate = CompletableDeferred<Unit>()
        val h = harness(FakeSource(listOf(storage("720p")), gate = gate))
        val job = startLoad(h, EpisodeAction.Play)
        advanceUntilIdle()
        assertIs<EpisodeLoadStep.FetchingSources>(h.step())
        h.loader.decide(EpisodeLoadDecision.Cancel)
        advanceUntilIdle()
        assertTrue(job.isCompleted)
        assertFalse(job.isCancelled)
        assertNull(h.loader.state)
        assertTrue(h.resolved.isEmpty())
        gate.complete(Unit)
        h.load(EpisodeAction.Play, h.chapter())
        assertEquals(1, h.resolved.size)
    }

    @Test
    fun cancelDuringResolveStopsLoad() = runTest {
        val resolveGate = CompletableDeferred<Unit>()
        val h = harness(FakeSource(listOf(storage("720p"))))
        val blocking = object : KmpApiService {
            override val baseUrl = "http://test"
            override fun getChapterInfoFlow(chapterModel: KmpChapterModel): Flow<List<KmpStorage>> =
                flow { emit(listOf(storage("720p"))) }

            override suspend fun resolve(storage: KmpStorage): KmpStorage {
                resolveGate.await()
                return storage
            }
        }
        val chapter = KmpChapterModel("Ep 1", "u", "", "u", blocking)
        val second = launch { h.loader.load(EpisodeAction.Play, chapter, h.info(), onResolved = { h.resolved += Resolved(EpisodeAction.Play, it) }) }
        advanceUntilIdle()
        assertIs<EpisodeLoadStep.Resolving>(h.step())
        h.loader.decide(EpisodeLoadDecision.Cancel)
        advanceUntilIdle()
        assertTrue(second.isCompleted)
        assertFalse(second.isCancelled)
        assertNull(h.loader.state)
        assertTrue(h.resolved.isEmpty())
        h.load(EpisodeAction.Play, h.chapter())
        assertEquals(1, h.resolved.size)
    }

    @Test
    fun tapWhileLoadingIsIgnored() = runTest {
        val h = harness(FakeSource(listOf(storage("720p"), storage("1080p"))))
        val job = startLoad(h, EpisodeAction.Play, h.chapter("Ep 1", "u1"))
        advanceUntilIdle()
        h.load(EpisodeAction.Play, h.chapter("Ep 2", "u2"))
        assertEquals("u1", h.loader.state?.episodeUrl)
        assertIs<EpisodeLoadStep.ChooseSource>(h.step())
        job.cancel()
    }

    @Test
    fun playResolveFailureShowsError() = runTest {
        val h = harness(FakeSource(listOf(storage("720p")), resolveError = IllegalStateException("boom")))
        val job = startLoad(h, EpisodeAction.Play)
        advanceUntilIdle()
        assertEquals(EpisodeLoadStep.Failed("Couldn't load Ep 1", "boom", false), h.step())
        h.source.resolveError = null
        h.loader.decide(EpisodeLoadDecision.Retry)
        advanceUntilIdle()
        job.join()
        assertEquals(1, h.resolved.size)
        assertEquals(EpisodeLoadStep.OpeningPlayer, h.step())
    }

    @Test
    fun pickOtherReopensSheet() = runTest {
        val sources = listOf(storage("720p"), storage("1080p"))
        val h = harness(FakeSource(sources, resolveError = IllegalStateException("boom")))
        val job = startLoad(h, EpisodeAction.Play)
        advanceUntilIdle()
        h.loader.decide(EpisodeLoadDecision.Pick(sources[0]))
        advanceUntilIdle()
        assertTrue(assertIs<EpisodeLoadStep.Failed>(h.step()).canPickOther)
        h.loader.decide(EpisodeLoadDecision.PickOther)
        advanceUntilIdle()
        assertEquals(sources, assertIs<EpisodeLoadStep.ChooseSource>(h.step()).sources)
        job.cancel()
    }

    @Test
    fun singleSourceFailureCannotPickOther() = runTest {
        val h = harness(FakeSource(listOf(storage("720p")), resolveError = IllegalStateException("boom")))
        val job = startLoad(h, EpisodeAction.Play)
        advanceUntilIdle()
        assertFalse(assertIs<EpisodeLoadStep.Failed>(h.step()).canPickOther)
        job.cancel()
    }

    @Test
    fun playNoSourcesShowsError() = runTest {
        val h = harness(FakeSource(emptyList()))
        val job = startLoad(h, EpisodeAction.Play)
        advanceUntilIdle()
        assertEquals(EpisodeLoadStep.Failed("No sources found for Ep 1", null, false), h.step())
        h.loader.decide(EpisodeLoadDecision.Cancel)
        advanceUntilIdle()
        assertTrue(job.isCompleted)
        assertNull(h.loader.state)
    }

    @Test
    fun playNoSourcesRetryRefetches() = runTest {
        val h = harness(FakeSource(emptyList()))
        val job = startLoad(h, EpisodeAction.Play)
        advanceUntilIdle()
        assertIs<EpisodeLoadStep.Failed>(h.step())
        h.source.storages = listOf(storage("720p"))
        h.loader.decide(EpisodeLoadDecision.Retry)
        runCurrent()
        assertTrue(job.isCompleted)
        assertEquals("http://v/720p?resolved", h.resolved.single().storage.link)
        assertEquals(EpisodeLoadStep.OpeningPlayer, h.step())
    }

    @Test
    fun preferredStreamPlaysWithoutAsking() = runTest {
        val h = harness(FakeSource(listOf(storage("720p"), storage("1080p"))))
        record(h)
        h.load(EpisodeAction.Play, preferredStream = StreamKey(null, "src", "1080p"))
        assertEquals("http://v/1080p?resolved", h.resolved.single().storage.link)
        assertTrue(h.steps.none { it is EpisodeLoadStep.ChooseSource })
        assertTrue(EpisodeLoadStep.Resolving("src 1080p") in h.steps)
    }

    @Test
    fun preferredStreamWithoutAMatchAsks() = runTest {
        val sources = listOf(storage("720p"), storage("1080p"))
        val h = harness(FakeSource(sources))
        val job = launch { h.load(EpisodeAction.Play, preferredStream = StreamKey(null, "src", "480p")) }
        runCurrent()
        assertEquals(EpisodeLoadStep.ChooseSource(sources), h.step())
        job.cancel()
    }

    @Test
    fun preferredStreamListedTwicePicksTheFirst() = runTest {
        val sources = listOf("a", "b", "c").map { KmpStorage(link = "http://v/$it", quality = if (it == "a") "720p" else "1080p", source = "src") }
        val h = harness(FakeSource(sources))
        h.load(EpisodeAction.Play, preferredStream = StreamKey(null, "src", "1080p"))
        assertEquals("http://v/b?resolved", h.resolved.single().storage.link)
    }

    @Test
    fun preferredStreamThatFailsOffersTheOthers() = runTest {
        val sources = listOf(storage("720p"), storage("1080p"))
        val h = harness(FakeSource(sources, resolveError = IllegalStateException("boom")))
        val job = launch { h.load(EpisodeAction.Play, preferredStream = StreamKey(null, "src", "1080p")) }
        runCurrent()
        assertEquals(EpisodeLoadStep.Failed("Couldn't load Ep 1", "boom", true), h.step())
        h.loader.decide(EpisodeLoadDecision.PickOther)
        runCurrent()
        assertEquals(EpisodeLoadStep.ChooseSource(sources), h.step())
        job.cancel()
    }

    /** Plays the stream that is picked, or the only one, and frees the loader. */
    private suspend fun TestScope.playToTheEnd(h: Harness, pick: KmpStorage? = null) {
        val job = startLoad(h, EpisodeAction.Play)
        runCurrent()
        pick?.let { h.loader.decide(EpisodeLoadDecision.Pick(it)) }
        job.join()
        h.loader.finishHandoff()
        runCurrent()
    }

    @Test
    fun playedStreamNamesTheStreamThatPlayed() = runTest {
        val sources = listOf(storage("720p"), storage("1080p"))
        val h = harness(FakeSource(sources))
        assertNull(h.loader.playedStream)
        playToTheEnd(h, pick = sources[1])
        assertEquals(StreamKey(null, "src", "1080p"), h.loader.playedStream)

        // A single stream has no label while it resolves, but this still names it
        h.source.storages = sources.take(1)
        playToTheEnd(h)
        assertEquals(StreamKey(null, "src", "720p"), h.loader.playedStream)

        h.source.storages = listOf(KmpStorage(link = "http://v/plain"))
        playToTheEnd(h)
        assertNull(h.loader.playedStream)
    }

    @Test
    fun playedStreamIsTheOneThatWasOffered() = runTest {
        val sources = listOf(storage("720p"), storage("1080p"))
        // Some sources change the storage they are given
        val h = harness(FakeSource(sources, resolveLink = { it.quality = "auto"; it.link }))

        playToTheEnd(h, pick = sources[1])

        assertEquals(StreamKey(null, "src", "1080p"), h.loader.playedStream)
    }

    private fun onServer(server: String, quality: String = "1080p") =
        KmpStorage(link = "http://$server/$quality", quality = quality, server = server)

    @Test
    fun theSameServerIsTakenAgainWhenAnotherHasItsQuality() = runTest {
        val sources = listOf(onServer("Vidwave"), onServer("Mizu"))
        val h = harness(FakeSource(sources))
        playToTheEnd(h, pick = sources[1])
        record(h)

        h.load(EpisodeAction.Play, preferredStream = h.loader.playedStream)

        assertEquals("http://Mizu/1080p?resolved", h.resolved.last().storage.link)
        // The text on screen doesn't name the server
        assertTrue(EpisodeLoadStep.Resolving("1080p") in h.steps)
        assertTrue(h.steps.none { it is EpisodeLoadStep.ChooseSource })
    }

    @Test
    fun theQualityOfAnotherServerIsNoMatch() = runTest {
        val sources = listOf(onServer("Vidwave"), onServer("Mizu"))
        val h = harness(FakeSource(sources))
        playToTheEnd(h, pick = sources[1])
        h.source.storages = listOf(onServer("Vidwave"), onServer("Vidwave", "720p"))

        val job = launch { h.load(EpisodeAction.Play, preferredStream = h.loader.playedStream) }
        runCurrent()

        assertEquals(EpisodeLoadStep.ChooseSource(h.source.storages), h.step())
        assertEquals(1, h.resolved.size)
        job.cancel()
    }

    @Test
    fun onlyAPlayStartedChangesPlayedStream() = runTest {
        val sources = listOf(storage("720p"), storage("1080p"))
        val h = harness(FakeSource(sources))
        playToTheEnd(h, pick = sources[0])

        // Failed after the choice, and cancelled then
        h.source.resolveError = IllegalStateException("boom")
        val failed = startLoad(h, EpisodeAction.Play)
        runCurrent()
        h.loader.decide(EpisodeLoadDecision.Pick(sources[1]))
        runCurrent()
        assertIs<EpisodeLoadStep.Failed>(h.step())
        h.loader.decide(EpisodeLoadDecision.Cancel)
        failed.join()
        assertEquals(StreamKey(null, "src", "720p"), h.loader.playedStream)

        h.source.resolveError = null
        h.source.storages = sources.drop(1)
        h.load(EpisodeAction.Download)
        assertEquals(2, h.resolved.size)
        assertEquals(StreamKey(null, "src", "720p"), h.loader.playedStream)
    }

    @Test
    fun strayPickOtherDuringChooseSourceIsIgnored() = runTest {
        val sources = listOf(storage("720p"), storage("1080p"))
        val h = harness(FakeSource(sources, resolveError = IllegalStateException("boom")))
        val job = startLoad(h, EpisodeAction.Play)
        advanceUntilIdle()
        h.loader.decide(EpisodeLoadDecision.Pick(sources[0]))
        advanceUntilIdle()
        assertIs<EpisodeLoadStep.Failed>(h.step())
        h.loader.decide(EpisodeLoadDecision.PickOther)
        advanceUntilIdle()
        assertIs<EpisodeLoadStep.ChooseSource>(h.step())
        // Second tap on the fading-out "Try another source".
        h.loader.decide(EpisodeLoadDecision.PickOther)
        advanceUntilIdle()
        assertIs<EpisodeLoadStep.ChooseSource>(h.step())
        assertTrue(job.isActive)
        h.source.resolveError = null
        h.loader.decide(EpisodeLoadDecision.Pick(sources[1]))
        runCurrent()
        assertEquals("http://v/1080p?resolved", h.resolved.single().storage.link)
    }

    @Test
    fun stalePickIgnoredOnFailed() = runTest {
        val sources = listOf(storage("720p"), storage("1080p"))
        val h = harness(FakeSource(sources, resolveError = IllegalStateException("boom")))
        val job = startLoad(h, EpisodeAction.Play)
        advanceUntilIdle()
        h.loader.decide(EpisodeLoadDecision.Pick(sources[0]))
        advanceUntilIdle()
        assertIs<EpisodeLoadStep.Failed>(h.step())
        // Second tap on a sheet row lands after the failure shows.
        h.loader.decide(EpisodeLoadDecision.Pick(sources[0]))
        advanceUntilIdle()
        assertIs<EpisodeLoadStep.Failed>(h.step())
        assertTrue(job.isActive)
        assertTrue(h.resolved.isEmpty())
        h.source.resolveError = null
        h.loader.decide(EpisodeLoadDecision.Retry)
        runCurrent()
        assertEquals("http://v/720p?resolved", h.resolved.single().storage.link)
    }

    @Test
    fun staleDecisionDrainedAtLoadStart() = runTest {
        val sources = listOf(storage("720p"), storage("1080p"))
        val h = harness(FakeSource(sources))
        h.loader.decide(EpisodeLoadDecision.Pick(sources[1]))
        val job = startLoad(h, EpisodeAction.Play)
        advanceUntilIdle()
        assertIs<EpisodeLoadStep.ChooseSource>(h.step())
        assertTrue(h.resolved.isEmpty())
        job.cancel()
    }

    @Test
    fun blankLinkIsFailure() = runTest {
        val h = harness(FakeSource(listOf(storage("720p")), resolveLink = { "" }))
        val job = startLoad(h, EpisodeAction.Play)
        advanceUntilIdle()
        assertIs<EpisodeLoadStep.Failed>(h.step())
        job.cancel()
        advanceUntilIdle()

        h.load(EpisodeAction.Download, h.chapter())
        val (failed, error) = h.failures.single()
        assertEquals("720p", failed?.quality)
        assertTrue(error != null)
        assertTrue(h.resolved.isEmpty())
    }

    @Test
    fun downloadFailureUsesCallback() = runTest {
        val error = IllegalStateException("boom")
        val h = harness(FakeSource(listOf(storage("720p")), resolveError = error))
        record(h)
        h.load(EpisodeAction.Download, h.chapter())
        advanceUntilIdle()
        val (failed, e) = h.failures.single()
        assertEquals("720p", failed?.quality)
        assertEquals(error, e)
        assertNull(h.loader.state)
        assertTrue(h.steps.none { it is EpisodeLoadStep.Failed })
    }

    @Test
    fun downloadNoSourcesUsesCallback() = runTest {
        val h = harness(FakeSource(emptyList()))
        h.load(EpisodeAction.Download, h.chapter())
        assertEquals(listOf<Pair<KmpStorage?, Throwable?>>(null to null), h.failures)
        assertNull(h.loader.state)
    }

    @Test
    fun onResolvedThrowingLeavesStateClearedAndNotDownloadFailure() = runTest {
        for (action in EpisodeAction.entries) {
            var throwing = true
            val failures = mutableListOf<KmpStorage?>()
            val source = FakeSource(listOf(storage("720p")))
            val loader = EpisodeLoader(backgroundScope)
            val chapter = KmpChapterModel("Ep 1", "u", "", "u", source)
            val info = KmpInfoModel("Show", "", "u", "http://img", emptyList(), emptyList(), emptyList(), source)
            val result = runCatching {
                loader.load(action, chapter, info, onResolved = { if (throwing) throw IllegalStateException("callback") }, onDownloadFailed = { s, _ -> failures += s })
            }
            assertEquals("callback", result.exceptionOrNull()?.message)
            assertNull(loader.state)
            assertTrue(failures.isEmpty())
            throwing = false
            var called = false
            loader.load(action, chapter, info, onResolved = { called = true })
            assertTrue(called)
            loader.finishHandoff()
            advanceUntilIdle()
        }
    }

    @Test
    fun concurrentLoadsOnlyOneRuns() = runTest {
        val gate = CompletableDeferred<Unit>()
        val h = harness(FakeSource(listOf(storage("720p")), gate = gate))
        val first = startLoad(h, EpisodeAction.Play, h.chapter("Ep 1", "u1"))
        val second = startLoad(h, EpisodeAction.Play, h.chapter("Ep 2", "u2"))
        advanceUntilIdle()
        assertTrue(second.isCompleted)
        assertEquals("u1", h.loader.state?.episodeUrl)
        gate.complete(Unit)
        advanceUntilIdle()
        first.join()
        assertEquals(1, h.resolved.size)
        h.loader.finishHandoff()
        assertNull(h.loader.state)
    }

    @Test
    fun playLogsRequestWithSourceCount() = runTest {
        val h = harness(FakeSource(listOf(storage("720p"), storage("1080p"), storage("480p"))))
        // Logged as soon as the sources are known, before the source sheet asks for a pick
        val job = startLoad(h, EpisodeAction.Play)
        runCurrent()
        assertEquals(1, h.events.count { it is EpisodePlayRequested }, h.events.toString())
        assertEquals(3, (h.events.first { it is EpisodePlayRequested } as EpisodePlayRequested).linkCount)
        job.cancel()
    }

    @Test
    fun downloadDoesNotLogPlayRequest() = runTest {
        val h = harness(FakeSource(listOf(storage("720p"))))
        h.load(EpisodeAction.Download, h.chapter())
        advanceUntilIdle()
        assertTrue(h.events.none { it is EpisodePlayRequested })
    }

    private class RecordingAnalytics(private val events: MutableList<AnalyticsEvent>) : Analytics {
        override val isAvailable = true
        override fun log(event: AnalyticsEvent) { events += event }
        override fun screen(name: String) = Unit
        override fun setUserProperty(name: String, value: String?) = Unit
        override fun setEnabled(enabled: Boolean) = Unit
    }

    @Test
    fun a_video_is_in_front_or_about_to_be() = runTest {
        val source = FakeSource(listOf(storage("720p")), gate = CompletableDeferred())
        val h = harness(source)
        val video = VideoScreen("http://v", "Ep 1", false, "")
        assertFalse(h.loader.isWatching(null))
        assertTrue(h.loader.isWatching(video))

        val download = launch { h.load(EpisodeAction.Download) }
        runCurrent()
        assertFalse(h.loader.isWatching(null))
        download.cancel()
        runCurrent()

        launch { h.load(EpisodeAction.Play) }
        runCurrent()
        assertTrue(h.loader.isWatching(null))
        h.loader.decide(EpisodeLoadDecision.Cancel)
        // A source can keep its state for a while
        assertFalse(h.loader.isWatching(null))
    }
}
