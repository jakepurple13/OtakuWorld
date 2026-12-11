package com.programmersbox.kmpuiviews.translation.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToKeyAction
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelStore
import com.programmersbox.kmpuiviews.testing.clearAndJoin
import com.programmersbox.kmpuiviews.utils.LocalNavHostPadding
import com.programmersbox.kmpuiviews.testing.createTestDataStoreHandling
import com.programmersbox.kmpuiviews.testing.createTestNewSettingsHandling
import com.programmersbox.kmpuiviews.translation.DesktopTranslationSettings
import com.programmersbox.kmpuiviews.translation.EngineKind
import com.programmersbox.kmpuiviews.translation.LanguageDetector
import com.programmersbox.kmpuiviews.translation.TranslationEngine
import com.programmersbox.kmpuiviews.translation.TranslationSettingsSection
import com.programmersbox.kmpuiviews.translation.custom.OpenAiCompatClient
import com.programmersbox.kmpuiviews.translation.ollama.OllamaClient
import com.programmersbox.sharedcomponents.notifier.DefaultInAppNotifier
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlin.test.AfterTest
import kotlin.test.Test

@OptIn(ExperimentalTestApi::class)
class DesktopTranslationScreenSectionsTest {

    private val viewModelStore = ViewModelStore()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private object NoEngine : TranslationEngine {
        override val kind = EngineKind.Ollama
        override suspend fun targets(): List<String> = listOf("en")
        override suspend fun translate(text: String, source: String, target: String) = text
    }

    private fun viewModel(): DesktopTranslationViewModel {
        createTestDataStoreHandling()
        val settings = DesktopTranslationSettings()
        val offline = HttpClient(MockEngine { respond("", HttpStatusCode.NotFound) })
        return DesktopTranslationViewModel(
            settings = settings,
            appSettings = createTestNewSettingsHandling(),
            engines = mapOf(EngineKind.Ollama to NoEngine),
            ollama = OllamaClient(offline, settings),
            server = OpenAiCompatClient(offline, settings),
            detector = object : LanguageDetector {
                override fun detect(text: String): String? = null
            },
            notifier = DefaultInAppNotifier(scope),
        ).also { viewModelStore.put(System.identityHashCode(it).toString(), it) }
    }

    @AfterTest
    fun tearDown() {
        viewModelStore.clearAndJoin()
        scope.cancel()
    }

    @Test
    fun extraSections_rendered() = runComposeUiTest {
        val vm = viewModel()
        val section = TranslationSettingsSection { Box(it.size(24.dp).testTag("extra")) }
        setContent {
            MaterialTheme {
                CompositionLocalProvider(LocalNavHostPadding provides PaddingValues()) {
                    DesktopTranslationScreen(vm, sections = listOf(section))
                }
            }
        }

        onNode(hasScrollToKeyAction()).performScrollToKey("section-0")
        onNodeWithTag("extra").assertIsDisplayed()
    }
}
