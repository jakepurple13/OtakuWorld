package com.programmersbox.kmpuiviews.repository

import ca.gosyer.appdirs.AppDirs
import com.programmersbox.datastore.DataStoreHandling
import com.programmersbox.datastore.MediaCheckerNetworkType
import com.programmersbox.datastore.NewSettingsHandling
import com.programmersbox.datastore.SettingsSerializer
import com.programmersbox.datastore.createProtobuf
import com.programmersbox.kmpuiviews.BuildType
import com.programmersbox.kmpuiviews.ExtensionWatcher
import com.programmersbox.kmpuiviews.MangaDesktopSettings
import com.programmersbox.kmpuiviews.domain.MediaUpdateChecker
import com.programmersbox.kmpuiviews.domain.updatecheck.UpdateCheckMode
import com.programmersbox.kmpuiviews.releasenotes.ReleaseNotesRepository
import com.programmersbox.telemetry.CrashReporter
import com.programmersbox.kmpuiviews.workers.WorkerDisplayRegistry
import com.programmersbox.kmpuiviews.workers.WorkerInfoModel
import com.programmersbox.kmpuiviews.repository.BackgroundWorkHandlerImpl.Companion.ManualSyncId
import com.programmersbox.kmpuiviews.utils.AppConfig
import com.programmersbox.kmpuiviews.utils.Backup
import com.programmersbox.sharedcomponents.backup.ItemResult
import dev.nucleusframework.scheduler.DesktopBootReceiver
import dev.nucleusframework.scheduler.DesktopTask
import dev.nucleusframework.scheduler.DesktopTaskScheduler
import dev.nucleusframework.scheduler.ExistingTaskPolicy
import dev.nucleusframework.scheduler.NetworkType
import dev.nucleusframework.scheduler.TaskContext
import dev.nucleusframework.scheduler.TaskData
import dev.nucleusframework.scheduler.TaskId
import dev.nucleusframework.scheduler.TaskRegistry
import dev.nucleusframework.scheduler.TaskRequest
import dev.nucleusframework.scheduler.TaskResult
import dev.nucleusframework.scheduler.inputData
import dev.nucleusframework.scheduler.testing.TestTaskRunner
import io.github.vinceglb.filekit.PlatformFile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.delay
import kotlinx.datetime.TimeZone
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import org.koin.core.context.startKoin
import org.koin.core.module.Module
import org.koin.core.module.dsl.singleOf
import org.koin.dsl.module
import com.programmersbox.telemetry.noOpTelemetryModule
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.measureTimedValue

class BackgroundWorkHandlerImpl(
    private val settingsHandling: NewSettingsHandling,
    private val resultsHolder: BackupResultsHolder,
    private val history: WorkRunHistory,
    private val registry: WorkerDisplayRegistry,
    private val tracker: DesktopManualCheckTracker,
    private val workRepository: WorkRepository,
) : BackgroundWorkHandler {
    override fun localToCloudListener(): Flow<List<WorkInfoKmp>> = flowOf(emptyList())

    override fun cloudToLocalListener(): Flow<List<WorkInfoKmp>> = flowOf(emptyList())

    override fun syncLocalToCloud() {

    }

    override fun syncCloudToLocal() {

    }

    override fun setupPeriodicCheckers() {
        val scheduler = DesktopTaskScheduler
        // Weekly run history cleanup; desktop has no cleanup worker, so it runs on app start
        GlobalScope.launch(Dispatchers.IO) {
            // Backup, restore and the manual check died with the last process if it was killed mid-run
            try {
                history.closeInAppRunsOnLaunch(System.currentTimeMillis())
            } catch (e: Exception) {
                println("Work run history close failed: ${e.message}")
            }
            try {
                history.pruneIfDue(System.currentTimeMillis())
            } catch (e: Exception) {
                println("Work run history prune failed: ${e.message}")
            }
        }
        scheduler.enqueue(
            TaskRequest.periodic(
                taskId = ReleaseNotesId,
                interval = 7.days,
            ) {
                constraints { requiredNetworkType = NetworkType.CONNECTED }
                existingTaskPolicy(ExistingTaskPolicy.KEEP)
            }
        )
        // KEEP on launch so opening the app doesn't restart the interval; REPLACE afterwards so
        // interval and network changes made in settings take effect.
        var isFirstEmission = true
        settingsHandling
            .mediaCheckerSettings
            .asFlow()
            .onEach {
                val policy = if (isFirstEmission) ExistingTaskPolicy.KEEP else ExistingTaskPolicy.REPLACE
                isFirstEmission = false
                if (it.shouldRun) {
                    scheduler.enqueue(
                        TaskRequest.periodic(
                            taskId = SyncId,
                            interval = it.interval.hours,
                        ) {
                            constraints {
                                requiresCharging = it.requiresCharging
                                requiresBatteryNotLow = it.requiresBatteryNotLow
                                requiredNetworkType = when (it.networkType) {
                                    MediaCheckerNetworkType.Connected -> NetworkType.CONNECTED
                                    else -> NetworkType.UNMETERED
                                }
                            }
                            existingTaskPolicy(policy)
                        }
                    )
                } else {
                    scheduler.cancel(SyncId)
                }
            }
            .launchIn(GlobalScope)
    }

    override fun workerInfoFlow(): Flow<List<WorkerInfoModel>> {
        val osScheduler = desktopOsScheduler()
        // Re-query every tick: the scheduler's headless process writes the same history DB
        val polled = flow {
            while (true) {
                val tasks = runCatching { DesktopTaskScheduler.getAllTasks() }.getOrDefault(emptyList())
                val runs = runCatching { history.snapshot() }.getOrDefault(emptyMap())
                emit(tasks to runs)
                delay(3.seconds)
            }
        }.flowOn(Dispatchers.IO)
        return combine(
            polled,
            tracker.state,
            settingsHandling.mediaCheckerSettings.asFlow(),
        ) { (tasks, runs), manual, settings ->
            desktopWorkerModels(
                tasks = tasks,
                manual = manual,
                history = runs,
                registry = registry,
                syncIntervalHours = settings.interval.takeIf { settings.shouldRun },
                osScheduler = osScheduler,
                nowMillis = System.currentTimeMillis(),
                timeZone = TimeZone.currentSystemDefault(),
            )
        }
    }

    override fun sourceUpdate() {

    }

    override fun runNow(workerKey: String): Boolean {
        if (workerKey == ReleaseNotesId.value) {
            return releaseNotesRun.tryRun { TestTaskRunner.runTask(ReleaseNotesTask(), ReleaseNotesId) }
        }
        if (workerKey != SyncId.value || tracker.isRunning) return false
        workRepository.checkManually()
        return true
    }

    override fun cancel(uuid: String) {
        if (uuid == ManualSyncId.value) {
            tracker.cancel()
            return
        }
        // Otherwise only OS-scheduled tasks can be cancelled; in-app backup/restore cannot
        scope.launch {
            val isScheduled = runCatching { DesktopTaskScheduler.getAllTasks() }
                .getOrDefault(emptyList())
                .any { it.taskId.value == uuid }
            if (isScheduled) DesktopTaskScheduler.cancel(TaskId(uuid))
        }
    }

    private val scope = CoroutineScope(Dispatchers.IO)
    private val releaseNotesRun = SingleRun(scope)

    override fun startBackup(file: PlatformFile, selectedKeys: Set<String>, selectedListIds: Set<String>?) {
        scope.launch {
            TestTaskRunner.runTask(
                BackupWorker(),
                BackupId,
                inputData = TaskData.of(BackupRestoreData(file, selectedKeys, selectedListIds))
            )
        }
    }

    override fun startRestore(file: PlatformFile, selectedKeys: Set<String>, selectedListIds: Set<String>?) {
        scope.launch {
            TestTaskRunner.runTask(
                RestoreWorker(),
                RestoreId,
                inputData = TaskData.of(BackupRestoreData(file, selectedKeys, selectedListIds))
            )
        }
    }

    override fun backupResultsFlow(): Flow<List<ItemResult>> = resultsHolder.backupResults
    override fun restoreResultsFlow(): Flow<List<ItemResult>> = resultsHolder.restoreResults

    companion object {
        val SyncId = TaskId("sync")
        val ManualSyncId = TaskId("manualSync")
        val BackupId = TaskId("backup")
        val RestoreId = TaskId("restore")
        val ReleaseNotesId = TaskId("releaseNotes")

        /** Koin modules of the headless scheduler process; [appDirs] keeps its stores on the UI process's files. */
        fun headlessModules(appDirs: AppDirs, kmpModule: Module): List<Module> = listOf(
            module {
                single { appDirs }
                single {
                    AppConfig(
                        "MangaWorld",
                        BuildType.NoFirebase,
                        false
                    )
                }
                single {
                    ExtensionWatcher(
                        extensionsDir = get<MangaDesktopSettings>()
                            .extensionDirectory
                            .asFlow()
                    )
                }
            },
            module {
                includes(kmpModule, noOpTelemetryModule(printToConsole = true))
                singleOf(::DataStoreHandling)
                single {
                    NewSettingsHandling(
                        createProtobuf(
                            serializer = SettingsSerializer(),
                            fileName = File(
                                System.getProperty("user.home"),
                                "Settings.preferences_pb"
                            ).absolutePath,
                        ),
                    )
                }
            }
        )

        fun setupSyncCheckers(args: Array<String>, appDirs: AppDirs, kmpModule: Module): Boolean {
            if (DesktopBootReceiver.isSchedulerInvocation(args)) {
                startKoin { modules(headlessModules(appDirs, kmpModule)) }

                val registry = TaskRegistry.Builder()
                    .register(SyncId) { SyncCheckWorker() }
                    .register(ManualSyncId) { SyncCheckWorker() }
                    .register(BackupId) { BackupWorker() }
                    .register(RestoreId) { RestoreWorker() }
                    .register(ReleaseNotesId) { ReleaseNotesTask() }
                    .build()
                DesktopBootReceiver.handle(args = args, registry = registry)
                return true// Don't open the UI
            }
            return false
        }
    }
}

class SyncCheckWorker : DesktopTask, KoinComponent {
    private val mediaUpdateChecker: MediaUpdateChecker by inject()
    private val dataStoreHandling: DataStoreHandling by inject()
    private val tracker: DesktopManualCheckTracker by inject()
    private val crashReporter: CrashReporter by inject()
    private val history: WorkRunHistory by inject()

    override suspend fun doWork(context: TaskContext): TaskResult = history.recordDesktopRun(
        taskId = context.taskId,
        now = System::currentTimeMillis,
    ) { check(context) }

    private suspend fun check(context: TaskContext): TaskResult {
        return try {
            //TODO: Need to implement notifications
            val data = context.inputData<SyncCheckData>()
            println("Data: $data")
            //update.sendRunningNotification(100, 0, getString(Res.string.startingCheck))
            runCatching {
                /*setForeground(
                    createNotification(
                        max = 100,
                        progress = 0,
                        contextText = getString(Res.string.startingCheck)
                    )
                )*/
            }
            crashReporter.log("SyncCheckWorker start")
            dataStoreHandling.updateCheckingStart.set(System.currentTimeMillis())

            val items = mediaUpdateChecker.getFavoritesThatNeedUpdates(
                // The periodic run has no input data and only checks favorites with notifications on
                checkAll = data?.checkAll ?: false,
                mode = if (data?.retryFailed == true) UpdateCheckMode.RetryFailed else UpdateCheckMode.Full,
                putMetric = { name, value -> },
                onProgress = { progress ->
                    println("Progress: ${progress.checked}, Max: ${progress.total}, Source: ${progress.current}")
                    //update.sendRunningNotification(max, progress, source)
                    //runCatching { setForeground(createNotification(max, progress, source)) }
                },
                setProgress = { max, progress, source ->
                    tracker.progress(max, progress, source)
                    /*setProgress(
                        workDataOf(
                            "max" to max,
                            "progress" to progress,
                            "source" to source,
                        )
                    )*/
                }
            )

            println("Items: ${items.updates}")

            //update.onEnd(update.mapDbModel(items))/* { id, notification -> setForegroundInfo(id, notification) }*/
            crashReporter.log("SyncCheckWorker finished")

            if (data?.cancel == true) {
                val scheduler = DesktopTaskScheduler
                val cancel = scheduler.cancel(ManualSyncId)
                println("Cancelled: $cancel")
            }

            TaskResult.Success
        } catch (e: CancellationException) {
            // Let a cancelled manual check end as cancelled, not as a failed check
            throw e
        } catch (e: Exception) {
            //update.sendFinishedNotification()
            TaskResult.Failure(e.message.orEmpty())
        } finally {
            dataStoreHandling.updateCheckingEnd.set(System.currentTimeMillis())
        }
    }

    @Serializable
    data class SyncCheckData(
        val cancel: Boolean,
        val retryFailed: Boolean = false,
        val checkAll: Boolean = true,
    )
}

/** Runs one [tryRun] block at a time on [scope]; a call made while one is running returns false. */
internal class SingleRun(private val scope: CoroutineScope) {
    private val running = AtomicBoolean(false)

    fun tryRun(block: suspend () -> Unit): Boolean {
        if (!running.compareAndSet(false, true)) return false
        scope.launch(start = CoroutineStart.ATOMIC) {
            try {
                block()
            } finally {
                running.set(false)
            }
        }
        return true
    }
}

class ReleaseNotesTask : DesktopTask, KoinComponent {
    private val repository: ReleaseNotesRepository by inject()
    private val history: WorkRunHistory by inject()

    override suspend fun doWork(context: TaskContext): TaskResult = history.recordDesktopRun(
        taskId = context.taskId,
        now = System::currentTimeMillis,
    ) {
        if (repository.refresh()) TaskResult.Success else TaskResult.Failure("Could not fetch release notes")
    }
}

class BackupWorker : DesktopTask, KoinComponent {
    private val backup: Backup by inject()
    private val resultsHolder: BackupResultsHolder by inject()
    private val history: WorkRunHistory by inject()

    override suspend fun doWork(context: TaskContext): TaskResult = history.recordDesktopRun(
        taskId = context.taskId,
        now = System::currentTimeMillis,
    ) { perform(context) }

    private suspend fun perform(context: TaskContext): TaskResult {
        val duration = measureTimedValue {
            runCatching {
                val data = context.inputData<BackupRestoreData>() ?: return@runCatching
                val results = backup.createBackup(data.file, data.selectedKeys, data.selectedListIds) { }
                resultsHolder.backupResults.value = results
            }
                .fold(
                    onSuccess = { TaskResult.Success },
                    onFailure = { TaskResult.Failure(it.message.orEmpty()) }
                )
        }

        println("Took ${duration.duration} to backup")
        return duration.value
    }
}

class RestoreWorker : DesktopTask, KoinComponent {
    private val backup: Backup by inject()
    private val resultsHolder: BackupResultsHolder by inject()
    private val history: WorkRunHistory by inject()

    override suspend fun doWork(context: TaskContext): TaskResult = history.recordDesktopRun(
        taskId = context.taskId,
        now = System::currentTimeMillis,
    ) { perform(context) }

    private suspend fun perform(context: TaskContext): TaskResult {
        val duration = measureTimedValue {
            runCatching {
                val data = context.inputData<BackupRestoreData>() ?: return@runCatching
                val results = backup.restoreBackup(data.file, data.selectedKeys, data.selectedListIds) { }
                resultsHolder.restoreResults.value = results
            }
                .fold(
                    onSuccess = { TaskResult.Success },
                    onFailure = { TaskResult.Failure(it.message.orEmpty()) }
                )
        }

        println("Took ${duration.duration} to backup")
        return duration.value
    }
}

class BackupResultsHolder {
    val backupResults = MutableStateFlow<List<ItemResult>>(emptyList())
    val restoreResults = MutableStateFlow<List<ItemResult>>(emptyList())
}

@Serializable
data class BackupRestoreData(
    val file: PlatformFile,
    val selectedKeys: Set<String>,
    val selectedListIds: Set<String>? = null,
)