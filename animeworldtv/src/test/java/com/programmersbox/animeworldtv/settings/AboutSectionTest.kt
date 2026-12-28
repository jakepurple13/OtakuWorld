package com.programmersbox.animeworldtv.settings

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.datastore.core.DataStore
import com.programmersbox.anime.shared.episodeload.EpisodeLoader
import com.programmersbox.animeworldtv.about.testUpdates
import com.programmersbox.animeworldtv.account.proxy
import com.programmersbox.animeworldtv.data.DataPage
import com.programmersbox.animeworldtv.extensions.ExtensionInstalls
import com.programmersbox.animeworldtv.onboarding.TvOnboarding
import com.programmersbox.animeworldtv.player.TestPreferences
import com.programmersbox.animeworldtv.runUntil
import com.programmersbox.animeworldtv.settings.sections.AboutSection
import com.programmersbox.animeworldtv.setup.ExtensionInstaller
import com.programmersbox.animeworldtv.setup.ExtensionSetup
import com.programmersbox.animeworldtv.setup.SetupPages
import com.programmersbox.animeworldtv.setup.TvFront
import com.programmersbox.animeworldtv.setup.TvUse
import com.programmersbox.animeworldtv.setup.WelcomeKey
import com.programmersbox.datastore.DataStoreHandling
import com.programmersbox.datastore.NewSettingsHandling
import com.programmersbox.datastore.Settings
import com.programmersbox.datastore.SettingsSerializer
import com.programmersbox.datastore.otakuDataStore
import com.programmersbox.kmpmodels.SourceRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.compose.KoinIsolatedContext
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** What leads on from the section. The whole way back and forth is in `TvRootTest`. */
@RunWith(RobolectricTestRunner::class)
@Config(
    application = Application::class,
    sdk = [34],
    qualifiers = "w960dp-h540dp-land-television-notouch",
)
class AboutSectionTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()
    private val page by lazy { DataPage(compose) }

    @Before
    fun aTvInUse() {
        otakuDataStore = TestPreferences()
        runBlocking { DataStoreHandling().hasGoneThroughOnboarding.set(true) }
    }

    @Test
    fun run_setup_again() {
        val installer = proxy<ExtensionInstaller>()
        val setup = ExtensionSetup(installer)
        val sources = SourceRepository()
        val stored = DataStoreHandling()
        val onboarding = TvOnboarding(page.navigation, stored, MutableStateFlow(null), setup, ExtensionInstalls(installer), sources)
        val settings = object : DataStore<Settings> {
            override val data = flowOf(SettingsSerializer().defaultValue)
            override suspend fun updateData(transform: suspend (Settings) -> Settings) = error("Nothing may be stored")
        }
        val use = TvUse(proxy(), proxy(), proxy(), NewSettingsHandling(settings), sources, { emptyList() }) { false }
        val pages = SetupPages(
            page.navigation, MutableStateFlow(null), stored, setup, TvFront(page.navigation, EpisodeLoader()), use, onboarding,
        )
        val koin = koinApplication { modules(module { single { testUpdates() }; single { pages } }) }
        page.show { KoinIsolatedContext(koin) { AboutSection.Content(Modifier) } }
        compose.runUntil { pages.isReady.value }
        page.waitForFocus("App update")
        page.goTo("Run setup again")
        page.waitFor("Nothing is deleted or reset")
        page.ok()
        assertEquals(WelcomeKey, page.navigation.backStack.last())
        // A second press, before the page has changed
        page.ok()
        assertEquals(1, page.navigation.backStack.count { it == WelcomeKey })
        assertFalse(runBlocking { stored.tvSetupStarted.get() })
    }
}
