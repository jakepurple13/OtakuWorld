package com.programmersbox.kmpuiviews.domain.aimodel

import com.programmersbox.kmpuiviews.domain.aitext.AiSettings
import com.programmersbox.kmpuiviews.domain.aitext.modelimport.ImportState
import com.programmersbox.kmpuiviews.domain.aitext.modelimport.ModelImports
import com.programmersbox.kmpuiviews.domain.dailyoverview.EngineResolver
import com.programmersbox.kmpuiviews.domain.dailyoverview.EngineStatus
import com.programmersbox.kmpuiviews.domain.dailyoverview.SummaryEngine
import com.programmersbox.kmpuiviews.domain.dailyoverview.SummaryEngineId
import com.programmersbox.kmpuiviews.domain.dailyoverview.liteRtDisplayName
import com.programmersbox.kmpuiviews.domain.dailyoverview.platformAutomaticOrder
import io.github.vinceglb.filekit.PlatformFile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.jetbrains.compose.resources.getString
import otakuworld.kmpuiviews.generated.resources.Res
import otakuworld.kmpuiviews.generated.resources.ai_model_own
import otakuworld.kmpuiviews.generated.resources.ai_model_qwen3
import otakuworld.kmpuiviews.generated.resources.ai_model_qwen3_light
import otakuworld.kmpuiviews.generated.resources.do_label_nano
import java.io.File
import kotlin.time.Duration.Companion.seconds

/** [ModelPickerActions] on Android. */
class DefaultModelPickerActions(
    private val models: LocalModels,
    private val health: ModelHealthStore,
    private val downloads: ModelDownloads,
    private val imports: ModelImports,
    private val settings: AiSettings,
    private val engines: List<SummaryEngine>,
    private val device: DeviceSpecs,
    /** App-level, so what was started goes on after the page is closed. */
    private val scope: CoroutineScope,
    private val order: List<SummaryEngineId> = platformAutomaticOrder,
) : ModelPickerActions {
    private class Now(
        val downloads: Map<AiModelId, DownloadState>,
        val import: ImportState,
        val running: Map<AiModelId, TileState>,
        val failedChecks: Set<AiModelId>,
    )

    /** [TileState.Checking] or [TileState.Stopping] for what was started here. */
    private val running = MutableStateFlow<Map<AiModelId, TileState>>(emptyMap())
    private val failedChecks = MutableStateFlow<Set<AiModelId>>(emptySet())

    private val checksLock = Any()
    private val checks = mutableMapOf<AiModelId, Job>()

    override val tiles: Flow<List<ModelTile>> = flow {
        // Counts a crash from last time first
        models.start()
        val nano = nanoStatus()
        val changes = combine(health.changes, settings.pickedModel, models.fileChanges) { _, _, _ -> }
        emitAll(
            combine(changes, downloads.state, imports.state, running, failedChecks) { _, downloads, import, running, failed ->
                Now(downloads, import, running, failed)
            }.conflate().map { load(nano, it) }
        )
    }.distinctUntilChanged().flowOn(Dispatchers.IO)

    override fun download(id: AiModelId, allowMetered: Boolean) {
        failedChecks.update { it - id }
        downloads.start(id, allowMetered)
    }

    override fun cancel(id: AiModelId) {
        val check = synchronized(checksLock) { checks[id]?.takeIf { it.isActive } }
        if (check != null) {
            // Only while it is still listed: it may have just ended.
            running.update { if (id in it) it + (id to TileState.Stopping) else it }
            check.cancel()
            return
        }
        running.update { it + (id to TileState.Stopping) }
        scope.launch {
            if (id == AiModelId.Own) {
                imports.cancel()
                imports.state.first { it !is ImportState.Copying && it !is ImportState.Checking }
            } else {
                downloads.cancel(id).join()
            }
        }.invokeOnCompletion { running.update { it - id } }
    }

    override fun isMetered(): Boolean = downloads.isMetered()

    override suspend fun use(id: AiModelId) = detached {
        failedChecks.update { it - id }
        if (id == AiModelId.Nano) settings.setPickedModel(id) else models.pick(id)
    }

    override suspend fun remove(id: AiModelId) = detached {
        endLeftoverDownload(id)
        models.remove(id)
        failedChecks.update { it - id }
    }

    override suspend fun check(id: AiModelId, mode: RunMode) {
        val job = synchronized(checksLock) {
            checks[id]?.takeIf { it.isActive } ?: run {
                running.update { it + (id to TileState.Checking) }
                failedChecks.update { it - id }
                scope.launch { runCheck(id, mode) }.also { job ->
                    checks[id] = job
                    job.invokeOnCompletion { running.update { it - id } }
                }
            }
        }
        job.join()
    }

    override fun import(file: PlatformFile) {
        failedChecks.update { it - AiModelId.Own }
        imports.import(file)
    }

    override fun dismissError(id: AiModelId) =
        if (id == AiModelId.Own) imports.dismissError() else downloads.dismiss(id)

    private suspend fun runCheck(id: AiModelId, mode: RunMode) {
        val file = models.fileOf(id) ?: return
        endLeftoverDownload(id)
        // Like after a download. A model that already runs in slower mode has nothing to fall back to.
        val checked = health.changes.value[id]?.checked == true
        val modes = if (mode == RunMode.Fast && !checked) listOf(RunMode.Fast, RunMode.Slow) else listOf(mode)
        when {
            modes.any { starts(id, file, it) } -> models.pick(id)
            models.fileOf(id) != null -> failedChecks.update { it + id }
        }
    }

    private suspend fun starts(id: AiModelId, file: File, mode: RunMode): Boolean = try {
        models.check(id, file, mode)
        true
    } catch (e: CancellationException) {
        throw e
    } catch (e: Throwable) {
        e.printStackTrace()
        false
    }

    /**
     * A job that restarted after its check closed the app may still wait for Wi-Fi. Later it would download a
     * removed model again, or take over the pick.
     */
    private suspend fun endLeftoverDownload(id: AiModelId) {
        if (id in downloads.state.value) downloads.cancel(id).join()
    }

    private suspend fun detached(block: suspend () -> Unit) = scope.async { block() }.await()

    private suspend fun nanoStatus(): EngineStatus = try {
        withTimeoutOrNull(NANO_TIMEOUT) { engines.firstOrNull { it.id == SummaryEngineId.Nano }?.status() }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        e.printStackTrace()
        null
    } ?: EngineStatus.Unavailable

    private suspend fun load(nano: EngineStatus, now: Now): List<ModelTile> {
        val inUse = inUse(nano)
        val hasNano = nano != EngineStatus.Unavailable
        val recommendation = recommend(device, hasNano)
        return AiModelId.entries.filter { it != AiModelId.Nano || hasNano }.map { id ->
            val file = models.fileOf(id)
            ModelTile(
                id = id,
                name = nameOf(id, file),
                sizeBytes = ModelCatalog.spec(id)?.sizeBytes ?: file?.length(),
                state = stateOf(id, file, nano, now),
                inUse = id == inUse,
                recommended = id == recommendation.id,
                // Qwen3 needs even more memory than the recommended Light
                mayNotRun = recommendation.mayNotRun && ModelCatalog.spec(id) != null,
                checkFailed = id in now.failedChecks,
            )
        }
    }

    private fun stateOf(id: AiModelId, file: File?, nano: EngineStatus, now: Now): TileState {
        if (id == AiModelId.Nano) return if (nano == EngineStatus.Ready) TileState.Ready(slower = false) else TileState.SettingUp
        if (!device.runsLocalModels) return TileState.Unsupported
        now.running[id]?.let { return it }
        if (id == AiModelId.Own) return now.import.toTileState() ?: installed(id, file)
        // With a result for the file, a download job that is still listed has nothing left to do.
        if (file != null && health.changes.value[id]?.hasResult == true) return installed(id, file)
        return now.downloads[id]?.toTileState() ?: installed(id, file)
    }

    private fun installed(id: AiModelId, file: File?): TileState {
        if (file == null) return TileState.NotSetUp
        val known = health.changes.value[id] ?: startingHealth(id)
        val fastFirst = startingHealth(id).mode == RunMode.Fast
        return when {
            known.turnedOff -> TileState.TurnedOff
            // The user's own file is only put in place after its check.
            known.checked || id == AiModelId.Own -> TileState.Ready(slower = fastFirst && known.mode == RunMode.Slow)
            else -> TileState.NeedsCheck(crashed = fastFirst && known.checkCrashed)
        }
    }

    /** The model AI features get now, by the same rule they use. Nano's status is the one asked before. */
    private suspend fun inUse(nano: EngineStatus): AiModelId? {
        val known = engines.map { engine ->
            if (engine.id != SummaryEngineId.Nano) engine
            else object : SummaryEngine by engine {
                override suspend fun status() = nano
            }
        }
        return when (EngineResolver(known).resolve(order) { settings.pickedModel.first() }.id) {
            SummaryEngineId.Nano -> AiModelId.Nano
            SummaryEngineId.Local -> models.active()?.id
            else -> null
        }
    }

    private suspend fun nameOf(id: AiModelId, file: File?): String = when (id) {
        AiModelId.Nano -> getString(Res.string.do_label_nano)
        AiModelId.Qwen3 -> getString(Res.string.ai_model_qwen3)
        AiModelId.Qwen3Light -> getString(Res.string.ai_model_qwen3_light)
        AiModelId.Own -> file?.let { liteRtDisplayName(it.name) } ?: getString(Res.string.ai_model_own)
    }

    private fun DownloadState.toTileState(): TileState = when (this) {
        DownloadState.WaitingForWifi -> TileState.WaitingForWifi
        is DownloadState.Running -> TileState.Downloading(done, total)
        DownloadState.Checking -> TileState.Checking
        is DownloadState.Failed -> TileState.Failed(reason)
    }

    private fun ImportState.toTileState(): TileState? = when (this) {
        ImportState.Idle -> null
        is ImportState.Copying -> TileState.Downloading(copied, total)
        is ImportState.Checking -> TileState.Checking
        is ImportState.Failed -> TileState.ImportFailed(reason)
    }

    private companion object {
        val NANO_TIMEOUT = 5.seconds
    }
}
