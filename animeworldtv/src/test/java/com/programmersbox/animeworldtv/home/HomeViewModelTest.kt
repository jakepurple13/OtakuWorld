package com.programmersbox.animeworldtv.home

import android.app.Application
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import com.programmersbox.favoritesdatabase.ContinueWatching
import com.programmersbox.favoritesdatabase.CustomList
import com.programmersbox.favoritesdatabase.CustomListInfo
import com.programmersbox.favoritesdatabase.CustomListItem
import com.programmersbox.favoritesdatabase.DbModel
import com.programmersbox.favoritesdatabase.HistoryDao
import com.programmersbox.favoritesdatabase.IncognitoSource
import com.programmersbox.favoritesdatabase.ItemDao
import com.programmersbox.favoritesdatabase.ListDao
import com.programmersbox.favoritesdatabase.NotificationItem
import com.programmersbox.kmpmodels.KmpApiService
import com.programmersbox.kmpmodels.KmpItemModel
import com.programmersbox.kmpmodels.KmpSourceInformation
import com.programmersbox.kmpmodels.SourceRepository
import com.programmersbox.kmpuiviews.SystemAlerter
import com.programmersbox.kmpuiviews.repository.FavoritesRepository
import com.programmersbox.kmpuiviews.repository.ListRepository
import com.programmersbox.supabaseintegration.auth.AuthManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.lang.reflect.Proxy

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class HomeViewModelTest {

    private class Source(override val serviceName: String = "hoshi") : KmpApiService {
        override val baseUrl = "https://hoshi.example"
        override val displayName = "Hoshi (en)"
    }

    private val scheduler = TestCoroutineScheduler()
    private val sources = SourceRepository()
    private val continuing = MutableStateFlow(listOf(watching("lantern"), watching("harbor")))
    private val lists = MutableSharedFlow<List<CustomList>>(replay = 1)
    private val favorites = MutableStateFlow(emptyList<DbModel>())

    /** Null until the database has answered. */
    private val incognito = MutableStateFlow<List<IncognitoSource>?>(emptyList())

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
            "getAllIncognitoSources" -> incognito.filterNotNull()
            "insertFavorite" -> favorites.update { it + args[0] as DbModel }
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
    private lateinit var viewModel: HomeViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(StandardTestDispatcher(scheduler))
        setUpViewModel()
    }

    private fun setUpViewModel() {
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
        store.clear()
        scheduler.runCurrent()
        Dispatchers.resetMain()
    }

    private fun url(name: String) = "https://hoshi.example/$name"

    private fun watching(name: String) =
        ContinueWatching(url(name), "hoshi", name, "$name.jpg", "${url(name)}/2", "Part 2", 60_000, 600_000, 0)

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
    fun only_a_list_with_more_than_twenty_titles_has_show_all() {
        val names = (1..21).map { "title $it" }.toTypedArray()
        val rows = rows(
            recent = recent(*names),
            lists = listOf(
                list("Long", *names),
                list("Short", *names.copyOf(20).requireNoNulls()),
                // Twenty different ones
                list("Twice", *names.copyOf(20).requireNoNulls(), "title 1"),
            ),
        )
        assertEquals(listOf(null, "id of Long", null, null), rows.map { it.showAll?.listUuid })
        assertEquals("Long" to "21 titles", rows[1].showAll?.card?.let { it.title to it.description })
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
    fun an_update_is_news_and_not_the_description_of_the_title() {
        lists.tryEmit(emptyList())
        val card = rows(updates = listOf(update("a"))).single().cards.single()
        assertEquals("Part 4", card.news)
        val long = update("a").copy(summaryText = "a · 12 new episodes: Part 4 - Part 15")
        assertEquals("12 new episodes: Part 4 - Part 15", rows(updates = listOf(long)).single().cards.single().news)

        viewModel.opener.setFavorite(card, true)
        scheduler.runCurrent()
        assertEquals("", favorites.value.single().description)
    }

    @Test
    fun remove_deletes_only_that_show() {
        viewModel.remove(rows(listOf(watching("lantern"))).single().cards.single())
        scheduler.runCurrent()
        assertEquals(listOf("harbor"), continuing.value.map { it.title })
    }

    private fun shown(): List<String> {
        scheduler.runCurrent()
        return viewModel.saved.value!!.continuing.map { it.title }
    }

    private fun mark(source: String, name: String) = listOf(IncognitoSource(source, name, isIncognito = true))

    @Test
    fun hidden_when_marked_later() {
        lists.tryEmit(emptyList())
        sources.setSources(listOf(installed(Source())))
        val before = continuing.value
        assertEquals(listOf("lantern", "harbor"), shown())

        incognito.value = mark(url("lantern"), "lantern")
        assertEquals(listOf("harbor"), shown())
        incognito.value = mark("package.hoshi", "hoshi")
        assertEquals(emptyList<String>(), shown())

        incognito.value = emptyList()
        assertEquals(listOf("lantern", "harbor"), shown())
        assertEquals(before, continuing.value)
    }

    @Test
    fun the_other_rows_wait_3_seconds_for_what_is_incognito() {
        // Its source may have another name than the package
        startWith(mark("package.hoshi", "hoshi-de"))
        scheduler.advanceTimeBy(3_000)
        assertNull(viewModel.saved.value)
        scheduler.advanceTimeBy(1)

        assertEquals(emptyList<String>(), shown())
        assertEquals(listOf("harbor"), viewModel.saved.value!!.updates.map { it.notiTitle })
        sources.setSources(listOf(installed(Source())))
        assertEquals(emptyList<String>(), shown())

        incognito.value = emptyList()
        assertEquals(listOf("lantern", "harbor"), shown())
    }

    private fun startWith(marked: List<IncognitoSource>) {
        incognito.value = marked
        store.clear()
        setUpViewModel()
        lists.tryEmit(listOf(list("Rainy days", "a")))
        scheduler.runCurrent()
    }

    @Test
    fun the_wait_ends_with_the_sources() {
        startWith(mark("package.other", "other"))
        scheduler.advanceTimeBy(1_000)
        assertNull(viewModel.saved.value)
        sources.setSources(listOf(installed(Source()), installed(Source("other"))))
        assertEquals(listOf("lantern", "harbor"), shown())
    }

    @Test
    fun without_a_marked_extension_nothing_waits() {
        // The sources never load
        startWith(emptyList())
        assertEquals(listOf("lantern", "harbor"), shown())
        startWith(mark(url("lantern"), "lantern"))
        assertEquals(listOf("harbor"), shown())
        assertEquals(0, scheduler.currentTime)
    }

    // Never above a row that has focus already, if there is no need to
    @Test
    fun an_answer_in_time_comes_with_the_other_rows() {
        val seen = mutableListOf<Int>()
        val job = CoroutineScope(StandardTestDispatcher(scheduler)).launch {
            viewModel.saved.filterNotNull().collect { seen += it.continuing.size }
        }
        lists.tryEmit(emptyList())
        scheduler.runCurrent()
        job.cancel()

        assertEquals(listOf(2), seen)
    }
}
