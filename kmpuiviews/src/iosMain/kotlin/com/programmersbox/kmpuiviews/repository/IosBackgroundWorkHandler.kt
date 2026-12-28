package com.programmersbox.kmpuiviews.repository

import com.programmersbox.kmpuiviews.workers.WorkerInfoModel
import com.programmersbox.sharedcomponents.backup.ItemResult
import io.github.vinceglb.filekit.PlatformFile
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf

/** iOS has no background work yet: nothing is scheduled or listed, and a backup or restore fails right away. */
class IosBackgroundWorkHandler : BackgroundWorkHandler {
    private val backupResults = MutableStateFlow<List<ItemResult>>(emptyList())
    private val restoreResults = MutableStateFlow<List<ItemResult>>(emptyList())

    override fun localToCloudListener(): Flow<List<WorkInfoKmp>> = flowOf(emptyList())

    override fun cloudToLocalListener(): Flow<List<WorkInfoKmp>> = flowOf(emptyList())

    override fun syncLocalToCloud() = Unit

    override fun syncCloudToLocal() = Unit

    override fun setupPeriodicCheckers() = Unit

    override fun workerInfoFlow(): Flow<List<WorkerInfoModel>> = flowOf(emptyList())

    override fun sourceUpdate() = Unit

    override fun runNow(workerKey: String): Boolean = false

    override fun cancel(uuid: String) = Unit

    override fun startBackup(file: PlatformFile, selectedKeys: Set<String>, selectedListIds: Set<String>?) {
        backupResults.value = selectedKeys.map { unavailable(it, "Backup isn't available on iOS yet") }
    }

    override fun startRestore(file: PlatformFile, selectedKeys: Set<String>, selectedListIds: Set<String>?) {
        restoreResults.value = selectedKeys.map { unavailable(it, "Restore isn't available on iOS yet") }
    }

    override fun backupResultsFlow(): Flow<List<ItemResult>> = backupResults

    override fun restoreResultsFlow(): Flow<List<ItemResult>> = restoreResults

    private fun unavailable(key: String, message: String) =
        ItemResult(key = key, success = false, timeTaken = "", error = message)
}
