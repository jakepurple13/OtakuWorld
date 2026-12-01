# Storage Permission Gate Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Replace the generic storage-permission card on AnimeWorld's video library and MangaWorld's downloaded chapters with the approved "Unlock moment" gate, and fix the permission bugs.

**Architecture:** Platform-free state and UI live in `kmpuiviews/commonMain` (`storagegate` package): a pure access-state reducer, the locked hero, and a `StorageGate` orchestrator that composes the real content under the hero on grant and flies three placeholder frames into the first three row thumbnails (manual FLIP with `Animatable`, not `SharedTransitionLayout`, because the list data loads only after access exists). A thin Android wrapper in `kmpuiviews/androidMain` reads permissions and drives the state. Each app's existing expect/actual gate calls it; desktop and iOS pass a no-op scope.

**Tech Stack:** Kotlin Multiplatform, Compose Multiplatform, `androidx.activity` result APIs, `androidx.lifecycle` `LifecycleResumeEffect`, Kamel, compose `ui-test` (`runComposeUiTest`) in `kmpuiviews` jvmTest.

**Spec:** `docs/superpowers/specs/2026-12-01-storage-permission-gate-design.md` (mockup alongside it). Read both: all copy, dimensions, offsets, and timings come from the spec.

## Global Constraints

- Local builds use the `noFirebase` flavor: `./gradlew :animeworld:assembleNoFirebaseDebug`, `./gradlew :mangaworld:assembleNoFirebaseDebug`.
- New package: `com.programmersbox.kmpuiviews.presentation.components.storagegate` (commonMain, androidMain, tests).
- User-facing copy is exactly the spec's "Copy" section, hard-coded English like the surrounding screens.
- Every lazy item and sticky header added gets `Modifier.animateItem()`.
- Clip frames and thumbnails with `RoundedCornerShape` (rounded outline). Never use a generic-path outline in `graphicsLayer` (it blanks content on Android 12 and older).
- Gate animations use `Animatable`/`animate*` with `tween(delayMillis = …)` rather than `delay()`, so an animator duration scale of 0 finishes instantly. The only exception is the bounded wait for frame targets.
- Permission strings in commonMain are literals (`"android.permission.READ_MEDIA_VIDEO"`, etc.).
- R classes are non-transitive. Reference resources through their owning module's `R`.

## Review Focus

- **The list loads after the 1200 ms frame wait** (a big library or a slow MediaStore): the frames fade out, the rows still appear, and nothing sticks on screen. Test: Task 3 `framesWithoutTargetsFadeAndGateCloses`.
- **Access is revoked while the list is open** (Settings, then back): the locked hero returns without an unlock animation and nothing crashes. Test: Task 3 `revokedWhileOpenShowsHeroAgain`. Device: Task 7.
- **Cold start after the user blocked access earlier**: it shows Ask, and the first tap goes to Blocked with **Open Settings**. It must not loop on Ask. Test: Task 1 `requestDeniedWithoutRationaleIsBlocked`. Device: Task 7.
- **A grant made in Settings**: the animation plays on return (`ON_RESUME`), not while backgrounded, and plays only once. Test: Task 3 `grantFromAskPlaysUnlockThenRemovesHero`. Device: Task 7.
- **Fewer than three rows, or no thumbnail** (one series, an empty Other section, Partial with one selection): unmatched frames fade out. Tests: Task 3 `framesWithoutTargetsFadeAndGateCloses`, Task 3 `partialShowsBannerAndAllowAllRequestsFullAccess`.

---

### Task 1: Access state model and permission sets

**Files:**
- Create: `kmpuiviews/src/commonMain/kotlin/com/programmersbox/kmpuiviews/presentation/components/storagegate/StorageAccess.kt`
- Test: `kmpuiviews/src/commonTest/kotlin/com/programmersbox/kmpuiviews/presentation/components/storagegate/StorageAccessTest.kt`

**Interfaces:**
- Produces:
  - `enum class StorageAccess { Checking, Ask, Denied, Blocked, Partial, Granted }`
  - `val StorageAccess.isOpen: Boolean` (Partial or Granted), `val StorageAccess.isLocked: Boolean` (Ask, Denied, or Blocked)
  - `fun nextStorageAccess(previous: StorageAccess, fullGranted: Boolean, partialGranted: Boolean, showRationale: Boolean, fromRequest: Boolean): StorageAccess`
  - `enum class MediaKind { Video, Images }`
  - `data class StoragePermissionSet(val request: List<String>, val full: List<String>, val partial: String?)`
  - `fun storagePermissionSet(kind: MediaKind, sdkInt: Int): StoragePermissionSet`
  - `fun settingsGroupLabel(sdkInt: Int): String`

- [ ] **Step 1: Write the failing tests**

```kotlin
@Test fun fullGrantWins() = assertEquals(Granted, nextStorageAccess(Ask, fullGranted = true, partialGranted = true, showRationale = false, fromRequest = true))
@Test fun partialWhenOnlySelected() = assertEquals(Partial, nextStorageAccess(Ask, false, true, false, true))
@Test fun rationaleMeansDenied() = assertEquals(Denied, nextStorageAccess(Ask, false, false, true, true))
@Test fun requestDeniedWithoutRationaleIsBlocked() = assertEquals(Blocked, nextStorageAccess(Denied, false, false, false, fromRequest = true))
@Test fun neverAskedIsAsk() = assertEquals(Ask, nextStorageAccess(Checking, false, false, false, false))
@Test fun blockedStaysBlockedOnResume() = assertEquals(Blocked, nextStorageAccess(Blocked, false, false, false, fromRequest = false))
@Test fun video34() = assertEquals(
    StoragePermissionSet(
        request = listOf("android.permission.READ_MEDIA_VIDEO", "android.permission.READ_MEDIA_VISUAL_USER_SELECTED"),
        full = listOf("android.permission.READ_MEDIA_VIDEO"),
        partial = "android.permission.READ_MEDIA_VISUAL_USER_SELECTED",
    ), storagePermissionSet(MediaKind.Video, 34))
@Test fun images33() = assertEquals(
    StoragePermissionSet(listOf("android.permission.READ_MEDIA_IMAGES"), listOf("android.permission.READ_MEDIA_IMAGES"), null),
    storagePermissionSet(MediaKind.Images, 33))
@Test fun legacy32() = assertEquals(
    StoragePermissionSet(listOf("android.permission.READ_EXTERNAL_STORAGE"), listOf("android.permission.READ_EXTERNAL_STORAGE"), null),
    storagePermissionSet(MediaKind.Video, 32))
@Test fun groupLabels() { assertEquals("Photos and videos", settingsGroupLabel(33)); assertEquals("Files and media", settingsGroupLabel(32)) }
```

- [ ] **Step 2: Run the tests to verify they fail**

Run: `./gradlew :kmpuiviews:jvmTest --tests "*StorageAccessTest"`
Expected: compile failure (unresolved `nextStorageAccess`).

- [ ] **Step 3: Implement `StorageAccess.kt`**

The reducer checks in this order: full → Granted, partial → Partial, rationale → Denied, `fromRequest || previous == Blocked` → Blocked, else Ask. The permission table is the spec's "Permissions" table.

- [ ] **Step 4: Run the tests to verify they pass**

Run: `./gradlew :kmpuiviews:jvmTest --tests "*StorageAccessTest"`
Expected: PASS

- [ ] **Step 5: Commit**

```bash
git add kmpuiviews/src/commonMain/kotlin/com/programmersbox/kmpuiviews/presentation/components/storagegate/StorageAccess.kt kmpuiviews/src/commonTest/kotlin/com/programmersbox/kmpuiviews/presentation/components/storagegate/StorageAccessTest.kt
git commit -m "feat(storage-gate): add storage access state model and permission sets"
```

---

### Task 2: Locked hero UI

**Files:**
- Create: `kmpuiviews/src/commonMain/kotlin/com/programmersbox/kmpuiviews/presentation/components/storagegate/StorageGateHero.kt`
- Test: `kmpuiviews/src/jvmTest/kotlin/com/programmersbox/kmpuiviews/presentation/components/storagegate/StorageGateHeroTest.kt`

**Interfaces:**
- Consumes: `StorageAccess` (Task 1).
- Produces:
  - `data class StorageGateCopy(val headline: String, val ask: String, val denied: String, val blocked: String, val selectedOnly: String, val settingsGroup: String = "")`
  - `data class FrameOffset(val x: Dp, val y: Dp, val rotation: Float)`
  - `enum class FrameStyle(val width: Dp, val height: Dp, val corner: Dp, val offsets: List<FrameOffset>) { Wide, Page }`, with the values from the spec's "Locked screen layout" (Wide = AnimeWorld, Page = MangaWorld)
  - `@Composable internal fun StorageGateHero(access: StorageAccess, copy: StorageGateCopy, unlocking: Boolean, onPrimary: () -> Unit, onStackPositioned: (Rect) -> Unit, modifier: Modifier = Modifier)`. This draws the background, an empty 170dp stack slot (reports its `boundsInRoot()`), the text, the Blocked steps chips, and the bottom button. Frames and badge are not drawn here (Task 3 draws them above the content).
  - `@Composable internal fun UnlockBadge(open: Float, modifier: Modifier = Modifier)`: a 54dp badge. `open` 0→1 lifts the shackle 3.5dp and rotates it 28° about its right leg. Draw it with `Canvas` (rounded body and an arc path, primary color).

- [ ] **Step 1: Write the failing UI tests** (`runComposeUiTest`)

- `askShowsAllowAccess`: Ask → nodes with text "Allow access" and `copy.ask` exist. "Try again" and "Open Settings" don't.
- `deniedShowsTryAgain`: Denied → "Try again" and `copy.denied` exist.
- `blockedShowsSettingsSteps`: Blocked with `settingsGroup = "Photos and videos"` → "Open Settings", "Permissions", "Photos and videos", and "Allow" exist.
- `primaryClickCallsOnPrimary`: clicking "Allow access" increments a counter to 1.
- `unlockingFadesText`: `unlocking = true`, then advance `mainClock` 300 ms → the headline and button nodes no longer exist. (Text and button sit in `AnimatedVisibility(visible = !unlocking, exit = fadeOut(tween(250)) + slideOutVertically(tween(250)) { 8.dp })`.)

- [ ] **Step 2: Run the tests to verify they fail**

Run: `./gradlew :kmpuiviews:jvmTest --tests "*StorageGateHeroTest"`
Expected: compile failure.

- [ ] **Step 3: Implement `StorageGateHero.kt`** using the spec's sizes, typography, and copy. The text and button fade out and slide 8dp down over 250 ms when `unlocking` turns true.

- [ ] **Step 4: Run the tests to verify they pass**

Run: `./gradlew :kmpuiviews:jvmTest --tests "*StorageGateHeroTest"`
Expected: PASS

- [ ] **Step 5: Commit**

```bash
git add kmpuiviews/src/commonMain/kotlin/com/programmersbox/kmpuiviews/presentation/components/storagegate/StorageGateHero.kt kmpuiviews/src/jvmTest/kotlin/com/programmersbox/kmpuiviews/presentation/components/storagegate/StorageGateHeroTest.kt
git commit -m "feat(storage-gate): add locked hero and unlock badge"
```

---

### Task 3: Gate orchestrator, frame hand-off, selected-only banner

**Files:**
- Create: `kmpuiviews/src/commonMain/kotlin/com/programmersbox/kmpuiviews/presentation/components/storagegate/StorageGate.kt`
- Test: `kmpuiviews/src/commonTest/kotlin/com/programmersbox/kmpuiviews/presentation/components/storagegate/GatePhaseTest.kt`
- Test: `kmpuiviews/src/jvmTest/kotlin/com/programmersbox/kmpuiviews/presentation/components/storagegate/StorageGateTest.kt`

**Interfaces:**
- Consumes: Task 1, plus `StorageGateHero`, `UnlockBadge`, `StorageGateCopy`, and `FrameStyle` (Task 2).
- Produces:
  - `interface StorageGateScope { val selectedOnly: Boolean; val selectedOnlyText: String; fun requestFullAccess(); fun Modifier.gateFrame(index: Int): Modifier }`
  - `object NoStorageGate : StorageGateScope` (false, "", no-op, returns `this`)
  - `@Composable fun StorageGateScope.SelectedOnlyBanner(modifier: Modifier = Modifier)`: a tonal row (secondaryContainer, 14dp corners) with `selectedOnlyText` and a tonal "Allow all" button that calls `requestFullAccess()`. It renders nothing when `!selectedOnly`.
  - `@Composable fun StorageGate(access: StorageAccess, copy: StorageGateCopy, frameStyle: FrameStyle, onPrimary: () -> Unit, onRequestFullAccess: () -> Unit, modifier: Modifier = Modifier, contentPadding: PaddingValues = PaddingValues(), topBar: (@Composable () -> Unit)? = null, content: @Composable StorageGateScope.() -> Unit)`
  - `internal enum class GatePhase { Hidden, Locked, Unlocking, Open }` and `internal fun nextGatePhase(current: GatePhase, access: StorageAccess): GatePhase`
  - Test tags: `"storage-gate-frame-$i"` on each flying or resting frame.

Behavior:
- `Checking` → Hidden (nothing).
- Locked access → Locked (hero, frames at rest, badge closed; content not composed). When `topBar != null`, the hero sits in a `Scaffold(topBar = topBar)` and uses its padding. Otherwise it uses `contentPadding`.
- Locked → open access → Unlocking. Compose `content` at alpha 0 under the hero and run the spec's "Unlock animation" timeline. `gateFrame(i)` reports `boundsInRoot()` into a `SnapshotStateMap<Int, Rect>` and keeps its node at alpha 0 until frame `i` lands. Wait for targets with `snapshotFlow { … }.first { it.size >= expected }` inside `withTimeoutOrNull` up to the spec's 1200 ms mark. The expected count is 3. Frames without a target fade instead.
- Hidden or Open → open access → Open (content only, no animation). Open → locked access → Locked, with no animation.

- [ ] **Step 1: Write the failing tests**

`GatePhaseTest` (commonTest):
```kotlin
@Test fun checkingIsHidden() = assertEquals(GatePhase.Hidden, nextGatePhase(GatePhase.Hidden, StorageAccess.Checking))
@Test fun lockedToGrantedUnlocks() = assertEquals(GatePhase.Unlocking, nextGatePhase(GatePhase.Locked, StorageAccess.Granted))
@Test fun lockedToPartialUnlocks() = assertEquals(GatePhase.Unlocking, nextGatePhase(GatePhase.Locked, StorageAccess.Partial))
@Test fun hiddenToGrantedOpensDirectly() = assertEquals(GatePhase.Open, nextGatePhase(GatePhase.Hidden, StorageAccess.Granted))
@Test fun unlockingIgnoresPartialToGranted() = assertEquals(GatePhase.Unlocking, nextGatePhase(GatePhase.Unlocking, StorageAccess.Granted))
@Test fun openToAskLocks() = assertEquals(GatePhase.Locked, nextGatePhase(GatePhase.Open, StorageAccess.Ask))
```

`StorageGateTest` (jvmTest, `mainClock.autoAdvance = false`, `access` held in a `mutableStateOf`). The content is a `Column` with tag `"content"` holding three 40dp boxes using `Modifier.gateFrame(i)`, unless a test says otherwise:
- `checkingToGrantedShowsContentWithoutHero`: Checking, then Granted. After one frame, `"content"` exists and the headline doesn't. No `storage-gate-frame-*` nodes exist.
- `lockedHidesContent`: Ask → the headline exists, `"content"` doesn't, and `storage-gate-frame-0..2` exist.
- `grantFromAskPlaysUnlockThenRemovesHero`: Ask, then Granted. After 100 ms, both `"content"` and the headline exist. After 2500 ms, the headline and all `storage-gate-frame-*` nodes are gone, and `"content"` is displayed.
- `framesWithoutTargetsFadeAndGateCloses`: same as above, but the content has no `gateFrame` boxes. After 2500 ms, no frame nodes remain and `"content"` is displayed.
- `revokedWhileOpenShowsHeroAgain`: Checking, then Granted, then Ask. After one frame, the headline exists and `"content"` doesn't.
- `partialShowsBannerAndAllowAllRequestsFullAccess`: Checking, then Partial, with content calling `SelectedOnlyBanner()`. `copy.selectedOnly` is displayed. Clicking "Allow all" increments the `onRequestFullAccess` counter to 1.

- [ ] **Step 2: Run the tests to verify they fail**

Run: `./gradlew :kmpuiviews:jvmTest --tests "*GatePhaseTest" --tests "*StorageGateTest"`
Expected: compile failure.

- [ ] **Step 3: Implement `StorageGate.kt`**

Layer order inside one `Box`:
1. content (graphicsLayer alpha)
2. hero (its background alpha fades out while the frames fly)
3. frames layer
4. `UnlockBadge` centered on the stack rect

Rest rects come from the stack rect's center plus the `FrameStyle` offsets. Each frame animates an `Animatable(Rect, Rect.VectorConverter)` plus a rotation `Animatable` using the spec's 620 ms, `CubicBezierEasing(0.3f, 0f, 0.1f, 1f)`, and 70 ms stagger. Frame fills use the spec's three container-color gradients.

- [ ] **Step 4: Run the tests to verify they pass**

Run: `./gradlew :kmpuiviews:jvmTest --tests "*GatePhaseTest" --tests "*StorageGateTest" --tests "*StorageGateHeroTest" --tests "*StorageAccessTest"`
Expected: PASS

- [ ] **Step 5: Commit**

```bash
git add kmpuiviews/src/commonMain/kotlin/com/programmersbox/kmpuiviews/presentation/components/storagegate/StorageGate.kt kmpuiviews/src/commonTest/kotlin/com/programmersbox/kmpuiviews/presentation/components/storagegate/GatePhaseTest.kt kmpuiviews/src/jvmTest/kotlin/com/programmersbox/kmpuiviews/presentation/components/storagegate/StorageGateTest.kt
git commit -m "feat(storage-gate): add gate orchestrator with frame hand-off and selected-only banner"
```

---

### Task 4: Android permission driver

**Files:**
- Create: `kmpuiviews/src/androidMain/kotlin/com/programmersbox/kmpuiviews/presentation/components/storagegate/StorageAccessGate.kt`

**Interfaces:**
- Consumes: everything from Tasks 1–3.
- Produces: `@Composable fun StorageAccessGate(kind: MediaKind, copy: StorageGateCopy, frameStyle: FrameStyle, modifier: Modifier = Modifier, contentPadding: PaddingValues = PaddingValues(), topBar: (@Composable () -> Unit)? = null, onAccessOpen: () -> Unit = {}, content: @Composable StorageGateScope.() -> Unit)`

Behavior:
- Set `perms = storagePermissionSet(kind, Build.VERSION.SDK_INT)`.
- Compute the initial access synchronously inside `remember` with `nextStorageAccess(Checking, …, fromRequest = false)`, using `ContextCompat.checkSelfPermission` (full = all of `perms.full`, partial = `perms.partial` granted). For the rationale, use `ActivityCompat.shouldShowRequestPermissionRationale` on any of `perms.full`. Get the Activity by unwrapping the `LocalContext` `ContextWrapper` chain.
- `rememberLauncherForActivityResult(RequestMultiplePermissions())`: on result, recompute with `fromRequest = true`.
- `LifecycleResumeEffect(Unit)`: recompute with `fromRequest = false`.
- `onPrimary`: in Ask or Denied, launch `perms.request`. In Blocked, start `ACTION_APPLICATION_DETAILS_SETTINGS` with `package:<packageName>`.
- `onRequestFullAccess`: launch `perms.request`.
- Pass `copy.copy(settingsGroup = settingsGroupLabel(Build.VERSION.SDK_INT))`.
- `LaunchedEffect(access.isOpen) { if (access.isOpen) onAccessOpen() }`

- [ ] **Step 1: Implement `StorageAccessGate.kt` as above.** It delegates rendering to `StorageGate`. No UI of its own.

- [ ] **Step 2: Compile Android sources**

Run: `./gradlew :animeworld:assembleNoFirebaseDebug`
Expected: BUILD SUCCESSFUL. (AnimeWorld still uses the old `PermissionRequest`. This only proves the new file compiles.)

- [ ] **Step 3: Commit**

```bash
git add kmpuiviews/src/androidMain/kotlin/com/programmersbox/kmpuiviews/presentation/components/storagegate/StorageAccessGate.kt
git commit -m "feat(storage-gate): add Android permission driver for the storage gate"
```

---

### Task 5: Wire AnimeWorld

**Files:**
- Modify: `animeworld/shared/src/commonMain/kotlin/com/programmersbox/anime/shared/videos/ViewVideoScreen.kt` (`VideoPermissionGate` expect at :89–90, `ViewVideoScreen` at :112–126, `VideoLoad` list at :228–380, `VideoContentView` at :454)
- Modify: `animeworld/shared/src/commonMain/kotlin/com/programmersbox/anime/shared/videos/DownloadRows.kt` (`VideoRow` :101, `VideoRowContent` :209 → `LibraryThumbnail` call :228)
- Modify: `animeworld/shared/src/androidMain/kotlin/com/programmersbox/anime/shared/videos/ViewVideoScreen.android.kt`
- Modify: `animeworld/shared/src/jvmMain/kotlin/com/programmersbox/anime/shared/videos/ViewVideoScreen.jvm.kt:34`
- Modify: `animeworld/shared/src/iosMain/kotlin/com/programmersbox/anime/shared/videos/ViewVideoScreen.ios.kt`
- Modify: `animeworld/src/main/AndroidManifest.xml`

**Interfaces:**
- Consumes: `StorageAccessGate`, `StorageGateScope`, `NoStorageGate`, `SelectedOnlyBanner`, `StorageGateCopy`, `FrameStyle.Wide`, `MediaKind.Video`.
- Produces: `internal expect fun VideoPermissionGate(topBar: @Composable () -> Unit, content: @Composable StorageGateScope.() -> Unit)`. Add `thumbnailModifier: Modifier = Modifier` as the last defaulted parameter on `VideoRow`, `VideoRowContent`, and `VideoContentView`. It is applied to `LibraryThumbnail`'s modifier chain.

- [ ] **Step 1: Change the expect and the three actuals.**
  - Android: calls `StorageAccessGate(kind = MediaKind.Video, copy = <AnimeWorld copy from spec>, frameStyle = FrameStyle.Wide, topBar = topBar, content = content)`.
  - JVM and iOS: `NoStorageGate.content()`.
  - Remove the old `PermissionRequest` import.
- [ ] **Step 2: Update `ViewVideoScreen`.** Pass `topBar = { TopAppBar(navigationIcon = { BackButton() }, title = { Text("Downloads") }) }` and call `VideoLoad` from inside the scope lambda. `VideoLoad` becomes a `StorageGateScope` extension (or takes the scope as a parameter).
- [ ] **Step 3: Update `VideoLoad`.**
  - Compute `handoff = (downloaded + if (otherExpanded) other else emptyList()).take(3).map { it.path }`.
  - Pass `thumbnailModifier = handoff.indexOf(it.path).takeIf { it >= 0 }?.let { Modifier.gateFrame(it) } ?: Modifier` to both `VideoContentView` call sites.
  - Add `item(key = "selected_only_banner") { SelectedOnlyBanner(Modifier.animateItem().padding(horizontal = 16.dp, vertical = 4.dp)) }` as the first `LazyColumn` item.
  - Call `SelectedOnlyBanner()` above the content of `EmptyState`.
- [ ] **Step 4: Add `<uses-permission android:name="android.permission.READ_MEDIA_VISUAL_USER_SELECTED" />` to the AnimeWorld manifest.**
- [ ] **Step 5: Build Android and desktop**

Run: `./gradlew :animeworld:assembleNoFirebaseDebug :animeworld:shared:compileKotlinJvm`
Expected: BUILD SUCCESSFUL

- [ ] **Step 6: Commit**

```bash
git add animeworld/
git commit -m "feat(animeworld): use the storage gate on the video library"
```

---

### Task 6: Wire MangaWorld and remove the old gate

**Files:**
- Modify: `mangaworld/shared/src/commonMain/kotlin/com/programmersbox/manga/shared/downloads/DownloadScreen.kt` (`DownloadScreen` :80–99, expect :102, `DownloadViewer` :108–185, `ChapterItem` :283)
- Modify: `mangaworld/shared/src/{androidMain,jvmMain,iosMain}/kotlin/com/programmersbox/manga/shared/downloads/DownloadScreen.{android,jvm,ios}.kt`
- Modify: `mangaworld/shared/src/commonMain/kotlin/com/programmersbox/manga/shared/downloads/DownloadedMediaHandler.kt` and its `android`/`jvm`/`ios` actuals
- Modify: `mangaworld/shared/src/commonMain/kotlin/com/programmersbox/manga/shared/downloads/DownloadViewModel.kt`
- Modify: `mangaworld/src/main/AndroidManifest.xml`
- Delete: `kmpuiviews/src/androidMain/kotlin/com/programmersbox/kmpuiviews/utils/PermissionUtils.kt`

**Interfaces:**
- Consumes: same as Task 5, with `FrameStyle.Page` and `MediaKind.Images`.
- Produces:
  - `expect fun PermissionRequester(contentPadding: PaddingValues, onAccessOpen: () -> Unit, content: @Composable StorageGateScope.() -> Unit)`
  - `fun DownloadViewModel.refresh()`
  - `expect`/`actual fun DownloadedMediaHandler.refresh()`. Android: `refresh.tryEmit(Unit)`. JVM and iOS: no-op, because their gates never open late.

- [ ] **Step 1: Add `refresh()` to the handler (all actuals) and the view model.**
- [ ] **Step 2: Change the expect and the three actuals.** Android calls `StorageAccessGate(kind = MediaKind.Images, copy = <MangaWorld copy from spec>, frameStyle = FrameStyle.Page, contentPadding = contentPadding, onAccessOpen = onAccessOpen, content = content)`. JVM and iOS call `NoStorageGate.content()`.
- [ ] **Step 3: Update `DownloadScreen`.** Call `PermissionRequester(p1, onAccessOpen = viewModel::refresh) { DownloadViewer(viewModel, p1) }`, with `DownloadViewer` running in the scope.
- [ ] **Step 4: Update `DownloadViewer`.**
  - Add the `SelectedOnlyBanner` first item (key `"selected_only_banner"`, `Modifier.animateItem()`), and add it above `EmptyState` too.
  - Pass `thumbnailModifier` for `fileEntries.take(3)` by index to `ChapterItem`.
- [ ] **Step 5: Update `ChapterItem`.**
  - Add `thumbnailModifier: Modifier = Modifier`.
  - Add `leadingContent` with a 36×50dp `KamelImage(asyncPainterResource(firstPage.assetFileStringUri))`. `firstPage` is the first page of the first chapter in `file.value`. Use `ContentScale.Crop` and `RoundedCornerShape(5.dp)` clip, and add `thumbnailModifier`.
- [ ] **Step 6: Update the manifest.** Replace `READ_MEDIA_VIDEO` with `READ_MEDIA_IMAGES` in the MangaWorld manifest, and add `READ_MEDIA_VISUAL_USER_SELECTED`.
- [ ] **Step 7: Delete `PermissionUtils.kt`.** Run `grep -rn "PermissionRequest(\|NeedsPermissions" --include='*.kt' . | grep -v /build/`. Expected: only the commented-out block in `GenericSharedManga.kt` (inside `/* … */`) and `InfoScreen`'s unrelated `onPermissionRequest`.
- [ ] **Step 8: Build everything that touches these files**

Run: `./gradlew :mangaworld:assembleNoFirebaseDebug :animeworld:assembleNoFirebaseDebug :novelworld:assembleNoFirebaseDebug :mangaworld:shared:compileKotlinJvm :kmpuiviews:jvmTest`
Expected: BUILD SUCCESSFUL. All tests pass.

- [ ] **Step 9: Commit**

```bash
git add mangaworld/ kmpuiviews/
git commit -m "feat(mangaworld): use the storage gate on downloaded chapters, request images access"
```

---

### Task 7: Device verification (Samsung SM-A156U1, `R5CX12GDWPZ`)

No code unless a check fails. Fix failures in the owning task's files, with a test where possible.

- [ ] **Step 1: Check that the install is safe.** Compare the Room DB versions in this worktree with the main checkout. If they differ, stop and ask before installing.
- [ ] **Step 2: Build and install to this device only.** Gradle installs to every connected device.

```bash
./gradlew :animeworld:assembleNoFirebaseDebug :mangaworld:assembleNoFirebaseDebug
adb -s R5CX12GDWPZ install -r animeworld/build/outputs/apk/noFirebase/debug/*.apk
adb -s R5CX12GDWPZ install -r mangaworld/build/outputs/apk/noFirebase/debug/*.apk
```

- [ ] **Step 3: Reset to Ask for each app.** Find the package with `adb -s R5CX12GDWPZ shell pm list packages | grep noFirebase.debug`. Then, for each permission the app requests:

```bash
adb -s R5CX12GDWPZ shell pm revoke <pkg> <perm>
adb -s R5CX12GDWPZ shell pm clear-permission-flags <pkg> <perm> user-set user-fixed
```

- [ ] **Step 4: Walk the states and record a screen capture of each grant.** For each app, check:
  - Ask → Allow plays the unlock, and the frames land on the first three thumbnails.
  - Ask → deny twice → Blocked shows **Open Settings** and the steps.
  - Settings → Allow → back plays the unlock once, on return.
  - Ask → "Select videos/photos" → Partial with the banner; **Allow all** adds rows.
  - Force-stop and relaunch with access → the list shows with no flash.
  - Rotate during the unlock → no crash, and the list ends up visible.
  - MangaWorld: chapters list with only `READ_MEDIA_IMAGES` granted.
- [ ] **Step 5: Restore full access** for both apps (`pm grant`). Report results, with captures, to the user.
