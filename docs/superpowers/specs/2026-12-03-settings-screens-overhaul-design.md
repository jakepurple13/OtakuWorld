# Settings screens overhaul — design

Date: 2026-12-03 · Worktree: `new-setting-screens-ui`

Approved mockup: https://claude.ai/artifact/DrzKQ4k5qQeTamwrbc4WA6 (copy in
`docs/superpowers/specs/2026-12-03-settings-screens-mockup/`, open `index.html` from a local server).
The phones tagged "Chosen" in that mockup are the source of truth for the layout and motion.

## Picks

| Area | Pick |
|---|---|
| Biometrics | A — status hero |
| Content & Reading | A — one page, grouped (Details merged in; Player merged in for AnimeWorld only) |
| Layout | D — A's live preview + C's navigation bar tiles |
| Theme & Colors | E — one big light/dark preview + all color circles, rest of A (Colors screen merged in) |
| Theme change motion | Sticker peel from the top-end corner |

## Navigation and screen merges

Screen keys stay. Desktop tabs serialize `NavKey`s (`TabKeys.kt`), so removing a key could break
saved tabs. Old keys are redirected instead:

- `Screen.DetailsSettings` and `Screen.OtherSettings` show `ContentReadingScreen()` (kmpuiviews
  `Nav3Graph.kt` and UIViews `Nav3Graph.kt`).
- `Screen.Settings.Colors` shows `ThemeSettingsScreen()`.
- `Screen.ThemeSettings` stays and is titled "Theme & Colors".
- Appearance hub: rows become "Theme & Colors" and "Blur Effects". The Colors row goes.
- Content & Reading: the Details and Player link rows go.
- `NavigationActions.otherSettings()` and `colors()` stay, and go to the merged screens.
- `SettingsSearchRegistry`: entries that targeted Details, Player or Colors now point at the merged
  screen, with breadcrumbs updated. `SettingsScreenDisplayNames`: Theme becomes "Theme & Colors".
  Details, Player and Colors map to their new parents' names.
- The "Show Blur" switch leaves the Theme screen. The Blur screen already has it (`ShowBlurHero`).

## Player settings fold (AnimeWorld only)

- `ComposeSettingsDsl` gets `hasPlayerSettings`, set to true by `playerSettings { }`.
  `ContentReadingScreen` renders a "Player" section only when it is true.
- The battery alert slider moves from shared `PlaySettings` into AnimeWorld Android's `playerSettings`
  block. Only the anime player reads `batteryPercent`.
- `PlaySettings.kt` is deleted. MangaWorld and NovelWorld lose the Player row and the screen.
- Player section order (Android), matching mock A:
  1. Player style picker as three thumbnails (Classic / Floating / Theater)
  2. Upscaling button group (Off / FSR / Anime4K)
  3. Subtitles →
  4. Blur player controls
  5. Use the new video player
  6. Ignore SSL, last, subline "Only for sources with broken certificates"
  7. Battery alert slider
- Desktop AnimeWorld keeps `DesktopPlayerSettings()` inside the same section.

## Content & Reading (A)

A single scroll (`SettingsScaffold`). Sections:

1. **Chapter list** (header says "Episode list" in anime): a card holding a live swipe demo row.
   - The row is a `SwipeToDismissBox` with the same backgrounds and icons as the details chapter
     row. `confirmValueChange` returns false, so the row springs back.
   - Under the row: "Swipe right" and "Swipe left" connected button groups: Nothing / Mark read
     (Mark watched in anime) / Read (Watch in anime). They write `detailsChapterSwipeBehavior`.
   - A group below the card:
     - Share chapter
     - Show download button (manga and anime)
     - "When downloading" Keep unread / Mark read, in `AnimatedVisibility(expandVertically)` tied
       to Show download (manga and anime)
2. **Player**: AnimeWorld only, as above.
3. **History**: a card with a big number (∞ when -1) and a slider from -1 to 100 that saves on
   release. Labels: "No limit · Default 50 · 100".
4. **App extras**: the existing `generalSettings` and `contentReadingSettings` injections, unchanged
   except that each app block adds its own header: "Casting & files" (anime), "Text size" (novel).
   The Android widget card stays.

## Biometrics (A)

Android `BiometricSettings` actual is rebuilt:

- **Hero card**:
  - Lock orb: a rounded square when on, a circle and dimmed when off. Shape and color are animated
    with `motionScheme.defaultSpatialSpec()`.
  - Title "App lock is on/off".
  - Subline built from the two booleans: biometrics, PIN, both, or none.
- **Unlock with**: two switch rows.
  - "Fingerprint or face" / "Strong biometrics (Class 3)" for `useStrongSecurity`.
  - "PIN, pattern or password" / "Your phone's screen lock" for `useDeviceCredentials`.
  - Each row shows a pill: "Ready" or "Not set up · Set up ›". Biometrics uses
    `BIOMETRIC_ERROR_NONE_ENROLLED`. Credentials uses `KeyguardManager.isDeviceSecure`.
  - Tapping the pill opens `Settings.ACTION_BIOMETRIC_ENROLL` (API 30+) or
    `ACTION_SECURITY_SETTINGS`. The Legend card goes.
- **Try it**:
  - A big fingerprint button runs `biometricPrompting.authenticate`.
  - While waiting, a scan line sweeps (infinite transition).
  - On success the button morphs to a green check. On failure it shakes and shows a close icon.
  - It resets after about 1.6 s.
- JVM actual: the Try it card only. iOS: unchanged.

## Layout (D)

- **Pinned preview**: a static composable sticky at the top.
  - A Phone / Tablet toggle (preview only, not saved).
  - A grid of placeholder covers. The column count comes from `GridChoice` and the device toggle
    (illustrative counts, same as the mockup). Cover changes use `animateItem()`.
  - A list-detail pane slides in on Tablet when the setting is on.
  - The nav bar morphs docked ↔ floating. The middle slot shows the `MiddleNavigationAction` icon,
    or the start/end pair when Multiple.
- **Library grid**: three drawn tiles (Full adaptive / Adaptive / Fixed) plus a one-line description.
- List detail pane switch.
- **Navigation bar**:
  - Floating / Docked picture tiles (`rememberFloatingNavigation`).
  - Middle button chips (all `MiddleNavigationAction` entries, with icons).
  - When Multiple: `MultipleActionsSetting`'s floating toolbar unfolds below
    (`AnimatedVisibility`). Its start/end dropdowns stay as they are today.
- **Screensaver** (Android `layoutSettings`): a horizontal row of selectable cards replaces the
  dialog.

## Theme & Colors (E)

- **Big preview** (about 230 dp tall, `shapes.extraLarge`):
  - The selected theme drawn twice side by side, light then dark, from real `ColorScheme`s (same
    branches as `generateColorScheme`).
  - The half that doesn't match the current mode is dimmed with a `ColorMatrix` (saturation 0.45,
    brightness 0.82, animated).
  - AMOLED makes the dark half black.
  - The content crossfades when the color changes.
- **Color**:
  - All `ThemeColor` entries except Custom, as quadrant circles in a 5-wide `FlowRow`.
  - The selected circle morphs to a rounded square with a check (animated corner,
    `AnimatedVisibility(scaleIn)`).
  - "Palette style" chips (`PaletteStyle.KnownStyles`) sit here, not in the Details section,
    because `rememberSwatchStyle` also drives the app theme in `generateColorScheme`.
- **Mode**: a System / Light / Dark connected button group. Then a group with:
  - Pure black in dark mode (AMOLED): disabled, not hidden, unless the app is in dark.
  - Expressive motion.
- **Details screen**:
  - Use cover colors switch.
  - When it's on, in an `AnimatedVisibility` card:
    - A sample cover and details card, tinted through
      `rememberDynamicColorScheme(sample swatch color, style)`.
    - Swatch type chips (`PaletteSwatchType`). They use fixed sample colors per type, since the
      preview has no real cover.
- **Accessibility**:
  - Color blindness chips (None / Protanopia / Deuteranopia / Tritanopia).
  - A six-color strip, drawn through `ColorFilterUtils`' matrix for the chosen type, plus a
    one-line description.

## Theme change motion: sticker peel

In `OtakuMaterialTheme`, which is the root theme for Android and desktop windows:

- The content draws into `rememberGraphicsLayer()` every frame:
  `drawWithContent { layer.record { drawContent() }; drawLayer(layer) }`.
- `generateColorScheme` returns its target without `animateColorScheme` for the root. The QR code
  screen keeps its own call.
- The root keeps a `displayed` scheme. When the target changes:
  1. Snapshot the old frame with `layer.toImageBitmap()` (suspend).
  2. Set `displayed = target`.
  3. Run `Animatable(0f).animateTo(1f, tween(1000, EaseInOutCubic))`.
- Overlay drawing at progress `p`:
  - The fold line sits at distance `d = p · 1.05 · diagonal` from the top-end corner, perpendicular
    to the diagonal.
  - Draw the old bitmap clipped to the far half-plane with `clipPath` (`ClipOp.Intersect`).
  - The flap is the peeled polygon mirrored across the fold line. Fill it with a linear gradient of
    the old `surfaceContainerHighest` → `surfaceContainerLow`, with a soft shadow.
  - Fade the flap over the last 10%.
  - RTL: mirror to the top-left corner.
- Always clip with `drawWithContent { clipPath(...) }`, never a `graphicsLayer` Generic outline.
  That blanks content on Android 12 and lower.
- If a change arrives mid-peel: jump to the end, then start a new peel.
- If `toImageBitmap` throws or returns nothing, apply the new scheme without animation.
- Dialogs, sheets and popups are separate windows, so they switch colors without the peel.

## Out of scope

- A setting to choose the theme animation. The other motions stay mock-only.
- Changes to how color blindness or palette work outside the preview.
- iOS UI.

## Testing

- Unit tests:
  - `ComposeSettingsDsl.hasPlayerSettings`.
  - Biometric hero subline mapping (a pure function of the two booleans).
  - Peel geometry (a pure function: progress plus size gives the clip polygon and the flap polygon).
  - Updates to `SettingsScreenDisplayNamesTest` and the search registry tests.
- Navigation checks:
  - The redirected keys still resolve.
  - `TabKeysTest` passes.
  - The nav map orphan check passes.
- On a device, MangaWorld and AnimeWorld noFirebase debug on the Samsung:
  - Each screen.
  - The peel on color, mode and AMOLED changes.
  - Fingerprint enrolled and not enrolled.
  - Desktop MangaWorld: the theme peel and the Layout preview.
