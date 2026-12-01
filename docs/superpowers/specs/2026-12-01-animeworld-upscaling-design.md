# AnimeWorld video upscaling — design

Approved 2026-12-01. Mockups (open in a browser):
- Settings: `2026-12-01-animeworld-upscaling-settings-mockup.html` (layout **A**)
- Quick toggle, Android + desktop: `2026-12-01-animeworld-upscaling-toggle-mockup.html` (desktop **B + C**)
- Rejected toggle options, for reference: `2026-12-01-animeworld-upscaling-toggle-options.html`

## Goal

One player setting, **Upscaling**, with three modes: **Off**, **FSR**, **Anime4K**. It sharpens
low-resolution video in real time, on Android (Media3/ExoPlayer) and desktop (vlcj frames drawn by Skia).

## Modes

| Mode | What runs | GPU cost label |
|---|---|---|
| Off | nothing | "No GPU cost" |
| FSR | AMD FSR 1: EASU upscale + RCAS sharpen (MIT) | "Light GPU cost" |
| Anime4K | Anime4K classic (v1.0 RC2 algorithm: luma, push color, gradient, push gradient; MIT) after a bilinear upscale | "Heavy GPU cost" |

Default: **Off**. Upscale target: the size the video is drawn at (desktop) or the screen size, capped at 2× the source (Android).

Descriptions (exact copy):
- Off: "Plays video at its own resolution. No extra GPU work."
- FSR: "Light. Sharpens edges after scaling. Works on any video."
- Anime4K: "Heavy. Rebuilds line art for anime. Best for 720p and lower."
- Phone-only Anime4K warning: "Uses more battery and can drop frames on older phones."

## Device support

`UpscalingSupport`: `Full` (all modes), `FsrOnly` (Anime4K disabled), `None`.
- Android: probed once per process, started at app launch. No OpenGL ES 3.0 or an FSR shader compile fails → `None`.
  An Anime4K shader compile fails, `ActivityManager.isLowRamDevice()` or GL ES < 3.1 → `FsrOnly`. Otherwise `Full`.
- Desktop: `ComposeWindow.renderApi` is `SOFTWARE_FAST` / `SOFTWARE_COMPAT` → `None`, else `Full`.
- The saved mode is never rewritten; the **effective** mode is coerced: Anime4K on `FsrOnly` → FSR; anything on `None` → Off.
- HDR video plays without upscaling (the effects run in 8-bit), and the setting keeps its saved value.

Unsupported UI:
- `None`: setting greyed out and not clickable, shows Off, reason line "This phone can't run upscaling, so it stays off." (desktop: "This computer can't run upscaling, so it stays off."). Quick toggle hidden.
- `FsrOnly`: only the Anime4K segment disabled; popover note "This phone can't run Anime4K." / "This computer can't run Anime4K."

## Settings (layout A)

In the player settings group on both platforms (Android `playerSettings` in `GenericAnime`, desktop `DesktopPlayerSettings`):
title "Upscaling", subtitle "Makes low-resolution video look sharper while it plays.",
`SingleChoiceSegmentedButtonRow` (Off / FSR / Anime4K), a 16:9 before/after preview with a draggable divider
(left "Original", right = mode name; hidden when Off), caption "Sample frame, 180p shown at 3×" (320×180 source, 960×540 images), and an info card
with 3 cost bars (amber when Anime4K), the cost label and the description. Picking FSR/Anime4K sweeps the divider
from 0.02 to 0.5 with a spring. Info swaps with `AnimatedContent` (fade + slide up 1/6).

Preview images are **pre-rendered** PNGs (Off / FSR / Anime4K) of a code-drawn sample frame, produced by the real
desktop shaders. No third-party art.

## Quick toggle

- **Android**: sparkle button in the player top bar (`topActions`, before Picture size). Icon tinted primary with a dot when not Off; slashed sparkle when Off.
  Tap opens a popover (scale-in from the button): header "Upscaling" + current mode, the segmented row, one note line, link "Upscaling settings ›".
- **Desktop B**: same button + popover in `DesktopPlayerScreen` `topActions`, before Subtitles; popover footer also shows "Press U to cycle".
- **Desktop C**: new right-click menu on the video: Pause/Play (Space), Fullscreen (F), Picture size ›, **Upscaling ›** (radio items Off/FSR/Anime4K + hint "Press U to cycle"), Subtitles… (⇧C), Keyboard shortcuts (?).
- **`U` key (desktop)**: cycles allowed modes in order, wrapping; shows the player HUD "Upscaling · FSR" / "Upscaling off". Shortcut sheet row: "U — Change upscaling".
- "Upscaling settings ›" opens an in-place panel with only the Upscaling setting, so the episode keeps its playing position (Android panel, desktop dialog).
- Hidden when support is `None`.

## Switch animation (wipe)

On every mode change from the player, the new picture wipes over the old one in ~420 ms (ease-out cubic) with a
2 px white glowing line. **Direction follows option order**: moving to a later option (Off → FSR → Anime4K) wipes
left to right; to an earlier one (incl. U wrap Anime4K → Off) wipes right to left. A new pick mid-wipe snaps the
current wipe to its end first.
- Desktop: draws the real previous-mode and new-mode frames, clipped.
- Android: snapshot the current frame, flip the chain's mode, then wipe the snapshot away once the first new frame renders (fallback 500 ms). Paused on a ready frame, that frame is redrawn through the chain in the new mode (`VideoFrameProcessor.REDRAW`).
- Android chain: a pipeline player gets one stable effect for its lifetime (per screen size and HDR state), a single GL program that reads the mode every frame and runs Off (bilinear scale), FSR (EASU + RCAS) or Anime4K (scale + 4 passes) at the same output size. Swapping effect lists would clear Media3's replayable frame cache, so a paused redraw could not show the new mode. HDR video gets an empty list.
- Android pipeline: only a player that starts with an effective FSR/Anime4K mode gets effects before `prepare()` and the redrawable renderer; one that starts Off plays the normal way at no cost. Turning upscaling on from such a player rebuilds it at the same position, track picks and play state (brief rebuffer, no wipe). Once built with the pipeline, every switch (including to Off) is live with the wipe.

## Out of scope

Live shader previews in settings, ML upscalers, per-show upscaling, analytics.
