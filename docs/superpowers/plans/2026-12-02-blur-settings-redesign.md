# Blur Settings Redesign Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Rebuild the Blur settings screen as approved proposal A, with Haze 2.2.0 Glass options, full Haze (frosted) options including Haze/Cupertino/Fluent materials, and the app nav bar hidden on this screen.

**Architecture:** New settings live in two JSON-backed `DataStoreHandlerObject`s (the existing `hazeGlassOptions`, extended, and a new `hazeBlurOptions`), next to the existing proto prefs for Native, Liquid Glass and `useProgressive`. Pure Kotlin models and a material catalog carry defaults and ranges and are unit-tested in `commonTest`. The screen is split into stateless composables (rows, preview, cards, per-kind sections) that take values and callbacks, wired to the datastore in `BlurSettingsScreen`.

**Tech Stack:** Kotlin Multiplatform, Compose Multiplatform (Material 3 Expressive), Haze 2.2.0 (`haze-blur`, `haze-glass`, `haze-blur-materials`), kotlinx.serialization, Koin, `runComposeUiTest` in `kmpuiviews/src/jvmTest`.

**Spec:** `docs/superpowers/specs/2026-12-02-blur-settings-redesign-design.md` (mockup: `docs/superpowers/specs/2026-12-02-blur-settings-redesign-mockup.html`)

## Global Constraints

- Haze version `2.2.0` (`gradle/common.versions.toml`, `haze = "2.2.0"`).
- Native blur keeps "no fallback" behavior: never add Haze or API-level fallback branches to the Native path.
- Existing saved settings must keep working: old `haze_glass_options` JSON without the new fields decodes with the new defaults.
- Every lazy item / sticky header uses `Modifier.animateItem()` (project rule).
- Local builds use the `noFirebase` flavor. Install on one device with `assemble` + `adb -s <serial> install`, not `installDebug`.
- Copy, ranges and defaults are the spec's tables, verbatim.
- Do not touch the unused `BlurType` proto field.

## Review Focus

1. Upgrading with an old `haze_glass_options` JSON in the store → decodes, new fields at defaults (Task 2 test).
2. A stored material id that no longer exists (typo, removed style) → falls back to `M3`, no crash (Task 2 test).
3. `setBlurKind` given a non-`RoundedCornerShape` glass shape (e.g. `CircleShape` is fine, a `GenericShape` is not) → falls back to `GlassDefaults.continuousShape`, no `ClassCastException` (Task 3 test).
4. Fade length 10% with Fade curve Linear/Ease → gradient stops stay monotonic and within 0..1 (Task 3 test).
5. Turning Show blur off while More options is open, then on → More options state is kept and no animation glitch; Reset all while More options is open resets values without collapsing it (Task 6 test).

---

### Task 1: Haze 2.2.0 and materials dependency

**Files:**
- Modify: `gradle/common.versions.toml` (`haze` version; add `"haze-materials"` to `hazeLibs` bundle)
- Modify: `kmpuiviews/src/commonMain/kotlin/com/programmersbox/kmpuiviews/presentation/components/blurkind/BlurKindModifier.kt:131-134` (shape cast)

**Interfaces:**
- Produces: `haze-blur-materials` on the `kmpuiviews` classpath (package `dev.chrisbanes.haze.blur.materials`: `HazeMaterials`, `CupertinoMaterials`, `FluentMaterials`).

- [ ] **Step 1: Bump `haze` to `2.2.0` and add `"haze-materials"` to the `hazeLibs` bundle.**
- [ ] **Step 2: Replace `shape(liquidGlassShape() as RoundedCornerShape)` with a call to `glassShape(liquidGlassShape(), continuous = true)` (temporary `true`; Task 3 wires the setting).** Add `internal fun glassShape(shape: Shape, continuous: Boolean): CornerBasedShape` in `BlurKindHazeGlass.kt`: a `RoundedCornerShape` maps to `ContinuousRoundedCornerShape(topStart, topEnd, bottomEnd, bottomStart)` when `continuous`, otherwise itself; any other shape maps to `GlassDefaults.continuousShape`. The `GlassStyleScope.shape` overloads take `RoundedCornerShape` or `ContinuousRoundedCornerShape`; branch on the result type.
- [ ] **Step 3: Fix any 2.2.0 API breaks the compiler reports.**
Run: `./gradlew :kmpuiviews:compileKotlinJvm :mangaworld:assembleNoFirebaseDebug :animeworld:assembleNoFirebaseDebug :novelworld:assembleNoFirebaseDebug`
Expected: BUILD SUCCESSFUL.
- [ ] **Step 4: Commit** `build(haze): bump to 2.2.0 and add materials`

### Task 2: Settings models, material catalog, storage

**Files:**
- Create: `kmpuiviews/src/commonMain/kotlin/com/programmersbox/kmpuiviews/presentation/components/blurkind/BlurOptions.kt`
- Create: `kmpuiviews/src/commonMain/kotlin/com/programmersbox/kmpuiviews/presentation/components/blurkind/HazeMaterialCatalog.kt`
- Modify: `.../blurkind/BlurKindHazeGlass.kt` (`HazeOptionsInfo` new fields)
- Test: `kmpuiviews/src/commonTest/kotlin/com/programmersbox/kmpuiviews/blurkind/BlurOptionsTest.kt`, `.../blurkind/HazeMaterialCatalogTest.kt`

**Interfaces:**
- Produces:
  - `@Serializable enum class BlurQuality { Performance, Balanced, Quality }` with `fun BlurQuality.toHazeMode(): HazePerformanceMode` (`Performance` → `HazePerformanceMode.Performance`, `Balanced` → `.Balanced`, `Quality` → `.Quality`).
  - `@Serializable enum class FadeCurve { Linear, Ease }`
  - `@Serializable data class HazeBlurOptionsInfo(val materialId: String = "M3", val blurRadius: Float = 20f, val tint: Float = 0f, val noise: Float = 0.15f, val opacity: Float = 1f, val fadeLength: Float = 1f, val fadeCurve: FadeCurve = FadeCurve.Ease, val quality: BlurQuality = BlurQuality.Performance)` with `fun withMaterial(id: String): HazeBlurOptionsInfo` (sets `materialId`, `blurRadius`, `tint`, `noise` from the catalog) and `val isEdited: Boolean` (any of radius/tint/noise differs from the material's).
  - `val hazeBlurOptions: DataStoreHandlerObject<String, HazeBlurOptionsInfo>` key `"haze_blur_options"`, same JSON mapping as `hazeGlassOptions`.
  - `HazeOptionsInfo` new fields with defaults: `continuousCorners = true`, `quality = BlurQuality.Performance`, `rimIntensity = 0.7f`, `rimWidth = 1f`, `rimSides = 0f`, `outlineStrength = 0.58f`, `outlineWidth = 0.7f`, `outlineTopBottom = 0.42f`. `specularExponent` default stays `GlassDefaults.specularExponent` (24).
  - `enum class TintSource { Surface, Gray, Accent }`
  - `data class HazeMaterial(val id: String, val name: String, val blurRadius: Float, val tint: Float, val noise: Float, val tintSource: TintSource, val api: String)`
  - `data class HazeMaterialFamily(val id: String, val name: String, val blurb: String, val defaultId: String, val materials: List<HazeMaterial>)`
  - `object HazeMaterialCatalog { val families: List<HazeMaterialFamily>; fun byId(id: String): HazeMaterial /* unknown → M3 */; fun familyOf(id: String): HazeMaterialFamily }` with the spec's table values (tints as fractions, noise as fractions) and ids `M3`, `Haze.UltraThin`…`Haze.UltraThick`, `Cupertino.UltraThin`…`Cupertino.Thick`, `Fluent.Acrylic`, `Fluent.AcrylicBase`, `Fluent.ThinAcrylic`, `Fluent.AccentAcrylic`, `Fluent.AccentAcrylicBase`, `Fluent.Mica`, `Fluent.MicaAlt`. Family blurbs from the mockup.
  - `object BlurRanges` constants for every slider range in the spec (e.g. `HAZE_RADIUS = 0f..240f`, `RIM_WIDTH = 0f..4f`, `SPECULAR_EXPONENT = 1f..64f`).

- [ ] **Step 1: Write failing tests**

```kotlin
@Test fun oldGlassJsonDecodesWithNewDefaults() {
    val old = """{"refractionStrength":0.5,"blurRadius":30}"""
    val info = Json.decodeFromString<HazeOptionsInfo>(old)
    assertEquals(0.5f, info.refractionStrength); assertEquals(30, info.blurRadius)
    assertTrue(info.continuousCorners); assertEquals(0.7f, info.rimIntensity)
    assertEquals(0.42f, info.outlineTopBottom); assertEquals(BlurQuality.Performance, info.quality)
}
@Test fun specularExponentDefaultFitsRange() {
    assertTrue(HazeOptionsInfo().specularExponent in BlurRanges.SPECULAR_EXPONENT)
}
@Test fun withMaterialCopiesMaterialValues() {
    val i = HazeBlurOptionsInfo().withMaterial("Fluent.Mica")
    assertEquals(240f, i.blurRadius); assertEquals(0.92f, i.tint); assertEquals(0f, i.noise); assertFalse(i.isEdited)
    assertTrue(i.copy(tint = 0.5f).isEdited)
}
@Test fun unknownMaterialFallsBackToM3() {
    assertEquals("M3", HazeMaterialCatalog.byId("Nope.Gone").id)
    assertEquals("M3", HazeMaterialCatalog.familyOf("Nope.Gone").id)
}
@Test fun catalogMatchesSpec() {
    assertEquals(listOf("M3","Haze","Cupertino","Fluent"), HazeMaterialCatalog.families.map { it.id })
    assertEquals(listOf(0.35f,0.6f,0.73f,0.83f,0.92f), HazeMaterialCatalog.families[1].materials.map { it.tint })
    assertEquals(listOf(0.44f,0.7f,0.82f,0.97f), HazeMaterialCatalog.families[2].materials.map { it.tint })
    assertEquals("Haze.Regular", HazeMaterialCatalog.families[1].defaultId)
    assertEquals("Fluent.Acrylic", HazeMaterialCatalog.families[3].defaultId)
    assertEquals(TintSource.Accent, HazeMaterialCatalog.byId("Fluent.AccentAcrylic").tintSource)
}
@Test fun qualityMapsToHazeModes() {
    assertEquals(HazePerformanceMode.Balanced, BlurQuality.Balanced.toHazeMode())
}
```

- [ ] **Step 2: Run, expect FAIL (unresolved references).** `./gradlew :kmpuiviews:jvmTest --tests "*blurkind*"`
- [ ] **Step 3: Implement the interfaces above.**
- [ ] **Step 4: Run, expect PASS.** Same command.
- [ ] **Step 5: Commit** `feat(blur): add haze blur options, glass 2.2 fields and material catalog`

### Task 3: Apply the settings when drawing

**Files:**
- Modify: `.../blurkind/BlurKindHaze.kt`, `.../blurkind/BlurKindHazeGlass.kt`, `.../blurkind/BlurKindModifier.kt`
- Create: `.../blurkind/HazeProgressive.kt`
- Modify call sites that pass `progressive(...)` into `setBlurKind`'s `hazeScope`: `presentation/favorite/FavoriteScreen.kt:298`, `presentation/history/HistoryScreen.kt:399`, `presentation/globalsearch/GlobalSearchScreen.kt:229`, `presentation/recent/RecentScreen.kt:200`, `animeworld/shared/.../videoplayer/PlayerChrome.kt:406`, `mangaworld/shared/.../reader/ReaderCompose.kt:597`, `novelworld/shared/.../reader/ReaderCompose.kt:235`, plus any other `progressive(` inside a `setBlurKind` lambda found by grep.
- Test: `kmpuiviews/src/commonTest/kotlin/com/programmersbox/kmpuiviews/blurkind/HazeProgressiveTest.kt`, `.../blurkind/GlassShapeTest.kt`

**Interfaces:**
- Consumes: Task 2 models, `glassShape` from Task 1.
- Produces:
  - `BlurKindHazeState` gains `val options: HazeBlurOptionsInfo` and `fun progressive(strongAtTop: Boolean): HazeProgressive?` (null when `useProgressive` is false).
  - `internal fun fadeStops(curve: FadeCurve, length: Float, steps: Int = 8): List<Pair<Float, Float>>` — (position 0..1, intensity) pairs: intensity 1 at position 0, 0 at `length.coerceIn(0.1f, 1f)` and beyond; Ease uses `EaseOut`.
  - `@Composable fun rememberHazeMaterialStyle(id: String): HazeBlurStyle` — `M3` → `HazeBlurStyle.Material3()`, others → the catalog's library call.
  - `BlurKindHazeGlassState` gains `val continuousCorners: Boolean` and `val quality: BlurQuality`.

- [ ] **Step 1: Write failing tests**

```kotlin
@Test fun fadeStopsAreMonotonicAndClamped() {
    for (curve in FadeCurve.entries) for (len in listOf(0f, 0.1f, 0.5f, 1f, 2f)) {
        val s = fadeStops(curve, len)
        assertEquals(0f to 1f, s.first())
        assertTrue(s.zipWithNext().all { (a, b) -> b.first >= a.first && b.second <= a.second })
        assertTrue(s.all { it.first in 0f..1f && it.second in 0f..1f })
        assertEquals(0f, s.last().second)
    }
}
@Test fun easeKeepsMoreBlurMidway() {
    val lin = fadeStops(FadeCurve.Linear, 1f); val ease = fadeStops(FadeCurve.Ease, 1f)
    assertTrue(ease[ease.size / 2].second > lin[lin.size / 2].second)
}
@Test fun glassShapeConvertsAndFallsBack() {
    assertIs<ContinuousRoundedCornerShape>(glassShape(RoundedCornerShape(12.dp), continuous = true))
    assertIs<RoundedCornerShape>(glassShape(RoundedCornerShape(12.dp), continuous = false))
    assertEquals(GlassDefaults.continuousShape, glassShape(GenericShape { _, _ -> }, continuous = true))
}
```

- [ ] **Step 2: Run, expect FAIL.** `./gradlew :kmpuiviews:jvmTest --tests "*blurkind*"`
- [ ] **Step 3: Implement.**
  - Haze state: collect `hazeBlurOptions`; style = `rememberHazeMaterialStyle(id).then { blurRadius(o.blurRadius.dp); noiseFactor(o.noise); alpha(o.opacity); if (o.tint != material.tint) colorEffects(listOf(HazeColorEffect.tint(tintColor(material.tintSource).copy(alpha = o.tint)))) }`. `tintColor`: Surface → `colorScheme.surface`, Gray → `Color(0xFFA6A6A6)` light / `Color(0xFF252525)` dark (dark = surface luminance < 0.5), Accent → `colorScheme.primaryContainer`.
  - `progressive(strongAtTop)`: `HazeProgressive.forShader { size -> LinearGradientShader(...) }` built from `fadeStops(o.fadeCurve, o.fadeLength)` over the height, reversed when `!strongAtTop`.
  - Call sites: replace the literal `progressive(HazeProgressive.verticalGradient(...))` with `progressive(blurKindState.hazeState.progressive(strongAtTop = <true for top bars, false for bottom>))`, keeping each site's current direction.
  - `setBlurKind`: Haze `performanceMode = hazeState.options.quality.toHazeMode()`; drop the `if (!useProgressive) progressive(null)` line (handled by the helper returning null). HazeGlass: `shape(glassShape(liquidGlassShape(), continuousCorners))`, `performanceMode = quality.toHazeMode()`.
  - Glass style: add `rimHighlight(rimIntensity, rimWidth.dp, rimSides)` and `edgeOutline(Color.Black.copy(alpha = outlineStrength), outlineWidth.dp, outlineTopBottom)`; `specularExponent` no longer clamped by UI.
- [ ] **Step 4: Run tests, expect PASS; build all apps.** `./gradlew :kmpuiviews:jvmTest --tests "*blurkind*" :mangaworld:assembleNoFirebaseDebug :animeworld:assembleNoFirebaseDebug :novelworld:assembleNoFirebaseDebug`
- [ ] **Step 5: Commit** `feat(blur): apply haze materials, quality, fade and glass edges`

### Task 4: Setting rows and More options section

**Files:**
- Create: `kmpuiviews/src/commonMain/kotlin/com/programmersbox/kmpuiviews/presentation/settings/general/blur/BlurSettingRows.kt`
- Test: `kmpuiviews/src/jvmTest/kotlin/com/programmersbox/kmpuiviews/presentation/settings/blur/BlurSettingRowsTest.kt`

**Interfaces:**
- Produces (all stateless, Material 3 segmented list styling with `ListItemDefaults.segmentedShapes(index, count)`):
  - `@Composable fun BlurSliderRow(label: String, value: Float, default: Float, range: ClosedFloatingPointRange<Float>, step: Float, format: (Float) -> String, onValueChange: (Float) -> Unit, modifier: Modifier = Modifier, help: String? = null, badge: String? = null, shapes: ListItemShapes? = null)` — shows `format(value)`, a 4 dp dot under the track at `default`, and a reset `IconButton` (content description `"Reset $label"`) inside `AnimatedVisibility(value != default, enter = scaleIn(spring()))` that calls `onValueChange(default)`. Values snap to `step`.
  - `@Composable fun <T> BlurSegmentedRow(label: String, options: List<Pair<T, String>>, selected: T, default: T, onSelect: (T) -> Unit, modifier: Modifier = Modifier, help: String? = null, warning: String? = null, badge: String? = null)`
  - `@Composable fun BlurSwitchRow(label: String, checked: Boolean, default: Boolean, onCheckedChange: (Boolean) -> Unit, modifier: Modifier = Modifier)`
  - `@Composable fun MoreOptionsSection(expanded: Boolean, count: Int, onToggle: () -> Unit, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit)` — button text `"More options ($count)"` / `"Fewer options ($count)"`, chevron rotated by `animateFloatAsState(if (expanded) 180f else 0f)`, content in `AnimatedVisibility(expanded, enter = slideInVertically { -it } + expandVertically(expandFrom = Alignment.Top), exit = slideOutVertically { -it } + shrinkVertically(shrinkTowards = Alignment.Top))`.
  - `@Composable fun BlurGroupHeader(title: String, badge: String? = null)`

- [ ] **Step 1: Write failing tests** (`runComposeUiTest`):
  - `resetHiddenAtDefaultShownWhenChanged`: slider at default → no node with content description `"Reset Blur radius"`; set value 30 → node exists; click → `onValueChange(20f)` received.
  - `valueTextUsesFormat`: value 24f with `{ "${it.roundToInt()} dp" }` → text `"24 dp"` displayed.
  - `moreOptionsTogglesContent`: collapsed → `"More options (6)"` shown, child text absent; click → `onToggle` called; with `expanded = true` → child text shown and `"Fewer options (6)"`.
  - `segmentedWarningShown`: `warning = "Performance quality draws these as circular. Pick Balanced or Quality to see them."` → text displayed.
- [ ] **Step 2: Run, expect FAIL.** `./gradlew :kmpuiviews:jvmTest --tests "*BlurSettingRowsTest*"`
- [ ] **Step 3: Implement.**
- [ ] **Step 4: Run, expect PASS.**
- [ ] **Step 5: Commit** `feat(blur-settings): add setting rows and more options section`

### Task 5: Preview stage, Show blur hero, look cards

**Files:**
- Create: `.../presentation/settings/general/blur/BlurPreviewStage.kt`, `.../blur/BlurKindCards.kt`
- Test: `kmpuiviews/src/jvmTest/kotlin/com/programmersbox/kmpuiviews/presentation/settings/blur/BlurKindCardsTest.kt`

**Interfaces:**
- Consumes: `rememberBlurKindState`, `setBlurKind`, `setBlurKindSource`, `BlurKindState.hazeState.progressive` (Task 3).
- Produces:
  - `@Composable fun BlurPreviewStage(blurKindState: BlurKindState, modifier: Modifier = Modifier)` — 230 dp, `Modifier.clip(MaterialTheme.shapes.extraLarge)` on the parent; inside, an auto-scrolling (`rememberInfiniteTransition`, ~30 s per loop, paused when reduced motion is on) grid of 15 placeholder covers (gradient + title) as the blur source, a top bar labelled "Recent" and a 4-item bottom nav (Recent, All, Favorites, Settings), both with `setBlurKind` (top bar strong at top, bottom bar strong at bottom). Glass kinds pass a `RoundedCornerShape(18.dp)` floating shape with horizontal 10–14 dp inset; the inset/corner animate with `animateDpAsState`.
  - `@Composable fun ShowBlurHero(checked: Boolean, onCheckedChange: (Boolean) -> Unit)` — copy "Show blur" / "Bars and sheets let the page show through".
  - `@Composable fun BlurKindCarousel(selected: BlurKind, onSelect: (BlurKind) -> Unit)` — `LazyRow` of cards with `Modifier.animateItem()`, copy from the spec's card table, selected state animated with `animateColorAsState` and corner `animateDpAsState(20.dp → 28.dp)`, check icon in `AnimatedVisibility(scaleIn)`, `Modifier.semantics { selected = … }`.

- [ ] **Step 1: Write failing test** `selectingCardCallsOnSelect`: render `BlurKindCarousel(BlurKind.Native, onSelect)`; assert node with text `"Haze Glass"` exists and click → `onSelect(BlurKind.HazeGlass)`; assert the `"Native"` card `isSelected()`.
- [ ] **Step 2: Run, expect FAIL.** `./gradlew :kmpuiviews:jvmTest --tests "*BlurKindCardsTest*"`
- [ ] **Step 3: Implement.**
- [ ] **Step 4: Run, expect PASS.**
- [ ] **Step 5: Commit** `feat(blur-settings): add pinned preview stage and look cards`

### Task 6: Per-kind sections, Haze material picker, screen assembly, nav bar

**Files:**
- Create: `.../blur/NativeBlurSection.kt`, `.../blur/HazeBlurSection.kt`, `.../blur/HazeGlassSection.kt`, `.../blur/LiquidGlassSection.kt`, `.../blur/HazeMaterialPicker.kt`
- Modify: `kmpuiviews/src/commonMain/kotlin/com/programmersbox/kmpuiviews/presentation/settings/general/BlurSettingsScreen.kt` (replace body; delete the dialog, `HazeOptions`, `HazeGlassOptions`, `HazeSettingsList`, `FloatSetting`, `IntSetting` if no other users — grep first)
- Modify: `sharedcomponents/src/commonMain/kotlin/com/programmersbox/sharedcomponents/components/BarUtils.kt` (add `HideNavBarFromTransitionStart`), `kmpuiviews/.../dailyoverview/DailyOverviewScreen.kt` (use the shared one, delete the private copy)
- Test: `kmpuiviews/src/jvmTest/kotlin/com/programmersbox/kmpuiviews/presentation/settings/blur/HazeBlurSectionTest.kt`

**Interfaces:**
- Consumes: Tasks 2–5.
- Produces:
  - `@Composable fun HazeMaterialPicker(materialId: String, edited: Boolean, onSelect: (String) -> Unit)` — family `SingleChoiceSegmentedButtonRow` (tapping another family calls `onSelect(family.defaultId)`; tapping the current family does nothing), style `FilterChip`s in a `FlowRow` (hidden for `M3`), help line (`family.blurb` for M3, else `"${radius} dp blur, ${tint}% tint[, ${noise}% noise]."` plus `" Edited in More options."` when `edited`), and the `api` string in monospace.
  - `@Composable fun HazeBlurSection(options: HazeBlurOptionsInfo, progressive: Boolean, moreExpanded: Boolean, onOptions: (HazeBlurOptionsInfo) -> Unit, onProgressive: (Boolean) -> Unit, onToggleMore: () -> Unit)` — up front Material, Blur shape, Quality; More options (count 6 when progressive, 4 otherwise): Blur radius, Tint, Noise, Opacity, Fade length ("How much of the bar the fade covers", 10–100%), Fade curve.
  - `HazeGlassSection(options: HazeOptionsInfo, moreExpanded, onOptions, onToggleMore)` — basics + Corners (with the spec's warning when `continuousCorners && quality == Performance`) + Quality; More options groups Blur, Refraction, Light, Color, Rim highlight ("2.2" badge), Edge outline ("2.2" badge); note text from the spec.
  - `NativeBlurSection(...)` and `LiquidGlassSection(...)` with the spec's rows and Native's note.
  - `@Composable fun HideNavBarFromTransitionStart()` in `BarUtils.kt` (moved verbatim from `DailyOverviewScreen.kt`).
  - Screen: `HideNavBarFromTransitionStart()`; `LargeTopAppBar` "Blur"; `LazyColumn` with `ShowBlurHero`, a `stickyHeader` holding `BlurPreviewStage` (`Modifier.animateItem()`), then — inside `AnimatedVisibility(showBlur, expandVertically + fadeIn)` — `BlurKindCarousel`, a header row "`<Kind> settings`" + `TextButton("Reset all")` (disabled at defaults), then `AnimatedContent(blurKind)` with the section; off state shows the spec's off copy. `moreExpanded` is one `rememberSaveable` boolean shared by all kinds, not reset by Show blur or Reset all.
  - Reset all: Native → the four `NATIVE_BLUR_*_DEFAULT`s; Haze → `HazeBlurOptionsInfo()` and `useProgressive = true`; Haze Glass → `HazeOptionsInfo()`; Liquid Glass → 1, 12, 32, true, true.

- [ ] **Step 1: Write failing tests** (`runComposeUiTest`, stateful wrapper holding `HazeBlurOptionsInfo` in `mutableStateOf`):
  - `familyTapSelectsDefault`: start `M3`; click `"Cupertino"` → state `materialId == "Cupertino.Regular"`, `blurRadius == 24f`, `tint == 0.82f`.
  - `editedHintAppears`: start `Haze.Thin`, expanded; set tint via `onOptions(copy(tint = 0.3f))` → text containing `"Edited in More options."` shown.
  - `fadeRowsOnlyWhenProgressive`: expanded, `progressive = false` → `"Fade length"` absent and button reads `"Fewer options (4)"`; `true` → present, `"Fewer options (6)"`.
  - `moreOptionsSurvivesResetAllAndShowBlur` (screen content with fake setters): expanded, trigger Reset all → `"Fewer options"` still shown and values back to defaults; toggle Show blur off then on → `"Fewer options"` still shown.
- [ ] **Step 2: Run, expect FAIL.** `./gradlew :kmpuiviews:jvmTest --tests "*HazeBlurSectionTest*"`
- [ ] **Step 3: Implement.**
- [ ] **Step 4: Run, expect PASS, then full module tests and app builds.** `./gradlew :kmpuiviews:jvmTest :mangaworld:assembleNoFirebaseDebug :animeworld:assembleNoFirebaseDebug :novelworld:assembleNoFirebaseDebug :mangaworld:desktop:compileKotlinJvm`
- [ ] **Step 5: Commit** `feat(blur-settings): redesign screen with per-kind sections and haze materials`

### Task 7: Device and desktop check

**Files:** none (fixes go back into the owning task's files).

- [ ] **Step 1:** Assemble `:mangaworld:assembleNoFirebaseDebug`, install on one device: `adb -s <serial> install -r mangaworld/build/outputs/apk/noFirebase/debug/*.apk` (package `.noFirebase.debug`). Compare Room versions with the main checkout first if the device has the main app's data.
- [ ] **Step 2:** On device: open Settings → Blur. Check the nav bar slides away with the push and returns on back; preview corners are rounded with no blur past them; each kind's cards/sections match the mockup; More options slides in/out with no fade; Haze materials of all four families render and Mica looks near-opaque; Haze Glass Corners warning appears at Performance and disappears at Balanced; Quality changes take effect; Native unchanged. Screen-record one pass (`adb shell screenrecord`) at 5× animator scale for the motion.
- [ ] **Step 3:** Desktop: `./gradlew :mangaworld:desktop:run`, open Blur settings, confirm the screen renders and Haze/Haze Glass blur (Native stays a no-op on desktop).
- [ ] **Step 4:** Commit any fixes with `fix(blur-settings): …`.
