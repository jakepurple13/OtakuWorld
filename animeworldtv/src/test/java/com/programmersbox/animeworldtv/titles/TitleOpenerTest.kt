package com.programmersbox.animeworldtv.titles

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.programmersbox.favoritesdatabase.ContinueWatching
import com.programmersbox.favoritesdatabase.DbModel
import com.programmersbox.favoritesdatabase.ItemDao
import com.programmersbox.kmpmodels.KmpApiService
import com.programmersbox.kmpmodels.KmpChapterModel
import com.programmersbox.kmpmodels.KmpInfoModel
import com.programmersbox.kmpmodels.KmpItemModel
import com.programmersbox.kmpmodels.KmpSourceInformation
import com.programmersbox.kmpmodels.SourceRepository
import com.programmersbox.kmpuiviews.SystemAlerter
import com.programmersbox.kmpuiviews.repository.FavoritesRepository
import com.programmersbox.supabaseintegration.auth.AuthManager
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.job
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.lang.reflect.Proxy
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class TitleOpenerTest {

    /** [info] runs on another thread. */
    private open class Source(
        override val serviceName: String = "hoshi",
        private val info: (Source, KmpItemModel) -> KmpInfoModel = Source::show,
    ) : KmpApiService {
        override val baseUrl = "https://hoshi.example"
        override val displayName = "Hoshi (en)"
        override suspend fun itemInfo(model: KmpItemModel) = info(this, model)

        fun show(item: KmpItemModel) = KmpInfoModel(
            item.title, "", item.url, item.imageUrl,
            (1..3).map { KmpChapterModel("Part $it", "${item.url}/$it", "", "", this) },
            emptyList(), emptyList(), this,
        )
    }

    private fun answering(info: Flow<Result<KmpInfoModel>>) = object : Source() {
        override fun getItemInfoFlow(model: KmpItemModel) = info
    }

    private val scheduler = TestCoroutineScheduler()
    private val sources = SourceRepository()
    private val favorites = MutableStateFlow(emptyList<DbModel>())
    private val played = mutableListOf<Pair<KmpChapterModel, KmpInfoModel>>()

    private val itemDao = proxy<ItemDao> { method, args ->
        when (method) {
            "getAllFavorites" -> favorites
            "getIncognitoSourceSync" -> null
            "insertFavorite" -> favorites.update { it + args[0] as DbModel }
            "deleteFavorite" -> favorites.update { rows -> rows.filterNot { it.url == (args[0] as DbModel).url } }
            else -> error(method)
        }
    }

    private inline fun <reified T> proxy(crossinline answer: (String, Array<Any?>) -> Any?) =
        Proxy.newProxyInstance(javaClass.classLoader, arrayOf(T::class.java)) { _, method, args ->
            answer(method.name, arrayOf(*args.orEmpty()))
        } as T

    private val alerter = SystemAlerter(itemDao, ApplicationProvider.getApplicationContext(), "tv")
    private val authManager = proxy<AuthManager> { method, _ -> if (method == "isLoggedIn") false else error(method) }
    private val scope = CoroutineScope(SupervisorJob() + StandardTestDispatcher(scheduler))
    private val gate = CountDownLatch(1)
    private lateinit var opener: TitleOpener

    @Before
    fun setUp() {
        opener = TitleOpener(sources, FavoritesRepository(itemDao, alerter, authManager, sources), scope)
        scheduler.runCurrent()
    }

    @After
    fun tearDown() {
        gate.countDown()
        scope.cancel()
        waitUntil { scope.coroutineContext.job.isCompleted }
    }

    /** Sources answer on another thread. The time of the test stands still here. */
    private fun waitUntil(condition: () -> Boolean) {
        val end = System.nanoTime() + 5_000_000_000
        while (true) {
            scheduler.runCurrent()
            if (condition()) return
            check(System.nanoTime() < end) { "Timed out. Resuming: ${opener.state}, played: $played" }
            Thread.sleep(5)
        }
    }

    private fun url(name: String) = "https://hoshi.example/$name"

    private fun title(name: String) = TitleCard(name, name, "About $name", url(name), "$name.jpg", "hoshi", source = null)

    private fun card(name: String = "lantern", episode: Int = 2) = title(name).copy(
        resume = ContinueWatching(url(name), "hoshi", name, "$name.jpg", "${url(name)}/$episode", "Part $episode", 60_000, 600_000, 0),
    )

    private fun installed(source: KmpApiService) = KmpSourceInformation(source, source.serviceName, null, "package.${source.serviceName}")

    private fun resume(card: TitleCard = card()) {
        opener.resume(card) { episode, show -> played += episode to show }
        scheduler.runCurrent()
    }

    /** Resumes with [source] installed, and waits for how it ends. */
    private fun endOfResume(source: KmpApiService, card: TitleCard = card()): ResumeState? {
        sources.setSources(listOf(installed(source)))
        resume(card)
        waitUntil { opener.state !is ResumeState.Loading }
        return opener.state
    }

    private fun runningJobs() = scope.coroutineContext.job.children.count()

    @Test
    fun resume_plays_the_saved_episode() {
        val source = Source()
        assertNull(endOfResume(source))

        val (episode, show) = played.single()
        assertEquals("Part 2", episode.name)
        assertEquals(source.show(KmpItemModel("lantern", "", url("lantern"), "lantern.jpg", source)), show)
    }

    @Test
    fun resume_keeps_loading_until_the_episode_takes_over() {
        sources.setSources(listOf(installed(Source())))
        var started = false
        opener.resume(card()) { _, _ ->
            started = true
            awaitCancellation()
        }
        waitUntil { started }
        assertEquals(ResumeState.Loading(card()), opener.state)
    }

    @Test
    fun an_episode_that_ends_late_leaves_the_next_resume_alone() {
        sources.setSources(listOf(installed(Source { source, item ->
            if (item.title == "harbor") gate.await()
            source.show(item)
        })))
        val takenOver = CompletableDeferred<Unit>()
        var started = false
        opener.resume(card("lantern")) { _, _ ->
            started = true
            withContext(NonCancellable) { takenOver.await() }
        }
        waitUntil { started }

        resume(card("harbor"))
        takenOver.complete(Unit)
        scheduler.runCurrent()

        assertEquals(ResumeState.Loading(card("harbor")), opener.state)
    }

    @Test
    fun resume_says_what_went_wrong() {
        val card = card()
        assertEquals(ResumeState.NotInstalled(card), endOfResume(Source("other"), card))
        assertEquals(ResumeState.Failed(card), endOfResume(answering(flowOf(Result.failure(Exception("HTTP 503")))), card))
        assertEquals(ResumeState.Failed(card), endOfResume(answering(flow { error("HTTP 503") }), card))
        // Such as an extension made for another version of the app
        assertEquals(ResumeState.Failed(card), endOfResume(answering(flow { throw NoSuchMethodError() }), card))
        assertEquals(ResumeState.Failed(card), endOfResume(answering(emptyFlow()), card))
        val gone = card(episode = 9)
        assertEquals(ResumeState.EpisodeGone(gone), endOfResume(Source(), gone))

        opener.cancel()
        assertNull(opener.state)
        assertTrue(played.isEmpty())
    }

    @Test
    fun a_source_has_30_seconds_to_answer() {
        // Also one that doesn't notice the cancelling
        sources.setSources(listOf(installed(Source { source, item -> gate.await(); source.show(item) })))
        resume()

        scheduler.advanceTimeBy(29_999)
        scheduler.runCurrent()
        assertEquals(ResumeState.Loading(card()), opener.state)

        scheduler.advanceTimeBy(1)
        scheduler.runCurrent()
        assertEquals(ResumeState.Failed(card()), opener.state)
    }

    @Test
    fun resume_waits_for_the_sources_to_load() {
        resume()
        assertEquals(ResumeState.Loading(card()), opener.state)

        sources.setSources(listOf(installed(Source())))
        waitUntil { opener.state == null }
        assertEquals("Part 2", played.single().first.name)
    }

    private fun awaitAsked(asked: CountDownLatch) =
        assertTrue("The source wasn't asked", asked.await(5, TimeUnit.SECONDS))

    @Test
    fun cancelling_never_plays() {
        val asked = CountDownLatch(1)
        sources.setSources(listOf(installed(Source { source, item -> asked.countDown(); gate.await(); source.show(item) })))
        val before = runningJobs()
        resume()
        awaitAsked(asked)

        opener.cancel()
        assertNull(opener.state)
        gate.countDown()
        waitUntil { runningJobs() == before }

        assertTrue(played.isEmpty())
        assertNull(opener.state)
    }

    @Test
    fun another_resume_replaces_the_first() {
        val asked = CountDownLatch(1)
        val source = Source { source, item ->
            if (item.title == "lantern") {
                asked.countDown()
                gate.await()
            }
            source.show(item)
        }
        sources.setSources(listOf(installed(source)))
        val before = runningJobs()
        resume(card("lantern"))
        awaitAsked(asked)

        resume(card("harbor"))
        waitUntil { played.isNotEmpty() }
        gate.countDown()
        waitUntil { runningJobs() == before }

        assertEquals(listOf("harbor"), played.map { it.second.title })
        assertNull(opener.state)
    }

    @Test
    fun a_title_opens_at_once_when_its_source_is_known() {
        val source = Source()
        val opened = mutableListOf<KmpItemModel>()
        val card = title("a").copy(source = source, headers = mapOf("Referer" to "hoshi"))
        opener.open(card) { opened += it }

        assertEquals(listOf(KmpItemModel("a", "About a", url("a"), "a.jpg", source)), opened)
        assertEquals(mapOf<String, Any>("Referer" to "hoshi"), opened.single().extras)
        assertNull(opener.state)
    }

    @Test
    fun a_title_waits_for_the_sources_to_load() {
        val opened = mutableListOf<KmpItemModel>()
        opener.open(card()) { opened += it }
        scheduler.runCurrent()
        assertEquals(ResumeState.Loading(card()), opener.state)

        val source = Source()
        sources.setSources(listOf(installed(source)))
        waitUntil { opener.state == null }
        assertSame(source, opened.single().source)

        sources.setSources(listOf(installed(Source("other"))))
        opener.open(card()) { opened += it }
        waitUntil { opener.state !is ResumeState.Loading }
        assertEquals(ResumeState.NotInstalled(card()), opener.state)
        assertEquals(1, opened.size)
    }

    @Test
    fun favorites_are_added_and_removed() {
        val card = title("a")

        opener.setFavorite(card, true)
        scheduler.runCurrent()
        val favorite = favorites.value.single()
        assertEquals(listOf("a", "About a", url("a"), "hoshi"), favorite.run { listOf(title, description, url, source) })
        assertEquals(setOf(url("a")), opener.favorites.value)

        opener.setFavorite(card, false)
        scheduler.runCurrent()
        assertEquals(emptySet<String>(), opener.favorites.value)
    }
}
