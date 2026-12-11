package com.programmersbox.kmpuiviews.presentation.settings.translationmodels

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToKeyAction
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelStore
import com.programmersbox.kmpuiviews.testing.FakeTranslationModelHandler
import com.programmersbox.kmpuiviews.testing.clearAndJoin
import com.programmersbox.kmpuiviews.testing.createTestNewSettingsHandling
import com.programmersbox.kmpuiviews.translation.TranslationSettingsSection
import com.programmersbox.sharedcomponents.notifier.DefaultInAppNotifier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlin.test.AfterTest
import kotlin.test.Test

@OptIn(ExperimentalTestApi::class)
class TranslationScreenSectionsTest {

    private val viewModelStore = ViewModelStore()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val section = TranslationSettingsSection { Box(it.size(24.dp).testTag("extra")) }

    private fun viewModel(available: Boolean) =
        TranslationViewModel(FakeTranslationModelHandler(isAvailable = available), createTestNewSettingsHandling(), DefaultInAppNotifier(scope))
            .also { viewModelStore.put(System.identityHashCode(it).toString(), it) }

    @AfterTest
    fun tearDown() {
        viewModelStore.clearAndJoin()
        scope.cancel()
    }

    @Test
    fun extraSections_rendered() = runComposeUiTest {
        val vm = viewModel(available = true)
        setContent { MaterialTheme { TranslationScreen(vm, sections = listOf(section)) } }

        onNode(hasScrollToKeyAction()).performScrollToKey("section-0")
        onNodeWithTag("extra").assertIsDisplayed()
    }

    @Test
    fun extraSections_notRenderedWhenUnavailable() = runComposeUiTest {
        val vm = viewModel(available = false)
        setContent { MaterialTheme { TranslationScreen(vm, sections = listOf(section)) } }

        onNodeWithTag("extra").assertDoesNotExist()
    }
}
