# Background Update Download Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Desktop "Download in the background" setting: check on launch + every 6 hours, download new versions silently, then show a Ready banner and a toolbar chip.

**Architecture:** All logic lives in `DesktopUpdater` (jvmMain, `kmpuiviews/.../updates/`), tested with the existing fakes and virtual time. `DesktopUpdater` stays free of UI: it exposes a `backgroundReady` flow that the desktop root collects to send the banner. The toolbar chip reads `DesktopUpdater.state`.

**Tech Stack:** Kotlin, Compose Multiplatform (desktop), coroutines + `kotlinx-coroutines-test`, Koin, DataStore (`DataStoreHandler`), Nucleus updater.

**Spec:** `docs/superpowers/specs/2026-11-30-background-update-download-design.md` (mockup `background-updates-mockup.html`)

## Global Constraints

- Desktop only (`kmpuiviews/src/jvmMain`). No Android or commonMain changes.
- New setting default is **false**. With it off, every current behavior (launch-only check, launch dialog) is unchanged.
- Check interval: **6 hours**, counted from launch; a manual Check now restarts the count.
- The periodic check runs only when `checkUpdatesOnLaunch` **and** `downloadUpdatesInBackground` are both true, read fresh at each tick.
- Never restart without a user click. No install on quit.
- Background errors: Settings row only. No banner, no dialog.
- Skipped version (`skippedUpdateVersion`) is never auto-downloaded.
- Copy (hard-coded strings, matching the existing updates code style):
  - Row title `Download in the background`; subtitle `Also check every 6 hours and download new versions without asking. You still choose when to restart.`
  - Chip while downloading: `"$version · ${percent}%"`; when ready: `Restart to update`
  - Banner: title `"$appName $version is ready"`, subtitle `Downloaded in the background`, action `Restart`
- Every new lazy item uses `Modifier.animateItem()`.
- Builder call (deviation from spec, flagged to user): clicking the chip **while downloading** opens the existing update dialog in its Downloading state (Hide / Cancel). The spec said "open Settings › Updates", but the Settings nav key (`PlatformSettings`) lives in each app module and the dialog already covers this state. Clicking it when Ready opens the Restart dialog, as in the spec.

## Review Focus

1. Stored `downloadUpdatesInBackground = true` while `checkUpdatesOnLaunch = false`: no launch check, no timer checks. (Task 1 + Task 2 tests)
2. Background switch turned off while the timer is running: the next tick does not check. (Task 2 test)
3. A manual download (Download button / launch dialog) finishing must not emit `backgroundReady`. Only background downloads raise the banner. (Task 1 test)
4. A tick after an earlier Error state must check again; errors must not stop the timer. (Task 2 test)
5. Torn-out windows each have a `TabToolbar`: the chip may appear in every window, but the banner must be sent once (collect `backgroundReady` only in the main window root). (Task 4, checked by hand in Task 5)

---

### Task 1: Setting + background download on launch

**Files:**
- Modify: `kmpuiviews/src/jvmMain/kotlin/com/programmersbox/kmpuiviews/Platform.jvm.kt:244` (next to `checkUpdatesOnLaunch`)
- Modify: `kmpuiviews/src/jvmMain/kotlin/com/programmersbox/kmpuiviews/updates/UpdatePrefs.kt`
- Modify: `kmpuiviews/src/jvmMain/kotlin/com/programmersbox/kmpuiviews/updates/DesktopUpdater.kt`
- Test: `kmpuiviews/src/jvmTest/kotlin/com/programmersbox/kmpuiviews/updates/DesktopUpdaterTest.kt`

**Interfaces:**
- Produces:
  - `MangaDesktopSettings.downloadUpdatesInBackground: DataStoreHandler<Boolean>` (key `booleanPreferencesKey("downloadUpdatesInBackground")`, default `false`)
  - `UpdatePrefs.downloadInBackground(): Boolean` (suspend); `DataStoreUpdatePrefs` reads the handler above
  - `DesktopUpdater.backgroundReady: SharedFlow<String>` — emits the version once when a background download reaches Ready
  - `DesktopUpdater.showDialog()` — sets `showLaunchDialog` to true (chip uses it in Task 4)

- [ ] **Step 1: Extend fakes and write failing tests**

Add `var background: Boolean = false` to `FakeUpdatePrefs` and override `downloadInBackground() = background`. Tests (collect `backgroundReady` in `backgroundScope` into a list before acting; finish downloads with `engine.progress.emit(DownloadProgress(..., file = File("x")))` the way existing Ready tests do):

```kotlin
@Test fun backgroundLaunchDownloadsWithoutDialog() // prefs(background=true), result=available("34.0.0")
    // after checkOnLaunch + advanceUntilIdle: state is Downloading("34.0.0", …), showLaunchDialog == false
    // emit finished progress: state == Ready("34.0.0"), showLaunchDialog == false, emitted == listOf("34.0.0")

@Test fun backgroundLaunchSkipsSkippedVersion() // background=true, skipped="34.0.0", available("34.0.0")
    // state is Available, showLaunchDialog == false, engine download never collected (state not Downloading)

@Test fun backgroundNeedsCheckAutomatically() // launch=false, background=true
    // checkOnLaunch → engine.checkCalls == 0

@Test fun backgroundOffKeepsLaunchDialog() // background=false, available("34.0.0")
    // showLaunchDialog == true, state Available (today's behavior)

@Test fun manualDownloadDoesNotEmitBackgroundReady() // background=false; checkOnLaunch, download(), emit finished
    // state Ready, emitted.isEmpty()

@Test fun showDialogOpensDialog() // any state: showDialog() → showLaunchDialog.value == true
```

- [ ] **Step 2: Run and confirm they fail**

Run: `./gradlew :kmpuiviews:jvmTest --tests "com.programmersbox.kmpuiviews.updates.DesktopUpdaterTest"`
Expected: compile failure (`downloadInBackground`, `backgroundReady`, `showDialog` unresolved).

- [ ] **Step 3: Implement**

- Add the DataStore handler and the prefs method.
- In `DesktopUpdater`: `private val _backgroundReady = MutableSharedFlow<String>(extraBufferCapacity = 1)`; public `backgroundReady`.
- Split `download()` into a private `startDownload(background: Boolean)`; public `download()` calls it with `false` (keeps today's `downloadFromDialog` logic). With `background = true`: never touch `_showLaunchDialog`; on the finished file emit the version to `_backgroundReady`.
- `runCheck` gets a `background: Boolean` param. On `Available`, if `background` and the version is not skipped → `startDownload(true)`; if `background` and skipped → stay Available, no dialog; else today's dialog logic.
- `checkOnLaunch()` reads `prefs.downloadInBackground()` (after the existing `checkOnLaunch()` gate) and passes it to `runCheck`.

- [ ] **Step 4: Run tests**

Run: `./gradlew :kmpuiviews:jvmTest --tests "com.programmersbox.kmpuiviews.updates.DesktopUpdaterTest"`
Expected: PASS (new and existing tests).

- [ ] **Step 5: Commit**

```bash
git add kmpuiviews/src/jvmMain/kotlin/com/programmersbox/kmpuiviews/Platform.jvm.kt kmpuiviews/src/jvmMain/kotlin/com/programmersbox/kmpuiviews/updates kmpuiviews/src/jvmTest/kotlin/com/programmersbox/kmpuiviews/updates/DesktopUpdaterTest.kt
git commit -m "feat(desktop-updates): download new versions in the background on launch"
```

---

### Task 2: 6-hour periodic check

**Files:**
- Modify: `kmpuiviews/src/jvmMain/kotlin/com/programmersbox/kmpuiviews/updates/DesktopUpdater.kt`
- Test: `kmpuiviews/src/jvmTest/kotlin/com/programmersbox/kmpuiviews/updates/DesktopUpdaterTest.kt`

**Interfaces:**
- Consumes: Task 1's `runCheck(background)`, `UpdatePrefs.downloadInBackground()`
- Produces:
  - constructor param `checkInterval: Duration = 6.hours` (last param, default keeps the Koin call in `DesktopUi.kt` compiling)
  - `fun startBackgroundChecks(): Job` — launched in the updater's `scope`; runs until cancelled

- [ ] **Step 1: Write failing tests**

All use `prefs(launch=true, background=true)` unless stated, `checkInterval = 6.hours`, call `startBackgroundChecks()` and `job.cancel()` at the end. Use `advanceTimeBy` + `runCurrent`.

```kotlin
@Test fun tickChecksAfterSixHours()     // result=NotAvailable; advance 6h-1ms → checkCalls==0; advance 1ms+runCurrent → 1; another 6h → 2
@Test fun tickDownloadsFoundVersion()   // result=available("34.0.0"); after 6h: state Downloading, showLaunchDialog false
@Test fun tickSkippedWhenReady()        // reach Ready via a tick + finished progress; advance 6h → checkCalls unchanged
@Test fun tickSkippedWhileDownloading() // download in progress (no finish emitted); advance 6h → checkCalls unchanged
@Test fun tickOffWhenBackgroundOff()    // start with background=true, set prefs.background=false; advance 6h → checkCalls==0
@Test fun tickOffWhenCheckAutomaticallyOff() // launch=false, background=true; advance 12h → checkCalls==0
@Test fun tickRetriesAfterError()       // first result=Error(IOException); after 6h state is Error; set result=NotAvailable; after 6h more → checkCalls==2, state UpToDate
@Test fun checkNowRestartsCount()       // advance 4h; checkNow(); advance 4h → only the manual check counted (checkCalls==1); advance 2h more → 2
```

- [ ] **Step 2: Run and confirm they fail**

Run: `./gradlew :kmpuiviews:jvmTest --tests "com.programmersbox.kmpuiviews.updates.DesktopUpdaterTest"`
Expected: compile failure (`startBackgroundChecks`, `checkInterval`).

- [ ] **Step 3: Implement**

A private `MutableStateFlow<Int>` reset counter; `checkNow()` increments it. `startBackgroundChecks()` = `scope.launch { reset.collectLatest { while (true) { delay(checkInterval); tick() } } }`. `tick()` returns early unless `prefs.checkOnLaunch() && prefs.downloadInBackground() && canCheck()`, then `runCheck(background = true)`. (`canCheck()` already rejects Checking / Downloading / Ready / Unsupported.)

- [ ] **Step 4: Run tests**

Run: `./gradlew :kmpuiviews:jvmTest --tests "com.programmersbox.kmpuiviews.updates.DesktopUpdaterTest"`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add kmpuiviews/src/jvmMain/kotlin/com/programmersbox/kmpuiviews/updates/DesktopUpdater.kt kmpuiviews/src/jvmTest/kotlin/com/programmersbox/kmpuiviews/updates/DesktopUpdaterTest.kt
git commit -m "feat(desktop-updates): check every 6 hours when background downloads are on"
```

---

### Task 3: Settings row

**Files:**
- Modify: `kmpuiviews/src/jvmMain/kotlin/com/programmersbox/kmpuiviews/updates/UpdatesSettingsGroup.kt`

**Interfaces:**
- Consumes: `MangaDesktopSettings.downloadUpdatesInBackground` (Task 1)

- [ ] **Step 1: Add `DownloadInBackgroundItem`**

New `item(contentType = "updatesBackground")` placed right after `updatesAuto`. Same shape as `CheckAutomaticallyItem`: `SegmentedListItem` with `Switch`, icon `Icons.Default.Download`, copy from Global Constraints, `Modifier.animateItem().padding(start = 28.dp)` for the indent. `enabled = state != Unsupported && checkOnLaunch` (read `settings.checkUpdatesOnLaunch.asState()`). `UPDATES_COUNT` becomes 5; segment indexes: check 0, auto 1, background 2, track 3, github 4.

- [ ] **Step 2: Build**

Run: `./gradlew :mangaworld:desktop:compileKotlinJvm`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 3: Commit**

```bash
git add kmpuiviews/src/jvmMain/kotlin/com/programmersbox/kmpuiviews/updates/UpdatesSettingsGroup.kt
git commit -m "feat(desktop-updates): add Download in the background switch"
```

---

### Task 4: Toolbar chip, Ready banner, start the timer

**Files:**
- Create: `kmpuiviews/src/jvmMain/kotlin/com/programmersbox/kmpuiviews/updates/UpdateChip.kt`
- Modify: `kmpuiviews/src/jvmMain/kotlin/com/programmersbox/kmpuiviews/tabs/TabToolbar.kt:118` (before the search `IconButton`)
- Modify: `kmpuiviews/src/jvmMain/kotlin/com/programmersbox/kmpuiviews/DesktopUi.kt:548-551`
- Modify: `kmpuiviews/src/jvmMain/kotlin/com/programmersbox/kmpuiviews/updates/UpdateLaunchDialog.kt` (add `BackgroundReadyBanner`)

**Interfaces:**
- Consumes: `DesktopUpdater.state`, `showDialog()`, `backgroundReady`, `startBackgroundChecks()` (Tasks 1–2); `InAppNotifier.success(title, subtitle, icon, action, key, durationMillis, onAction)`; `AppConfig.appName`
- Produces: `@Composable fun UpdateChip(updater: DesktopUpdater = koinInject(), modifier: Modifier = Modifier)`; `@Composable fun BackgroundReadyBanner(updater: DesktopUpdater)`

- [ ] **Step 1: `UpdateChip`**

Renders nothing unless state is `Downloading` or `Ready`. Wrap in `AnimatedVisibility` with scale + fade in/out (default specs). Pill: `Surface(onClick = updater::showDialog, shape = CircleShape, color = primaryContainer)`. Downloading: 16 dp `CircularProgressIndicator(progress = { percent / 100f })` + text `"$version · ${percent.roundToInt()}%"`. Ready: `Icons.Default.RestartAlt` + `Restart to update`. `AnimatedContent` between the two contents. Tooltip not required.

- [ ] **Step 2: Place chip in `TabToolbar`**

`UpdateChip(modifier = Modifier.padding(horizontal = 4.dp))` immediately before the search `IconButton`.

- [ ] **Step 3: `BackgroundReadyBanner` + wire root**

`BackgroundReadyBanner` collects `updater.backgroundReady` in a `LaunchedEffect(Unit)` and calls `notifier.success(title = "$appName $version is ready", subtitle = "Downloaded in the background", icon = Icons.Default.RestartAlt, action = "Restart", key = "background-update", onAction = { updater.showDialog() })`. Note: `showDialog()` while Ready shows the existing "Restart to update" dialog. In `DesktopUi.kt` main-window root (next to `UpdateLaunchDialog(updater)`): add `BackgroundReadyBanner(updater)` and `LaunchedEffect(Unit) { updater.startBackgroundChecks() }` (only here, not in torn-out windows).

- [ ] **Step 4: Build and run tests**

Run: `./gradlew :mangaworld:desktop:compileKotlinJvm :kmpuiviews:jvmTest --tests "com.programmersbox.kmpuiviews.updates.*"`
Expected: BUILD SUCCESSFUL, tests PASS.

- [ ] **Step 5: Commit**

```bash
git add kmpuiviews/src/jvmMain/kotlin/com/programmersbox/kmpuiviews/updates kmpuiviews/src/jvmMain/kotlin/com/programmersbox/kmpuiviews/tabs/TabToolbar.kt kmpuiviews/src/jvmMain/kotlin/com/programmersbox/kmpuiviews/DesktopUi.kt
git commit -m "feat(desktop-updates): toolbar update chip and ready banner"
```

---

### Task 5: Hand check on desktop

Updates are `Unsupported` under `./gradlew run`, so the real flow can't run there. Verify what can be seen:

- [ ] **Step 1:** `./gradlew :mangaworld:desktop:run` → Settings › Updates shows 5 rows; "Download in the background" is disabled (Unsupported) and indented under "Check automatically".
- [ ] **Step 2:** Temporarily point the Koin `UpdaterEngine` at a local fake (uncommitted) that returns `Available("99.0.0")` and emits progress over ~10 s, `isSupported = true`, interval 30 s. Turn the switch on, relaunch: chip shows ring + percent, then `Restart to update`; banner shows once in the main window only (open a torn-out window to check); clicking chip opens Downloading dialog, then Restart dialog. Revert the fake.
- [ ] **Step 3:** Run full module tests: `./gradlew :kmpuiviews:jvmTest` → PASS. Report anything not verified (real GitHub download, actual install) as unverified.
