package com.programmersbox.animeworldtv.setup

import android.app.Application
import android.content.Context
import android.os.Looper
import androidx.startup.AppInitializer
import androidx.startup.Initializer
import androidx.test.core.app.ApplicationProvider
import androidx.work.testing.WorkManagerTestInitHelper
import com.programmersbox.animeworldtv.AnimeWorldTV
import com.programmersbox.animeworldtv.home.TvHome
import com.programmersbox.animeworldtv.onboarding.OnboardingStep
import com.programmersbox.animeworldtv.onboarding.TvOnboarding
import com.programmersbox.datastore.DataStoreHandling
import com.programmersbox.datastore.NewSettingsHandling
import com.programmersbox.datastore.otakuDataStore
import com.programmersbox.favoritesdatabase.DbModel
import com.programmersbox.favoritesdatabase.ItemDao
import com.programmersbox.favoritesdatabase.ListDao
import com.programmersbox.kmpmodels.SourceRepository
import com.programmersbox.kmpuiviews.presentation.navactions.Navigation3Actions
import com.programmersbox.kmpuiviews.repository.ListRepository
import com.programmersbox.kmpuiviews.utils.AppConfig
import com.programmersbox.supabaseintegration.credentials.CredentialManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.GlobalContext
import org.koin.core.context.stopKoin
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers
import org.robolectric.util.ReflectionHelpers.ClassParameter
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/** With all that the app does by itself when it starts. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class NewTvTest {

    @Before
    fun start() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        // Both come before the app on a device
        val initializer = Class.forName("dev.jordond.connectivity.tools.ContextProviderInitializer")
        @Suppress("UNCHECKED_CAST")
        AppInitializer.getInstance(context).initializeComponent(initializer as Class<Initializer<Any>>)
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
        val app = AnimeWorldTV()
        ReflectionHelpers.callInstanceMethod<Unit>(Application::class.java, app, "attach", ClassParameter.from(Context::class.java, context))
        app.onCreate()
    }

    @After
    fun stop() = stopKoin()

    // One test, because the app keeps its files open
    @Test
    fun a_new_tv_and_one_in_use() {
        what_the_app_makes_itself_is_not_use()
        a_setup_run_again_changes_nothing()
    }

    private fun what_the_app_makes_itself_is_not_use() = runBlocking(Dispatchers.Default) {
        withTimeout(60.seconds) {
            val koin = GlobalContext.get()
            val use = koin.get<TvUse>()
            // Whether or not the list is there yet
            assertFalse(use.isUsed())
            while (koin.get<ListDao>().getAllCustomListItemsSync().isEmpty()) delay(1.milliseconds)
            assertEquals(listOf("For Later"), koin.get<ListDao>().getAllCustomListItemsSync().map { it.name })
            assertFalse(use.isUsed())

            val lists = koin.get<ListRepository>()
            lists.addToList(AppConfig.forLaterUuid!!, "Harbor", "", "https://hoshi.example/harbor", "", "hoshi")
            assertTrue(use.isUsed())
            lists.removeItem(koin.get<ListDao>().getAllCustomListInfoSync().single())
            assertFalse(use.isUsed())
            // Empty too, but somebody made it
            lists.create("Rainy days")
            assertTrue(use.isUsed())
        }
    }

    private fun a_setup_run_again_changes_nothing() {
        val koin = GlobalContext.get()
        fun waitUntil(condition: () -> Boolean) = runBlocking {
            withTimeout(20.seconds) {
                while (!condition()) {
                    shadowOf(Looper.getMainLooper()).idle()
                    delay(1.milliseconds)
                }
            }
        }

        fun stored() = runBlocking(Dispatchers.Default) {
            listOf(
                koin.get<ItemDao>().getAllFavoritesSync(),
                koin.get<ListDao>().getAllCustomListItemsSync(),
                koin.get<ListDao>().getAllCustomListInfoSync(),
                koin.get<SourceRepository>().list,
                koin.get<CredentialManager>().hasCredentials().first(),
                koin.get<NewSettingsHandling>().preferences.data.first(),
                otakuDataStore.data.first(),
            )
        }
        runBlocking(Dispatchers.Default) {
            koin.get<ItemDao>().insertFavorite(DbModel("Harbor", "", "https://hoshi.example/harbor", "", "hoshi"))
            koin.get<DataStoreHandling>().endTvSetup()
        }
        val navigation = koin.get<Navigation3Actions>()
        val pages = koin.get<SetupPages>()
        waitUntil { pages.isReady.value }
        assertEquals(listOf(TvHome), navigation.backStack.toList())
        val before = stored()

        pages.runAgain()
        assertEquals(listOf(TvHome, WelcomeKey), navigation.backStack.toList())
        pages.useRemote()
        val onboarding = koin.get<TvOnboarding>()
        val seen = mutableListOf(onboarding.step.value)
        while (onboarding.step.value != OnboardingStep.Done) {
            onboarding.next()
            seen += onboarding.step.value
        }
        assertEquals(OnboardingStep.entries, seen)
        onboarding.next()
        waitUntil { navigation.backStack.toList() == listOf(TvHome) }
        assertEquals(before, stored())
    }
}
