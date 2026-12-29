package com.programmersbox.animeworldtv

import android.app.ActivityManager
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageInfo
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.os.Looper
import androidx.compose.runtime.snapshots.Snapshot
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.test.core.app.ApplicationProvider
import androidx.work.WorkManager
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.testing.WorkManagerTestInitHelper
import com.programmersbox.anime.shared.link.TypingField
import com.programmersbox.animeworldtv.about.TvDownloads
import com.programmersbox.animeworldtv.about.TvInstaller
import com.programmersbox.animeworldtv.about.WantedUpdate
import com.programmersbox.animeworldtv.about.release
import com.programmersbox.animeworldtv.about.site
import com.programmersbox.animeworldtv.about.testUpdates
import com.programmersbox.animeworldtv.link.LinkHost
import com.programmersbox.animeworldtv.link.LinkServer
import com.programmersbox.animeworldtv.link.LinkTyping
import com.programmersbox.animeworldtv.onboarding.OnboardingKey
import com.programmersbox.animeworldtv.runDefaultDispatcher
import com.programmersbox.animeworldtv.setup.SetupPages
import com.programmersbox.animeworldtv.setup.WelcomeKey
import com.programmersbox.animeworldtv.shell.TvLinks
import com.programmersbox.animeworldtv.ui.TvAppearance
import com.programmersbox.datastore.DataStoreHandling
import com.programmersbox.datastore.NewSettingsHandling
import com.programmersbox.kmpuiviews.AboutLibraryBuilder
import com.programmersbox.kmpuiviews.KmpGenericInfo
import com.programmersbox.kmpuiviews.domain.AppUpdateRepository
import com.programmersbox.kmpuiviews.presentation.settings.exceptions.ExceptionViewModel
import com.programmersbox.kmpuiviews.presentation.settings.workerinfo.WorkerInfoViewModel
import com.programmersbox.kmpuiviews.releasenotes.ReleaseNotesRepository
import com.programmersbox.anime.shared.ContinueWatchingLog
import com.programmersbox.anime.shared.NowPlaying
import com.programmersbox.anime.shared.VideoScreen
import com.programmersbox.anime.shared.episodeload.EpisodeLoader
import com.programmersbox.anime.shared.cast.CastMediaServer
import com.programmersbox.anime.shared.link.LinkSync
import com.programmersbox.anime.shared.videos.VideoViewerRoute
import com.programmersbox.animeworldtv.account.AccountWork
import com.programmersbox.animeworldtv.account.AccountWorkState
import com.programmersbox.animeworldtv.account.TvConnectivity
import com.programmersbox.animeworldtv.ai.NoAiText
import com.programmersbox.animeworldtv.ai.TestAi
import com.programmersbox.animeworldtv.ai.TvAi
import com.programmersbox.animeworldtv.ai.TvModelPicker
import com.programmersbox.animeworldtv.data.BackupParts
import com.programmersbox.animeworldtv.data.BackupPlaces
import com.programmersbox.animeworldtv.data.BackupWork
import com.programmersbox.animeworldtv.data.BackupWorkState
import com.programmersbox.animeworldtv.data.TvStorage
import com.programmersbox.animeworldtv.downloads.EpisodeFiles
import com.programmersbox.animeworldtv.downloads.TestDrives
import com.programmersbox.animeworldtv.home.TvHome
import com.programmersbox.animeworldtv.onboarding.OnboardingStep
import com.programmersbox.animeworldtv.onboarding.TvOnboarding
import com.programmersbox.animeworldtv.player.TestPreferences
import com.programmersbox.animeworldtv.setup.ExtensionInstaller
import com.programmersbox.animeworldtv.setup.NoCredentialSignIn
import com.programmersbox.animeworldtv.setup.NoKeyStore
import com.programmersbox.animeworldtv.setup.PullFirstEngine
import com.programmersbox.animeworldtv.setup.SetupReceiver
import com.programmersbox.animeworldtv.setup.SyncOutcome
import com.programmersbox.animeworldtv.setup.SyncSignIn
import com.programmersbox.animeworldtv.setup.TvFront
import com.programmersbox.animeworldtv.shell.FullScreenMetadata
import com.programmersbox.animeworldtv.shell.TvDestination
import com.programmersbox.animeworldtv.shell.tvNavGraph
import com.programmersbox.animeworldtv.titles.ListFit
import com.programmersbox.animeworldtv.titles.TitleCard
import com.programmersbox.datastore.otakuDataStore
import com.programmersbox.favoritesdatabase.ActivityDao
import com.programmersbox.favoritesdatabase.ChapterWatched
import com.programmersbox.favoritesdatabase.HistoryDao
import com.programmersbox.favoritesdatabase.IncognitoSource
import com.programmersbox.favoritesdatabase.ItemDao
import com.programmersbox.favoritesdatabase.ListDao
import com.programmersbox.favoritesdatabase.NotificationItem
import com.programmersbox.favoritesdatabase.RecentModel
import com.programmersbox.kmpmodels.KmpApiService
import com.programmersbox.kmpmodels.KmpChapterModel
import com.programmersbox.kmpmodels.KmpInfoModel
import com.programmersbox.kmpuiviews.BuildType
import com.programmersbox.kmpuiviews.dailyoverview.NanoEngine
import com.programmersbox.kmpuiviews.di.kmpModule
import com.programmersbox.kmpuiviews.domain.aimodel.AiModelId
import com.programmersbox.kmpuiviews.domain.aimodel.DeviceSpecs
import com.programmersbox.kmpuiviews.domain.aimodel.DownloadState
import com.programmersbox.kmpuiviews.domain.aimodel.ExitReasons
import com.programmersbox.kmpuiviews.domain.aimodel.LlmRuntime
import com.programmersbox.kmpuiviews.domain.aimodel.LlmSession
import com.programmersbox.kmpuiviews.domain.aimodel.LocalModelRunner
import com.programmersbox.kmpuiviews.domain.aimodel.LocalModels
import com.programmersbox.kmpuiviews.domain.aimodel.ModelCatalog
import com.programmersbox.kmpuiviews.domain.aimodel.ModelChoiceMigration
import com.programmersbox.kmpuiviews.domain.aimodel.ModelDownloader
import com.programmersbox.kmpuiviews.domain.aimodel.ModelDownloads
import com.programmersbox.kmpuiviews.domain.aimodel.ModelPickerActions
import com.programmersbox.kmpuiviews.domain.aimodel.RunMode
import com.programmersbox.kmpuiviews.domain.aimodel.androidDeviceSpecs
import com.programmersbox.kmpuiviews.domain.aitext.AiFeature
import com.programmersbox.kmpuiviews.domain.aitext.AiText
import com.programmersbox.kmpuiviews.domain.aitext.DefaultAiText
import com.programmersbox.kmpuiviews.domain.aitext.NanoTask
import com.programmersbox.kmpuiviews.domain.aitext.NanoTools
import com.programmersbox.kmpuiviews.domain.aitext.modelimport.ModelImporter
import com.programmersbox.kmpuiviews.domain.dailyoverview.DailyFacts
import com.programmersbox.kmpuiviews.domain.dailyoverview.DailyFactsBuilder
import com.programmersbox.kmpuiviews.domain.dailyoverview.EngineResolver
import com.programmersbox.kmpuiviews.domain.dailyoverview.EngineStatus
import com.programmersbox.kmpuiviews.domain.dailyoverview.SummaryEngine
import com.programmersbox.kmpuiviews.domain.dailyoverview.SummaryEngineId
import com.programmersbox.kmpuiviews.domain.updatecheck.UpdateCheckReport
import com.programmersbox.kmpuiviews.domain.updatecheck.UpdateCheckReportStore
import com.programmersbox.kmpuiviews.presentation.Screen
import com.programmersbox.kmpuiviews.presentation.history.HistoryViewModel
import com.programmersbox.kmpuiviews.presentation.navactions.Navigation3Actions
import com.programmersbox.kmpuiviews.presentation.navactions.NavigationActions
import com.programmersbox.kmpuiviews.presentation.notifications.NotificationScreenViewModel
import com.programmersbox.kmpuiviews.presentation.settings.accountinfo.AccountInfoViewModel
import com.programmersbox.kmpuiviews.repository.DownloadStateInterface
import com.programmersbox.kmpuiviews.screensaver.CoverCarouselViewModel
import com.programmersbox.kmpuiviews.screensaver.HistoryFeedViewModel
import com.programmersbox.kmpuiviews.screensaver.StatsDashboardViewModel
import com.programmersbox.kmpuiviews.utils.DownloadAndInstaller
import com.programmersbox.kmpuiviews.workers.AppCheckWorker
import com.programmersbox.kmpuiviews.workers.WorkerIcon
import com.programmersbox.kmpuiviews.utils.AppConfig
import com.programmersbox.kmpuiviews.utils.Backup
import com.programmersbox.sharedcomponents.Navigator
import com.programmersbox.sharedtools.BackupProcessor
import com.programmersbox.supabaseintegration.credentials.CredentialManager
import com.programmersbox.supabaseintegration.credentials.CredentialSignIn
import com.programmersbox.supabaseintegration.repository.ActivityRepository
import com.programmersbox.supabaseintegration.sync.ConnectivityMonitor
import com.programmersbox.supabaseintegration.sync.SyncConfigRepository
import com.programmersbox.supabaseintegration.sync.SyncEngine
import com.programmersbox.supabaseintegration.sync.SyncManager
import com.programmersbox.supabaseintegration.ui.viewmodel.BackupPreferencesViewModel
import com.programmersbox.telemetry.Analytics
import com.programmersbox.telemetry.NoOpAnalytics
import com.programmersbox.telemetry.android.androidTelemetryModule
import com.programmersbox.uiviews.di.androidViewModels
import com.programmersbox.uiviews.di.appModules
import com.programmersbox.uiviews.di.kmpInterop
import dev.jordond.connectivity.Connectivity
import io.ktor.client.engine.HttpClientEngine
import io.ktor.http.HttpStatusCode
import java.security.MessageDigest
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.newSingleThreadContext
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.android.ext.koin.androidContext
import org.koin.compose.navigation3.EntryProviderInstaller
import org.koin.core.Koin
import org.koin.core.KoinApplication
import org.koin.core.annotation.KoinExperimentalAPI
import org.koin.core.annotation.KoinInternalApi
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.core.definition.indexKey
import org.koin.core.module.Module
import org.koin.core.qualifier.named
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import org.koin.dsl.navigation3.navigation
import org.koin.test.verify.verify
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers
import java.io.File
import java.lang.reflect.Proxy
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.reflect.KClass

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class TvKoinTest {

    @Test
    fun tv_modules_verify() {
        module {
            includes(
                tvAppModule,
                kmpModule,
                tvNavGraph(),
                appModules,
                androidViewModels,
                kmpInterop,
                androidTelemetryModule(printToConsole = false),
                tvSyncModule,
                tvHistoryModule,
                tvAiModule,
                tvUpdateModule,
            )
        }.verify(
            extraTypes = listOf(
                // Supplied by androidContext() and WorkManager
                Context::class,
                Application::class,
                WorkerParameters::class,
                // Passed by the screen that opens the view model
                Screen.GlobalSearchScreen::class,
                Screen.SourceSearchScreen::class,
                Screen.DetailsScreen.Details::class,
                Screen.CustomListScreen.CustomListItem::class,
                Screen.DictionaryScreen.Form::class,
                Screen.ImportFullListScreen::class,
                Screen.ImportListScreen::class,
                VideoScreen::class,
                SavedStateHandle::class,
                // Constructor parameters that the definitions fill by hand in their lambda (verify() only reads constructors)
                BuildType::class,
                CoroutineScope::class,
                DataStore::class,
                DeviceSpecs::class,
                EpisodeLoader::class,
                Drawable::class,
                ExitReasons::class,
                File::class,
                SharedPreferences::class,
                Flow::class,
                Function0::class,
                Function1::class,
                Function2::class,
                Function3::class,
                Function4::class,
                HttpClientEngine::class,
                LlmRuntime::class,
                OkHttpClient::class,
                StateFlow::class,
                WorkManager::class,
                WorkerIcon::class,
                Boolean::class,
            )
        )
    }

    @Test
    fun tv_modules_have_no_phone_video_list_or_casting() =
        assertEquals(emptyList<String>(), (tvAppModule.allKeys() + tvNavGraph().allKeys()).filter(::isPhoneOnly))

    // Guards the test above: proves the search text finds these definitions
    @Test
    fun phone_only_definitions_are_found() {
        val phone = module {
            single { CastMediaServer(get(), { null }) }
            navigation<VideoViewerRoute> { }
        }
        assertEquals(2, phone.allKeys().count(::isPhoneOnly))
    }

    // A destination without an entry would crash the app when it is chosen
    @OptIn(KoinExperimentalAPI::class)
    @Test
    fun every_side_menu_destination_has_a_screen() {
        val installers = koinApplication { modules(tvNavGraph()) }.koin.getAll<EntryProviderInstaller>()
        val screens = entryProvider<Any> { installers.forEach { it() } }
        // Throws for a key it doesn't know
        TvDestination.entries.forEach { assertNotNull(screens(it.key)) }
    }

    @OptIn(KoinExperimentalAPI::class)
    @Test
    fun the_daily_overview_hides_the_menu() {
        val installers = koinApplication { modules(tvNavGraph()) }.koin.getAll<EntryProviderInstaller>()
        val screens = entryProvider<Any> { installers.forEach { it() } }
        assertEquals(FullScreenMetadata, screens(Screen.DailyOverview()).metadata)
    }

    @Test
    fun navigation_starts_on_home_and_is_one_object() {
        // Included in the order of KmpOtakuApp
        val app = module { includes(module { includes(tvAppModule) }, kmpModule, tvNavGraph()) }
        val koin = koinApplication(createEagerInstances = false) { modules(app) }.koin

        val actions = koin.get<Navigation3Actions>()
        assertSame(actions, koin.get<NavigationActions>())
        assertSame(actions, koin.get<Navigator>())
        assertEquals(listOf<NavKey>(TvHome), actions.backStack.toList())
        assertEquals(TvDestination.entries.first().key, actions.backStack.single())
    }

    // The phone's would offer the password to the store of the device, print titles, and send before they read
    @OptIn(KoinInternalApi::class)
    @Test
    fun the_tv_syncs_in_its_own_way() {
        // Included in the order of KmpOtakuApp
        val app = module { includes(module { includes(tvAppModule) }, kmpModule, module { includes(tvNavGraph(), tvSyncModule) }) }
        val koin = koinApplication(createEagerInstances = false) { modules(app) }.koin
        assertSame(NoCredentialSignIn, koin.get<CredentialSignIn>())
        val key = indexKey(SyncEngine::class, null, koin.scopeRegistry.rootScope.scopeQualifier)
        assertEquals(PullFirstEngine::class, koin.instanceRegistry.instances.getValue(key).beanDefinition.primaryType)
        // The phone's takes a TV with a cable for metered
        val online = indexKey(ConnectivityMonitor::class, null, koin.scopeRegistry.rootScope.scopeQualifier)
        assertEquals(TvConnectivity::class, koin.instanceRegistry.instances.getValue(online).beanDefinition.primaryType)
    }

    private var koin: Koin? = null
    private var started: KoinApplication? = null

    // The modules are objects that keep their singles, also for the next test
    @After
    fun close() {
        koin?.close()
    }

    /** The definitions of the app, on a device without a key store. */
    private fun realKoin(vararg replaced: Module): Koin {
        val context = ApplicationProvider.getApplicationContext<Application>()
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
        otakuDataStore = TestPreferences()
        val online = object : ConnectivityMonitor {
            override val isOnline = MutableStateFlow(Connectivity.Status.Disconnected)
        }
        // Its own lists of modules, in the order of KmpOtakuApp
        val tv = AnimeWorldTV()
        val navigationGraph = ReflectionHelpers.callInstanceMethod<Module>(tv, "getNavigationGraph")
        val app = module {
            includes(tv.buildModules, kmpModule, navigationGraph)
            includes(appModules, androidViewModels)
        }
        val application = koinApplication(createEagerInstances = false) {
            androidContext(context)
            modules(
                app,
                module {
                    single<ConnectivityMonitor> { online }
                    single<Analytics> { NoOpAnalytics }
                    single { AppConfig("AnimeWorldTV", BuildType.NoFirebase, isDebug = true) }
                },
                *replaced,
            )
        }
        started = application
        return application.koin.also { koin = it }
    }

    @Test
    fun a_key_store_that_cannot_be_read_does_not_end_the_app() {
        val koin = realKoin()
        // There is none here. The activity gets both of these when it starts.
        assertSame(NoKeyStore, koin.get<CredentialManager>())
        assertNotNull(koin.get<SetupReceiver>())
        assertNotNull(koin.get<SyncManager>())
        val sync = LinkSync("https://project.example", "key", 1, 2, 3, 4, "me@example.com", "password")
        assertEquals("This TV can't keep a sign in safely, so it can't sync.", runBlocking { koin.get<SyncSignIn>().signIn(sync) })
    }

    // verify() doesn't see what the pages ask for
    @Test
    fun the_account_pages_find_what_they_need() {
        val koin = realKoin()
        assertEquals(AccountWorkState(), koin.get<AccountWork>().state.value)
        assertEquals(SyncOutcome(), koin.get<PullFirstEngine>().outcome.value)
        assertSame(koin.get<PullFirstEngine>(), koin.get<SyncEngine>())
        assertNotNull(koin.get<SyncConfigRepository>())
        assertNotNull(koin.get<BackupPreferencesViewModel>())
        assertNotNull(koin.get<AccountInfoViewModel>())
        // The player counts the time with them
        assertNotNull(koin.get<ActivityRepository>())
        assertNotNull(koin.get<ActivityDao>())
    }

    // The phone's would offer the phone's update, and install it over an episode
    @Test
    fun the_about_pages_find_what_they_need() {
        val koin = realKoin()
        assertEquals(TvInstaller::class, koin.get<DownloadAndInstaller>()::class)
        assertFalse(koin.get<WantedUpdate>().isWanted)
        assertNotNull(koin.get<AppUpdateRepository>())
        assertNotNull(koin.get<ReleaseNotesRepository>())
        assertNotNull(koin.get<ExceptionViewModel>())
        assertNotNull(koin.get<WorkerInfoViewModel>())
        assertNotNull(koin.get<AboutLibraryBuilder>())
        val file = koin.get<KmpGenericInfo>().apkString
        assertEquals("animetv-noFirebase.apk", file(release()))
    }

    // Not only a TvInstaller, but one that knows what the user is busy with
    @Test
    fun the_update_is_installed_only_when_nobody_is_busy() {
        val koin = realKoin()
        val context = ApplicationProvider.getApplicationContext<Application>()
        val file = File(context.cacheDir, "update.apk")
        shadowOf(context.packageManager).setPackageArchiveInfo(file.path, PackageInfo().apply { packageName = context.packageName })
        val activity = object : LifecycleOwner {
            override val lifecycle = LifecycleRegistry(this)
        }
        koin.get<TvFront>().follow(activity.lifecycle)
        val installer = koin.get<DownloadAndInstaller>()
        assertFalse(installer.mayInstall(file))
        activity.lifecycle.currentState = Lifecycle.State.RESUMED
        assertTrue(installer.mayInstall(file))
        koin.get<Navigation3Actions>().navigate(VideoScreen("https://videos.example/1.mp4", "Part 1", true, ""))
        assertFalse(installer.mayInstall(file))
        assertEquals(TvDownloads::class, koin.get<DownloadStateInterface>()::class)
    }

    @Test
    fun a_computer_may_ask_only_when_it_covers_nothing() {
        val koin = realKoin()
        val activity = object : LifecycleOwner {
            override val lifecycle = LifecycleRegistry(this)
        }
        koin.get<TvFront>().follow(activity.lifecycle)
        val typing = koin.get<LinkTyping>()
        val server = koin.get<LinkServer>()
        assertFalse(server.mayAsk())
        activity.lifecycle.currentState = Lifecycle.State.RESUMED
        assertTrue(server.mayAsk())

        // The search has no text panel
        val input = typing.newInput(onText = {}, onDone = {})
        typing.show(input, TypingField(0, "Search", "", isPassword = false, isSingleLine = true, isLink = false))
        assertFalse(server.mayAsk())
        typing.close(input)
        assertTrue(server.mayAsk())

        koin.get<Navigation3Actions>().navigate(VideoScreen("https://videos.example/1.mp4", "Part 1", true, ""))
        assertFalse(server.mayAsk())
    }

    // region The links of the notifications

    private val main = shadowOf(Looper.getMainLooper())

    private fun runMainUntil(condition: () -> Boolean) = runBlocking {
        withTimeout(10_000) {
            while (!condition()) {
                main.idle()
                yield()
            }
        }
    }

    /** What the app gets when [startDownload] or the notification itself is pressed. */
    private fun Koin.updateLink(startDownload: Boolean): Intent {
        val info = get<GenericAnimeTv>()
        val context = ApplicationProvider.getApplicationContext<Application>()
        return shadowOf(info.deepLink(context, info.deepLinkAppUpdateUri(startDownload), cancelNotificationId = 12)).savedIntent
    }

    private fun usedTv() = realKoin().also { runBlocking { it.get<DataStoreHandling>().hasGoneThroughOnboarding.set(true) } }

    private val updatePage = Screen.AppUpdate(startDownload = false)

    @Test
    fun the_notification_opens_the_update() {
        val koin = usedTv()
        val navigation = koin.get<Navigation3Actions>()
        koin.get<TvLinks>().follow(koin.updateLink(startDownload = false))
        runMainUntil { navigation.backStack.last() == updatePage }
        assertFalse(koin.get<WantedUpdate>().isWanted)
    }

    @Test
    fun download_on_the_notification_starts_it() {
        val koin = usedTv()
        val context = ApplicationProvider.getApplicationContext<Application>()
        val notifications = context.getSystemService(NotificationManager::class.java)
        notifications.notify(12, Notification())
        val navigation = koin.get<Navigation3Actions>()
        val intent = koin.updateLink(startDownload = true)
        koin.get<TvLinks>().follow(intent)
        runMainUntil { navigation.backStack.last() == updatePage }
        assertTrue(koin.get<WantedUpdate>().isWanted)
        // Its button doesn't take it away
        assertEquals(0, shadowOf(notifications).size())

        // From the list of recent apps, Android sends the same again, whenever that is
        koin.get<WantedUpdate>().isWanted = false
        navigation.popBackStack()
        notifications.notify(12, Notification())
        koin.get<TvLinks>().follow(koin.updateLink(startDownload = true).addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY))
        // By then it would have opened the page
        koin.get<TvLinks>().follow(Intent(Intent.ACTION_VIEW, koin.get<GenericAnimeTv>().deepLinkDailyOverviewUri()))
        runMainUntil { navigation.backStack.last() == Screen.DailyOverview() }
        assertFalse(updatePage in navigation.backStack)
        assertFalse(koin.get<WantedUpdate>().isWanted)
        assertEquals(1, shadowOf(notifications).size())
    }

    @Test
    fun a_page_that_does_not_open_leaves_no_wish() {
        val koin = usedTv()
        val navigation = koin.get<Navigation3Actions>()
        val wanted = koin.get<WantedUpdate>()
        val video = VideoScreen("https://videos.example/1.mp4", "Part 1", true, "")
        navigation.navigate(video)
        fun assertDropped() {
            var isNext = false
            navigation.popBackStack()
            koin.get<SetupPages>().openOnTop { isNext = true }
            runMainUntil { isNext }
            assertEquals(listOf<NavKey>(TvHome), navigation.backStack.toList())
            assertFalse(wanted.isWanted)
        }
        koin.get<TvLinks>().follow(koin.updateLink(startDownload = true))
        // The video is still in front then
        main.idle()
        assertDropped()

        navigation.navigate(video)
        wanted.isWanted = true
        koin.get<TvLinks>().goOnWithUpdate()
        main.idle()
        assertDropped()
    }

    @Test
    fun a_stored_wish_opens_the_page_again() {
        val koin = usedTv()
        val navigation = koin.get<Navigation3Actions>()
        koin.get<TvLinks>().goOnWithUpdate()
        koin.get<WantedUpdate>().isWanted = true
        koin.get<TvLinks>().goOnWithUpdate()
        runMainUntil { navigation.backStack.last() == updatePage }
        assertTrue(koin.get<WantedUpdate>().isWanted)
        assertEquals(listOf(TvHome, updatePage), navigation.backStack.toList())
    }

    // endregion

    /** What the daily look for an update leaves behind. */
    private fun notificationsAfterCheck(updates: AppUpdateRepository): List<Notification> {
        val koin = realKoin(module { single { updates } })
        val context = ApplicationProvider.getApplicationContext<Application>()
        val worker = TestListenableWorkerBuilder<AppCheckWorker>(context).setWorkerFactory(object : WorkerFactory() {
            override fun createWorker(appContext: Context, workerClassName: String, workerParameters: WorkerParameters) =
                AppCheckWorker(appContext, workerParameters, koin.get(), koin.get(), koin.get())
        }).build()
        runBlocking { withTimeout(10_000) { worker.doWork() } }
        return shadowOf(context.getSystemService(NotificationManager::class.java)).allNotifications.also { koin.close() }
    }

    @Test
    fun the_daily_check_only_tells_of_the_tvs_own_file() {
        assertEquals(emptyList<Notification>(), notificationsAfterCheck(testUpdates(site(HttpStatusCode.NotFound, size = 9))))
        assertEquals(emptyList<Notification>(), notificationsAfterCheck(testUpdates(site(status = null))))
        val shown = notificationsAfterCheck(testUpdates()).single()
        assertTrue("${shown.extras.getCharSequence(Notification.EXTRA_TITLE)}", "34.1.0" in shown.extras.getCharSequence(Notification.EXTRA_TITLE)!!)
        val link = shadowOf(shown.actions.single().actionIntent).savedIntent
        assertEquals("animeworldtv", link.data!!.scheme)
        assertEquals(MainActivity::class.java.name, link.component!!.className)
    }

    @Test
    fun the_data_pages_find_what_they_need() {
        val koin = realKoin()
        assertEquals(BackupWorkState(), koin.get<BackupWork>().state.value)
        assertNotNull(koin.get<BackupPlaces>())
        assertNotNull(koin.get<TvStorage>())
        // Each part has something that writes and reads it
        val parts = koin.getAll<BackupProcessor>().map { it.fileName }
        assertEquals(emptySet<String>(), BackupParts.keys - parts.toSet())
    }

    @Test
    fun a_restored_backup_leaves_out_its_step_of_the_setup() {
        val drives = TestDrives()
        val koin = realKoin(module { single { EpisodeFiles(drives.context) { flowOf(emptyList()) } } })
        try {
            val onboarding = koin.get<TvOnboarding>()
            fun waitUntil(condition: () -> Boolean) = runBlocking {
                withTimeout(10_000) {
                    while (!condition()) {
                        shadowOf(Looper.getMainLooper()).idle()
                        yield()
                    }
                }
            }
            onboarding.start(withPhone = true)
            waitUntil { OnboardingStep.Data in onboarding.way.value }
            val folder = koin.get<BackupPlaces>().drives().first().folder.apply { mkdirs() }
            val file = File(folder, "a.zip")
            ZipOutputStream(file.outputStream()).use {
                it.putNextEntry(ZipEntry("favorites.json"))
                it.write("""[{"title":"T","description":"","url":"u","imageUrl":"","source":"s"}]""".toByteArray())
            }
            koin.get<BackupWork>().restore(file.path, setOf("favorites.json"))
            waitUntil { OnboardingStep.Data !in onboarding.way.value }
        } finally {
            drives.delete()
        }
    }

    /** What [block] sees in a new process. The activity isn't on the screen, so nothing is drawn and nobody can connect. */
    private fun inNewProcess(preferences: DataStore<Preferences>, state: Bundle?, block: Koin.(ActivityController<MainActivity>) -> Unit) {
        val koin = realKoin()
        otakuDataStore = preferences
        // A first run that isn't over
        runBlocking { DataStoreHandling().tvSetupStarted.set(true) }
        startKoin(checkNotNull(started))
        val activity = Robolectric.buildActivity(MainActivity::class.java)
        try {
            activity.create(state)
            koin.block(activity)
        } finally {
            activity.destroy()
            stopKoin()
        }
    }

    // Another activity of the same process would find the step without a saved state
    @Test
    fun the_activity_brings_a_step_back_after_android_ended_the_process() {
        val preferences = TestPreferences()
        val state = Bundle()
        inNewProcess(preferences, state = null) { activity ->
            runMainUntil { get<SetupPages>().isReady.value }
            assertEquals(listOf(WelcomeKey), get<Navigation3Actions>().backStack.toList())
            get<SetupPages>().useRemote()
            get<TvOnboarding>().next()
            activity.saveInstanceState(state)
        }
        inNewProcess(preferences, state) {
            runMainUntil { get<SetupPages>().isReady.value }
            assertEquals(listOf(WelcomeKey, OnboardingKey), get<Navigation3Actions>().backStack.toList())
            assertEquals(OnboardingStep.Sources, get<TvOnboarding>().step.value)
        }
    }

    // Reading the backups and the key store would only slow the start down
    @Test
    fun a_tv_in_use_makes_nothing_for_the_setup() {
        val made = CopyOnWriteArrayList<String>()
        val koin = realKoin(module { single<BackupWork> { made += "backups"; error("Not needed") } })
        runBlocking { koin.get<DataStoreHandling>().hasGoneThroughOnboarding.set(true) }
        val pages = koin.get<SetupPages>()
        runMainUntil { pages.isReady.value }
        runDefaultDispatcher()
        assertEquals(emptyList<String>(), made)
        pages.runAgain()
        pages.useRemote()
        runMainUntil { made.isNotEmpty() }
    }

    /** Everything that shows what was watched, as the app makes it. */
    @Test
    fun the_history_is_without_what_is_incognito() {
        val yesterday = System.currentTimeMillis() - 24 * 60 * 60 * 1_000L
        val urls = listOf("/shown", "/hidden")
        val recent = urls.map { RecentModel(it, "", it, "", "hoshi") }
        val history = proxy<HistoryDao> { method, args ->
            when (method) {
                "getRecentlyViewed" -> flowOf(recent)
                "getAllRecentlyViewedSync" -> recent
                "getRecentByUrl" -> recent.find { it.url == args[0] }
                else -> error(method)
            }
        }
        val items = proxy<ItemDao> { method, _ ->
            when (method) {
                "getAllIncognitoSources" -> flowOf(listOf(IncognitoSource("/hidden", "Hidden", isIncognito = true)))
                "getChaptersWatchedBetween" -> urls.map { ChapterWatched("$it/1", "Part 1", it, createdAt = yesterday) }
                "getFavoritesByUrls", "getAllChaptersSync", "getNotificationsCreatedBetween" -> emptyList<Any>()
                else -> error(method)
            }
        }
        val koin = realKoin(module {
            single<HistoryDao> { history }
            single<ItemDao> { items }
        })
        val dispatcher = newSingleThreadContext("main")
        Dispatchers.setMain(dispatcher)
        try {
            runBlocking {
                val viewModel = withContext(dispatcher) { koin.get<HistoryViewModel>() }
                withTimeout(10_000) {
                    withContext(dispatcher) { while (viewModel.isLoading) delay(5) }
                    assertEquals(listOf("/shown"), withContext(dispatcher) { viewModel.items.map { it.url } })
                    val facts = koin.get<DailyFactsBuilder>().yesterday()
                    assertEquals(listOf("/shown"), facts.titles.map { it.url })
                    assertTrue(facts.hidesTitles)
                }
                withContext(dispatcher) { viewModel.viewModelScope.cancel() }
            }
        } finally {
            Dispatchers.resetMain()
            dispatcher.close()
        }
    }

    @Test
    fun continue_watching_keeps_fifty_shows() {
        val saved = Channel<List<Any?>>(Channel.UNLIMITED)
        val history = proxy<HistoryDao> { method, args -> saved.trySend(listOf(method, args[1])).let { } }
        val items = proxy<ItemDao> { method, _ -> if (method == "getIncognitoSourceSync") null else error(method) }
        val koin = realKoin(module {
            single<HistoryDao> { history }
            single<ItemDao> { items }
        })
        val source = object : KmpApiService {
            override val baseUrl = "https://hoshi.example"
            override val serviceName = "hoshi"
        }
        val episode = KmpChapterModel("Part 1", "/lantern/1", "", "/lantern", source)
        val show = KmpInfoModel("Lantern Road", "", "/lantern", "", listOf(episode), emptyList(), emptyList(), source)

        koin.get<ContinueWatchingLog>().save(NowPlaying(show, episode), 500, 1_000)

        assertEquals(listOf("saveNewestContinueWatching", 50), runBlocking { withTimeout(10_000) { saved.receive() } })
    }

    @Test
    fun the_installer_waits_for_the_end_of_a_video() {
        val koin = realKoin()
        val activity = object : LifecycleOwner {
            override val lifecycle = LifecycleRegistry(this)
        }
        koin.get<TvFront>().follow(activity.lifecycle)
        activity.lifecycle.currentState = Lifecycle.State.RESUMED
        val navigation = koin.get<Navigation3Actions>()
        navigation.navigate(VideoScreen("https://videos.example/1.mp4", "Part 1", true, ""))
        val installer = koin.get<ExtensionInstaller>()
        val scope = CoroutineScope(Dispatchers.Unconfined)
        val prompt = scope.async { installer.awaitFront() }
        assertFalse(prompt.isCompleted)
        navigation.popBackStack()
        Snapshot.sendApplyNotifications()
        assertTrue(runBlocking { withTimeout(10_000) { prompt.await() } })
        scope.cancel()
    }

    /** Android can start it in a process where the app was never opened. */
    @Test
    fun the_screensaver_starts_nothing_of_the_app() {
        val koin = realKoin(module {
            single<HistoryDao> { proxy<HistoryDao> { _, _ -> flowOf(emptyList<Any>()) } }
            single<ItemDao> { proxy<ItemDao> { _, _ -> flowOf(emptyList<Any>()) } }
            single<ListDao> { proxy<ListDao> { _, _ -> flowOf(emptyList<Any>()) } }
            single<ActivityDao> { proxy<ActivityDao> { _, _ -> flowOf(null) } }
        })
        Dispatchers.setMain(Dispatchers.Unconfined)
        try {
            listOf(koin.get<CoverCarouselViewModel>(), koin.get<StatsDashboardViewModel>(), koin.get<HistoryFeedViewModel>())
                .forEach { it.viewModelScope.cancel() }
        } finally {
            Dispatchers.resetMain()
        }
        assertNotNull(koin.get<NewSettingsHandling>())
        listOf(
            LinkHost::class, LinkServer::class, SetupReceiver::class, AccountWork::class, SyncManager::class, Navigation3Actions::class,
            TvAppearance::class,
        ).forEach { assertFalse("$it", koin.isCreated(it)) }
    }

    private fun setMemory(bytes: Long) {
        val manager = ApplicationProvider.getApplicationContext<Application>().getSystemService(ActivityManager::class.java)
        shadowOf(manager).setMemoryInfo(ActivityManager.MemoryInfo().apply { totalMem = bytes })
    }

    @OptIn(KoinInternalApi::class)
    private fun Koin.isCreated(type: KClass<*>): Boolean =
        instanceRegistry.instances.getValue(indexKey(type, null, scopeRegistry.rootScope.scopeQualifier)).isCreated(null)

    @Test
    fun a_small_tv_has_nothing_of_ai() {
        setMemory(2_000_000_000)
        val koin = realKoin()
        assertFalse(koin.get<TvAi>().fits)
        assertSame(NoAiText, koin.get<AiText>())
        assertNotNull(koin.get<Backup>())
        runBlocking {
            koin.get<ModelChoiceMigration>().run()
            assertEquals(SummaryEngineId.Template, koin.get<EngineResolver>().resolve(SummaryEngineId.entries) { null }.id)
        }
        listOf(LocalModelRunner::class, LocalModels::class, NanoEngine::class, ModelDownloads::class, ModelPickerActions::class, ModelImporter::class)
            .forEach { assertFalse("$it", koin.isCreated(it)) }
    }

    @Test
    fun a_large_tv_has_the_models() {
        setMemory(3_800_000_000)
        val koin = realKoin()
        assertTrue(koin.get<TvAi>().fits)
        assertTrue(koin.get<AiText>() is DefaultAiText)
        assertTrue(koin.get<ModelPickerActions>() is TvModelPicker)
        assertNotNull(koin.get<ModelDownloader>())
        assertNotNull(koin.get<EngineResolver>())
    }

    /** Loads nothing. An answer ends once [gate] is complete. */
    private class TestRuntime : LlmRuntime {
        var gate = CompletableDeferred<Unit>()
        val opened = MutableStateFlow(0)
        val closed = MutableStateFlow(0)

        override suspend fun open(file: File, fast: Boolean): LlmSession {
            opened.update { it + 1 }
            return object : LlmSession {
                override fun generate(system: String, user: String) = flow {
                    gate.await()
                    emit("OK")
                }

                override suspend fun close() = closed.update { it + 1 }
            }
        }
    }

    private val runtime = TestRuntime()

    /** A TV that is large enough, with the file of a model that wasn't tested yet. */
    private fun aiKoin(vararg replaced: Module): Koin {
        setMemory(3_800_000_000)
        File(ApplicationProvider.getApplicationContext<Application>().filesDir, "models/catalog/${ModelCatalog.qwen3Light.fileName}").apply {
            parentFile!!.mkdirs()
            writeText("model")
        }
        return realKoin(
            module {
                single<LlmRuntime> { runtime }
                single { TvAi(DeviceSpecs(3_800_000_000, runsLocalModels = true)) {} }
            },
            *replaced,
        )
    }

    private fun Koin.startEpisode() {
        get<Navigation3Actions>().navigate(VideoScreen("https://videos.example/1.mp4", "Part 1", true, ""))
        Snapshot.sendApplyNotifications()
    }

    private fun Koin.endEpisode() {
        get<Navigation3Actions>().popBackStack()
        Snapshot.sendApplyNotifications()
    }

    private fun aTestStopsForAnEpisode(koin: Koin, test: suspend () -> Unit) = runBlocking {
        withTimeout(20_000) {
            val testing = launch(Dispatchers.IO) { test() }
            runtime.opened.first { it == 1 }
            koin.startEpisode()
            runtime.closed.first { it == 1 }
            assertTrue(testing.isActive)
            assertEquals(1, runtime.opened.value)
            runtime.gate.complete(Unit)
            koin.endEpisode()
            testing.join()
            assertEquals(2, runtime.opened.value)
            assertEquals(2, runtime.closed.value)
            assertEquals(listOf(AiModelId.Qwen3Light), koin.get<LocalModels>().ready().map { it.id })
        }
    }

    @Test
    fun a_test_by_hand_stops_for_an_episode() {
        val koin = aiKoin()
        aTestStopsForAnEpisode(koin) { koin.get<ModelPickerActions>().check(AiModelId.Qwen3Light, RunMode.Slow) }
    }

    // One that counted as failed would delete the model
    @Test
    fun the_test_after_a_download_stops_for_an_episode() {
        val koin = aiKoin()
        val spec = ModelCatalog.qwen3Light.copy(
            sizeBytes = 5,
            sha256 = MessageDigest.getInstance("SHA-256").digest("model".toByteArray()).toHexString(),
        )
        val states = CopyOnWriteArrayList<DownloadState>()
        aTestStopsForAnEpisode(koin) { assertTrue(koin.get<ModelDownloader>().install(spec) { states += it }) }
        assertEquals(listOf<DownloadState>(DownloadState.Checking), states)
    }

    @Test
    fun an_episode_unloads_the_model() {
        val koin = aiKoin()
        runtime.gate.complete(Unit)
        // It is kept for a while after an answer
        koin.get<LocalModelRunner>().setBackground(false)
        runBlocking {
            withTimeout(20_000) {
                val models = koin.get<LocalModels>()
                koin.get<ModelPickerActions>().check(AiModelId.Qwen3Light, RunMode.Slow)
                assertEquals(listOf("OK"), models.generate("", "").toList())
                assertEquals(2, runtime.opened.value)
                assertEquals(1, runtime.closed.value)
                koin.startEpisode()
                runtime.closed.first { it == 2 }
            }
        }
    }

    @Test
    fun the_start_of_the_app_looks_for_models_only_where_they_run() {
        fun startsAi(memory: Long): Boolean {
            setMemory(memory)
            val app = koinApplication { modules(module { single { TvAi(androidDeviceSpecs(ApplicationProvider.getApplicationContext())) {} } }) }
            startKoin(app)
            return try {
                ReflectionHelpers.callInstanceMethod(AnimeWorldTV(), "getStartsAi")
            } finally {
                stopKoin()
            }
        }
        assertFalse(startsAi(2_000_000_000))
        assertTrue(startsAi(3_800_000_000))
    }

    // Its own ways to an answer don't know of an episode
    @Test
    fun gemini_nano_answers_only_as_an_engine() {
        val prompts = CopyOnWriteArrayList<String>()
        val nano = object : SummaryEngine {
            override val id = SummaryEngineId.Nano
            override val onDevice = true
            override suspend fun label() = "Nano"
            override suspend fun status() = EngineStatus.Ready
            override fun summarize(facts: DailyFacts): Flow<String> = error("unused")
            override fun generate(system: String, user: String) = flow {
                prompts += user
                emit("- A road")
            }
        }
        val koin = aiKoin(module {
            // The last one that Koin finds counts, in no order that is known. The real one is among them.
            repeat(20) { single<SummaryEngine>(named("nano$it")) { nano } }
            single<NanoTools> {
                object : NanoTools {
                    override suspend fun isReady(task: NanoTask, inputLength: Int) = true
                    override fun run(task: NanoTask, input: String): Flow<String> = flowOf("- By the tools")
                }
            }
        })
        val text = "A street with lanterns. ".repeat(30)
        assertEquals(listOf("- A road"), runBlocking { withTimeout(10_000) { koin.get<AiText>().run(AiFeature.Tldr, text).toList() } })
        assertEquals(1, prompts.size)
    }

    /** What starts by itself may ask a model about the others, but not about Harbor. */
    @Test
    fun nothing_incognito_goes_to_a_model() {
        val ai = TestAi(AiFeature.SuggestedListMoods to "cozy", AiFeature.UpdateSummary to "Ember has news.")
        fun updated(title: String) = NotificationItem(
            id = title.hashCode(), url = "/$title", summaryText = "$title · 1 new episode: Part 4", notiTitle = title,
            imageUrl = "", source = "hoshi", contentTitle = title, createdAt = System.currentTimeMillis(),
        )
        val items = proxy<ItemDao> { method, _ ->
            when (method) {
                "getAllIncognitoSources" -> flowOf(listOf(IncognitoSource("/Harbor", "Harbor", isIncognito = true)))
                "getAllNotificationsFlow" -> flowOf(listOf(updated("Ember"), updated("Lantern"), updated("Harbor")))
                "getAllNotificationCount" -> flowOf(3)
                "moodsFlow" -> flowOf(null)
                "favoriteMoodRows", "listMoodsFlow", "allMoodRows" -> flowOf(emptyList<Any>())
                else -> error(method)
            }
        }
        val report = UpdateCheckReport(
            startedAt = 0, finishedAt = System.currentTimeMillis(), favoriteCount = 2, checkedCount = 2, updatedCount = 2,
            sourceFailures = emptyList(), itemFailures = emptyList(),
        )
        val koin = aiKoin(module {
            single<AiText> { ai }
            single<ItemDao> { items }
            single<ListDao> { proxy { method, _ -> if (method == "getAllLists") flowOf(emptyList<Any>()) else error(method) } }
            single<UpdateCheckReportStore> {
                object : UpdateCheckReportStore {
                    override val report = flowOf(report)
                    override suspend fun current() = report
                    override suspend fun save(report: UpdateCheckReport) = Unit
                }
            }
        })
        fun lists(title: String) = koin.get<ListFit>().lists(TitleCard("/$title", title, "", "/$title", "", "hoshi", null))
        runBlocking {
            withTimeout(10_000) {
                assertEquals(emptyList<Any>(), lists("Harbor").toList())
                assertEquals(emptyList<String>(), ai.prompts)
                lists("Ember").first { ai.prompts.isNotEmpty() }
                assertTrue("Ember" in ai.prompts.single())
            }
        }
        ai.prompts.clear()
        val dispatcher = newSingleThreadContext("main")
        Dispatchers.setMain(dispatcher)
        try {
            runBlocking {
                val viewModel = withContext(dispatcher) { koin.get<NotificationScreenViewModel>() }
                val shown = launch { viewModel.updateSummary.collect {} }
                withTimeout(10_000) { while (ai.prompts.isEmpty()) delay(5) }
                assertTrue("Ember" in ai.prompts.single())
                assertFalse("Harbor" in ai.prompts.single())
                shown.cancel()
                withContext(dispatcher) { viewModel.viewModelScope.cancel() }
            }
        } finally {
            Dispatchers.resetMain()
            dispatcher.close()
        }
    }

    private inline fun <reified T> proxy(crossinline answer: (String, Array<Any?>) -> Any?) =
        Proxy.newProxyInstance(javaClass.classLoader, arrayOf(T::class.java)) { _, method, args ->
            answer(method.name, arrayOf(*args.orEmpty()))
        } as T

    private fun isPhoneOnly(key: String) = "VideoViewerRoute" in key || "anime.shared.cast." in key

    /** The definition keys of this module and everything it includes. */
    @OptIn(KoinInternalApi::class)
    private fun Module.allKeys(): List<String> = mappings.keys.toList() + includedModules.flatMap { it.allKeys() }
}
