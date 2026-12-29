package com.programmersbox.kmpuiviews.domain

import ca.gosyer.appdirs.AppDirs
import com.programmersbox.favoritesdatabase.DbModel
import com.programmersbox.jsextensionloader.ExtensionDiscovery
import com.programmersbox.jsextensionloader.HostBridge
import com.programmersbox.jsextensionloader.JSExtensionLoader
import com.programmersbox.jsextensionloader.JsExtensionImporter
import com.programmersbox.jsextensionloader.JsExtensionRepository
import com.programmersbox.kmpextensionloader.SourceLoader
import com.programmersbox.kmpmodels.SourceRepository
import com.programmersbox.kmpuiviews.repository.JsExtensionSourceBridge
import com.programmersbox.kmpuiviews.telemetry.TelemetrySourceNamer
import com.programmersbox.kmpuiviews.testing.FakeApiService
import com.programmersbox.kmpuiviews.testing.FakeCrashReporter
import com.programmersbox.kmpuiviews.testing.FakeExceptionDao
import com.programmersbox.kmpuiviews.testing.FakeUpdateCheckReportStore
import com.programmersbox.kmpuiviews.testing.createTestItemDatabase
import com.programmersbox.kmpuiviews.testing.register
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

/** An update check in a process that no screen started: only what the application does at its start has run. */
class SavedScriptUpdateCheckTest {
    private val root = kotlin.io.path.createTempDirectory("saved-script-check").toFile()
    private val saved = File(root, "saved").apply { mkdirs() }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val database = createTestItemDatabase()
    private val sources = SourceRepository()
    private val repository = JsExtensionRepository()
    private val packageLoads = AtomicInteger()

    /** Holds the saved scripts back until it is open. */
    private val gate = CountDownLatch(1)

    private val importer = JsExtensionImporter(
        discovery = ExtensionDiscovery(
            extensionsDir = { gate.await(); saved },
            bundledResourcesDir = "none",
            client = HttpClient(MockEngine { error("unused") }),
            classLoader = null,
        ),
        loader = JSExtensionLoader(object : HostBridge {
            override suspend fun httpGet(url: String, headersJson: String) = ""
        }),
        repository = repository,
    )

    private val checker = MediaUpdateChecker(
        dao = database.itemDao(),
        sourceRepository = sources,
        sourceLoader = SourceLoader(
            extensionsDir = { packageLoads.incrementAndGet(); File(root, "packages").apply { mkdirs() } },
            sourceType = "test",
            sourceRepository = sources,
            appDirs = AppDirs {
                appName = "SavedScriptUpdateCheckTest"
                appAuthor = "jakepurple13"
            },
        ),
        exceptionDao = FakeExceptionDao(),
        reportStore = FakeUpdateCheckReportStore(),
        crashReporter = FakeCrashReporter(),
        sourceNamer = TelemetrySourceNamer(sources, database.itemDao()),
        jsExtensionImporter = importer,
        jsExtensionSourceBridge = JsExtensionSourceBridge(repository, sources, scope),
    )

    @AfterTest
    fun tearDown() {
        gate.countDown()
        repository.extensions.value.forEach { repository.unload(it.manifest.id) }
        scope.cancel()
        database.close()
        root.deleteRecursively()
    }

    private fun saveScript(name: String) = File(saved, "$name.js").writeText(
        """
        // name: $name
        // version: 1.0.0
        function getPopularRequest(page) { return { url: "https://example.com", headers: {} }; }
        function getPopularParse(page, body) { return []; }
        function getLatestRequest(page) { return { url: "https://example.com", headers: {} }; }
        function getLatestParse(page, body) { return [{ title: "Title", url: "$name/1", imageUrl: null }]; }
        function searchRequest(query, page) { return { url: "https://example.com", headers: {} }; }
        function searchParse(query, page, body) { return []; }
        function getDetailRequest(url) { return { url: url, headers: {} }; }
        function getDetailParse(url, body) {
            return { title: "Title", url: url, imageUrl: null, description: null, genres: [], chapters: [{ name: "1", url: url + "/1", uploaded: "" }] };
        }
        function getContentRequest(url) { return { url: url, headers: {} }; }
        function getContentParse(url, body) { return { urls: [], headers: {} }; }
        """.trimIndent()
    )

    private suspend fun favorite(source: String) = database.itemDao().insertFavorite(
        DbModel(title = "Title", description = "", url = "$source/1", imageUrl = "", source = source)
    )

    private suspend fun check() = checker.getFavoritesThatNeedUpdates(
        checkAll = true,
        putMetric = { _, _ -> },
        setProgress = { _, _, _ -> },
    ).updates.map { it.dbModel.source }.sorted()

    private fun packageSource() = FakeApiService("Package", recentUrls = listOf("Package/1"), onItemInfo = { infoModel(it.url, chapters = 1) })

    @Test
    fun `the check waits for the saved scripts when packages are there already`() = runBlocking {
        saveScript("Script")
        sources.register(packageSource())
        sources.markLoaded()
        favorite("Package")
        favorite("Script")

        val result = async(Dispatchers.Default) { check() }
        scope.launch { importer.loadInstalled() }
        gate.countDown()

        assertEquals(listOf("Package", "Script"), result.await())
        // They were there, so they aren't loaded again
        assertEquals(0, packageLoads.get())
    }

    @Test
    fun `the check waits for the packages when a saved script is there already`() = runBlocking {
        saveScript("Script")
        favorite("Script")
        gate.countDown()
        importer.loadInstalled()
        sources.sources.first { it.isNotEmpty() }

        assertEquals(listOf("Script"), check())

        assertEquals(1, packageLoads.get())
        assertTrue(sources.hasLoaded.value)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `scripts that never finish loading don't block the check`() = runTest {
        sources.register(packageSource())
        sources.markLoaded()
        favorite("Package")

        assertEquals(listOf("Package"), check())

        assertEquals(45.seconds.inWholeMilliseconds, currentTime)
    }

    @Test
    fun `a broken saved script doesn't keep the others from being checked`() = runBlocking {
        File(saved, "a-broken.js").writeText("nope")
        saveScript("Script")
        favorite("Script")
        gate.countDown()
        scope.launch { importer.loadInstalled() }

        assertEquals(listOf("Script"), check())
    }
}
