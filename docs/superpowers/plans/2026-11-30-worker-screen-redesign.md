# Background Work Screen Redesign Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Replace `WorkerInfoScreen` with the approved combined design (running hero, timeline, filter chips, full-detail cards with recent-run history) on Android and desktop, listing every worker and adding Run now.

**Architecture:** A new `work_runs.db` Room database stores per-worker run history behind a `WorkRunHistory` repository. Platform code turns raw work state into a common `WorkSnapshot`, and pure common functions map snapshots + history + a display registry into `WorkerInfoModel`s and detect run start/end events. Android records runs with an app-wide WorkInfo watcher plus explicit failure reports from our periodic workers; desktop tasks record their own runs and the handler polls `DesktopTaskScheduler.getAllTasks()`.

**Tech Stack:** Kotlin Multiplatform, Compose Multiplatform (Material 3 Expressive), Room 3 (`androidx.room3`) with `BundledSQLiteDriver` in tests, WorkManager 2.12, nucleus scheduler 2.5.18, Koin, kotlinx.coroutines test + Turbine.

**Spec:** `docs/superpowers/specs/2026-11-30-worker-screen-redesign-design.md` (mockup: `docs/superpowers/specs/2026-11-30-worker-screen-mockup.html`)

## Global Constraints

- Local builds/tests use the `noFirebase` flavor: `./gradlew :mangaworld:assembleNoFirebaseDebug`.
- Do not touch `ItemDatabase` or any existing database version. History lives only in the new `WorkRunDatabase` (`work_runs.db`, version 1).
- History cap: newest **20** runs per worker key; weekly (**7 days**) cleanup deletes runs older than **30 days** and closes open runs older than **1 day** as Stopped.
- Worker keys are runtime class names (`X::class.java.name`) on Android and `TaskId.value` on desktop. Never hard-code a worker class name as a string literal (R8 renames classes in release).
- Run now never modifies a scheduled request: separate `OneTimeWorkRequest`, tag `runNow`, unique name `runNow_<workerKey>`, `ExistingWorkPolicy.KEEP`.
- Every lazy item gets `Modifier.animateItem()`.
- ViewModel tests: `setMain(newSingleThreadContext(...))`, `ViewModelStore.clearAndJoin()` before `resetMain`, no sleeps or raised timeouts.
- All user-visible copy comes from the spec's Copy table, added to `kmpuiviews/src/commonMain/composeResources/values/strings.xml`.
- Keep the existing `WorkerInfoModel` constructor source-compatible (new fields get defaults) so `QuickActionsViewModel` and existing test fakes keep compiling.

## Review Focus

1. **App killed mid-run**: a run row stays open forever. Expect it closed as Stopped ("App closed during run") the next time the watcher starts. Test: Task 2 `closeOpenRunsExcept closes runs not in the running set`.
2. **Worker reports failure before the watcher sees RUNNING** (fast worker, conflated flow). Expect one Failed run, not zero or two. Test: Task 1 `markFailed opens a run when none is open`.
3. **One-time work finishes between two snapshots** (never observed RUNNING). Expect a run recorded with start = end. Test: Task 4 `terminal state without prior RUNNING emits started and finished`.
4. **Release build (R8)**: friendly names must still resolve. Expect registry keys from `::class.java.name`. Check: Task 5 Step 7 installs the `beta` build and confirms titles.
5. **Nothing scheduled and nothing running** (fresh install, all work cancelled). Expect "Nothing running" without a "next" part and a filter empty message, no crash on empty timeline. Test: Task 7 `idle with no scheduled work has no next`.

---

### Task 1: WorkRunDatabase and DAO

**Files:**
- Create: `favoritesdatabase/src/commonMain/kotlin/com/programmersbox/favoritesdatabase/WorkRunDatabase.kt`
- Modify: `favoritesdatabase/src/commonMain/kotlin/com/programmersbox/favoritesdatabase/DatabaseUtils.kt` (add `expect object WorkRunDatabaseConstructor`)
- Generated: `favoritesdatabase/schemas/com.programmersbox.favoritesdatabase.WorkRunDatabase/1.json` (commit it)
- Test: `favoritesdatabase/src/jvmTest/kotlin/com/programmersbox/favoritesdatabase/WorkRunDaoTest.kt`

**Interfaces:**
- Produces:
  - `@Entity(tableName = "work_runs") data class WorkRunEntity(@PrimaryKey(autoGenerate = true) val id: Long = 0, val workerKey: String, val workId: String, val startedAt: Long, val endedAt: Long? = null, val result: String? = null, val message: String? = null)` (columns snake_case via `@ColumnInfo`, index on `worker_key` and `work_id`).
  - `WorkRunDatabase.getInstance(builder: DatabaseBuilder): WorkRunDatabase` building `"work_runs.db"`; `abstract fun workRunDao(): WorkRunDao`.
  - `WorkRunDao`:
    - `fun observeAll(): Flow<List<WorkRunEntity>>` (ORDER BY started_at ASC)
    - `suspend fun getAll(): List<WorkRunEntity>` (same order)
    - `suspend fun ensureOpen(workId: String, workerKey: String, startedAt: Long, keep: Int = 20)` — `@Transaction`: insert only if no row with this `workId` and `ended_at IS NULL`, then trim that key to newest `keep` by `started_at`.
    - `suspend fun markFailed(workId: String, workerKey: String, message: String, at: Long)` — `@Transaction`: `ensureOpen(workId, workerKey, at)`, then set `result='Failed', message` on the open row.
    - `suspend fun finish(workId: String, endedAt: Long, result: String, message: String?)` — `UPDATE ... SET ended_at=:endedAt, result=COALESCE(result,:result), message=COALESCE(message,:message) WHERE work_id=:workId AND ended_at IS NULL`.
    - `suspend fun closeOpenExcept(runningWorkIds: List<String>, endedAt: Long, message: String)` — sets ended_at, `result='Stopped'`, message on open rows whose work_id is not in the list.
    - `suspend fun closeOpenStartedBefore(cutoff: Long, endedAt: Long, message: String)`
    - `suspend fun deleteStartedBefore(cutoff: Long)`

- [ ] **Step 1: Write failing tests** in `WorkRunDaoTest` (same setup as `ExceptionDaoTest`: temp file + `BundledSQLiteDriver`):
  - `ensureOpen twice for same workId inserts one row`
  - `ensureOpen trims to newest 20 per worker key` — 25 finished runs for key "A" (startedAt 1..25) + 1 for key "B" → key A has 20 rows, min startedAt 6; key B still 1.
  - `finish keeps a result already set by markFailed` — `markFailed("w1","A","boom",10)`, `finish("w1",20,"Succeeded",null)` → result "Failed", message "boom", endedAt 20.
  - `markFailed opens a run when none is open` — no prior rows → exactly 1 row, startedAt 10, result "Failed".
  - `closeOpenExcept closes only runs not listed` — open w1, w2; `closeOpenExcept(listOf("w2"), 50, "App closed during run")` → w1 Stopped/endedAt 50, w2 still open.
  - `deleteStartedBefore removes old rows only`.
- [ ] **Step 2: Run** `./gradlew :favoritesdatabase:jvmTest --tests "*WorkRunDaoTest*"` — Expected: FAIL (unresolved `WorkRunDatabase`).
- [ ] **Step 3: Implement** `WorkRunDatabase.kt` (pattern of `ExceptionDatabase.kt`, `version = 1`, no migrations) and the `expect object` in `DatabaseUtils.kt`.
- [ ] **Step 4: Run** the same command — Expected: PASS; schema JSON generated under `favoritesdatabase/schemas/`.
- [ ] **Step 5: Commit**

```bash
git add favoritesdatabase/
git commit -m "feat(db): add WorkRunDatabase for background work run history"
```

### Task 2: WorkRunHistory repository

**Files:**
- Create: `kmpuiviews/src/commonMain/kotlin/com/programmersbox/kmpuiviews/repository/WorkRunHistory.kt`
- Modify: `kmpuiviews/src/commonMain/kotlin/com/programmersbox/kmpuiviews/di/DatabaseModule.kt` (provide `WorkRunDao`)
- Modify: DI module that binds repositories (same place `ExceptionRepository`-style classes are bound in `kmpuiviews/.../di/AppModule.kt`): `singleOf(::WorkRunHistoryImpl) { bind<WorkRunHistory>() }`
- Modify: `datastore/src/commonMain/kotlin/com/programmersbox/datastore/DataStoreHandling.kt` — `val lastWorkRunPrune = DataStoreHandler(key = longPreferencesKey("lastWorkRunPrune"), defaultValue = 0L)`
- Test: `kmpuiviews/src/jvmTest/kotlin/com/programmersbox/kmpuiviews/repository/WorkRunHistoryTest.kt`

**Interfaces:**
- Consumes: `WorkRunDao` (Task 1).
- Produces (commonMain):

```kotlin
enum class WorkRunResult { Succeeded, Failed, Stopped }
data class WorkRun(val workerKey: String, val workId: String, val startedAtMillis: Long, val endedAtMillis: Long?, val result: WorkRunResult?, val message: String?)

interface WorkRunHistory {
    /** key -> runs ordered oldest..newest, at most 20 each. */
    fun recentRuns(): Flow<Map<String, List<WorkRun>>>
    suspend fun snapshot(): Map<String, List<WorkRun>>
    suspend fun runStarted(workId: String, workerKey: String, atMillis: Long)
    suspend fun runFinished(workId: String, result: WorkRunResult, message: String?, atMillis: Long)
    suspend fun reportFailure(workId: String, workerKey: String, message: String, atMillis: Long)
    suspend fun closeOpenRunsExcept(runningWorkIds: Set<String>, atMillis: Long)
    /** Runs the weekly cleanup when 7 days have passed since the last one. Returns true if it ran. */
    suspend fun pruneIfDue(nowMillis: Long): Boolean
}
class WorkRunHistoryImpl(
    dao: WorkRunDao,
    lastPrune: suspend () -> Long,
    setLastPrune: suspend (Long) -> Unit,
) : WorkRunHistory
```

Koin: `get<DataStoreHandling>().lastWorkRunPrune.let { WorkRunHistoryImpl(get(), it::get, it::set) }`.
`closeOpenRunsExcept` message: `"App closed during run"`. Prune: `deleteStartedBefore(now - 30d)`, `closeOpenStartedBefore(now - 1d, now, "App closed during run")`, then store `now`.

- [ ] **Step 1: Write failing tests** (real Room via `BundledSQLiteDriver`; prune time held in a local `var` passed as the two lambdas):
  - `recentRuns groups by key oldest first` — runs for A at 30,10,20 → `[10,20,30]`.
  - `runFinished maps enum to stored result` — round-trips `WorkRunResult.Stopped`.
  - `closeOpenRunsExcept closes runs not in the running set`.
  - `pruneIfDue runs once per 7 days` — lastPrune 0, now = 8d → true, rows older than now-30d gone; call again at now+1d → false.
- [ ] **Step 2: Run** `./gradlew :kmpuiviews:jvmTest --tests "*WorkRunHistoryTest*"` — Expected: FAIL.
- [ ] **Step 3: Implement** `WorkRunHistory.kt`, DAO provider, DataStore key, Koin binding.
- [ ] **Step 4: Run** same command — Expected: PASS.
- [ ] **Step 5: Commit** `git commit -m "feat(work): add WorkRunHistory repository with weekly prune"`

### Task 3: Common worker models, display registry, snapshot mapper

**Files:**
- Modify: `kmpuiviews/src/commonMain/kotlin/com/programmersbox/kmpuiviews/presentation/settings/workerinfo/WorkerInfoViewModel.kt` (move `WorkerInfoModel` out)
- Create: `kmpuiviews/src/commonMain/kotlin/com/programmersbox/kmpuiviews/presentation/settings/workerinfo/WorkerModels.kt`
- Create: `kmpuiviews/src/commonMain/kotlin/com/programmersbox/kmpuiviews/presentation/settings/workerinfo/WorkerDisplay.kt`
- Modify: `kmpuiviews/src/commonMain/kotlin/com/programmersbox/kmpuiviews/repository/WorkRepository.kt` (`BackgroundWorkHandler.runNow`)
- Modify test fakes implementing `BackgroundWorkHandler`: `kmpuiviews/src/jvmTest/.../testing/Fakes.kt`, `MoreSettingsViewModelTest.kt`, `NotificationSettingsViewModelTest.kt`, `commonTest/.../QuickActionsViewModelTest.kt` (add `override fun runNow(workerKey: String) = false`)
- Test: `kmpuiviews/src/commonTest/kotlin/com/programmersbox/kmpuiviews/presentation/settings/workerinfo/WorkerSnapshotMapperTest.kt`

**Interfaces:**
- Consumes: `WorkRun`, `WorkRunResult` (Task 2).
- Produces:

```kotlin
enum class WorkerState { Running, Scheduled, Waiting, Succeeded, Failed, Cancelled }
enum class WorkerIcon { Update, Extension, AppUpdate, Cleanup, CloudUp, CloudDown, Sync, Download, Install, Overview, Reminder, Backup, Restore, Generic }
data class WorkerProgress(val current: Int, val max: Int, val label: String?)

data class WorkerDisplay(val key: String, val title: String, val description: String, val icon: WorkerIcon, val allowRunNow: Boolean = false)
class WorkerDisplayRegistry(entries: List<WorkerDisplay>) { fun find(tags: Set<String>): WorkerDisplay? ; fun forKey(key: String): WorkerDisplay? }

/** Platform-neutral view of one work item. */
data class WorkSnapshot(
    val id: String, val state: String, val tags: Set<String>, val isPeriodic: Boolean,
    val repeatIntervalMillis: Long?, val nextScheduleTimeMillis: Long, val runAttemptCount: Int,
    val waitingReason: String?, val progress: Map<String, Any?>,
)

// WorkerInfoModel keeps its 7 existing params first, then adds (all defaulted):
//   workerKey: String = workerName, title: String = workerName, description: String = "",
//   icon: WorkerIcon = WorkerIcon.Generic, state: WorkerState = WorkerState.Scheduled,
//   repeatIntervalMillis: Long? = null, nextRunAtMillis: Long? = null, startedAtMillis: Long? = null,
//   workerProgress: WorkerProgress? = null, waitingReason: String? = null,
//   isRunNow: Boolean = false, canRunNow: Boolean = false, owner: String? = null,
//   runCount: Int? = null, lastResultMessage: String? = null, history: List<WorkRun> = emptyList()

fun WorkSnapshot.toWorkerInfoModel(registry: WorkerDisplayRegistry, history: Map<String, List<WorkRun>>, timeZone: TimeZone): WorkerInfoModel

// BackgroundWorkHandler gains:
fun runNow(workerKey: String): Boolean
```

Mapping rules: `workerKey` = registry match on tags, else the tag containing a `.` (class name), else first tag, else `"Worker"`. `title` = display title, else `workerKey.substringAfterLast('.')`. `state`: RUNNING→Running, ENQUEUED→Scheduled, BLOCKED→Waiting, SUCCEEDED→Succeeded, FAILED→Failed, CANCELLED→Cancelled; ENQUEUED with non-null `waitingReason` → Waiting. `workerProgress` set only when `progress["progress"]` and `progress["max"]` are both `Int`, label = `progress["source"] as? String`. `isRunNow` = `"runNow" in tags`; `canRunNow` = display `allowRunNow && !isRunNow`. `startedAtMillis` = open run (endedAt == null) for this `id` in `history[workerKey]`. `history` = `history[workerKey].orEmpty()`. `status` = raw state string, `workerName` = `workerKey`.

- [ ] **Step 1: Write failing tests** `WorkerSnapshotMapperTest`:
  - `known tag resolves display title and icon`
  - `unknown worker falls back to class simple name` — tags `{"a.b.FooWorker"}` → title `"FooWorker"`.
  - `enqueued with waiting reason maps to Waiting`
  - `progress parsed only when progress and max are ints` — `{"progress":3,"max":10,"source":"MangaDex"}` → `WorkerProgress(3,10,"MangaDex")`; `{"results":"[]"}` → null.
  - `runNow tag marks isRunNow and disables canRunNow`
  - `startedAt comes from open run with same work id`
- [ ] **Step 2: Run** `./gradlew :kmpuiviews:jvmTest --tests "*WorkerSnapshotMapperTest*"` — Expected: FAIL.
- [ ] **Step 3: Implement** models, registry, mapper, interface method; update fakes.
- [ ] **Step 4: Run** `./gradlew :kmpuiviews:jvmTest` — Expected: PASS (whole module, proves fakes and `QuickActionsViewModel` still compile).
- [ ] **Step 5: Commit** `git commit -m "feat(work): common worker models, display registry and snapshot mapper"`

### Task 4: Run transition detection

**Files:**
- Create: `kmpuiviews/src/commonMain/kotlin/com/programmersbox/kmpuiviews/presentation/settings/workerinfo/WorkRunTransitions.kt`
- Test: `kmpuiviews/src/commonTest/kotlin/com/programmersbox/kmpuiviews/presentation/settings/workerinfo/WorkRunTransitionsTest.kt`

**Interfaces:**
- Consumes: `WorkSnapshot` (Task 3), `WorkRunResult` (Task 2).
- Produces:

```kotlin
sealed interface RunEvent {
    data class Started(val workId: String, val workerKey: String) : RunEvent
    data class Finished(val workId: String, val workerKey: String, val result: WorkRunResult, val message: String?) : RunEvent
}
/** Stateful: remembers the previous state per work id. Not thread-safe; call from one collector. */
class WorkRunTransitions(private val keyOf: (WorkSnapshot) -> String) {
    fun onSnapshot(items: List<WorkSnapshot>): List<RunEvent>
}
```

Rules (prev = previous state for id, absent on first sight):
- now RUNNING and prev != RUNNING → `Started`.
- prev RUNNING → now SUCCEEDED: Finished(Succeeded, null); FAILED: Finished(Failed, null); CANCELLED: Finished(Stopped, "Cancelled"); ENQUEUED: if `waitingReason != null` Finished(Stopped, "Waiting for $waitingReason"), else if `runAttemptCount > 0` Finished(Stopped, "Will retry"), else Finished(Succeeded, null).
- prev RUNNING and id gone from the list → Finished(Stopped, null).
- prev present and not RUNNING (ENQUEUED/BLOCKED), now SUCCEEDED/FAILED → `Started` then the matching `Finished` (missed RUNNING). On first sight a terminal state emits nothing (old history).

- [ ] **Step 1: Write failing tests**: `first sight running emits started`, `periodic running to enqueued is success`, `periodic running to enqueued with waiting reason is stopped`, `retry attempt is stopped with will retry`, `running to cancelled is stopped`, `terminal state without prior RUNNING emits started and finished`, `first sight terminal emits nothing`, `running item disappearing finishes as stopped`.
- [ ] **Step 2: Run** `./gradlew :kmpuiviews:jvmTest --tests "*WorkRunTransitionsTest*"` — Expected: FAIL.
- [ ] **Step 3: Implement** `WorkRunTransitions`.
- [ ] **Step 4: Run** same — Expected: PASS.
- [ ] **Step 5: Commit** `git commit -m "feat(work): detect run start and end from work snapshots"`

### Task 5: Android data — all workers, watcher, registry entries, Run now

**Files:**
- Create: `kmpuiviews/src/androidMain/kotlin/com/programmersbox/kmpuiviews/workers/WorkRunWatcher.kt`
- Create: `kmpuiviews/src/androidMain/kotlin/com/programmersbox/kmpuiviews/workers/WorkInfoSnapshots.kt` (`fun WorkInfo.toSnapshot(): WorkSnapshot`)
- Create: `kmpuiviews/src/androidMain/kotlin/com/programmersbox/kmpuiviews/workers/KmpWorkerDisplays.kt` (`fun Module.kmpWorkerDisplays()`)
- Modify: `kmpuiviews/src/androidMain/kotlin/com/programmersbox/kmpuiviews/repository/BackgroundWorkHandlerImpl.kt:47-77` (`workerInfoFlow`, `runNow`)
- Modify: `kmpuiviews/src/androidMain/kotlin/com/programmersbox/kmpuiviews/di/AppModule.android.kt` (call `kmpWorkerDisplays()`, bind registry, watcher single)
- Modify: `kmpuiviews/src/androidMain/kotlin/com/programmersbox/kmpuiviews/KmpOtakuApp.kt` (start watcher after Koin)
- Modify: `mangaworld/src/main/java/com/programmersbox/mangaworld/GenericManga.kt` (display for `DownloadChapterWorker`), `animeworld` module that registers `EpisodeDownloadWorker` (display for it)

**Interfaces:**
- Consumes: Tasks 2–4.
- Produces: `class WorkRunWatcher(workManager: WorkManager, history: WorkRunHistory, registry: WorkerDisplayRegistry) { fun start(scope: CoroutineScope) }`; `WorkerDisplayRegistry` single built from `getAll<WorkerDisplay>()`.

Details:
- `toSnapshot()`: `state.name`, `periodicityInfo?.repeatIntervalMillis`, `progress.keyValueMap`, `waitingReason` from `stopReason`: `STOP_REASON_CONSTRAINT_CONNECTIVITY`→"network", `..._CHARGING`→"charging", `..._BATTERY_NOT_LOW`→"battery", `..._STORAGE_NOT_LOW`→"storage", `..._DEVICE_IDLE`→"idle", else null.
- `workerInfoFlow()` = `combine(workManager.getWorkInfosFlow(WorkQuery.fromStates(*WorkInfo.State.entries.toTypedArray())), history.recentRuns())` → `toSnapshot().toWorkerInfoModel(registry, runs, TimeZone.currentSystemDefault())`.
- Watcher: collect the same all-states flow on `Dispatchers.IO`; on the first emission call `history.closeOpenRunsExcept(runningIds, now)`; on every emission feed `WorkRunTransitions(keyOf = { registry-aware key from Task 3 })` and apply events (`runStarted` / `runFinished`). Start in `KmpOtakuApp.onCreate` with the app's existing process-wide scope.
- `runNow(workerKey)`: `Class.forName(workerKey).asSubclass(ListenableWorker::class.java)` → `OneTimeWorkRequest.Builder(cls).addTag("runNow").build()`, `enqueueUniqueWork("runNow_$workerKey", ExistingWorkPolicy.KEEP, request)`; return false if class lookup fails or the display entry disallows it.
- Display entries (titles/descriptions from mockup, keys via `::class.java.name`), `allowRunNow = true` for UpdateFlowWorker, SourceUpdateChecker, AppCheckWorker, AppCleanupWorker, DailyOverviewWorker, JsExtensionUpdateWorker, FullSyncWorker. Others (CloudToLocal/LocalToCloud, Backup, Restore, NotifySingle, DownloadAndInstall, Download, Install, DownloadChapter, EpisodeDownload) false.

- [ ] **Step 1: Build** `./gradlew :mangaworld:assembleNoFirebaseDebug :animeworld:assembleNoFirebaseDebug` after implementing — Expected: BUILD SUCCESSFUL.
- [ ] **Step 2: Run** `./gradlew :kmpuiviews:jvmTest` — Expected: PASS (no regressions).
- [ ] **Step 3: Device check (emulator, debug id `.noFirebase.debug`)**: install via `adb -s <serial> install -r`, open Settings → Worker Info (old UI still), confirm the list now includes appCleanup, jsExtension and full-sync work. Then start a manual update check from Notifications, wait for it to finish, and pull `work_runs.db` (`adb exec-out run-as <pkg> cat databases/work_runs.db > /tmp/...`) to confirm a row with ended_at and result.
- [ ] **Step 4: Commit** `git commit -m "feat(work): list all Android work, record runs, add run now"`

### Task 6: Explicit failure reports and weekly prune (Android)

**Files:**
- Modify: `kmpuiviews/src/androidMain/kotlin/com/programmersbox/kmpuiviews/workers/WorkerUtils.kt` — add `suspend fun CoroutineWorker.reportRunFailure(error: Throwable)`
- Modify catch blocks: `UpdateChecker.kt:100`, `SourceUpdateChecker.kt:95`, `AppCheckWorker.kt:45`, `DailyOverviewWorker.kt:111`; `AppCleanupWorker.kt` `.onFailure { reportRunFailure(it) }` before `workerReturn()`, then `get<WorkRunHistory>().pruneIfDue(now)`.

**Interfaces:**
- Consumes: `WorkRunHistory.reportFailure`, `pruneIfDue` (Task 2).
- `reportRunFailure` calls `reportFailure(id.toString(), this::class.java.name, error.message ?: error::class.simpleName ?: "Error", now)` inside `runCatching` (a history write must never fail the worker). It does not change the worker's returned `Result`.

- [ ] **Step 1: Build** `./gradlew :mangaworld:assembleNoFirebaseDebug` — Expected: BUILD SUCCESSFUL.
- [ ] **Step 2: Device check**: airplane mode on, start a manual update check from Notifications, then confirm in `work_runs.db` a `Failed` row with a message for `UpdateFlowWorker`.
- [ ] **Step 3: Commit** `git commit -m "feat(work): periodic workers report failures; weekly run-history prune"`

### Task 7: WorkerInfoViewModel

**Files:**
- Modify: `kmpuiviews/src/commonMain/kotlin/com/programmersbox/kmpuiviews/presentation/settings/workerinfo/WorkerInfoViewModel.kt`
- Modify: `kmpuiviews/src/commonMain/kotlin/com/programmersbox/kmpuiviews/di/ViewModelModule.kt:109` (new constructor params)
- Test: `kmpuiviews/src/jvmTest/kotlin/com/programmersbox/kmpuiviews/presentation/settings/workerinfo/WorkerInfoViewModelTest.kt`

**Interfaces:**
- Consumes: `BackgroundWorkHandler.workerInfoFlow/cancel/runNow`, `WorkRepository.pruneWork`, `WorkerInfoModel` (Task 3).
- Produces:

```kotlin
enum class WorkerFilter { All, Scheduled, Waiting, Done, Failed }
data class WorkerScreenState(
    val running: List<WorkerInfoModel> = emptyList(),
    val items: List<WorkerInfoModel> = emptyList(),       // filtered, never Running
    val lanes: List<WorkerInfoModel> = emptyList(),       // Running + Scheduled + Waiting, for the timeline
    val counts: Map<WorkerFilter, Int> = emptyMap(),
    val filter: WorkerFilter = WorkerFilter.All,
    val nextUp: WorkerInfoModel? = null,                  // soonest Scheduled, for the idle hero
)
class WorkerInfoViewModel(handler: BackgroundWorkHandler, workRepository: WorkRepository) : ViewModel() {
    val state: StateFlow<WorkerScreenState>
    fun setFilter(filter: WorkerFilter)
    fun cancel(id: String)
    fun runNow(model: WorkerInfoModel): Boolean   // false when a run-now of that key is already Running
    fun clearFinished()
}
```

Filter mapping: Scheduled = state Scheduled, Waiting = Waiting, Done = Succeeded or Cancelled, Failed = Failed. Items sorted: Scheduled/Waiting by `nextRunAtMillis` ascending, then finished by last history end descending.

- [ ] **Step 1: Write failing tests** (`MutableStateFlow` fake handler; Global Constraints test rules): `running workers go to hero not list`, `counts per filter exclude running`, `setFilter narrows items`, `idle with no scheduled work has no next`, `runNow refuses when same key run-now is running` (asserts handler not called), `clearFinished calls pruneWork`.
- [ ] **Step 2: Run** `./gradlew :kmpuiviews:jvmTest --tests "*WorkerInfoViewModelTest*"` — Expected: FAIL.
- [ ] **Step 3: Implement.**
- [ ] **Step 4: Run** same — Expected: PASS.
- [ ] **Step 5: Commit** `git commit -m "feat(work): worker screen view model with filters and run now"`

### Task 8: UI components

**Files:**
- Create in `kmpuiviews/src/commonMain/kotlin/com/programmersbox/kmpuiviews/presentation/settings/workerinfo/`: `RecentRunsStrip.kt`, `WorkerTimeline.kt`, `WorkerHero.kt`, `WorkerCard.kt`, `WorkerFilterRow.kt`, `WorkerIcons.kt` (`WorkerIcon.imageVector()`)
- Modify: `kmpuiviews/src/commonMain/composeResources/values/strings.xml` (all spec Copy keys)
- Test: `kmpuiviews/src/jvmTest/kotlin/com/programmersbox/kmpuiviews/presentation/settings/workerinfo/WorkerComponentsTest.kt` (cmp ui test, like other jvmTest UI tests)

**Interfaces:**
- Consumes: `WorkerInfoModel`, `WorkRun`, `WorkerFilter` (Tasks 3, 7).
- Produces:
  - `@Composable fun RecentRunsStrip(runs: List<WorkRun>, animate: Boolean, onRunClick: (WorkRun) -> Unit, modifier: Modifier = Modifier)`
  - `@Composable fun WorkerTimeline(lanes: List<WorkerInfoModel>, nowMillis: Long, onLaneClick: (WorkerInfoModel) -> Unit, modifier: Modifier = Modifier)` — `Canvas` in a card, window now-2h..now+22h, lane label column, tap via `pointerInput` hit-testing lane rows.
  - `@Composable fun WorkerHero(model: WorkerInfoModel, nowMillis: Long, expanded: Boolean, onToggleDetails: () -> Unit, onStop: () -> Unit, onRunClick: (WorkRun) -> Unit, modifier: Modifier = Modifier)` and `@Composable fun IdleHero(nextUp: WorkerInfoModel?, nowMillis: Long)`
  - `@Composable fun WorkerCard(model: WorkerInfoModel, nowMillis: Long, expanded: Boolean, flash: Boolean, onToggle: () -> Unit, onCancel: () -> Unit, onRunNow: () -> Unit, onCopy: () -> Unit, onRunClick: (WorkRun) -> Unit, modifier: Modifier = Modifier)`
  - `@Composable fun WorkerFilterRow(selected: WorkerFilter, counts: Map<WorkerFilter, Int>, onSelect: (WorkerFilter) -> Unit)`

Motion (from mockup): hero count `AnimatedContent` + `slideInVertically`; progress `LinearWavyProgressIndicator` (indeterminate variant when `workerProgress == null`); cards `animateContentSize()` + `animateColorAsState` container; chevron `animateFloatAsState` rotation 0→180; confirm rows swap via `AnimatedContent`; strip bars grow with `Animatable` scaleY, 30 ms stagger, only when `animate == true` (caller passes true for ~1 s after expanding). Bar heights: Succeeded 100%, Failed 62%, Stopped 40%; colors from theme success/error/warning roles (match existing usage: `Sunflower` for warning).

- [ ] **Step 1: Write failing UI tests**: `filter row shows counts` (Failed 2 → text "2" visible), `strip shows succeeded count` ("3/4 succeeded"), `strip bar click reports run`, `card cancel requires confirm` (click Cancel… → onCancel not called; click "Cancel work" → called once).
- [ ] **Step 2: Run** `./gradlew :kmpuiviews:jvmTest --tests "*WorkerComponentsTest*"` — Expected: FAIL.
- [ ] **Step 3: Implement** components and strings.
- [ ] **Step 4: Run** same — Expected: PASS.
- [ ] **Step 5: Commit** `git commit -m "feat(work): worker screen components (hero, timeline, cards, run strip)"`

### Task 9: Screen assembly (phone + two-pane)

**Files:**
- Modify: `kmpuiviews/src/commonMain/kotlin/com/programmersbox/kmpuiviews/presentation/settings/workerinfo/WorkerInfoScreen.kt` (full rewrite)
- Modify: `kmpuiviews/src/commonMain/kotlin/com/programmersbox/kmpuiviews/presentation/settings/search/SettingsScreenDisplayNames.kt:17` ("Background work")

**Interfaces:**
- Consumes: Tasks 7–8.

Layout: `OtakuScaffold` + `TopAppBar` title `worker_screen_title`, action `worker_clear_finished` → `viewModel.clearFinished()` + snackbar `worker_cleared`. Single `LazyColumn` (`LocalNavHostPadding` respected): "Running now" label, heroes (or `IdleHero`), "Today" label, timeline, "All work" row with Expand/Collapse all, filter row, cards (`key = id`, `Modifier.animateItem()`), empty text `worker_empty_filter`. `nowMillis` from a 1 s ticker `produceState` while the screen is visible. Lane click: running → expand hero details; else `setFilter(All)`, expand card, `animateScrollToItem(index)`, flash 1 s. Copy: clipboard of the detail key/values, snackbar `worker_details_copied`. Run now: snackbar `worker_run_now_started` / `worker_run_now_already`. Two-pane inside `BoxWithConstraints` at `maxWidth >= 840.dp` (declare `private val WORKER_TWO_PANE_WIDTH = 840.dp`; same value as `ExceptionsScreen`'s private constant): top = heroes + timeline full width; below `Row`: left list (chips + cards collapsed, selectable), right detail pane = expanded `WorkerCard` content plus desktop fields (owner, run count, last result) when non-null.

- [ ] **Step 1: Build** `./gradlew :mangaworld:assembleNoFirebaseDebug :mangaworld:desktop:compileKotlinJvm` — Expected: BUILD SUCCESSFUL.
- [ ] **Step 2: Run** `./gradlew :kmpuiviews:jvmTest` — Expected: PASS.
- [ ] **Step 3: Device check (emulator)**: open the screen; confirm chips are full height (the mockup squish bug), hero progress advances during a manual check, tap a timeline lane scrolls to and flashes its card, Run now on "Check extensions" shows a second hero with "Run now" and the periodic card's next run is unchanged, recent-runs bar tap shows the snackbar. Record with `screenrecord` at 5x animator scale for the motion pass.
- [ ] **Step 4: Commit** `git commit -m "feat(work): new background work screen"`

### Task 10: Desktop data

**Files:**
- Create: `kmpuiviews/src/jvmMain/kotlin/com/programmersbox/kmpuiviews/repository/DesktopWorkerModels.kt`
- Modify: `kmpuiviews/src/jvmMain/kotlin/com/programmersbox/kmpuiviews/repository/BackgroundWorkHandlerImpl.kt` (`workerInfoFlow`, `cancel`, `runNow`, recording in `SyncCheckWorker.doWork`, `BackupWorker`, `RestoreWorker`; display entries; `pruneIfDue` in `setupPeriodicCheckers`)
- Test: `kmpuiviews/src/jvmTest/kotlin/com/programmersbox/kmpuiviews/repository/DesktopWorkerModelsTest.kt`

**Interfaces:**
- Consumes: Tasks 2, 3; `DesktopManualCheckTracker.state`; `WorkRepository.checkManually()`.
- Produces:

```kotlin
suspend fun WorkRunHistory.recordDesktopRun(taskId: TaskId, now: () -> Long, block: suspend () -> TaskResult): TaskResult
fun desktopWorkerModels(
    tasks: List<TaskInfo>, manual: List<WorkInfoKmp>, history: Map<String, List<WorkRun>>,
    registry: WorkerDisplayRegistry, syncIntervalHours: Long?, osScheduler: String, nowMillis: Long, timeZone: TimeZone,
): List<WorkerInfoModel>
```

Rules: workId per run = `"${taskId.value}-$startedAt"`. `recordDesktopRun` maps `TaskResult.Success`→Succeeded, `Failure(msg)`→Failed(msg), `Retry(msg)`→Stopped(msg), exception→Failed(message) then rethrows. In `SyncCheckWorker.doWork` use `context.taskId` as the key. Model state: `TaskState.RUNNING`→Running; `SCHEDULED`→Scheduled, or Waiting when `lastResult is LastTaskResult.ConstraintsNotMet`; `INACTIVE`→Failed if `lastResult is Failure` else Succeeded. History-only keys (backup/restore never OS-scheduled) appear as Succeeded/Failed from their newest run. A running manual check (`manual` RUNNING) adds a Running model with `workerProgress` from `progress/max/source`, `isRunNow = true`. `owner` = `"$osScheduler (OS scheduler)"` for scheduler tasks, `"In-app runner"` otherwise, `osScheduler` from `os.name` (Mac→launchd, Linux→systemd, Windows→Task Scheduler). `repeatIntervalMillis` for `sync` = `syncIntervalHours` hours. `workerInfoFlow()` = 3 s ticker → `DesktopTaskScheduler.getAllTasks()` + `history.snapshot()` (re-queried every tick: the scheduler process writes the DB) combined with `tracker.state`. `runNow("sync")` → `workRepository.checkManually()`; others false. `cancel(id)` → `DesktopTaskScheduler.cancel(TaskId(id))` for scheduler tasks.

- [ ] **Step 1: Write failing tests** `DesktopWorkerModelsTest`: `scheduled with constraints-not-met is waiting`, `inactive failure maps to failed with message`, `history-only backup appears with newest result`, `running manual check is a run-now hero with progress`, `recordDesktopRun stores failure message`, `owner names the OS scheduler`.
- [ ] **Step 2: Run** `./gradlew :kmpuiviews:jvmTest --tests "*DesktopWorkerModelsTest*"` — Expected: FAIL.
- [ ] **Step 3: Implement.**
- [ ] **Step 4: Run** `./gradlew :kmpuiviews:jvmTest` — Expected: PASS.
- [ ] **Step 5: Desktop check**: `./gradlew :mangaworld:desktop:run`, open the screen at a wide window: two-pane layout, `sync` row shows launchd owner and run count; start a manual check and watch the hero progress; resize narrow → single column.
- [ ] **Step 6: Commit** `git commit -m "feat(work): desktop background work data from scheduler and run history"`
