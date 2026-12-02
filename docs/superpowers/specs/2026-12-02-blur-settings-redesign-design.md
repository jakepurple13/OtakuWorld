# Blur Settings Redesign

Date: 2026-12-02. Status: approved (mockup v6).
Mockup (source of truth for layout, copy and motion): `docs/superpowers/specs/2026-12-02-blur-settings-redesign-mockup.html`
Live copy: https://claude.ai/artifact/6kddvSuWm29gryUcFjbz8u

## Problem

`BlurSettingsScreen.kt` is hard to use:
- The kind is picked in a dialog listing enum names (`HazeGlass`, `LiquidGlass`). Tapping a row applies it at once, so Cancel does nothing.
- The preview sits below every option and shows six app icons. It scrolls away while you drag.
- Each kind uses a different control style. Haze has one switch with an empty supporting line, Haze Glass shows 12 raw float sliders, only Liquid Glass has Reset.
- Haze Glass "Specular Exponent" defaults to 24 (`GlassDefaults`) but its slider is 0.1–10, so touching it clamps the value.

## Design (proposal A, "Live stage")

Screen, top to bottom:
1. Large top app bar "Blur" with back.
2. **Show blur** hero card (primary container, switch). Off collapses everything below the preview and shows "Blur is off. Bars use a solid surface color. Turn it on to choose a look."
3. **Pinned preview**, sticky at the top while scrolling, 230 dp tall, clipped to `MaterialTheme.shapes.extraLarge` (28 dp). Shows a scrolling grid of covers under a top bar and a bottom nav, both using the current blur. The clip applies to the parent of source and bars so the blur cannot draw past the corners.
4. **Look**: horizontal carousel of four kind cards (Native, Haze, Haze Glass, Liquid Glass). Each card: a small sample, the name, one sentence, a check when selected. Selected card fills with primary container, its border uses primary, its corners grow from 20 to 28 dp.
5. **"<Kind> settings"** header with **Reset all** (disabled at defaults), then the kind's basic controls, then for kinds with extra controls a **More options (n)** button and the extra controls in titled groups.
6. A platform note for kinds that have one.

Every slider row: label, value in real units, a small dot under the track at the default, a reset button that scales in when the value differs from its default. Segmented rows show help text that changes with the selection.

### Card copy

| Kind | Sentence |
|---|---|
| Native | The system blur. Lightest on battery. |
| Haze | Frosted blur drawn by the app. Same look everywhere. |
| Haze Glass | Frosted glass with light and refraction at the edges. |
| Liquid Glass | Thick lens glass that bends what is behind it. |

### Native (unchanged settings, new rows)
Blur shape (Uniform/Progressive), Blur radius 4–48 dp (24), Fade length 0–150% (50, Progressive only), Tint 0–80% (35). Note: "Progressive needs Android 13+, Uniform needs Android 12+. Desktop shows no blur yet."

### Haze (new)
Up front: **Material**, **Blur shape**, **Quality**.
More options: **Blur radius** 0–240 dp, **Tint** 0–100%, **Noise** 0–50% (15), **Opacity** 10–100% (100), and when Progressive **Fade length** and **Fade curve** (Linear / Ease, default Ease).

Material = family segmented row (Material 3 / Haze / Cupertino / Fluent) plus style chips for the chosen family. Picking a family selects its default style. Picking a material sets Blur radius, Tint and Noise to the material's values; if any differ afterwards the help line adds "Edited in More options." The row also shows the Haze call for the current pick (e.g. `CupertinoMaterials.thin()`).

| Family | Styles (radius, tint, noise) | API | Family default |
|---|---|---|---|
| Material 3 | Material 3 (20, 0, 15) | `HazeBlurStyle.Material3()` | — |
| Haze | Ultra thin 35, Thin 60, Regular 73, Thick 83, Ultra thick 92 (all 24 dp, noise 15) | `HazeMaterials.*` | Regular |
| Cupertino | Ultra thin 44, Thin 70, Regular 82, Thick 97 (24 dp, noise 15) | `CupertinoMaterials.*` | Regular |
| Fluent | Acrylic 85, Acrylic base 90, Thin acrylic 44, Accent acrylic 90, Accent base 80 (60 dp, noise 2); Mica 92, Mica alt 96 (240 dp, noise 0) | `FluentMaterials.acrylicDefault/acrylicBase/thinAcrylic/accentAcrylicDefault/accentAcrylicBase/mica/micaAlt` | Acrylic |

Tint values are the light-theme alphas; on device the library picks dark values itself. When Tint, Blur radius and Noise equal the material's values the material style is used untouched. When Tint is edited, the color effects are replaced by one tint of the material's tint color (surface, gray `#A6A6A6`/`#252525`, or `primaryContainer` for Accent) at the chosen alpha; for Cupertino this drops its ColorDodge/Overlay pass.

**Fade length (Haze):** Haze blurs only inside the bar's own bounds, so it cannot reach past the bar like Native. For Haze, Fade length is "How much of the bar the fade covers", 10–100%, default 100%. This replaces the mockup's "past the bar" copy for Haze only.

Material is stored as an id string (`M3`, `Haze.Regular`, `Cupertino.Thin`, `Fluent.Mica`, …). The unread `BlurType` proto field is left in place and unused.

### Haze Glass
Up front: Blur radius, Refraction, Depth, Color fringe, **Corners** (Continuous/Circular, default Continuous), **Quality**.
More options: Blur (Edge softness), Refraction (Edge band, Displacement), Light (Highlight, Highlight sharpness 1–64 default 24, Ambient light, Edge glow falloff), Color (Saturation), **Rim highlight** (strength 0–1 default 0.7, width 0–4 dp default 1, side edges 0–1 default 0), **Edge outline** (strength 0–1 default 0.58, width 0–3 dp default 0.7, top & bottom 0–1 default 0.42).
Corners warning when Continuous and Quality is Performance: "Performance quality draws these as circular. Pick Balanced or Quality to see them."
Note: "Haze 2.2 blurs glass on Android 12 too, with a light scrim where it can't."

APIs: `ContinuousRoundedCornerShape`, `rimHighlight(intensity, width, sides)`, `edgeOutline(Color.Black.copy(alpha = strength), width, topAndBottomStrength)`.

### Liquid Glass
Blur 0–10 (1), Lens height 1–100 dp (12), Lens strength 1–100 dp (32), Depth switch (on), Color fringe switch (on). No More options.

### Quality
Segmented Performance / Balanced / Quality, default Performance, for Haze and Haze Glass. Maps to `HazePerformanceMode`. Help: Performance "Cheapest. Fine detail behind the bar blurs a little differently.", Balanced "Middle ground. Needed for continuous corners.", Quality "Full platform blur. Costs the most battery."

### App nav bar
The app's floating nav bar hides while this screen is shown and starts hiding when the push starts (STARTED, not RESUMED). It reappears on exit.

## Motion

| What | Behavior | Compose |
|---|---|---|
| Show blur toggle | settings collapse/expand | `AnimatedVisibility(expandVertically + fadeIn)` |
| Pick a card | container color, corner radius, check pop; settings below slide up | `animateColorAsState`, `animateDpAsState`, `AnimatedContent(targetState = kind)` |
| Preview | bars morph edge-to-edge ↔ floating glass; values ease | `animate*AsState` with `MotionScheme.defaultSpatialSpec()` |
| Corner style | circular ↔ continuous eases | `Interpolatable.lerp` on `ContinuousRoundedCornerShape` |
| More options | slides down from under the button pushing content; slides back up; no fade; chevron rotates | `AnimatedVisibility(enter = slideInVertically { -it } + expandVertically(Alignment.Top), exit = slideOutVertically { -it } + shrinkVertically(Alignment.Top))`, `animateFloatAsState` |
| Fade length row, reset button | expand in; reset scales in | `AnimatedVisibility(expandVertically)`, `scaleIn(spring)` |
| Enter/exit | nav bar slides away with the push | existing `AnimatedVisibility` in `HomeNav.kt` |

## Out of scope
- Glass press-to-grow `scale`.
- Dark-mode "Auto" defaults for rim/outline.
- Liquid Glass changes beyond the new row styling.
- Desktop-specific layout.
