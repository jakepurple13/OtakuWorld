package com.programmersbox.animeworldtv.home

import android.app.Application
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import com.programmersbox.favoritesdatabase.ContinueWatching
import com.programmersbox.favoritesdatabase.CustomList
import com.programmersbox.favoritesdatabase.CustomListInfo
import com.programmersbox.favoritesdatabase.CustomListItem
import com.programmersbox.favoritesdatabase.DbModel
import com.programmersbox.favoritesdatabase.HistoryDao
import com.programmersbox.favoritesdatabase.ItemDao
import com.programmersbox.favoritesdatabase.ListDao
import com.programmersbox.favoritesdatabase.NotificationItem
import com.programmersbox.kmpmodels.KmpApiService
import com.programmersbox.kmpmodels.KmpChapterModel
import com.programmersbox.kmpmodels.KmpInfoModel
import com.programmersbox.kmpmodels.KmpItemModel
import com.programmersbox.kmpmodels.KmpSourceInformation
import com.programmersbox.kmpmodels.SourceRepository
import com.programmersbox.kmpuiviews.SystemAlerter
import com.programmersbox.kmpuiviews.repository.FavoritesRepository
import com.programmersbox.kmpuiviews.repository.ListRepository
import com.programmersbox.supabaseintegration.auth.AuthManager
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.job
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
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
class HomeViewModelTest {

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
    private val continuing = MutableStateFlow(listOf(watching("lantern"), watching("harbor")))
    private val lists = MutableSharedFlow<List<CustomList>>(replay = 1)
    private val favorites = MutableStateFlow(emptyList<DbModel>())
    private val played = mutableListOf<Pair<KmpChapterModel, KmpInfoModel>>()

    private val historyDao = proxy<HistoryDao> { method, args ->
        when (method) {
            "getContinueWatching" -> continuing
            "deleteContinueWatching" -> continuing.update { rows -> rows.filterNot { it.itemUrl == args[0] } }
            else -> error(method)
        }
    }
    private val itemDao = proxy<ItemDao> { method, args ->
        when (method) {
            "getAllNotificationsFlow" -> MutableStateFlow(listOf(update("harbor")))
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
    private val store = ViewModelStore()
    private val gate = CountDownLatch(1)
    private lateinit var viewModel: HomeViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(StandardTestDispatcher(scheduler))
        viewModel = HomeViewModel(
            historyDao = historyDao,
            itemDao = itemDao,
            listRepository = ListRepository(proxy<ListDao> { _, _ -> lists }, alerter, authManager),
            favoritesRepository = FavoritesRepository(itemDao, alerter, authManager, sources),
            sourceRepository = sources,
        )
        store.put("home", viewModel)
        scheduler.runCurrent()
    }

    @After
    fun tearDown() {
        gate.countDown()
        store.clear()
        waitUntil { viewModel.viewModelScope.coroutineContext.job.isCompleted }
        Dispatchers.resetMain()
    }

    /** Sources answer on another thread. The time of the test stands still here. */
    private fun waitUntil(condition: () -> Boolean) {
        val end = System.nanoTime() + 5_000_000_000
        while (true) {
            scheduler.runCurrent()
            if (condition()) return
            check(System.nanoTime() < end) { "Timed out. Resuming: ${viewModel.resuming}, played: $played" }
            Thread.sleep(5)
        }
    }

    private fun url(name: String) = "https://hoshi.example/$name"

    private fun watching(name: String, episode: Int = 2) =
        ContinueWatching(url(name), "hoshi", name, "$name.jpg", "${url(name)}/$episode", "Part $episode", 60_000, 600_000, 0)

    private fun update(name: String, createdAt: Long = 0, isDeleted: Boolean = false) =
        NotificationItem(1, url(name), "Part 4", name, null, "hoshi", name, createdAt = createdAt, isDeleted = isDeleted)

    private fun list(name: String, vararg titles: String, locked: Boolean = false) = CustomList(
        CustomListItem(uuid = "id of $name", name = name, useBiometric = locked),
        titles.map { CustomListInfo(uuid = "id of $name", title = it, description = "About $it", url = url(it), imageUrl = "", source = "hoshi") },
    )

    private fun recent(vararg names: String, source: KmpApiService = Source()) =
        recentRow(source, names.map { KmpItemModel(it, "", url(it), "", source) })

    private fun installed(source: KmpApiService) = KmpSourceInformation(source, source.serviceName, null, "package.${source.serviceName}")

    private fun rows(
        continuing: List<ContinueWatching> = emptyList(),
        updates: List<NotificationItem> = emptyList(),
        recent: HomeRow? = null,
        lists: List<CustomList> = emptyList(),
        sources: List<KmpSourceInformation> = emptyList(),
    ) = homeRows(continuing, updates, recent, lists, sources)

    private fun card(name: String = "lantern", episode: Int = 2) =
        rows(continuing = listOf(watching(name, episode))).single().cards.single()

    private fun resume(card: HomeCard = card()) {
        viewModel.resume(card) { episode, show -> played += episode to show }
        scheduler.runCurrent()
    }

    /** Resumes with [source] installed, and waits for how it ends. */
    private fun endOfResume(source: KmpApiService, card: HomeCard = card()): ResumeState? {
        sources.setSources(listOf(installed(source)))
        resume(card)
        waitUntil { viewModel.resuming !is ResumeState.Loading }
        return viewModel.resuming
    }

    private fun runningJobs() = viewModel.viewModelScope.coroutineContext.job.children.count()

    @Test
    fun rows_are_in_order() {
        val rows = rows(
            continuing = listOf(watching("a")),
            updates = listOf(update("b")),
            recent = recent("c"),
            lists = listOf(list("Rainy days", "d"), list("Short ones", "e")),
        )
        assertEquals(
            listOf(
                "Continue watching" to listOf("a"),
                "New episodes in your favorites" to listOf("b"),
                "Recent on Hoshi (en)" to listOf("c"),
                "From your list “Rainy days”" to listOf("d"),
                "From your list “Short ones”" to listOf("e"),
            ),
            rows.map { row -> row.title to row.cards.map { it.title } },
        )
    }

    @Test
    fun empty_rows_are_left_out() {
        assertNull(recent())
        assertEquals(emptyList<HomeRow>(), rows(lists = listOf(list("Nothing yet"))))
        assertEquals(emptyList<HomeRow>(), rows(updates = listOf(update("a", isDeleted = true))))
    }

    @Test
    fun locked_lists_never_appear() {
        val rows = rows(lists = listOf(list("Open", "a"), list("Secret", "hidden", locked = true)))
        assertEquals(listOf("From your list “Open”"), rows.map { it.title })
        assertEquals(listOf("a"), rows.flatMap { it.cards }.map { it.title })
    }

    @Test
    fun keys_are_unique() {
        val rows = rows(
            continuing = listOf(watching("a")),
            updates = listOf(update("a")),
            recent = recent("a", "b", "a"),
            lists = listOf(list("Twice", "a", "a", "b"), list("Again", "a")),
        )
        val cards = rows.flatMap { it.cards }
        assertEquals(cards.size, cards.map { it.key }.toSet().size)
        assertEquals(rows.size, rows.map { it.key }.toSet().size)
        assertEquals(listOf(listOf("a"), listOf("a"), listOf("a", "b"), listOf("a", "b"), listOf("a")), rows.map { row -> row.cards.map { it.title } })
    }

    @Test
    fun rows_hold_at_most_twenty() {
        val names = (1..25).map { "title $it" }
        val rows = rows(
            continuing = names.map(::watching),
            // The database gives them in no order
            updates = names.mapIndexed { index, name -> update(name, createdAt = index.toLong()) },
            recent = recent(*names.toTypedArray()),
            lists = listOf(list("Long", *names.toTypedArray())),
        )
        val first = names.take(20)
        assertEquals(listOf(first, names.reversed().take(20), first, first), rows.map { row -> row.cards.map { it.title } })
    }

    @Test
    fun cards_know_their_source_only_while_it_is_installed() {
        val saved = listOf(watching("a"))
        val old = Source()
        val updated = Source()
        assertNull(rows(saved).single().cards.single().source)
        assertSame(old, rows(saved, sources = listOf(installed(old))).single().cards.single().source)
        assertSame(updated, rows(saved, sources = listOf(installed(updated))).single().cards.single().source)
    }

    @Test
    fun nothing_is_saved_until_every_database_answered() {
        assertNull(viewModel.saved.value)

        lists.tryEmit(listOf(list("Rainy days", "a")))
        scheduler.runCurrent()

        val saved = viewModel.saved.value!!
        assertEquals(listOf("lantern", "harbor"), saved.continuing.map { it.title })
        assertEquals(listOf("harbor"), saved.updates.map { it.notiTitle })
        assertEquals(listOf("Rainy days"), saved.lists.map { it.item.name })
    }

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
        viewModel.resume(card()) { _, _ ->
            started = true
            awaitCancellation()
        }
        waitUntil { started }
        assertEquals(ResumeState.Loading(card()), viewModel.resuming)
    }

    @Test
    fun an_episode_that_ends_late_leaves_the_next_resume_alone() {
        sources.setSources(listOf(installed(Source { source, item ->
            if (item.title == "harbor") gate.await()
            source.show(item)
        })))
        val takenOver = CompletableDeferred<Unit>()
        var started = false
        viewModel.resume(card("lantern")) { _, _ ->
            started = true
            withContext(NonCancellable) { takenOver.await() }
        }
        waitUntil { started }

        resume(card("harbor"))
        takenOver.complete(Unit)
        scheduler.runCurrent()

        assertEquals(ResumeState.Loading(card("harbor")), viewModel.resuming)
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

        viewModel.cancelResume()
        assertNull(viewModel.resuming)
        assertTrue(played.isEmpty())
    }

    @Test
    fun a_source_has_30_seconds_to_answer() {
        // Also one that doesn't notice the cancelling
        sources.setSources(listOf(installed(Source { source, item -> gate.await(); source.show(item) })))
        resume()

        scheduler.advanceTimeBy(29_999)
        scheduler.runCurrent()
        assertEquals(ResumeState.Loading(card()), viewModel.resuming)

        scheduler.advanceTimeBy(1)
        scheduler.runCurrent()
        assertEquals(ResumeState.Failed(card()), viewModel.resuming)
    }

    @Test
    fun resume_waits_for_the_sources_to_load() {
        resume()
        assertEquals(ResumeState.Loading(card()), viewModel.resuming)

        sources.setSources(listOf(installed(Source())))
        waitUntil { viewModel.resuming == null }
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

        viewModel.cancelResume()
        assertNull(viewModel.resuming)
        gate.countDown()
        waitUntil { runningJobs() == before }

        assertTrue(played.isEmpty())
        assertNull(viewModel.resuming)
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
        assertNull(viewModel.resuming)
    }

    @Test
    fun a_title_opens_at_once_when_its_source_is_known() {
        val source = Source()
        val opened = mutableListOf<KmpItemModel>()
        val card = recent("a", source = source)!!.cards.single().copy(headers = mapOf("Referer" to "hoshi"))
        viewModel.open(card) { opened += it }

        assertEquals(listOf(KmpItemModel("a", "", url("a"), "", source)), opened)
        assertEquals(mapOf<String, Any>("Referer" to "hoshi"), opened.single().extras)
        assertNull(viewModel.resuming)
    }

    @Test
    fun a_title_waits_for_the_sources_to_load() {
        val opened = mutableListOf<KmpItemModel>()
        viewModel.open(card()) { opened += it }
        scheduler.runCurrent()
        assertEquals(ResumeState.Loading(card()), viewModel.resuming)

        val source = Source()
        sources.setSources(listOf(installed(source)))
        waitUntil { viewModel.resuming == null }
        assertSame(source, opened.single().source)

        sources.setSources(listOf(installed(Source("other"))))
        viewModel.open(card()) { opened += it }
        waitUntil { viewModel.resuming !is ResumeState.Loading }
        assertEquals(ResumeState.NotInstalled(card()), viewModel.resuming)
        assertEquals(1, opened.size)
    }

    @Test
    fun an_update_is_news_and_not_the_description_of_the_title() {
        lists.tryEmit(emptyList())
        val card = rows(updates = listOf(update("a"))).single().cards.single()
        assertEquals("Part 4", card.news)

        viewModel.setFavorite(card, true)
        scheduler.runCurrent()
        assertEquals("", favorites.value.single().description)
    }

    @Test
    fun remove_deletes_only_that_show() {
        viewModel.remove(card("lantern"))
        scheduler.runCurrent()
        assertEquals(listOf("harbor"), continuing.value.map { it.title })
    }

    @Test
    fun favorites_are_added_and_removed() {
        lists.tryEmit(emptyList())
        val card = rows(lists = listOf(list("Rainy days", "a"))).single().cards.single()

        viewModel.setFavorite(card, true)
        scheduler.runCurrent()
        val favorite = favorites.value.single()
        assertEquals(listOf("a", "About a", url("a"), "hoshi"), favorite.run { listOf(title, description, url, source) })
        assertEquals(setOf(url("a")), viewModel.saved.value!!.favorites)

        viewModel.setFavorite(card, false)
        scheduler.runCurrent()
        assertEquals(emptySet<String>(), viewModel.saved.value!!.favorites)
    }
}
