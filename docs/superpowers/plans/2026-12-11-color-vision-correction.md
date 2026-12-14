# Color Vision Correction Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Replace the per-image color-blind *simulation* filter with real daltonize correction, applied once to the whole main window, with a Strength slider, Correct/Simulate mode and a drag-to-compare preview.

**Architecture:** A pure 3×3 matrix builder in core (`:kmpuiviews`) turns type + mode + strength into a matrix. `OtakuMaterialTheme` animates strength, builds one color-filter `RenderEffect` (expect/actual: Android API 31+, Skiko everywhere else) and puts it in a `graphicsLayer` at the root. The 14 per-image `colorFilterBlind` sites are deleted. The Theme settings card becomes mockup variant A.

**Tech Stack:** Kotlin Multiplatform, Compose Multiplatform, Wire protobuf DataStore, Koin, kotlin.test.

**Spec:** `docs/superpowers/specs/2026-12-11-color-vision-correction-design.md`
**Mockup:** `docs/mockups/colorblind-correction.html` (variant A; its JS `matrix()` is the reference math)

## Global Constraints

- `AppInfo.minimumSdk` is 28; color-filter `RenderEffect` needs API 31. Below 31: no effect, settings card disabled with "Needs Android 12 or newer". No per-image fallback.
- Strength default **0.7** (70%), stored as `optional float colorVisionStrength = 54;`. Mode `ColorVisionMode colorVisionMode = 55;` with `Correct = 0`, `Simulate = 1`.
- Keep `ColorBlindnessType` enum and field 24 unchanged.
- `None` type or strength 0 → no `RenderEffect` set at all (not an identity matrix).
- Out of scope: sheets/dialogs/menus/popups windows, video `SurfaceView`, `animeworldtv`, DynamicShaders.
- Non-transitive R / compose resources: new strings go in `kmpuiviews/src/commonMain/composeResources/values/strings.xml` and are referenced via `otakuworld.kmpuiviews.generated.resources.Res`.
- Local builds use `noFirebase` variants. Don't install on devices without asking the user.

## Review Focus

1. Theme "peel" animation while correction is on: old and new snapshots should both look corrected, with no flash of uncorrected colors. (Task 3 places the effect outermost; reviewer checks by hand.)
2. Dragging the strength slider fast: the root effect follows smoothly and the settings preview's "Original" half stays matched to the *animated* root matrix, not the target. (Task 5 reads `LocalColorVisionMatrix`, the applied value.)
3. Switching to Simulate with the split showing: handle and "Original" half disappear; switching back restores them. (Task 5 test.)
4. Type set to None or strength 0: no `graphicsLayer` render effect, so no extra offscreen layer cost. (Task 2 test `noneAndZeroStrengthGiveNull`.)
5. Singular inverse: `invert` returns null instead of huge values, and the preview hides the split rather than crash. (Task 2 test `invertReturnsNullForSingular`.)

---

### Task 1: Settings fields

**Files:**
- Modify: `datastore/src/commonMain/proto/settings.proto` (Settings message; enums near line 160)
- Modify: `datastore/src/commonMain/kotlin/com/programmersbox/datastore/SettingsHandling.kt` (next to `rememberColorBlindType()` ~line 333; constant next to `NATIVE_BLUR_RADIUS_DEFAULT` ~line 446)

**Interfaces:**
- Produces: proto enum `ColorVisionMode { Correct = 0; Simulate = 1; }` (Kotlin `com.programmersbox.datastore.ColorVisionMode`); `NewSettingsHandling.rememberColorVisionStrength(): MutableState<Float>`; `NewSettingsHandling.rememberColorVisionMode(): MutableState<ColorVisionMode>`; `const val COLOR_VISION_STRENGTH_DEFAULT = 0.7f` in the same companion as `NATIVE_BLUR_RADIUS_DEFAULT`.

- [ ] **Step 1:** Add `optional float colorVisionStrength = 54;` and `ColorVisionMode colorVisionMode = 55;` to `message Settings`, and the `ColorVisionMode` enum. Fix the comments on `ColorBlindnessType` (Deuteranopia: red–green, green weak; Tritanopia: blue–yellow, blue weak).
- [ ] **Step 2:** Add the two `remember…` functions following `rememberNativeBlurRadius()` (strength: `key = { it.colorVisionStrength ?: COLOR_VISION_STRENGTH_DEFAULT }`).
- [ ] **Step 3:** Run `./gradlew :datastore:compileKotlinJvm` → BUILD SUCCESSFUL.
- [ ] **Step 4:** Commit `feat(datastore): color vision strength and mode settings`.

### Task 2: Correction matrix math

**Files:**
- Create: `kmpuiviews/src/commonMain/kotlin/com/programmersbox/kmpuiviews/theme/colorvision/ColorVisionMatrix.kt`
- Test: `kmpuiviews/src/commonTest/kotlin/com/programmersbox/kmpuiviews/theme/colorvision/ColorVisionMatrixTest.kt`

**Interfaces:**
- Consumes: `ColorBlindnessType`, `ColorVisionMode` (Task 1).
- Produces, in `object ColorVisionMatrix`:
  - `fun of(type: ColorBlindnessType, mode: ColorVisionMode, strength: Float): FloatArray?` — 9 floats, row-major 3×3; null for `None` or `strength <= 0f`; strength clamped to 0..1.
  - `fun invert(m: FloatArray): FloatArray?` — null when `abs(det) < 1e-3f`.
  - `fun toColorMatrix(m: FloatArray): androidx.compose.ui.graphics.ColorMatrix` — 4×5 with alpha row `0 0 0 1 0`, zero offsets.

Math (from spec): `S` = existing simulation matrices (copy values from `ColorFilterUtils.kt`). `E` = `[[0,0,0],[0.7,1,0],[0.7,0,1]]` for Protanopia/Deuteranopia, `[[1,0,0.7],[0,1,0.7],[0,0,0]]` for Tritanopia. Correct: `C = I + E·(I − S)`, result `I + s·(C − I)`. Simulate: `I + s·(S − I)`.

- [ ] **Step 1: Write failing tests** (`assertContentEquals` with a 1e-3 tolerance helper):
  - `noneAndZeroStrengthGiveNull`: `of(None, Correct, 1f) == null`, `of(Deuteranopia, Correct, 0f) == null`.
  - `deuteranopiaCorrectFull`: `of(Deuteranopia, Correct, 1f)` ≈ `[1,0,0, -0.4375,1.4375,0, 0.2625,-0.5625,1.3]`.
  - `protanopiaCorrectFull` ≈ `[1,0,0, -0.2549,1.2549,0, 0.3031,-0.5451,1.242]`.
  - `tritanopiaCorrectFull` ≈ `[1.05,-0.3825,0.3325, 0,1.2345,-0.2345, 0,0,1]`.
  - `simulateFullEqualsSimulationMatrix`: `of(Protanopia, Simulate, 1f)` ≈ `[.567,.433,0, .558,.442,0, 0,.242,.758]`.
  - `halfStrengthIsMidpoint`: `of(Deuteranopia, Correct, 0.5f)[3]` ≈ `-0.21875`.
  - `strengthIsClamped`: `of(Deuteranopia, Correct, 2f)` equals `of(Deuteranopia, Correct, 1f)`.
  - `invertRoundTripsInRangeColor`: for `m = of(Deuteranopia, Correct, 0.7f)`, `m · invert(m) · (0.5,0.5,0.5)` ≈ `(0.5,0.5,0.5)` within 1e-3.
  - `invertReturnsNullForSingular`: `invert(floatArrayOf(1f,1f,0f, 1f,1f,0f, 0f,0f,1f)) == null`.
  - `toColorMatrixLayout`: `toColorMatrix(m).values` has `m` in indices 0–2, 5–7, 10–12, alpha row `[0,0,0,1,0]` at 15–19, offsets 4/9/14 = 0.
- [ ] **Step 2:** Run `./gradlew :kmpuiviews:jvmTest --tests "*ColorVisionMatrixTest"` → FAIL (unresolved).
- [ ] **Step 3:** Implement `ColorVisionMatrix`.
- [ ] **Step 4:** Rerun → PASS.
- [ ] **Step 5:** Commit `feat(theme): color vision correction matrix`.

### Task 3: Root effect in the theme

**Files:**
- Create: `kmpuiviews/src/commonMain/kotlin/com/programmersbox/kmpuiviews/theme/colorvision/ColorVisionEffect.kt` (expects + locals)
- Create: `kmpuiviews/src/androidMain/kotlin/com/programmersbox/kmpuiviews/theme/colorvision/ColorVisionEffect.android.kt`
- Create: actual for the non-Android source sets (put it in the shared Skiko-capable intermediate set if one covers jvm+ios, else `jvmMain` + `iosMain`)
- Modify: `kmpuiviews/src/commonMain/kotlin/com/programmersbox/kmpuiviews/theme/OtakuTheme.kt` (`OtakuMaterialTheme`, lines 41–110)
- Modify: `kmpuiviews/shell/src/jvmMain/kotlin/com/programmersbox/kmpuiviews/DesktopUi.kt` (~line 745, `MaterialTitleBar`)

**Interfaces:**
- Consumes: `ColorVisionMatrix` (Task 2), settings (Task 1).
- Produces:
  - `expect fun colorVisionSupported(): Boolean` (Android: `SDK_INT >= 31`; others `true`).
  - `expect fun colorVisionRenderEffect(matrix: FloatArray): RenderEffect?` (Android < 31: null; Android: `android.graphics.RenderEffect.createColorFilterEffect(ColorMatrixColorFilter(...)).asComposeRenderEffect()`; Skiko: `ImageFilter.makeColorFilter(ColorFilter.makeMatrix(...), null, null).asComposeRenderEffect()`).
  - `val LocalColorVisionMatrix: ProvidableCompositionLocal<FloatArray?>` — the matrix the root applies right now (animated), null when none/unsupported.
  - `val LocalColorVisionModifier: ProvidableCompositionLocal<Modifier>` — `Modifier.graphicsLayer { renderEffect = … }` or `Modifier` when none.

- [ ] **Step 1:** Implement the expects/actuals.
- [ ] **Step 2:** In `OtakuMaterialTheme`: read type, mode, strength from `settingsHandling`; `animateFloatAsState(strength)`; `remember` the matrix and effect keyed on type, mode, animated strength; skip the effect when `!colorVisionSupported()`. Prepend the color-vision modifier to `peelModifier` so it is **outermost** (`colorVisionModifier.peelOverlay(...).drawWithContent { … }`), so the peel snapshot and overlay are both filtered. Provide both locals around `content()` in both `wrapContent` branches.
- [ ] **Step 3:** In `DesktopUi.kt`, apply `LocalColorVisionModifier.current` to the `MaterialTitleBar` (its `modifier` parameter if it has one, else a `Box` around the title bar's content lambda). The title bar must stay a direct child of the window layout.
- [ ] **Step 4:** Run `./gradlew :kmpuiviews:jvmTest :kmpuiviews:compileDebugKotlinAndroid :kmpuiviews:shell:compileKotlinJvm` → BUILD SUCCESSFUL, existing peel tests pass.
- [ ] **Step 5:** Commit `feat(theme): apply color vision correction at the root`.

### Task 4: Remove per-image filters

**Files:**
- Delete: `kmpuiviews/designsystem/src/commonMain/kotlin/com/programmersbox/kmpuiviews/presentation/components/ColorFilterUtils.kt`
- Modify (remove `colorFilterBlind` import, the `rememberColorBlindType()` read and `colorFilter` val, and the `colorFilter = colorFilter` argument they fed):
  `animeworld/shared/.../GenericSharedAnime.kt:157`, `mangaworld/shared/.../GenericSharedManga.kt:234`, `mangaworld/shared/.../reader/ReaderCompose.kt:198`, `novelworld/shared/.../GenericSharedNovel.kt:148`, `kmpuiviews/designsystem/.../OptionsSheet.kt:563`, `kmpuiviews/designsystem/.../QrCode.kt:90`, `kmpuiviews/shell/.../history/HistoryScreen.kt:191`, `kmpuiviews/feature/settings/.../lists/OtakuListDetailScreen.kt:254`, `kmpuiviews/feature/settings/.../qrcode/ScanQrCode.kt:65`, `kmpuiviews/feature/details/.../DetailsHeader.kt:122` and `:360`, `kmpuiviews/feature/favorite/.../FavoriteScreen.kt:149`, `kmpuiviews/feature/notifications/.../NotificationCatchUp.kt:150`, `kmpuiviews/feature/notifications/.../NotificationScreen.kt:206`
- Modify: `kmpuiviews/feature/settings/.../general/theme/ColorBlindSection.kt:127` — remove the strip's `colorFilterBlind(shown)` filter (draw plain colors).

**Interfaces:** Consumes nothing new. Keep `colorFilter` parameters on `CoverCard`, `GradientImage` etc. Remove imports that become unused (`ColorBlindnessType`, `derivedStateOf`, `koinInject` only if now unused).

- [ ] **Step 1:** Make the edits.
- [ ] **Step 2:** `grep -rn "colorFilterBlind" --include='*.kt' .` → no matches outside `build/`.
- [ ] **Step 3:** Run `./gradlew :mangaworld:assembleNoFirebaseDebug :animeworld:assembleNoFirebaseDebug :novelworld:assembleNoFirebaseDebug :mangaworld:desktop:compileKotlinJvm` → BUILD SUCCESSFUL.
- [ ] **Step 4:** Commit `refactor: drop per-image color-blind filters`.

### Task 5: Settings card (variant A)

**Files:**
- Modify: `kmpuiviews/feature/settings/src/commonMain/kotlin/com/programmersbox/kmpuiviews/presentation/settings/general/theme/ColorBlindSection.kt`
- Modify: `kmpuiviews/feature/settings/src/commonMain/kotlin/com/programmersbox/kmpuiviews/presentation/settings/general/ThemeSettingsScreen.kt` (~line 94 state, ~line 220 call)
- Modify: `kmpuiviews/designsystem/src/commonMain/kotlin/com/programmersbox/kmpuiviews/presentation/components/settings/GeneralSettingRows.kt:36-43` (fix descriptions; use the `theme_cb_*` strings)
- Modify: `kmpuiviews/feature/settings/.../search/SettingsSearchRegistry.kt` (wording only if it says "Color blindness")
- Modify: `kmpuiviews/src/commonMain/composeResources/values/strings.xml` (~line 1207)
- Test: `kmpuiviews/feature/settings/src/jvmTest/kotlin/com/programmersbox/kmpuiviews/presentation/settings/general/theme/ColorBlindSectionTest.kt`

**Interfaces:**
- Consumes: `LocalColorVisionMatrix`, `ColorVisionMatrix.invert`, `ColorVisionMatrix.toColorMatrix`, `colorVisionSupported()` (Tasks 2–3); settings (Task 1).
- Produces: `internal fun ColorBlindSection(type: ColorBlindnessType, onTypeChange: (ColorBlindnessType) -> Unit, mode: ColorVisionMode, onModeChange: (ColorVisionMode) -> Unit, strength: Float, onStrengthChange: (Float) -> Unit, modifier: Modifier = Modifier)`.

Layout, top to bottom: title "Color vision" (`theme_color_blindness` text changed to "Color vision"); type `FilterChip`s (as today); `SingleChoiceSegmentedButtonRow` Correct / Simulate; "Strength" label with `NN%` and a `Slider` (0..1, disabled when type is None); compare preview (drawn sample shapes, 16:10, rounded 14dp) with a draggable vertical handle; six-color strip (keep the squash/bounce animation; its filter is already gone from Task 4); type description (`theme_cb_*`); new line `theme_cb_video_note` = "Video may not be corrected." When `!colorVisionSupported()`: whole card disabled plus `theme_cb_needs_android_12` = "Needs Android 12 or newer".

Compare preview rules:
- Correct mode and matrix non-null: split shows. Left half draws the illustration with `ColorFilter.colorMatrix(toColorMatrix(invert(matrix)))` labeled "Original"; right half draws it unfiltered labeled "Corrected". If `invert` returns null, hide the split.
- Simulate mode: no handle, no left half; whole preview unfiltered, labeled "Simulated".
- Type None: plain illustration, no handle, no labels.
- Handle: `Modifier.pointerInput { detectHorizontalDragGestures }`, split position kept in `rememberSaveable` (0..1, default 0.5), clip with `drawWithContent { clipRect(...) }`. Handle also adjustable by keyboard arrows on desktop (±5%).

- [ ] **Step 1: Write failing tests** (Compose UI test with `runComposeUiTest`, like `TranslationScreenSectionsTest`; tags via `Modifier.testTag`):
  - `splitShownInCorrectMode`: type Deuteranopia, Correct, strength 0.7, `LocalColorVisionMatrix` provided with `of(Deuteranopia, Correct, 0.7f)` → node `"cv_split_handle"` exists, text "Original" shown.
  - `splitHiddenInSimulateMode`: same but Simulate → no `"cv_split_handle"`, no "Original", "Simulated" shown.
  - `sliderDisabledWhenNone`: type None → `"cv_strength"` is not enabled.
  - `modeChangeCallsBack`: click "Simulate" → `onModeChange(Simulate)` called once.
- [ ] **Step 2:** Run `./gradlew :kmpuiviews:feature:settings:jvmTest --tests "*ColorBlindSectionTest"` → FAIL.
- [ ] **Step 3:** Implement the card; wire `ThemeSettingsScreen` to `rememberColorVisionMode()` / `rememberColorVisionStrength()`; fix `GeneralSettingRows` descriptions.
- [ ] **Step 4:** Rerun → PASS. Then `./gradlew :kmpuiviews:feature:settings:jvmTest` → all pass (incl. `SettingsSearchRegistryTargetsTest`).
- [ ] **Step 5:** Commit `feat(settings): color vision card with strength and compare`.

### Task 6: Full verification

- [ ] **Step 1:** `./gradlew :kmpuiviews:jvmTest :kmpuiviews:feature:settings:jvmTest :UIViews:test` → pass.
- [ ] **Step 2:** `./gradlew :mangaworld:assembleNoFirebaseDebug :animeworld:assembleNoFirebaseDebug :novelworld:assembleNoFirebaseDebug :mangaworld:desktop:compileKotlinJvm :animeworld:desktop:compileKotlinJvm` → BUILD SUCCESSFUL.
- [ ] **Step 3:** If any module dependency changed: `CI=true ./gradlew ciModuleGraph`, commit `ci/module-graph.json`.
- [ ] **Step 4:** Ask the user before any device or desktop hand check. Hand checks to offer: Deuteranopia Correct 70% on a phone (whole screen shifts, status chips distinct), peel theme change with correction on, settings split drag, Simulate hides split, desktop title bar filtered, Android 9–11 emulator shows disabled card.
