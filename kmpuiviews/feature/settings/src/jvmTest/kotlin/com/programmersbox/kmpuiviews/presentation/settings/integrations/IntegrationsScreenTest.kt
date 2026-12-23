package com.programmersbox.kmpuiviews.presentation.settings.integrations

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.WindowSizeClass
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelStore
import com.programmersbox.kmpuiviews.domain.aimodel.AiModelId
import com.programmersbox.kmpuiviews.domain.aimodel.TileState
import com.programmersbox.kmpuiviews.presentation.navactions.NavigationActions
import com.programmersbox.kmpuiviews.presentation.settings.ai.AiSettingsViewModel
import com.programmersbox.kmpuiviews.presentation.settings.ai.AiSettingsViewModelTest
import com.programmersbox.kmpuiviews.presentation.settings.ai.modelTile
import com.programmersbox.kmpuiviews.testing.FakeAiText
import com.programmersbox.kmpuiviews.testing.InMemoryAiSettings
import com.programmersbox.kmpuiviews.testing.clearAndJoin
import com.programmersbox.kmpuiviews.utils.ComposeSettingsDsl
import com.programmersbox.kmpuiviews.utils.LocalNavActions
import com.programmersbox.kmpuiviews.utils.LocalNavHostPadding
import com.programmersbox.kmpuiviews.utils.LocalWindowSizeClass
import java.lang.reflect.Proxy
import kotlin.test.AfterTest
import kotlin.test.Test

@OptIn(ExperimentalTestApi::class, ExperimentalMaterial3WindowSizeClassApi::class)
class IntegrationsScreenTest {
    private val viewModelStore = ViewModelStore()

    @AfterTest
    fun tearDown() {
        viewModelStore.clearAndJoin()
    }

    @Test
    fun `AI row asks for a model, then counts what it can do`() = runComposeUiTest {
        val picker = AiSettingsViewModelTest.FakePicker(modelTile(AiModelId.Qwen3))
        val viewModel = AiSettingsViewModel(InMemoryAiSettings(), FakeAiText(), picker)
        viewModelStore.put("ai", viewModel)
        val actions = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(NavigationActions::class.java)) { _, _, _ -> null } as NavigationActions
        setContent {
            CompositionLocalProvider(
                LocalNavActions provides actions,
                LocalNavHostPadding provides PaddingValues(0.dp),
                LocalWindowSizeClass provides WindowSizeClass.calculateFromSize(DpSize(1200.dp, 900.dp)),
            ) {
                MaterialTheme { IntegrationsScreen(ComposeSettingsDsl(), viewModel) }
            }
        }
        fun awaitText(text: String) = waitUntil(timeoutMillis = 5_000) { onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
        awaitText("Set up a model to use AI features")
        picker.set(AiModelId.Qwen3) { it.copy(state = TileState.Ready(slower = false), inUse = true) }
        awaitText("On device · 8 of 8 features on")
    }
}
