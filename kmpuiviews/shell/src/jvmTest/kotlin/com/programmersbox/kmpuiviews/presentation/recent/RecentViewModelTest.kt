package com.programmersbox.kmpuiviews.presentation.recent

import androidx.compose.runtime.snapshots.Snapshot
import androidx.lifecycle.ViewModelStore
import com.programmersbox.favoritesdatabase.ItemDatabase
import com.programmersbox.kmpmodels.KmpApiService
import com.programmersbox.kmpmodels.KmpItemModel
import com.programmersbox.kmpmodels.KmpSourceInformation
import com.programmersbox.kmpmodels.SecondList
import com.programmersbox.kmpmodels.SourceRepository
import com.programmersbox.kmpuiviews.SystemAlerter
import com.programmersbox.kmpuiviews.domain.AppUpdateCheck
import com.programmersbox.kmpuiviews.domain.AppUpdateRepository
import com.programmersbox.kmpuiviews.repository.CurrentSourceRepository
import com.programmersbox.kmpuiviews.repository.FavoritesRepository
import com.programmersbox.kmpuiviews.repository.SetupRepository
import com.programmersbox.kmpuiviews.testing.FakeAnalytics
import com.programmersbox.kmpuiviews.testing.FakeApiService
import com.programmersbox.kmpuiviews.testing.FakeAuthManager
import com.programmersbox.kmpuiviews.testing.FakeCrashReporter
import com.programmersbox.kmpuiviews.testing.FakeExceptionDao
import com.programmersbox.kmpuiviews.testing.clearAndJoin
import com.programmersbox.kmpuiviews.testing.createTestDataStoreHandling
import com.programmersbox.kmpuiviews.testing.createTestItemDatabase
import com.programmersbox.kmpuiviews.testing.createTestNewSettingsHandling
import com.programmersbox.kmpuiviews.testing.register
import com.programmersbox.sharedcomponents.notifier.DefaultInAppNotifier
import com.programmersbox.telemetry.Buckets
import com.programmersbox.telemetry.events.Search
import com.programmersbox.telemetry.events.SourceError
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.newSingleThreadContext
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotSame
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class RecentViewModelTest {

    private val viewModelStore = ViewModelStore()
    private val analytics = FakeAnalytics()
    private val crashReporter = FakeCrashReporter()
    private val exceptionDao = FakeExceptionDao()
    private val sourceRepository = SourceRepository()
    private val currentSourceRepository = CurrentSourceRepository()
    private val notifierScope = CoroutineScope(SupervisorJob() + Dispatchers.Default.limitedParallelism(1))
    private val notifier = DefaultInAppNotifier(notifierScope)
    private lateinit var database: ItemDatabase

    // One thread plays the UI thread, as in the app: the ViewModel writes snapshot state on Main and the test reads it there
    @OptIn(DelicateCoroutinesApi::class, ExperimentalCoroutinesApi::class)
    private val mainThread = newSingleThreadContext("main")

    @OptIn(ExperimentalCoroutinesApi::class)
    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(mainThread)
        database = createTestItemDatabase()
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @AfterTest
    fun tearDown() {
        viewModelStore.clearAndJoin()
        notifierScope.cancel()
        Dispatchers.resetMain()
        mainThread.close()
        database.close()
    }

    private fun onMain(block: suspend CoroutineScope.() -> Unit) = runBlocking { withContext(Dispatchers.Main, block) }

    // Sources and Room answer on real dispatchers, so poll with real time. The app sends an apply notification every frame.
    private suspend fun awaitCondition(condition: () -> Boolean) {
        withTimeout(5_000) {
            while (true) {
                Snapshot.sendApplyNotifications()
                if (condition()) break
                delay(10)
            }
        }
    }

    private fun viewModel() = RecentViewModel(
        dao = database.itemDao(),
        sourceRepository = sourceRepository,
        currentSourceRepository = currentSourceRepository,
        settings = createTestNewSettingsHandling(),
        favoritesRepository = FavoritesRepository(
            dao = database.itemDao(),
            systemAlerter = SystemAlerter(),
            authManager = FakeAuthManager(),
            sourceRepository = sourceRepository,
            analytics = analytics,
        ),
        exceptionDao = exceptionDao,
        notifier = notifier,
        crashReporter = crashReporter,
        analytics = analytics,
    ).also { viewModelStore.put("vm", it) }

    private fun source(
        name: String,
        secondList: SecondList = SecondList.Popular,
        recentGate: CompletableDeferred<Unit>? = null,
        allError: Throwable? = null,
        onSearch: suspend (String) -> List<String> = { emptyList() },
    ) = FakeApiService(
        serviceName = name,
        recentUrls = listOf("$name/recent"),
        allUrls = listOf("$name/all"),
        allError = allError,
        secondList = secondList,
        recentGate = recentGate,
        onSearch = onSearch,
    ).also { sourceRepository.register(it) }

    private fun RecentViewModel.urls() = feed.items.map { it.url }

    private suspend fun RecentViewModel.show(source: KmpApiService, vararg urls: String) {
        currentSourceRepository.emit(source)
        awaitCondition { currentSource === source && urls() == urls.toList() && !feed.isRefreshing }
    }

    private suspend fun RecentViewModel.select(list: BrowseList, vararg urls: String) {
        selectList(list)
        awaitCondition { urls() == urls.toList() && !feed.isRefreshing }
    }

    @Test
    fun opensOnRecent() = onMain {
        val a = source("A")
        val vm = viewModel()
        vm.show(a, "A/recent")

        assertEquals(BrowseList.Recent, vm.selectedList)
        assertEquals(BrowseList.Recent, vm.visibleList)
        assertEquals(SecondList.Popular, vm.secondList)
        assertEquals(1, a.recentCalls.get())
        assertEquals(0, a.allCalls.get())
    }

    @Test
    fun sourcesLoadedFollowsTheRepository() = onMain {
        val vm = viewModel()
        assertFalse(vm.sourcesLoaded)

        sourceRepository.markLoaded()

        awaitCondition { vm.sourcesLoaded }
    }

    private fun RecentViewModel.content() = browseContent(sourcesLoaded, sources.isNotEmpty(), feed.items.isNotEmpty())

    /** What Browse shows from now until [condition], looked at after each turn of the main thread. */
    private suspend fun RecentViewModel.contentUntil(condition: () -> Boolean): Set<BrowseContent> {
        val seen = mutableSetOf(content())
        withTimeout(5_000) {
            while (!condition()) {
                yield()
                seen += content()
            }
        }
        return seen
    }

    @Test
    fun installedSourcesNeverLookEmptyWhenLoadedBeforehand() = onMain {
        sourceRepository.setSources(listOf(KmpSourceInformation(FakeApiService("A"), "A", null, "A")))
        val vm = viewModel()

        assertEquals(setOf(BrowseContent.Loading), vm.contentUntil { vm.sourcesLoaded && vm.sources.isNotEmpty() })
    }

    @Test
    fun installedSourcesNeverLookEmptyWhenLoadedLater() = onMain {
        val early = KmpSourceInformation(FakeApiService("Early"), "Early", null, "Early")
        sourceRepository.addSource(early)
        val vm = viewModel()
        awaitCondition { vm.sources.isNotEmpty() }
        // From here the ViewModel holds an empty list from before the load
        sourceRepository.removeSource(early)
        awaitCondition { vm.sources.isEmpty() }
        assertEquals(BrowseContent.Loading, vm.content())

        sourceRepository.setSources(listOf(KmpSourceInformation(FakeApiService("A"), "A", null, "A")))

        assertEquals(setOf(BrowseContent.Loading), vm.contentUntil { vm.sourcesLoaded && vm.sources.isNotEmpty() })
    }

    @Test
    fun onlyASourceThatDoesNotWorkIsEmpty() = onMain {
        val untrusted = object : KmpApiService by FakeApiService("A") {
            override val notWorking = true
        }
        sourceRepository.setSources(listOf(KmpSourceInformation(untrusted, "A", null, "A")))
        val vm = viewModel()

        awaitCondition { vm.content() == BrowseContent.Empty }
    }

    @Test
    fun aLoadThatFindsNothingIsEmpty() = onMain {
        sourceRepository.setSources(emptyList())
        val vm = viewModel()

        awaitCondition { vm.content() == BrowseContent.Empty }
    }

    @Test
    fun secondListLoadsOnFirstOpenOnly() = onMain {
        val a = source("A")
        val vm = viewModel()
        vm.show(a, "A/recent")

        vm.select(BrowseList.Second, "A/all")
        vm.select(BrowseList.Recent, "A/recent")
        vm.select(BrowseList.Second, "A/all")

        assertEquals(1, a.allCalls.get())
        assertEquals(1, a.recentCalls.get())
    }

    @Test
    fun feedsPageSeparately() = onMain {
        val a = source("A")
        val vm = viewModel()
        vm.show(a, "A/recent")
        vm.select(BrowseList.Second, "A/all")

        vm.feed.loadMore()
        awaitCondition { a.allCalls.get() == 2 && !vm.feed.isRefreshing }

        vm.select(BrowseList.Recent, "A/recent")
        assertEquals(1, a.recentCalls.get())
    }

    @Test
    fun switchingBackKeepsGridState() = onMain {
        val a = source("A")
        val vm = viewModel()
        vm.show(a, "A/recent")
        val recentGrid = vm.feed.gridState

        vm.select(BrowseList.Second, "A/all")
        assertNotSame(recentGrid, vm.feed.gridState)
        vm.select(BrowseList.Recent, "A/recent")

        assertSame(recentGrid, vm.feed.gridState)
    }

    @Test
    fun choiceCarriesToNextSource() = onMain {
        val a = source("A")
        val b = source("B")
        val vm = viewModel()
        vm.show(a, "A/recent")
        vm.select(BrowseList.Second, "A/all")

        vm.show(b, "B/all")

        assertEquals(BrowseList.Second, vm.visibleList)
        assertEquals(1, b.allCalls.get())
        assertEquals(0, b.recentCalls.get())
    }

    @Test
    fun sameAsRecentSourceKeepsChoiceForNextSource() = onMain {
        val a = source("A")
        val same = source("Same", secondList = SecondList.SameAsRecent)
        val b = source("B")
        val vm = viewModel()
        vm.show(a, "A/recent")
        vm.select(BrowseList.Second, "A/all")

        vm.show(same, "Same/recent")
        assertEquals(BrowseList.Recent, vm.visibleList)
        assertEquals(0, same.allCalls.get())

        vm.show(b, "B/all")
        assertEquals(BrowseList.Second, vm.visibleList)
    }

    @Test
    fun lateResultFromOldSourceIsDropped() = onMain {
        val gate = CompletableDeferred<Unit>()
        val a = source("A", recentGate = gate)
        val b = source("B")
        val vm = viewModel()
        currentSourceRepository.emit(a)
        awaitCondition { a.recentCalls.get() == 1 }

        currentSourceRepository.emit(b)
        awaitCondition { vm.currentSource === b }
        gate.complete(Unit)
        awaitCondition { vm.feed.items.isNotEmpty() && !vm.feed.isRefreshing }

        assertEquals(listOf("B/recent"), vm.urls())
    }

    @Test
    fun removingLastSourceClearsBrowse() = onMain {
        val a = FakeApiService("A", recentUrls = listOf("A/recent"))
        sourceRepository.setSources(listOf(KmpSourceInformation(a, "A", null, "A")))
        val vm = viewModel()
        vm.show(a, "A/recent")
        vm.searchText = "x"

        // CurrentSourceRepository still holds the removed source
        sourceRepository.setSources(emptyList())
        awaitCondition { vm.currentSource == null && vm.sourcesLoaded }

        assertTrue(vm.feed.items.isEmpty())
        assertFalse(vm.feed.isRefreshing)
        assertNull(vm.secondList)
        assertEquals("", vm.searchText)
    }

    private fun setupRepository(): SetupRepository {
        val dataStore = createTestDataStoreHandling()
        return SetupRepository(
            sourceRepository = sourceRepository,
            itemDao = database.itemDao(),
            dataStoreHandling = dataStore,
            appUpdateRepository = AppUpdateRepository(
                appUpdateCheck = AppUpdateCheck(),
                dataStoreHandling = dataStore,
                installedVersion = { "33.1.0" },
                fetch = { null },
            ),
            currentSourceRepository = currentSourceRepository,
        )
    }

    @Test
    fun replacingTheOnlySourceKeepsTheChoice() = onMain {
        fun installed(service: KmpApiService) = listOf(KmpSourceInformation(service, service.serviceName, null, service.serviceName))
        val a = FakeApiService("A", recentUrls = listOf("A/recent"), allUrls = listOf("A/all"))
        val b = FakeApiService("B", recentUrls = listOf("B/recent"), allUrls = listOf("B/all"))
        val setupJob = SupervisorJob()
        setupRepository().setup(CoroutineScope(setupJob + Dispatchers.Default))
        val vm = viewModel()

        sourceRepository.setSources(installed(a))
        awaitCondition { vm.currentSource === a && vm.urls() == listOf("A/recent") }
        vm.select(BrowseList.Second, "A/all")

        sourceRepository.setSources(emptyList())
        awaitCondition { currentSourceRepository.asFlow().value == null && vm.currentSource == null && vm.content() == BrowseContent.Empty }
        assertTrue(BrowseList.entries.all { vm.feedOf(it).items.isEmpty() })

        sourceRepository.setSources(installed(b))
        awaitCondition { vm.currentSource === b && vm.urls() == listOf("B/all") && !vm.feed.isRefreshing }
        assertEquals(BrowseList.Second, vm.visibleList)
        assertEquals(1, b.allCalls.get())
        assertEquals(0, b.recentCalls.get())
        setupJob.cancelAndJoin()
    }

    // The ViewModel also retries when the network status arrives, so the number of failed loads is not fixed
    @Test
    fun failedSecondListLogsAll() = onMain {
        val a = source("A", allError = IllegalStateException("down"))
        val vm = viewModel()
        vm.show(a, "A/recent")

        vm.selectList(BrowseList.Second)
        awaitCondition { notifier.banners.value.isNotEmpty() && !vm.feed.isRefreshing }

        assertTrue(vm.feed.lastLoadFailed)
        val errors = analytics.events.filterIsInstance<SourceError>()
        assertEquals(setOf(SourceError("A", SourceError.ALL, "IllegalStateException")), errors.toSet())
        assertEquals("down", crashReporter.exceptions.first().message)
        assertTrue(exceptionDao.insertedExceptions.isNotEmpty())

        val calls = a.allCalls.get()
        vm.feed.reset()
        awaitCondition { a.allCalls.get() > calls }
        assertEquals(1, a.recentCalls.get())
    }

    @Test
    fun retryReloadsTheFailedSource() = onMain {
        val a = source("A", allError = IllegalStateException("down"))
        val vm = viewModel()
        vm.show(a, "A/recent")
        vm.selectList(BrowseList.Second)
        awaitCondition { notifier.banners.value.isNotEmpty() && !vm.feed.isRefreshing }

        val calls = a.allCalls.get()
        notifier.performAction(notifier.banners.value.first().id)

        awaitCondition { a.allCalls.get() > calls }
    }

    @Test
    fun retryDoesNothingAfterTheSourceChanged() = onMain {
        val a = source("A", allError = IllegalStateException("down"))
        val b = source("B")
        val vm = viewModel()
        vm.show(a, "A/recent")
        vm.selectList(BrowseList.Second)
        awaitCondition { notifier.banners.value.isNotEmpty() && !vm.feed.isRefreshing }
        vm.show(b, "B/all")

        notifier.performAction(notifier.banners.value.first().id)

        // A reset clears the feed right away, on this thread
        assertFalse(vm.feed.isRefreshing)
        assertEquals(listOf("B/all"), vm.urls())
        assertEquals(1, b.allCalls.get())
    }

    @Test
    fun searchUsesCurrentSource() = onMain {
        val a = source("A", onSearch = { listOf("wrong") })
        val b = source("B", onSearch = { listOf("$it result") })
        val vm = viewModel()
        vm.show(a, "A/recent")
        vm.show(b, "B/recent")

        vm.searchText = "x"
        vm.search()
        awaitCondition { vm.searchResults.isNotEmpty() }

        assertEquals(listOf("x result"), vm.searchResults.map { it.title })
        assertFalse(vm.isSearching)
        awaitCondition { analytics.events.isNotEmpty() }
        assertEquals(Search(Search.SOURCE, sourceCount = 1, resultCount = Buckets.count(1)), analytics.events.single())
    }

    @Test
    fun blankSearchDoesNothing() = onMain {
        val a = source("A", onSearch = { listOf("found") })
        val vm = viewModel()
        vm.show(a, "A/recent")

        vm.searchText = "  "
        vm.search()

        // A search sets this right away
        assertFalse(vm.isSearching)
        repeat(10) { yield() }
        assertTrue(vm.searchResults.isEmpty())
        assertTrue(analytics.events.none { it is Search })
    }

    @Test
    fun lateSearchResultFromOldSourceIsDropped() = onMain {
        val gate = CompletableDeferred<Unit>()
        val finished = CompletableDeferred<Unit>()
        val fake = source("A")
        val a = object : KmpApiService by fake {
            override fun searchSourceList(
                searchText: CharSequence,
                page: Int,
                list: List<KmpItemModel>,
            ): Flow<List<KmpItemModel>> = StubbornFlow(gate) { list }.onCompletion { finished.complete(Unit) }
        }
        val b = source("B")
        val vm = viewModel()
        vm.show(a, "A/recent")
        vm.searchText = "x"
        vm.search()

        vm.show(b, "B/recent")
        gate.complete(Unit)
        withTimeout(5_000) { finished.await() }

        assertTrue(vm.searchResults.isEmpty())
        assertTrue(analytics.events.none { it is Search })
    }

    @Test
    fun changingSourceClearsSearch() = onMain {
        val a = source("A", onSearch = { listOf("found") })
        val b = source("B", onSearch = { CompletableDeferred<List<String>>().await() })
        val c = source("C")
        val vm = viewModel()
        vm.show(a, "A/recent")
        vm.searchText = "x"
        vm.search()
        awaitCondition { vm.searchResults.isNotEmpty() }

        vm.show(b, "B/recent")
        assertEquals("", vm.searchText)
        assertTrue(vm.searchResults.isEmpty())

        // Also while a search is still running
        vm.searchText = "y"
        vm.search()
        awaitCondition { vm.isSearching }
        vm.show(c, "C/recent")
        assertFalse(vm.isSearching)
    }
}
