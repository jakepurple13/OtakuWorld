package com.programmersbox.animeworldtv.setup

import android.app.Application
import android.content.Context
import android.os.Looper
import androidx.compose.runtime.snapshots.Snapshot
import androidx.datastore.core.DataStore
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.CoroutineWorker
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.testing.WorkManagerTestInitHelper
import androidx.work.testing.WorkManagerTestInitHelper.ExecutorsMode
import androidx.work.workDataOf
import com.programmersbox.anime.shared.link.LinkExtension
import com.programmersbox.animeworldtv.extensions.ExtensionInstalls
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
import com.programmersbox.kmpuiviews.domain.AppUpdateStatusStore
import com.programmersbox.kmpuiviews.presentation.settings.extensions.CatalogUi
import com.programmersbox.kmpuiviews.presentation.settings.extensions.ExtensionListViewModel
import com.programmersbox.kmpuiviews.presentation.settings.extensions.ExtensionShareHandler
import com.programmersbox.kmpuiviews.repository.DownloadAndInstallState
import com.programmersbox.kmpuiviews.repository.DownloadStateInterface
import com.programmersbox.kmpuiviews.repository.DownloadStateRepository
import com.programmersbox.kmpuiviews.repository.InstallStatusRepository
import com.programmersbox.kmpuiviews.repository.SourceInfoRepository
import com.programmersbox.kmpuiviews.utils.DownloadAndInstallStatus
import com.programmersbox.kmpuiviews.utils.DownloadAndInstaller
import com.programmersbox.kmpuiviews.utils.InstallErrorReason
import com.programmersbox.kmpuiviews.utils.PackageInstallEngine
import com.programmersbox.sharedcomponents.notifier.DefaultInAppNotifier
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.timeout
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.yield
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import java.net.Proxy as NetworkProxy

/** With the real view model. Only the downloads and the repo are made up. */
@OptIn(FlowPreview::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class ViewModelInstallerTest {

    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val systemProxies = ProxySelector.getDefault()

    private class Downloads : DownloadStateInterface {
        val requested = CopyOnWriteArrayList<String>()
        val cancelled = CopyOnWriteArrayList<String>()
        override val downloadList = MutableStateFlow(emptyList<DownloadAndInstallState>())
        val queue = MutableStateFlow(emptyMap<String, WorkInfo.State>())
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
    private var reloads = 0
    private val versions = ConcurrentHashMap(mapOf("package.app" to "1"))
    private var isInFront: suspend () -> Boolean = { true }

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

    private val installer = installer(downloads, downloads.queue)

    private fun installer(downloads: DownloadStateInterface, queue: Flow<Map<String, WorkInfo.State>>) = ViewModelInstaller(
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
                jsExtensionImporter = testJsImporter(context),
                notifier = DefaultInAppNotifier(),
            )
        },
        downloads = downloads,
        queue = queue,
        ownInstallers = { listOf(catalog) },
        reload = { reloads++ },
        installedVersion = versions::get,
        canInstall = { true },
        isInFront = { isInFront() },
        sayAgain = 100.milliseconds,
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

    /** A test that fails would wait for its own coroutines, and giving up on an install waits for a clock that stands still here. */
    private val detached = CoroutineScope(Dispatchers.Default)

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
        // The same one from before
        downloads.downloadList.value = listOf(download("old", DownloadAndInstallStatus.Cancelled))
        downloads.queue.value = mapOf("old" to WorkInfo.State.CANCELLED)
        val statuses = async { installer.install(remote("a")).toList() }
        requested()
        assertEquals(listOf("https://repo.example/a.apk"), downloads.requested.toList())
        // It doesn't say what it is before it runs
        downloads.downloadList.update { it + download("new", DownloadAndInstallStatus.Error(InstallErrorReason.GENERIC, ""), url = "") }
        downloads.queue.update { it + ("new" to WorkInfo.State.RUNNING) }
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
        downloads.queue.value = mapOf("new" to WorkInfo.State.RUNNING)
        statuses.first { it.size == 2 }
        downloads.downloadList.value = listOf(download("new", DownloadAndInstallStatus.Error(InstallErrorReason.GENERIC, ""), url = ""))
        downloads.queue.value = mapOf("new" to WorkInfo.State.CANCELLED)
        installing.join()
        assertEquals(DownloadAndInstallStatus.Cancelled, statuses.value.last())
    }

    @Test
    fun an_apk_that_is_given_up() = test {
        installer.refresh()
        val statuses = MutableStateFlow(emptyList<DownloadAndInstallStatus>())
        val installing = launch { installer.install(remote("a")).collect { status -> statuses.update { it + status } } }
        requested()
        // An update of the app, which isn't in the chain
        val other = download("other", DownloadAndInstallStatus.Downloading(0f), url = "https://repo.example/b.apk")
        downloads.downloadList.value = listOf(other, download("new", DownloadAndInstallStatus.PendingUserAction))
        downloads.queue.value = mapOf("new" to WorkInfo.State.RUNNING)
        statuses.first { it.lastOrNull() == DownloadAndInstallStatus.PendingUserAction }
        installing.cancelAndJoin()
        assertEquals(listOf("new"), downloads.cancelled.toList())
    }

    // Nothing says what it is before it runs
    @Test
    fun an_apk_that_is_given_up_before_it_runs() = test {
        installer.refresh()
        val installing = launch { installer.install(remote("a")).collect {} }
        requested()
        val giving = launch { installing.cancelAndJoin() }
        downloads.downloadList.value = listOf(download("new", DownloadAndInstallStatus.Error(InstallErrorReason.UNKNOWN, ""), url = ""))
        downloads.queue.value = mapOf("new" to WorkInfo.State.ENQUEUED)
        giving.join()
        assertEquals(listOf("new"), downloads.cancelled.toList())
    }

    @Test
    fun an_apk_that_fails_without_a_word() = test {
        installer.refresh()
        val statuses = async { installer.install(remote("a")).toList() }
        requested()
        downloads.queue.value = mapOf("new" to WorkInfo.State.FAILED)
        assertTrue(statuses.await().last() is DownloadAndInstallStatus.Error)
    }

    // On the Extensions page, for example
    @Test
    fun giving_up_leaves_what_the_user_queued() = test {
        installer.refresh()
        val statuses = MutableStateFlow(emptyList<DownloadAndInstallStatus>())
        val installing = launch { installer.install(remote("a")).collect { status -> statuses.update { it + status } } }
        requested()
        val mine = download("new", DownloadAndInstallStatus.PendingUserAction)
        downloads.downloadList.value = listOf(mine)
        downloads.queue.value = mapOf("new" to WorkInfo.State.RUNNING)
        statuses.first { it.lastOrNull() == DownloadAndInstallStatus.PendingUserAction }
        // Android's chain cancels it too if the one before it is cancelled
        downloads.downloadList.value = listOf(mine, download("user", DownloadAndInstallStatus.Error(InstallErrorReason.UNKNOWN, ""), url = ""))
        downloads.queue.update { it + ("user" to WorkInfo.State.BLOCKED) }
        installing.cancelAndJoin()
        assertEquals(emptyList<String>(), downloads.cancelled.toList())
    }

    /** Its work [ends] a while later, as the real one. */
    private fun succeed(name: String, id: String) {
        versions["package.$name"] = "1"
        downloads.queue.update { it + (id to WorkInfo.State.RUNNING) }
        downloads.downloadList.update { it + download(id, DownloadAndInstallStatus.Installed, url = remote(name).downloadLink) }
    }

    private fun ends(id: String) = downloads.queue.update { it + (id to WorkInfo.State.SUCCEEDED) }

    private suspend fun requested(count: Int) {
        while (downloads.requested.size < count) yield()
    }

    @Test
    fun a_phones_setup_and_the_page_install_one_after_the_other_and_nothing_twice() = test {
        repo.complete(listOf(remote("a"), remote("b")))
        val page = ExtensionInstalls(installer)
        withContext(Dispatchers.Main) { page.start(listOf(remote("a"), remote("b"))) }
        requested(1)
        val setup = ExtensionSetup(installer)
        val running = detached.launch { setup.setUp(listOf(LinkExtension("package.a", "a"), LinkExtension("package.b", "b"))) }
        // It has begun with one that the page isn't done with
        setup.rows.first { rows -> rows.any { it.status == InstallStatus.Installing } }
        assertNull(withTimeoutOrNull(300.milliseconds) { requested(2) })

        succeed("a", "1")
        page.states.first { remote("a").downloadLink !in it }
        ends("1")
        requested(2)
        assertEquals(listOf(remote("a").downloadLink, remote("b").downloadLink), downloads.requested.toList())
        succeed("b", "2")
        running.join()
        page.states.first { it.isEmpty() }
        assertEquals(List(2) { InstallStatus.Installed }, setup.rows.value.map { it.status })
        assertEquals(2, downloads.requested.size)
    }

    @Test
    fun one_that_waited_asks_whether_android_may_ask_now() = test {
        installer.refresh()
        val first = detached.launch { installer.install(remote("a")).collect {} }
        requested(1)
        val isAllowed = CompletableDeferred<Boolean>()
        val isAsked = CompletableDeferred<Unit>()
        isInFront = {
            isAsked.complete(Unit)
            isAllowed.await()
        }
        val second = detached.async { installer.install(remote("b")).toList() }
        succeed("a", "1")
        first.join()
        ends("1")
        // A video, for example
        isAsked.await()
        assertEquals(1, downloads.requested.size)
        isAllowed.complete(false)
        assertEquals(DownloadAndInstallStatus.Cancelled, second.await().last())
        assertEquals(1, downloads.requested.size)
    }

    // It can be installed and still throw while it loads. The Extensions page offers to install it then.
    @Test
    fun one_that_is_installed_already_can_be_installed_again() = test {
        installer.refresh()
        versions["package.a"] = "1"
        val page = ExtensionInstalls(installer)
        withContext(Dispatchers.Main) { page.start(listOf(remote("a"))) }
        withTimeout(10.seconds) { requested(1) }
        val refused = DownloadAndInstallStatus.Error(InstallErrorReason.UNKNOWN, "another signature")
        downloads.queue.update { it + ("1" to WorkInfo.State.RUNNING) }
        downloads.downloadList.update { it + download("1", refused, url = remote("a").downloadLink) }
        page.states.first { it[remote("a").downloadLink] == refused }
    }

    @Test
    fun what_somebody_else_installed_meanwhile_is_left_out() = test {
        repo.complete(listOf(remote("a"), remote("b"), remote("c")))
        installer.refresh()
        val page = ExtensionInstalls(installer)
        withContext(Dispatchers.Main) { page.start(listOf(remote("a"), remote("b"))) }
        requested(1)
        val setup = ExtensionSetup(installer)
        val running = detached.launch { setup.setUp(listOf(LinkExtension("package.a", "a"), LinkExtension("package.c", "c"))) }
        setup.rows.first { rows -> rows.any { it.status == InstallStatus.Installing } }
        // Not by this app
        versions["package.b"] = "1"
        versions["package.c"] = "1"
        succeed("a", "1")
        page.states.first { it.isEmpty() }
        running.join()
        assertEquals(List(2) { InstallStatus.Installed }, setup.rows.value.map { it.status })
        assertEquals(1, downloads.requested.size)
    }

    // The callers give up on an install that says nothing for a while. A video or the install of somebody else can take longer.
    @Test
    fun waiting_for_its_turn_and_for_the_front_is_not_silence() = test {
        installer.refresh()
        val patience = 1.seconds
        val first = detached.launch { installer.install(remote("a")).collect {} }
        requested(1)
        isInFront = {
            // The clock of the main thread stands still here
            withContext(Dispatchers.Default) { delay(patience * 1.5) }
            true
        }
        val second = detached.async { runCatching { installer.install(remote("b")).timeout(patience).toList() } }
        delay(patience * 1.5)
        succeed("a", "1")
        first.join()
        ends("1")
        val answer = launch {
            requested(2)
            succeed("b", "2")
        }
        assertEquals(DownloadAndInstallStatus.Installed, second.await().getOrThrow().last())
        answer.join()
    }

    // As before, one that has begun and says nothing isn't waited for
    @Test
    fun silence_after_the_start_is_not_covered_up() = test {
        installer.refresh()
        val silent = detached.async { runCatching { installer.install(remote("a")).timeout(1.seconds).toList() } }
        requested(1)
        downloads.queue.update { it + ("1" to WorkInfo.State.RUNNING) }
        assertTrue(silent.await().exceptionOrNull() is TimeoutCancellationException)
    }

    // The same version isn't an update
    @Test
    fun an_update_of_what_is_installed_is_not_left_out() = test {
        installer.refresh()
        versions["package.a"] = "1"
        val statuses = async { installer.install(remote("a", version = "2")).toList() }
        requested(1)
        succeed("a", "1")
        assertEquals(DownloadAndInstallStatus.Installed, statuses.await().last())
    }

    /** Fails or installs, as the real one does: it reports how it went and ends later. */
    private class FakeWorker(context: Context, parameters: WorkerParameters, private val end: suspend (isBroken: Boolean) -> Unit) :
        CoroutineWorker(context, parameters) {
        override suspend fun doWork(): Result {
            val url = inputData.getString("url")!!
            val isBroken = "broken" in url
            setProgress(workDataOf("url" to url, "progress" to if (isBroken) "error" else "installed", "error" to "no"))
            end(isBroken)
            return if (isBroken) Result.failure() else Result.success()
        }
    }

    @Test
    fun one_that_fails_does_not_take_the_next_with_it() {
        val end = CompletableDeferred<Unit>()
        val isSeen = CompletableDeferred<Unit>()
        // Never shut down: WorkManager still uses it when the main thread hears that the work is over, which can be in the next test
        val executor = Executors.newFixedThreadPool(4) { Thread(it).apply { isDaemon = true } }
        val configuration = Configuration.Builder().setExecutor(executor).setTaskExecutor(executor)
            .setWorkerFactory(object : WorkerFactory() {
                override fun createWorker(context: Context, name: String, parameters: WorkerParameters) =
                    FakeWorker(context, parameters) { isBroken -> if (isBroken) end.await() else isSeen.await() }
            }).build()
        WorkManagerTestInitHelper.initializeTestWorkManager(context, configuration, ExecutorsMode.PRESERVE_EXECUTORS)
        val work = WorkManager.getInstance(context)
        val downloads = DownloadStateRepository(
            context, DownloadAndInstaller(context, PackageInstallEngine(context), InstallStatusRepository()), AppUpdateStatusStore(),
        )
        val installer = installer(downloads, installQueue(context))
        test {
            val hasInternet = launch {
                val driver = WorkManagerTestInitHelper.getTestDriver(context)!!
                work.getWorkInfosByTagFlow("downloadAndInstall").collect { list ->
                    list.filter { it.state == WorkInfo.State.ENQUEUED }.forEach { driver.setAllConstraintsMet(it.id) }
                }
            }
            installer.refresh()
            val failed = installer.install(remote("broken", link = "https://repo.example/broken.apk")).toList().last()
            assertEquals(DownloadAndInstallStatus.Error(InstallErrorReason.UNKNOWN, "no"), failed)

            val next = async { installer.install(remote("b", link = "https://repo.example/b.apk")).toList().last() }
            // The first one is still in the chain
            withTimeoutOrNull(1.seconds) { downloads.downloadList.first { it.size > 1 } }
            end.complete(Unit)
            assertEquals(DownloadAndInstallStatus.Installed, withTimeout(10.seconds) { next.await() })
            isSeen.complete(Unit)
            hasInternet.cancelAndJoin()
        }
    }

    @Test
    fun a_plugin_is_installed_by_its_catalog() = test {
        val plugin = remote("p", link = "https://repo.example/p.cs3")
        assertEquals(listOf(DownloadAndInstallStatus.Installing, DownloadAndInstallStatus.Installed), installer.install(plugin).toList())
        assertEquals(1, reloads)
        installPlugin = { throw IOException("no space") }
        assertEquals(
            DownloadAndInstallStatus.Error(InstallErrorReason.GENERIC, "no space"),
            installer.install(plugin).toList().last(),
        )
        assertEquals(emptyList<String>(), downloads.requested.toList())
    }
}
