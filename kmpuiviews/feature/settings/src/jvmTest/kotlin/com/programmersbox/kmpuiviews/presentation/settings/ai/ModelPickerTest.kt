package com.programmersbox.kmpuiviews.presentation.settings.ai

import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertRangeInfoEquals
import androidx.compose.ui.test.hasProgressBarRangeInfo
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.programmersbox.kmpuiviews.domain.aimodel.AiModelId
import com.programmersbox.kmpuiviews.domain.aimodel.DownloadError
import com.programmersbox.kmpuiviews.domain.aimodel.ModelCatalog
import com.programmersbox.kmpuiviews.domain.aimodel.ModelTile
import com.programmersbox.kmpuiviews.domain.aimodel.TileState
import com.programmersbox.kmpuiviews.domain.aitext.AiEngineInfo
import com.programmersbox.kmpuiviews.domain.aitext.AiTextState
import com.programmersbox.kmpuiviews.domain.aitext.modelimport.ImportError
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

internal fun modelTile(
    id: AiModelId,
    state: TileState = if (id == AiModelId.Nano) TileState.Ready(slower = false) else TileState.NotSetUp,
    inUse: Boolean = false,
    recommended: Boolean = false,
    mayNotRun: Boolean = false,
    checkFailed: Boolean = false,
    busy: Boolean = false,
) = ModelTile(
    id = id,
    name = when (id) {
        AiModelId.Nano -> "Gemini Nano"
        AiModelId.Qwen3 -> "Qwen3"
        AiModelId.Qwen3Light -> "Qwen3 Light"
        AiModelId.Own -> "Your own model"
    },
    sizeBytes = ModelCatalog.spec(id)?.sizeBytes,
    state = state,
    inUse = inUse,
    recommended = recommended,
    mayNotRun = mayNotRun,
    checkFailed = checkFailed,
    busy = busy,
    spaceBytes = ModelCatalog.spec(id)?.let { it.sizeBytes + it.cacheBytes.values.first() },
)

@OptIn(ExperimentalTestApi::class)
class ModelPickerTest {
    private val isTile = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton)
    private val buttons = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)
    private val clicks = mutableListOf<Any>()

    private fun picker(
        vararg tiles: ModelTile,
        selected: AiModelId = tiles.first().id,
        width: Int = 380,
        fontScale: Float = 1f,
        enabled: Boolean = true,
        sample: AiTextState = AiTextState.Idle,
        progress: () -> Map<AiModelId, TileState.Downloading> = { emptyMap() },
        check: ComposeUiTest.() -> Unit,
    ) = runComposeUiTest {
        setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f, fontScale)) {
                MaterialTheme {
                    ModelPicker(
                        ui = ModelPickerUi(tiles.toList(), selected),
                        progress = progress,
                        enabled = enabled,
                        sample = sample,
                        onSelect = { clicks += it },
                        onAction = { action, id -> clicks += action to id },
                        modifier = Modifier.width(width.dp),
                    )
                }
            }
        }
        // Strings load asynchronously
        waitUntil(timeoutMillis = 5_000) {
            onAllNodes(isTile).fetchSemanticsNodes().size == tiles.size && onAllNodesWithText("Model").fetchSemanticsNodes().isNotEmpty()
        }
        waitForIdle()
        check()
    }

    private fun all(vararg states: Pair<AiModelId, ModelTile>) = arrayOf(AiModelId.Qwen3, AiModelId.Qwen3Light, AiModelId.Own)
        .map { id -> states.toMap()[id] ?: modelTile(id) }.toTypedArray()

    private fun ComposeUiTest.tiles() = onAllNodes(isTile).fetchSemanticsNodes().map { it.boundsInRoot }

    private fun ComposeUiTest.buttonTexts() = onAllNodes(buttons).fetchSemanticsNodes()
        .map { node -> node.config.getOrNull(SemanticsProperties.Text).orEmpty().joinToString("") { it.text } }

    /** The buttons of a tile in this state, in order, each one passed on when clicked. */
    private fun shows(tile: ModelTile, vararg expected: Pair<String, PanelAction>, texts: List<String> = emptyList()) {
        clicks.clear()
        picker(*all(tile.id to tile), selected = tile.id) {
            assertEquals(expected.map { it.first }, buttonTexts())
            texts.forEach { text -> assertTrue(onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty(), text) }
            expected.forEach { (text, _) -> onNode(buttons and hasText(text)).performClick() }
            assertEquals(expected.map { it.second to tile.id }, clicks.toList())
        }
    }

    @Test
    fun `three tiles put the own model at full width`() = picker(*all()) {
        val (qwen, light, own) = tiles()
        assertEquals(qwen.top, light.top)
        assertEquals(qwen.height, light.height)
        assertTrue(own.top > qwen.bottom)
        assertEquals(light.right - qwen.left, own.width)
    }

    @Test
    fun `four tiles make two rows`() = picker(modelTile(AiModelId.Nano), *all()) {
        val (nano, qwen, light, own) = tiles()
        assertEquals(nano.top, qwen.top)
        assertEquals(light.top, own.top)
        assertTrue(light.top > nano.bottom)
        assertTrue(abs(own.width - nano.width) <= 1f)
    }

    @Test
    fun `tiles in a row stay equally high when one wraps`() = picker(
        *all(AiModelId.Qwen3 to modelTile(AiModelId.Qwen3, TileState.Failed(DownloadError.Network), recommended = true)),
        width = 288,
    ) {
        val (qwen, light) = tiles()
        assertEquals(qwen.height, light.height)
    }

    @Test
    fun `large text puts every tile on its own row`() = picker(*all(), width = 288, fontScale = 2f) {
        assertEquals(listOf(288f, 288f, 288f), tiles().map { it.width })
    }

    @Test
    fun `tiles are a radio group that only selects`() = picker(*all(), selected = AiModelId.Qwen3Light) {
        val nodes = onAllNodes(isTile)
        assertEquals(
            listOf(false, true, false),
            nodes.fetchSemanticsNodes().map { it.config.getOrNull(SemanticsProperties.Selected) },
        )
        nodes[2].assertHasClickAction().performClick()
        assertEquals(listOf<Any>(AiModelId.Own), clicks)
    }

    @Test
    fun `not set up`() {
        shows(
            modelTile(AiModelId.Qwen3),
            "Download · 977.2 MB" to PanelAction.Download,
            texts = listOf("Space on the phone", "About 1.9 GB", "About 2.3 GB", "Moods, list names, grammar", "Exact facts, speed"),
        )
        shows(
            modelTile(AiModelId.Qwen3Light, mayNotRun = true),
            "Download · 343.5 MB" to PanelAction.Download,
            texts = listOf("About 0.7 GB", "About 1.6 GB", "Fast grammar fixes", "Following exact instructions", "May not run on this phone"),
        )
        shows(
            modelTile(AiModelId.Own),
            "Choose file" to PanelAction.ChooseFile,
            "Which model should I pick?" to PanelAction.WhichModel,
        )
    }

    @Test
    fun `not supported`() = shows(modelTile(AiModelId.Qwen3, TileState.Unsupported), texts = listOf("Not supported on this phone"))

    @Test
    fun `waiting for Wi-Fi`() = shows(
        modelTile(AiModelId.Qwen3, TileState.WaitingForWifi),
        "Use mobile data" to PanelAction.UseMobileData,
        "Cancel" to PanelAction.Cancel,
    )

    @Test
    fun `lost connection waits and can be cancelled`() = shows(
        modelTile(AiModelId.Qwen3, TileState.Failed(DownloadError.Network)),
        "Try again" to PanelAction.RetryNow,
        "Cancel" to PanelAction.Cancel,
        texts = listOf("Waiting for a connection"),
    )

    @Test
    fun `failed downloads say why`() = mapOf(
        DownloadError.NoSpace to "There isn’t enough space on this phone.",
        DownloadError.Unavailable to "This download isn’t available right now.",
        DownloadError.BadFile to "The downloaded file was damaged.",
        DownloadError.WontLoad to "The model didn’t start on this phone.",
    ).forEach { (reason, text) ->
        shows(
            modelTile(AiModelId.Qwen3, TileState.Failed(reason)),
            "Try again" to PanelAction.TryAgain,
            "Dismiss" to PanelAction.Dismiss,
            texts = listOf(text),
        )
    }

    @Test
    fun `downloading shows progress and only Cancel`() {
        var done by mutableStateOf(100_000_000L)
        picker(
            *all(AiModelId.Qwen3 to modelTile(AiModelId.Qwen3, TileState.Downloading(0, 0))),
            progress = { mapOf(AiModelId.Qwen3 to TileState.Downloading(done, 400_000_000)) },
        ) {
            assertEquals(listOf("Cancel"), buttonTexts())
            onNodeWithText("100.0 MB of 400.0 MB").assertExists()
            onNode(hasProgressBarRangeInfo(ProgressBarRangeInfo(0.25f, 0f..1f))).assertExists()
            done = 200_000_000
            waitForIdle()
            onNodeWithText("200.0 MB of 400.0 MB").assertExists()
            onNode(hasProgressBarRangeInfo(ProgressBarRangeInfo(0.5f, 0f..1f)))
                .assertRangeInfoEquals(ProgressBarRangeInfo(0.5f, 0f..1f))
        }
    }

    @Test
    fun `checking can be cancelled, stopping can't`() {
        shows(modelTile(AiModelId.Qwen3, TileState.Checking), "Cancel" to PanelAction.Cancel, texts = listOf("Checking the model…"))
        shows(modelTile(AiModelId.Qwen3, TileState.Stopping), texts = listOf("Stopping…"))
    }

    @Test
    fun `needs a check`() {
        shows(
            modelTile(AiModelId.Qwen3, TileState.NeedsCheck(crashed = true)),
            "Test slower mode" to PanelAction.TestSlowerMode,
            "Remove" to PanelAction.Remove,
            texts = listOf("Fast mode closed the app"),
        )
        shows(
            modelTile(AiModelId.Qwen3, TileState.NeedsCheck(crashed = false), checkFailed = true),
            "Check model" to PanelAction.CheckModel,
            "Remove" to PanelAction.Remove,
            texts = listOf("The model didn’t start."),
        )
    }

    @Test
    fun `ready`() {
        shows(
            modelTile(AiModelId.Qwen3, TileState.Ready(false)),
            "Use this model" to PanelAction.Use,
            "Remove" to PanelAction.Remove,
        )
        shows(
            modelTile(AiModelId.Qwen3, TileState.Ready(true), inUse = true, checkFailed = true),
            "Try it" to PanelAction.TryIt,
            "Try fast mode again" to PanelAction.TryFastMode,
            "Remove" to PanelAction.Remove,
            texts = listOf("In use · slower mode", "Running in slower mode", "Fast mode didn’t start."),
        )
        shows(
            modelTile(AiModelId.Own, TileState.Ready(false), inUse = true),
            "Try it" to PanelAction.TryIt,
            "Replace" to PanelAction.Replace,
            "Remove" to PanelAction.Remove,
        )
    }

    @Test
    fun `Nano has no Remove and no claims`() = picker(modelTile(AiModelId.Nano, inUse = true), *all()) {
        assertEquals(listOf("Try it"), buttonTexts())
        onNodeWithText("Managed by Android").assertExists()
        onAllNodesWithText("Good at").assertCountEquals(0)
    }

    @Test
    fun `Nano still downloading has no actions`() = picker(modelTile(AiModelId.Nano, TileState.SettingUp(downloading = true)), *all()) {
        assertEquals(emptyList(), buttonTexts())
        onNodeWithText("Android is downloading Gemini Nano").assertExists()
        onNode(hasProgressBarRangeInfo(ProgressBarRangeInfo.Indeterminate)).assertExists()
    }

    @Test
    fun `Nano that Android was only asked for doesn't claim to download`() =
        picker(modelTile(AiModelId.Nano, TileState.SettingUp(downloading = false)), *all()) {
            assertEquals(emptyList(), buttonTexts())
            onAllNodesWithText("Android is downloading Gemini Nano").assertCountEquals(0)
            onNodeWithText("The app asked Android to download Gemini Nano.", substring = true).assertExists()
            onNode(hasProgressBarRangeInfo(ProgressBarRangeInfo.Indeterminate)).assertDoesNotExist()
        }

    @Test
    fun `buttons wait and progress shows while a change waits for an answer`() =
        picker(*all(AiModelId.Qwen3 to modelTile(AiModelId.Qwen3, TileState.Ready(false), busy = true))) {
            assertEquals(listOf("Use this model", "Remove"), buttonTexts())
            onAllNodes(buttons)[0].assertIsNotEnabled()
            onAllNodes(buttons)[1].assertIsNotEnabled()
            onNode(hasProgressBarRangeInfo(ProgressBarRangeInfo.Indeterminate)).assertExists()
        }

    @Test
    fun `turned off offers Light only when nothing else is ready`() {
        val off = modelTile(AiModelId.Qwen3, TileState.TurnedOff)
        shows(
            off,
            "Get Qwen3 Light · 343.5 MB" to PanelAction.GetLight,
            "Try again anyway" to PanelAction.TryAgainAnyway,
            "Remove" to PanelAction.Remove,
        )
        fun without(light: ModelTile) = picker(*all(AiModelId.Qwen3 to off, AiModelId.Qwen3Light to light)) {
            assertEquals(listOf("Try again anyway", "Remove"), buttonTexts())
        }
        without(modelTile(AiModelId.Qwen3Light, TileState.Ready(false), inUse = true))
        without(modelTile(AiModelId.Qwen3Light, TileState.Downloading(0, 0)))
        without(modelTile(AiModelId.Qwen3Light, TileState.TurnedOff))
    }

    @Test
    fun `failed import says why`() = shows(
        modelTile(AiModelId.Own, TileState.ImportFailed(ImportError.NotAModel)),
        "Choose another file" to PanelAction.ChooseAnotherFile,
        "Dismiss" to PanelAction.Dismiss,
        texts = listOf("Not a model file"),
    )

    @Test
    fun `sample shows only on the model in use`() {
        val done = AiTextState.Done("- sample", AiEngineInfo("Qwen3", onDevice = true, destination = null))
        val tiles = all(AiModelId.Qwen3 to modelTile(AiModelId.Qwen3, TileState.Ready(false), inUse = true))
        picker(*tiles, sample = done) { onNodeWithText("- sample").assertExists() }
        picker(*tiles, selected = AiModelId.Qwen3Light, sample = done) { onAllNodesWithText("- sample").assertCountEquals(0) }
    }

    @Test
    fun `nothing can be tapped while AI is off`() = picker(*all(), enabled = false) {
        onNode(buttons).assertIsNotEnabled()
        onAllNodes(isTile)[1].assertIsNotEnabled()
    }

    @Test
    fun `tile states are announced`() = picker(*all()) {
        assertTrue(onAllNodes(isTile).fetchSemanticsNodes().all { it.config.getOrNull(SemanticsProperties.LiveRegion) != null })
    }
}
