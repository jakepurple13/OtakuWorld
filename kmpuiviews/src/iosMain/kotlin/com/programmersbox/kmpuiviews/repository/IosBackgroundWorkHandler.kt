package com.programmersbox.kmpuiviews.repository

import com.programmersbox.kmpuiviews.workers.WorkerInfoModel
import com.programmersbox.sharedcomponents.backup.ItemResult
import com.programmersbox.sharedcomponents.notifier.InAppNotifier
import io.github.vinceglb.filekit.PlatformFile
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf

/** iOS has no background work yet: nothing is scheduled or listed, and a backup or restore fails right away. */
class IosBackgroundWorkHandler(private val notifier: InAppNotifier) : BackgroundWorkHandler {
    private val backupResults = MutableStateFlow<List<ItemResult>>(emptyList())
    private val restoreResults = MutableStateFlow<List<ItemResult>>(emptyList())
    private var attempts = 0

    override fun localToCloudListener(): Flow<List<WorkInfoKmp>> = flowOf(emptyList())

    override fun cloudToLocalListener(): Flow<List<WorkInfoKmp>> = flowOf(emptyList())

    override fun syncLocalToCloud() = Unit

    override fun syncCloudToLocal() = Unit

    override fun setupPeriodicCheckers() = Unit

    override fun workerInfoFlow(): Flow<List<WorkerInfoModel>> = flowOf(emptyList())

    override fun sourceUpdate() {
        notifier.error("Checking for source updates isn't available on iOS yet")
    }

    override fun runNow(workerKey: String): Boolean = false

    override fun cancel(uuid: String) = Unit

    override fun startBackup(file: PlatformFile, selectedKeys: Set<String>, selectedListIds: Set<String>?) {
        backupResults.value = fail(selectedKeys, "Backup isn't available on iOS yet")
    }

    override fun startRestore(file: PlatformFile, selectedKeys: Set<String>, selectedListIds: Set<String>?) {
        restoreResults.value = fail(selectedKeys, "Restore isn't available on iOS yet")
    }

    override fun backupResultsFlow(): Flow<List<ItemResult>> = backupResults

    override fun restoreResultsFlow(): Flow<List<ItemResult>> = restoreResults

    private fun fail(keys: Set<String>, message: String): List<ItemResult> {
        notifier.error(message)
        // The wizards take a result that equals the last one for a leftover and keep waiting, so each one is numbered.
        attempts++
        return keys.map { ItemResult(key = it, success = false, timeTaken = "Attempt $attempts", error = message) }
    }
}
