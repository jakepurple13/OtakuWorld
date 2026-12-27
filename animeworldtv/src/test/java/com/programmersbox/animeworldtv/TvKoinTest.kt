package com.programmersbox.animeworldtv

import android.app.ActivityManager
import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import android.graphics.drawable.Drawable
import androidx.compose.runtime.snapshots.Snapshot
import androidx.datastore.core.DataStore
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.test.core.app.ApplicationProvider
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.testing.WorkManagerTestInitHelper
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
import com.programmersbox.animeworldtv.ai.TvAi
import com.programmersbox.animeworldtv.ai.TvModelPicker
import com.programmersbox.animeworldtv.data.BackupParts
import com.programmersbox.animeworldtv.data.BackupPlaces
import com.programmersbox.animeworldtv.data.BackupWork
import com.programmersbox.animeworldtv.data.BackupWorkState
import com.programmersbox.animeworldtv.data.TvStorage
import com.programmersbox.animeworldtv.home.TvHome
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
import com.programmersbox.datastore.otakuDataStore
import com.programmersbox.favoritesdatabase.ActivityDao
import com.programmersbox.favoritesdatabase.ChapterWatched
import com.programmersbox.favoritesdatabase.HistoryDao
import com.programmersbox.favoritesdatabase.IncognitoSource
import com.programmersbox.favoritesdatabase.ItemDao
import com.programmersbox.favoritesdatabase.RecentModel
import com.programmersbox.kmpmodels.KmpApiService
import com.programmersbox.kmpmodels.KmpChapterModel
import com.programmersbox.kmpmodels.KmpInfoModel
import com.programmersbox.kmpuiviews.BuildType
import com.programmersbox.kmpuiviews.dailyoverview.NanoEngine
import com.programmersbox.kmpuiviews.di.kmpModule
import com.programmersbox.kmpuiviews.domain.aimodel.DeviceSpecs
import com.programmersbox.kmpuiviews.domain.aimodel.ExitReasons
import com.programmersbox.kmpuiviews.domain.aimodel.LlmRuntime
import com.programmersbox.kmpuiviews.domain.aimodel.LocalModelRunner
import com.programmersbox.kmpuiviews.domain.aimodel.LocalModels
import com.programmersbox.kmpuiviews.domain.aimodel.ModelChoiceMigration
import com.programmersbox.kmpuiviews.domain.aimodel.ModelDownloader
import com.programmersbox.kmpuiviews.domain.aimodel.ModelDownloads
import com.programmersbox.kmpuiviews.domain.aimodel.ModelPickerActions
import com.programmersbox.kmpuiviews.domain.aitext.AiText
import com.programmersbox.kmpuiviews.domain.aitext.DefaultAiText
import com.programmersbox.kmpuiviews.domain.aitext.modelimport.ModelImporter
import com.programmersbox.kmpuiviews.domain.dailyoverview.DailyFactsBuilder
import com.programmersbox.kmpuiviews.domain.dailyoverview.EngineResolver
import com.programmersbox.kmpuiviews.domain.dailyoverview.SummaryEngineId
import com.programmersbox.kmpuiviews.presentation.Screen
import com.programmersbox.kmpuiviews.presentation.history.HistoryViewModel
import com.programmersbox.kmpuiviews.presentation.navactions.Navigation3Actions
import com.programmersbox.kmpuiviews.presentation.navactions.NavigationActions
import com.programmersbox.kmpuiviews.presentation.settings.accountinfo.AccountInfoViewModel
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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.newSingleThreadContext
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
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
import org.koin.core.annotation.KoinExperimentalAPI
import org.koin.core.annotation.KoinInternalApi
import org.koin.core.definition.indexKey
import org.koin.core.module.Module
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import org.koin.dsl.navigation3.navigation
import org.koin.test.verify.verify
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers
import java.io.File
import java.lang.reflect.Proxy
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
        return koinApplication(createEagerInstances = false) {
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
        }.koin.also { koin = it }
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

    private inline fun <reified T> proxy(crossinline answer: (String, Array<Any?>) -> Any?) =
        Proxy.newProxyInstance(javaClass.classLoader, arrayOf(T::class.java)) { _, method, args ->
            answer(method.name, arrayOf(*args.orEmpty()))
        } as T

    private fun isPhoneOnly(key: String) = "VideoViewerRoute" in key || "anime.shared.cast." in key

    /** The definition keys of this module and everything it includes. */
    @OptIn(KoinInternalApi::class)
    private fun Module.allKeys(): List<String> = mappings.keys.toList() + includedModules.flatMap { it.allKeys() }
}
