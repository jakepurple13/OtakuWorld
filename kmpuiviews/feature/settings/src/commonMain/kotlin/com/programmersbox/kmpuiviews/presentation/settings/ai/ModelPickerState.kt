package com.programmersbox.kmpuiviews.presentation.settings.ai

import com.programmersbox.kmpuiviews.domain.aimodel.AiModelId
import com.programmersbox.kmpuiviews.domain.aimodel.DownloadError
import com.programmersbox.kmpuiviews.domain.aimodel.ModelTile
import com.programmersbox.kmpuiviews.domain.aimodel.TileState

/** The tiles without download progress, which changes too often for the whole page. */
data class ModelPickerUi(
    val tiles: List<ModelTile>,
    /** The tile whose details are shown. Not the model in use. */
    val selected: AiModelId,
    /** Gemini Nano may still join. */
    val asking: Boolean = false,
)

/** The tile the page opens on: the model in use, else the recommended one. */
internal fun openingTile(tiles: List<ModelTile>): AiModelId? =
    (tiles.firstOrNull { it.inUse } ?: tiles.firstOrNull { it.recommended } ?: tiles.firstOrNull())?.id

internal fun ModelTile.withoutProgress(): ModelTile =
    if (state is TileState.Downloading) copy(state = TileState.Downloading(0, 0)) else this

/** The buttons of the details panel. */
enum class PanelAction {
    Download,
    ChooseFile,
    WhichModel,
    UseMobileData,
    Cancel,
    TestSlowerMode,
    CheckModel,
    Use,
    TryIt,
    TryFastMode,
    Replace,
    Remove,
    GetLight,
    TryAgainAnyway,
    TryAgain,

    /** After a lost connection, on the terms the download already has. */
    RetryNow,
    ChooseAnotherFile,
    Dismiss,
}

internal fun panelActions(tile: ModelTile, tiles: List<ModelTile>): List<PanelAction> = when (val state = tile.state) {
    TileState.NotSetUp ->
        if (tile.id == AiModelId.Own) listOf(PanelAction.ChooseFile, PanelAction.WhichModel) else listOf(PanelAction.Download)

    TileState.Unsupported, TileState.Stopping, is TileState.SettingUp -> emptyList()
    TileState.WaitingForWifi -> listOf(PanelAction.UseMobileData, PanelAction.Cancel)
    is TileState.Downloading, TileState.Checking -> listOf(PanelAction.Cancel)
    is TileState.NeedsCheck ->
        listOf(if (state.crashed) PanelAction.TestSlowerMode else PanelAction.CheckModel, PanelAction.Remove)

    is TileState.Ready -> listOfNotNull(
        if (tile.inUse) PanelAction.TryIt else PanelAction.Use,
        PanelAction.TryFastMode.takeIf { state.slower },
        PanelAction.Replace.takeIf { tile.id == AiModelId.Own },
        PanelAction.Remove.takeIf { tile.id != AiModelId.Nano },
    )

    TileState.TurnedOff -> listOfNotNull(
        PanelAction.GetLight.takeIf {
            tiles.none { it.state is TileState.Ready } &&
                    tiles.any { it.id == AiModelId.Qwen3Light && it.state == TileState.NotSetUp }
        },
        PanelAction.TryAgainAnyway,
        PanelAction.Remove,
    )

    // It tries again by itself, so there is nothing to dismiss yet.
    is TileState.Failed ->
        if (state.reason == DownloadError.Network) listOf(PanelAction.RetryNow, PanelAction.Cancel)
        else listOf(PanelAction.TryAgain, PanelAction.Dismiss)

    is TileState.ImportFailed -> listOf(PanelAction.ChooseAnotherFile, PanelAction.Dismiss)
}
