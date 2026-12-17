package com.programmersbox.kmpuiviews.repository

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.ListenableWorker
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequest
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.programmersbox.datastore.MediaCheckerNetworkType
import com.programmersbox.datastore.NewSettingsHandling
import com.programmersbox.kmpuiviews.workers.WorkerDisplayRegistry
import com.programmersbox.kmpuiviews.workers.WorkerInfoModel
import com.programmersbox.kmpuiviews.workers.toWorkerInfoModel
import com.programmersbox.kmpuiviews.utils.toLocalDateTime
import com.programmersbox.kmpuiviews.workers.AppCheckWorker
import com.programmersbox.kmpuiviews.workers.AppCleanupWorker
import com.programmersbox.kmpuiviews.workers.BackupWorker
import com.programmersbox.kmpuiviews.workers.CloudToLocalSyncWorker
import com.programmersbox.kmpuiviews.workers.LocalToCloudSyncWorker
import com.programmersbox.kmpuiviews.workers.OrphanSidecarWorker
import com.programmersbox.kmpuiviews.workers.ReleaseNotesWorker
import com.programmersbox.kmpuiviews.workers.RestoreWorker
import com.programmersbox.kmpuiviews.workers.SourceUpdateChecker
import com.programmersbox.kmpuiviews.workers.UpdateFlowWorker
import com.programmersbox.kmpuiviews.workers.allWorkInfosFlow
import com.programmersbox.kmpuiviews.workers.toSnapshot
import com.programmersbox.sharedcomponents.backup.ItemResult
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.dialogs.toAndroidUri
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.datetime.TimeZone
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import java.util.UUID
import java.util.concurrent.TimeUnit

class BackgroundWorkHandlerImpl(
    context: Context,
    private val settingsHandling: NewSettingsHandling,
    private val history: WorkRunHistory,
    private val registry: WorkerDisplayRegistry,
) : BackgroundWorkHandler {

    private val workManager by lazy { WorkManager.getInstance(context) }

    override fun workerInfoFlow(): Flow<List<WorkerInfoModel>> = combine(
        workManager.allWorkInfosFlow(),
        history.recentRuns(),
    ) { infos, runs ->
        val timeZone = TimeZone.currentSystemDefault()
        infos.map { it.toSnapshot().toWorkerInfoModel(registry, runs, timeZone) }
    }

    override fun localToCloudListener(): Flow<List<WorkInfoKmp>> = workManager
        .getWorkInfosForUniqueWorkFlow("local_to_cloud")
        .map { list ->
            list.map {
                WorkInfoKmp(
                    state = it.state.toString(),
                    source = it.progress.getString("source").orEmpty(),
                    progress = it.progress.getInt("progress", 0),
                    max = it.progress.getInt("max", 0),
                    nextScheduleTimeMillis = it.nextScheduleTimeMillis.toLocalDateTime()
                )
            }
        }

    override fun cloudToLocalListener(): Flow<List<WorkInfoKmp>> = workManager
        .getWorkInfosForUniqueWorkFlow("cloud_to_local")
        .map { list ->
            list.map {
                WorkInfoKmp(
                    state = it.state.toString(),
                    source = it.progress.getString("source").orEmpty(),
                    progress = it.progress.getInt("progress", 0),
                    max = it.progress.getInt("max", 0),
                    nextScheduleTimeMillis = it.nextScheduleTimeMillis.toLocalDateTime()
                )
            }
        }

    override fun syncLocalToCloud() {
        workManager.enqueueUniqueWork(
            "local_to_cloud",
            ExistingWorkPolicy.KEEP,
            OneTimeWorkRequestBuilder<LocalToCloudSyncWorker>()
                .build()
        )
    }

    override fun syncCloudToLocal() {
        workManager.enqueueUniqueWork(
            "cloud_to_local",
            ExistingWorkPolicy.KEEP,
            OneTimeWorkRequestBuilder<CloudToLocalSyncWorker>()
                .build()
        )
    }

    @OptIn(DelicateCoroutinesApi::class)
    override fun setupPeriodicCheckers() {
        AppCleanupWorker.setupWorker(workManager)

        workManager.enqueueUniquePeriodicWork(
            "orphanSidecars",
            ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<OrphanSidecarWorker>(
                repeatInterval = 7,
                repeatIntervalTimeUnit = TimeUnit.DAYS
            )
                .setConstraints(
                    Constraints.Builder()
                        .setRequiresDeviceIdle(true)
                        .setRequiresBatteryNotLow(true)
                        .build()
                )
                .build()
        )

        workManager.enqueueUniquePeriodicWork(
            "appChecks",
            ExistingPeriodicWorkPolicy.UPDATE,
            PeriodicWorkRequestBuilder<AppCheckWorker>(
                repeatInterval = 7,
                repeatIntervalTimeUnit = TimeUnit.DAYS
            )
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .setRequiresBatteryNotLow(false)
                        .setRequiresCharging(false)
                        .setRequiresDeviceIdle(false)
                        .setRequiresStorageNotLow(false)
                        .build()
                )
                .setInitialDelay(10, TimeUnit.SECONDS)
                .build()
        )

        workManager.enqueueUniquePeriodicWork(
            "releaseNotes",
            ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<ReleaseNotesWorker>(
                repeatInterval = 7,
                repeatIntervalTimeUnit = TimeUnit.DAYS
            )
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .build()
                )
                .setInitialDelay(10, TimeUnit.SECONDS)
                .build()
        )

        workManager.enqueueUniquePeriodicWork(
            "sourceChecks",
            ExistingPeriodicWorkPolicy.UPDATE,
            PeriodicWorkRequestBuilder<SourceUpdateChecker>(
                repeatInterval = 1,
                repeatIntervalTimeUnit = TimeUnit.DAYS
            )
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .setRequiresBatteryNotLow(false)
                        .setRequiresCharging(false)
                        .setRequiresDeviceIdle(false)
                        .setRequiresStorageNotLow(false)
                        .build()
                )
                .setInitialDelay(10, TimeUnit.SECONDS)
                .build()
        )

        settingsHandling
            .mediaCheckerSettings
            .asFlow()
            .onEach {
                if (it.shouldRun) {
                    workManager.enqueueUniquePeriodicWork(
                        "updateFlowChecks",
                        ExistingPeriodicWorkPolicy.UPDATE,
                        PeriodicWorkRequestBuilder<UpdateFlowWorker>(
                            it.interval, TimeUnit.HOURS,
                            5, TimeUnit.MINUTES
                        )
                            .setInputData(workDataOf(UpdateFlowWorker.CHECK_ALL to false))
                            .setConstraints(
                                Constraints.Builder()
                                    .setRequiredNetworkType(
                                        when (it.networkType) {
                                            MediaCheckerNetworkType.Connected -> NetworkType.CONNECTED
                                            MediaCheckerNetworkType.Metered -> NetworkType.METERED
                                            MediaCheckerNetworkType.Unmetered -> NetworkType.UNMETERED
                                        }
                                    )
                                    .setRequiresCharging(it.requiresCharging)
                                    .setRequiresBatteryNotLow(it.requiresBatteryNotLow)
                                    .build()
                            )
                            .setInitialDelay(10, TimeUnit.SECONDS)
                            .build()
                    )
                } else {
                    workManager.cancelUniqueWork("updateFlowChecks")
                }
            }
            .launchIn(GlobalScope)

        /*combine(
            dataStoreHandling
                .shouldCheck
                .asFlow()
                .distinctUntilChanged(),
            dataStoreHandling
                .updateHourCheck
                .asFlow()
                .distinctUntilChanged()
        ) { should, interval -> should to interval }
            .distinctUntilChanged()
            .onEach { check ->
                if (check.first) {
                    workManager.enqueueUniquePeriodicWork(
                        "updateFlowChecks",
                        ExistingPeriodicWorkPolicy.UPDATE,
                        PeriodicWorkRequestBuilder<UpdateFlowWorker>(
                            check.second, TimeUnit.HOURS,
                            5, TimeUnit.MINUTES
                        )
                            .setInputData(workDataOf(UpdateFlowWorker.CHECK_ALL to false))
                            .setConstraints(
                                Constraints.Builder()
                                    // metered is mobile data
                                    // unmetered is wifi only
                                    .setRequiredNetworkType(NetworkType.CONNECTED)
                                    .setRequiresCharging(false) //default is false
                                    .setRequiresBatteryNotLow(false) //default is false
                                    .build()
                            )
                            .setInitialDelay(10, TimeUnit.SECONDS)
                            .build()
                    )
                } else {
                    workManager.cancelUniqueWork("updateFlowChecks")
                }
            }
            .launchIn(GlobalScope)*/

        /*dataStoreHandling
            .shouldCheck
            .asFlow()
            .distinctUntilChanged()
            .onEach { check ->
                if (check) {
                    work.enqueueUniquePeriodicWork(
                        "updateFlowChecks",
                        ExistingPeriodicWorkPolicy.KEEP,
                        PeriodicWorkRequestBuilder<UpdateFlowWorker>(
                            1, TimeUnit.HOURS,
                            5, TimeUnit.MINUTES
                        )
                            .setInputData(workDataOf(UpdateFlowWorker.CHECK_ALL to false))
                            .setConstraints(
                                Constraints.Builder()
                                    .setRequiredNetworkType(NetworkType.CONNECTED)
                                    .build()
                            )
                            .setInitialDelay(10, TimeUnit.SECONDS)
                            .build()
                    )
                } else {
                    work.cancelUniqueWork("updateFlowChecks")
                }
            }
            .launchIn(GlobalScope)*/
    }

    override fun sourceUpdate() {
        workManager
            .enqueueUniqueWork(
                "sourceCheck",
                ExistingWorkPolicy.KEEP,
                OneTimeWorkRequestBuilder<SourceUpdateChecker>()
                    .setConstraints(
                        Constraints.Builder()
                            .setRequiredNetworkType(NetworkType.CONNECTED)
                            .setRequiresBatteryNotLow(false)
                            .setRequiresCharging(false)
                            .setRequiresDeviceIdle(false)
                            .setRequiresStorageNotLow(false)
                            .build()
                    )
                    .build()
            )
    }

    override fun runNow(workerKey: String): Boolean {
        if (registry.forKey(workerKey)?.allowRunNow != true) return false
        val workerClass = runCatching { Class.forName(workerKey).asSubclass(ListenableWorker::class.java) }
            .getOrNull()
            ?: return false
        workManager.enqueueUniqueWork(
            "runNow_$workerKey",
            ExistingWorkPolicy.KEEP,
            OneTimeWorkRequest.Builder(workerClass)
                .addTag("runNow")
                .build()
        )
        return true
    }

    override fun cancel(uuid: String) {
        workManager.cancelWorkById(UUID.fromString(uuid))
    }

    override fun startBackup(file: PlatformFile, selectedKeys: Set<String>, selectedListIds: Set<String>?) {
        workManager.enqueueUniqueWork(
            "backup",
            ExistingWorkPolicy.KEEP,
            OneTimeWorkRequestBuilder<BackupWorker>()
                .setInputData(
                    workDataOf(
                        "uri" to file.toAndroidUri("").toString(),
                        "selectedKeys" to selectedKeys.toTypedArray(),
                        "hasListFilter" to (selectedListIds != null),
                        "selectedListIds" to (selectedListIds ?: emptySet()).toTypedArray(),
                    )
                )
                .build()
        )
    }

    override fun startRestore(file: PlatformFile, selectedKeys: Set<String>, selectedListIds: Set<String>?) {
        workManager.enqueueUniqueWork(
            "restore",
            ExistingWorkPolicy.KEEP,
            OneTimeWorkRequestBuilder<RestoreWorker>()
                .setInputData(
                    workDataOf(
                        "uri" to file.toAndroidUri("").toString(),
                        "selectedKeys" to selectedKeys.toTypedArray(),
                        "hasListFilter" to (selectedListIds != null),
                        "selectedListIds" to (selectedListIds ?: emptySet()).toTypedArray(),
                    )
                )
                .build()
        )
    }

    override fun backupResultsFlow(): Flow<List<ItemResult>> = workManager
        .getWorkInfosForUniqueWorkFlow("backup")
        .map { infos ->
            infos.firstOrNull()
                ?.let { it.outputData.getString("results") ?: it.progress.getString("results") }
                ?.let { Json.decodeFromString<List<ItemResult>>(it) }
                .orEmpty()
        }

    override fun restoreResultsFlow(): Flow<List<ItemResult>> = workManager
        .getWorkInfosForUniqueWorkFlow("restore")
        .map { infos ->
            infos.firstOrNull()
                ?.let { it.outputData.getString("results") ?: it.progress.getString("results") }
                ?.let { Json.decodeFromString<List<ItemResult>>(it) }
                .orEmpty()
        }
}