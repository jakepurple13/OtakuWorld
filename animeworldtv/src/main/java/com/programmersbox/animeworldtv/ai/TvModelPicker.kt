package com.programmersbox.animeworldtv.ai

import com.programmersbox.animeworldtv.MIN_FREE_BYTES
import com.programmersbox.animeworldtv.downloads.DownloadDrive
import com.programmersbox.animeworldtv.downloads.sizeText
import com.programmersbox.kmpuiviews.domain.aimodel.AiModelId
import com.programmersbox.kmpuiviews.domain.aimodel.DownloadError
import com.programmersbox.kmpuiviews.domain.aimodel.DownloadState
import com.programmersbox.kmpuiviews.domain.aimodel.ModelCatalog
import com.programmersbox.kmpuiviews.domain.aimodel.ModelPickerActions
import com.programmersbox.kmpuiviews.domain.aimodel.ModelSpec
import com.programmersbox.kmpuiviews.domain.aimodel.ModelTiles
import com.programmersbox.sharedcomponents.notifier.InAppNotifier
import com.programmersbox.supabaseintegration.sync.ConnectivityMonitor
import dev.jordond.connectivity.Connectivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.dropWhile
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** With the files that the runtime writes next to the model. They can be as large as the model itself. */
internal val ModelSpec.spaceBytes: Long get() = sizeBytes + cacheBytes.values.max()

internal val DownloadError.text: String
    get() = when (this) {
        DownloadError.NoSpace -> "There isn't enough space"
        DownloadError.Network -> "The connection was lost. It tries again by itself."
        DownloadError.Unavailable -> "The download isn't available right now"
        DownloadError.BadFile -> "The downloaded file was damaged"
        DownloadError.WontLoad -> "The model didn't start on this TV"
    }

/**
 * What the TV offers of the models in [all].
 *
 * @param partialBytes how much of a model is there already
 * @param ownStorage where the models go
 */
class TvModelPicker(
    private val all: ModelPickerActions,
    private val downloads: StateFlow<Map<AiModelId, DownloadState>>,
    private val ai: TvAi,
    private val connectivity: ConnectivityMonitor,
    private val partialBytes: (ModelSpec) -> Long,
    private val ownStorage: suspend () -> DownloadDrive?,
    private val notifier: InAppNotifier,
    private val scope: CoroutineScope,
) : ModelPickerActions by all {
    private val followers = mutableMapOf<AiModelId, Job>()

    override val tiles: Flow<ModelTiles> = all.tiles.map { tiles ->
        // The shared limit for "may not run" is above the memory that is enough here
        tiles.copy(list = tiles.list.filter { ai.offers(it.id) }.map { it.copy(mayNotRun = false) })
    }

    override fun isMetered(): Boolean = (connectivity.isOnline.value as? Connectivity.Status.Connected)?.metered == true

    override fun download(id: AiModelId, allowMetered: Boolean) {
        val spec = ModelCatalog.spec(id) ?: return
        synchronized(followers) {
            followers[id]?.cancel()
            followers[id] = scope.launch {
                if (!hasSpace(spec)) return@launch
                all.download(id, allowMetered)
                sayFailure(id)
            }
        }
    }

    private suspend fun hasSpace(spec: ModelSpec): Boolean {
        val drive = ownStorage()
        val needed = spec.spaceBytes - partialBytes(spec)
        when {
            drive == null -> notifier.error("The TV's storage isn't available")
            drive.freeBytes - needed < MIN_FREE_BYTES -> notifier.error(
                "Not enough space",
                "The model needs ${sizeText(needed)}, and 500 MB have to stay free on ${drive.name}",
            )

            else -> return true
        }
        return false
    }

    /** The page may be long gone by then. */
    private suspend fun sayFailure(id: AiModelId) {
        fun Map<AiModelId, DownloadState>.failure() = (get(id) as? DownloadState.Failed)?.reason?.takeIf { it != DownloadError.Network }
        val end = downloads
            // What is left of the last try
            .dropWhile { it[id] == null || it.failure() != null }
            .first { it[id] == null || it.failure() != null }
        end.failure()?.let { notifier.error("The AI model wasn't downloaded", it.text) }
    }
}
