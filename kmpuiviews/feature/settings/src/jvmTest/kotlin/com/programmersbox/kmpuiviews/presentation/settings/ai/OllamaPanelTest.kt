package com.programmersbox.kmpuiviews.presentation.settings.ai

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.runComposeUiTest
import com.programmersbox.kmpuiviews.domain.aitext.AiEngineInfo
import com.programmersbox.kmpuiviews.domain.aitext.AiTextState
import com.programmersbox.kmpuiviews.domain.aitext.OllamaChoice
import com.programmersbox.kmpuiviews.domain.aitext.OllamaModelsState
import kotlin.test.Test

@OptIn(ExperimentalTestApi::class)
class OllamaPanelTest {
    private fun running(models: List<OllamaChoice>, selected: String?) =
        OllamaModelsState.Running("http://localhost:11434", models, selected)

    private fun shows(state: OllamaModelsState, sample: AiTextState, expected: Map<String, Int>) = runComposeUiTest {
        setContent {
            MaterialTheme {
                OllamaPanel(state, enabled = true, sample = sample, onSelect = {}, onTry = {}, onRefresh = {})
            }
        }
        // Strings load asynchronously
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithText("Refresh").fetchSemanticsNodes().isNotEmpty() }
        waitForIdle()
        expected.forEach { (text, count) -> onAllNodesWithText(text).assertCountEquals(count) }
    }

    @Test
    fun `a finished sample leaves one trigger`() = shows(
        running(listOf(OllamaChoice("llama3.2", 1)), "llama3.2"),
        AiTextState.Done("- sample", AiEngineInfo("Ollama", onDevice = true, destination = null)),
        mapOf("Try it" to 1, "Run sample" to 0),
    )

    @Test
    fun `no installed models says to download one`() = shows(
        running(emptyList(), null),
        AiTextState.Idle,
        mapOf("No models installed. Download one in Ollama, then refresh." to 1),
    )
}
