# App Update Screen Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Replace the broken update dialog with an Android Update screen that shows what changed, walks through download, permission and install, and shows a one-time What's new after the update; delete the orphaned MoreInfo screen.

**Architecture:** Core (`:kmpuiviews`) gets an `AppUpdateRepository` (check, skip, snooze, size, prompt rule) and an `AppUpdateStatusStore` the Android workers write to. The screens and their ViewModels live in `:kmpuiviews:feature:releasenotes` (it already owns changelog logic like `forApp`; features can't depend on each other, so `:feature:settings` could not use it). Settings and About only navigate to `Screen.AppUpdate`.

**Tech Stack:** Kotlin Multiplatform, Compose Multiplatform (Material 3 Expressive), Navigation3, Koin, WorkManager, DataStore preferences, Ktor, Turbine, kotlin.test.

**Spec:** `docs/superpowers/specs/2026-12-18-app-update-screen-design.md`
**Mockup:** `docs/mockups/app-update-flow.html`, proposal A.

## Global Constraints

- The Update screen and What's new are Android-only. `selfUpdateSupported()` is `true` on Android and `false` on JVM and iOS. Desktop shows no Settings card.
- Remind me later snoozes for exactly 3 days (`3 * 24 * 60 * 60 * 1000L` ms).
- Skip hides the card, badge and notification for exactly that version. A newer version shows them again.
- What's new is shown once, on the first launch where the stored `versionCode` is lower than the current one. A fresh install (nothing stored) stores the code and shows nothing.
- Notes: versions newer than the installed one, up to and including the offered one. Never `Unreleased`. Entries are `forApp(app)` and exclude `ChangelogPlatform.Desktop`. Groups follow `ChangeKind` declaration order.
- Download and install always run in WorkManager, never in a ViewModel-collected flow.
- Every lazy item and sticky header gets `Modifier.animateItem()`.
- Strings go in `kmpuiviews/src/commonMain/composeResources/values/strings.xml` (core `Res`).
- R classes are non-transitive; configuration cache is on.
- Device checks run on the S6003L tablet, adb serial `MBX6P240401889`. Install with `adb -s MBX6P240401889 install -r <apk>`, not the Gradle install task. Ask the user before each hands-on device session.

## Review Focus

1. **Update relaunch re-runs the work.** WorkManager can restart `DownloadAndInstallWorker` after the app is replaced, because the process died mid-work. Expected: the worker sees that the installed version is already at or above the target and finishes without downloading. Covered in Task 2 by `staleUpdateWorkIsSkipped`.
2. **Behind by several versions with gaps in the changelog.** Some versions may be missing from CHANGELOG.md, and `Unreleased` may be first. Expected: every listed version is in range and `Unreleased` never appears. Covered in Task 4 by `updateNotesSkipsUnreleasedAndOutOfRange`.
3. **Prerelease or `-noFirebase`-suffixed installed versions** such as `34.0.0-noFirebase`. Expected: version compares ignore the suffix, and no update shows when the versions are equal. Covered in Task 1 by `shouldPromptIgnoresVariantSuffix`.
4. **Cancel during download.** WorkManager reports `Error(UNKNOWN)`. Expected: the screen returns to Idle, with no error shown. Covered in Task 4 by `userCancelShowsIdleNotError`.
5. **Process death after cancelling the system prompt.** Expected: the store is empty but the APK is in `cacheDir`, so the screen offers "Install · already downloaded". Covered in Task 4 by `fileOnDiskWithNoStatusIsCancelled`.

---

## File map

Core `kmpuiviews/src/commonMain/kotlin/com/programmersbox/kmpuiviews/`:
- `domain/AppUpdateRepository.kt` (new): check, prompt rule, skip, snooze, size.
- `domain/AppUpdateStatusStore.kt` (new): last status per URL.
- `domain/WhatsNewGate.kt` (new): `shouldShowWhatsNew`.
- `repository/DownloadStateInterface.kt`: four app-update methods with defaults.
- `presentation/Screen.kt`, `presentation/navactions/NavigationActions.kt`, `Navigation3Actions.kt`: new keys and actions.
- `Platform.kt` (+ android/jvm/ios actuals): `selfUpdateSupported()`.

Core androidMain: `repository/DownloadStateRepository.kt`, `workers/DownloadAndInstallWorker.kt`, `workers/AppCheckWorker.kt`, `utils/DeepLinks.kt`, `GenericInfo.android.kt`.

Datastore: `datastore/src/commonMain/kotlin/com/programmersbox/datastore/DataStoreHandling.kt`: three keys.

Feature `kmpuiviews/feature/releasenotes/src/`:
- `commonMain/.../releasenotes/update/AppUpdateLogic.kt`: `updateNotes`, `phaseFor`, UI models.
- `commonMain/.../releasenotes/update/AppUpdateViewModel.kt`
- `commonMain/.../releasenotes/update/AppUpdateScreen.kt` and `AppUpdateParts.kt` (hero, checklist, dock)
- `commonMain/.../releasenotes/update/UpdatePermissions.kt` (expect) + `androidMain`/`jvmMain` actuals (iOS too if the module has an iOS target)
- `commonMain/.../releasenotes/update/WhatsNewAfterUpdateScreen.kt` + `WhatsNewAfterUpdateViewModel.kt`
- Tests in `jvmTest/.../releasenotes/update/`.

Shell: `di/AppModule.kt`, `di/ViewModelModule.kt`, `presentation/navigation/Nav3Graph.kt`, `presentation/HomeNav.kt` (`updateCheck`), `jvmMain/.../tabs/TabKeys.kt`.
UIViews: `BaseMainActivity.kt` (What's new gate), `presentation/navigation/Nav3Graph.kt` (MoreInfo entry removal).
Settings feature: `SettingScreen.kt` (card), `about/AboutScreen.kt` (rows, dialog removal), `moreinfo/` (deleted).

---

### Task 1: Core update repository, status store and prefs

**Files:**
- Modify: `datastore/src/commonMain/kotlin/com/programmersbox/datastore/DataStoreHandling.kt`
- Create: `kmpuiviews/src/commonMain/kotlin/com/programmersbox/kmpuiviews/domain/AppUpdateRepository.kt`
- Create: `kmpuiviews/src/commonMain/kotlin/com/programmersbox/kmpuiviews/domain/AppUpdateStatusStore.kt`
- Create: `kmpuiviews/src/commonMain/kotlin/com/programmersbox/kmpuiviews/domain/WhatsNewGate.kt`
- Modify: `kmpuiviews/shell/src/commonMain/kotlin/com/programmersbox/kmpuiviews/di/AppModule.kt` (register `single { AppUpdateRepository(get(), get()) }`, `singleOf(::AppUpdateStatusStore)`)
- Modify: `kmpuiviews/shell/src/commonMain/kotlin/com/programmersbox/kmpuiviews/presentation/HomeNav.kt` (`updateCheck()`)
- Test: `kmpuiviews/src/jvmTest/kotlin/com/programmersbox/kmpuiviews/domain/AppUpdateRepositoryTest.kt`

**Interfaces:**
- Produces:
  - `DataStoreHandling.skippedUpdateVersion: DataStoreHandler<String>` (key `"skippedUpdateVersion"`, default `""`), `updateSnoozedUntil: DataStoreHandler<Long>` (key `"updateSnoozedUntil"`, default `0L`), `lastSeenVersionCode: DataStoreHandler<Long>` (key `"lastSeenVersionCode"`, default `-1L`, where -1 means unset).
  - `fun shouldPrompt(installed: String, offered: String?, skipped: String, snoozedUntil: Long, nowMillis: Long): Boolean`
  - `fun shouldShowWhatsNew(lastSeenVersionCode: Long, currentVersionCode: Long): Boolean`
  - `class AppUpdateRepository(appUpdateCheck: AppUpdateCheck, dataStoreHandling: DataStoreHandling, installedVersion: () -> String = ::appVersion, clock: Clock = Clock.System, fetch: suspend () -> AppUpdate.AppUpdates? = { AppUpdate.getUpdate() }, client: HttpClient = HttpClient())` with:
    - `val offered: StateFlow<AppUpdate.AppUpdates?>`: whatever was fetched, but `null` when it is not newer than installed.
    - `val lastCheckedMillis: StateFlow<Long?>`
    - `val isChecking: StateFlow<Boolean>`
    - `val skippedVersion: Flow<String>`
    - `val promptedUpdate: Flow<AppUpdate.AppUpdates?>`: `offered` filtered by `shouldPrompt`.
    - `suspend fun check(): AppUpdate.AppUpdates?` (updates `AppUpdateCheck.updateAppCheck`, `lastCheckedMillis` and `isChecking`; concurrent calls share one fetch)
    - `suspend fun skip(version: String)`, `suspend fun undoSkip()`, `suspend fun snooze()`
    - `suspend fun apkSize(url: String): Long?` (Ktor `head`, `contentLength()`, null on any failure)
  - `class AppUpdateStatusStore` with `val statuses: StateFlow<Map<String, DownloadAndInstallStatus>>`, `fun update(url: String, status: DownloadAndInstallStatus)`, `fun clear(url: String)`, `fun statusFor(url: String): Flow<DownloadAndInstallStatus?>`.

- [ ] **Step 1: Write failing tests** in `AppUpdateRepositoryTest.kt`:

```kotlin
@Test fun shouldPromptWhenNewer() = assertTrue(shouldPrompt("33.1.0", "34.0.0", "", 0, 1_000))
@Test fun shouldPromptFalseWhenSkipped() = assertFalse(shouldPrompt("33.1.0", "34.0.0", "34.0.0", 0, 1_000))
@Test fun newerThanSkippedPromptsAgain() = assertTrue(shouldPrompt("33.1.0", "34.1.0", "34.0.0", 0, 1_000))
@Test fun snoozeHidesUntilExpiry() {
    assertFalse(shouldPrompt("33.1.0", "34.0.0", "", snoozedUntil = 2_000, nowMillis = 1_000))
    assertTrue(shouldPrompt("33.1.0", "34.0.0", "", snoozedUntil = 2_000, nowMillis = 2_001))
}
@Test fun shouldPromptIgnoresVariantSuffix() = assertFalse(shouldPrompt("34.0.0-noFirebase", "34.0.0", "", 0, 1_000))
@Test fun noOfferNoPrompt() = assertFalse(shouldPrompt("33.1.0", null, "", 0, 1_000))
@Test fun whatsNewOnUpgradeOnly() {
    assertTrue(shouldShowWhatsNew(lastSeenVersionCode = 330, currentVersionCode = 340))
    assertFalse(shouldShowWhatsNew(-1, 340))   // fresh install
    assertFalse(shouldShowWhatsNew(340, 340))
}
@Test fun snoozeStoresThreeDays() = runTest {
    // repository with FixedClock(Instant.fromEpochMilliseconds(10_000)) and createTestDataStoreHandling()
    repo.snooze()
    assertEquals(10_000 + 3 * 24 * 60 * 60 * 1000L, dataStore.updateSnoozedUntil.get())
}
@Test fun checkPublishesOfferAndTime() = runTest {
    // fetch returns AppUpdates(updateRealVersion = "34.0.0", ...), installedVersion = { "33.1.0" }
    assertEquals("34.0.0", repo.check()?.updateRealVersion)
    assertEquals("34.0.0", repo.offered.value?.updateRealVersion)
    assertEquals(10_000L, repo.lastCheckedMillis.value)
}
@Test fun offeredIsNullWhenUpToDate() = runTest { /* fetch "33.1.0", installed "33.1.0" -> offered.value == null */ }
@Test fun promptedUpdateRespectsSkip() = runTest { /* check(), skip("34.0.0"), promptedUpdate.first() == null; undoSkip() -> not null */ }
@Test fun storeKeepsLastStatusPerUrl() { /* update("a", Downloading(.5f)); update("a", Cancelled); statuses.value["a"] == Cancelled; clear("a") -> null */ }
```

Use `FixedClock` and `createTestDataStoreHandling()` from `:kmpuiviews:testing`. Build `AppUpdates` with all-null fields except `updateRealVersion`, `updateUrl` and `mangaFile`.

- [ ] **Step 2: Run and see them fail**

Run: `./gradlew :kmpuiviews:jvmTest --tests "*AppUpdateRepositoryTest*"`
Expected: compilation failure (symbols missing).

- [ ] **Step 3: Implement the three DataStore keys, `shouldPrompt`, `shouldShowWhatsNew`, `AppUpdateStatusStore` and `AppUpdateRepository`.**

`shouldPrompt` is `offered != null && AppUpdate.checkForUpdate(installed, offered) && offered != skipped && nowMillis > snoozedUntil`. `AppUpdate.checkForUpdate` already strips `-noFirebase` from the patch only. If the suffix test fails because the installed version carries the suffix on the first parameter, strip any `-suffix` from both versions with `substringBefore('-')` inside `shouldPrompt`.

- [ ] **Step 4: Change `updateCheck()` in `HomeNav.kt`** to `koinInject<AppUpdateRepository>().promptedUpdate.collectAsStateWithLifecycle(null).value != null`. Drop its `AppUpdateCheck` parameter.

- [ ] **Step 5: Run the tests**

Run: `./gradlew :kmpuiviews:jvmTest --tests "*AppUpdateRepositoryTest*" :kmpuiviews:shell:compileKotlinJvm`
Expected: PASS, BUILD SUCCESSFUL.

- [ ] **Step 6: Commit**

```bash
git add datastore kmpuiviews/src kmpuiviews/shell
git commit -m "feat(update): app update repository, status store and prefs"
```

---

### Task 2: Android download and install path for app updates

**Files:**
- Modify: `kmpuiviews/src/commonMain/kotlin/com/programmersbox/kmpuiviews/repository/DownloadStateInterface.kt`
- Modify: `kmpuiviews/src/androidMain/kotlin/com/programmersbox/kmpuiviews/repository/DownloadStateRepository.kt`
- Modify: `kmpuiviews/src/androidMain/kotlin/com/programmersbox/kmpuiviews/workers/DownloadAndInstallWorker.kt` (`DownloadAndInstallWorker` and `InstallWorker`)
- Modify: `kmpuiviews/testing/src/jvmMain/kotlin/com/programmersbox/kmpuiviews/testing/Fakes.kt` (`FakeDownloadStateInterface` records calls)
- Test: `kmpuiviews/src/jvmTest/kotlin/com/programmersbox/kmpuiviews/domain/AppUpdateRepositoryTest.kt` (add the stale test)

**Interfaces:**
- Consumes: `AppUpdateStatusStore` (Task 1).
- Produces on `DownloadStateInterface` (default bodies are no-ops or `false`, so JVM and other implementations compile unchanged):
  - `fun downloadAndInstallAppUpdate(url: String, targetVersion: String) {}`
  - `fun installAppUpdate(url: String, targetVersion: String) {}`
  - `fun cancelAppUpdate(url: String) {}`
  - `fun hasDownloadedFile(url: String): Boolean = false`
- Produces in core commonMain `domain/AppUpdateRepository.kt`: `fun isStaleUpdateWork(installed: String, targetVersion: String?): Boolean`. It is true when `targetVersion != null` and the target is not newer than installed.
- `FakeDownloadStateInterface` gains `val calls = mutableListOf<String>()` with entries such as `"download:<url>"`, `"install:<url>"`, `"cancel:<url>"`, plus `var downloadedFiles = mutableSetOf<String>()` backing `hasDownloadedFile`.

- [ ] **Step 1: Write the failing test**

```kotlin
@Test fun staleUpdateWorkIsSkipped() {
    assertTrue(isStaleUpdateWork(installed = "34.0.0", targetVersion = "34.0.0"))
    assertTrue(isStaleUpdateWork(installed = "34.0.1", targetVersion = "34.0.0"))
    assertFalse(isStaleUpdateWork(installed = "33.1.0", targetVersion = "34.0.0"))
    assertFalse(isStaleUpdateWork(installed = "33.1.0", targetVersion = null)) // extension work
}
```

- [ ] **Step 2: Run it and see it fail.** Run: `./gradlew :kmpuiviews:jvmTest --tests "*AppUpdateRepositoryTest*"`. Expected: compile failure.

- [ ] **Step 3: Implement `isStaleUpdateWork` and the interface methods.** On Android:
  - `downloadAndInstallAppUpdate` enqueues the existing `DownloadAndInstallWorker` request with input `url` and `"targetVersion"`, and adds the tag `"appUpdate:$url"` beside `"downloadAndInstall"`. Same unique name and constraints as today.
  - `installAppUpdate` enqueues a one-time `InstallWorker` with input `url`, `targetVersion`, `"confirmation" to "IMMEDIATE"`, and the same two tags.
  - `cancelAppUpdate` calls `workManager.cancelAllWorkByTag("appUpdate:$url")`.
  - `hasDownloadedFile` returns whether `File(context.cacheDir, "${url.toUri().lastPathSegment}.apk")` exists.

- [ ] **Step 4: Make both workers status-aware.** Constructor-inject `AppUpdateStatusStore` (Koin `workerOf` resolves it). At the start of `doWork`, if `isStaleUpdateWork(applicationContext.appVersion, inputData.getString("targetVersion"))`, return `Result.success()`. When `targetVersion` is present, call `statusStore.update(url, it)` in each `onEach`. `InstallWorker` reads `"confirmation"` (default `DEFERRED`) into `ConfirmationType.valueOf`. Keep everything else unchanged.

- [ ] **Step 5: Verify**

Run: `./gradlew :kmpuiviews:jvmTest --tests "*AppUpdateRepositoryTest*" :mangaworld:assembleNoFirebaseDebug`
Expected: PASS, BUILD SUCCESSFUL.

- [ ] **Step 6: Commit** with the message `feat(update): WorkManager app-update download/install with status store`.

---

### Task 3: Navigation keys, deep link and update notification

**Files:**
- Modify: `kmpuiviews/src/commonMain/kotlin/com/programmersbox/kmpuiviews/presentation/Screen.kt`
- Modify: `.../presentation/navactions/NavigationActions.kt`, `Navigation3Actions.kt`
- Modify: `kmpuiviews/feature/quickactions/src/commonTest/.../QuickActionsViewModelTest.kt` (fake: add the new actions; remove `moreInfo()` in Task 7, not here)
- Modify: `kmpuiviews/src/commonMain/kotlin/com/programmersbox/kmpuiviews/Platform.kt` + `androidMain/Platform.android.kt`, `jvmMain/Platform.jvm.kt`, `iosMain/Platform.ios.kt`
- Modify: `kmpuiviews/src/androidMain/kotlin/com/programmersbox/kmpuiviews/utils/DeepLinks.kt`, `GenericInfo.android.kt`
- Modify: `kmpuiviews/src/androidMain/kotlin/com/programmersbox/kmpuiviews/workers/AppCheckWorker.kt`
- Strings: core `strings.xml`

**Interfaces:**
- Consumes: `AppUpdateRepository.check()` and `promptedUpdate` (Task 1); `DownloadStateInterface.downloadAndInstallAppUpdate` (Task 2).
- Produces:
  - `@Serializable data class Screen.AppUpdate(val startDownload: Boolean = false) : Screen("app_update")`
  - `@Serializable data object Screen.WhatsNewAfterUpdate : Screen("whats_new_after_update")`
  - `NavigationActions.appUpdate(startDownload: Boolean = false)` and `NavigationActions.whatsNewAfterUpdate()`, which `push` the keys in `Navigation3Actions`.
  - `expect fun selfUpdateSupported(): Boolean`: android `true`, jvm and ios `false`.
  - `DeepLinks.appUpdate` route, added to `deepLinkMatching`.
  - `PlatformGenericInfo.deepLinkAppUpdateUri(startDownload: Boolean): Uri`, with a default body next to `deepLinkUpdateCheckErrorsUri`.

- [ ] **Step 1: Add the keys, actions, `selfUpdateSupported` and deep link.** Add the new actions to every `NavigationActions` implementation and fake the compiler reports.

- [ ] **Step 2: Rework `AppCheckWorker.doWork`.** Inject `AppUpdateRepository` and `PlatformGenericInfo`. Call `repository.check()`, then `repository.promptedUpdate.first()`, and notify only when that is non-null.
  - Notification title `Res.string.update_notification_title` ("%1$s %2$s is available", app name and version). Text `update_notification_text` ("Tap to see what's new").
  - `contentIntent`: `info.deepLink(context, info.deepLinkAppUpdateUri(false), cancelNotificationId = 12)`.
  - Action `update_notification_download` ("Download"): `info.deepLink(context, info.deepLinkAppUpdateUri(true), 12)`.
  - Use the existing `NotificationDslBuilder` (it exposes `pendingIntent { }` and actions; see `UpdateNotification.kt:257`).

- [ ] **Step 3: Verify**

Run: `./gradlew :kmpuiviews:shell:compileKotlinJvm :mangaworld:assembleNoFirebaseDebug :kmpuiviews:feature:quickactions:jvmTest`
Expected: BUILD SUCCESSFUL, tests pass.

- [ ] **Step 4: Commit** with the message `feat(update): AppUpdate nav key, deep link and actionable update notification`.

---

### Task 4: Update screen logic and ViewModel

**Files:**
- Create: `kmpuiviews/feature/releasenotes/src/commonMain/kotlin/com/programmersbox/kmpuiviews/presentation/releasenotes/update/AppUpdateLogic.kt`
- Create: `.../releasenotes/update/AppUpdateViewModel.kt`
- Modify: `kmpuiviews/shell/src/commonMain/kotlin/com/programmersbox/kmpuiviews/di/ViewModelModule.kt`
- Test: `kmpuiviews/feature/releasenotes/src/jvmTest/kotlin/com/programmersbox/kmpuiviews/presentation/releasenotes/update/AppUpdateLogicTest.kt`, `AppUpdateViewModelTest.kt`

**Interfaces:**
- Consumes: Task 1 repository and store; Task 2 interface methods; `forApp` and `ReleaseNotesRepository`; `ReleaseNotesBuildInfo`; `KmpGenericInfo.apkString`.
- Produces:

```kotlin
data class UpdateNotesVersion(val name: String, val date: LocalDate?, val groups: List<Pair<ChangeKind, List<ChangelogEntry>>>)

sealed interface UpdatePhase {
    data object UpToDate : UpdatePhase
    data object Idle : UpdatePhase
    data class Downloading(val fraction: Float) : UpdatePhase
    data class DownloadFailed(val message: String) : UpdatePhase
    data object PermissionRequired : UpdatePhase
    data object WaitingForConfirmation : UpdatePhase
    data object Installing : UpdatePhase
    data object Cancelled : UpdatePhase          // APK kept, "Install · already downloaded"
    data class InstallFailed(val reason: InstallErrorReason, val message: String) : UpdatePhase
}

data class AppUpdateUiState(
    val installedVersion: String,
    val offeredVersion: String?,
    val releaseDate: LocalDate?,
    val sizeBytes: Long?,
    val isChecking: Boolean,
    val lastCheckedMillis: Long?,
    val skipped: Boolean,
    val notes: List<UpdateNotesVersion>,
    val notesAvailable: Boolean,
    val phase: UpdatePhase,
)

fun updateNotes(versions: List<ChangelogVersion>?, installed: String, offered: String, app: ChangelogApp?): List<UpdateNotesVersion>
fun phaseFor(status: DownloadAndInstallStatus?, hasFile: Boolean, upToDate: Boolean, userCancelled: Boolean): UpdatePhase

class AppUpdateViewModel(
    startDownload: Boolean,
    repository: AppUpdateRepository,
    releaseNotesRepository: ReleaseNotesRepository,
    statusStore: AppUpdateStatusStore,
    downloads: DownloadStateInterface,
    genericInfo: KmpGenericInfo,
    buildInfo: ReleaseNotesBuildInfo,
) : ViewModel() {
    val state: StateFlow<AppUpdateUiState>
    fun download(); fun cancelDownload(); fun install(); fun check()
    fun skip(); fun undoSkip(); fun remindLater()
}
```

`phaseFor` rules, first match wins:
- `upToDate` → UpToDate.
- `userCancelled` and status is `Error` or `Downloading` → Idle.
- null status → Cancelled if `hasFile`, otherwise Idle.
- `Downloading(p)` → Downloading(p).
- `Downloaded` or `Installing` → Installing.
- `PendingUserAction` → WaitingForConfirmation.
- `PermissionRequired` → PermissionRequired.
- `Installed` → Installing (the app is about to restart).
- `Cancelled` → Cancelled.
- `Error` with reason in {BLOCKED, CONFLICT, INCOMPATIBLE, INVALID, STORAGE} → InstallFailed.
- Any other `Error` → InstallFailed if `hasFile`, otherwise DownloadFailed.

ViewModel behaviour:
- URL = `offer.downloadUrl(genericInfo.apkString)`. Size comes from `repository.apkSize(url)` once per URL.
- `download()` calls `downloads.downloadAndInstallAppUpdate(url, offered)` and clears `userCancelled`. `cancelDownload()` sets `userCancelled = true` and calls `cancelAppUpdate(url)`. `install()` calls `installAppUpdate(url, offered)`.
- `startDownload = true` calls `download()` once, as soon as the first offer is known.
- On init it calls `releaseNotesRepository.loadSaved()` and calls `repository.check()` if `offered` is null.
- `notesAvailable = notes.isNotEmpty()`.

- [ ] **Step 1: Write failing logic tests** (`AppUpdateLogicTest`):

```kotlin
@Test fun updateNotesSkipsUnreleasedAndOutOfRange() {
    // versions: Unreleased, 34.0.0, 33.1.0, 33.0.0, 32.1.0 ; installed 32.1.0, offered 34.0.0
    assertEquals(listOf("34.0.0", "33.1.0", "33.0.0"), updateNotes(v, "32.1.0", "34.0.0", ChangelogApp.MangaWorld).map { it.name })
}
@Test fun updateNotesFiltersAppAndDesktop() { /* AnimeWorld entry and Desktop-only entry dropped; Shared + MangaWorld kept */ }
@Test fun updateNotesGroupsInKindOrder() { /* entries Fixed, New -> groups [New, Fixed] */ }
@Test fun updateNotesHandlesSuffixedInstalled() { /* installed "33.1.0-noFirebase" behaves as 33.1.0 */ }
@Test fun userCancelShowsIdleNotError() = assertEquals(UpdatePhase.Idle, phaseFor(DownloadAndInstallStatus.Error(InstallErrorReason.UNKNOWN, "x"), false, false, userCancelled = true))
@Test fun fileOnDiskWithNoStatusIsCancelled() = assertEquals(UpdatePhase.Cancelled, phaseFor(null, hasFile = true, upToDate = false, userCancelled = false))
@Test fun pendingIsWaiting() = assertEquals(UpdatePhase.WaitingForConfirmation, phaseFor(DownloadAndInstallStatus.PendingUserAction, false, false, false))
@Test fun genericErrorWithoutFileIsDownloadFailed() { /* Error(GENERIC,"boom"), hasFile=false -> DownloadFailed("boom") */ }
@Test fun conflictIsInstallFailed() { /* Error(CONFLICT,"sig") -> InstallFailed(CONFLICT,"sig") */ }
```

- [ ] **Step 2: Run and see them fail.** Run: `./gradlew :kmpuiviews:feature:releasenotes:jvmTest --tests "*AppUpdateLogicTest*"`. Expected: compile failure.

- [ ] **Step 3: Implement `AppUpdateLogic.kt`.** Use `AppUpdate.checkForUpdate` for the range checks (installed < name ≤ offered), comparing on `substringBefore('-')`.

- [ ] **Step 4: Run the logic tests.** Expected: PASS.

- [ ] **Step 5: Write failing ViewModel tests** (`AppUpdateViewModelTest`), using `FakeDownloadStateInterface`, a real `AppUpdateStatusStore`, and an `AppUpdateRepository` built with a fake `fetch`, `createTestDataStoreHandling()` and `FixedClock`. Follow the teardown rules in the `VmTest` helpers already used in this module (`setMain` on a single thread, `clearAndJoin()` before `resetMain`).

```kotlin
@Test fun downloadEnqueuesAppUpdateWork()   // vm.download(); fake.calls == ["download:<url>"]
@Test fun storeStatusDrivesPhase()          // store.update(url, Downloading(.4f)) -> phase Downloading(.4f); PendingUserAction -> WaitingForConfirmation
@Test fun cancelReturnsToIdle()             // download, store Error(UNKNOWN), cancelDownload() -> phase Idle, calls contains "cancel:<url>"
@Test fun startDownloadFlagDownloadsOnce()  // startDownload = true -> exactly one "download:" call
@Test fun upToDateWhenNoOffer()             // fetch returns installed version -> phase UpToDate, offeredVersion null
@Test fun skipMarksSkippedAndUndo()         // skip() -> state.skipped true; undoSkip() -> false
```

- [ ] **Step 6: Implement `AppUpdateViewModel`.** Register it in `ViewModelModule.kt` as `viewModel { (startDownload: Boolean) -> AppUpdateViewModel(startDownload, get(), get(), get(), get(), get(), get()) }`.

- [ ] **Step 7: Run all module tests.** Run: `./gradlew :kmpuiviews:feature:releasenotes:jvmTest`. Expected: PASS.

- [ ] **Step 8: Commit** with the message `feat(update): Update screen state, notes range and phase mapping`.

---

### Task 5: Update screen UI, permissions checklist, nav entry

**Files:**
- Create: `.../releasenotes/update/AppUpdateScreen.kt`, `AppUpdateParts.kt`
- Create: `.../releasenotes/update/UpdatePermissions.kt` (commonMain expect), `kmpuiviews/feature/releasenotes/src/androidMain/.../update/UpdatePermissions.android.kt`, `src/jvmMain/.../update/UpdatePermissions.jvm.kt` (plus iOS if the module has the target)
- Modify: `kmpuiviews/shell/src/commonMain/.../navigation/Nav3Graph.kt` (`detailEntry<Screen.AppUpdate> { AppUpdateScreen(viewModel = koinViewModel { parametersOf(it.startDownload) }) }`)
- Strings: core `strings.xml`
- Test: `.../jvmTest/.../update/AppUpdateScreenTest.kt`

**Interfaces:**
- Consumes: `AppUpdateViewModel`, `AppUpdateUiState`, `UpdatePhase` (Task 4); `NavigationActions.releaseNotes()`, `releaseNotesDetail(version)`.
- Produces (expect, commonMain):

```kotlin
data class InstallPermission(val granted: Boolean, val request: () -> Unit)
data class AlertsPermission(val granted: Boolean, val request: () -> Unit)
@Composable expect fun rememberInstallPermission(): InstallPermission   // android: canRequestPackageInstalls(), re-read on ON_RESUME; request opens ACTION_MANAGE_UNKNOWN_APP_SOURCES with package: uri
@Composable expect fun rememberAlertsPermission(): AlertsPermission     // android: copy dailyoverview's rememberNotificationPermission pattern, also false when channel NotificationChannels.AppUpdate importance == NONE (then request opens channel settings)
@Composable expect fun rememberFreeDownloadBytes(): Long?               // android: StatFs(context.cacheDir.path).availableBytes
```
  JVM: granted `true`, no-op request, `null` bytes.
- `@Composable fun AppUpdateScreen(viewModel: AppUpdateViewModel)`: public, internal parts.

Layout, copy and motion follow the spec's "Screen layout" and "Motion" sections and mockup A. Exact copy, as string resources:

| key | text |
|---|---|
| `app_update_title` | Update |
| `app_update_before_installing` | Before installing |
| `app_update_install_from` | Install from %1$s |
| `app_update_install_needed_once` | Needed once to install updates |
| `app_update_install_needed_now` | Needed to finish. Opens Android settings, then comes back. |
| `app_update_allowed` | Allowed |
| `app_update_allow` | Allow |
| `app_update_alerts` | Update alerts |
| `app_update_alerts_on` | Notify me about new versions |
| `app_update_alerts_off` | Notifications are off for %1$s |
| `app_update_turn_on` | Turn on |
| `app_update_storage` | Storage |
| `app_update_storage_detail` | %1$s needed · %2$s free |
| `app_update_storage_low` | Not enough space. Free up %1$s. |
| `app_update_whats_new` | What's new |
| `app_update_notes_missing` | Release notes aren't available yet |
| `app_update_open_github` | Open release on GitHub |
| `app_update_all_notes` | All release notes |
| `app_update_download` | Download and install · %1$s |
| `app_update_download_no_size` | Download and install |
| `app_update_downloading` | Downloading… %1$d%% |
| `app_update_cancel` | Cancel |
| `app_update_retry` | Retry |
| `app_update_download_failed` | Download failed · %1$s |
| `app_update_allow_to_finish` | Allow installs to finish |
| `app_update_waiting` | Waiting for confirmation |
| `app_update_installing` | Installing… the app will restart |
| `app_update_install_downloaded` | Install · already downloaded |
| `app_update_cancelled_note` | Install was cancelled. The file is kept. |
| `app_update_install_failed` | Install failed · %1$s |
| `app_update_remind_later` | Remind me later |
| `app_update_skip` | Skip %1$s |
| `app_update_skipped` | Skipped |
| `app_update_undo` | Undo |
| `app_update_up_to_date` | You're up to date |
| `app_update_checked` | Checked %1$s |
| `app_update_releases_behind` | %1$d releases behind |
| `app_update_check` | Check for updates |

Behaviour:
- When the phase becomes `PermissionRequired` and `rememberInstallPermission().granted` flips to true, call `viewModel.install()` once.
- Remind me later calls `remindLater()`, then pops back.
- "Open release on GitHub" opens `https://github.com/jakepurple13/OtakuWorld/releases/tag/v<offered>`.
- Sizes are formatted as MB with one decimal.
- The downloading dock shows `fraction × sizeBytes` "x / y MB" when the size is known.

- [ ] **Step 1: Write the failing UI test** (`AppUpdateScreenTest`). Use the module's existing `cmp.ui.test` setup (see `ChangelogRowTest`). Render the stateless internal `AppUpdateContent(state, actions)` composable:

```kotlin
@Test fun upToDateShowsMessageAndNoDownload()  // onNodeWithText("You're up to date").assertExists(); onNodeWithText("Download and install", substring = true).assertDoesNotExist()
@Test fun idleShowsDownloadWithSize()          // sizeBytes = 29_779_558 -> "Download and install · 28.4 MB"
@Test fun cancelledOffersInstallAgain()        // phase Cancelled -> "Install · already downloaded"
@Test fun severalVersionsShowBehindChip()      // notes of 3 versions -> "3 releases behind"
```

- [ ] **Step 2: Run it and see it fail.** Run: `./gradlew :kmpuiviews:feature:releasenotes:jvmTest --tests "*AppUpdateScreenTest*"`. Expected: compile failure.

- [ ] **Step 3: Implement the screen, the parts, the permission actuals and the nav entry.** Split it so `AppUpdateScreen(viewModel)` collects state and permissions, then calls `internal fun AppUpdateContent(state: AppUpdateUiState, installPermission: InstallPermission, alertsPermission: AlertsPermission, freeBytes: Long?, actions: AppUpdateActions)`. `AppUpdateActions` is a data class of lambdas: `onBack, onCheck, onDownload, onCancel, onInstall, onSkip, onUndoSkip, onRemindLater, onOpenGithub, onAllNotes`.

- [ ] **Step 4: Verify**

Run: `./gradlew :kmpuiviews:feature:releasenotes:jvmTest :mangaworld:assembleNoFirebaseDebug :mangaworld:desktop:compileKotlinJvm`
Expected: PASS, BUILD SUCCESSFUL.

- [ ] **Step 5: Commit** with the message `feat(update): Update screen with permissions checklist and install states`.

---

### Task 6: What's new after update

**Files:**
- Create: `.../releasenotes/update/WhatsNewAfterUpdateViewModel.kt`, `WhatsNewAfterUpdateScreen.kt`
- Modify: shell `Nav3Graph.kt` (`detailEntry<Screen.WhatsNewAfterUpdate>`), `ViewModelModule.kt`
- Modify: `UIViews/src/main/java/com/programmersbox/uiviews/BaseMainActivity.kt`
- Strings: `whats_new_youre_on` "You're on %1$s", `whats_new_got_it` "Got it", `whats_new_all_notes` "All release notes"
- Test: `.../jvmTest/.../update/WhatsNewAfterUpdateViewModelTest.kt`

**Interfaces:**
- Consumes: `shouldShowWhatsNew`, `DataStoreHandling.lastSeenVersionCode` (Task 1); `NavigationActions.whatsNewAfterUpdate()` (Task 3); `forApp`.
- Produces: `class WhatsNewAfterUpdateViewModel(releaseNotesRepository: ReleaseNotesRepository, buildInfo: ReleaseNotesBuildInfo) : ViewModel` with `val state: StateFlow<WhatsNewState>`, where `data class WhatsNewState(val version: String, val groups: List<Pair<ChangeKind, List<ChangelogEntry>>>)`. Groups come from the changelog version matching `buildInfo.version` (via `whatsNewTarget`), `forApp`, Desktop excluded, kinds `New` and `Improved` only, at most 6 entries in total.

- [ ] **Step 1: Write failing VM tests.** `showsNewAndImprovedForInstalledVersion` and `capsAtSixEntries`.
- [ ] **Step 2: Run them and see them fail.** Run: `./gradlew :kmpuiviews:feature:releasenotes:jvmTest --tests "*WhatsNewAfterUpdate*"`.
- [ ] **Step 3: Implement the VM and screen.** The screen has a celebration icon with a bouncy `scaleIn`, a confetti `Canvas` driven by a 1600 ms `Animatable`, the title, the groups, "All release notes", and "Got it" (pops). Skip the confetti and spring when reduced motion is on, using the app's existing motion setting (see how `ToolbarProgress` gets `reduced`).
- [ ] **Step 4: Add the launch gate in `BaseMainActivity`.** Inside the existing `lifecycleScope.launch` onboarding block, in an `else` branch (not onboarding):

```kotlin
val current = versionCode().toLongOrNull()
if (current != null) {
    val last = dataStoreHandling.lastSeenVersionCode.get()
    if (shouldShowWhatsNew(last, current) && intent.data == null) navigationActions.whatsNewAfterUpdate()
    dataStoreHandling.lastSeenVersionCode.set(current)
}
```

In the onboarding branch, also set `lastSeenVersionCode` to the current code so a fresh install never shows it.
- [ ] **Step 5: Verify.** Run: `./gradlew :kmpuiviews:feature:releasenotes:jvmTest :mangaworld:assembleNoFirebaseDebug`. Expected: PASS, BUILD SUCCESSFUL.
- [ ] **Step 6: Commit** with the message `feat(update): one-time What's new after an update`.

---

### Task 7: Settings card, About rows, MoreInfo removal

**Files:**
- Modify: `kmpuiviews/feature/settings/src/commonMain/.../settings/SettingScreen.kt`
- Modify: `kmpuiviews/feature/settings/src/commonMain/.../settings/about/AboutScreen.kt`
- Delete: `kmpuiviews/feature/settings/src/commonMain/.../settings/moreinfo/MoreInfoScreen.kt`, `MoreInfoViewModel.kt`, `kmpuiviews/feature/settings/src/jvmTest/.../moreinfo/MoreInfoViewModelTest.kt`
- Modify: `Screen.kt` (remove `MoreInfoSettings`), `NavigationActions.kt` + `Navigation3Actions.kt` (remove `moreInfo()`), `QuickActionsViewModelTest.kt` fake, shell `Nav3Graph.kt` (remove the entry), `UIViews/.../navigation/Nav3Graph.kt` (remove the entry), shell `ViewModelModule.kt` (remove the registration), `kmpuiviews/shell/src/jvmMain/.../tabs/TabKeys.kt` + `jvmTest/.../TabKeysTest.kt`
- Strings: `settings_update_card_title` "Update available", `settings_update_card_detail` "%1$s → %2$s · tap to see what's new"

**Interfaces:**
- Consumes: `AppUpdateRepository.promptedUpdate` (Task 1); `selfUpdateSupported()`, `NavigationActions.appUpdate()` (Task 3).

- [ ] **Step 1: Settings card.** When `selfUpdateSupported()` and `promptedUpdate` is non-null, show a primary-container `segmentedListItem` as the first group of `SettingScreen`'s list. It has a filled `SystemUpdate` icon, the title and detail above, and a chevron, and opens `navActions.appUpdate()`. Give it a staggered enter (`animateItem()` if it is a lazy item).
- [ ] **Step 2: About.**
  - Delete `showUpdateDialog` and its `AlertDialog`, and drop the `infoViewModel` parameter.
  - "Update available" row: on Android (`selfUpdateSupported()`) it opens `navActions.appUpdate()`; otherwise it keeps `openWhatsNew()`. It is shown when `appUpdateRepository.offered` is non-null, even if skipped, and shows "Skipped" as the supporting text when skipped.
  - New always-visible row `app_update_check` ("Check for updates") with a `Refresh` icon. Android: `navActions.appUpdate()`. Desktop: `scope.launch { repository.check() }`.
- [ ] **Step 3: Delete MoreInfo and every reference listed above.** Run `grep -rn "MoreInfo\|moreInfo()" --include='*.kt' . | grep -v /build/`. Expected: only `ExceptionTimeline`'s unrelated `onMoreInfo` and `FavoriteScreen`'s `moreInfoClick`.
- [ ] **Step 4: Verify the whole branch**

Run:
```bash
./gradlew :kmpuiviews:jvmTest :kmpuiviews:shell:jvmTest :kmpuiviews:feature:settings:jvmTest :kmpuiviews:feature:releasenotes:jvmTest :kmpuiviews:feature:quickactions:jvmTest
./gradlew :mangaworld:assembleNoFirebaseDebug :animeworld:assembleNoFirebaseDebug :novelworld:assembleNoFirebaseDebug :mangaworld:desktop:compileKotlinJvm
python3 scripts/ci/affected_targets.py --base origin/develop --explain
```
Expected: all pass. If the module graph check reports drift, run `CI=true ./gradlew ciModuleGraph` and commit `ci/module-graph.json`.
- [ ] **Step 5: Commit** with the message `feat(update): Settings update card, About rows; remove MoreInfo screen`.

---

### Task 8: Device checks on S6003L (ask the user first)

- [ ] **Step 1: Ask the user for the OK.** Then build `:mangaworld:assembleNoFirebaseDebug` and install with `adb -s MBX6P240401889 install -r mangaworld/build/outputs/apk/noFirebase/debug/*.apk`. Package: `com.programmersbox.mangaworld.noFirebase.debug`.
- [ ] **Step 2: Fake an older install so an update is offered.** Temporarily build with `otakuVersionName` set below the live `update.json` version, without committing it. Or point the check at a local JSON. Confirm the approach with the user before choosing.
- [ ] **Step 3: Walk the flow and capture screenshots** with `adb -s MBX6P240401889 exec-out screencap -p`:
  - Settings card → Update screen → checklist.
  - Install permission off: Allow → system page → back → row flips.
  - Download progress → system prompt → Cancel → "Install · already downloaded" → Install.
  - The notification tap and its Download action (trigger the worker from the Worker info screen).
  - What's new appears after relaunch.
- [ ] **Step 4: Report the results to the user** with the screenshots. Fix any bugs found, each with a regression test where the logic is testable.
