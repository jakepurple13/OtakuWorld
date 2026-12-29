package com.programmersbox.kmpuiviews.presentation.settings.extensions

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelStore
import ca.gosyer.appdirs.AppDirs
import com.programmersbox.jsextensionloader.ExtensionDiscovery
import com.programmersbox.jsextensionloader.HostBridge
import com.programmersbox.jsextensionloader.JSExtensionLoader
import com.programmersbox.jsextensionloader.JsExtensionImporter
import com.programmersbox.jsextensionloader.JsExtensionRepository
import com.programmersbox.kmpextensionloader.SourceLoader
import com.programmersbox.kmpmodels.KmpApiService
import com.programmersbox.kmpmodels.KmpExternalCustomApiServicesCatalog
import com.programmersbox.kmpmodels.KmpRemoteSources
import com.programmersbox.kmpmodels.KmpSourceInformation
import com.programmersbox.kmpmodels.NativeCatalogs
import com.programmersbox.kmpmodels.SourceRepository
import com.programmersbox.kmpuiviews.BuildType
import com.programmersbox.kmpuiviews.IconLoader
import com.programmersbox.kmpuiviews.OtakuWorldCatalog
import com.programmersbox.kmpuiviews.PlatformFeatures
import com.programmersbox.kmpuiviews.presentation.navactions.NavigationActions
import com.programmersbox.kmpuiviews.repository.BackgroundWorkHandler
import com.programmersbox.kmpuiviews.repository.JsExtensionSourceBridge
import com.programmersbox.kmpuiviews.repository.SourceInfoRepository
import com.programmersbox.kmpuiviews.testing.EveryPlatformFeature
import com.programmersbox.kmpuiviews.testing.FakeApiService
import com.programmersbox.kmpuiviews.testing.FakeDownloadStateInterface
import com.programmersbox.kmpuiviews.testing.NoPlatformFeature
import com.programmersbox.kmpuiviews.testing.clearAndJoin
import com.programmersbox.kmpuiviews.testing.createTestNewSettingsHandling
import com.programmersbox.kmpuiviews.testing.register
import com.programmersbox.kmpuiviews.utils.AppConfig
import com.programmersbox.kmpuiviews.utils.DownloadAndInstaller
import com.programmersbox.kmpuiviews.utils.LocalNavActions
import com.programmersbox.kmpuiviews.utils.LocalNavHostPadding
import com.programmersbox.sharedcomponents.notifier.Banner
import com.programmersbox.sharedcomponents.notifier.BannerKind
import com.programmersbox.sharedcomponents.notifier.DefaultInAppNotifier
import io.github.vinceglb.filekit.PlatformFile
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExecutorCoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.newSingleThreadContext
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.koin.compose.KoinIsolatedContext
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import com.programmersbox.datastore.NewSettingsHandling
import java.io.File
import java.lang.reflect.Proxy
import java.net.URLClassLoader
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private const val PICK_ONE = "Pick one .js or .ts file, and its .manifest.json if it has one"

private val replaceExample = ImportState.ConfirmReplace(listOf(ScriptVersion("Example", "1.0.0")), ScriptVersion("Example", "1.1.0"))

/** The view model over the real importer, with its folders in a temporary directory and no network. */
private class ImportFixture {
    private val root = kotlin.io.path.createTempDirectory("import-extension").toFile()
    val saved = File(root, "saved")
    private val picked = File(root, "picked").apply { mkdirs() }
    private val bundled = File(root, "classes/js_extensions").apply { mkdirs() }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val viewModelStore = ViewModelStore()

    /** Serves [remoteScript] once this is complete. */
    val remoteGate = CompletableDeferred<Unit>()
    var remoteScript = ""

    val repository = JsExtensionRepository()
    val sources = SourceRepository()
    // The notifier keeps its timers without a lock, so its scope has to run one thing at a time, as Main does.
    val notifier = DefaultInAppNotifier(CoroutineScope(scope.coroutineContext + Dispatchers.Default.limitedParallelism(1)))
    val importer = JsExtensionImporter(
        discovery = ExtensionDiscovery(
            extensionsDir = { saved },
            bundledResourcesDir = "js_extensions",
            client = HttpClient(MockEngine { remoteGate.await(); respond(remoteScript) }),
            classLoader = URLClassLoader(arrayOf(File(root, "classes").toURI().toURL()), null),
        ),
        loader = JSExtensionLoader(object : HostBridge {
            override suspend fun httpGet(url: String, headersJson: String) = ""
        }),
        repository = repository,
    )

    init {
        JsExtensionSourceBridge(repository, sources, scope)
    }

    /** Requests for the OtakuWorld catalog. */
    val catalogRequests = AtomicInteger()

    fun viewModel(
        features: PlatformFeatures = EveryPlatformFeature,
        catalogs: List<KmpExternalCustomApiServicesCatalog> = emptyList(),
        settings: NewSettingsHandling = createTestNewSettingsHandling(),
    ) = ExtensionListViewModel(
        sourceRepository = sources,
        sourceLoader = SourceLoader(
            extensionsDir = { File(root, "apks").apply { mkdirs() } },
            sourceType = "test",
            sourceRepository = sources,
            appDirs = AppDirs {
                appName = "ImportExtensionTest"
                appAuthor = "jakepurple13"
            },
        ),
        otakuWorldCatalog = OtakuWorldCatalog("Test", MockEngine { catalogRequests.incrementAndGet(); respond("[]") }),
        settingsHandling = settings,
        downloadAndInstaller = DownloadAndInstaller(),
        downloadStateRepository = FakeDownloadStateInterface(),
        extensionShareHandler = ExtensionShareHandler(),
        nativeCatalogs = NativeCatalogs(catalogs),
        sourceInfoRepository = SourceInfoRepository(),
        jsExtensionImporter = importer,
        notifier = notifier,
        features = features,
    ).also { viewModelStore.put("extensions", it) }

    fun script(version: String = "1.0.0", name: String = "Example") = buildString {
        appendLine("// name: $name")
        appendLine("// version: $version")
        listOf("getPopular", "getLatest", "search", "getDetail", "getContent").forEach {
            appendLine("function ${it}Request() { return { url: '', headers: {} }; }")
            appendLine("function ${it}Parse() { return []; }")
        }
    }

    fun pick(name: String, text: String = script()) = PlatformFile(File(picked, name).apply { writeText(text) })

    fun missingFile(name: String) = PlatformFile(File(picked, name))

    fun bundle(name: String, text: String = script()) = File(bundled, name).writeText(text)

    fun versions() = repository.extensions.value.map { "${it.manifest.id} ${it.manifest.version}" }

    fun banner(): Banner? = notifier.banners.value.firstOrNull()

    fun source(id: String) = sources.list.first { it.packageName == "js.$id" }

    fun clear() = viewModelStore.clearAndJoin()

    fun close() {
        clear()
        scope.cancel()
        repository.extensions.value.forEach { repository.unload(it.manifest.id) }
        root.deleteRecursively()
    }
}

@OptIn(ExperimentalCoroutinesApi::class, DelicateCoroutinesApi::class)
class ImportExtensionTest {
    private lateinit var main: ExecutorCoroutineDispatcher
    private lateinit var fixture: ImportFixture
    private lateinit var viewModel: ExtensionListViewModel

    @BeforeTest
    fun setUp() {
        main = newSingleThreadContext("import-extension-main")
        Dispatchers.setMain(main)
        fixture = ImportFixture()
        viewModel = onMain { fixture.viewModel() }
    }

    @AfterTest
    fun tearDown() {
        fixture.close()
        Dispatchers.resetMain()
        main.close()
    }

    private fun <T> onMain(block: () -> T): T = runBlocking { withContext(Dispatchers.Main) { block() } }

    // QuickJs and the files work on their own threads, so wait in real time, polling on Main.
    private fun awaitCondition(condition: () -> Boolean) = runBlocking {
        withContext(Dispatchers.Main) {
            withTimeout(10_000) { while (!condition()) delay(10) }
        }
    }

    private fun importAndWait(vararg files: PlatformFile) {
        onMain { viewModel.importFiles(files.toList()) }
        awaitCondition { viewModel.importState != ImportState.Checking }
    }

    private fun assertFailureBanner(title: String, message: String) {
        val banner = fixture.banner()
        assertEquals(BannerKind.Error, banner?.kind)
        assertEquals(title, banner?.title)
        assertEquals(message, banner?.subtitle)
        assertEquals(true, banner?.fullText)
    }

    @Test
    fun `an imported script is registered and named in a banner`() {
        importAndWait(fixture.pick("example.js"))

        assertEquals(BannerKind.Success, fixture.banner()?.kind)
        assertEquals("Imported Example 1.0.0", fixture.banner()?.title)
        assertEquals(listOf("example 1.0.0"), fixture.versions())
        assertEquals(ImportState.Idle, onMain { viewModel.importState })
    }

    @Test
    fun `a picked manifest names the extension`() {
        val manifest = fixture.pick("example.manifest.json", """{"id":"other","name":"Other","version":"3.0.0"}""")

        importAndWait(manifest, fixture.pick("example.js"))

        assertEquals("Imported Other 3.0.0", fixture.banner()?.title)
        assertEquals(listOf("other 3.0.0"), fixture.versions())
    }

    @Test
    fun `an invalid script shows why and registers nothing`() {
        importAndWait(fixture.pick("bad.js", "// author: nobody"))

        assertFailureBanner("Couldn't import bad.js", "The script needs a name and a version")
        assertEquals(emptyList(), fixture.versions())
        assertFalse(fixture.saved.exists())
        assertEquals(ImportState.Idle, onMain { viewModel.importState })
    }

    @Test
    fun `a file that can't be read shows a banner`() {
        importAndWait(fixture.missingFile("gone.js"))

        assertFailureBanner("Couldn't import gone.js", "The file couldn't be read")
        assertEquals(emptyList(), fixture.versions())
        assertEquals(ImportState.Idle, onMain { viewModel.importState })
    }

    @Test
    fun `anything but one script and at most one manifest is refused`() {
        val script = fixture.pick("a.js")
        val manifest = fixture.pick("a.manifest.json", "{}")
        val refused = listOf(
            listOf(script, fixture.pick("b.ts")),
            listOf(manifest),
            listOf(script, manifest, fixture.pick("b.manifest.json", "{}")),
            listOf(script, fixture.pick("notes.txt", "")),
            listOf(fixture.pick("notes.txt", "")),
        )

        refused.forEach { files ->
            onMain { fixture.notifier.dismissAll() }
            onMain { viewModel.importFiles(files) }
            awaitCondition { fixture.banner() != null }
            assertEquals(PICK_ONE, fixture.banner()?.subtitle)
        }
        assertEquals(emptyList(), fixture.versions())
    }

    private fun importTwoVersions() {
        importAndWait(fixture.pick("example.js", fixture.script("1.0.0")))
        onMain { fixture.notifier.dismissAll() }
        importAndWait(fixture.pick("example.js", fixture.script("1.1.0")))
    }

    @Test
    fun `the same id asks before replacing`() {
        importTwoVersions()

        assertEquals(replaceExample, onMain { viewModel.importState })
        assertEquals(listOf("example 1.0.0"), fixture.versions())
        assertEquals(null, fixture.banner())
    }

    @Test
    fun `cancelling keeps the installed version`() {
        importTwoVersions()

        onMain { viewModel.cancelImport() }
        // Nothing is left to confirm.
        onMain { viewModel.confirmReplace() }

        assertEquals(ImportState.Idle, onMain { viewModel.importState })
        assertEquals(listOf("example 1.0.0"), fixture.versions())
    }

    @Test
    fun `confirming installs the script that was checked`() {
        importTwoVersions()
        // The picked file changes after the check, which must not matter.
        fixture.pick("example.js", fixture.script("9.0.0"))

        onMain { viewModel.confirmReplace() }
        awaitCondition { viewModel.importState == ImportState.Idle }

        assertEquals(listOf("example 1.1.0"), fixture.versions())
        assertEquals("Imported Example 1.1.0", fixture.banner()?.title)
    }

    @Test
    fun `a url import ignores a second import while it runs`() {
        fixture.remoteScript = fixture.script("2.0.0")
        onMain { viewModel.importUrl(" https://example.com/remote.js?token=1 ") }
        assertEquals(ImportState.Checking, onMain { viewModel.importState })

        onMain { viewModel.importFiles(listOf(fixture.pick("second.js"))) }
        fixture.remoteGate.complete(Unit)
        awaitCondition { viewModel.importState == ImportState.Idle }

        assertEquals(listOf("remote 2.0.0"), fixture.versions())
        assertEquals(1, fixture.notifier.banners.value.size)
    }

    @Test
    fun `a failed url import names the file without its query`() {
        fixture.remoteScript = "not a script"
        fixture.remoteGate.complete(Unit)

        onMain { viewModel.importUrl("https://example.com/remote.js?token=1") }
        awaitCondition { viewModel.importState == ImportState.Idle }

        assertEquals("Couldn't import remote.js", fixture.banner()?.title)
    }

    @Test
    fun `a cancelled check leaves the next import alone`() {
        fixture.remoteScript = fixture.script("2.0.0")
        onMain { viewModel.importUrl("https://example.com/remote.js") }
        onMain { viewModel.cancelImport() }
        assertEquals(ImportState.Idle, onMain { viewModel.importState })

        importAndWait(fixture.pick("example.js"))
        fixture.remoteGate.complete(Unit)

        assertEquals(listOf("example 1.0.0"), fixture.versions())
        assertEquals(listOf("Imported Example 1.0.0"), fixture.notifier.banners.value.map { it.title })
    }

    @Test
    fun `clearing the view model stops a check without a banner`() {
        fixture.remoteScript = fixture.script()
        onMain { viewModel.importUrl("https://example.com/remote.js") }

        fixture.clear()
        fixture.remoteGate.complete(Unit)

        assertEquals(emptyList(), fixture.versions())
        assertEquals(emptyList(), fixture.notifier.banners.value)
    }

    /** Stands for every other way of uninstalling: the view model asks a source's catalog first. */
    private class RecordingCatalog : KmpExternalCustomApiServicesCatalog {
        val uninstalled = mutableListOf<String>()
        override val name = "Recording"
        override val hasRemoteSources = false
        override suspend fun initialize() = Unit
        override fun getSources(): List<KmpSourceInformation> = emptyList()
        override suspend fun getRemoteSources(customUrls: List<String>): List<KmpRemoteSources> = emptyList()
        override suspend fun uninstall(source: KmpSourceInformation): Boolean {
            uninstalled += source.packageName
            return true
        }
    }

    private fun sourceIn(catalog: RecordingCatalog, packageName: String) =
        KmpSourceInformation(object : KmpApiService { override val baseUrl = "" }, "Example", null, packageName, catalog)

    @Test
    fun `uninstalling a script goes to the importer only`() {
        importAndWait(fixture.pick("example.js"))
        val catalog = RecordingCatalog()

        onMain { viewModel.uninstall(sourceIn(catalog, "js.example")) }
        awaitCondition { fixture.versions().isEmpty() }

        assertEquals(emptyList(), fixture.saved.list().orEmpty().toList())
        assertEquals(emptyList(), catalog.uninstalled)

        onMain { viewModel.uninstall(sourceIn(catalog, "com.example")) }
        awaitCondition { catalog.uninstalled == listOf("com.example") }
    }

    @Test
    fun `a script with the name of an imported one asks before replacing it`() {
        importAndWait(fixture.pick("example.js"))
        importAndWait(fixture.pick("other.js", fixture.script("1.1.0")))

        assertEquals(replaceExample, onMain { viewModel.importState })
        assertEquals(listOf("example 1.0.0"), fixture.versions())

        onMain { viewModel.confirmReplace() }
        awaitCondition { viewModel.importState == ImportState.Idle }
        assertEquals(listOf("other 1.1.0"), fixture.versions())
        assertEquals(listOf("other.js"), fixture.saved.list().orEmpty().toList())
    }

    private val nameTaken = "Another source is already named Example. Give the script another name and try again"

    @Test
    fun `a script with the name of another source is refused`() {
        fixture.sources.register(FakeApiService("Example"))

        importAndWait(fixture.pick("example.js"))

        assertFailureBanner("Couldn't import example.js", nameTaken)
        assertEquals(emptyList(), fixture.versions())
        assertFalse(fixture.saved.exists())
        assertEquals(ImportState.Idle, onMain { viewModel.importState })
    }

    @Test
    fun `a bundled script keeps its name unless it is replaced`() {
        fixture.bundle("example.js")
        runBlocking { fixture.importer.loadBundled() }
        awaitCondition { viewModel.installedPackages.size == 1 }

        importAndWait(fixture.pick("other.js"))
        assertFailureBanner("Couldn't import other.js", nameTaken)

        importAndWait(fixture.pick("example.js", fixture.script("1.1.0")))
        assertEquals(replaceExample, onMain { viewModel.importState })
    }

    @Test
    fun `a name that was taken while the question was open is refused`() {
        importTwoVersions()
        fixture.sources.register(FakeApiService("Example"))

        onMain { viewModel.confirmReplace() }
        awaitCondition { fixture.banner() != null }

        assertFailureBanner("Couldn't import example.js", nameTaken)
        assertEquals(listOf("example 1.0.0"), fixture.versions())
    }

    @Test
    fun `an extension that can't be deleted shows why`() {
        importAndWait(fixture.pick("example.js"))
        File(fixture.saved, "broken.js").writeText("nope")
        runBlocking { fixture.importer.loadInstalled() }
        awaitCondition { viewModel.importFailures.isNotEmpty() && viewModel.installedPackages == setOf("js.example") }
        // Nothing can be deleted from a folder without write access
        assertTrue(fixture.saved.setWritable(false))
        try {
            onMain { fixture.notifier.dismissAll() }
            onMain { viewModel.uninstall(fixture.source("example")) }
            awaitCondition { fixture.banner() != null }
            assertFailureBanner("Couldn't uninstall Example", "Couldn't delete example.js")

            onMain { fixture.notifier.dismissAll() }
            onMain { viewModel.removeFailedImport("broken.js") }
            awaitCondition { fixture.banner() != null }
            assertFailureBanner("Couldn't remove broken.js", "Couldn't delete broken.js")
        } finally {
            fixture.saved.setWritable(true)
        }
        assertEquals(listOf("example 1.0.0"), fixture.versions())
    }

    @Test
    fun `a catalog that can't uninstall shows why`() {
        val catalog = object : KmpExternalCustomApiServicesCatalog {
            override val name = "Failing"
            override val hasRemoteSources = false
            override suspend fun initialize() = Unit
            override fun getSources(): List<KmpSourceInformation> = emptyList()
            override suspend fun getRemoteSources(customUrls: List<String>): List<KmpRemoteSources> = emptyList()
            override suspend fun uninstall(source: KmpSourceInformation): Boolean = error("The file is in use")
        }

        onMain { viewModel.uninstall(KmpSourceInformation(FakeApiService("Moon"), "Moon", null, "com.moon", catalog)) }
        awaitCondition { fixture.banner() != null }

        assertFailureBanner("Couldn't uninstall Moon", "The file is in use")
    }

    @Test
    fun `only imported scripts can be uninstalled`() {
        fixture.bundle("built-in.js", fixture.script(name = "Built in"))
        runBlocking { fixture.importer.loadBundled() }
        importAndWait(fixture.pick("example.js"))
        awaitCondition { viewModel.installedPackages.size == 2 }

        assertFalse(onMain { viewModel.canUninstall(fixture.source("built-in")) })
        assertTrue(onMain { viewModel.canUninstall(fixture.source("example")) })
        assertTrue(onMain { viewModel.canUninstall(sourceIn(RecordingCatalog(), "com.example")) })
    }

    /** Counts the times its remote list or a custom repo link is read. */
    private class RemoteCatalog : KmpExternalCustomApiServicesCatalog {
        val reads = AtomicInteger()
        override val name = "Remote"
        override val hasRemoteSources = true
        override suspend fun initialize() = Unit
        override fun getSources(): List<KmpSourceInformation> = emptyList()
        override suspend fun getRemoteSources(customUrls: List<String>): List<KmpRemoteSources> {
            reads.incrementAndGet()
            return emptyList()
        }
    }

    @Test
    fun `remote catalogs are only read where packages can be installed`() {
        fixture.clear()
        val settings = createTestNewSettingsHandling()
        runBlocking { settings.addCustomUrl("https://example.com/index.json") }
        importAndWaitFor(settings, EveryPlatformFeature) { catalog ->
            // The list and the link check
            awaitCondition { fixture.catalogRequests.get() > 0 && catalog.reads.get() >= 2 }
        }

        val before = fixture.catalogRequests.get()
        importAndWaitFor(settings, NoPlatformFeature) { catalog ->
            // Nothing says that no request will come, so give one the time to
            Thread.sleep(500)
            assertEquals(0, catalog.reads.get())
            assertEquals(before, fixture.catalogRequests.get())
            assertEquals(emptyMap(), onMain { viewModel.catalogs })
        }
    }

    /** A view model with [features] that has listed an installed source, so its flows have run. */
    private fun importAndWaitFor(settings: NewSettingsHandling, features: PlatformFeatures, check: (RemoteCatalog) -> Unit) {
        val catalog = RemoteCatalog()
        viewModel = onMain { fixture.viewModel(features, listOf(catalog), settings) }
        fixture.sources.setSources(listOf(sourceIn(RecordingCatalog(), "com.example")))
        awaitCondition { viewModel.installedPackages == setOf("com.example") }
        check(catalog)
        fixture.clear()
    }

    @Test
    fun `removing a failed script deletes it`() {
        fixture.saved.mkdirs()
        File(fixture.saved, "broken.js").writeText("nope")
        runBlocking { fixture.importer.loadInstalled() }
        awaitCondition { viewModel.importFailures.map { it.fileName } == listOf("broken.js") }

        onMain { viewModel.removeFailedImport("broken.js") }
        awaitCondition { viewModel.importFailures.isEmpty() }

        assertEquals(emptyList(), fixture.saved.list().orEmpty().toList())
    }
}

@OptIn(ExperimentalTestApi::class)
class ImportExtensionUiTest {
    private val fixture = ImportFixture()
    private var pickedFile = 0
    private var enteredUrl = 0

    @AfterTest
    fun tearDown() = fixture.close()

    private fun ComposeUiTest.showInstalled() {
        val viewModel = fixture.viewModel()
        val actions = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(NavigationActions::class.java)) { _, _, _ -> null } as NavigationActions
        setContent {
            KoinIsolatedContext(remember { koinApplication { modules(module { single { IconLoader() } }) } }) {
                CompositionLocalProvider(LocalNavActions provides actions) {
                    MaterialTheme {
                        InstalledPane(viewModel, onImportFile = { pickedFile++ }, onImportUrl = { enteredUrl++ })
                    }
                }
            }
        }
    }

    private fun ComposeUiTest.awaitText(text: String, count: Int = 1) =
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithText(text).fetchSemanticsNodes().size == count }

    @Test
    fun `with no sources the empty state offers both imports`() = runComposeUiTest {
        showInstalled()

        onNodeWithText("Import extension").performClick()
        onNodeWithText("Import from file…").performClick()
        onNodeWithText("Import extension").performClick()
        onNodeWithText("Import from URL…").performClick()

        assertEquals(1 to 1, pickedFile to enteredUrl)
    }

    @Test
    fun `a bundled script has no uninstall and an imported one does`() = runComposeUiTest {
        fixture.bundle("built-in.js", fixture.script().replace("Example", "Built in"))
        runBlocking { fixture.importer.loadBundled() }
        showInstalled()
        awaitText("Other sources")
        onNodeWithText("Import extension").assertDoesNotExist()

        onNodeWithText("Other sources").performClick()
        onNodeWithContentDescription("More").performClick()
        onNodeWithText("Set as current source").assertExists()
        onNodeWithText("Uninstall").assertDoesNotExist()
        onNodeWithText("Set as current source").performClick()

        fixture.saved.mkdirs()
        File(fixture.saved, "example.js").writeText(fixture.script())
        runBlocking { fixture.importer.loadInstalled() }
        awaitText("Example")
        onAllNodesWithContentDescription("More").assertCountEquals(2)
        onAllNodesWithContentDescription("More")[1].performClick()
        onNodeWithText("Uninstall").assertExists()
    }

    @Test
    fun `a saved and a bundled failure with one file name both show`() = runComposeUiTest {
        fixture.bundle("broken.js", "nope")
        fixture.saved.mkdirs()
        File(fixture.saved, "broken.js").writeText("nope")
        runBlocking {
            fixture.importer.loadBundled()
            fixture.importer.loadInstalled()
        }
        showInstalled()
        awaitText("broken.js", count = 2)
        onAllNodesWithText("The script needs a name and a version").assertCountEquals(2)

        onAllNodesWithText("Remove")[0].performClick()
        awaitText("broken.js", count = 1)
        assertFalse(File(fixture.saved, "broken.js").exists())
    }

    @Test
    fun `the replace dialog names both versions`() = runComposeUiTest {
        var confirmed = 0
        var cancelled = 0
        setContent {
            MaterialTheme {
                ImportStateDialogs(
                    replaceExample,
                    onReplace = { confirmed++ },
                    onCancel = { cancelled++ },
                )
            }
        }

        onNodeWithText("Replace Example?").assertExists()
        onNodeWithText("Version 1.0.0 is installed. Replace it with 1.1.0?").assertExists()
        onNodeWithText("Replace").performClick()
        onNodeWithText("Cancel").performClick()
        assertEquals(1 to 1, confirmed to cancelled)
    }

    @Test
    fun `the replace dialog names both scripts when they differ`() = runComposeUiTest {
        var state by mutableStateOf(ImportState.ConfirmReplace(listOf(ScriptVersion("Old", "1.0.0")), ScriptVersion("New", "2.0.0")))
        setContent { MaterialTheme { ImportStateDialogs(state, onReplace = {}, onCancel = {}) } }

        onNodeWithText("Replace Old with New?").assertExists()
        onNodeWithText("This removes Old 1.0.0 and installs New 2.0.0.").assertExists()

        // Scripts that were saved before names had to be unique
        state = ImportState.ConfirmReplace(listOf(ScriptVersion("Same", "1.0.0"), ScriptVersion("Same", "1.5.0")), ScriptVersion("Same", "2.0.0"))
        onNodeWithText("Replace Same?").assertExists()
        onNodeWithText("This removes Same 1.0.0, Same 1.5.0 and installs Same 2.0.0.").assertExists()
    }

    @Test
    fun `a check can be cancelled`() = runComposeUiTest {
        var cancelled = 0
        setContent { MaterialTheme { ImportStateDialogs(ImportState.Checking, onReplace = {}, onCancel = { cancelled++ }) } }

        onNodeWithText("Checking extension…").assertExists()
        onNodeWithText("Cancel").performClick()
        assertEquals(1, cancelled)
    }

    @Test
    fun `the url dialog takes only web links`() = runComposeUiTest {
        val imported = mutableListOf<String>()
        setContent { MaterialTheme { ImportUrlDialog(onImport = { imported += it }, onDismiss = {}) } }

        onNodeWithText("Import").assertIsNotEnabled()
        onNode(hasSetTextAction()).performTextInput("example.com/a.js")
        onNodeWithText("Import").assertIsNotEnabled()
        onNode(hasSetTextAction()).performTextReplacement("https://example.com/a.js")
        onNodeWithText("Import").assertIsEnabled().performClick()
        assertEquals(listOf("https://example.com/a.js"), imported)
    }

    private fun ComposeUiTest.showScreen(features: PlatformFeatures) {
        val viewModel = fixture.viewModel()
        val actions = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(NavigationActions::class.java)) { _, _, _ -> null } as NavigationActions
        val work = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(BackgroundWorkHandler::class.java)) { _, _, _ -> null } as BackgroundWorkHandler
        val koinModule = module {
            single { IconLoader() }
            single { AppConfig("Test", BuildType.NoFirebase, isDebug = false) }
        }
        setContent {
            KoinIsolatedContext(remember { koinApplication { modules(koinModule) } }) {
                CompositionLocalProvider(
                    LocalNavActions provides actions,
                    LocalNavHostPadding provides PaddingValues(0.dp),
                ) {
                    MaterialTheme { ExtensionList(work, viewModel, features) }
                }
            }
        }
    }

    /** The menu button has no description. It is the last button of the top bar. */
    private fun ComposeUiTest.openMenu() {
        val buttons = onAllNodes(hasClickAction())
        val bounds = buttons.fetchSemanticsNodes().map { it.boundsInRoot }
        val top = bounds.minOf { it.top }
        buttons[bounds.indices.filter { bounds[it].top == top }.maxBy { bounds[it].right }].performClick()
    }

    private val catalogEntries = listOf("Check for Source Updates", "Share Extensions", "Get extensions")

    @Test
    fun `without catalogs only importing is offered`() = runDesktopComposeUiTest(412, 900) {
        showScreen(NoPlatformFeature)
        openMenu()

        onNodeWithText("Refresh Extensions").assertExists()
        catalogEntries.forEach { onNodeWithText(it, useUnmergedTree = true).assertDoesNotExist() }
        onNodeWithText("Import extension").assertExists()
    }

    @Test
    fun `with catalogs every entry is offered`() = runDesktopComposeUiTest(412, 900) {
        showScreen(EveryPlatformFeature)
        openMenu()

        catalogEntries.forEach { onNodeWithText(it, useUnmergedTree = true).assertExists() }
    }
}
