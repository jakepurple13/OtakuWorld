package com.programmersbox.animeworldtv.shell

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.datastore.core.DataStore
import com.programmersbox.animeworldtv.press
import com.programmersbox.datastore.NewSettingsHandling
import com.programmersbox.datastore.Settings
import com.programmersbox.favoritesdatabase.BlurHashDao
import com.programmersbox.favoritesdatabase.HistoryDao
import com.programmersbox.favoritesdatabase.ItemDao
import com.programmersbox.kmpmodels.SourceRepository
import com.programmersbox.kmpuiviews.DateTimeFormatHandler
import com.programmersbox.kmpuiviews.presentation.Screen
import com.programmersbox.kmpuiviews.presentation.navactions.Navigation3Actions
import com.programmersbox.kmpuiviews.repository.CurrentSourceRepository
import com.programmersbox.kmpuiviews.utils.LocalCurrentSource
import com.programmersbox.kmpuiviews.utils.LocalNav3Actions
import com.programmersbox.kmpuiviews.utils.LocalNavActions
import com.programmersbox.kmpuiviews.utils.LocalSettingsHandling
import com.programmersbox.kmpuiviews.utils.LocalWindowSizeClass
import com.programmersbox.sharedcomponents.notifier.DefaultInAppNotifier
import com.programmersbox.sharedcomponents.notifier.InAppNotifier
import kotlinx.coroutines.flow.emptyFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.compose.KoinIsolatedContext
import org.koin.core.annotation.KoinExperimentalAPI
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import org.koin.dsl.navigation3.navigation
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.lang.reflect.Proxy

/** The real root with the real navigation graph. */
@RunWith(RobolectricTestRunner::class)
@Config(
    application = Application::class,
    sdk = [34],
    qualifiers = "w960dp-h540dp-land-television-notouch",
)
class TvRootTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val actions = Navigation3Actions()
    private val settings = NewSettingsHandling(
        object : DataStore<Settings> {
            override val data = emptyFlow<Settings>()
            override suspend fun updateData(transform: suspend (Settings) -> Settings) = error("unused")
        }
    )
    private val currentSource = CurrentSourceRepository()

    private val surroundings = module {
        single { actions }
        single<InAppNotifier> { DefaultInAppNotifier() }
        single { settings }
        single { currentSource }
        single { SourceRepository() }
        single { DateTimeFormatHandler(compose.activity) }
        single<ItemDao> { unused() }
        single<BlurHashDao> { unused() }
        single<HistoryDao> { unused() }
    }

    private inline fun <reified T> unused() =
        Proxy.newProxyInstance(javaClass.classLoader, arrayOf(T::class.java)) { _, method, _ -> error(method) } as T

    @Test
    fun the_app_starts_on_browse_and_the_menu_reaches_every_destination() {
        val koin = koinApplication { modules(surroundings, tvNavGraph()) }
        compose.setContent { KoinIsolatedContext(koin) { TvRoot() } }
        compose.onNodeWithText("Browse is not built yet").assertIsFocused()

        compose.press(Key.DirectionLeft)
        compose.press(Key.DirectionDown)
        compose.press(Key.DirectionCenter)

        compose.onNodeWithText("Extensions is not built yet").assertIsFocused()
    }

    @OptIn(KoinExperimentalAPI::class)
    @Test
    fun screens_get_what_shared_code_reads() {
        var checked = false
        val screen = module {
            navigation<Screen.RecentScreen> {
                assertSame(actions, LocalNavActions.current)
                assertSame(actions, LocalNav3Actions.current)
                assertSame(settings, LocalSettingsHandling.current)
                assertSame(currentSource, LocalCurrentSource.current)
                assertEquals(WindowWidthSizeClass.Expanded, LocalWindowSizeClass.current.widthSizeClass)
                checked = true
            }
        }
        val koin = koinApplication { modules(surroundings, screen) }
        compose.setContent { KoinIsolatedContext(koin) { TvRoot() } }

        compose.runOnIdle { assertEquals(true, checked) }
    }
}
