package com.programmersbox.kmpuiviews.presentation.settings.ai

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelStore
import com.programmersbox.kmpuiviews.domain.aimodel.AiModelId
import com.programmersbox.kmpuiviews.domain.aimodel.ModelTile
import com.programmersbox.kmpuiviews.domain.aimodel.TileState
import com.programmersbox.kmpuiviews.domain.aimodel.UnusedModels
import com.programmersbox.kmpuiviews.domain.aitext.AiTextState
import com.programmersbox.kmpuiviews.domain.aitext.AiToggle
import com.programmersbox.kmpuiviews.testing.FakeAiText
import com.programmersbox.kmpuiviews.testing.InMemoryAiSettings
import com.programmersbox.kmpuiviews.testing.clearAndJoin
import com.programmersbox.kmpuiviews.utils.LocalNavHostPadding
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.takeWhile
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class AiSettingsScreenTest {
    private val viewModelStore = ViewModelStore()
    private val switches = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch)
    private val note = "Set up a model to turn on the features below."
    private val unusedBytes = MutableStateFlow(0L)
    private val unused = object : UnusedModels {
        override val bytes = unusedBytes
        override suspend fun removeAll() {
            unusedBytes.value = 0
        }
    }

    @AfterTest
    fun tearDown() {
        viewModelStore.clearAndJoin()
    }

    private fun screen(picker: AiSettingsViewModelTest.FakePicker, check: ComposeUiTest.() -> Unit) = runComposeUiTest {
        val settings = InMemoryAiSettings(disabled = setOf(AiToggle.Tldr))
        val viewModel = AiSettingsViewModel(settings, FakeAiText(), picker, unused)
        viewModelStore.put("ai", viewModel)
        setContent {
            CompositionLocalProvider(LocalNavHostPadding provides PaddingValues(0.dp)) {
                MaterialTheme { AiSettingsScreen(viewModel) }
            }
        }
        // Strings load asynchronously
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithText("TL;DR summary").fetchSemanticsNodes().isNotEmpty() }
        waitForIdle()
        check()
    }

    private fun tiles(state: TileState = TileState.NotSetUp): Array<ModelTile> =
        listOf(AiModelId.Qwen3, AiModelId.Qwen3Light, AiModelId.Own).map { modelTile(it, state) }.toTypedArray()

    /** Whether each switch can be tapped. The first one turns AI on and off. */
    private fun ComposeUiTest.enabled() = onAllNodes(switches).fetchSemanticsNodes()
        .map { SemanticsProperties.Disabled !in it.config }

    private fun ComposeUiTest.states() = onAllNodes(switches).fetchSemanticsNodes()
        .map { it.config.getOrNull(SemanticsProperties.ToggleableState) }

    @Test
    fun `feature switches wait for a model and keep their values`() {
        val picker = AiSettingsViewModelTest.FakePicker(*tiles())
        screen(picker) {
            val features = AiToggle.entries.size
            assertEquals(listOf(true) + List(features) { false }, enabled())
            onAllNodesWithText(note).assertCountEquals(1)
            val before = states()
            assertEquals(1, before.count { it == ToggleableState.Off })

            picker.set(AiModelId.Own) { it.copy(state = TileState.Ready(slower = false), inUse = true) }
            waitUntil(timeoutMillis = 5_000) { enabled().all { it } }
            onAllNodesWithText(note).assertCountEquals(0)
            assertEquals(before, states())
        }
    }

    @Test
    fun `features that state facts are not available with a model that isn't checked for them`() {
        val picker = AiSettingsViewModelTest.FakePicker(*tiles(TileState.Ready(slower = false)))
        val notYet = "Not available with this model yet"
        fun use(id: AiModelId) = AiModelId.entries.forEach { model -> picker.set(model) { it.copy(inUse = model == id) } }
        use(AiModelId.Qwen3)
        screen(picker) {
            val before = states()
            listOf(AiModelId.Qwen3, AiModelId.Qwen3Light).forEach { model ->
                use(model)
                waitUntil(timeoutMillis = 5_000) { onAllNodesWithText(notYet).fetchSemanticsNodes().size == 2 }
                assertEquals(2, enabled().count { !it })
                onAllNodesWithText("A short summary at the top of Notifications").assertCountEquals(0)
                onAllNodesWithText("Off writes a numbers-only sentence").assertCountEquals(0)
            }
            assertEquals(before, states())

            use(AiModelId.Own)
            waitUntil(timeoutMillis = 5_000) { onAllNodesWithText(notYet).fetchSemanticsNodes().isEmpty() }
            assertEquals(emptyList(), enabled().filterNot { it })
            assertEquals(before, states())
        }
    }

    @Test
    fun `no set-up note on a phone that can't run any model`() = screen(AiSettingsViewModelTest.FakePicker(*tiles(TileState.Unsupported))) {
        assertEquals(listOf(true) + List(AiToggle.entries.size) { false }, enabled())
        onAllNodesWithText(note).assertCountEquals(0)
    }

    @Test
    fun `unused files show only when there are some`() = screen(AiSettingsViewModelTest.FakePicker(*tiles())) {
        onAllNodesWithText("Unused model files").assertCountEquals(0)
        unusedBytes.value = 1_600_000_000
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithText("1.60 GB").fetchSemanticsNodes().isNotEmpty() }
        onAllNodesWithText("Unused model files").assertCountEquals(1)
    }

    @Test
    fun `unused files too small to show are left out`() = screen(AiSettingsViewModelTest.FakePicker(*tiles())) {
        unusedBytes.value = 99_999
        waitForIdle()
        onAllNodesWithText("Unused model files").assertCountEquals(0)
        unusedBytes.value = 100_000
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithText("0.1 MB").fetchSemanticsNodes().isNotEmpty() }
    }

    @Test
    fun `tapping Try it scrolls to the whole answer, above the bottom bar`() = runDesktopComposeUiTest(412, 640) {
        val text = MutableSharedFlow<String>(extraBufferCapacity = 10)
        val tiles = tiles().map { if (it.id == AiModelId.Qwen3) it.copy(state = TileState.Ready(slower = true), inUse = true) else it }
        val viewModel = AiSettingsViewModel(
            InMemoryAiSettings(),
            FakeAiText(output = { _, _ -> text.takeWhile { it != "end" } }),
            AiSettingsViewModelTest.FakePicker(*tiles.toTypedArray()),
            unused,
        )
        viewModelStore.put("ai", viewModel)
        setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f), LocalNavHostPadding provides PaddingValues(bottom = 100.dp)) {
                MaterialTheme { AiSettingsScreen(viewModel) }
            }
        }
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithText("TL;DR summary").fetchSemanticsNodes().isNotEmpty() }
        // Its button just above the bottom bar, so the answer starts behind it
        onNodeWithText("Try it").performScrollTo()
        onNodeWithText("Try it").performClick()
        waitUntil(timeoutMillis = 5_000) { text.subscriptionCount.value > 0 }
        waitForIdle()
        repeat(3) { text.tryEmit("- One line of the answer that is long enough to need a second one $it\n") }
        text.tryEmit("end")
        waitUntil(timeoutMillis = 5_000) { viewModel.sample.value is AiTextState.Done }
        waitForIdle()
        onNodeWithText("- One line", substring = true).fetchSemanticsNode().let { answer ->
            assertTrue(answer.positionInRoot.y + answer.size.height <= 540, "${answer.positionInRoot} ${answer.size}")
            assertTrue(answer.positionInRoot.y >= 0)
        }

        // Done: the page doesn't move by itself any more
        mainClock.advanceTimeBy(2_000)
        onNodeWithText("Use AI features").performScrollTo()
        val top = onNodeWithText("Use AI features").fetchSemanticsNode().positionInRoot
        unusedBytes.value = 1_600_000_000
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithText("Unused model files").fetchSemanticsNodes().isNotEmpty() }
        waitForIdle()
        assertEquals(top, onNodeWithText("Use AI features").fetchSemanticsNode().positionInRoot)
    }
}
