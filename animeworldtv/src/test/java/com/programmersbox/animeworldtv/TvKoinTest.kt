package com.programmersbox.animeworldtv

import android.app.Application
import android.content.Context
import android.graphics.drawable.Drawable
import androidx.compose.runtime.snapshots.Snapshot
import androidx.datastore.core.DataStore
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.SavedStateHandle
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.test.core.app.ApplicationProvider
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.testing.WorkManagerTestInitHelper
import com.programmersbox.anime.shared.VideoScreen
import com.programmersbox.anime.shared.episodeload.EpisodeLoader
import com.programmersbox.anime.shared.cast.CastMediaServer
import com.programmersbox.anime.shared.link.LinkSync
import com.programmersbox.anime.shared.videos.VideoViewerRoute
import com.programmersbox.animeworldtv.home.TvHome
import com.programmersbox.animeworldtv.player.TestPreferences
import com.programmersbox.animeworldtv.setup.ExtensionInstaller
import com.programmersbox.animeworldtv.setup.NoCredentialSignIn
import com.programmersbox.animeworldtv.setup.NoKeyStore
import com.programmersbox.animeworldtv.setup.PullFirstEngine
import com.programmersbox.animeworldtv.setup.SetupReceiver
import com.programmersbox.animeworldtv.setup.SyncSignIn
import com.programmersbox.animeworldtv.setup.TvFront
import com.programmersbox.animeworldtv.shell.FullScreenMetadata
import com.programmersbox.animeworldtv.shell.TvDestination
import com.programmersbox.animeworldtv.shell.tvNavGraph
import com.programmersbox.datastore.otakuDataStore
import com.programmersbox.kmpuiviews.BuildType
import com.programmersbox.kmpuiviews.di.kmpModule
import com.programmersbox.kmpuiviews.domain.aimodel.ExitReasons
import com.programmersbox.kmpuiviews.domain.aimodel.LlmRuntime
import com.programmersbox.kmpuiviews.presentation.Screen
import com.programmersbox.kmpuiviews.presentation.navactions.Navigation3Actions
import com.programmersbox.kmpuiviews.presentation.navactions.NavigationActions
import com.programmersbox.kmpuiviews.workers.WorkerIcon
import com.programmersbox.kmpuiviews.utils.AppConfig
import com.programmersbox.sharedcomponents.Navigator
import com.programmersbox.supabaseintegration.credentials.CredentialManager
import com.programmersbox.supabaseintegration.credentials.CredentialSignIn
import com.programmersbox.supabaseintegration.sync.ConnectivityMonitor
import com.programmersbox.supabaseintegration.sync.SyncEngine
import com.programmersbox.supabaseintegration.sync.SyncManager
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
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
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
import org.robolectric.annotation.Config
import java.io.File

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
                EpisodeLoader::class,
                Drawable::class,
                ExitReasons::class,
                File::class,
                Flow::class,
                Function0::class,
                Function1::class,
                Function2::class,
                Function3::class,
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
    }

    /** The definitions of the app, on a device without a key store. */
    private fun realKoin(): Koin {
        val context = ApplicationProvider.getApplicationContext<Application>()
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
        otakuDataStore = TestPreferences()
        val online = object : ConnectivityMonitor {
            override val isOnline = MutableStateFlow(Connectivity.Status.Disconnected)
        }
        val app = module { includes(module { includes(tvAppModule) }, kmpModule, appModules, androidViewModels, tvNavGraph(), tvSyncModule) }
        return koinApplication(createEagerInstances = false) {
            androidContext(context)
            modules(
                app,
                module {
                    single<ConnectivityMonitor> { online }
                    single<Analytics> { NoOpAnalytics }
                    single { AppConfig("AnimeWorldTV", BuildType.NoFirebase, isDebug = true) }
                },
            )
        }.koin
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

    private fun isPhoneOnly(key: String) = "VideoViewerRoute" in key || "anime.shared.cast." in key

    /** The definition keys of this module and everything it includes. */
    @OptIn(KoinInternalApi::class)
    private fun Module.allKeys(): List<String> = mappings.keys.toList() + includedModules.flatMap { it.allKeys() }
}
