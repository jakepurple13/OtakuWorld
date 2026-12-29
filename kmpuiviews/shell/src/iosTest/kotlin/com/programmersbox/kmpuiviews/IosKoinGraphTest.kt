package com.programmersbox.kmpuiviews

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStore
import com.programmersbox.datastore.IosPaths
import com.programmersbox.favoritesdatabase.DbModel
import com.programmersbox.favoritesdatabase.ListDao
import com.programmersbox.jsextensionloader.JsExtensionImporter
import com.programmersbox.jsextensionloader.JsExtensionRepository
import com.programmersbox.kmpextensionloader.SourceLoader
import com.programmersbox.kmpmodels.KmpChapterModel
import com.programmersbox.kmpmodels.KmpInfoModel
import com.programmersbox.kmpmodels.KmpItemModel
import com.programmersbox.kmpmodels.SourceRepository
import com.programmersbox.kmpuiviews.domain.AppUpdate
import com.programmersbox.kmpuiviews.domain.AppUpdateRepository
import com.programmersbox.kmpuiviews.presentation.Screen
import com.programmersbox.kmpuiviews.presentation.details.DetailsViewModel
import com.programmersbox.kmpuiviews.presentation.dictionary.DictionaryDetailViewModel
import com.programmersbox.kmpuiviews.presentation.dictionary.DictionaryFormViewModel
import com.programmersbox.kmpuiviews.presentation.globalsearch.GlobalSearchViewModel
import com.programmersbox.kmpuiviews.presentation.globalsearch.SourceSearchViewModel
import com.programmersbox.kmpuiviews.presentation.navactions.NavigationActions
import com.programmersbox.kmpuiviews.presentation.notes.DetailsNotesViewModel
import com.programmersbox.kmpuiviews.presentation.notes.NoteDetailViewModel
import com.programmersbox.kmpuiviews.presentation.releasenotes.ReleaseNotesDetailViewModel
import com.programmersbox.kmpuiviews.presentation.releasenotes.update.AppUpdateViewModel
import com.programmersbox.kmpuiviews.presentation.settings.lists.OtakuCustomListViewModel
import com.programmersbox.kmpuiviews.presentation.settings.lists.imports.ImportFullListViewModel
import com.programmersbox.kmpuiviews.presentation.settings.lists.imports.ImportListViewModel
import com.programmersbox.kmpuiviews.releasenotes.ReleaseNotesBuildInfo
import com.programmersbox.kmpuiviews.releasenotes.ReleaseNotesRepository
import com.programmersbox.kmpuiviews.repository.BackgroundWorkHandler
import com.programmersbox.kmpuiviews.repository.PrereleaseRepository
import com.programmersbox.kmpuiviews.repository.SourceInfoRepository
import com.programmersbox.kmpuiviews.repository.WorkRepository
import com.programmersbox.kmpuiviews.utils.AppConfig
import com.programmersbox.kmpuiviews.utils.ComponentState
import com.programmersbox.kmpuiviews.utils.bindsPlatformGenericInfo
import com.programmersbox.sharedcomponents.backup.ItemResult
import com.programmersbox.sharedcomponents.notifier.BannerKind
import com.programmersbox.sharedcomponents.notifier.InAppNotifier
import com.programmersbox.supabaseintegration.Res
import com.programmersbox.supabaseintegration.supabase_logo_icon
import io.github.vinceglb.filekit.PlatformFile
import io.kamel.image.config.detectedKamelConfig
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.respondError
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.koin.core.Koin
import org.koin.core.annotation.KoinInternalApi
import org.koin.core.definition.BeanDefinition
import org.koin.core.parameter.ParametersHolder
import org.koin.core.parameter.parametersOf
import org.koin.dsl.module
import platform.Foundation.NSDate
import platform.Foundation.NSFileManager
import platform.Foundation.NSRunLoop
import platform.Foundation.NSString
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.dateWithTimeIntervalSinceNow
import platform.Foundation.runUntilDate
import platform.Foundation.writeToFile
import kotlin.reflect.KClass
import kotlin.test.AfterClass
import kotlin.test.AfterTest
import kotlin.test.BeforeClass
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

private class FakeGenericInfo(override val sourceType: String) : PlatformGenericInfo {
    override val apkString: AppUpdate.AppUpdates.() -> String? = { null }

    override suspend fun chapterOnClick(
        model: KmpChapterModel,
        allChapters: List<KmpChapterModel>,
        infoModel: KmpInfoModel,
        navController: NavigationActions,
        seedColor: Int?,
    ) = Unit

    override fun downloadChapter(
        model: KmpChapterModel,
        allChapters: List<KmpChapterModel>,
        infoModel: KmpInfoModel,
        navController: NavigationActions,
    ) = Unit

    @Composable
    override fun ComposeShimmerItem() = Unit

    @ExperimentalFoundationApi
    @Composable
    override fun ItemListView(
        list: List<KmpItemModel>,
        favorites: List<DbModel>,
        listState: LazyGridState,
        onLongPress: (KmpItemModel, ComponentState) -> Unit,
        modifier: Modifier,
        paddingValues: PaddingValues,
        onClick: (KmpItemModel) -> Unit,
    ) = Unit

    @Composable
    override fun ProfileIcon(): String = ""
}

/** What the definitions that take parameters are given. Every other one is resolved without any. */
private val sampleParameters: Map<KClass<*>, () -> ParametersHolder> = mapOf(
    ReleaseNotesDetailViewModel::class to { parametersOf("1.0.0") },
    AppUpdateViewModel::class to { parametersOf(false) },
    GlobalSearchViewModel::class to { parametersOf(Screen.GlobalSearchScreen("Title")) },
    SourceSearchViewModel::class to { parametersOf(Screen.SourceSearchScreen("Source", "Title")) },
    ImportFullListViewModel::class to { parametersOf(Screen.ImportFullListScreen("file:///list.json")) },
    ImportListViewModel::class to { parametersOf(Screen.ImportListScreen("file:///list.json")) },
    DetailsViewModel::class to {
        parametersOf(Screen.DetailsScreen.Details("Title", "", "https://example.com/item", "", "Source"))
    },
    OtakuCustomListViewModel::class to { parametersOf(Screen.CustomListScreen.CustomListItem("uuid")) },
    DetailsNotesViewModel::class to { parametersOf("https://example.com/item", "Title") },
    NoteDetailViewModel::class to { parametersOf("https://example.com/item") },
    DictionaryDetailViewModel::class to { parametersOf(1L) },
    DictionaryFormViewModel::class to { parametersOf(Screen.DictionaryScreen.Form()) },
)

/** Answers the pre-release list, and 404 for everything else. */
private val offline = MockEngine { request ->
    if (request.url.encodedPath.endsWith("/releases")) {
        respond(
            """[{"url":"","prerelease":true,"assets":[],"created_at":"2026-01-01T00:00:00Z",
                "published_at":"2026-01-01T00:00:00Z","name":"1.0"}]""",
            headers = headersOf(HttpHeaders.ContentType, "application/json"),
        )
    } else {
        respondError(HttpStatusCode.NotFound)
    }
}

/** UUID.nameUUIDFromBytes("For Later".toByteArray()) on Java 21. */
private const val FOR_LATER_UUID = "57fe5e8b-37d4-308e-b3cc-3a169c897c7a"

@OptIn(ExperimentalForeignApi::class, KoinInternalApi::class)
class IosKoinGraphTest {
    private val scripts = IosPaths.documents() + "/js_extensions"
    private var app: OtakuIosApp? = null
    private val viewModels = ViewModelStore()

    private fun start(isDebug: Boolean = true, sourceType: String = "none"): OtakuIosApp {
        app?.stop()
        return OtakuIosApp(
            IosAppSetup(
                appName = "TestWorld",
                isDebug = isDebug,
                forLaterName = "For Later",
                logo = Res.drawable.supabase_logo_icon,
                appModule = module {
                    single { FakeGenericInfo(sourceType) }.bindsPlatformGenericInfo()
                    // The real ones with nothing but the network replaced.
                    single { AppUpdateRepository(get(), get(), fetch = { null }, client = HttpClient(offline)) }
                    single { ReleaseNotesRepository(get(), HttpClient(offline)) }
                    single { PrereleaseRepository(offline) }
                    single { OtakuWorldCatalog(sourceType, offline) }
                },
            )
        ).also { app = it }
    }

    @AfterTest
    fun tearDown() {
        // View models still look things up in Koin until Main has run their cancellation.
        viewModels.clear()
        runMain(seconds = 0.1)
        app?.stop()
        NSFileManager.defaultManager.removeItemAtPath(scripts, null)
    }

    /** Main's queue only moves while the run loop runs, so this waits without blocking it. */
    private fun waitUntil(what: String, condition: () -> Boolean) {
        repeat(400) {
            if (condition()) return
            runMain(seconds = 0.05)
        }
        throw AssertionError("Timed out waiting until $what")
    }

    private fun runMain(seconds: Double) =
        NSRunLoop.currentRunLoop.runUntilDate(NSDate.dateWithTimeIntervalSinceNow(seconds))

    private fun writeScript(id: String) {
        val functions = listOf("getPopular", "getLatest", "search", "getDetail", "getContent")
            .flatMap { listOf("${it}Request", "${it}Parse") }
            .joinToString("\n") { "function $it() { return []; }" }
        val script = "// name: Script $id\n// version: 1.2.3\n$functions"
        NSFileManager.defaultManager.createDirectoryAtPath(scripts, true, null, null)
        @Suppress("CAST_NEVER_SUCCEEDS")
        assertTrue((script as NSString).writeToFile("$scripts/$id.js", true, NSUTF8StringEncoding, null))
    }

    private fun OtakuIosApp.definitions(): List<BeanDefinition<*>> =
        koin.instanceRegistry.instances.values.map { it.beanDefinition }.distinct()

    private val BeanDefinition<*>.isViewModel get() = primaryType.simpleName.orEmpty().endsWith("ViewModel")

    private fun OtakuIosApp.resolveAll(definitions: List<BeanDefinition<*>>, check: (BeanDefinition<*>, Any) -> Unit) {
        val failures = definitions.mapNotNull { definition ->
            try {
                val value = koin.get<Any>(definition.primaryType, definition.qualifier, sampleParameters[definition.primaryType])
                check(definition, value)
                null
            } catch (e: Throwable) {
                val root = generateSequence(e) { it.cause }.last()
                "$definition: ${root::class.simpleName}: ${root.message}"
            }
        }
        assertTrue(failures.isEmpty(), "${failures.size} of ${definitions.size} failed:\n${failures.joinToString("\n")}")
    }

    // iosTest/Info.plist gives the test's bundle a version that the build doesn't have.
    @Test
    fun releaseNotesUseTheVersionTheAppReports() {
        assertEquals("99.1.2", currentAppVersion())
        assertEquals(currentAppVersion(), start().koin.get<ReleaseNotesBuildInfo>().version)
    }

    @Test
    fun everyCommonDefinitionResolves() {
        val app = start()
        val definitions = app.definitions().filterNot { it.isViewModel }
        assertTrue(definitions.size > 100, "Only ${definitions.size} definitions were found")

        app.resolveAll(definitions) { definition, value ->
            assertTrue(value !is ViewModel, "$definition is a view model, so everyViewModelResolves has to cover it")
        }
    }

    // Each app adds the screens itself. Without them it builds and starts, and then has nothing to show.
    @Test
    fun startAddsTheScreens() {
        assertTrue(start().koin.instanceRegistry.instances.keys.any { "RecentScreen" in it })
    }

    @Test
    fun everyViewModelResolves() {
        val app = start()
        val definitions = app.definitions().filter { it.isViewModel }
        assertTrue(definitions.size > 40, "Only ${definitions.size} view models were found")

        app.resolveAll(definitions) { definition, value ->
            viewModels.put(definition.toString(), value as ViewModel)
        }
        // What the view models start when they're created runs on Main. A crash there ends the test run.
        runMain(seconds = 2.0)
    }

    @Test
    fun forLaterIdMatchesAndroid() {
        assertEquals(FOR_LATER_UUID, nameUuid("For Later"))
        // Text outside ASCII is hashed as UTF-8. UUID.nameUUIDFromBytes("Für später".toByteArray()) on Java 21.
        assertEquals("824a02b6-8b69-31f0-b189-4cc072396d10", nameUuid("Für später"))
    }

    @Test
    fun forLaterListIsCreatedOnce() {
        fun dao() = app!!.koin.get<ListDao>()
        fun lists() = runBlocking { dao().getAllListsSync() }.map { it.item.uuid to it.item.name }
        fun startAndLoad() {
            start()
            waitUntil("it has loaded") { app!!.koin.get<SourceRepository>().hasLoaded.value }
            runMain(seconds = 0.5)
        }

        // The other tests share this database, so the list may be there already.
        startAndLoad()
        runBlocking { dao().getAllCustomListItemsSync().forEach { dao().removeList(it) } }
        assertEquals(emptyList(), lists())

        start()
        waitUntil("the list exists") { lists().isNotEmpty() }
        startAndLoad()
        assertEquals(FOR_LATER_UUID, AppConfig.forLaterUuid)

        assertEquals(listOf(FOR_LATER_UUID to "For Later"), lists())
    }

    @Test
    fun userScriptIsASourceAfterStart() {
        writeScript("first")
        // A debug build whose app doesn't bundle an example.
        val koin = start(isDebug = true, sourceType = "none").koin
        val sources = koin.get<SourceRepository>()
        fun packages() = sources.list.map { it.packageName }.toSet()

        waitUntil("the script is a source") { "js.first" in packages() }
        assertEquals("1.2.3", koin.get<SourceInfoRepository>().versionName(sources.list.single()))
        assertEquals(emptyList(), koin.get<JsExtensionImporter>().failures.value)

        // Refresh Extensions picks up a file added in the Files app.
        writeScript("second")
        runBlocking { koin.get<SourceLoader>().blockingLoad() }
        waitUntil("the second script is a source") { packages() == setOf("js.first", "js.second") }
    }

    @Test
    fun debugStartLoadsTheAppsExample() {
        val koin = start(isDebug = true, sourceType = "manga").koin

        waitUntil("the example is a source") {
            koin.get<SourceRepository>().list.map { it.packageName } == listOf("js.example_manga")
        }
    }

    // The test's bundle has the example, so only isDebug keeps it out.
    @Test
    fun releaseStartHasNoExampleSource() {
        val koin = start(isDebug = false, sourceType = "manga").koin

        waitUntil("loading has finished") { koin.get<SourceRepository>().hasLoaded.value }
        runMain(seconds = 0.5)
        assertEquals(emptyList(), koin.get<JsExtensionRepository>().extensions.value)
        assertEquals(emptyList(), koin.get<SourceRepository>().list)
    }

    @Test
    fun aRepeatedBackupOrRestoreGivesANewResult() {
        val koin = start().koin
        val handler = koin.get<BackgroundWorkHandler>()
        val file = PlatformFile("/backup.zip")
        val keys = setOf("favorites", "lists")

        fun check(name: String, results: Flow<List<ItemResult>>, run: () -> Unit) {
            koin.get<InAppNotifier>().dismissAll()
            // The wizards skip a result that equals the one from before they started the run.
            val runs = List(3) {
                run()
                runBlocking { results.first() }
            }
            assertEquals(3, runs.distinct().size, "$name repeated a result: $runs")
            runs.flatten().forEach { assertFalse(it.success) }
            runs.forEach { result -> assertEquals(keys, result.map { it.key }.toSet()) }
            assertErrorBanner(koin, "$name isn't available on iOS yet")
        }

        check("Backup", handler.backupResultsFlow()) { handler.startBackup(file, keys) }
        check("Restore", handler.restoreResultsFlow()) { handler.startRestore(file, keys) }
    }

    @Test
    fun updateChecksSayTheyAreUnavailable() {
        val koin = start().koin

        koin.get<WorkRepository>().checkManually()
        assertErrorBanner(koin, "Checking for updates isn't available on iOS yet")

        koin.get<InAppNotifier>().dismissAll()
        koin.get<BackgroundWorkHandler>().sourceUpdate()
        assertErrorBanner(koin, "Checking for source updates isn't available on iOS yet")
    }

    private fun assertErrorBanner(koin: Koin, title: String) = assertTrue(
        koin.get<InAppNotifier>().banners.value.any { it.kind == BannerKind.Error && it.title == title },
        "No banner says \"$title\": ${koin.get<InAppNotifier>().banners.value.map { it.title }}",
    )

    // Kotlin/Native ends the process when nothing handles an exception. What setup starts runs in this scope.
    @Test
    fun aFailureInTheStartupScopeDoesNotEndTheApp() {
        val app = start()

        val job = app.scope.launch { error("Expected by aFailureInTheStartupScopeDoesNotEndTheApp") }

        waitUntil("the job has failed") { job.isCompleted }
        assertTrue(app.scope.isActive)
    }

    // kamel-image-default sets this while the program loads, which crashes at random. See the root build file.
    @Test
    fun kamelIsNotConfiguredWhileTheProgramLoads() = assertNull(detectedKamelConfig)

    companion object {
        private var filesBefore = emptySet<Any?>()

        private fun files() = NSFileManager.defaultManager
            .contentsOfDirectoryAtPath(IosPaths.applicationSupport(), null).orEmpty().toSet()

        @BeforeClass
        fun rememberFiles() {
            filesBefore = files()
        }

        // Last, because the databases and settings stay open until the test process ends.
        @AfterClass
        fun deleteFiles() {
            (files() - filesBefore).forEach {
                NSFileManager.defaultManager.removeItemAtPath("${IosPaths.applicationSupport()}/$it", null)
            }
        }
    }
}
