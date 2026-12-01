# Storage permission gate ("Unlock moment")

Approved mockup: `2026-12-01-storage-permission-gate-mockup.html` (published at
https://claude.ai/artifact/LMHNF6nNhos59tRnbMYR3j, version 2). Proposal **C** was chosen.

## Goal

Replace the generic "Please enable permissions" card on AnimeWorld's video library ("Downloads"
screen, `ViewVideoScreen`) and MangaWorld's downloaded chapters (`DownloadScreen`) with an
explanatory locked screen and an unlock animation that hands off into the real list. Fix the
permission behavior bugs at the same time.

Android only. Desktop and iOS need no runtime permission, so their gates keep passing the content
straight through.

## What's wrong today (`kmpuiviews/.../utils/PermissionUtils.kt`)

1. `SideEffect { launch(...) }` relaunches the system prompt after every recomposition.
2. `hasStoragePermission` starts `false`, so the card flashes even when access is granted.
3. Nothing rechecks on resume, so returning from App info with access granted leaves the card up.
4. The only button ("Enabled") always opens App info, even when the prompt could still show.
5. AnimeWorld loses its top bar and back button (the gate wraps the whole screen).
6. MangaWorld requests `READ_MEDIA_VIDEO` on Android 13+, but chapter pages are images.
7. MangaWorld's list is queried when the view model is created, before access exists, and nothing
   queries again after a grant.

## States

| State | When | Primary button | Body |
|---|---|---|---|
| Checking | First composition, before the first check | none (render nothing) | none |
| Ask | Not granted, no rationale, not blocked | **Allow access** | ask copy |
| Denied | Not granted, `shouldShowRequestPermissionRationale` is true | **Try again** | denied copy |
| Blocked | Not granted, no rationale, and the last request returned denied (or the previous state was Blocked) | **Open Settings** | blocked copy + steps |
| Partial | Android 14+, only `READ_MEDIA_VISUAL_USER_SELECTED` granted | n/a: the list shows | slim banner |
| Granted | Full permission granted | n/a: the list shows | none |

- Check with `checkSelfPermission` before the first render (no flash).
- Launch the system prompt only from a button tap, never from composition.
- Check again on every `ON_RESUME`.
- **Open Settings** opens `ACTION_APPLICATION_DETAILS_SETTINGS` for the package.
- A grant that happens while the screen is in Ask, Denied, or Blocked (prompt or Settings) plays
  the unlock animation. Checking to Granted/Partial shows the list immediately with no animation.
- Partial to Granted (after **Allow all**) needs no unlock animation. New rows enter through
  `animateItem()` and the banner leaves.

## Permissions

| Kind | Android 14+ (API 34) | Android 13 (API 33) | Android 11–12 (API 30–32) | Android 9–10 (API 28–29) |
|---|---|---|---|---|
| Video (AnimeWorld) | request `READ_MEDIA_VIDEO` + `READ_MEDIA_VISUAL_USER_SELECTED`; full = `READ_MEDIA_VIDEO`; partial = `READ_MEDIA_VISUAL_USER_SELECTED` | `READ_MEDIA_VIDEO` | `READ_EXTERNAL_STORAGE` | request `READ_EXTERNAL_STORAGE` + `WRITE_EXTERNAL_STORAGE`; full = `READ_EXTERNAL_STORAGE` |
| Images (MangaWorld) | same with `READ_MEDIA_IMAGES` | `READ_MEDIA_IMAGES` | `READ_EXTERNAL_STORAGE` | same as Video |

`WRITE_EXTERNAL_STORAGE` is requested only on API 29 and older. Both apps set
`requestLegacyExternalStorage`, and there downloads are written and deleted through plain `File`
APIs, which need WRITE. It is never part of `full`, so a WRITE denial does not keep the gate
locked. On API 30+ it grants nothing extra for reading and can come back denied, so the gate does
not request it there. Manifests:
AnimeWorld adds `READ_MEDIA_VISUAL_USER_SELECTED`. MangaWorld replaces `READ_MEDIA_VIDEO` with
`READ_MEDIA_IMAGES` and adds `READ_MEDIA_VISUAL_USER_SELECTED`. Confirm on the Samsung that
MangaWorld chapters list with `READ_MEDIA_IMAGES` only.

## Locked screen layout

- AnimeWorld: a top bar with `BackButton()` and the title "Downloads" stays above the locked
  screen. The full top bar (cast and folder actions) appears with the list.
  MangaWorld: the existing scaffold top bar stays. The gate sits inside its content padding.
- A stack of three placeholder frames, 170dp tall, centered near the top:
  - AnimeWorld frames: 132×74dp, corner 10dp. Offsets (x dp, y dp, rotation°): (-46, -22, -9),
    (46, -4, 7), (0, 18, -1).
  - MangaWorld frames: 84×118dp, corner 6dp. Offsets: (-52, -4, -12), (52, -4, 12), (0, 4, 0).
  - Each frame fills with a linear gradient from the theme's container colors: frame 0
    primaryContainer → tertiaryContainer, frame 1 secondaryContainer → primaryContainer,
    frame 2 tertiaryContainer → secondaryContainer. Shadow elevation 6dp.
- A 54dp padlock badge (surface color, 4dp shadow) sits centered on the stack. The lock is drawn
  with the primary color: a rounded body plus a shackle arc.
- Below it are the headline (titleLarge), body (bodyMedium, onSurfaceVariant), and, in Blocked,
  the settings path as chips: `Permissions` › `<group>` › `Allow`. `<group>` is
  "Photos and videos" on API 33+ and "Files and media" below that.
- A full-width primary button pinned to the bottom, 18dp padding.

### Copy

AnimeWorld:
- Headline: "See your downloaded episodes"
- Ask: "AnimeWorld lists the episodes saved on this phone. To find them, it needs access to videos. Nothing leaves your device."
- Denied: "Without access, this list stays empty. You can allow it any time."
- Blocked: "Access is turned off for AnimeWorld. Turn it on in Settings:"
- Selected-only banner: "Showing selected videos only. Some may be hidden."

MangaWorld:
- Headline: "See your downloaded chapters"
- Ask: "MangaWorld reads the chapter pages saved in Downloads. To find them, it needs access to photos. Nothing leaves your device."
- Denied: "Without access, your downloaded chapters stay hidden. You can allow it any time."
- Blocked: "Access is turned off for MangaWorld. Turn it on in Settings:"
- Selected-only banner: "Showing selected photos only. Some chapters may be hidden."

Buttons: "Allow access", "Try again", "Open Settings". The banner button is "Allow all".

## Unlock animation

This starts when the gate sees Ask/Denied/Blocked change to Granted/Partial. Times are from
that moment:

1. **0 ms:** the real content starts composing underneath at alpha 0, so its data starts loading.
   The shackle lifts 3.5dp and rotates 28° around its right leg (350 ms, overshoot spring
   feel). The headline, body, and button fade out and slide down 8dp (250 ms).
2. **420 ms:** the badge scales to 0 and fades (220 ms).
3. **640 ms:** frames start to fly once the target thumbnails have reported their bounds. The wait
   lasts at most until 1200 ms; frames with no target by then fade and scale to 0.8 (300 ms).
   Each frame animates its bounds to its row thumbnail's bounds and its rotation to 0 over
   620 ms, easing `CubicBezierEasing(0.3f, 0f, 0.1f, 1f)`, with a 70 ms stagger by index. At the
   same time, the content alpha goes 0 → 1 (300 ms) and the gate background fades out.
4. **On landing:** each real thumbnail switches from alpha 0 to 1 while its frame fades out
   (150 ms). This is the "placeholder swaps to the real thumbnail" moment.
5. After the last frame lands, the gate overlay is removed.

Partial grants use the same sequence, but only the visible rows have targets, so the extra
frames fade out. Reduced motion (animator duration scale 0) skips straight to the list.

Hand-off targets are the first three rows in render order:
- AnimeWorld: `(downloaded + (other if the Other section is expanded)).take(3)`
- MangaWorld: `fileEntries.take(3)`

## In-app navigation bar

Added 2026-12-01 at the user's request. The app's in-app navigation bar (bottom, floating, or rail)
is hidden while the locked screen shows. During the unlock it slides back in when the frames start
flying, as the list fades in. If access is revoked while the list is open, the bar hides again. The
gate only restores the bar when it hid the bar itself, either on unlock or when the screen is left
while locked. A screen that already has access never touches the bar.

## List changes

- AnimeWorld: the `LibraryThumbnail` (112×63dp) of the first three rows takes the gate's frame
  modifier.
- MangaWorld: `ChapterItem` gains a 36×50dp leading thumbnail (first page of the series' first
  chapter, `assetFileStringUri`, `KamelImage`, corner 5dp, crop). It takes the gate's frame
  modifier for the first three rows.
- Both lists show the selected-only banner as their first item (and above the empty state) while
  Partial. **Allow all** asks for the full permission again.
- MangaWorld calls `DownloadViewModel.refresh()` whenever access becomes Granted or Partial.

## Out of scope

- Desktop and iOS UI (no runtime permission).
- macOS "Downloads" folder access prompts (a desktop empty or error state, not this gate).
- The other permission UIs (`InfoScreen` in `app`, notification permission prompts).
