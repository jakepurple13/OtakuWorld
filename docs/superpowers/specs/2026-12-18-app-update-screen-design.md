# App update screen (Android) — design

Date: 2026-12-18
Mockup: `docs/mockups/app-update-flow.html` (artifact TQWYGXHcuxFrKXMvMR34xd), proposal **A**.

## Why

When MangaWorld, AnimeWorld or NovelWorld has a new release, the app tells people badly and cannot finish
the job:

- `AppCheckWorker` posts a notification that opens nothing.
- The Settings nav item gets a dot, and About shows an "Update available" row that opens an `AlertDialog`
  whose **Update** button only closes the dialog. MoreInfo has the same dialog.
- Nothing in the UI calls `MoreInfoViewModel.update()`, so the app never downloads its own update.
- `MoreInfoScreen` is unreachable (nothing calls `navActions.moreInfo()`); About replaced it in #2764.

Goal: one Update screen that shows what changed and takes people from "there is an update" to "installed",
including the permission steps, and a short "what's new" after the restart.

## Goals

- A new **Update screen** (`Screen.AppUpdate`) that shows the old → new version, size, release date,
  a "Before installing" checklist, and release notes, and drives download and install.
- Every download/install state shown on that screen: idle, downloading (percent + MB), download failed,
  permission required, waiting for confirmation, installing, cancelled (APK kept), install error.
- "Before installing" checklist with three rows:
  - **Install from <app>**: `canRequestPackageInstalls()`. "Allow" opens
    `Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES` for our package. Re-checked on `ON_RESUME`.
  - **Update alerts**: whether notifications (app + `NotificationChannels.AppUpdate`) are on. "Turn on"
    requests `POST_NOTIFICATIONS` on API 33+, or opens the channel settings when the permission is
    granted but the channel is off.
  - **Storage**: bytes needed vs free in the download directory. Shows a check when there is room, a
    warning when not (download still allowed to try).
- Entry points:
  - `AppCheckWorker` notification: tapping it opens the Update screen; a **Download** action opens the
    Update screen and starts the download.
  - A tonal "Update available · old → new" card pinned at the top of Settings while an update is
    available and not snoozed or skipped.
  - The About "Update available" row opens the Update screen (no dialog).
  - An always-visible About row **Check for updates**, which opens the Update screen (this replaces
    MoreInfo's tap-the-version check, the only MoreInfo feature not available elsewhere).
- Update screen top bar **refresh** re-runs the update check. With no newer version the screen shows an
  "You're up to date · <version> · checked <time>" state.
- **Remind me later** and **Skip <version>** on the idle screen.
- After the update is installed and the app relaunches on a higher `versionCode`, a one-time
  **What's new** screen ("You're on <version>") with the highlights, confetti burst, and "Got it".
- Delete `MoreInfoScreen`, `MoreInfoViewModel`, `Screen.MoreInfoSettings`, its nav entries, the
  `moreInfo()` nav action, and its desktop tab key.

## Non-goals

- Desktop. Desktop has its own updater (Nucleus, background download setting). On desktop the Settings
  card is not shown, and the About rows keep today's behaviour minus the dialog (see Decisions).
- Background auto-download (proposal C) and the launch banner / download pill (proposal B).
- AnimeWorld TV (`animeworldtv`), which has its own preference-based updater.
- Changing `update.json` format or the release pipeline.

## Anti-goals

- The Update button doing nothing, or the download stopping when people leave the screen.
- Losing a finished download because the system install prompt was cancelled.
- Nagging: no repeated notifications for a skipped version; the What's new screen shows once.

## Constraints

- KMP layout: screen + ViewModel in `:kmpuiviews:feature:releasenotes` (`presentation/releasenotes/update/`),
  NavKey in core `Screen.kt`, nav entry + DI in `:kmpuiviews:shell`. Android-only pieces (permission
  checks, storage, notification state) go behind a small interface in core with an Android `actual`
  and a JVM/iOS no-op.
- Reuse the existing WorkManager download path (`DownloadAndInstallWorker` / `InstallWorker`) and the
  `DownloadAndInstallStatus` states, so download **and** install keep running when people leave the
  screen. `PackageInstallReceiver` already keeps the APK on `STATUS_FAILURE_ABORTED`, so "Install"
  after a cancel reuses the file in `cacheDir`.
- Known gaps in today's path that this work fixes (found in review):
  - `DownloadStateInterface.install(url)` returns a cold Flow; if a ViewModel collects it and the screen
    closes, `DownloadAndInstaller.install`'s `finally` abandons the session and deletes the APK. So
    install-only runs (after a cancel, or after the permission is granted) go through a WorkManager
    `InstallWorker` request, not a ViewModel-collected flow.
  - `listToDownloads` reads the URL from WorkInfo progress, which WorkManager clears when work ends, so
    terminal statuses (Installed, Cancelled, Error, PermissionRequired) are lost.
  - A WorkManager cancel shows as `Error(UNKNOWN)`, not Cancelled.
  - `Downloading` carries only a fraction; there are no byte counts.
- Release notes come from `ReleaseNotesRepository` (CHANGELOG.md, PR #2802). Show versions newer than the
  installed one up to the offered one; filter entries to this app (`ChangelogApp.Shared` + this app) and
  platform (`All` + `Android`); group by `ChangeKind`. Several versions behind: one collapsible group per
  version, newest expanded.
- Motion per the mockup, and `Modifier.animateItem()` on every lazy item.
- Compose resources are owned by `:kmpuiviews` (`Res`); new strings go there.

## Approaches considered

- **A. Dedicated Update page** (picked): Settings card + notification → full screen; button morphs into
  progress; permissions and states live on the page. One place for everything; readable notes.
- **B. Banner → sheet → background pill**: seen without visiting Settings, never blocks reading, but a
  banner each launch can nag and the pill competes with other bottom bar additions.
- **C. Quiet Wi-Fi download, "ready to install"**: fastest install, but uses data and storage
  unprompted and is a bigger behaviour change.

The user picked A and asked that permissions and install states be part of the Update page.

## Design

### Screen layout (top to bottom)

1. Top bar: back, title "Update", refresh (check for updates; spinner while checking).
2. Hero: `old` (struck through) → **new** version; chips: release date (from changelog, hidden if
   unknown), size (hidden if unknown), "N releases behind" when > 1, "Checked <relative time>".
3. "Before installing" list: install permission, update alerts, storage rows.
4. "What's new": grouped notes. If notes are not available for the offered version: a line
   "Release notes aren't available yet" plus "Open release on GitHub".
5. Footer list: "Open release on GitHub", "All release notes" (existing release notes screen).
6. Bottom dock (gradient over content), driven by state:
   - Idle: primary "Download and install · <size>"; text buttons "Remind me later", "Skip <version>".
   - Downloading: progress bar with percent and "x / y MB"; "Cancel".
   - Download failed: error bar with reason; "Retry", "Open on GitHub".
   - Permission required (downloaded, permission off): "Allow installs to finish"; the permission row is
     highlighted. Returning with permission granted starts the install automatically.
   - Waiting for confirmation: "Waiting for confirmation" (system dialog on top).
   - Installing: indeterminate bar, "Installing… the app will restart".
   - Cancelled: "Install · already downloaded" + note that the file is kept.
   - Install error: reason text from `InstallErrorReason`; "Retry", "Open on GitHub".
   - Up to date: no dock button; hero says "You're up to date".

### State

**Status source.** A Koin-single `AppUpdateStatusStore` in core (`StateFlow<DownloadAndInstallStatus?>`
for the app-update URL) is written by the download/install workers when the work's URL is the
app-update URL, and keeps the last status after the work ends. On screen open the ViewModel also
checks whether the APK file is already in `cacheDir`, so after process death a downloaded-but-not-
installed update shows "Install · already downloaded". When the person taps Cancel during download
the ViewModel cancels the work and returns to Idle itself, ignoring the resulting `Error(UNKNOWN)`.
"x / y MB" = fraction × the `HEAD` `Content-Length`; with no size known, only the percent is shown.

`AppUpdateViewModel` exposes one `AppUpdateUiState`:
installed version, offered `AppUpdate.AppUpdates?`, checking flag + last-checked time, notes
(per version, grouped), size bytes?, checklist (`installAllowed`, `alertsOn`, `freeBytes`), and a
`phase` mapped from the `downloadList` entry for this URL (`DownloadAndInstallStatus` → phase), plus
"downloaded file present" for the cancelled case.

The URL is `offer.downloadUrl(genericInfo.apkString)` (same as today).

### Snooze, skip, last-seen version

Stored in DataStore (`datastore` module):
- `skippedUpdateVersion: String` — card, badge and notification are suppressed for exactly that version;
  a newer version clears it. The Update screen still opens from About and shows a "Skipped" chip with
  "Undo".
- `updateSnoozedUntil: Long` — "Remind me later" hides card and badge (not the About row) for 3 days.
  The worker does not notify while snoozed.
- `lastSeenVersionCode: Long` — on launch, if stored < current and stored is set, open What's new once,
  then store current. On a fresh install (unset) just store current.

`updateCheck()` (the nav badge, shared with desktop's `TabToolbar`) and the Settings card both respect
skip + snooze. The rule lives in shared code; on desktop nothing ever sets skip or snooze, so the
desktop badge behaves as today.

### Notification

`AppCheckWorker`: same check, now skipped when snoozed or the version is skipped; content intent opens
`Screen.AppUpdate`; action "Download" opens it with a start-download flag. Uses the existing deep-link routing
(`BaseMainActivity.handleDeepLink` + `DeepLinks`).

### MoreInfo removal

Delete `MoreInfoScreen.kt`, `MoreInfoViewModel.kt`, `MoreInfoViewModelTest.kt`; remove
`Screen.MoreInfoSettings`, `NavigationActions.moreInfo()` and its implementations/fakes, entries in
`kmpuiviews/shell/.../Nav3Graph.kt` and `UIViews/.../Nav3Graph.kt`, `TabKeys.kt` (+ `TabKeysTest`), the fake `moreInfo()` in `QuickActionsViewModelTest`, and the
`viewModelOf(::MoreInfoViewModel)` registration. `AboutScreen` drops its unused `infoViewModel` parameter
and its dialog. Regenerate `ci/module-graph.json` only if module dependencies change (not expected).

### Motion (from the mockup)

- Push into Update screen: existing Nav3 shared-axis transition.
- Notes and checklist rows: staggered enter; checklist trailing slot swaps (Allow → check) with
  `AnimatedContent`.
- Dock: `AnimatedContent` + `SizeTransform` between button and `LinearWavyProgressIndicator`;
  indeterminate `LinearWavyProgressIndicator()` while installing.
- What's new: icon springs in (`scaleIn`, bouncy), confetti drawn on a `Canvas` with a ~1.6 s
  `Animatable`; respects reduced motion (no confetti, no spring).

## Decisions made by Claude (check these)

- Android only; on desktop the About "Update available" row opens the existing release notes for that
  version (today's "What's new" target) instead of the broken dialog, and no Settings card is shown.
- Screens live in `:kmpuiviews:feature:releasenotes` (it owns `forApp` and changelog UI; features can't depend on each other), not a new module. Settings/About only navigate.
- Size comes from an HTTP `HEAD` on the APK URL (`Content-Length`); the chip is hidden if it fails.
- "Remind me later" = 3 days.
- Up-to-date state added (not in the mockup) so "Check for updates" always has somewhere to land.
- Install error after confirmation reuses the failed-download layout with the install reason.
- Install-only runs go through WorkManager (`InstallWorker`) so they survive leaving the screen.
- Screen status comes from a new `AppUpdateStatusStore` written by the workers, plus an APK-on-disk
  check; not from `downloadList`.
- Skip/snooze rules live in shared `updateCheck()`; no desktop split needed.

## Testing

- `jvmTest` for `AppUpdateViewModel` with fakes from `:kmpuiviews:testing`: status → phase mapping,
  notes filtering/grouping across several versions, skip/snooze rules, up-to-date state, refresh.
- Pure-function tests for "should show What's new" and "should show card/badge/notify".
- Remove `MoreInfoViewModelTest`; update `TabKeysTest`.
- Build all three Android apps (`assembleNoFirebaseDebug`) and the desktop app.
- Device checks (ask the user first): notification → Update screen; download, permission-off path,
  cancel at the system prompt then reinstall, What's new after relaunch.
