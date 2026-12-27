package com.programmersbox.animeworldtv.setup

import android.app.Application
import android.os.Looper
import androidx.compose.runtime.snapshots.Snapshot
import androidx.datastore.core.DataStore
import androidx.test.core.app.ApplicationProvider
import com.programmersbox.animeworldtv.extensions.remote
import com.programmersbox.animeworldtv.player.TestPreferences
import com.programmersbox.datastore.NewSettingsHandling
import com.programmersbox.datastore.Settings
import com.programmersbox.datastore.otakuDataStore
import com.programmersbox.favoritesdatabase.ExceptionDao
import com.programmersbox.kmpextensionloader.SourceLoader
import com.programmersbox.kmpmodels.KmpExternalCustomApiServicesCatalog
import com.programmersbox.kmpmodels.KmpRemoteSources
import com.programmersbox.kmpmodels.KmpSourceInformation
import com.programmersbox.kmpmodels.NativeCatalogs
import com.programmersbox.kmpmodels.SourceRepository
import com.programmersbox.kmpuiviews.OtakuWorldCatalog
import com.programmersbox.kmpuiviews.presentation.settings.extensions.CatalogUi
import com.programmersbox.kmpuiviews.presentation.settings.extensions.ExtensionListViewModel
import com.programmersbox.kmpuiviews.presentation.settings.extensions.ExtensionShareHandler
import com.programmersbox.kmpuiviews.repository.DownloadAndInstallState
import com.programmersbox.kmpuiviews.repository.DownloadStateInterface
import com.programmersbox.kmpuiviews.repository.InstallStatusRepository
import com.programmersbox.kmpuiviews.repository.SourceInfoRepository
import com.programmersbox.kmpuiviews.utils.DownloadAndInstallStatus
import com.programmersbox.kmpuiviews.utils.DownloadAndInstaller
import com.programmersbox.kmpuiviews.utils.InstallErrorReason
import com.programmersbox.kmpuiviews.utils.PackageInstallEngine
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.IOException
import java.lang.reflect.Proxy
import java.net.InetSocketAddress
import java.net.ProxySelector
import java.net.SocketAddress
import java.net.URI
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.time.Duration.Companion.seconds
import java.net.Proxy as NetworkProxy

/** With the real view model. Only the downloads and the repo are made up. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class ViewModelInstallerTest {

    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val systemProxies = ProxySelector.getDefault()

    private class Downloads : DownloadStateInterface {
        val requested = CopyOnWriteArrayList<String>()
        val cancelled = CopyOnWriteArrayList<String>()
        override val downloadList = MutableStateFlow(emptyList<DownloadAndInstallState>())
        override fun cancelDownload(id: String) {
            cancelled += id
        }

        override fun install(url: String) = emptyFlow<DownloadAndInstallStatus>()
        override fun downloadThenInstall(url: String) = Unit
        override fun downloadAndInstall(url: String) {
            requested += url
        }
    }

    private val downloads = Downloads()
    private val repo = CompletableDeferred<List<KmpRemoteSources>>()
    private var installPlugin: suspend () -> Unit = {}

    private val catalog = object : KmpExternalCustomApiServicesCatalog {
        override val name = "CloudStream"
        override val hasRemoteSources = true
        override suspend fun initialize() = Unit
        override fun getSources() = emptyList<KmpSourceInformation>()
        override suspend fun getRemoteSources(customUrls: List<String>) = repo.await()
        override suspend fun install(remote: KmpRemoteSources): Boolean {
            if (!remote.downloadLink.endsWith(".cs3")) return false
            installPlugin()
            return true
        }
    }

    private val installer = ViewModelInstaller(
        newViewModel = {
            val sources = SourceRepository()
            ExtensionListViewModel(
                sourceRepository = sources,
                sourceLoader = SourceLoader(context, context, "anime", sources),
                otakuWorldCatalog = OtakuWorldCatalog("Anime"),
                settingsHandling = NewSettingsHandling(
                    object : DataStore<Settings> {
                        override val data = MutableStateFlow(Settings())
                        override suspend fun updateData(transform: suspend (Settings) -> Settings) = error("unused")
                    }
                ),
                downloadAndInstaller = DownloadAndInstaller(context, PackageInstallEngine(context), InstallStatusRepository()),
                downloadStateRepository = downloads,
                extensionShareHandler = ExtensionShareHandler(
                    context,
                    Proxy.newProxyInstance(
                        javaClass.classLoader, arrayOf(ExceptionDao::class.java),
                    ) { _, method, _ -> error(method.name) } as ExceptionDao,
                ),
                nativeCatalogs = NativeCatalogs(listOf(catalog)),
                sourceInfoRepository = SourceInfoRepository(context),
            )
        },
        downloads = downloads,
        reload = {},
        isPackage = { it == "package.app" },
        canInstall = { true },
        isInFront = {},
    )

    @Before
    fun setUp() {
        otakuDataStore = TestPreferences()
        // The view model asks GitHub for its catalog. Nothing listens on this port.
        ProxySelector.setDefault(object : ProxySelector() {
            override fun select(uri: URI?) = listOf(NetworkProxy(NetworkProxy.Type.HTTP, InetSocketAddress("127.0.0.1", 9)))
            override fun connectFailed(uri: URI?, address: SocketAddress?, error: IOException?) = Unit
        })
    }

    @After
    fun tearDown() = ProxySelector.setDefault(systemProxies)

    /** Runs what the installer does on the main thread, which is the one of the test. */
    private fun test(block: suspend CoroutineScope.() -> Unit) {
        val running = CoroutineScope(Dispatchers.Default).async { withTimeout(60.seconds, block) }
        while (!running.isCompleted) {
            shadowOf(Looper.getMainLooper()).idle()
            Snapshot.sendApplyNotifications()
            Thread.yield()
        }
        runBlocking { running.await() }
    }

    private fun download(id: String, status: DownloadAndInstallStatus, url: String = "https://repo.example/a.apk") =
        DownloadAndInstallState(url, "a", id, status)

    private suspend fun requested() {
        while (downloads.requested.isEmpty()) yield()
    }

    @Test
    fun the_repos_are_loading_until_all_have_answered() = test {
        installer.refresh()
        assertTrue(installer.catalogs.first().values.any { it is CatalogUi.Loading })
        repo.complete(listOf(remote("app"), remote("other")))
        val catalogs = installer.catalogs.first { catalogs -> catalogs.values.none { it is CatalogUi.Loading } }
        assertEquals(setOf("AnimeWorld", "CloudStream"), catalogs.keys)
        // Android has it, although it isn't among the extensions
        assertEquals(setOf("package.app"), installer.installed())
    }

    @Test
    fun an_apk_goes_through_the_downloads() = test {
        installer.refresh()
        // The same one from before
        downloads.downloadList.value = listOf(download("old", DownloadAndInstallStatus.Cancelled))
        val statuses = async { installer.install(remote("a")).toList() }
        requested()
        assertEquals(listOf("https://repo.example/a.apk"), downloads.requested.toList())
        // It doesn't say what it is before it runs
        downloads.downloadList.update { it + download("new", DownloadAndInstallStatus.Error(InstallErrorReason.GENERIC, ""), url = "") }
        downloads.downloadList.update { it.take(1) + download("new", DownloadAndInstallStatus.Installed) }
        assertEquals(listOf(DownloadAndInstallStatus.Installing, DownloadAndInstallStatus.Installed), statuses.await())
        assertEquals(emptyList<String>(), downloads.cancelled.toList())
    }

    @Test
    fun a_download_that_is_cancelled_elsewhere() = test {
        installer.refresh()
        val statuses = MutableStateFlow(emptyList<DownloadAndInstallStatus>())
        val installing = launch { installer.install(remote("a")).collect { status -> statuses.update { it + status } } }
        requested()
        downloads.downloadList.value = listOf(download("new", DownloadAndInstallStatus.PendingUserAction))
        statuses.first { it.size == 2 }
        downloads.downloadList.value = listOf(download("new", DownloadAndInstallStatus.Error(InstallErrorReason.GENERIC, ""), url = ""))
        installing.join()
        assertEquals(DownloadAndInstallStatus.Cancelled, statuses.value.last())
    }

    @Test
    fun an_apk_that_is_given_up() = test {
        installer.refresh()
        val statuses = MutableStateFlow(emptyList<DownloadAndInstallStatus>())
        val installing = launch { installer.install(remote("a")).collect { status -> statuses.update { it + status } } }
        requested()
        val other = download("other", DownloadAndInstallStatus.Downloading(0f), url = "https://repo.example/b.apk")
        downloads.downloadList.value = listOf(other, download("new", DownloadAndInstallStatus.PendingUserAction))
        statuses.first { it.lastOrNull() == DownloadAndInstallStatus.PendingUserAction }
        installing.cancelAndJoin()
        assertEquals(listOf("new"), downloads.cancelled.toList())
    }

    @Test
    fun a_plugin_is_installed_by_its_catalog() = test {
        installer.refresh()
        val plugin = remote("p", link = "https://repo.example/p.cs3")
        assertEquals(listOf(DownloadAndInstallStatus.Installing, DownloadAndInstallStatus.Installed), installer.install(plugin).toList())
        installPlugin = { throw IOException("no space") }
        assertEquals(
            DownloadAndInstallStatus.Error(InstallErrorReason.GENERIC, "no space"),
            installer.install(plugin).toList().last(),
        )
        assertEquals(emptyList<String>(), downloads.requested.toList())
    }
}
