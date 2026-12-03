# Nucleus 3 on desktop: migration, startup, native tabs, share, authentication

Date: 2026-12-03. Scope: the three desktop apps (`mangaworld:desktop`, `animeworld:desktop`,
`novelworld:desktop`) and the JVM source sets they pull in (`kmpuiviews`, `sharedcomponents`,
`mangaworld:shared`, `animeworld:shared`, `novelworld:shared`). Android and iOS are untouched.

Mockup: https://claude.ai/artifact/RSzDRSGRUiB55XXHN2Qaar
(`docs/superpowers/specs/2026-12-03-nucleus-3-mockup.html`).

## Intent

Nucleus (the desktop framework the apps already use for windows, scheduler, updater,
notifications, system info) released 3.0. The user wants to move to it and pick up four of its
new features: native tab windows (with hover previews), a native share sheet, native
authentication, and the startup optimization pack.

## Goals

1. Run all three desktop apps on Nucleus **3.0.1** with Compose Multiplatform **1.13.0** stable.
2. Replace the custom desktop tab windowing with Nucleus `TabWindows` / `Tab` / `TabStrip`.
3. Turn on the `nucleusOptimization` startup pack and show it does not regress cold start.
4. Native share sheet in four places (the "must" spots in the mockup).
5. Replace `ksafe-biometrics` on desktop with Nucleus `authentication`.

## Non-goals

- AOT cache / Project Leyden / GraalVM native image (separate page in Nucleus docs; later).
- Share spots tagged "nice" or "skip" in the mockup: tab right-click "Share link", reader page
  share, exception detail, extensions export, AnimeWorld downloaded video.
- Satellites / dock layout, linked workspaces.
- Any Android or iOS behaviour change. Shared `commonMain` code may change only where an
  `expect`/`actual` signature needs it, and Android/iOS actuals keep their behaviour.

## Anti-goals

- A desktop app that builds but loses windows, tray, notifications, the player's full-screen, or
  the reader's full-screen. Every one of those must work after step 1.
- Authentication that silently passes. If a platform cannot prompt, it must fail closed (deny),
  never open a locked list. This is the bug in ksafe on Linux today.
- Share that silently does nothing. If the sheet is unavailable or throws, fall back to today's
  clipboard + notification behaviour.

## Constraints

- Nucleus 3 removes the `decorated-window-jni` backend we use, and all AWT window backends.
  Everything AWT-window-based must move to Nucleus's Tao windows (see Step 1 inventory).
- Requires Kotlin 2.4.21 (already), CMP 1.13.0 (we are on `1.13.0-beta01`), JDK 17+.
- Tabs, satellites and dock need opt-in `dev.nucleusframework.window.ExperimentalNucleusApi`.
- Configuration cache is on; non-transitive R; module graph must be regenerated
  (`CI=true ./gradlew ciModuleGraph`) if module dependencies change.
- Versions live in `gradle/desktop.versions.toml` (`nucleusSystem = "2.5.18"`) and
  `gradle/libs.versions.toml` (`compose-multiplatform`).
- Only macOS is available for hand-testing. Windows/Linux behaviour is verified by CI build only
  and called out as unverified.

## Approaches considered (tabs vs migration ordering)

- **A. Fold the tab swap into the migration (picked).** Step 1 has to rewrite all tab windowing
  anyway (custom tab windows are AWT `Window`s). Port everything else, and replace tab windowing
  directly with `TabWindows` in the same branch. One rewrite, bigger PR.
- **B. User's original order.** Minimal port of custom tab windows in step 1, replace in step 3.
  Smaller PRs but ~400 lines of window/tear-out code written only to be deleted.

User picked A.

## Work order (user decided)

1. Migration to 3.0.1 **including** native tabs (one branch / PR).
2. Startup optimization.
3. Share sheet.
4. Authentication.

Each step is its own PR off `develop`, merged before the next starts.

---

## Step 1: Migration to Nucleus 3.0.1 + native tabs

### 1a. Build changes

- `nucleusSystem` → `3.0.1`; `compose-multiplatform` → `1.13.0`.
- Remove `nucleus-decorated-window-jni`; rename `nucleus-decorated-window-material3` to the
  `nucleus.window-material3` artifact (packages unchanged). Add `nucleus.window-runtime` if not
  pulled transitively by `nucleus-application`.
- Remove any `strictly`/`force` holding `ui-desktop` below 1.13 (builder: grep).
- Add `optIn.add("dev.nucleusframework.window.ExperimentalNucleusApi")` to the JVM compilations
  that use tabs (`kmpuiviews` at minimum).
- Remove `backend =` from `nucleusApplication` calls if present.
- The `--add-opens java.desktop/sun.awt|sun.lwawt…` jvmArgs in the three desktop build files exist
  for AWT window access. Builder decides whether any are still needed after the port and removes
  the dead ones.
- Node.js: if CI uses `actions/setup-node` only for packaging, remove it and cache
  `~/.gradle/nucleus/nodejs`.

### 1b. AWT window inventory to port

From recon (`grep androidx.compose.ui.window|ComposeWindow|LocalAwtWindow|JFileChooser`):

| Area | Files | Port to |
|---|---|---|
| App entry `application {}` | `kmpuiviews/.../DesktopUi.kt`, three `desktop/.../main.kt` | `nucleusApplication(args) { }` |
| Tab windows, tear-out, browser window, session window state | `DesktopTabWindows.kt`, `tabs/BrowserWindow.kt`, `tabs/TearOut.kt`, `tabs/TabDrag.kt`, `tabs/TabWindows.kt`, `tabs/TabSessionEffects.kt` | Nucleus `TabWindows` (Step 1c) |
| Quit overlay window | `motion/QuitOverlayWindow.kt` | Nucleus `Window` (transparent, undecorated). If Tao cannot do a transparent always-on-top overlay, fall back to the existing "Off/Fade" quit path and record it. |
| Tray + `TrayState.sendNotification` | `DesktopUi.kt`, `di/AppModule.jvm.kt`, `QrCodeRepository.jvm.kt`, `MangaDownloadManager.jvm.kt`, `AnimeDownloadManager.kt`, `VideoExportManager.kt`, `DesktopSubtitleGenerator.kt`, `GenericAnimeDesktop.kt` (+ its test) | Nucleus `tray` module for the icon/menu. For toasts, replace `TrayState` injection with a small `DesktopNotifier` interface backed by `nucleus.notification-common` (already a dependency). Callers stay one-liners. |
| `MenuBar` (Quick actions menu) | `presentation/quickactions/QuickActionsDesktop.kt` | Nucleus `menu-macos` if it covers the menu; otherwise builder picks the 3.0 replacement from docs. Must keep the "Actions" menu and ⌘K. |
| Full-screen via `LocalAwtWindow`/`ComposeWindow` | `DesktopPlayerScreen.kt`, `DesktopPlayerSettings.kt`, `ReaderKeys.jvm.kt` | `LocalNucleusWindow` / window state placement |
| `Dialog` (player) | `DesktopPlayerScreen.kt` | Nucleus `DecoratedDialog`/`Window` dialog equivalent or a Compose overlay; behaviour unchanged |
| `JFileChooser` ×3 | `GeneratedSubtitlesSettings.jvm.kt`, `VideoExportScreen.kt` (2) | FileKit pickers (FileKit already a dependency) |
| Window state imports | all of the above | `dev.nucleusframework.window.tao.v2` (`CenteredOnScreen` → `CenteredInScreenBounds`) |

Untouched: AWT classes without a window (clipboard, `BufferedImage`, `ImageIO`, `Desktop.browse`),
the vlcj player (renders into an `ImageBitmap`, no `SwingPanel`), JVM `-splash` native splash.

Builder must also re-check the 3.0 runtime behaviour list against our code:
- macOS ⌘Q now calls every window's `onCloseRequest`; our quit animation / "confirm quit with 3+
  tabs" (`shouldConfirmQuit`) must still work and must not cancel quit by accident. Use
  `isQuitting`.
- Notification / global-hotkey / media-control callbacks now run on the host UI thread, not the
  EDT. Remove any `SwingUtilities`/EDT assumptions in them.
- Trackpad pinch arrives as `ScaleStart/Change/End` and trackpad scroll as `Pan*`. Reader zoom and
  the player zoom (variant C) must still work with pinch and two-finger scroll.
- `FileKit.init` is now called by `nucleusApplication`; drop our own call if duplicated.
- `stripJreFonts`: we draw only through Compose; leave default unless text breaks.

### 1c. Native tabs

Replace the strip / drag / window layer with Nucleus `TabWindows`. Keep everything that is
per-tab logic.

**Kept (ours):** `TabsController` model and events, per-tab `TabNavigation3Actions` history and the
timeline hold menu, closed-tab stack, sleep, per-tab `ViewModelStoreOwner`, refresh registry,
mini player, notes panel, new-tab page and its settings, home sidebar, tab shortcuts, session
history restore, tab chip look (cover/plain icon, playing indicator, sleeping dim, pinned Home).

**Replaced:** `TabDrag.kt`, `TearOut.kt`, `TabWindows.kt` drop-target math, `BrowserWindow.kt`,
`DesktopTabWindows.kt`, custom window bounds persistence where `workspace.snapshot()/restore()`
covers it.

Design:
- One `TabWorkspace` (`rememberTabWorkspace(captureThumbnails = true)`), `TabWindows` called once
  at application scope with our theme around it (not inside a window).
- `TabsController` becomes the source of truth for which tabs exist; for each tab, declare
  `Tab(workspace, id, title, group)` at application scope. When Nucleus closes a tab, remove it
  from `TabsController` (the "DropClosedTab" pattern) so it is not re-registered.
- Window ↔ group mapping: our `WindowId` maps to Nucleus group id. Moves/tear-offs from Nucleus
  are mirrored into `TabsController` (emit `TabEvent.Moved`).
- Strip: stock `TabStrip` with `tabLeading` = our cover/plain icon, `tabTrailing` = playing
  indicator / close, `trailing` = new-tab "+", `hoverPreview` = `TabHoverPreviewCard` with
  subtitle = source + current chapter/route. Call `captureThumbnail(tabId)` after page content
  settles (on navigation and on tab deselect).
- Background running is kept (builder's call, from the anti-goals): `TabsController.backgroundRun`
  keeps one non-selected tab per window composed so the player and mini player keep playing. If
  `TabWindows` does not keep non-selected `Tab {}` content composed, the builder may host the real
  tab content outside `Tab {}` (e.g. per-window host keyed by tab id) and make `Tab {}` a thin
  slot. Losing background playback is not acceptable.

**Windows and quit: browser-style, every window equal (user decided, option B).**
- There is no main window. Remove `isMain` from `BrowserWindowState` and every branch on it.
- Every window has its own pinned Home tab at index 0 (`workspace.constrainIndex`). A window created
  by tear-off or "Open in new window" gets a Home tab added by `TabsController`. The home sidebar
  is per window.
- Home tabs cannot be closed. If Nucleus lets a Home tab be torn off, the new window keeps it as
  its Home and the source window gets a fresh Home.
- Closing a window closes only its tabs (they go to the closed-tab stack). No confirm on window close.
- The app quits when the last window closes (`onLastWindowClosed` → `requestQuit`) or on ⌘Q /
  Dock Quit (use `isQuitting`). The existing "confirm quit with 3+ tabs" applies to quit, counting
  tabs across all windows. The quit animation still runs.
- `DesktopAppOnce` work runs once at application scope, not per window.
- Session restore brings back every window with its tabs (our history restore per tab +
  `workspace.snapshot()/restore()` for groups and positions), not keyed on a main window.
- Toolbar row (back/forward, path pill, refresh) stays inside the window body.
- "Open in new window" (right-click, from Desktop new windows work) → `workspace.tearOff`.
- Session restore on launch: our tab history restore plus `workspace.restore(snapshot)` for groups
  and window positions.

**Settings removed (user decided):**
- **Tab position Top/Side**: side tabs go away. Remove the setting row; ignore the stored
  `desktop_tab_position` value; delete `SideTabColumn`.
- **Tear-out motion styles** (Grow/Lift tear-out overlay): Nucleus draws its own ghost; remove the
  styles and their settings.
- **"Drag tabs out into windows"** (`tabsTearOutPref`): keep only if Nucleus offers a way to allow
  reorder but refuse tear-off (builder checks `TabWorkspace` / `TabStrip` API). If not, remove the
  setting and note it in the PR.

Platform notes: Wayland has no drag ghost; accepted.

### 1d. Tests

- Update/remove jvmTests tied to deleted code (`TabChipPointerTest`, drop-target tests, etc.).
  Keep and adapt tests for logic we keep (`TabsController`, history, closed tabs, sleep).
- Adapt `GenericAnimeDesktopTest` and others that inject `TrayState` to the new notifier
  interface with a fake.
- `./gradlew :kmpuiviews:jvmTest` and the three `desktop` modules' tests green.

### 1e. Verification

- `./gradlew :mangaworld:desktop:run`, `:animeworld:desktop:run`, `:novelworld:desktop:run`
  on macOS: open several tabs, hover preview, reorder, tear off, merge back, pinned Home stays
  first in every window, closing a non-last window closes only its tabs, closing the last window
  quits, quit and relaunch restores all windows and tabs, tray icon + menu, a download notification,
  ⌘K and the Actions menu, player full-screen + pinch zoom, reader full-screen + pinch zoom,
  FileKit pickers in video export and subtitle settings, quit animation, confirm-quit with 3+ tabs.
- Packaging task for macOS (`packageDmg` or the task we ship) succeeds.
- Windows/Linux: CI build only; listed as unverified in the PR.

---

## Step 2: Startup optimization

- Enable `nucleusOptimization = true` in `nucleus.application {}` of all three desktop apps. This
  turns on Serial GC, `-Xms32m` + `MaxRAMPercentage=25`, single runtime JAR, idle GC, and packaging
  with OpenJDK 27 (`lastJdk`), plus `mallocArenas` on Linux.
- Check each knob against what we ship:
  - `compactHeap` (25% RAM cap): AnimeWorld player frame buffers, Whisper subtitle generation,
    and litertlm on-device models may need more heap. If any of those OOM or GC-thrash, override
    `compactHeap = false` for that app (or set an explicit `-XX:MaxRAMPercentage`).
  - `lastJdk` (JDK 27): native libs (vlcj/libVLC, litertlm-jvm, bundled SQLite, Skiko) must load.
    If anything breaks, set `lastJdk = false`.
  - `singleJar`: check `ServiceLoader`-based code (showcase is not shipped; extension loaders, Room
    driver) still finds its services after JAR flattening.
- Measure: cold start to first frame, before and after, on the packaged macOS app (3 runs each,
  median). Report numbers in the PR. Success = not slower; idle memory lower.

---

## Step 3: Share sheet (must spots only)

Add `dev.nucleusframework:nucleus.share` to the JVM source sets that call it (`sharedcomponents`
jvmMain, `kmpuiviews` jvmMain, `mangaworld:shared` jvmMain).

Shared rule: call `ShareSheet.share { … }` (or `LocalNucleusWindow.current.share(anchor) { … }`
where we have a window and a button to anchor to). If `ShareSheet.isSupported` is false or a
`ShareException` other than user cancel is thrown, fall back to today's behaviour (clipboard +
notification). No "Copied" message when the sheet was shown.

| Spot | Today | After |
|---|---|---|
| Details top bar share icon (`DetailsUtils.kt` `ShareButton`) | Opens QR code dialog | Desktop: opens native sheet with `title` + `url(info.url)`, anchored to the icon. QR code stays reachable from the Details overflow menu as "QR code" (desktop only; Android unchanged). |
| Chapter row share (Share chapters setting on) | `QrCodeRepository.shareUrl` → clipboard | `QrCodeRepository.jvm.shareUrl` uses the sheet; this spot needs no other change. |
| Page editor share (MangaWorld) | `PageImageSharer.jvm` copies image to clipboard | Encode PNG to a temp file in the app cache dir, `file(path, "image/png")`. Delete temp files older than a day on next share. |
| Update-check error report | `ClipboardUpdateCheckReportSharer` copies text | Share button shares text with `subject`; returns `false` when the sheet was shown so the VM does not post "Copied"; returns `true` only on clipboard fallback. A separate Copy button stays beside Share on desktop (builder's call, from the mockup) and copies + posts "Copied" as today. |

`QrCodeRepository.jvm.shareImage` also switches to temp file + sheet (same fallback), since it is
the image twin of `shareUrl`.

Note: the mockup showed "QR code" inside the sheet. Native sheets cannot hold custom rows, so the
overflow-menu placement above is the builder's call recorded here.

Linux: there is no native share sheet; Nucleus uses the portal "Open With"/"Save files" or
`xdg-open`. Accepted.

Verification: macOS hand-run of each of the four spots; jvmTest for fallback logic with a fake
share function.

---

## Step 4: Authentication

Replace `ksafe-biometrics` (desktop only) with `dev.nucleusframework:nucleus.authentication`.

- `BiometricPrompting` jvm actual (`kmpuiviews/.../utils/BiometricUtils.jvm.kt`): launch a
  coroutine, call `Authenticator.authenticate(AuthenticationPrompt(reason = title + subtitle,
  title = title, cancelLabel = negativeButtonText, linuxActionId = <app action id>),
  AuthenticationPolicy.DeviceOwner)`. Success → `onAuthenticationSucceeded` on the Main
  dispatcher. Any `AuthenticationException` (including `Unsupported`/`Unavailable`) →
  `onAuthenticationFailed`. **Fail closed.** Use `NucleusWindow.authenticate` when a window is
  available so Windows Hello is parented.
- `PlatformRepository.jvm.hasBiometric()`: currently hard-coded `false`, which hides the per-item
  lock toggle in `OptionsSheet`. Make it reflect `Authenticator.availability(DeviceOwner).isAvailable`,
  computed once at startup (it is suspend; cache the result in the repository) so the toggle
  shows on desktop where a prompt is possible.
- Linux polkit: declare one action per app in each desktop `nucleus.application { nativeDistributions
  { linux { polkitActions { action("<appId>.unlock") { message = "…" } } } } }`. Action id uses the
  app's id (builder reads it from the build file). AppImage/Flatpak cannot install the policy, so
  there `authenticate` fails → locked items stay locked (fail closed). Because `availability` may
  still say yes there, `hasBiometric()` returns `false` on Linux AppImage/Flatpak builds so the
  per-item lock toggle is hidden and nobody locks an item they can never open (builder's call).
  Builder picks the detection (Nucleus `ExecutableRuntime` format check or env such as
  `APPIMAGE` / `FLATPAK_ID`). Items already locked on such a build stay locked; noted in docs.
- Remove `ksafe-biometrics` from `desktop.versions.toml` and `kmpuiviews` once unused.
- Existing callers (`OtakuListView`, `OtakuListDetailParts`, `SecurityScreen.jvm`, `BiometricUtils`
  helpers) keep their API; only the actual changes.

Verification: macOS Touch ID / password on a test list the agent creates (never user data); cancel
→ stays locked; jvmTest with an injectable authenticator fake covering success, cancel, unsupported
→ denied.

---

## Left to the builder

- Exact Nucleus 3 API names for tray, notifications, menu bar and dialog replacements (read docs /
  sources jars).
- Whether a `tearOff` veto exists (decides the "Drag tabs out" setting).
- How `TabsController` events and Nucleus workspace callbacks stay in sync (pattern above;
  implementation details are theirs).
- Which `--add-opens` args can go.
- Per-app overrides of optimization knobs, based on measured behaviour.
- Task split inside each step.
