# Notification Settings Redesign Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Replace the notification settings screen body with the approved A + B design (status hero, 24-hour dial with stepper, condition tiles, activity log, restore + reset rows) on Android and desktop, and drop the delete-saved-notifications option.

**Architecture:** Pure common functions (`NotificationSchedule.kt`, `NotificationActivity.kt`) compute interval steps, dial hours, next-check time, running progress and activity entries; the existing `NotificationSettingsViewModel` combines repository flows through them into one `NotificationSettingsState`. The screen file keeps `NotificationSettings()` as the entry point and composes four new focused composable files.

**Tech Stack:** Kotlin Multiplatform, Compose Multiplatform (Material 3 Expressive), Koin, DataStore (`MediaCheckerSettings` proto), kotlinx.datetime, kotlinx.coroutines test.

**Spec:** `docs/superpowers/specs/2026-12-02-notification-settings-redesign-design.md` (mockup: `docs/superpowers/specs/2026-12-02-notification-settings-mockup.html`)

## Global Constraints

- Local builds/tests use the `noFirebase` flavor: `./gradlew :mangaworld:assembleNoFirebaseDebug`.
- All new code lives in `kmpuiviews/src/commonMain/kotlin/com/programmersbox/kmpuiviews/presentation/settings/notifications/`. No platform code changes unless Task 5 Step 1 finds desktop state strings differ.
- Interval steps are exactly `1, 2, 3, 4, 6, 8, 12, 24` hours. Network cycle is `Connected → Unmetered → Metered → Connected`.
- All user-visible copy comes from the spec's Copy table, added to `kmpuiviews/src/commonMain/composeResources/values/strings.xml`.
- No database, proto or DataStore schema changes.
- Turning checks off keeps the existing `are_you_sure_stop_checking` confirm dialog.
- ViewModel tests follow the existing `NotificationSettingsViewModelTest` setup; `viewModelStore.clearAndJoin()` before `resetMain`; no sleeps or raised timeouts.
- Delete-saved-notifications is removed completely (row, dialog, count, `cancelGroup`).

## Review Focus

1. **Stored interval between steps** (old slider saved 5 or 7). Expect "every 5 hours", 4 dots, − → 4, + → 6. Test: Task 1 `stepInterval snaps off-step values`.
2. **Next check in the past** (phone was off, WorkManager late, desktop app just launched). Expect "Waiting for the next check", not a past time. Test: Task 1 `nextCheckAt ignores past times`.
3. **No report yet** (fresh install). Expect stats "–", View errors disabled, Activity shows "No update check yet". Test: Task 2 `no report gives single no-report entry` and Task 3 `state without report has null stats`.
4. **Many failed sources** (10 sources down). Expect 3 source entries in Activity, badge shows full count. Test: Task 2 `source entries capped at three`.
5. **Manual and periodic both RUNNING** (Check now pressed while periodic runs). Expect manual item's progress shown. Test: Task 1 `runningProgress prefers manual`.

---

### Task 1: Schedule logic

**Files:**
- Create: `kmpuiviews/src/commonMain/kotlin/com/programmersbox/kmpuiviews/presentation/settings/notifications/NotificationSchedule.kt`
- Test: `kmpuiviews/src/jvmTest/kotlin/com/programmersbox/kmpuiviews/presentation/settings/notifications/NotificationScheduleTest.kt`

**Interfaces:**
- Produces:
  - `val IntervalSteps: List<Long> = listOf(1, 2, 3, 4, 6, 8, 12, 24)`
  - `fun stepInterval(current: Long, up: Boolean): Long` — next higher/lower step; clamps at 1 and 24.
  - `fun checksPerDay(intervalHours: Long): Int` — `(24 / intervalHours).coerceAtLeast(1)`.
  - `fun dialHours(firstHour: Float, intervalHours: Long): List<Float>` — `checksPerDay` values, `(firstHour + k * interval) % 24`, first = `firstHour % 24`.
  - `fun MediaCheckerNetworkType.nextInCycle(): MediaCheckerNetworkType`
  - `fun nextCheckAt(scheduled: List<WorkInfoKmp>, lastStartMillis: Long, intervalHours: Long, now: Instant, zone: TimeZone): LocalDateTime?` — spec "Next check time" rules; ENQUEUED item first, then `lastStart + interval`; null when neither is after `now`. `lastStartMillis <= 0` counts as no start.
  - `data class CheckProgress(val label: String, val progress: Int?, val max: Int?)`
  - `fun runningProgress(manual: List<WorkInfoKmp>, periodic: List<WorkInfoKmp>): CheckProgress?` — first `state == "RUNNING"` item, manual list first; `label = source`.

- [ ] **Step 1: Write the failing tests**

```kotlin
@Test fun `stepInterval moves between steps`() {
    assertEquals(8, stepInterval(6, up = true)); assertEquals(4, stepInterval(6, up = false))
}
@Test fun `stepInterval clamps at ends`() {
    assertEquals(1, stepInterval(1, up = false)); assertEquals(24, stepInterval(24, up = true))
}
@Test fun `stepInterval snaps off-step values`() {
    assertEquals(6, stepInterval(5, up = true)); assertEquals(4, stepInterval(5, up = false))
}
@Test fun `checksPerDay`() { assertEquals(4, checksPerDay(6)); assertEquals(4, checksPerDay(5)); assertEquals(1, checksPerDay(24)) }
@Test fun `dialHours wraps past midnight`() { assertEquals(listOf(20f, 2f, 8f, 14f), dialHours(20f, 6)) }
@Test fun `network cycles any wifi mobile`() {
    assertEquals(Unmetered, Connected.nextInCycle()); assertEquals(Metered, Unmetered.nextInCycle()); assertEquals(Connected, Metered.nextInCycle())
}
@Test fun `nextCheckAt prefers enqueued work`()          // ENQUEUED item at now+2h, lastStart now-1h, interval 6 -> now+2h
@Test fun `nextCheckAt falls back to last start plus interval`() // no work, lastStart now-1h, interval 6 -> now+5h
@Test fun `nextCheckAt ignores past times`()              // ENQUEUED at now-1h, lastStart now-10h, interval 6 -> null
@Test fun `nextCheckAt with no start and no work is null`() // lastStart 0 -> null
@Test fun `runningProgress prefers manual`()              // both RUNNING -> manual's label/progress
@Test fun `runningProgress null when nothing runs`()      // ENQUEUED only -> null
```

Use fixed `now = Instant.fromEpochMilliseconds(1_764_700_000_000)` and `TimeZone.UTC`.

- [ ] **Step 2: Run to verify failure**

Run: `./gradlew :kmpuiviews:jvmTest --tests "*NotificationScheduleTest*"`
Expected: compile failure, unresolved `stepInterval`.

- [ ] **Step 3: Implement `NotificationSchedule.kt`** per the Interfaces block.

- [ ] **Step 4: Run tests**

Run: `./gradlew :kmpuiviews:jvmTest --tests "*NotificationScheduleTest*"`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add kmpuiviews/src/commonMain/kotlin/com/programmersbox/kmpuiviews/presentation/settings/notifications/NotificationSchedule.kt kmpuiviews/src/jvmTest/kotlin/com/programmersbox/kmpuiviews/presentation/settings/notifications/NotificationScheduleTest.kt
git commit -m "feat(notification-settings): add schedule logic for dial, stepper and next check"
```

---

### Task 2: Activity entries

**Files:**
- Create: `kmpuiviews/src/commonMain/kotlin/com/programmersbox/kmpuiviews/presentation/settings/notifications/NotificationActivity.kt`
- Test: `kmpuiviews/src/jvmTest/kotlin/com/programmersbox/kmpuiviews/presentation/settings/notifications/NotificationActivityTest.kt`

**Interfaces:**
- Consumes: `UpdateCheckReport`, `SourceFailure`, `ItemFailure`, `FailureKind` (`domain/updatecheck`).
- Produces:
  - `sealed interface ActivityEntry` with
    - `data class Summary(val finishedAt: Long, val updated: Int, val checked: Int, val failed: Int)` — `failed = itemFailures.size`
    - `data class SourceFailed(val finishedAt: Long, val source: String, val kind: FailureKind, val httpCode: Int?)` — opens errors screen
    - `data class Stopped(val finishedAt: Long)` — opens errors screen
    - `data class NextCheck(val at: LocalDateTime)`
    - `data object NoReport`
  - `fun activityEntries(report: UpdateCheckReport?, nextCheck: LocalDateTime?, checksOn: Boolean): List<ActivityEntry>` — order: Summary, SourceFailed (≤ 3, `sourceFailures` first, then distinct `itemFailures` sources not already listed; kind/httpCode from the first failure of that source), Stopped, NextCheck (only when `checksOn` and `nextCheck != null`). `report == null` → `[NoReport]` plus NextCheck rule.
  - `fun UpdateCheckReport.failedSourceCount(): Int` — distinct sources across `sourceFailures` and `itemFailures`.

- [ ] **Step 1: Write the failing tests**

```kotlin
@Test fun `no report gives single no-report entry`() { assertEquals(listOf(ActivityEntry.NoReport), activityEntries(null, null, checksOn = true)) }
@Test fun `summary then failures then next`()   // 1 source failure, next known, on -> [Summary, SourceFailed, NextCheck]
@Test fun `source entries capped at three`()    // 5 failing sources -> exactly 3 SourceFailed
@Test fun `item failure sources are listed once`() // 3 item failures from "S" -> one SourceFailed("S")
@Test fun `stopped early adds stopped entry`()
@Test fun `no next entry when checks off`()
@Test fun `failedSourceCount merges both lists`() // sourceFailures [A], itemFailures from A, B -> 2
```

- [ ] **Step 2: Run to verify failure**

Run: `./gradlew :kmpuiviews:jvmTest --tests "*NotificationActivityTest*"`
Expected: compile failure.

- [ ] **Step 3: Implement `NotificationActivity.kt`** per the Interfaces block.

- [ ] **Step 4: Run tests**

Run: `./gradlew :kmpuiviews:jvmTest --tests "*NotificationActivityTest*"`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add kmpuiviews/src/commonMain/kotlin/com/programmersbox/kmpuiviews/presentation/settings/notifications/NotificationActivity.kt kmpuiviews/src/jvmTest/kotlin/com/programmersbox/kmpuiviews/presentation/settings/notifications/NotificationActivityTest.kt
git commit -m "feat(notification-settings): build activity log entries from the last report"
```

---

### Task 3: ViewModel state, strings, delete removal

**Files:**
- Modify: `kmpuiviews/src/commonMain/kotlin/com/programmersbox/kmpuiviews/presentation/settings/notifications/NotificationSettingsViewModel.kt`
- Modify: `kmpuiviews/src/commonMain/composeResources/values/strings.xml` (add every `ns_*` key from the spec Copy table)
- Test: `kmpuiviews/src/jvmTest/kotlin/com/programmersbox/kmpuiviews/presentation/settings/notifications/NotificationSettingsViewModelTest.kt`

**Interfaces:**
- Consumes: Task 1 (`nextCheckAt`, `runningProgress`, `stepInterval`, `nextInCycle`), Task 2 (`activityEntries`, `failedSourceCount`).
- Produces:
  - `data class NotificationSettingsState(val checksOn: Boolean, val intervalHours: Long, val networkType: MediaCheckerNetworkType, val requiresCharging: Boolean, val requiresBatteryNotLow: Boolean, val nextCheck: LocalDateTime?, val running: CheckProgress?, val newCount: Int?, val failedSources: Int?, val hasReport: Boolean, val activity: List<ActivityEntry>)` — `newCount`/`failedSources` null without a report.
  - `val state: StateFlow<NotificationSettingsState>` on the ViewModel (`stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initial)`), combining `mediaCheckerSettings.asFlow()`, `manualCheck`, `allWorkCheck`, `updateCheckingStart.asFlow()`, `report`, and a 1-minute ticker for `now`.
  - `fun stepInterval(up: Boolean)` and `fun cycleNetwork()` on the ViewModel; keep `updateShouldCheck`, `updateRequiresCharging`, `updateRequiresBatteryNotLow`, `restartUpdateChecks`, `notifyOnBoot`, `dateTimeFormatter`, `canPruneWork`, `checkManually`, `pruneWork`.
  - Remove: `savedNotifications`, `cancelGroup()`, `time`, `updateCheckErrorsSummary`, `canCheck`, `updateHourCheck` fields, `updateHourCheck(Long)`, `updateNetworkType`, constructor params `dao` and `notificationRepository`. Koin `viewModelOf(::NotificationSettingsViewModel)` in `di/ViewModelModule.kt` keeps working; fix it if it passes params explicitly.

- [ ] **Step 1: Update tests**

Delete tests `starts with no saved notifications`, `saved notification count reflects dao contents after collection`, `cancelGroup does not throw`, `time reflects ...`, both `update check errors summary ...`, `updateHourCheck persists ...`, `updateNetworkType persists ...`, `default media checker settings are loaded into canCheck and updateHourCheck`. Make `FakeWorkRepository` flows `MutableStateFlow`s so tests can drive them. Add:

```kotlin
@Test fun `state without report has null stats`()        // newCount == null, failedSources == null, hasReport false, activity == [NoReport] (+ NextCheck if any)
@Test fun `state reflects report counts`()               // report updatedCount 3, 2 failing sources -> newCount 3, failedSources 2
@Test fun `stepInterval up persists next step`()          // default interval -> settings interval becomes stepInterval(default, true)
@Test fun `cycleNetwork persists next network type`()     // Connected -> Unmetered in settings
@Test fun `running manual check shows progress`()         // manualCheck emits RUNNING 3/12 -> state.running == CheckProgress(source, 3, 12)
```

Keep the existing `updateShouldCheck`, `restartUpdateChecks`, charging, battery and `notifyOnBoot` tests, switching any `vm.canCheck` asserts to `vm.state.value.checksOn` (collect `state` in a background job so `WhileSubscribed` runs).

- [ ] **Step 2: Run to verify failure**

Run: `./gradlew :kmpuiviews:jvmTest --tests "*NotificationSettingsViewModelTest*"`
Expected: compile failure on `state` / constructor.

- [ ] **Step 3: Implement ViewModel changes and add strings**

- [ ] **Step 4: Run tests**

Run: `./gradlew :kmpuiviews:jvmTest --tests "*NotificationSettingsViewModelTest*"`
Expected: PASS. jvmTest compiles all of commonMain, so `NotificationSettingsScreen.kt` must compile too: in this task, replace its references to removed members with the smallest change that compiles (e.g. read `state` for `checksOn`, drop the delete group). Task 4 rewrites the body anyway.

- [ ] **Step 5: Commit**

```bash
git add -A kmpuiviews/src
git commit -m "feat(notification-settings): expose combined screen state, drop saved-notification delete"
```

---

### Task 4: Screen UI

**Files:**
- Create: `.../settings/notifications/NotificationHeroCard.kt` — `@Composable fun NotificationHeroCard(state: NotificationSettingsState, dateFormat: DateTimeFormat<LocalDateTime>, onToggle: (Boolean) -> Unit, onCheckNow: () -> Unit, onViewErrors: () -> Unit, modifier: Modifier = Modifier)`
- Create: `.../settings/notifications/CheckDial.kt` — `@Composable fun CheckDial(intervalHours: Long, firstHour: Float, running: CheckProgress?, onStep: (up: Boolean) -> Unit, modifier: Modifier = Modifier)`
- Create: `.../settings/notifications/ConditionTiles.kt` — `@Composable fun ConditionTiles(networkType: MediaCheckerNetworkType, requiresCharging: Boolean, requiresBatteryNotLow: Boolean, onNetwork: () -> Unit, onCharging: (Boolean) -> Unit, onBattery: (Boolean) -> Unit, modifier: Modifier = Modifier)`
- Create: `.../settings/notifications/ActivityLog.kt` — `@Composable fun ActivityLog(entries: List<ActivityEntry>, dateFormat: DateTimeFormat<LocalDateTime>, onOpenErrors: () -> Unit, modifier: Modifier = Modifier)`
- Modify: `.../settings/notifications/NotificationSettingsScreen.kt` — rewrite body: hero, `AnimatedVisibility(state.checksOn)` { label + dial + tiles }, Activity label + log, group with Restore switch and Reset row (Reset only when `viewModel.canPruneWork`). Keep the stop-checking confirm dialog and the reset notifier call.
- Modify: `kmpuiviews/src/commonMain/composeResources/values/strings.xml` — remove the spec's "become unused" strings only after `grep -rn "<name>" --include='*.kt' .` finds no other use.

**Interfaces:**
- Consumes: Task 3 `NotificationSettingsState`, ViewModel methods; Task 1 `checksPerDay`, `dialHours`, `CheckProgress`; Task 2 `ActivityEntry`; `failureMessage(kind, httpCode)` from `domain/updatecheck/UpdateCheckText.kt`.
- `firstHour` for the dial = `state.nextCheck` hour + minute/60, else current local hour.

Motion per spec Motion table. Dial is a `Canvas` (ring `outlineVariant`, dots `primary`, arc `primary`, hour labels via `rememberTextMeasurer`), centre text in a `Box`. Stepper buttons get `contentDescription` `ns_check_more_often` / `ns_check_less_often`. Tiles are `Surface(onClick)` with `Role.Switch` semantics and `stateDescription` from the sublabel.

- [ ] **Step 1: Add `@Preview` functions** (`@ShowcaseComponent` not needed) for `NotificationHeroCard` (on, off, running) and `CheckDial` (6 h, 5 h) in the same files, matching how neighbouring settings files declare previews.

- [ ] **Step 2: Implement the four composables and the screen rewrite.**

- [ ] **Step 3: Build**

Run: `./gradlew :kmpuiviews:jvmTest :mangaworld:assembleNoFirebaseDebug`
Expected: BUILD SUCCESSFUL, all kmpuiviews jvm tests pass.

- [ ] **Step 4: Commit**

```bash
git add -A kmpuiviews/src
git commit -m "feat(notification-settings): hero card, 24h dial, condition tiles and activity log"
```

---

### Task 5: Platform check and device verification

**Files:** none expected (fix in `DesktopManualCheckTracker` mapping only if Step 1 finds a mismatch).

- [ ] **Step 1: Confirm desktop running state string**

Run: `grep -rn "state = " kmpuiviews/src/jvmMain/kotlin/com/programmersbox/kmpuiviews/repository/DesktopManualCheckTracker.kt`
Expected: running state is `"RUNNING"`. If not, map it to `"RUNNING"` there and add a test in its existing test class.

- [ ] **Step 2: Desktop run**

Run: `./gradlew :mangaworld:desktop:run`, open Settings → Notifications. Check: hero on/off, stepper changes headline + dots, Check now shows progress then updates stats + activity, Reset row hidden.

- [ ] **Step 3: Android device**

Build `:mangaworld:assembleNoFirebaseDebug`, `adb -s <serial> install -r` the APK (package `.noFirebase.debug`). Check the same list plus: Reset shows a success notifier, next check time shows from WorkManager, turning off asks to confirm, schedule section collapses.

- [ ] **Step 4: Commit any fix** from Step 1 with message `fix(notification-settings): report desktop running state as RUNNING`.
