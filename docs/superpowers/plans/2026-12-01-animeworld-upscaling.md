# AnimeWorld Upscaling Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Add an Off / FSR / Anime4K video upscaling setting to AnimeWorld on Android and desktop, with a settings preview, an in-player quick toggle, a desktop right-click menu and `U` shortcut, and a directional wipe on switch.

**Architecture:** Pure model + wipe math live in `animeworld/shared/commonMain`. Desktop runs SkSL through Skia when drawing vlcj frames (EASU as a paint shader at source resolution, RCAS / Anime4K passes as a chained `ImageFilter` render effect). Android runs GLSL passes as Media3 `GlEffect`s via `ExoPlayer.setVideoEffects`. Shared Compose UI (button, popover, settings block) lives in commonMain; each platform wires it into its player and settings.

**Tech Stack:** Kotlin Multiplatform, Compose Multiplatform (Material 3), Skiko 0.156 (`RuntimeEffect`, `ImageFilter.makeRuntimeShader`), Media3 1.11.1 (`media3-effect` comes in through `exoplayertransformer`), DataStore, compose resources.

**Spec:** `docs/superpowers/specs/2026-12-01-animeworld-upscaling-design.md` (+ the two `*-mockup.html` files next to it — open them, they are the visual source of truth).

## Global Constraints

- All new code in `animeworld/shared` unless a step names another file. No new Gradle modules (so `ci/module-graph.json` is unchanged).
- Default mode `Off`. DataStore key `video_player_upscaling` (string, enum name).
- Mode labels exactly `Off`, `FSR`, `Anime4K`. All copy strings exactly as in the spec.
- Wipe: 420 ms, ease-out cubic, 2 dp white line; Android first-frame wait timeout 500 ms.
- Settings preview sweep: divider 0.02 → 0.5, `spring(dampingRatio = 0.8f)`.
- Shader ports keep their upstream license header: AMD FidelityFX FSR 1 (MIT, `ffx_fsr1.h`, github.com/GPUOpen-Effects/FidelityFX-FSR) and Anime4K v1.0 RC2 (MIT, github.com/bloc97/Anime4K tag `v1.0.RC2`, `glsl/`).
- Every lazy item gets `Modifier.animateItem()` (project rule) — applies only if a step adds lazy items.
- Android `minSdk` 28. Use the `noFirebase` variant locally.
- Non-transitive R / compose resources: reference `animeworld.shared` generated `Res` (check the generated package after Task 4's first build).

## Review Focus

1. Video resolution changes mid-stream (HLS 720p → 1080p): upscaling must keep working with the new input size, no stale size (desktop player zoom had exactly this bug). → Task 2 test `easuHandlesSourceSizeChange`, Task 8 test `targetFollowsNewSourceSize`.
2. Source already at or above the drawn size (1080p on a 1080p screen): no upscale, no crash, FSR degrades to sharpen only. → Task 1 test `targetNeverShrinksSource`.
3. Saved mode Anime4K on a device that later reports `FsrOnly` / `None`: plays as FSR / Off, setting keeps the saved value. → Task 1 tests `effectiveCoercesToSupport`.
4. Rapid repeated picks / `U` mashing mid-wipe: wipe snaps, never leaves a half-clipped picture. → Task 4 test `switchMidWipeSnapsPrevious`.
5. Popover or right-click menu open when bars auto-hide: bars must stay up while open (like Picture size). → Task 7 and Task 9 steps (reuse `onOpenChange` pattern).

---

### Task 1: Upscaling model, support rules, wipe math, setting

**Files:**
- Create: `animeworld/shared/src/commonMain/kotlin/com/programmersbox/anime/shared/videoplayer/upscaling/Upscaling.kt`
- Modify: `animeworld/shared/src/commonMain/kotlin/com/programmersbox/anime/shared/videoplayer/VideoPlayerSettings.kt` (add the DataStore handle)
- Test: `animeworld/shared/src/commonTest/kotlin/com/programmersbox/anime/shared/videoplayer/upscaling/UpscalingTest.kt`

**Interfaces:**
- Produces:
  - `enum class Upscaling(val label: String, val description: String, val cost: Int) { Off, Fsr, Anime4k }` — cost 0 / 1 / 3, label/description per spec.
  - `enum class UpscalingSupport { Full, FsrOnly, None }`
  - `fun Upscaling.isAllowed(support: UpscalingSupport): Boolean`
  - `fun Upscaling.effective(support: UpscalingSupport): Upscaling`
  - `fun allowedUpscaling(support: UpscalingSupport): List<Upscaling>` (enum order)
  - `fun Upscaling.next(support: UpscalingSupport): Upscaling` — next allowed after `effective(support)`, wrapping
  - `enum class WipeDirection { Forward, Backward }` and `fun wipeDirection(from: Upscaling, to: Upscaling): WipeDirection` (higher ordinal = Forward)
  - `data class WipeSplit(val newStart: Float, val newEnd: Float, val lineX: Float)` (fractions of width) and `fun wipeSplit(progress: Float, direction: WipeDirection): WipeSplit`
  - `fun upscaleTarget(srcW: Int, srcH: Int, viewW: Int, viewH: Int): Pair<Int, Int>` — fit src aspect into view, cap at 2× src, never below src
  - `val videoPlayerUpscaling: DataStoreHandlerObject<Upscaling, String>` in `VideoPlayerSettings.kt`, same shape as `videoPlayerStyle`
  - `const val UPSCALE_WIPE_MS = 420`, `const val UPSCALE_FIRST_FRAME_TIMEOUT_MS = 500L`

- [ ] **Step 1: Write the failing tests**

```kotlin
class UpscalingTest {
    @Test fun effectiveCoercesToSupport() {
        assertEquals(Upscaling.Fsr, Upscaling.Anime4k.effective(UpscalingSupport.FsrOnly))
        assertEquals(Upscaling.Off, Upscaling.Fsr.effective(UpscalingSupport.None))
        assertEquals(Upscaling.Anime4k, Upscaling.Anime4k.effective(UpscalingSupport.Full))
    }
    @Test fun allowedPerSupport() {
        assertEquals(listOf(Upscaling.Off, Upscaling.Fsr), allowedUpscaling(UpscalingSupport.FsrOnly))
        assertEquals(listOf(Upscaling.Off), allowedUpscaling(UpscalingSupport.None))
    }
    @Test fun nextCyclesAndWraps() {
        assertEquals(Upscaling.Fsr, Upscaling.Off.next(UpscalingSupport.Full))
        assertEquals(Upscaling.Off, Upscaling.Anime4k.next(UpscalingSupport.Full))
        assertEquals(Upscaling.Off, Upscaling.Fsr.next(UpscalingSupport.FsrOnly))
        assertEquals(Upscaling.Off, Upscaling.Anime4k.next(UpscalingSupport.FsrOnly)) // effective Fsr -> Off
    }
    @Test fun directionFollowsOptionOrder() {
        assertEquals(WipeDirection.Forward, wipeDirection(Upscaling.Fsr, Upscaling.Anime4k))
        assertEquals(WipeDirection.Backward, wipeDirection(Upscaling.Anime4k, Upscaling.Fsr))
        assertEquals(WipeDirection.Backward, wipeDirection(Upscaling.Anime4k, Upscaling.Off))
    }
    @Test fun wipeSplitForward() {
        assertEquals(WipeSplit(0f, 0.25f, 0.25f), wipeSplit(0.25f, WipeDirection.Forward))
    }
    @Test fun wipeSplitBackward() {
        assertEquals(WipeSplit(0.75f, 1f, 0.75f), wipeSplit(0.25f, WipeDirection.Backward))
    }
    @Test fun targetCapsAtTwiceSource() {
        assertEquals(1280 to 720, upscaleTarget(640, 360, 2400, 1080))
    }
    @Test fun targetFitsView() {
        assertEquals(1920 to 1080, upscaleTarget(1280, 720, 2400, 1080))
    }
    @Test fun targetNeverShrinksSource() {
        assertEquals(1920 to 1080, upscaleTarget(1920, 1080, 1600, 720))
    }
}
```

- [ ] **Step 2: Run, expect FAIL (unresolved references)**

Run: `./gradlew :animeworld:shared:jvmTest --tests "*UpscalingTest"`

- [ ] **Step 3: Implement `Upscaling.kt` and add `videoPlayerUpscaling`** (copy `videoPlayerStyle`'s `mapToType`/`mapToKey` shape).

- [ ] **Step 4: Run, expect PASS** (same command)

- [ ] **Step 5: Commit** — `feat(upscaling): model, support rules and wipe math`

---

### Task 2: Desktop SkSL shaders

**Files:**
- Create: `animeworld/shared/src/jvmMain/kotlin/com/programmersbox/anime/shared/videoplayer/upscaling/UpscalingSksl.kt` (SkSL source strings + license headers)
- Create: `animeworld/shared/src/jvmMain/kotlin/com/programmersbox/anime/shared/videoplayer/upscaling/DesktopUpscaler.kt`
- Test: `animeworld/shared/src/jvmTest/kotlin/com/programmersbox/anime/shared/videoplayer/upscaling/DesktopUpscalerTest.kt`

**Interfaces:**
- Consumes: `Upscaling` (Task 1)
- Produces:
  - `object DesktopUpscaler` with
    - `fun baseShader(mode: Upscaling, image: org.jetbrains.skia.Image, dst: org.jetbrains.skia.Rect): org.jetbrains.skia.Shader?` — `null` for Off/Anime4K (caller draws bilinear); EASU shader for FSR, sampling `image` at source resolution and mapped onto `dst`.
    - `fun postFilter(mode: Upscaling, scale: Float): org.jetbrains.skia.ImageFilter?` — `null` for Off; RCAS for FSR; Anime4K chain (luma → push color → gradient → push gradient) for Anime4K. `scale` = dst width / src width.
    - `fun render(mode: Upscaling, src: Image, dstW: Int, dstH: Int): Image` — raster helper used by tests and Task 4's generator: draws base + post filter onto a raster surface.
- SkSL: EASU/RCAS from `ffx_fsr1.h` (FsrEasuF / FsrRcasF, RCAS sharpness 0.2 stops); Anime4K from v1.0 RC2 with `colorStrength = min(scale / 6, 1)`, `gradientStrength = min(scale / 2, 1)`. Each `RuntimeEffect` is compiled once (lazy) and reused.

- [ ] **Step 1: Write the failing tests**

```kotlin
class DesktopUpscalerTest {
    @Test fun allEffectsCompile() { /* touching each lazy RuntimeEffect must not throw */ DesktopUpscaler.warmUp() }
    @Test fun flatImageStaysFlat() {
        val flat = solid(64, 36, 0xFF3366AA.toInt())
        for (m in Upscaling.entries) {
            val out = DesktopUpscaler.render(m, flat, 192, 108)
            assertTrue(maxChannelDelta(out, 0xFF3366AA.toInt()) <= 2, "$m changed a flat image")
        }
    }
    @Test fun fsrAndAnime4kSharpenEdges() {
        val edge = blackLineOnWhite(64, 36) // 1 px vertical black line at x = 32
        val off = edgeContrast(DesktopUpscaler.render(Upscaling.Off, edge, 192, 108))
        assertTrue(edgeContrast(DesktopUpscaler.render(Upscaling.Fsr, edge, 192, 108)) > off)
        assertTrue(edgeContrast(DesktopUpscaler.render(Upscaling.Anime4k, edge, 192, 108)) > off)
    }
    @Test fun easuHandlesSourceSizeChange() {
        val a = DesktopUpscaler.render(Upscaling.Fsr, blackLineOnWhite(64, 36), 192, 108)
        val b = DesktopUpscaler.render(Upscaling.Fsr, blackLineOnWhite(128, 72), 192, 108)
        assertEquals(192, a.width); assertEquals(192, b.width)
        // line stays centered for both source sizes
        assertEquals(darkestColumn(a), darkestColumn(b), absoluteTolerance = 2)
    }
}
```
Helpers (`solid`, `blackLineOnWhite`, `maxChannelDelta`, `edgeContrast` = max luma difference between neighbouring pixels on the middle row, `darkestColumn`) live in the test file. Add `fun warmUp()` to `DesktopUpscaler` (forces the lazies).

- [ ] **Step 2: Run, expect FAIL** — `./gradlew :animeworld:shared:jvmTest --tests "*DesktopUpscalerTest"`
- [ ] **Step 3: Port the shaders and implement `DesktopUpscaler`**
- [ ] **Step 4: Run, expect PASS**
- [ ] **Step 5: Commit** — `feat(upscaling): desktop SkSL FSR and Anime4K`

---

### Task 3: Pre-rendered settings preview images

**Files:**
- Create: `animeworld/shared/src/jvmTest/kotlin/com/programmersbox/anime/shared/videoplayer/upscaling/UpscalingSampleFrame.kt` (draws the sample scene with Skia: sky gradient, clouds, birds, mountains with snow cap, hill + grass, red torii, power pole + 4 thin sagging wires, sign reading `EP 3`; 1-unit dark outlines; same composition as the mockup's `scene()` in 192×108 units, drawn at 320×180)
- Create: `animeworld/shared/src/jvmTest/kotlin/com/programmersbox/anime/shared/videoplayer/upscaling/UpscalingSamplesTest.kt`
- Create (generated, committed): `animeworld/shared/src/commonMain/composeResources/drawable/upscaling_sample_off.webp`, `upscaling_sample_fsr.webp`, `upscaling_sample_anime4k.webp` (960×540). If Skia's WebP encoder is unavailable use `.png`.

**Interfaces:**
- Consumes: `DesktopUpscaler.render` (Task 2)
- Produces: compose resources `Res.drawable.upscaling_sample_off|fsr|anime4k`

- [ ] **Step 1: Write the test** — `samplesExistAt960x540` decodes each committed file and asserts 960×540; `generate` writes them only when `System.getProperty("upscaling.generate") == "true"` (otherwise returns).
- [ ] **Step 2: Run, expect FAIL** (files missing) — `./gradlew :animeworld:shared:jvmTest --tests "*UpscalingSamplesTest"`
- [ ] **Step 3: Generate** — `./gradlew :animeworld:shared:jvmTest --tests "*UpscalingSamplesTest" -Dupscaling.generate=true` (forward the property to the test JVM via `systemProperty` in `jvmTest` only if Gradle doesn't pass it; keep that change in `animeworld/shared/build.gradle.kts`). Open the three files and check Off is soft, FSR crisper, Anime4K crispest.
- [ ] **Step 4: Run without the property, expect PASS**
- [ ] **Step 5: Commit** — `feat(upscaling): pre-rendered preview samples`

---

### Task 4: Shared wipe state + desktop frame rendering

**Files:**
- Create: `animeworld/shared/src/commonMain/kotlin/com/programmersbox/anime/shared/videoplayer/upscaling/UpscalingWipe.kt`
- Modify: `animeworld/shared/src/jvmMain/kotlin/com/programmersbox/anime/shared/videoplayer/DesktopPlayerScreen.kt` (`VideoFrame` at ~line 558; read `videoPlayerUpscaling`, compute support)
- Create: `animeworld/shared/src/jvmMain/kotlin/com/programmersbox/anime/shared/videoplayer/upscaling/DesktopUpscalingSupport.kt`
- Test: `animeworld/shared/src/commonTest/kotlin/com/programmersbox/anime/shared/videoplayer/upscaling/UpscalingWipeTest.kt`, `animeworld/shared/src/jvmTest/.../upscaling/DesktopUpscalingSupportTest.kt`

**Interfaces:**
- Consumes: Task 1, Task 2
- Produces:
  - `@Stable class UpscalingWipe(initial: Upscaling)` with `val shown: Upscaling`, `val previous: Upscaling?` (non-null only while wiping), `val direction: WipeDirection`, `val progress: Float`, and `suspend fun switchTo(mode: Upscaling, awaitFirstFrame: suspend () -> Unit = {})` — snaps a running wipe to its end, sets previous/shown/direction, waits `awaitFirstFrame` up to `UPSCALE_FIRST_FRAME_TIMEOUT_MS`, animates progress 0→1 over `UPSCALE_WIPE_MS` with `EaseOutCubic`, then clears `previous`. Mutations serialized with a `MutatorMutex`.
  - `@Composable fun rememberUpscalingWipe(initial: Upscaling): UpscalingWipe`
  - `fun desktopUpscalingSupport(api: org.jetbrains.skiko.GraphicsApi?): UpscalingSupport` — `SOFTWARE_FAST`, `SOFTWARE_COMPAT`, `null` → `None`; else `Full`. In the screen: `(LocalAwtWindow.current as? ComposeWindow)?.renderApi`.

- [ ] **Step 1: Write failing tests**
  - `switchAnimatesAndClearsPrevious`: `runTest` with a test `MonotonicFrameClock` (`withContext(clock)`), `switchTo(Fsr)` from `Off` → while running `previous == Off`, `direction == Forward`; after `advanceUntilIdle` `previous == null`, `progress == 1f`, `shown == Fsr`.
  - `switchMidWipeSnapsPrevious`: start `switchTo(Anime4k)` from `Off`, advance 100 ms, `switchTo(Fsr)` → `previous == Anime4k`, `direction == Backward`.
  - `firstFrameTimeoutStillWipes`: `awaitFirstFrame = { awaitCancellation() }` → wipe completes after ≤ 500 + 420 ms virtual time.
  - `softwareRenderIsUnsupported`: `None` for `GraphicsApi.SOFTWARE_FAST` and `null`; `Full` for `GraphicsApi.METAL`.
- [ ] **Step 2: Run, expect FAIL** — `./gradlew :animeworld:shared:jvmTest --tests "*UpscalingWipeTest" --tests "*DesktopUpscalingSupportTest"`
- [ ] **Step 3: Implement `UpscalingWipe` + support function**
- [ ] **Step 4: Run, expect PASS**
- [ ] **Step 5: Wire `VideoFrame`** — new params `wipe: UpscalingWipe`. Draw the frame once per mode involved: inside `clipRect` for each side of `wipeSplit(progress, direction)` (only `shown` when `previous == null`), draw into a `GraphicsLayer` per mode (`rememberGraphicsLayer()`, two of them) whose `renderEffect = DesktopUpscaler.postFilter(mode, scale)?.asComposeRenderEffect()`, base drawn with `DesktopUpscaler.baseShader` via `drawIntoCanvas { it.nativeCanvas.drawRect(dst, Paint().apply { shader = … }) }` or the existing `drawImage` for null. Draw the 2 dp white line at `lineX` with a soft glow (`Brush.horizontalGradient` 8 dp wide, white 60% → transparent) while `previous != null`. Keep reads in the draw phase (no recomposition per frame).
  In `DesktopPlayerScreen`: `val saved by videoPlayerUpscaling.asState()`, `val support = remember(window) { desktopUpscalingSupport(window?.renderApi) }`, `val wipe = rememberUpscalingWipe(saved.effective(support))`, `LaunchedEffect(saved, support) { wipe.switchTo(saved.effective(support)) }`.
- [ ] **Step 6: Build + run desktop** — `./gradlew :animeworld:desktop:run`, play any episode, set the setting via a temporary debug toggle or DataStore edit; confirm FSR/Anime4K visibly sharper, no frame drops at 1080p window. Remove any temporary code.
- [ ] **Step 7: Commit** — `feat(upscaling): desktop frame upscaling with directional wipe`

---

### Task 5: Shared quick-toggle button and popover

**Files:**
- Create: `animeworld/shared/src/commonMain/kotlin/com/programmersbox/anime/shared/videoplayer/upscaling/UpscalingButton.kt`
- Test: `animeworld/shared/src/jvmTest/kotlin/com/programmersbox/anime/shared/videoplayer/upscaling/UpscalingButtonTest.kt`

**Interfaces:**
- Consumes: Task 1
- Produces:
  - `@Composable fun UpscalingButton(mode: Upscaling, support: UpscalingSupport, isPhone: Boolean, onModeChange: (Upscaling) -> Unit, onOpenSettings: () -> Unit, onOpenChange: (Boolean) -> Unit, modifier: Modifier = Modifier, popoverBelow: Boolean = true)` — renders nothing when `support == None`. Icon: `Icons.Default.AutoAwesome` when not Off (tint `colorScheme.primary` + 6 dp dot), a slashed variant (`Icons.Default.HdrAutoSelect`-free: draw `AutoAwesome` at 55% alpha with a 2 dp diagonal line) when Off. Popover built the same way as `PictureSizePopover` (`Popup` + `AnimatedVisibility(scaleIn(transformOrigin = TransformOrigin(1f, 0f)) + fadeIn())`): header "Upscaling" + current label in primary, `SingleChoiceSegmentedButtonRow` over `Upscaling.entries` with Anime4K `enabled = false` when `!Anime4k.isAllowed(support)`, note line, footer link "Upscaling settings ›"; desktop (`!isPhone`) footer also shows "Press U to cycle".
  - Note line text: `FsrOnly` → "This phone can't run Anime4K." / "This computer can't run Anime4K."; else phone "Anime4K uses more battery." / desktop "Anime4K needs a stronger GPU."
- [ ] **Step 1: Write failing compose UI tests** (`runComposeUiTest`)
  - `hiddenWhenUnsupported`: `support = None` → no node with content description "Upscaling".
  - `anime4kDisabledWhenFsrOnly`: open popover → node with text "Anime4K" `assertIsNotEnabled()`; text "This computer can't run Anime4K." shown.
  - `pickingCallsBack`: click "FSR" → callback received `Upscaling.Fsr`.
  - `openChangeReported`: clicking the button reports `true`; clicking outside reports `false`.
- [ ] **Step 2: Run, expect FAIL** — `./gradlew :animeworld:shared:jvmTest --tests "*UpscalingButtonTest"`
- [ ] **Step 3: Implement**
- [ ] **Step 4: Run, expect PASS**
- [ ] **Step 5: Commit** — `feat(upscaling): quick toggle button and popover`

---

### Task 6: Shared settings block (layout A)

**Files:**
- Create: `animeworld/shared/src/commonMain/kotlin/com/programmersbox/anime/shared/videoplayer/upscaling/UpscalingSetting.kt`
- Test: `animeworld/shared/src/jvmTest/kotlin/com/programmersbox/anime/shared/videoplayer/upscaling/UpscalingSettingTest.kt`

**Interfaces:**
- Consumes: Task 1, Task 3 resources
- Produces: `@Composable fun UpscalingSetting(support: UpscalingSupport?, isPhone: Boolean, modifier: Modifier = Modifier)` — reads/writes `videoPlayerUpscaling` itself. `support == null` (still probing) → segments disabled, no reason line. Inner stateless `UpscalingSettingContent(mode, support, isPhone, onModeChange)` is what tests drive.
  Content per spec "Settings (layout A)": title, subtitle, segmented row, compare box (`Box` + two `Image`s of the sample drawables, top one clipped with `drawWithContent { clipRect(left = split * size.width) { this@drawWithContent.drawContent() } }`, drag via `pointerInput { detectHorizontalDragGestures }`, `Animatable` sweep 0.02→0.5 on pick, divider + handle + "Original"/mode tags, all hidden with `animateFloatAsState` alpha when Off), caption "Sample frame, 180p shown at 3×", info card (`AnimatedContent(mode)` fade + `slideInVertically { it / 6 }`, 3 bars with `animateColorAsState`: filled = primary, amber `Color(0xFFFFB870)`/`Color(0xFF8A5100)` by theme when cost 3). Phone + Anime4K adds the warning line. `None` → whole block at 38% alpha + grayscale `ColorFilter` on images, not clickable, value shown as Off, reason row with `Icons.Outlined.Info`: phone "This phone can't run upscaling, so it stays off." / desktop "This computer can't run upscaling, so it stays off."
- [ ] **Step 1: Write failing compose UI tests**
  - `noneShowsReasonAndOff`: `support = None`, `mode = Anime4k` → text "This computer can't run upscaling, so it stays off." exists; "Off" segment selected; "FSR" not enabled.
  - `fsrOnlyDisablesAnime4kOnly`: "FSR" enabled, "Anime4K" not enabled.
  - `infoSwapsWithMode`: mode Fsr shows "Light GPU cost" and the FSR description; recompose with Anime4k shows "Heavy GPU cost".
  - `phoneWarningOnlyOnPhone`: Anime4k + `isPhone = true` shows "Uses more battery and can drop frames on older phones."; `isPhone = false` doesn't.
- [ ] **Step 2: Run, expect FAIL** — `./gradlew :animeworld:shared:jvmTest --tests "*UpscalingSettingTest"`
- [ ] **Step 3: Implement**
- [ ] **Step 4: Run, expect PASS**
- [ ] **Step 5: Commit** — `feat(upscaling): settings block with before/after preview`

---

### Task 7: Desktop wiring — button, `U`, right-click menu, settings

**Files:**
- Modify: `animeworld/shared/src/jvmMain/kotlin/com/programmersbox/anime/shared/videoplayer/DesktopPlayerScreen.kt` (`topActions` ~line 436, `onKey` ~line 290–320, pointer modifiers ~line 362)
- Modify: `animeworld/shared/src/jvmMain/kotlin/com/programmersbox/anime/shared/videoplayer/DesktopPlayerOverlays.kt` (`PlayerShortcuts` line 194)
- Create: `animeworld/shared/src/jvmMain/kotlin/com/programmersbox/anime/shared/videoplayer/PlayerContextMenu.kt`
- Modify: `animeworld/shared/src/jvmMain/kotlin/com/programmersbox/anime/shared/videoplayer/DesktopPlayerSettings.kt`
- Test: `animeworld/shared/src/jvmTest/kotlin/com/programmersbox/anime/shared/videoplayer/PlayerContextMenuTest.kt`

**Interfaces:**
- Consumes: Tasks 1, 4, 5, 6
- Produces: `@Composable fun PlayerContextMenu(expanded: Boolean, offset: DpOffset, playing: Boolean, upscaling: Upscaling, support: UpscalingSupport, onDismiss: () -> Unit, onPlayPause: () -> Unit, onFullscreen: () -> Unit, onPictureSize: () -> Unit, onUpscaling: (Upscaling) -> Unit, onSubtitles: () -> Unit, onShortcuts: () -> Unit)` — `DropdownMenu` at `offset`, items per spec with trailing shortcut text; "Upscaling ›" opens a nested `DropdownMenu` with radio items (Anime4K disabled when not allowed; whole submenu item hidden when `None`) and hint "Press U to cycle". Picking closes both menus after 160 ms.
- [ ] **Step 1: Write failing tests**
  - `PlayerContextMenuTest.upscalingSubmenuPicks`: expand, click "Upscaling", click "Anime4K" → callback `Anime4k`.
  - `PlayerContextMenuTest.noUpscalingItemWhenUnsupported`: `support = None` → no "Upscaling" node.
  - `PlayerContextMenuTest.shortcutListsU`: `PlayerShortcuts.any { it.keys == listOf("U") && it.label == "Change upscaling" }`.
- [ ] **Step 2: Run, expect FAIL** — `./gradlew :animeworld:shared:jvmTest --tests "*PlayerContextMenuTest"`
- [ ] **Step 3: Implement**
  - `topActions`: `UpscalingButton(isPhone = false, popoverBelow = true, …)` first, before Subtitles; keep bars up while open with a `upscalingOpen` flag combined with the existing `pictureSizeOpen` logic, plus `DisposableEffect` reset like Picture size.
  - `onKey`: `event.key == Key.U -> setUpscaling(saved.next(support))` and HUD via `feedback.hud(icon, if (m == Off) "Upscaling off" else "Upscaling · ${m.label}")`. Ignore `U` when `support == None`.
  - Right click: in the existing `Modifier` chain add `onPointerEvent(PointerEventType.Press) { if (it.buttons.isSecondaryPressed) { menuOffset = …; menuOpen = true } }`; menu also keeps bars up; picks show the HUD.
  - `PlayerShortcuts`: `ShortcutEntry(listOf("U"), "Change upscaling")` after the captions rows.
  - `DesktopPlayerSettings`: new `CategoryGroup { item { UpscalingSetting(support, isPhone = false) } }` after the style picker; support from `LocalAwtWindow` as in Task 4.
- [ ] **Step 4: Run tests, expect PASS**; then `./gradlew :animeworld:shared:jvmTest` (whole suite) PASS.
- [ ] **Step 5: Hand check on desktop** — `./gradlew :animeworld:desktop:run`: popover opens down from the top bar, wipe direction follows option order, `U` cycles + HUD, right-click menu + submenu, `?` sheet lists U, settings preview drag + sweep.
- [ ] **Step 6: Commit** — `feat(upscaling): desktop quick toggle, U shortcut, right-click menu, setting`

---

### Task 8: Android GLSL effects + support probe

**Files:**
- Create: `animeworld/shared/src/androidMain/kotlin/com/programmersbox/anime/shared/videoplayer/upscaling/UpscalingGlsl.kt` (GLSL ES 3.0 sources + license headers; same math as Task 2)
- Create: `animeworld/shared/src/androidMain/kotlin/com/programmersbox/anime/shared/videoplayer/upscaling/UpscalingEffects.kt`
- Create: `animeworld/shared/src/androidMain/kotlin/com/programmersbox/anime/shared/videoplayer/upscaling/AndroidUpscalingSupport.kt`
- Test: `animeworld/shared/src/androidHostTest/kotlin/com/programmersbox/anime/shared/videoplayer/upscaling/UpscalingEffectsTest.kt`

**Interfaces:**
- Consumes: Task 1 (`upscaleTarget`, `Upscaling`)
- Produces:
  - `fun upscalingEffects(mode: Upscaling, screenW: Int, screenH: Int): List<androidx.media3.common.Effect>` — Off → `emptyList()`; Fsr → `[EasuEffect, RcasEffect]`; Anime4k → `[ScaleEffect, Anime4kPass×4]`. Each is a `GlEffect` returning a `BaseGlShaderProgram(useHighPrecisionColorComponents = false, texturePoolCapacity = 1)` subclass; the scaling passes return `upscaleTarget(inputW, inputH, screenW, screenH)` from `configure`, the rest return the input size.
  - `internal fun passOutputSize(pass: UpscalePass, inputW: Int, inputH: Int, screenW: Int, screenH: Int): Pair<Int, Int>` with `enum class UpscalePass { Easu, Rcas, Scale, Luma, PushColor, Gradient, PushGradient }` — the pure sizing rule `configure` delegates to.
  - `object AndroidUpscalingSupport { suspend fun get(context: Context): UpscalingSupport }` — runs once per process on `Dispatchers.Default` (cached `Deferred`): EGL pbuffer context with ES 3 (`EGL14`, `EGL_OPENGL_ES3_BIT_KHR`), compiles every GLSL source (`GlProgram`), reads `GL_VERSION`; failure → `None`; `isLowRamDevice()` or ES < 3.1 → `FsrOnly`; else `Full`. Never throws.
- [ ] **Step 1: Write failing host tests**
  - `effectCounts`: `upscalingEffects(Off, …)` empty; Fsr size 2; Anime4k size 5.
  - `scalingPassesUseTarget`: `passOutputSize(Easu, 640, 360, 2400, 1080) == 1280 to 720`; `passOutputSize(Rcas, 1280, 720, 2400, 1080) == 1280 to 720`.
  - `targetFollowsNewSourceSize`: `passOutputSize(Scale, 1280, 720, 2400, 1080) == 1920 to 1080` (configure is called again with the new input size on resolution switches — the rule must depend only on its inputs).
- [ ] **Step 2: Run, expect FAIL** — `./gradlew :animeworld:shared:testAndroidHostTest --tests "*UpscalingEffectsTest"`
- [ ] **Step 3: Implement** (shader programs bind input texture unit 0, set `uInputSize`/`uOutputSize` uniforms, draw the full-screen quad via `GlProgram`; Anime4K stores luma in alpha between passes, final pass writes alpha = 1).
- [ ] **Step 4: Run, expect PASS**
- [ ] **Step 5: Commit** — `feat(upscaling): Media3 GL effects and Android support probe`

---

### Task 9: Android wiring — apply effects, snapshot wipe, button, setting

**Files:**
- Modify: `animeworld/shared/src/androidMain/kotlin/com/programmersbox/anime/shared/videoplayer/VideoPlayerCompose.android.kt` (`topActions` ~line 428; `VideoPlayer` ~line 527 and its `AndroidView` ~line 615)
- Create: `animeworld/shared/src/androidMain/kotlin/com/programmersbox/anime/shared/videoplayer/upscaling/FrameSnapshot.kt`
- Modify: `animeworld/src/main/java/com/programmersbox/animeworld/GenericAnime.kt` (`playerSettings` ~line 505)

**Interfaces:**
- Consumes: Tasks 1, 4 (`UpscalingWipe`), 5, 6, 8
- Produces: `suspend fun snapshotVideo(surfaceView: View): Bitmap?` — `TextureView.bitmap` or `PixelCopy.request(SurfaceView, …)` (suspend wrapper); `null` on failure (then switch without a wipe).
- [ ] **Step 1: Apply effects** — in the player screen: `support` from `produceState<UpscalingSupport?>(null) { value = AndroidUpscalingSupport.get(context) }`; `effective = saved.effective(support ?: None)`. On change of `effective`: snapshot → `exoPlayer.setVideoEffects(upscalingEffects(effective, screenW, screenH))` → `wipe.switchTo(effective) { awaitRenderedFirstFrame(exoPlayer) }` where `awaitRenderedFirstFrame` suspends on a one-shot `Player.Listener.onRenderedFirstFrame`. First application (player creation) sets effects before `prepare()` with no wipe.
- [ ] **Step 2: Snapshot overlay** — an `ImageView` added once as a sibling right above `videoSurfaceView` in its parent (so `applySurfaceTransform` values are copied to it in the `AndroidView` `update` block, keeping pinch zoom aligned). While `wipe.previous != null` it shows the snapshot with `clipBounds` = the old side of `wipeSplit(progress, direction)` in its own width; hidden otherwise. Draw the glow line in Compose above the `AndroidView` at the same x (surface view's on-screen rect from `getGlobalVisibleRect`).
- [ ] **Step 3: Button** — `UpscalingButton(isPhone = true, …)` first in `topActions`, before `PictureSizeButton`; bars stay up while open via the existing `pictureSizeOpen`-style flag and `DisposableEffect` reset. `onOpenSettings` navigates to the player settings screen (same route the app's settings use for `playerSettings`; find it in `GenericAnime`/`kmpuiviews` settings routes).
- [ ] **Step 4: Setting** — in `GenericAnime.playerSettings`, add `item { UpscalingSetting(support, isPhone = true) }` right after `PlayerStyleSheetSetting` inside the existing `CategoryGroup`, with support from `produceState` as in Step 1.
- [ ] **Step 5: Build** — `./gradlew :animeworld:assembleNoFirebaseDebug` PASS; `./gradlew :animeworld:shared:testAndroidHostTest` PASS.
- [ ] **Step 6: Device check** — install on one device with `adb -s <serial> install -r` (Gradle install hits all devices). Check on a real phone: FSR/Anime4K sharper; wipe direction follows option order; pinch zoom still aligned during wipe; HLS quality switch keeps upscaling; TextureView (blur on) and SurfaceView (blur off) both work. On an emulator, confirm the reported support and that `None`/`FsrOnly` UIs look right.
- [ ] **Step 7: Commit** — `feat(upscaling): Android player effects, quick toggle and setting`

---

### Task 10: Docs + full verification

**Files:**
- Modify: `docs/setup/animeworld.md` (new "Upscaling" section: what the three modes do, GPU cost, where the toggle is, `U` / right-click on desktop, why it can be greyed out)
- Modify: `docs/changelog.md` only if it has an Unreleased section

- [ ] **Step 1: Write the docs section** (plain language, matches app copy).
- [ ] **Step 2: Full checks** — `./gradlew :animeworld:shared:jvmTest :animeworld:shared:testAndroidHostTest :animeworld:assembleNoFirebaseDebug :animeworld:desktop:compileKotlinJvm` all PASS; `python3 scripts/ci/affected_targets.py --base origin/develop --explain` shows animeworld targets only.
- [ ] **Step 3: Commit** — `docs(upscaling): explain the upscaling setting`
