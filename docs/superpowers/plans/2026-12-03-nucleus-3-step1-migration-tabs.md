# Nucleus 3 Step 1: Migration + Native Tabs Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Run the three desktop apps on Nucleus 3.0.1 / CMP 1.13.0 with every AWT window replaced by Nucleus (Tao) windows, and the custom tab windowing replaced by Nucleus `TabWindows`, browser-style (no main window).

**Architecture:** `desktopSetup` switches from Compose `application {}` to `nucleusApplication(args) {}`. `TabsController` stays the owner of tab state; a new `TabWorkspaceBridge` mirrors it into a Nucleus `TabWorkspace` and mirrors Nucleus moves/closes/tear-offs back. `Tab {}` bodies are empty slots; each window's real content (selected tab + the background-run tab) is hosted in `windowBodyWrapper`, so background playback keeps working. Tray toasts move from `TrayState` to a `DesktopNotifier` backed by Nucleus `NotificationManager`.

**Tech Stack:** Kotlin 2.4.21, Compose Multiplatform 1.13.0, Nucleus 3.0.1 (`nucleus-application`, `window-runtime`, `window-material3`, `tray`, `menu-macos`, `notification-common`), FileKit, Koin, kotlin.test / compose ui-test on JVM.

**Spec:** `docs/superpowers/specs/2026-12-03-nucleus-3-design.md` (Step 1). Mockup: `docs/superpowers/specs/2026-12-03-nucleus-3-mockup.html`.

## Global Constraints

- `nucleusSystem = "3.0.1"` in `gradle/desktop.versions.toml`; `compose-multiplatform = "1.13.0"` in `gradle/libs.versions.toml`.
- No `decorated-window-jni`, `-awt`, `-jbr`, `-tao` artifacts remain; `decorated-window-material3` → `nucleus.window-material3`.
- Opt-in `dev.nucleusframework.window.ExperimentalNucleusApi` for `kmpuiviews` JVM compilation.
- No `androidx.compose.ui.window.application`, `Window`, `Tray`, `TrayState`, `MenuBar`, `LocalAwtWindow`, `ComposeWindow`, `JFileChooser` left in desktop/jvmMain code (AWT clipboard, `ImageIO`, `BufferedImage`, `Desktop.browse` stay).
- Browser-style windows: no `isMain`; every window has its own pinned Home tab at index 0; Home cannot be closed; closing a window closes only its tabs; app quits on last window closed or ⌘Q/Dock Quit; confirm-quit (3+ tabs) counts all windows.
- Background playback in a non-selected tab must keep working.
- Removed settings: Tab position Top/Side, tear-out motion styles, "Drag tabs out into windows" (3.0.1 `TabWorkspace`/`TabStrip` has no tear-off veto; verified in sources).
- Android and iOS behaviour unchanged.
- Run `CI=true ./gradlew ciModuleGraph` and commit `ci/module-graph.json` if module deps change.
- Device/run checks: macOS only; Windows/Linux listed as unverified in the PR.

## Review Focus

1. Closing a torn-off window while its tab is playing video: the mini player/playback must not resurrect a tab in a dead window; the tab goes to closed-tabs and playback stops. → test in Task 5.
2. Dragging the Home tab: Home must not be closable, and a window must never end up without Home at index 0. → test in Task 5.
3. ⌘Q with a confirm-quit dialog open, then Cancel: app keeps running and no window is half-closed (3.0 calls `onCloseRequest` on every window). → test in Task 7.
4. Relaunch after a crash with 3 windows: restore must not create duplicate Home tabs or empty windows. → test in Task 7.
5. Notifications fired from background threads (downloads, export, subtitle gen) after the move off the EDT: must not throw and must show. → test in Task 2.

## File map

| File | Responsibility |
|---|---|
| `gradle/desktop.versions.toml`, `gradle/libs.versions.toml`, `kmpuiviews/build.gradle.kts`, `{mangaworld,animeworld,novelworld}/desktop/build.gradle.kts` | versions, artifacts, opt-in, dead `--add-opens` |
| `kmpuiviews/.../DesktopUi.kt` | `desktopSetup` on `nucleusApplication`; remove `ApplicationScope.BaseDesktopUi`; tray via Nucleus `Tray` |
| Create `kmpuiviews/.../notify/DesktopNotifier.kt` | `DesktopNotifier` interface + `NucleusDesktopNotifier` |
| Create `kmpuiviews/.../tabs/TabWorkspaceBridge.kt` | sync `TabsController` ⇄ `TabWorkspace` |
| Create `kmpuiviews/.../tabs/NucleusTabWindows.kt` | `TabWindows` call, strip, title bar, body host |
| `kmpuiviews/.../tabs/TabsController.kt`, `TabModels.kt` | drop `isMain`, per-window Home, group id mapping |
| `kmpuiviews/.../tabs/TabSessionRestore.kt`, `TabSession.kt` | restore all windows + layout snapshot |
| Delete `DesktopTabWindows.kt`, `tabs/BrowserWindow.kt`, `tabs/TearOut.kt`, `tabs/TabDrag.kt`, `tabs/TabWindows.kt` (drop math), `tabs/TabStrip.kt` (`SideTabColumn`), `tabs/TabSessionEffects.kt` | replaced |
| `motion/QuitOverlayWindow.kt` | Nucleus transparent `Window` |
| `presentation/quickactions/QuickActionsDesktop.kt` | `NativeMenuBar` on macOS |
| `animeworld/shared/.../videoplayer/DesktopPlayerScreen.kt`, `DesktopPlayerSettings.kt`, `mangaworld/shared/.../reader/ReaderKeys.jvm.kt` | full-screen via `LocalNucleusWindow` |
| `animeworld/shared/.../subtitlegen/GeneratedSubtitlesSettings.jvm.kt`, `videoexport/VideoExportScreen.kt` | FileKit pickers |

---

### Task 1: Version bump and app entry on `nucleusApplication`

**Files:**
- Modify: `gradle/desktop.versions.toml`, `gradle/libs.versions.toml`, `kmpuiviews/build.gradle.kts:221-234`, three `desktop/build.gradle.kts`
- Modify: `kmpuiviews/src/jvmMain/kotlin/com/programmersbox/kmpuiviews/DesktopUi.kt` (`desktopSetup` ~L203-255, `BaseDesktopUi` ~L296-331, `OtakuDecoratedWindow` ~L687)

**Interfaces:**
- Produces: `desktopSetup(...)` signature unchanged; internally `nucleusApplication(args, enableSingleInstance = <current behaviour>) { NucleusApplicationScope.BaseDesktopUi(...) }`. `OtakuDecoratedWindow` becomes `NucleusApplicationScope.OtakuDecoratedWindow(...)` (same params) or reads `LocalNucleusApplicationScope.current`.

- [ ] **Step 1:** Bump `nucleusSystem` to `3.0.1`, `compose-multiplatform` to `1.13.0`. Replace catalog entry `nucleus-decorated-window-material3` with `nucleus-window-material3 = { module = "dev.nucleusframework:nucleus.window-material3", ... }`; delete `nucleus-decorated-window-jni`; add `nucleus-tray`, `nucleus-menu-macos` entries (same version ref). Update `kmpuiviews/build.gradle.kts` jvmMain deps accordingly.
- [ ] **Step 2:** Add `optIn.add("dev.nucleusframework.window.ExperimentalNucleusApi")` to `kmpuiviews` JVM compiler options.
- [ ] **Step 3:** Replace `application(exitProcessOnExit = false) {}` in `desktopSetup` with `nucleusApplication(args, exitProcessOnExit-equivalent) {}` (check the param name in `NucleusApplication.kt`; we hold the OS quit via `PendingQuitReply`, so the JVM must not `exitProcess` before `releaseAfter`). Delete `ApplicationScope.BaseDesktopUi`. Leave `FileKit.init` to Nucleus; delete our explicit call if present.
- [ ] **Step 4:** Make `OtakuDecoratedWindow` call the scope-receiver `DecoratedWindow`. Import window state from `dev.nucleusframework.window.tao.v2`; `CenteredOnScreen` → `CenteredInScreenBounds`.
- [ ] **Step 5:** Run `./gradlew :kmpuiviews:compileKotlinJvm`. Expected: remaining errors only in files owned by Tasks 2-6 (tray/notifications, tab windows, quit overlay, menu bar, full-screen, pickers). Record the list in the commit message body.
- [ ] **Step 6:** Commit `build: bump Nucleus 3.0.1 and CMP 1.13.0, app entry on nucleusApplication`.

### Task 2: `DesktopNotifier` replaces `TrayState`; Nucleus tray icon

**Files:**
- Create: `kmpuiviews/src/jvmMain/kotlin/com/programmersbox/kmpuiviews/notify/DesktopNotifier.kt`
- Modify: `di/AppModule.jvm.kt`, `DesktopUi.kt` (tray), `sharedcomponents/.../qrcode/QrCodeRepository.jvm.kt`, `mangaworld/shared/.../downloads/MangaDownloadManager.jvm.kt`, `animeworld/shared/.../downloads/AnimeDownloadManager.kt`, `.../videoexport/VideoExportManager.kt`, `.../subtitlegen/DesktopSubtitleGenerator.kt`, `animeworld/desktop/.../GenericAnimeDesktop.kt`
- Test: `kmpuiviews/src/jvmTest/kotlin/com/programmersbox/kmpuiviews/notify/DesktopNotifierTest.kt`; update `animeworld/desktop/src/jvmTest/.../GenericAnimeDesktopTest.kt`

**Interfaces:**
- Produces:
  ```kotlin
  enum class DesktopNotificationType { Info, Warning, Error }
  fun interface DesktopNotifier { fun notify(title: String, message: String = "", type: DesktopNotificationType = DesktopNotificationType.Info) }
  class NucleusDesktopNotifier(private val send: (title: String, message: String) -> Unit = { t, m -> notification(t, m).send() }) : DesktopNotifier
  ```
  Koin: `single<DesktopNotifier> { NucleusDesktopNotifier() }` replacing the `TrayState` single. `sharedcomponents` depends on the interface: if `sharedcomponents` cannot see `kmpuiviews`, put `DesktopNotifier` in `sharedcomponents/src/jvmMain` and have `kmpuiviews` use it from there (check module direction first).

- [ ] **Step 1: Write failing tests**
  - `notify forwards title and message` – fake `send` records `("Url Copied!", "")`.
  - `notify from a background thread does not throw` – call from `Dispatchers.IO` and `thread {}`; assert recorded once each.
  - `notify swallows a send failure` – `send` throws `IllegalStateException`; `notify` returns normally (a toast must never crash a download).
- [ ] **Step 2:** Run `./gradlew :kmpuiviews:jvmTest --tests "*DesktopNotifierTest"` → FAIL (unresolved).
- [ ] **Step 3:** Implement; `type` is dropped on send (Nucleus has no type), kept in the API so callers are mechanical.
- [ ] **Step 4:** Replace every `trayState.sendNotification(Notification(title, message, type))` with `notifier.notify(title, message, type)`; swap constructor/Koin injections. Tray icon: in `NucleusApplicationScope.BaseDesktopUi`, `dev.nucleusframework.tray.Tray(icon = painterLogo(), tooltip = appName, menuContent = null)`.
- [ ] **Step 5:** Update `GenericAnimeDesktopTest` to inject a recording `DesktopNotifier`.
- [ ] **Step 6:** Run `./gradlew :kmpuiviews:jvmTest --tests "*DesktopNotifierTest" :animeworld:desktop:jvmTest` → PASS.
- [ ] **Step 7:** Commit `refactor(desktop): DesktopNotifier on Nucleus notifications, Nucleus tray`.

### Task 3: Full-screen, dialog and file pickers off AWT

**Files:**
- Modify: `animeworld/shared/src/jvmMain/.../videoplayer/DesktopPlayerScreen.kt`, `DesktopPlayerSettings.kt`, `mangaworld/shared/src/jvmMain/.../reader/ReaderKeys.jvm.kt`, `animeworld/shared/src/jvmMain/.../subtitlegen/GeneratedSubtitlesSettings.jvm.kt`, `.../videoexport/VideoExportScreen.kt`

**Interfaces:**
- Consumes: `LocalNucleusWindow` (`dev.nucleusframework.application`).
- Produces: nothing new; existing composables keep signatures.

- [ ] **Step 1:** Replace `LocalAwtWindow.current as? ComposeWindow` + `WindowPlacement.Fullscreen` with the Nucleus window's state/placement API (read `NucleusWindow.kt` for the full-screen toggle). Keep the existing keyboard shortcuts.
- [ ] **Step 2:** Player `Dialog`/`DialogProperties`: replace with Nucleus `DecoratedDialog` if it is a real window, else a Compose overlay with the same content.
- [ ] **Step 3:** Replace the three `JFileChooser`s with FileKit: ffmpeg binary → `FileKit.openFilePicker(...)`; output dir → `FileKit.openDirectoryPicker(...)`; subtitles model/binary → `openFilePicker`. Return types stay `File?` via `PlatformFile.file`.
- [ ] **Step 4:** Trackpad events: grep `PointerEventType.Scroll` / `onPointerEvent(Scroll)` handlers in reader and player zoom code; make each also handle Nucleus `Pan*` events (or `Modifier.transformable` for pinch `Scale*`), so pinch zoom and two-finger scroll keep working.
- [ ] **Step 5:** Run `./gradlew :animeworld:shared:jvmTest :mangaworld:shared:jvmTest` → PASS (existing tests).
- [ ] **Step 6:** Commit `refactor(desktop): full-screen, dialog, pickers and trackpad events on Nucleus`.

### Task 4: Quit overlay window and macOS menu bar

**Files:**
- Modify: `kmpuiviews/.../motion/QuitOverlayWindow.kt`, `kmpuiviews/.../presentation/quickactions/QuickActionsDesktop.kt`, `DesktopUi.kt` (`useScreenMenuBarOnMac` removal)
- Test: existing `motion/QuitControllerTest.kt`, `motion/WindowPictureTest.kt`

**Interfaces:**
- Produces: `NucleusApplicationScope.QuitOverlayWindow(...)` (same params as today); `QuickActionsMenuBar()` no longer a `FrameWindowScope` extension — called once at app scope.

- [ ] **Step 1:** `QuitOverlayWindow` → `NucleusApplicationScope.Window(undecorated = true, transparent = true, focusable = false, alwaysOnTop = true, ...)`. If `WindowPicture` captures via AWT `Robot`/window peers, check it still works without AWT windows; if capture is impossible, make the quit run fall back to the Fade style and log once. Write that decision in the commit body.
- [ ] **Step 2:** `QuickActionsMenuBar` → `NativeMenuBar { menu(menuTitle) { ... } }` from `menu-macos`, same items and shortcuts as today. On Windows/Linux no menu bar is shown (Ctrl+K and the title-bar shortcuts button stay). Delete `useScreenMenuBarOnMac`.
- [ ] **Step 3:** Run `./gradlew :kmpuiviews:jvmTest --tests "*QuitControllerTest" --tests "*WindowPictureTest" --tests "*QuickActions*"` → PASS.
- [ ] **Step 4:** Commit `refactor(desktop): quit overlay and menu bar on Nucleus`.

### Task 5: `TabWorkspaceBridge` + browser-style controller

**Files:**
- Create: `kmpuiviews/src/jvmMain/kotlin/com/programmersbox/kmpuiviews/tabs/TabWorkspaceBridge.kt`
- Modify: `tabs/TabsController.kt`, `tabs/TabModels.kt` (remove `isMain`), every `isMain` reader (16 sites)
- Test: `kmpuiviews/src/jvmTest/.../tabs/TabWorkspaceBridgeTest.kt`; update `TabsControllerTest.kt`, `TabWindowsTest.kt`

**Interfaces:**
- Consumes: `TabsController` (`windows`, `open`, `activate`, `close`, `events`), Nucleus `TabWorkspace` (`tabs`, `groups`, `select`, `close`, `move`, `tearOff`, `constrainIndex`, `groupOf`).
- Produces:
  ```kotlin
  fun TabId.key(): String            // "t<v>"
  fun WindowId.key(): String         // "w<v>"
  class TabWorkspaceBridge(val controller: TabsController, val workspace: TabWorkspace) {
      fun pushToWorkspace()                       // controller -> workspace (select, order)
      fun onWorkspaceChanged()                    // workspace -> controller (moves, closes, new groups)
      fun windowFor(group: TabWindowGroup): BrowserWindowState?
  }
  fun TabsController.ensureHome(window: WindowId)  // pinned Home at index 0 if missing
  ```
  `BrowserWindowState(id, first, bounds)` — `isMain` parameter removed.

- [ ] **Step 1: Write failing tests** (`TabWorkspaceBridgeTest`, using a real `TabWorkspace()` with no windows)
  - `new window from tear-off gets a Home tab at index 0`
  - `Home stays first after reorder` – `workspace.reorder(home, 2)` → home index 0 (via `constrainIndex`)
  - `closing Home in workspace is refused` – after `onWorkspaceChanged`, Home is re-declared and still at index 0
  - `tab moved to another group mirrors into controller` – controller window of tab == target group's window; emits `TabEvent.Moved`
  - `closing last non-Home tab of a window closes the window and records tabs in recentlyClosed`
  - `closing a window whose background tab is playing stops background run` – `playing=true` tab in that window → after close, `backgroundRun` has no entry for that window and tab is in `recentlyClosed` (Review Focus 1)
  - `no window is ever left without Home` – randomised 50-step sequence of reorder/move/close on a 3-window workspace; invariant checked each step (Review Focus 2)
- [ ] **Step 2:** Run `./gradlew :kmpuiviews:jvmTest --tests "*TabWorkspaceBridgeTest"` → FAIL.
- [ ] **Step 3:** Implement the bridge. Controller is source of truth for tab existence and history; workspace is source of truth for placement and order after a drag. Remove `isMain` and replace its branches: Home/sidebar per window; `DesktopAppOnce` hoisted to app scope (Task 6); quit decided by Task 7.
- [ ] **Step 4:** Update `TabsControllerTest`/`TabWindowsTest` for removed `isMain` and drop-target math (delete tests of deleted functions only).
- [ ] **Step 5:** Run `./gradlew :kmpuiviews:jvmTest --tests "*tabs*"` → PASS.
- [ ] **Step 6:** Commit `feat(desktop-tabs): TabWorkspace bridge, browser-style windows`.

### Task 6: Render windows with Nucleus `TabWindows`; delete custom windowing

**Files:**
- Create: `kmpuiviews/src/jvmMain/kotlin/com/programmersbox/kmpuiviews/tabs/NucleusTabWindows.kt`
- Modify: `DesktopUi.kt` (`InternalDesktopUi`), `tabs/TabChip.kt` (`TabFace`/`TabIcon` reused as `tabLeading`/`tabTrailing`), `tabs/TabsSettings.kt`, `tabs/TabsSettingsRows.kt`, `tabs/TabPrefs.kt`, `tabs/DesktopTabActions.kt` ("Open in new window" → `workspace.tearOff`)
- Delete: `DesktopTabWindows.kt`, `tabs/BrowserWindow.kt`, `tabs/TearOut.kt`, `tabs/TabDrag.kt`, `tabs/TabSessionEffects.kt`, drop-target code in `tabs/TabWindows.kt`, `SideTabColumn` in `tabs/TabStrip.kt`
- Test: `kmpuiviews/src/jvmTest/.../tabs/TabWindowBodyTest.kt`; delete `TabChipPointerTest` cases tied to custom drag; update `TabPrefsTest`

**Interfaces:**
- Consumes: Task 5 bridge; `TabStrip(hoverPreview, tabLeading, tabTrailing, trailing)`; `TabHoverPreviewCard(subtitle = …)`; `workspace.captureThumbnail(id)`.
- Produces:
  ```kotlin
  @Composable fun NucleusApplicationScope.OtakuTabWindows(bridge: TabWorkspaceBridge, appColors: ColorScheme?, onLastWindowClosed: () -> Unit)
  @Composable internal fun WindowBody(window: BrowserWindowState, controller: TabsController) // selected + background-run tab
  ```

- [ ] **Step 1: Write failing tests** (`TabWindowBodyTest`, compose ui-test)
  - `background-run tab stays composed when another tab is selected` – a tab whose content increments a counter in `DisposableEffect`; select another tab; counter shows no dispose.
  - `only the selected tab is visible` – background tab node exists but is not displayed.
- [ ] **Step 2:** Run → FAIL.
- [ ] **Step 3:** Implement `OtakuTabWindows`: `rememberTabWorkspace(captureThumbnails = true)`; theme + `LocalTitleBarStyle` around `TabWindows`; `strip = { TabStrip(hoverPreview = TabHoverPreview { TabHoverPreviewCard(subtitle = { Text(<source · current route label>) }) }, tabLeading = { TabIcon(...) }, tabTrailing = { playing indicator }, trailing = { new-tab + }) }`; `windowBodyWrapper = { body -> body(); WindowBody(bridge.windowFor(group), controller) }`; declare `Tab(workspace, id = tab.id.key(), title = label, group = window.id.key()) {}` for every controller tab at app scope. Call `captureThumbnail` on navigation settle and on deselect. Keep toolbar row, notes panel, mini player overlay, shortcuts (`windowTabShortcut` logic) inside the body. Hoist `DesktopAppOnce` to app scope (once, not per window).
- [ ] **Step 4:** Remove settings rows and prefs for tab position, tear-out style, tear-out enable (`tabPositionPref`, `tabsTearOutPref`, tear-out style prefs); keep stored keys ignored. Update `TabPrefsTest`.
- [ ] **Step 5:** Delete replaced files; fix imports.
- [ ] **Step 6:** Run `./gradlew :kmpuiviews:jvmTest` → PASS.
- [ ] **Step 7:** Commit `feat(desktop-tabs): Nucleus TabWindows with hover previews; remove custom windowing`.

### Task 7: Quit semantics and session restore across windows

**Files:**
- Modify: `DesktopUi.kt` (quit wiring), `tabs/TabWindows.kt` (`shouldConfirmQuit`), `motion/` quit host, `tabs/TabSessionRestore.kt`, `tabs/TabSession.kt`
- Test: `tabs/TabSessionTest.kt`, `motion/QuitControllerTest.kt`, create `tabs/QuitFlowTest.kt`

**Interfaces:**
- Consumes: `NucleusApplicationScope.isQuitting`, `TabWorkspace.snapshot(): TabLayoutSnapshot`, `restore(TabLayoutSnapshot)`.
- Produces: `fun shouldConfirmQuit(tabCount: Int, enabled: Boolean): Boolean` (unchanged rule, `tabCount` = all windows); session file gains `layout: TabLayoutSnapshot?` (serialized via our own `@Serializable` mirror since Nucleus types aren't `@Serializable`).

- [ ] **Step 1: Write failing tests**
  - `QuitFlowTest`: `closing a non-last window does not quit`; `last window closed requests quit`; `quit with 3 tabs across 2 windows asks to confirm`; `cancel on confirm keeps all windows and tabs` (Review Focus 3).
  - `TabSessionTest`: `restores three windows each with one Home`; `restore drops empty windows` ; `restore after a crash never duplicates Home` (Review Focus 4); `old session file without layout still restores into one window`.
- [ ] **Step 2:** Run → FAIL.
- [ ] **Step 3:** Implement: `onLastWindowClosed` → `quitController.requestQuit(QuitSource.WindowClose)`; window `onCloseRequest` while `isQuitting` → defer to the quit flow, else close that group's tabs. Save `workspace.snapshot()` mirror with the session; on launch restore controller tabs first, then `workspace.restore`.
- [ ] **Step 4:** Run `./gradlew :kmpuiviews:jvmTest` → PASS.
- [ ] **Step 5:** Commit `feat(desktop-tabs): browser-style quit and multi-window restore`.

### Task 8: Build cleanup, module graph, hand verification

**Files:**
- Modify: three `desktop/build.gradle.kts` (`--add-opens` lines no longer needed), `.github/workflows/*` (drop `actions/setup-node` if only for packaging; cache `~/.gradle/nucleus/nodejs`), `ci/module-graph.json`

- [ ] **Step 1:** Remove `--add-opens java.desktop/...` args no code needs (grep for `sun.awt`, `sun.lwawt` users first).
- [ ] **Step 2:** `CI=true ./gradlew ciModuleGraph`; commit JSON if changed.
- [ ] **Step 3:** Run `./gradlew :kmpuiviews:jvmTest :mangaworld:desktop:jvmTest :animeworld:desktop:jvmTest :novelworld:desktop:jvmTest` → PASS; `./gradlew :mangaworld:desktop:packageDmg` (or current mac package task) → BUILD SUCCESSFUL.
- [ ] **Step 4:** macOS hand-run each app (`./gradlew :<app>:desktop:run`), checklist from spec §1e: tabs open/hover card/reorder/tear-off/merge, Home first in every window, close non-last window, close last window quits, ⌘Q confirm + cancel, relaunch restores windows, tray icon, a download toast, ⌘K + Actions menu, player full-screen + pinch zoom + two-finger scroll, reader full-screen + pinch, FileKit pickers, quit animation, background playback in non-selected tab.
- [ ] **Step 5:** Commit `build(desktop): drop AWT add-opens, regen module graph`; open PR noting Windows/Linux unverified and removed settings.
