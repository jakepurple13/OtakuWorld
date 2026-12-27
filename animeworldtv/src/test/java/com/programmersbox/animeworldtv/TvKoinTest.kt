package com.programmersbox.animeworldtv

import android.app.Application
import android.content.Context
import android.graphics.drawable.Drawable
import androidx.datastore.core.DataStore
import androidx.lifecycle.SavedStateHandle
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.programmersbox.anime.shared.VideoScreen
import com.programmersbox.anime.shared.cast.CastMediaServer
import com.programmersbox.anime.shared.videos.VideoViewerRoute
import com.programmersbox.animeworldtv.home.TvHome
import com.programmersbox.animeworldtv.setup.NoCredentialSignIn
import com.programmersbox.animeworldtv.setup.PullFirstEngine
import com.programmersbox.animeworldtv.shell.FullScreenMetadata
import com.programmersbox.animeworldtv.shell.TvDestination
import com.programmersbox.animeworldtv.shell.tvNavGraph
import com.programmersbox.kmpuiviews.BuildType
import com.programmersbox.kmpuiviews.di.kmpModule
import com.programmersbox.kmpuiviews.domain.aimodel.ExitReasons
import com.programmersbox.kmpuiviews.domain.aimodel.LlmRuntime
import com.programmersbox.kmpuiviews.presentation.Screen
import com.programmersbox.kmpuiviews.presentation.navactions.Navigation3Actions
import com.programmersbox.kmpuiviews.presentation.navactions.NavigationActions
import com.programmersbox.kmpuiviews.workers.WorkerIcon
import com.programmersbox.sharedcomponents.Navigator
import com.programmersbox.supabaseintegration.credentials.CredentialSignIn
import com.programmersbox.supabaseintegration.sync.SyncEngine
import com.programmersbox.telemetry.android.androidTelemetryModule
import com.programmersbox.uiviews.di.androidViewModels
import com.programmersbox.uiviews.di.appModules
import com.programmersbox.uiviews.di.kmpInterop
import io.ktor.client.engine.HttpClientEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Test
import org.koin.compose.navigation3.EntryProviderInstaller
import org.koin.core.annotation.KoinExperimentalAPI
import org.koin.core.annotation.KoinInternalApi
import org.koin.core.definition.indexKey
import org.koin.core.module.Module
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import org.koin.dsl.navigation3.navigation
import org.koin.test.verify.verify
import java.io.File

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

    private fun isPhoneOnly(key: String) = "VideoViewerRoute" in key || "anime.shared.cast." in key

    /** The definition keys of this module and everything it includes. */
    @OptIn(KoinInternalApi::class)
    private fun Module.allKeys(): List<String> = mappings.keys.toList() + includedModules.flatMap { it.allKeys() }
}
