# Color vision correction (replaces color-blind filter)

Date: 2026-12-11
Mockup: `docs/mockups/colorblind-correction.html` (variant A chosen),
published at https://claude.ai/artifact/D4Uje6Rq4M7txQPKS4boR9

## Intent

The apps have a "Color blindness" setting, but it does the wrong thing. The matrices in
`kmpuiviews/designsystem/.../components/ColorFilterUtils.kt` are daltonize.org **simulation**
matrices, so the setting makes covers look the way a color-blind person already sees them. It
helps no one. It also only touches cover images, through about 14 separate `colorFilterBlind(...)`
call sites.

The user wants real correction with more control (how much correction to apply), and wants it
easier and simpler in code.

## Goals

- Real correction (daltonize) for Protanopia, Deuteranopia and Tritanopia.
- A **Strength** control (0–100%) so the user can choose how much correction to apply.
- A **Correct / Simulate** mode. Simulate stays available, now labeled for what it is.
- Applied **once at the root, to the entire screen**: text, buttons, theme colors, icons and
  images. This is how Android's own color-correction accessibility setting behaves.
- Works on Android and desktop (JVM) in MangaWorld, AnimeWorld and NovelWorld.

## Non-goals (this change)

- **Sheets, dialogs, menus and popups.** On Android each opens its own window, which the root
  filter does not reach (`ModalBottomSheet`, `AlertDialog`/`Dialog`, `DropdownMenu`, `Popup`, about
  270 call sites). They show uncorrected colors in this change. A follow-up adds a small
  `ColorVisionWindow()` helper that applies the same effect to its own window, starting with the
  shared sheet/dialog wrappers. Desktop is the same: with Compose Desktop's default popup
  layers, `Popup`, `DropdownMenu`, tooltips and dialogs draw outside the root layout node, so the
  root `graphicsLayer` does not filter them, and separate `DialogWindow`s are not covered either.
  They show uncorrected colors in this change and fold into the same `ColorVisionWindow()`
  follow-up.
- **Desktop window chrome.** The window border and resize background come from
  `NucleusDecoratedWindowTheme` in `DesktopUi.kt`, which wraps the window outside
  `OtakuMaterialTheme`. They stay unfiltered.
- **Video.** The AnimeWorld player uses a `SurfaceView` (except when blur is on), which draws
  outside Compose layers. Video is left uncorrected. The setting's description says so.
- **DynamicShaders.** The user's library cannot sample images or screen content today (its
  SKILL.md rule 5: no `uniform shader`). A "content mode" for it, which would allow linear-light
  correction or pattern overlays, is a later, separate project.
- Android TV app (`animeworldtv`) is not part of this change.

## Anti-goals

- Double-applying the filter anywhere (root plus a leftover per-image filter).
- Slowing down scrolling or the theme "peel" animation.
- A "correction" that is still really simulation.

## Constraints

- `AppInfo.minimumSdk` is 28. A color-filter `RenderEffect` needs Android 12 (API 31).
  **Android 9–11 get no correction.** The user chose to remove the per-image filters entirely
  rather than keep them as a fallback. On those versions the setting card is shown disabled with a
  line saying it needs Android 12 or newer.
- Desktop: Compose on Skiko has no common color-filter `RenderEffect`, but
  `org.jetbrains.skia.ImageFilter.makeColorFilter(...)` plus `asComposeRenderEffect()` gives one.
  So this needs a small `expect`/`actual` in core (`:kmpuiviews`). iOS is opt-in and only needs to
  compile (Skiko path works there too).
- Settings live in the protobuf `Settings` message (`datastore/src/commonMain/proto/settings.proto`).
  The next free field number is 54 (53 taken by chapterLanguageMode on develop). `optional` fields are already used (e.g. `nativeBlurRadius`).
- Configuration cache and non-transitive R classes apply as usual.

## Approaches considered

1. **Correction matrices, one root `RenderEffect` (chosen).** Daltonize plus strength folds into a
   single 4×5 color matrix. One `graphicsLayer { renderEffect = ... }` at the theme root filters the
   whole main window on the GPU. No new dependency, every control in the mockup works, least code.
2. **Shader overlay with DynamicShaders.** Rejected: an overlay cannot read the pixels beneath it,
   and blending works per channel, so it cannot move red–green differences into blue. On Android
   7–12 the library also draws through a `TextureView`, which would redraw every frame and take
   touches.
3. **Add a content mode to DynamicShaders first.** Allows effects a matrix cannot do (linear-light
   correction, patterns), but needs library work and is hard on the Android GL fallback path.
   Deferred by the user.

Performance: a color matrix runs on the GPU in the same pass as drawing. A shader would add a
pass. The root approach also removes the per-cover filter objects the app builds today.

## The math

Let `S` be the 3×3 simulation matrix for the type (the existing daltonize.org values) and `E` the
error-shift matrix:

- Protanopia, Deuteranopia: `E = [[0,0,0],[0.7,1,0],[0.7,0,1]]`
- Tritanopia: `E = [[1,0,0.7],[0,1,0.7],[0,0,0]]`

- Correct: `C = I + E·(I − S)`, applied as `I + s·(C − I)` for strength `s` in 0..1.
- Simulate: `I + s·(S − I)`.
- `None` or `s == 0`: no effect at all (no layer effect set, not an identity matrix).

Expand the 3×3 to the 4×5 `ColorMatrix` (alpha row `0 0 0 1 0`, zero offsets). The mockup's JS
(`matrix()` in the HTML) is the reference implementation; unit tests should check against it.

## Decided parts of the how

### Settings

- Keep `ColorBlindnessType` enum and field 24 as is (existing user choices carry over). Fix the
  wrong descriptions in `GeneralSettingRows.kt` (Deuteranopia is red–green, not blue–yellow;
  Tritanopia is blue–yellow).
- Add `optional float colorVisionStrength = 54;` Missing means the default, **70%** (builder may
  tune after seeing it on a phone).
- Add `ColorVisionMode colorVisionMode = 55;` with `Correct = 0`, `Simulate = 1`. Proto default is
  Correct, so existing users who had a type set now get correction, not simulation. This is
  intended.
- `NewSettingsHandling` gets `rememberColorVisionStrength()` and `rememberColorVisionMode()`
  alongside `rememberColorBlindType()`.

### Root effect

- Core (`:kmpuiviews`): a pure function that builds the `ColorMatrix` from type, mode and
  strength, and an `expect fun colorVisionRenderEffect(matrix): RenderEffect?` (Android: `null`
  below API 31, else `android.graphics.RenderEffect.createColorFilterEffect(...)
  .asComposeRenderEffect()`; Skiko: `ImageFilter.makeColorFilter(...).asComposeRenderEffect()`).
- Applied in `OtakuMaterialTheme` (`kmpuiviews/src/commonMain/.../theme/OtakuTheme.kt`), part of
  the same modifier chain as `peelModifier`, so it covers both `wrapContent = true` and the
  `LocalThemePeelModifier` path. On desktop, `DesktopUi.kt` applies `LocalThemePeelModifier` only
  to the content Box, so the `MaterialTitleBar` outside it gets the same effect added separately
  (builder's call, so "entire screen" holds). Every entry point that uses `OtakuMaterialTheme` (phone apps,
  desktop main window, desktop tab windows, notification settings activity, screensaver) gets it.
- Strength changes animate with `animateFloatAsState`. The matrix is rebuilt only when type, mode
  or animated strength changes.

### Remove the old filters

- Delete `colorFilterBlind` and `ColorFilterUtils.kt`. This includes the per-bar filter in the
  six-color strip in `ColorBlindSection.kt`; the root effect colors the strip instead.
- Remove every `colorFilterBlind(...)` use and the `rememberColorBlindType()` reads that only fed
  it: `GenericSharedAnime.kt`, `GenericSharedManga.kt`, `GenericSharedNovel.kt`, `ReaderCompose.kt`,
  `OptionsSheet.kt`, `QrCode.kt`, `HistoryScreen.kt`, `OtakuListDetailScreen.kt`, `ScanQrCode.kt`,
  `DetailsHeader.kt`, `FavoriteScreen.kt`, `NotificationCatchUp.kt`, `NotificationScreen.kt`.
- `colorFilter` parameters on shared components (e.g. `CoverCard`, `GradientImage`) stay; they
  have other uses.

### Settings UI (mockup variant A)

`ColorBlindSection.kt` in `:kmpuiviews:feature:settings`, on the Theme screen's Accessibility
section:

- Title "Color vision".
- Type chips: None, Protanopia, Deuteranopia, Tritanopia (as today).
- Segmented button: Correct / Simulate.
- Strength slider 0–100% with the value shown. Disabled when type is None.
- Drag-to-compare preview: a sample illustration split by a draggable handle, "Original" on the
  left and "Corrected" on the right (Correct mode only, see below).
- The existing six-color strip with its squash-and-bounce animation stays.
- Short description per type, plus a line that video may not be corrected (it is when the
  player's blur option makes it use a `TextureView`, builder's call on wording).
- On Android below 12: the card is disabled with "Needs Android 12 or newer".

Because the root effect already filters the settings screen, the preview must account for it:

- **Correct mode:** the split shows. The "Original" half applies the **inverse** of the active
  matrix so root(inverse(x)) gives back the original; the right half draws unfiltered (the root
  does the work). Saturated colors clip a little (e.g. pure red returns with about 9% blue at 70%);
  the user accepted this.
- **Simulate mode:** simulation discards color information, so the inverse is near-singular
  (Protanopia at 100% has determinant ~0.007). The split handle and "Original" half are hidden;
  the preview shows only the simulated image.
- Type None: no root effect, the preview shows the plain image, no split.

The live screen around the card is itself the full preview.

Onboarding (`LookStep.kt`) keeps using `ColorBlindTypeSettings` for the type only; strength and
mode take their defaults.

Settings search (`SettingsSearchRegistry.kt`) entries keep pointing at this section; update their
wording if it says "Color blindness".

## Left to the builder

- Approaches for the preview considered: hold-to-compare on the whole screen (exact, rejected by
  the user in favor of the split), split in both modes (rejected: Simulate's original looks
  broken).
- Where exactly the effect sits in the theme modifier chain relative to the peel layer capture,
  as long as the peel animation and its snapshot both look corrected.
- The sample illustration in the compare preview (drawn shapes, no real cover art).
- String names and wording beyond what is above; new strings go in
  `kmpuiviews/src/commonMain/composeResources/values/strings.xml`.
- Unit tests: the matrix function (identity at 0, known values at 1, against the mockup's math)
  and the Correct-mode inverse round-trip for in-range colors, within a tolerance. Settings defaults (missing strength reads as 70%).
- Any `ciModuleGraph` regeneration if module dependencies change.
