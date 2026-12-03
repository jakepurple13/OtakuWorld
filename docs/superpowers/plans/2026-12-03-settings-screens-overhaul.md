# Settings Screens Overhaul Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Rebuild Biometrics, Content & Reading (absorbing Details + Player), Layout, and Theme & Colors (absorbing Colors) settings screens, and add a sticker-peel theme change animation.

**Architecture:** All screens live in `kmpuiviews` commonMain (biometrics has Android/JVM actuals). Old screen keys stay and are redirected so desktop tab serialization keeps working. The peel lives in `OtakuMaterialTheme`: it snapshots the old frame with a `GraphicsLayer` and draws it on top, peeling away while the new scheme renders underneath.

**Tech Stack:** Kotlin Multiplatform, Compose Multiplatform (Material 3 Expressive), Navigation3, Koin, materialkolor, DataStore.

**Spec:** `docs/superpowers/specs/2026-12-03-settings-screens-overhaul-design.md`. The approved mockup is `docs/superpowers/specs/2026-12-03-settings-screens-mockup/index.html` (serve it locally; the phones tagged "Chosen" are the reference).

## Global Constraints

- Keep `Screen.DetailsSettings`, `Screen.OtherSettings`, `Screen.Settings.Colors`, `Screen.ThemeSettings` and `Screen.SecuritySettings`. Redirect them; do not delete them.
- Every lazy item and sticky header gets `Modifier.animateItem()`.
- Clip with `drawWithContent { clipPath(...) }`. Never use a `graphicsLayer` with an `Outline.Generic` clip (it blanks content on Android 12 and lower).
- Use `MaterialTheme.motionScheme` specs for spatial and effects motion unless the spec gives a duration (peel: `tween(1000, EaseInOutCubic)`).
- New user-facing strings go in `kmpuiviews/src/commonMain/composeResources/values/strings.xml`.
- Local builds use the `noFirebase` flavor. Debug package: `.noFirebase.debug`.
- R classes are non-transitive. Reference resources through their own module's R/Res.

## Review Focus

1. **Desktop tab saved on Details/Player/Colors before upgrade:** the tab still opens (the merged screen), with no crash. Pinned by the Task 1 `TabKeysTest` and redirect test.
2. **Theme changed twice quickly (double-tap circles, or mode then AMOLED):** no stuck overlay, and it ends on the last choice. Pinned by the Task 8 `PeelControllerTest.restartMidPeelJumpsToLatest`.
3. **Snapshot fails (first frame, zero size, minimized desktop window):** the scheme applies without animation and the app stays usable. Pinned by the Task 8 `PeelControllerTest.snapshotFailureAppliesInstantly`.
4. **History slider at -1:** shows ∞ / "No limit" and saves -1. Pinned by the Task 3 `historyLabel` test.
5. **Both lock methods off, or fingerprint not enrolled:** the hero says off, and the pill says "Not set up". Pinned by the Task 4 `lockSummary` tests.

---

### Task 1: Redirect merged screens and clean up the hubs

**Files:**
- Modify: `kmpuiviews/src/commonMain/kotlin/com/programmersbox/kmpuiviews/presentation/navigation/Nav3Graph.kt` (entries near 264, 346-358)
- Modify: `UIViews/src/main/java/com/programmersbox/uiviews/presentation/navigation/Nav3Graph.kt` (153-155, 228-229)
- Modify: `kmpuiviews/src/commonMain/kotlin/com/programmersbox/kmpuiviews/presentation/settings/appearance/AppearanceScreen.kt`
- Modify: `kmpuiviews/src/commonMain/kotlin/com/programmersbox/kmpuiviews/presentation/settings/general/ThemeSettingsScreen.kt` (remove the `BlurSetting` item and set the title to "Theme & Colors")
- Modify: `kmpuiviews/src/commonMain/kotlin/com/programmersbox/kmpuiviews/presentation/settings/search/SettingsScreenDisplayNames.kt`
- Modify: `kmpuiviews/src/commonMain/kotlin/com/programmersbox/kmpuiviews/presentation/settings/search/SettingsSearchRegistry.kt` (entries at 110-161, 220-250)
- Modify: `kmpuiviews/src/commonMain/kotlin/com/programmersbox/kmpuiviews/presentation/navactions/Navigation3Actions.kt` (`otherSettings()` at 176 pushes `Screen.Settings.ContentReading`; `colors()` navigates `Screen.ThemeSettings`)
- Delete: `kmpuiviews/src/commonMain/kotlin/com/programmersbox/kmpuiviews/presentation/settings/appearance/ColorsScreen.kt`
- Test: `kmpuiviews/src/commonTest/kotlin/com/programmersbox/kmpuiviews/settings/SettingsScreenDisplayNamesTest.kt`, plus a new `kmpuiviews/src/commonTest/kotlin/com/programmersbox/kmpuiviews/settings/SettingsSearchRegistryTargetsTest.kt`

**Interfaces:**
- Produces: `DetailsSettings` and `OtherSettings` render `ContentReadingScreen()`. `Settings.Colors` renders `ThemeSettingsScreen()`. Display names: `ThemeSettings` and `Settings.Colors` → "Theme & Colors"; `DetailsSettings` and `OtherSettings` → "Content & Reading".

- [ ] **Step 1: Write failing tests**
  - `displayNamesForMergedScreens`: assert the four display names above.
  - `SettingsSearchRegistryTargetsTest.noEntryTargetsMergedScreens`: no registry entry has `targetScreen` in `setOf(Screen.DetailsSettings, Screen.OtherSettings, Screen.Settings.Colors)`.
  - `SettingsSearchRegistryTargetsTest.colorEntriesTargetTheme`: every entry whose breadcrumb contained Colors now targets `Screen.ThemeSettings`, with breadcrumb `[Appearance, ThemeSettings]`.
- [ ] **Step 2: Run** `./gradlew :kmpuiviews:jvmTest --tests "*SettingsScreenDisplayNames*" --tests "*SettingsSearchRegistryTargets*"`. Expected: FAIL.
- [ ] **Step 3: Implement**
  - Redirect the entries in both `Nav3Graph` files. Keep the entry kinds (`twoPaneEntry`/`detailEntry`) and swap only the content.
  - Retarget the registry entries: Details and Player entries go to `Screen.Settings.ContentReading` with breadcrumb `[Behavior, ContentReading]`.
  - Appearance hub: rows "Theme & Colors" and "Blur Effects".
  - Remove the Details and Player link rows from `ContentReadingScreen`.
- [ ] **Step 4: Run** the tests from Step 2, then `./gradlew :kmpuiviews:jvmTest --tests "*TabKeys*"` and `./gradlew :navgraph:test`. Expected: PASS.
- [ ] **Step 5: Commit** `feat(settings): redirect details, player and colors into merged screens`

### Task 2: Fold Player settings into Content & Reading (AnimeWorld only)

**Files:**
- Modify: `kmpuiviews/src/commonMain/kotlin/com/programmersbox/kmpuiviews/utils/ComposeSettingsDsl.kt`
- Delete: `kmpuiviews/src/commonMain/kotlin/com/programmersbox/kmpuiviews/presentation/settings/player/PlaySettings.kt`
- Modify: `animeworld/src/main/java/com/programmersbox/animeworld/GenericAnime.kt` (`playerSettings` block, 501+)
- Modify: `animeworld/desktop/src/jvmMain/kotlin/com/programmersbox/desktop/GenericAnimeDesktop.kt:176` (no change to the call, verify it still compiles)
- Test: `kmpuiviews/src/commonTest/kotlin/com/programmersbox/kmpuiviews/utils/ComposeSettingsDslTest.kt`

**Interfaces:**
- Produces: `ComposeSettingsDsl.hasPlayerSettings: Boolean` (`private set`, false by default, true after any `playerSettings {}` call). Task 3 renders `playerSettings()` only when it is true.

- [ ] **Step 1: Write failing tests**
  - `hasPlayerSettingsFalseByDefault`.
  - `hasPlayerSettingsTrueAfterBlock`.
- [ ] **Step 2: Run** `./gradlew :kmpuiviews:jvmTest --tests "*ComposeSettingsDslTest*"`. Expected: FAIL.
- [ ] **Step 3: Implement** the flag.
  - Move the battery alert `SliderSetting` (`battery_alert_percentage`, range 1..100, saves on release) into AnimeWorld Android's `playerSettings` block.
  - Reorder that block to the spec order: style thumbnails, upscaling, subtitles, blur controls, new player, Ignore SSL (subline "Only for sources with broken certificates"), battery.
  - Delete `PlaySettings.kt` and its imports. The Task 1 redirects already remove its use.
- [ ] **Step 4: Run** the tests, then `./gradlew :animeworld:assembleNoFirebaseDebug :animeworld:desktop:compileKotlinJvm :mangaworld:assembleNoFirebaseDebug`. Expected: PASS / BUILD SUCCESSFUL.
- [ ] **Step 5: Commit** `feat(settings): move player settings into anime content & reading`

### Task 3: Content & Reading screen (A)

**Files:**
- Modify: `kmpuiviews/src/commonMain/kotlin/com/programmersbox/kmpuiviews/presentation/settings/behavior/ContentReadingScreen.kt`
- Create: `kmpuiviews/src/commonMain/kotlin/com/programmersbox/kmpuiviews/presentation/settings/behavior/ChapterSwipeSection.kt`
- Create: `kmpuiviews/src/commonMain/kotlin/com/programmersbox/kmpuiviews/presentation/settings/behavior/HistoryLimitCard.kt`
- Delete: `kmpuiviews/src/commonMain/kotlin/com/programmersbox/kmpuiviews/presentation/settings/general/DetailsSettingsScreen.kt` (move `DetailsChapterSwipeBehaviorSettings` out; it is replaced)
- Modify: `animeworld/src/main/java/com/programmersbox/animeworld/GenericAnime.kt` (add a "Casting & files" header in `generalSettings`), `novelworld/shared/src/commonMain/kotlin/com/programmersbox/novel/shared/GenericSharedNovel.kt` (add a "Text size" header)
- Test: `kmpuiviews/src/commonTest/kotlin/com/programmersbox/kmpuiviews/settings/HistoryLimitTest.kt`

**Interfaces:**
- Consumes: `ComposeSettingsDsl.hasPlayerSettings` (Task 2).
- Produces:
  - `internal fun historyLabel(value: Int): String` returns "∞" for -1 and the number otherwise.
  - `@Composable fun ChapterSwipeSection(handling: NewSettingsHandling, sourceType: String)`.
  - `@Composable fun HistoryLimitCard(dataStoreHandling: DataStoreHandling)`.

- [ ] **Step 1: Write failing tests**
  - `historyLabel(-1) == "∞"`.
  - `historyLabel(0) == "0"`.
  - `historyLabel(50) == "50"`.
- [ ] **Step 2: Run** `./gradlew :kmpuiviews:jvmTest --tests "*HistoryLimitTest*"`. Expected: FAIL.
- [ ] **Step 3: Implement**
  - Section order and copy follow the spec's "Content & Reading (A)" section.
  - Swipe demo: a `SwipeToDismissBox` with `confirmValueChange = { false }`, reusing the details chapter row's background colors and icons (`DetailsScreen.kt:834` area). If those are private, extract them to an `internal` composable there.
  - Pickers: a `ButtonGroup` per direction with values Nothing / MarkAsRead / Read. Labels depend on `sourceType` ("anime" gives Mark watched / Watch).
  - "When downloading": `AnimatedVisibility(showDownload, enter = expandVertically(Alignment.Top) + fadeIn())`. Only for manga and anime.
  - History card: big number, slider -1..100, persist in `onValueChangeFinished`.
  - Player section: header "Player", then `composeSettingsDsl.playerSettings()`, only when `hasPlayerSettings`.
  - Then `generalSettings()` and `contentReadingSettings()`.
- [ ] **Step 4: Run** the tests, then `./gradlew :mangaworld:assembleNoFirebaseDebug :animeworld:assembleNoFirebaseDebug :novelworld:assembleNoFirebaseDebug`. Expected: PASS.
- [ ] **Step 5: Commit** `feat(settings): content & reading one-page redesign with swipe demo`

### Task 4: Biometrics (A)

**Files:**
- Create: `kmpuiviews/src/commonMain/kotlin/com/programmersbox/kmpuiviews/presentation/settings/security/LockSummary.kt`
- Modify: `kmpuiviews/src/androidMain/kotlin/com/programmersbox/kmpuiviews/presentation/settings/security/SecurityScreen.android.kt`
- Modify: `kmpuiviews/src/jvmMain/kotlin/com/programmersbox/kmpuiviews/presentation/settings/security/SecurityScreen.jvm.kt`
- Create: `kmpuiviews/src/commonMain/kotlin/com/programmersbox/kmpuiviews/presentation/settings/security/TryLockCard.kt` (shared by both actuals)
- Modify: `kmpuiviews/src/commonMain/kotlin/com/programmersbox/kmpuiviews/presentation/settings/security/SecurityScreen.kt` (title "App lock")
- Test: `kmpuiviews/src/commonTest/kotlin/com/programmersbox/kmpuiviews/settings/LockSummaryTest.kt`

**Interfaces:**
- Produces:
  - `enum class LockSummary { Off, Biometric, Credential, Both }`.
  - `fun lockSummary(strong: Boolean, credential: Boolean): LockSummary`.
  - `@Composable fun TryLockCard(onTest: (onResult: (Boolean) -> Unit) -> Unit)`.

- [ ] **Step 1: Write failing tests** for all four combinations of `lockSummary` (false/false gives Off, true/false gives Biometric, false/true gives Credential, true/true gives Both).
- [ ] **Step 2: Run** `./gradlew :kmpuiviews:jvmTest --tests "*LockSummaryTest*"`. Expected: FAIL.
- [ ] **Step 3: Implement** the hero card, the "Unlock with" rows with Ready / "Not set up · Set up ›" pills, and the Try it card, per the spec section "Biometrics (A)".
  - Enroll intent: `Settings.ACTION_BIOMETRIC_ENROLL` with `EXTRA_BIOMETRIC_AUTHENTICATORS_ALLOWED = BIOMETRIC_STRONG` on API 30+, `ACTION_SECURITY_SETTINGS` below.
  - The scan line runs while the prompt is open. Success: green check. Failure: shake via an `Animatable` offset with keyframes ±7 dp. Reset after 1600 ms.
  - JVM actual: `TryLockCard` only.
- [ ] **Step 4: Run** the tests, then `./gradlew :mangaworld:assembleNoFirebaseDebug :mangaworld:desktop:compileKotlinJvm`. Expected: PASS.
- [ ] **Step 5: Commit** `feat(settings): app lock status hero, method pills and try-it card`

### Task 5: Layout (D)

**Files:**
- Modify: `kmpuiviews/src/commonMain/kotlin/com/programmersbox/kmpuiviews/presentation/settings/behavior/LayoutScreen.kt`
- Create: `kmpuiviews/src/commonMain/kotlin/com/programmersbox/kmpuiviews/presentation/settings/behavior/LayoutPreview.kt`
- Modify: `kmpuiviews/src/commonMain/kotlin/com/programmersbox/kmpuiviews/presentation/settings/general/GeneralSettings.kt` (replace `GridTypeSettings`, `DetailPaneSettings` and `NavigationBarSettings` with tile versions; keep `MultipleActionsSetting`)
- Modify: `kmpuiviews/src/androidMain/kotlin/com/programmersbox/kmpuiviews/presentation/settings/CustomSettings.kt` (`ScreensaverTypeSettings`: a horizontal selectable card row replaces the dialog)
- Test: `kmpuiviews/src/commonTest/kotlin/com/programmersbox/kmpuiviews/settings/LayoutPreviewTest.kt`

**Interfaces:**
- Produces:
  - `internal fun previewColumns(grid: GridChoice, tablet: Boolean): Int` with values: phone FullAdaptive 4, Adaptive 3, Fixed 3; tablet FullAdaptive 8, Adaptive 6, Fixed 5.
  - `@Composable fun LayoutPreview(grid: GridChoice, listDetail: Boolean, floating: Boolean, middle: MiddleNavigationAction, multiple: MiddleMultipleActions?, modifier: Modifier = Modifier)`.

- [ ] **Step 1: Write failing tests** asserting all six `previewColumns` values.
- [ ] **Step 2: Run** `./gradlew :kmpuiviews:jvmTest --tests "*LayoutPreviewTest*"`. Expected: FAIL.
- [ ] **Step 3: Implement**
  - The preview is sticky at the top and holds the Phone/Tablet toggle (local state).
  - Covers are `LazyVerticalGrid(GridCells.Fixed(previewColumns))` items with `animateItem()`, `userScrollEnabled = false`.
  - Detail pane width animates 0 → 45% on Tablet when list-detail is on.
  - The nav bar morphs via `animateDpAsState` for horizontal and bottom padding plus the corner, with `spring(dampingRatio = 0.7f)`.
  - Grid tiles show three drawn mini-grids and a description line. Copy: "As many columns as fit. Covers keep their size." / "Columns adjust, covers can grow." / "3 on phones, 5 on medium, 6 on large screens."
  - Navigation: Floating/Docked tiles, middle chips with the `MiddleNavigationAction.item?.icon`, and `MultipleActionsSetting` inside `AnimatedVisibility(expandVertically)`.
- [ ] **Step 4: Run** the tests, then `./gradlew :mangaworld:assembleNoFirebaseDebug :mangaworld:desktop:compileKotlinJvm`. Expected: PASS.
- [ ] **Step 5: Commit** `feat(settings): layout live preview with picture tiles`

### Task 6: Shared theme scheme builder

**Files:**
- Modify: `kmpuiviews/src/commonMain/kotlin/com/programmersbox/kmpuiviews/theme/OtakuColorScheme.kt`
- Modify: `kmpuiviews/src/commonMain/kotlin/com/programmersbox/kmpuiviews/presentation/settings/qrcode/QrCode.kt:212` (unchanged behavior)

**Interfaces:**
- Produces:
  - `@Composable fun themeColorScheme(themeColor: ThemeColor, dark: Boolean, amoled: Boolean, expressive: Boolean, style: PaletteStyle): ColorScheme`. These are the same branches as `generateColorScheme` today: Dynamic via `createColorScheme` with the AMOLED copy, Ugly/MyEyes fixed, others `rememberDynamicColorScheme(SPEC_2025)`.
  - `@Composable fun generateColorScheme(settingsHandling: NewSettingsHandling, animate: Boolean = true): ColorScheme`. It wraps the result in `animateColorScheme` only when `animate`.

- [ ] **Step 1: Refactor** `generateColorScheme` to call `themeColorScheme`. Make no behavior change for the default `animate = true`.
- [ ] **Step 2: Run** `./gradlew :kmpuiviews:jvmTest :mangaworld:assembleNoFirebaseDebug`. Expected: PASS.
- [ ] **Step 3: Commit** `refactor(theme): extract themeColorScheme builder`

### Task 7: Theme & Colors screen (E)

**Files:**
- Modify: `kmpuiviews/src/commonMain/kotlin/com/programmersbox/kmpuiviews/presentation/settings/general/ThemeSettingsScreen.kt`
- Create: `kmpuiviews/src/commonMain/kotlin/com/programmersbox/kmpuiviews/presentation/settings/general/theme/ThemePreview.kt`
- Create: `kmpuiviews/src/commonMain/kotlin/com/programmersbox/kmpuiviews/presentation/settings/general/theme/ThemeCircles.kt`
- Create: `kmpuiviews/src/commonMain/kotlin/com/programmersbox/kmpuiviews/presentation/settings/general/theme/DetailsPaletteSection.kt`
- Create: `kmpuiviews/src/commonMain/kotlin/com/programmersbox/kmpuiviews/presentation/settings/general/theme/ColorBlindSection.kt`
- Test: `kmpuiviews/src/commonTest/kotlin/com/programmersbox/kmpuiviews/settings/ThemeChoicesTest.kt`

**Interfaces:**
- Consumes: `themeColorScheme(...)` (Task 6). Use the color-blind matrix from `presentation/components/ColorFilterUtils.kt`.
- Produces:
  - `internal val themeChoices: List<ThemeColor>` = `ThemeColor.entries - ThemeColor.Custom`, in declaration order.
  - `internal fun themeLabel(t: ThemeColor): String` gives "Wallpaper" for Dynamic, "My eyes" for MyEyes, and `name` otherwise.

- [ ] **Step 1: Write failing tests**
  - `themeChoices` has size 9, does not contain Custom, and has Dynamic first.
  - `themeLabel(Dynamic) == "Wallpaper"`.
  - `themeLabel(MyEyes) == "My eyes"`.
- [ ] **Step 2: Run** `./gradlew :kmpuiviews:jvmTest --tests "*ThemeChoicesTest*"`. Expected: FAIL.
- [ ] **Step 3: Implement**, following the spec section "Theme & Colors (E)" in order: preview, Color (circles + Palette style chips), Mode, AMOLED/Expressive, Details screen, Accessibility.
  - Preview: 230 dp, `shapes.extraLarge`. It draws light and dark halves from `themeColorScheme(choice, false/true, amoled, expressive, style)`.
  - The inactive half is dimmed with an animated `ColorMatrix` (saturation 0.45, then scale RGB by 0.82) applied via `drawWithContent` with `ColorFilter.colorMatrix`.
  - `Crossfade` on the theme color.
  - Circles: a 5-wide `FlowRow`. The quadrant fill comes from that theme's primary / primaryContainer / dark secondaryContainer. Selected circles animate the corner 50% → 16 dp with the check in `AnimatedVisibility(scaleIn())`.
  - The AMOLED row is enabled only when the effective mode is dark.
  - Details sample: fixed sample colors per `PaletteSwatchType` (`Vibrant 0xFFD94F3D`, `Muted 0xFF5A7690`, `Dominant 0xFF2E5E8C`, `LightVibrant 0xFFF2B134`, `DarkVibrant 0xFF7A1F14`, `LightMuted 0xFFA9BCCB`, `DarkMuted 0xFF1D2C3E`), passed to `rememberDynamicColorScheme(style = paletteStyle)`.
- [ ] **Step 4: Run** the tests, then `./gradlew :mangaworld:assembleNoFirebaseDebug :mangaworld:desktop:compileKotlinJvm`. Expected: PASS.
- [ ] **Step 5: Commit** `feat(settings): theme & colors screen with big preview and color circles`

### Task 8: Peel geometry and controller (pure logic)

**Files:**
- Create: `kmpuiviews/src/commonMain/kotlin/com/programmersbox/kmpuiviews/theme/peel/PeelGeometry.kt`
- Create: `kmpuiviews/src/commonMain/kotlin/com/programmersbox/kmpuiviews/theme/peel/PeelController.kt`
- Test: `kmpuiviews/src/commonTest/kotlin/com/programmersbox/kmpuiviews/theme/peel/PeelGeometryTest.kt`, `PeelControllerTest.kt`

**Interfaces:**
- Produces:
  - `data class PeelShapes(val remaining: List<Offset>, val flap: List<Offset>)`.
  - `fun peelShapes(size: Size, progress: Float, rtl: Boolean): PeelShapes`. Corner: top-end. Fold distance `d = progress * 1.05f * hypot(w, h)` along the unit vector from the corner toward the opposite bottom corner. `remaining` is the rect clipped to the far half-plane. `flap` is the near part reflected across the fold line. Use the same math as `fun.js` `peel`.
  - `class PeelController<T>(initial: T, snapshot: suspend () -> ImageBitmap?)`:
    - `val displayed: T` (state).
    - `val overlay: ImageBitmap?` (state).
    - `val progress: Float` (state).
    - `suspend fun change(target: T, animate: suspend (onFrame: (Float) -> Unit) -> Unit)`.

- [ ] **Step 1: Write failing tests**
  - `progressZeroKeepsWholeRect`: `remaining` equals the 4 corners and `flap` is empty.
  - `progressOneRemovesAll`: `remaining` is empty.
  - `halfwayFlapMirrorsAcrossFold`: every flap point lies on the far side of the fold line.
  - `rtlMirrorsCorner`: at progress 0.1, `remaining` lacks the point (0,0) and contains (w,0).
  - `PeelControllerTest.snapshotFailureAppliesInstantly`: when snapshot returns null, `displayed == target` and `overlay == null` right after `change`.
  - `PeelControllerTest.restartMidPeelJumpsToLatest`: start change A with an animation that suspends; call change B. Then `displayed == B`, a fresh overlay is taken, and A's job is cancelled.
- [ ] **Step 2: Run** `./gradlew :kmpuiviews:jvmTest --tests "*Peel*"`. Expected: FAIL.
- [ ] **Step 3: Implement.** The controller cancels the in-flight job, snapshots, sets `displayed`, runs `animate`, then clears `overlay` in `finally`.
- [ ] **Step 4: Run** the tests from Step 2. Expected: PASS.
- [ ] **Step 5: Commit** `feat(theme): peel geometry and controller`

### Task 9: Sticker peel in OtakuMaterialTheme

**Files:**
- Modify: `kmpuiviews/src/commonMain/kotlin/com/programmersbox/kmpuiviews/theme/OtakuTheme.kt`
- Create: `kmpuiviews/src/commonMain/kotlin/com/programmersbox/kmpuiviews/theme/peel/PeelOverlay.kt`

**Interfaces:**
- Consumes: `generateColorScheme(handling, animate = false)` (Task 6); `PeelController`, `peelShapes` (Task 8).
- Produces: `@Composable fun Modifier.peelOverlay(controller: PeelController<*>, oldColors: ColorScheme?): Modifier`.

- [ ] **Step 1: Implement**
  - In `OtakuMaterialTheme`: `val layer = rememberGraphicsLayer()`.
  - The content `Box` uses `drawWithContent { layer.record { this@drawWithContent.drawContent() }; drawLayer(layer) }`, then `.peelOverlay(...)`.
  - The target scheme comes from `generateColorScheme(handling, animate = false)`. `LaunchedEffect(target)` calls `controller.change(target) { onFrame -> Animatable(0f).animateTo(1f, tween(1000, easing = EaseInOutCubic)) { onFrame(value) } }`. `MaterialExpressiveTheme(colorScheme = controller.displayed)`.
  - Overlay draw:
    - `clipPath(path(remaining)) { drawImage(overlay) }`.
    - Flap: `drawPath(path(flap), Brush.linearGradient(oldColors.surfaceContainerHighest, oldColors.surfaceContainerLow))`, with alpha `1 - max(0, (p - 0.9) / 0.1)`.
    - Shadow: the same path drawn offset (-6, 8) dp in black at alpha 0.2 before the flap.
  - RTL comes from `LocalLayoutDirection`.
- [ ] **Step 2: Run** `./gradlew :kmpuiviews:jvmTest :mangaworld:assembleNoFirebaseDebug :animeworld:assembleNoFirebaseDebug :mangaworld:desktop:compileKotlinJvm`. Expected: PASS.
- [ ] **Step 3: Commit** `feat(theme): sticker peel when the theme changes`

### Task 10: Device and desktop verification

- [ ] **Step 1:** Build `:mangaworld:assembleNoFirebaseDebug` and `:animeworld:assembleNoFirebaseDebug`, then install on the Samsung with `adb -s R5CX12GDWPZ install -r <apk>` (the gradle install would hit every device).
- [ ] **Step 2:** On each app, check:
  - Theme & Colors: each circle, Light/Dark, AMOLED. The peel runs from the top-right corner and leaves no stuck overlay after rapid taps.
  - Content & Reading: swipe demo, download fold, history at -1.
  - AnimeWorld: the Player section shows. MangaWorld: it doesn't.
  - Layout: the preview reacts to every control.
  - App lock: Try it, plus the "Not set up" pill with fingerprint removed (if the device allows).
- [ ] **Step 3:** `./gradlew :mangaworld:desktop:run`: theme peel and Layout preview on desktop.
- [ ] **Step 4:** If a task changed module dependencies, run `CI=true ./gradlew ciModuleGraph` and commit it. Expected: none changed, so nothing to commit.
