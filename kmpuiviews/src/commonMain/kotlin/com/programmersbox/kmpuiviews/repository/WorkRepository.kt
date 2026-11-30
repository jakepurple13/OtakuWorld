package com.programmersbox.kmpuiviews.repository

import com.programmersbox.kmpuiviews.presentation.settings.workerinfo.WorkerInfoModel
import com.programmersbox.sharedcomponents.backup.ItemResult
import io.github.vinceglb.filekit.PlatformFile
import kotlinx.coroutines.flow.Flow
import kotlinx.datetime.LocalDateTime

interface WorkRepository {
    val manualCheck: Flow<List<WorkInfoKmp>>
    val allWorkCheck: Flow<List<WorkInfoKmp>>
    fun pruneWork()

    /** False where [pruneWork] does nothing, so callers can hide the action. */
    val canPruneWork: Boolean get() = true
    fun checkManually()

    /**
     * Rechecks only the failed items of the last update check and merges the result into it.
     * Returns false, without starting anything, when an update check is already running or queued.
     */
    fun retryFailedUpdates(): Boolean
}

data class WorkInfoKmp(
    val state: String,
    val source: String,
    val progress: Int?,
    val max: Int?,
    val nextScheduleTimeMillis: LocalDateTime,
)

interface BackgroundWorkHandler {
    fun localToCloudListener(): Flow<List<WorkInfoKmp>>
    fun cloudToLocalListener(): Flow<List<WorkInfoKmp>>
    fun syncLocalToCloud()
    fun syncCloudToLocal()
    fun setupPeriodicCheckers()
    fun workerInfoFlow(): Flow<List<WorkerInfoModel>>
    fun sourceUpdate()
    fun runNow(workerKey: String): Boolean
    fun cancel(uuid: String)
    fun startBackup(file: PlatformFile, selectedKeys: Set<String>, selectedListIds: Set<String>? = null)
    fun startRestore(file: PlatformFile, selectedKeys: Set<String>, selectedListIds: Set<String>? = null)
    fun backupResultsFlow(): Flow<List<ItemResult>>
    fun restoreResultsFlow(): Flow<List<ItemResult>>
}