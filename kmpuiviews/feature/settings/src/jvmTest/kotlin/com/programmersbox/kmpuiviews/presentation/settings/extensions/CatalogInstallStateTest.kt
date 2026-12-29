package com.programmersbox.kmpuiviews.presentation.settings.extensions

import com.programmersbox.jsextensionloader.ExtensionDiscovery
import com.programmersbox.jsextensionloader.HostBridge
import com.programmersbox.jsextensionloader.JSExtensionLoader
import com.programmersbox.jsextensionloader.JsExtensionImporter
import com.programmersbox.jsextensionloader.JsExtensionRepository
import com.programmersbox.sharedcomponents.notifier.DefaultInAppNotifier
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import androidx.lifecycle.ViewModelStore
import ca.gosyer.appdirs.AppDirs
import com.programmersbox.kmpextensionloader.SourceLoader
import com.programmersbox.kmpmodels.KmpExternalCustomApiServicesCatalog
import com.programmersbox.kmpmodels.KmpRemoteSources
import com.programmersbox.kmpmodels.KmpSourceInformation
import com.programmersbox.kmpmodels.NativeCatalogs
import com.programmersbox.kmpmodels.SourceRepository
import com.programmersbox.kmpuiviews.OtakuWorldCatalog
import com.programmersbox.kmpuiviews.repository.SourceInfoRepository
import com.programmersbox.kmpuiviews.testing.FakeDownloadStateInterface
import com.programmersbox.kmpuiviews.testing.clearAndJoin
import com.programmersbox.kmpuiviews.testing.createTestNewSettingsHandling
import com.programmersbox.kmpuiviews.utils.DownloadAndInstallStatus
import com.programmersbox.kmpuiviews.utils.DownloadAndInstaller
import com.programmersbox.kmpuiviews.utils.InstallErrorReason
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import java.net.InetSocketAddress
import java.net.ProxySelector
import java.nio.file.Files
import kotlin.coroutines.cancellation.CancellationException
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** [ExtensionListViewModel.catalogInstalls], for installs that a catalog does itself. */
@OptIn(ExperimentalCoroutinesApi::class)
class CatalogInstallStateTest {

    /** Installs links that end in .cs3, each once its answer is there. */
    private class Catalog : KmpExternalCustomApiServicesCatalog {
        override val name = "CloudStream"
        override val hasRemoteSources = true
        val installs = mutableListOf<String>()
        var answer = CompletableDeferred<Unit>()
        var reload = CompletableDeferred(Unit)

        override suspend fun initialize() = reload.await()
        override fun getSources() = emptyList<KmpSourceInformation>()
        override suspend fun install(remote: KmpRemoteSources): Boolean {
            if (!remote.downloadLink.endsWith(".cs3")) return false
            installs += remote.downloadLink
            answer.await()
            return true
        }
    }

    private val catalog = Catalog()
    private val viewModelStore = ViewModelStore()
    private val systemProxies = ProxySelector.getDefault()
    private val extensions = Files.createTempDirectory("extensions").toFile()
    private lateinit var viewModel: ExtensionListViewModel

    @BeforeTest
    fun setUp() {
        // The view model always asks GitHub for its catalog. Nothing listens on this port.
        ProxySelector.setDefault(ProxySelector.of(InetSocketAddress("127.0.0.1", 9)))
        Dispatchers.setMain(UnconfinedTestDispatcher())
        val sources = SourceRepository()
        val catalogs = NativeCatalogs(listOf(catalog))
        viewModel = ExtensionListViewModel(
            sourceRepository = sources,
            sourceLoader = SourceLoader(
                extensionsDir = { extensions },
                sourceType = "test",
                sourceRepository = sources,
                appDirs = AppDirs {
                    appName = "CatalogInstallStateTest"
                    appAuthor = "jakepurple13"
                },
                nativeCatalogs = catalogs,
            ),
            otakuWorldCatalog = OtakuWorldCatalog("Test"),
            settingsHandling = createTestNewSettingsHandling(),
            downloadAndInstaller = DownloadAndInstaller(),
            downloadStateRepository = FakeDownloadStateInterface(),
            extensionShareHandler = ExtensionShareHandler(),
            nativeCatalogs = catalogs,
            sourceInfoRepository = SourceInfoRepository(),
            jsExtensionImporter = JsExtensionImporter(
                discovery = ExtensionDiscovery({ extensions }, "js_extensions", HttpClient(MockEngine { error("unused") })),
                loader = JSExtensionLoader(object : HostBridge {
                    override suspend fun httpGet(url: String, headersJson: String) = error("unused")
                }),
                repository = JsExtensionRepository(),
            ),
            notifier = DefaultInAppNotifier(),
        )
        viewModelStore.put("viewModel", viewModel)
    }

    @AfterTest
    fun tearDown() {
        viewModelStore.clearAndJoin()
        Dispatchers.resetMain()
        ProxySelector.setDefault(systemProxies)
        extensions.deleteRecursively()
    }

    private fun remote(link: String) = KmpRemoteSources(link, "package.$link", "1", "", link, emptyList())

    private fun awaitInstalls(expected: Map<String, DownloadAndInstallStatus>) = runBlocking {
        try {
            withTimeout(5_000) { while (viewModel.catalogInstalls != expected) delay(5) }
        } catch (_: CancellationException) {
            assertEquals(expected, viewModel.catalogInstalls)
        }
    }

    private val running = DownloadAndInstallStatus.Installing
    private fun failed(message: String) = DownloadAndInstallStatus.Error(InstallErrorReason.GENERIC, message)

    @Test
    fun `an install is running until the sources are loaded again`() {
        catalog.reload = CompletableDeferred()
        viewModel.install(remote("a.cs3"))
        assertEquals(mapOf("a.cs3" to running), viewModel.catalogInstalls)

        catalog.answer.complete(Unit)
        assertEquals(mapOf("a.cs3" to running), viewModel.catalogInstalls)

        catalog.reload.complete(Unit)
        awaitInstalls(emptyMap())
    }

    @Test
    fun `a failed install stays failed until it is tried again`() {
        viewModel.install(remote("a.cs3"))
        catalog.answer.completeExceptionally(IllegalStateException("No space"))
        awaitInstalls(mapOf("a.cs3" to failed("No space")))

        catalog.answer = CompletableDeferred()
        viewModel.install(remote("a.cs3"))
        awaitInstalls(mapOf("a.cs3" to running))

        catalog.answer.complete(Unit)
        awaitInstalls(emptyMap())
        assertEquals(listOf("a.cs3", "a.cs3"), catalog.installs)
    }

    // The first try still reloads the sources after it failed, and its end must not end the second one
    @Test
    fun `the end of a failed try leaves a newer one running`() {
        catalog.reload = CompletableDeferred()
        viewModel.install(remote("a.cs3"))
        catalog.answer.completeExceptionally(IllegalStateException("No space"))
        catalog.answer = CompletableDeferred()
        viewModel.install(remote("a.cs3"))

        catalog.reload.complete(Unit)
        // Nothing tells when the first try is over
        runBlocking { delay(200) }

        assertEquals(mapOf("a.cs3" to running), viewModel.catalogInstalls)
    }

    @Test
    fun `an APK is left to the downloads`() {
        viewModel.install(remote("a.apk"))
        assertEquals(emptyMap(), viewModel.catalogInstalls)
    }

    @Test
    fun `a cancelled install does not stay running`() {
        viewModel.install(remote("a.cs3"))
        catalog.answer.completeExceptionally(CancellationException("cancelled"))
        awaitInstalls(emptyMap())
    }
}
