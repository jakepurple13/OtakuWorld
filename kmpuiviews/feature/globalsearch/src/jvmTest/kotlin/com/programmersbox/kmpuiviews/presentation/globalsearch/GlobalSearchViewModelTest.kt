package com.programmersbox.kmpuiviews.presentation.globalsearch

import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.snapshots.Snapshot
import androidx.lifecycle.ViewModelStore
import com.programmersbox.favoritesdatabase.ExceptionDao
import com.programmersbox.favoritesdatabase.ExceptionItem
import com.programmersbox.favoritesdatabase.HistoryItem
import com.programmersbox.kmpmodels.SourceRepository
import com.programmersbox.kmpuiviews.SystemAlerter
import com.programmersbox.kmpuiviews.presentation.Screen
import com.programmersbox.kmpuiviews.repository.FavoritesRepository
import com.programmersbox.kmpuiviews.testing.FakeAnalytics
import com.programmersbox.kmpuiviews.testing.FakeApiService
import com.programmersbox.kmpuiviews.testing.FakeAuthManager
import com.programmersbox.kmpuiviews.testing.FakeExceptionDao
import com.programmersbox.kmpuiviews.testing.clearAndJoin
import com.programmersbox.kmpuiviews.testing.createTestHistoryDatabase
import com.programmersbox.kmpuiviews.testing.createTestItemDatabase
import com.programmersbox.kmpuiviews.testing.createTestNewSettingsHandling
import com.programmersbox.kmpuiviews.testing.register
import com.programmersbox.telemetry.Analytics
import com.programmersbox.telemetry.AnalyticsEvent
import com.programmersbox.telemetry.Buckets
import com.programmersbox.telemetry.events.Search
import com.programmersbox.telemetry.events.SourceError
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.newSingleThreadContext
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class, DelicateCoroutinesApi::class)
class GlobalSearchViewModelTest {

    private class RecordingAnalytics : Analytics by FakeAnalytics() {
        val events = MutableStateFlow(emptyList<AnalyticsEvent>())
        val searches get() = events.value.filterIsInstance<Search>()
        val errors get() = events.value.filterIsInstance<SourceError>()

        override fun log(event: AnalyticsEvent) = events.update { it + event }
    }

    /** The view model may only be used from the main thread, as in the app. */
    private val main = newSingleThreadContext("test main")
    private val viewModelStore = ViewModelStore()
    private val historyDatabase = createTestHistoryDatabase()
    private val itemDatabase = createTestItemDatabase()
    private val history = historyDatabase.historyDao()
    private val settings = createTestNewSettingsHandling()
    private val exceptionDao = FakeExceptionDao()
    private val analytics = RecordingAnalytics()
    private val sources = SourceRepository()
    private val calls = AtomicInteger()

    /** Holds searches back until it completes. */
    private var gate = CompletableDeferred(Unit)

    @BeforeTest
    fun setUp() = Dispatchers.setMain(main)

    @AfterTest
    fun tearDown() {
        viewModelStore.clearAndJoin()
        Dispatchers.resetMain()
        main.close()
        historyDatabase.close()
        itemDatabase.close()
    }

    /** Installs one source. A null [titles] fails every search. */
    private fun install(vararg titles: String?) {
        sources.register(
            FakeApiService(
                "Source",
                onSearch = {
                    calls.incrementAndGet()
                    gate.await()
                    titles.map { title -> title ?: error("down") }
                },
            )
        )
        sources.markLoaded()
    }

    private suspend fun viewModel(
        title: String? = null,
        exceptions: ExceptionDao = exceptionDao,
        connected: Flow<Boolean> = flowOf(true),
    ) = onMain {
        GlobalSearchViewModel(
            handle = Screen.GlobalSearchScreen(title),
            sourceRepository = sources,
            historyDao = history,
            favoritesRepository = FavoritesRepository(itemDatabase.itemDao(), SystemAlerter(), FakeAuthManager(), sources),
            exceptionDao = exceptions,
            settings = settings,
            analytics = analytics,
            connected = connected,
        ).also { viewModelStore.put("vm", it) }
    }

    private suspend fun <T> onMain(block: () -> T): T = withContext(Dispatchers.Main) {
        block().also { Snapshot.sendApplyNotifications() }
    }

    private suspend inline fun <reified T : GlobalSearchUiState> GlobalSearchViewModel.await(crossinline condition: (T) -> Boolean = { true }) =
        session.state.first { it is T && condition(it) } as T

    private suspend fun GlobalSearchViewModel.awaitFinished(query: String) =
        await<GlobalSearchUiState.Results> { it.finished && it.query == query }

    private suspend fun awaitSearchesLogged(count: Int) {
        analytics.events.first { analytics.searches.size >= count }
    }

    @Test
    fun `an initial title searches once and is not saved`() = runTest {
        install("Moon")
        val vm = viewModel(title = "moon")

        vm.awaitFinished("moon")
        awaitSearchesLogged(1)

        assertEquals("moon", vm.searchText.text.toString())
        assertEquals(1, calls.get())
        assertTrue(history.getAllHistorySync().isEmpty())
    }

    @Test
    fun `submit saves the trimmed text and searches it`() = runTest {
        install("Moon")
        val vm = viewModel()

        onMain { vm.submit(" moon ") }
        vm.awaitFinished("moon")

        assertEquals("moon", vm.searchText.text.toString())
        assertEquals(listOf("moon"), history.getAllHistory().first { it.isNotEmpty() }.map { it.searchText })
    }

    @Test
    fun `submitting blank text does nothing`() = runTest {
        install("Moon")
        val vm = viewModel()

        onMain { vm.submit(" ") }
        // Saved after the blank one would have been
        onMain { vm.submit("moon") }
        vm.awaitFinished("moon")

        assertEquals(listOf("moon"), history.getAllHistory().first { it.isNotEmpty() }.map { it.searchText })
        assertEquals(1, calls.get())
    }

    @Test
    fun `clearing the field shows the start and stopEditing brings the results back`() = runTest {
        install("Moon")
        val vm = viewModel(title = "moon")
        vm.awaitFinished("moon")
        assertFalse(onMain { vm.stopEditing() })

        onMain { vm.searchText.clearText() }
        vm.await<GlobalSearchUiState.Start>()

        assertTrue(onMain { vm.stopEditing() })
        vm.awaitFinished("moon")
        assertEquals("moon", vm.searchText.text.toString())
        assertFalse(onMain { vm.stopEditing() })
        assertEquals(1, calls.get())
    }

    @Test
    fun `stopEditing without a search has nothing to restore`() = runTest {
        val vm = viewModel()
        onMain { vm.searchText.setTextAndPlaceCursorAtEnd("moo") }

        assertFalse(onMain { vm.stopEditing() })
        assertEquals("moo", vm.searchText.text.toString())
    }

    @Test
    fun `a failure is reported once and a failed retry is not`() = runTest {
        install(null)
        val vm = viewModel(title = "moon")
        vm.await<GlobalSearchUiState.AllFailed>()
        awaitSearchesLogged(1)
        assertEquals(1, exceptionDao.insertedExceptions.size)
        assertEquals(listOf("Source"), analytics.errors.map { it.params["source"] })

        gate = CompletableDeferred()
        onMain { vm.retryAll() }
        vm.await<GlobalSearchUiState.Results>()
        gate.complete(Unit)
        vm.await<GlobalSearchUiState.AllFailed>()

        assertEquals(2, calls.get())
        assertEquals(1, exceptionDao.insertedExceptions.size)
        assertEquals(1, analytics.errors.size)
    }

    @Test
    fun `a failure that cannot be saved does not stop the search`() = runTest {
        install(null)
        val tried = MutableStateFlow(false)
        val broken = object : ExceptionDao by exceptionDao {
            override suspend fun insertException(model: ExceptionItem) = error("disk full")
            override suspend fun insertException(message: Throwable) {
                tried.value = true
                error("disk full")
            }
        }
        val vm = viewModel(title = "moon", exceptions = broken)

        vm.await<GlobalSearchUiState.AllFailed>()
        tried.first { it }
        awaitSearchesLogged(1)
    }

    @Test
    fun `each finished search logs one event`() = runTest {
        install("Moon", "Moonrise")
        val vm = viewModel(title = "moon")
        awaitSearchesLogged(1)

        onMain { vm.submit("moonrise") }
        awaitSearchesLogged(2)

        val event = Search(Search.GLOBAL, sourceCount = 1, resultCount = Buckets.count(2))
        assertEquals(listOf(event, event), analytics.searches)
    }

    @Test
    fun `typed wildcards match only themselves in recent searches`() = runTest {
        listOf("moon", "100% wolf", "a_b", "Moonrise").forEachIndexed { index, text ->
            history.insertHistory(HistoryItem(time = index.toLong(), searchText = text))
        }
        val vm = viewModel()
        suspend fun recentFor(typed: String, expected: List<String>) {
            onMain { vm.searchText.setTextAndPlaceCursorAtEnd(typed) }
            assertEquals(expected, vm.recent.first { recent -> recent.map { it.searchText } == expected }.map { it.searchText })
        }

        recentFor("", listOf("Moonrise", "a_b", "100% wolf", "moon"))
        recentFor("%", listOf("100% wolf"))
        recentFor("_", listOf("a_b"))
        recentFor(" moon ", listOf("Moonrise", "moon"))
    }

    @Test
    fun `a deleted recent search is gone`() = runTest {
        history.insertHistory(HistoryItem(time = 1, searchText = "moon"))
        val vm = viewModel()
        val item = vm.recent.first { it.isNotEmpty() }.single()

        onMain { vm.deleteRecent(item) }

        vm.recent.first { it.isEmpty() }
    }

    @Test
    fun `an offline search runs when the connection is back`() = runTest {
        install("Moon")
        val connected = MutableStateFlow(false)
        val vm = viewModel(title = "moon", connected = connected)
        vm.await<GlobalSearchUiState.Offline>()

        connected.value = true

        vm.awaitFinished("moon")
        assertEquals(1, calls.get())
    }

    @Test
    fun `a connection check without an answer counts as offline until it answers`() = runTest {
        val check = MutableSharedFlow<Boolean>(replay = 1)
        val seen = mutableListOf<Pair<Boolean, Long>>()
        backgroundScope.launch { check.offlineUntilAnswered().collect { seen += it to currentTime } }

        testScheduler.advanceTimeBy(5_000)
        runCurrent()
        assertEquals(listOf(false to 2_000L), seen)

        check.emit(true)
        runCurrent()
        assertEquals(listOf(true), seen.drop(1).map { it.first })
    }

    @Test
    fun `a connection check that answers in time is passed on at once`() = runTest {
        assertEquals(listOf(true), flowOf(true).offlineUntilAnswered().toList())
        assertEquals(0, currentTime)
    }
}
