package com.programmersbox.kmpuiviews.presentation.settings.translationhub

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelStore
import com.programmersbox.kmpuiviews.presentation.navactions.NavigationActions
import com.programmersbox.kmpuiviews.testing.EveryPlatformFeature
import com.programmersbox.kmpuiviews.testing.clearAndJoin
import com.programmersbox.kmpuiviews.testing.createTestNewSettingsHandling
import com.programmersbox.kmpuiviews.translation.TranslationHubOptions
import com.programmersbox.kmpuiviews.utils.LocalNavActions
import com.programmersbox.kmpuiviews.utils.LocalNavHostPadding
import com.programmersbox.sharedcomponents.repository.ChangingSettingsRepository
import org.koin.compose.KoinIsolatedContext
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import java.lang.reflect.Proxy
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class TranslationHubSectionTest {
    private val viewModelStore = ViewModelStore()

    @AfterTest
    fun tearDown() {
        viewModelStore.clearAndJoin()
    }

    private val actions = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(NavigationActions::class.java)) { _, _, _ -> null } as NavigationActions

    private fun ComposeUiTest.showHub(options: TranslationHubOptions) {
        val viewModel = TranslationHubViewModel(createTestNewSettingsHandling(), null)
        viewModelStore.put("hub", viewModel)
        val koinModule = module {
            single { options }
            single { ChangingSettingsRepository() }
        }
        setContent {
            KoinIsolatedContext(remember { koinApplication { modules(koinModule) } }) {
                CompositionLocalProvider(LocalNavActions provides actions, LocalNavHostPadding provides PaddingValues(0.dp)) {
                    MaterialTheme { TranslationHubScreen(vm = viewModel, features = EveryPlatformFeature) }
                }
            }
        }
    }

    @Test
    fun `an app's section shows on the hub`() = runComposeUiTest {
        showHub(TranslationHubOptions(section = { Text("Novel reader") }))
        onNodeWithText("Novel reader").assertIsDisplayed()
        // Between the default language row and "More"
        val section = onNodeWithText("Novel reader").getUnclippedBoundsInRoot()
        assertTrue(onNodeWithText("Translate to").getUnclippedBoundsInRoot().top < section.top)
        assertTrue(section.top < onNodeWithText("More").getUnclippedBoundsInRoot().top)
    }

    @Test
    fun `a hub without a section shows none`() = runComposeUiTest {
        showHub(TranslationHubOptions())
        onNodeWithText("Translate to").assertIsDisplayed()
        onNodeWithText("Novel reader").assertDoesNotExist()
    }
}
