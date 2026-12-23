package com.programmersbox.kmpuiviews.workers

import android.content.Context
import android.net.ConnectivityManager
import androidx.work.ExistingWorkPolicy
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.await
import com.programmersbox.kmpuiviews.domain.aimodel.AiModelId
import com.programmersbox.kmpuiviews.domain.aimodel.DownloadState
import com.programmersbox.kmpuiviews.domain.aimodel.ModelCatalog
import com.programmersbox.kmpuiviews.domain.aimodel.ModelDownloader
import com.programmersbox.kmpuiviews.domain.aimodel.ModelDownloads
import com.programmersbox.kmpuiviews.domain.aimodel.ModelSpec
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/** [ModelDownloads] as one unique [ModelDownloadWorker] per model. Its state is WorkManager's, so it survives restarts. */
class WorkManagerModelDownloads(
    context: Context,
    private val downloader: ModelDownloader,
    /** Where the last dismissed failure of each model is kept. WorkManager can't forget a single job. */
    private val dismissedDir: File,
    /** When false, nothing is ever downloaded. */
    private val runsLocalModels: Boolean,
    private val scope: CoroutineScope,
) : ModelDownloads {
    private val workManager by lazy { WorkManager.getInstance(context) }
    private val connectivity by lazy { context.getSystemService(ConnectivityManager::class.java) }
    private val specs = AiModelId.entries.mapNotNull(ModelCatalog::spec)

    // Runs the calls for one model in the order they were made.
    private val locks = specs.associate { it.id to Mutex() }
    private val dismissals = MutableStateFlow(0)

    override val state: StateFlow<Map<AiModelId, DownloadState>> = combine(
        combine(specs.map { work(it.id) }) { it.toList() },
        dismissals,
    ) { works, _ ->
        specs.zip(works).mapNotNull { (spec, work) -> work?.let { stateOf(spec, it) }?.let { spec.id to it } }.toMap()
    }.flowOn(Dispatchers.IO).stateIn(scope, SharingStarted.Eagerly, emptyMap())

    init {
        // The app can end between a cancel and the cleanup. A file already in place may be a finished download.
        specs.forEach { spec ->
            act(spec.id) { if (work(spec.id).first()?.state == WorkInfo.State.CANCELLED) downloader.discardPartial(spec) }
        }
    }

    override fun start(id: AiModelId, allowMetered: Boolean) {
        act(id) {
            if (!runsLocalModels) return@act
            // One that waits for Wi-Fi or its next try would keep its old terms.
            val waiting = work(id).first()?.state == WorkInfo.State.ENQUEUED
            enqueue(id, allowMetered, if (waiting) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP)
        }
    }

    override fun retry(id: AiModelId) {
        act(id) {
            val waiting = work(id).first()?.takeIf { it.state == WorkInfo.State.ENQUEUED } ?: return@act
            enqueue(id, allowMetered = !ModelDownloadWorker.jobOf(waiting).wifiOnly, ExistingWorkPolicy.REPLACE)
        }
    }

    private suspend fun enqueue(id: AiModelId, allowMetered: Boolean, policy: ExistingWorkPolicy) {
        workManager.enqueueUniqueWork(
            ModelDownloadWorker.workName(id),
            policy,
            ModelDownloadWorker.request(id, allowMetered),
        ).await()
    }

    override fun cancel(id: AiModelId): Job = act(id) { spec ->
        val before = work(id).first()?.let { ModelDownloadWorker.jobOf(it).status }
        workManager.cancelUniqueWork(ModelDownloadWorker.workName(id)).await()
        // First, so a full disk has room for the file below.
        downloader.clear(spec, before)
        work(id).first()?.takeIf { it.state == WorkInfo.State.FAILED }?.let {
            dismissedFile(spec).apply { parentFile?.mkdirs() }.writeText(it.id.toString())
            dismissals.update { n -> n + 1 }
        }
    }

    override fun dismiss(id: AiModelId) {
        if (state.value[id] is DownloadState.Failed) cancel(id)
    }

    // Also true without a network.
    override fun isMetered(): Boolean = connectivity.isActiveNetworkMetered

    private fun act(id: AiModelId, block: suspend (ModelSpec) -> Unit): Job {
        val spec = ModelCatalog.spec(id) ?: return Job().apply { complete() }
        // Undispatched, so the calls queue up in order.
        return scope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                locks.getValue(id).withLock { withContext(Dispatchers.IO) { block(spec) } }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    private fun work(id: AiModelId): Flow<WorkInfo?> =
        workManager.getWorkInfosForUniqueWorkFlow(ModelDownloadWorker.workName(id)).map { it.firstOrNull() }

    private fun stateOf(spec: ModelSpec, work: WorkInfo): DownloadState? {
        if (work.state == WorkInfo.State.FAILED && dismissedFile(spec).run { isFile && readText() == work.id.toString() }) return null
        return ModelDownloadWorker.jobOf(work).toState(
            metered = isMetered(),
            online = connectivity.activeNetwork != null,
            onDisk = downloader.partialBytes(spec),
            total = spec.sizeBytes,
        )
    }

    private fun dismissedFile(spec: ModelSpec) = File(dismissedDir, "${spec.fileName}.dismissed")
}
