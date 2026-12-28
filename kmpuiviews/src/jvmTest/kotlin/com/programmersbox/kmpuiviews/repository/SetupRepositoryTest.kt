package com.programmersbox.kmpuiviews.repository

import com.programmersbox.favoritesdatabase.ItemDatabase
import com.programmersbox.telemetry.events.SourceSelected
import com.programmersbox.telemetry.AnalyticsEvent
import com.programmersbox.kmpuiviews.testing.FakeAnalytics
import com.programmersbox.kmpmodels.ExampleService
import com.programmersbox.kmpmodels.KmpApiService
import com.programmersbox.kmpmodels.KmpApiServicesCatalog
import com.programmersbox.kmpmodels.KmpSourceInformation
import com.programmersbox.kmpmodels.SourceRepository
import com.programmersbox.kmpuiviews.domain.AppUpdate
import com.programmersbox.kmpuiviews.domain.AppUpdateCheck
import com.programmersbox.kmpuiviews.domain.AppUpdateRepository
import com.programmersbox.datastore.DataStoreHandling
import com.programmersbox.kmpuiviews.testing.FakeApiService
import com.programmersbox.kmpuiviews.testing.createTestDataStoreHandling
import com.programmersbox.kmpuiviews.testing.createTestItemDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SetupRepositoryTest {

    private lateinit var database: ItemDatabase
    private lateinit var job: Job

    // Room's Flow and the DataStore Flow both emit on real dispatchers, not the test
    // dispatcher's virtual clock, so wait for them with real time instead of runTest's
    // built-in time control (see FavoriteViewModelTest.awaitCondition for the same issue).
    private suspend fun awaitCondition(condition: suspend () -> Boolean) {
        withContext(Dispatchers.Default.limitedParallelism(1)) {
            withTimeout(10_000) {
                while (!condition()) delay(10)
            }
        }
    }

    private fun sourceInformation(name: String, packageName: String = "com.$name") = KmpSourceInformation(
        apiService = ExampleService(),
        name = name,
        icon = null,
        packageName = packageName,
    )

    private fun setupRepository(
        sourceRepository: SourceRepository = SourceRepository(),
        dataStoreHandling: com.programmersbox.datastore.DataStoreHandling = createTestDataStoreHandling(),
        appUpdateRepository: AppUpdateRepository = AppUpdateRepository(
            appUpdateCheck = AppUpdateCheck(),
            dataStoreHandling = dataStoreHandling,
            installedVersion = { "33.1.0" },
            fetch = { null },
        ),
        currentSourceRepository: CurrentSourceRepository = CurrentSourceRepository(),
    ) = SetupRepository(
        sourceRepository = sourceRepository,
        itemDao = database.itemDao(),
        dataStoreHandling = dataStoreHandling,
        appUpdateRepository = appUpdateRepository,
        currentSourceRepository = currentSourceRepository,
        analytics = analytics,
    )

    private val analytics = FakeAnalytics()

    @AfterTest
    fun tearDown() {
        // A write that is still going would find the database closed, and fail the next test
        runBlocking { job.cancelAndJoin() }
        database.close()
    }

    @Test fun `setup writes each source's order into ItemDao`() = runTest {
        database = createTestItemDatabase()
        job = Job()
        val scope = CoroutineScope(job)
        val sourceRepository = SourceRepository()
        val repository = setupRepository(sourceRepository = sourceRepository)

        repository.setup(scope)
        sourceRepository.setSources(
            listOf(
                sourceInformation("First"),
                sourceInformation("Second"),
            )
        )

        awaitCondition { database.itemDao().getSourceOrderSync().size == 2 }

        val order = database.itemDao().getSourceOrderSync().sortedBy { it.order }
        assertEquals(listOf("com.First", "com.Second"), order.map { it.source })
        assertEquals(listOf(0, 1), order.map { it.order })
    }

    @Test fun `setup re-emitting sources inserts newly seen sources`() = runTest {
        database = createTestItemDatabase()
        job = Job()
        val scope = CoroutineScope(job)
        val sourceRepository = SourceRepository()
        val repository = setupRepository(sourceRepository = sourceRepository)

        repository.setup(scope)
        sourceRepository.setSources(listOf(sourceInformation("First")))
        awaitCondition { database.itemDao().getSourceOrderSync().isNotEmpty() }

        // insertSourceOrder uses OnConflictStrategy.IGNORE, keyed on packageName, so an
        // already-known source's stored order (0, from the first emission) is left untouched,
        // even though it's now second in the list and would otherwise be indexed as 1.
        sourceRepository.setSources(
            listOf(
                sourceInformation("Second"),
                sourceInformation("First"),
            )
        )
        awaitCondition { database.itemDao().getSourceOrderSync().size == 2 }

        val order = database.itemDao().getSourceOrderSync().sortedBy { it.source }
        assertEquals(listOf("com.First", "com.Second"), order.map { it.source })
        assertEquals(listOf(0, 0), order.map { it.order })
    }

    @Test fun `setup picks a source when no current service is set`() = runTest {
        database = createTestItemDatabase()
        job = Job()
        val scope = CoroutineScope(job)
        val sourceRepository = SourceRepository()
        val currentSourceRepository = CurrentSourceRepository()
        val repository = setupRepository(
            sourceRepository = sourceRepository,
            currentSourceRepository = currentSourceRepository,
        )

        repository.setup(scope)
        sourceRepository.setSources(listOf(sourceInformation("First")))

        awaitCondition { currentSourceRepository.asFlow().value != null }

        assertTrue(currentSourceRepository.asFlow().value is ExampleService)
    }

    @Test fun `setup emits the source matching the stored current service name`() = runTest {
        database = createTestItemDatabase()
        job = Job()
        val scope = CoroutineScope(job)
        val sourceRepository = SourceRepository()
        val dataStoreHandling = createTestDataStoreHandling()
        val currentSourceRepository = CurrentSourceRepository()
        val repository = setupRepository(
            sourceRepository = sourceRepository,
            dataStoreHandling = dataStoreHandling,
            currentSourceRepository = currentSourceRepository,
        )

        dataStoreHandling.currentService.set("ExampleService")
        repository.setup(scope)
        sourceRepository.setSources(
            listOf(
                sourceInformation("First"),
                sourceInformation("Second"),
            )
        )

        awaitCondition { currentSourceRepository.asFlow().value != null }

        assertTrue(currentSourceRepository.asFlow().value is ExampleService)
    }

    private fun info(name: String, catalog: KmpApiServicesCatalog? = null, apiService: KmpApiService = FakeApiService(name)) =
        KmpSourceInformation(apiService = apiService, name = name, icon = null, packageName = "com.$name", catalog = catalog)

    private val sources = SourceRepository()
    private val current = CurrentSourceRepository()
    private val currentName get() = current.asFlow().value?.serviceName

    /** Every source order row is written from the same list, so it shows when a list change was seen. */
    private suspend fun awaitOrderOf(name: String) =
        awaitCondition { database.itemDao().getSourceOrderSync().any { it.name == name } }

    private val mihon = object : KmpApiServicesCatalog {
        override fun createSources(): List<KmpApiService> = emptyList()
        override val name = "Mihon"
    }

    /** Names of every source that became current from now on; null when there was none. */
    private fun recordCurrent(): List<String?> = CopyOnWriteArrayList<String?>().also { seen ->
        current.asFlow().onEach { seen += it?.serviceName }.launchIn(CoroutineScope(job + Dispatchers.Unconfined))
    }

    private fun inLanguage(name: String, language: String?, catalog: KmpApiServicesCatalog? = mihon) = info(
        name = name,
        catalog = catalog,
        apiService = object : KmpApiService by FakeApiService(name) {
            override val language = language
        },
    )

    private val placeholder = object : KmpApiService {
        override val baseUrl = ""
        override val serviceName = "Untrusted"
        override val notWorking = true
    }

    private suspend fun setUpWithStored(name: String?, deviceLanguage: String = "en"): DataStoreHandling {
        database = createTestItemDatabase()
        job = Job()
        val dataStore = createTestDataStoreHandling()
        name?.let { dataStore.currentService.set(it) }
        setupRepository(sourceRepository = sources, dataStoreHandling = dataStore, currentSourceRepository = current)
            .setup(CoroutineScope(job), deviceLanguage)
        return dataStore
    }

    @Test fun `a different source replaces the removed stored one, which keeps its stored name`() = runTest {
        val dataStore = setUpWithStored("X")
        sources.setSources(listOf(info("X")))
        awaitCondition { currentName == "X" }

        sources.setSources(emptyList())
        sources.setSources(listOf(info("Y")))

        awaitCondition { currentName == "Y" }
        assertEquals("X", dataStore.currentService.getOrNull())
    }

    @Test fun `a missing stored source emits nothing before the first load finished`() = runTest {
        setUpWithStored("X")

        sources.addSource(info("Js"))
        awaitOrderOf("Js")
        withContext(Dispatchers.Default) { delay(100) }
        assertNull(currentName)

        sources.markLoaded()
        awaitCondition { currentName == "Js" }
    }

    @Test fun `the stored source becomes current again when it returns`() = runTest {
        setUpWithStored("X")
        sources.setSources(listOf(info("Y")))
        awaitCondition { currentName == "Y" }

        sources.setSources(listOf(info("X"), info("Y")))

        awaitCondition { currentName == "X" }
    }

    @Test fun `the fallback stays when other sources are added`() = runTest {
        setUpWithStored("X")
        sources.setSources(listOf(info("Y")))
        awaitCondition { currentName == "Y" }
        val seen = recordCurrent()

        // A new pick would take the first one
        sources.setSources(List(50) { info("Other$it") } + info("Y"))
        awaitOrderOf("Other49")
        withContext(Dispatchers.Default) { delay(100) }

        assertEquals(setOf<String?>("Y"), seen.toSet())
    }

    @Test fun `the fallback can be a source from a catalog, but not a placeholder`() = runTest {
        setUpWithStored("X")

        sources.setSources(List(50) { info("Untrusted$it", mihon, placeholder) } + info("Y", mihon))

        awaitCondition { currentName != null }
        assertEquals("Y", currentName)
    }

    @Test fun `the first extension after a fresh install becomes current and stays when others are added`() = runTest {
        val dataStore = setUpWithStored(null)
        sources.setSources(emptyList())
        withContext(Dispatchers.Default) { delay(100) }

        sources.setSources(listOf(info("Y", mihon)))
        awaitCondition { currentName == "Y" }
        val seen = recordCurrent()

        // Sources without a catalog would win a new pick
        sources.setSources(List(50) { info("Other$it") } + info("Y", mihon))
        awaitOrderOf("Other49")
        withContext(Dispatchers.Default) { delay(100) }

        assertEquals(setOf<String?>("Y"), seen.toSet())
        assertNull(dataStore.currentService.getOrNull())
    }

    @Test fun `without a stored name a source still becomes current before the first load finished`() = runTest {
        setUpWithStored(null)

        sources.addSource(info("Js"))

        awaitCondition { currentName == "Js" }
    }

    @Test fun `the pick is in the device language, also a regional variant of it`() = runTest {
        setUpWithStored(null, deviceLanguage = "pt")

        sources.setSources(listOf(inLanguage("Unknown", null), inLanguage("Arabic", "ar"), inLanguage("Brazilian", "pt-BR")))

        awaitCondition { currentName != null }
        assertEquals("Brazilian", currentName)
    }

    @Test fun `a source for every language counts as the device language`() = runTest {
        setUpWithStored(null)

        sources.setSources(listOf(inLanguage("Arabic", "ar"), inLanguage("Multi", "all"), inLanguage("English", "en")))

        awaitCondition { currentName != null }
        assertEquals("Multi", currentName)
    }

    @Test fun `a source without a catalog comes before the device language`() = runTest {
        setUpWithStored(null)

        sources.setSources(listOf(inLanguage("English", "en"), inLanguage("Js", null, catalog = null)))

        awaitCondition { currentName != null }
        assertEquals("Js", currentName)
    }

    @Test fun `the same sources give the same pick, the first in the list`() = runTest {
        val installed = List(50) { inLanguage("English$it", "en") }
        repeat(2) {
            current.emit(null)
            setUpWithStored(null)
            sources.setSources(installed)
            awaitCondition { currentName != null }
            assertEquals("English0", currentName)
            job.cancelAndJoin()
            database.close()
        }
    }

    @Test fun `only placeholders leave none`() = runTest {
        setUpWithStored(null)
        sources.setSources(listOf(info("Y", mihon)))
        awaitCondition { currentName == "Y" }

        sources.setSources(listOf(info("Untrusted", mihon, placeholder)))

        awaitCondition { currentName != "Y" }
        assertNull(currentName)
    }

    @Test fun `a source set from elsewhere is left when it stops working`() = runTest {
        setUpWithStored(null)
        val y = info("Y")
        val other = info("P")
        sources.setSources(listOf(y, other))
        awaitCondition { currentName == "Y" }
        current.emit(other.apiService)

        val broken = object : KmpApiService by other.apiService {
            override val notWorking = true
        }
        sources.setSources(listOf(y, info("P", apiService = broken)))

        awaitCondition { currentName == "Y" }
    }

    @Test fun `before the first load finished the pick is the same, but only among sources without a catalog`() = runTest {
        setUpWithStored(null)

        sources.addSource(inLanguage("Mihon", "en"))
        awaitOrderOf("Mihon")
        withContext(Dispatchers.Default) { delay(100) }
        assertNull(currentName)

        sources.addSources(listOf(inLanguage("Arabic", "ar", catalog = null), inLanguage("English", "en", catalog = null)))
        awaitCondition { currentName != null }
        assertEquals("English", currentName)
    }

    @Test fun `removing the last source leaves none, and it does not come back with the next install`() = runTest {
        setUpWithStored("X")
        sources.setSources(listOf(info("X")))
        awaitCondition { currentName == "X" }

        sources.setSources(emptyList())
        awaitCondition { current.asFlow().value == null }
        val seen = recordCurrent()
        sources.setSources(listOf(info("Y")))
        awaitCondition { currentName == "Y" }

        assertEquals(listOf(null, "Y"), seen.toList())
    }

    // The Extensions screen makes a source current without storing it
    @Test fun `removing a source set from elsewhere goes back to the stored one`() = runTest {
        setUpWithStored("X")
        sources.setSources(listOf(info("X")))
        awaitCondition { currentName == "X" }
        val other = info("P")
        sources.setSources(listOf(info("X"), other))
        awaitOrderOf("P")
        withContext(Dispatchers.Default) { delay(100) }
        current.emit(other.apiService)

        sources.setSources(listOf(sources.list.first { it.name == "X" }))

        awaitCondition { currentName == "X" }
    }

    @Test fun `source_selected fires on a change, not for the stored source at startup`() = runTest {
        database = createTestItemDatabase()
        job = Job()
        val dataStore = createTestDataStoreHandling()
        dataStore.currentService.set("Stored")
        setupRepository(dataStoreHandling = dataStore).setup(CoroutineScope(job))
        awaitCondition { true }
        dataStore.currentService.set("Picked")
        awaitCondition { analytics.events.isNotEmpty() }

        assertEquals<List<AnalyticsEvent>>(listOf(SourceSelected("Picked", "")), analytics.events)
    }

    @Test fun `first source pick on a fresh install is logged`() = runTest {
        database = createTestItemDatabase()
        job = Job()
        val dataStore = createTestDataStoreHandling()
        setupRepository(dataStoreHandling = dataStore).setup(CoroutineScope(job))
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { kotlinx.coroutines.delay(300) }
        dataStore.currentService.set("First")
        awaitCondition { analytics.events.isNotEmpty() }

        assertEquals<List<AnalyticsEvent>>(listOf(SourceSelected("First", "")), analytics.events)
    }

    @Test fun setupFillsOfferedUpdate() = runTest {
        database = createTestItemDatabase()
        job = Job()
        val dataStore = createTestDataStoreHandling()
        val appUpdateCheck = AppUpdateCheck()
        val appUpdateRepository = AppUpdateRepository(
            appUpdateCheck = appUpdateCheck,
            dataStoreHandling = dataStore,
            installedVersion = { "33.1.0" },
            fetch = {
                AppUpdate.AppUpdates(
                    updateVersion = null, updateRealVersion = "34.0.0", updateUrl = "https://example.com/",
                    mangaFile = "manga.apk", animeFile = null, novelFile = null, animetvFile = null,
                    otakumanagerFile = null, mangaNoFirebaseFile = null, animeNoFirebaseFile = null,
                    novelNoFirebaseFile = null, animetvNoFirebaseFile = null, mangaNoCloudFile = null,
                    animeNoCloudFile = null, novelNoCloudFile = null, animetvNoCloudFile = null,
                )
            },
        )
        setupRepository(dataStoreHandling = dataStore, appUpdateRepository = appUpdateRepository)
            .setup(CoroutineScope(job))

        awaitCondition { appUpdateRepository.offered.value != null }

        assertEquals("34.0.0", appUpdateRepository.offered.value?.updateRealVersion)
        assertEquals("34.0.0", appUpdateCheck.updateAppCheck.value?.updateRealVersion)
    }
}
