package com.programmersbox.kmpuiviews.domain.aimodel

import com.programmersbox.kmpuiviews.domain.aitext.modelimport.ImportError
import io.github.vinceglb.filekit.PlatformFile
import kotlinx.coroutines.flow.Flow

sealed interface TileState {
    data object NotSetUp : TileState
    data object Unsupported : TileState
    data object WaitingForWifi : TileState

    /** Also the copy of the user's own file. */
    data class Downloading(val done: Long, val total: Long) : TileState
    data object Checking : TileState

    /** Cancelled, but a running check can take a while to stop. */
    data object Stopping : TileState

    /** Android is downloading Gemini Nano. */
    data object SettingUp : TileState
    data class ImportFailed(val reason: ImportError) : TileState

    /** On this phone, but not usable yet. [crashed] means fast mode closed the app. */
    data class NeedsCheck(val crashed: Boolean) : TileState
    data class Ready(val slower: Boolean) : TileState
    data object TurnedOff : TileState
    data class Failed(val reason: DownloadError) : TileState
}

data class ModelTile(
    val id: AiModelId,
    val name: String,
    val sizeBytes: Long?,
    val state: TileState,
    /** This model answers now. Can be true during a check or an import, while the old mode or file still works. */
    val inUse: Boolean,
    val recommended: Boolean,
    val mayNotRun: Boolean,
    /** The last check ended without a crash, but the model didn't start. */
    val checkFailed: Boolean = false,
)

/**
 * What the model picker shows and does. Not bound where there is no picker (desktop, iOS). Actions go on
 * after their caller is gone.
 */
interface ModelPickerActions {
    /** In tile order. Asks Android about Gemini Nano once per collection. */
    val tiles: Flow<List<ModelTile>>

    /** Without [allowMetered] it waits for Wi-Fi. */
    fun download(id: AiModelId, allowMetered: Boolean)

    /** Stops a download, an import or a check. */
    fun cancel(id: AiModelId)
    fun isMetered(): Boolean
    suspend fun use(id: AiModelId)
    suspend fun remove(id: AiModelId)

    /** Tests the model in [mode] and uses it when it passes. */
    suspend fun check(id: AiModelId, mode: RunMode)
    fun import(file: PlatformFile)

    /** Clears a [TileState.Failed] or [TileState.ImportFailed]. */
    fun dismissError(id: AiModelId)
}

/** Model files that nothing runs. Also bound on desktop, which has no [ModelPickerActions]. */
interface UnusedModels {
    /** Their size, 0 when there are none. */
    val bytes: Flow<Long>
    suspend fun removeAll()
}
