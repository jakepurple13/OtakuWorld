# Android XR: Full Space for MangaWorld, AnimeWorld and NovelWorld

Status: approved 2026-12-28. The anime player section was corrected on 2026-12-30 to match what was built.

Mockups (the visual reference):

- Look: https://claude.ai/artifact/DHHLXcxg8Fiiw4iBsxiG7W, `2026-12-28-android-xr-mockup.html`
- Structure: https://claude.ai/artifact/EpMW6x8bNuvwg6nd2MEzFq, `2026-12-28-android-xr-implementation-mockup.html`

Where this document and a mockup differ, this document wins. Lines marked *(my call)* were decided by the author, not
by the user.

## What and why

The user wants the three main apps to support Android XR headsets, with the spatial layouts from the mockup and not just
a flat tablet window.

Done means: on the Android XR emulator, each app opens as a normal window, a button enters Full Space, and there the user
can browse, open Details, and read or watch with the mockup's layout. Phones behave as they do today, apart from the
rotation change described under "Manifests".

## Goals

- Full Space layouts for the shell, Details, the manga reader, the anime player and the novel reader.
- Home Space (one flat window) works for every screen in the three apps.
- One APK per app for phones, tablets and headsets.
- Shared code stays free of Android XR types, so desktop and iOS builds are unaffected.

## Non-goals

- Separate XR apps or a Play Store XR release track.
- AI glasses and other small-display glasses.
- 3D models, hand-tracking gestures of our own, spatial audio, 180° or 360° video, and stereo (3D) video.
- Two-page reading on phones, tablets or desktop. The pager lives in shared code, so it can be offered there later.
- XR versions of (or XR libraries in) AnimeWorld TV, the desktop apps or the OtakuWorld manager app.
- Support for Meta headsets. They don't run Android XR.

## Must not happen

- A phone, tablet or desktop running XR code paths, or crashing because the XR system is missing.
- Losing the chapter, page, place in the text or playback position when switching between Home Space and Full Space.
- Full Space with no visible way back to Home Space.
- Bars or panels covering the video or the page.

## Approaches considered

1. **XR layer inside the existing apps.** The user's choice. One new Android-only module draws the panels; screens reuse
   today's content. The cost is splitting some screens so their parts can live outside the window.
2. *Separate XR apps, like AnimeWorld TV.* Phone code stays untouched, but three more apps have to be built, released and
   updated, with duplicated screens. TV needed that because of the remote.
3. *Only the reader and player go spatial.* Slightly less work, but loses the floating rail and split Details.

## Libraries

The user approved the alphas.

| Library | Version |
|---|---|
| `androidx.xr.compose:compose` | `1.1.0-alpha01` |
| `androidx.xr.scenecore:scenecore` | `1.1.0-alpha03` |
| `androidx.xr.runtime:runtime` | `1.1.0-alpha04` |

- Update `composeXr` and `scenecore` in `gradle/android.versions.toml`. Runtime comes in through XR Compose.
- Their AARs declare minSdk 24 and need compileSdk 36 or lower. The apps are at minSdk 28 and compileSdk 37.2.
- Leave out `androidx.xr.compose.material3` and ARCore *(my call)*. XR Compose already has every part this design uses.
  Today's `xr` bundle includes both, so the new module depends on the libraries it needs instead of the bundle.

## Structure

### The slot, in core

`:kmpuiviews` commonMain gets `SpatialLayout`, with no XR types in it:

```kotlin
enum class SpatialEdge { Start, Top, Bottom }

interface SpatialLayout {
    /** Floats a bar off one edge of the app window. */
    @Composable
    fun FloatingBar(edge: SpatialEdge, content: @Composable () -> Unit)

    /** Sizes the app window and adds a panel on either side of it, as tall as the window. All sit [lowered] below the center. */
    @Composable
    fun Panels(
        main: DpSize,
        start: (@Composable () -> Unit)? = null,
        end: (@Composable () -> Unit)? = null,
        sideWidth: Dp = 360.dp,
        lowered: Dp = 0.dp,
    )

    /** Says that an episode is open, and whether it plays or is about to. */
    @Composable
    fun Watching(isPlaying: Boolean)
}

val LocalSpatialLayout = staticCompositionLocalOf<SpatialLayout?> { null }
```

Null means "draw the screen as today". It is null on phones, tablets, desktop, iOS, and in Home Space.

A second small interface, `SpaceController`, also in core and also null without XR, reports the current space, has
`enterFullSpace()` and `exitFullSpace()`, and reads and sets Surroundings. Settings and the `SpaceSwitch` button use it,
so both stay in shared code (`SpaceSwitch` in `:kmpuiviews:designsystem`).

**Window width.** Details, its loading state and the shell pick their layout from the window's width, and only use the wide
one from 840 dp. Several Full Space windows are narrower. In Full Space `LocalWindowSizeClass`, and the size class passed
to `HomeNav`, therefore always report Expanded, and screens check `LocalSpatialLayout` before the width.

### The new module, `:kmpuiviews:xr`

Android only. Depends on `:kmpuiviews` and `:kmpuiviews:designsystem`. It holds:

- `XrSpatialRoot`: draws the registry. Bars are `Orbiter`s. Panels are a `Subspace` with a `SpatialCurvedRow` of side panel,
  `SpatialMainPanel`, side panel.
- `ProvideSpatialLayout`: fills the two locals. The layout is provided only while
  `LocalSpatialCapabilities.current.isSpatialUiEnabled` is true.
- `RequestingSpaceController`: wraps `requestFullSpace()` and `requestHomeSpace()`, which are suspend functions and can fail. On
  failure the app stays where it is and shows an in-app banner.
- `Surroundings`: passthrough ("My room") or the virtual scene.
- `XrVideoSurface`: a `SurfaceEntity` that hands its surface to the player. `SpatialExternalSurface` can't be given a size in
  pixels, and a paused picture with upscaling came out as one solid color on it.
- `LocalXrScene`: lets a screen place content in the shared `Subspace`, such as the video screen and the episode panel.

Only the three apps (`:mangaworld`, `:animeworld`, `:novelworld`) depend on it. `UIViews` and `:animeworld:shared` must
not, because AnimeWorld TV uses both and would then carry the XR libraries.

- `BaseMainActivity` gets an open composable hook around `HomeNav` that does nothing by default. The three apps override it
  with `ProvideSpatialLayout`.
- `:animeworld:shared` androidMain gets an interface for "draw the player in space", null by default. The `:animeworld` app
  supplies the XR version, which lays out the video surface, subtitles, episodes and controls.

After adding the module, regenerate the CI graph with `CI=true ./gradlew ciModuleGraph` and commit the JSON.

### One root draws everything

`SpatialMainPanel` moves the app's own window into the layout, and only the first one in composition gets the window.
If the shell and a screen each drew their own, the shell would always win. So screens don't draw panels. `FloatingBar` and
`Panels` **register** what the screen wants, and one `Subspace` around the app draws it:

- The latest registration wins, for the panels as a whole and for each edge. When a screen leaves, the one below it shows
  again. The shell registers first, so its rail, space switch bar and window size are what every other screen gets.
- Registered content keeps the composition locals of the screen it came from (theme, navigation, view models, and also
  density and configuration). Only the view, the focus manager and the window info are those of the panel it is drawn in.
- The registry is shared code with no XR types, so it is tested on the JVM.

The first piece of work is a throwaway check of this on the emulator: Browse to a second screen with side panels and back,
including predictive back, a menu opened inside a side panel, and a view model read there. If it fails in a way the registry
can't fix, work stops and the user hears about it before anything else is built.

## Home Space

This is the default when an app opens, so other apps stay visible until the user chooses otherwise.

- The window opens at about 1024 × 720 dp, which already gets the wide layout: side rail, two-pane Details.
- The player skips its landscape request and its window brightness changes on XR devices, in both spaces.
- The space switch sits at the bottom of the rail, or in Settings › Appearance when the window is too narrow for the rail
  *(my call)*. Neither appears on devices without XR.
- Every main screen gets a look at this size, and what is broken gets fixed.

## Full Space

Sizes are starting points from the mockup and may be tuned on the emulator. Google's guidance: floating bars sit about
20 dp off the edge, targets are at least 48 dp and preferably 56 dp, text is 14 sp or larger, and the main content stays
within the central 41° of view.

### Shell and Browse

- `Rail` floats off the start edge. `Nav3` fills the window at 840 × 700 dp.
- A small bar floats above with the space switch. Screens keep their own top bars in the window *(my call)*. The mockup
  shows one combined bar, but every screen builds its own bar, and moving them all is a large change for little gain.
- **The way back to Home Space is on every screen.** The top edge has one owner: when a screen floats its own top bar, as
  the readers do, it replaces the shell's bar and `XrSpatialRoot` adds the switch to its end. The player floats a
  top bar with only Back, so Back and the switch sit side by side above its controls. The screen is far enough back that
  this bar covers nothing. In Home Space the player hides the rail, so it has a Full Space button among its top buttons.
- The rail hides wherever it hides today, such as in readers and the player.
- Dialogs, sheets, banners and the quick actions overlay stay inside the window *(my call)*.
- Screens with no layout of their own (Settings, lists, search and the rest) use the Browse arrangement.

### Details

- The header pane, with its bottom bar, stays in the window at 420 × 700 dp. The chapter or episode pane becomes the end
  panel at 400 × 700 dp. At the mockup's 620 and 560 dp, more than half of the chapter panel was outside the emulator's
  view from the second entry on, when the system scales the app up.
- The two panes are pulled out of `ListDetailPaneScaffold` as separate composables. The scaffold stays for everything else.
- Selecting several chapters and the bar that comes with it must work across the two panels.

### Manga reader

- **Window:** two pages side by side, 960 × 684 dp.
- **Start panel:** the chapter drawer (`DrawerView`), always open.
- **End panel:** translations (`BubblePanel`). It is shown only when translation is available and turned on for the title.
  Today this panel exists on desktop only, and page translation ships only in the `full` build, so `noFirebase` builds
  have no end panel. The structure mockup says it covers part of the page on tablets; that was wrong.
- **Floating bars:** `ReaderTopBar` above, the user's own `ReaderBar` below. In Full Space both stay visible instead of
  hiding on tap *(my call)*, because they no longer cover the page.
- **Zoom, page menu and page editor** keep working in the window.

`SpreadPager` is new, in `:mangaworld:shared` commonMain:

- The current chapter's pages are paired. The first page stands alone as a cover *(my call)*, with a "Shift pages by one"
  action for chapters where the pairs come out wrong.
- A page wider than it is tall fills the spread alone, and pairing starts again after it. A last odd page stands alone.
- Pairing uses recorded aspect ratios. When a late-loading page turns out to be wide, pairs are redone while the page being
  read stays on screen.
- Right to left by default, with a left to right option *(my call)*. The readers have no direction setting today, so this
  one applies to the two-page mode only.
- Page shapes are recorded today in a plain map that doesn't notify anyone, so pairing needs an observable version.
- Moving past the end shows the same chapter transition as `Pager`, and loads the next chapter the same way.
- Progress, read marking and the page number count both visible pages. The indicator reads "3–4 / 20".
- Turning a spread rotates the page around the spine. With animations off, it switches at once.

Full Space keeps its own reader type, separate from the phone's *(my call)*. It starts as two pages, and the reader
settings offer the existing types too. The reader never switches type by itself *(my call)*: page shapes are known only
after images load, and chapters run on into each other. Instead, if the first three loaded pages of the opened chapter are
each at least twice as tall as wide while in two-page mode, a banner offers List once for that session.

### Anime player

- **Screen:** set back 700 dp and raised 60 dp. The sizes are Small (900 × 506 dp), Medium (1200 × 675 dp, the default) and
  Large (1500 × 844 dp) *(my call)*, remembered. They replace pinch zoom and the picture size button.
- **Window:** the app window shrinks to the control bar, 900 × 220 dp, and sits 405 dp below the center. Android doesn't
  allow a window lower than 220 dp. While an episode loads from a slow source, or a stream has to be chosen, the window
  grows to 620 × 700 dp for that. Today's `PlayerChrome` styles each draw a top and a
  bottom bar over the video, which doesn't fit there. Full Space uses one new compact arrangement for all three styles,
  built from the same buttons, seek bar and state *(my call)*. It stays visible and doesn't hide on a timer *(my call)*.
- **Subtitles:** the same `SubtitleView`, styling and cue handling on a transparent panel just in front of the lower part of
  the picture. The raise setting still applies.
- **Episodes:** a new panel at the end of the screen, not of the window: 360 dp wide, as tall as the picture, and closer to the
  viewer. It lists the title's episodes, with the current one marked. A button in the controls hides it. Picking one goes through
  the existing `EpisodeLoader`, including its source choice and error handling. The list comes from
  `StorageHolder.nowPlaying`. Downloaded episodes opened from the Videos screen have no show data there, so they get no
  panel in this version *(my call)*.
- **Switching episodes:** `VideoViewModel.onCleared` clears the shared `StorageHolder`, which the next episode has already
  filled by then. It must clear only what belongs to its own episode.
- **Menus:** speed stays a chip that steps on tap. Upscaling, subtitle, screen size and cast menus open as `SpatialPopup`, because they don't fit in
  the control bar window.
- **Dropped in Full Space:** swipe for volume, brightness and seeking, and double-tap seek. Volume becomes a button with
  a slider. Skip buttons and the seek bar remain.
- **Upscaling** keeps FSR and Anime4K through the same effect chain, without the wipe. The chain is sized from the app
  window in the flat player; in Full Space it takes the video surface's size, at most 2560 × 1440 pixels for every screen
  size. Both modes work on the emulator.
- **Player lifetime:** `VideoViewModel` holds the ExoPlayer, but the `VideoPlayer` composable builds it and releases it when
  it leaves the screen. Swapping the flat player for the XR one would stop playback. First move building and releasing into
  the view model, with no change on phones. After that, switching space only changes the output surface.
  Position, speed, tracks and play state carry over. When the surface goes away, the player clears it.
- **Buffering and errors** show in the control bar, with the poster on the end of it *(my call)*, since nothing can be drawn
  on the video surface. An error doesn't close the player as it does on a phone: it stays in the bar, and Play tries again.
  Going to Home Space with an error showing tries once more there, and then behaves like a phone.
- The separate `VideoPlayerActivity`, used for opening local files, stays flat.

### Novel reader

- **Window:** the text at 800 × 700 dp, with side padding that keeps lines at a readable length.
- **Place in the text:** the reader scrolls by pixels, and a narrower window rewraps the text. When the width changes, the
  reader keeps the first visible character in view. This also helps phone rotation.
- **Start panel:** the chapter drawer, always open.
- **End panel:** the chapter recap, shown only when one is available. The mockup also shows notes there. They are left out
  *(my call)*, because the reader has no notes today.
- **Floating bars:** `ReaderTopBar` above and `FloatingBottomBar` below, always visible. The bottom one gains smaller and
  larger text buttons, which write the existing `novelTextSize` setting.

### Surroundings

- Two choices: My room (passthrough, the default) and Virtual *(my call for the default)*.
- Virtual uses one simple static scene per app: a dark theatre for anime, a rooftop at dusk for manga, a lake at night for
  novels. They are made for this project, so there are no license questions, and stay under 5 MB each.
- If the scenes turn out to be hard to make well, Virtual ships as the system's own environment instead. That is the only
  part of this design that may be reduced without asking again.
- The anime player dims My room to 30% while a video plays, and brings it back when the video is paused or closed. A setting
  turns this off. A virtual scene isn't dimmed, because the real room would show through it.
- Any change to or from full brightness makes the system fade the whole view to black and back. So the room goes to 99% with
  a black environment behind it once, when an episode opens, and moves between 99% and 30% after that. It goes back to
  full brightness once, when the player closes.

### Motion

- Entering Full Space: the rail and side panels move out from the window. Leaving reverses it.
- Side panels slide and turn in when a screen opens, and fade when it closes.
- Use the theme's motion scheme, and follow the system's animation setting.
- The system itself animates the switch between spaces. Ours starts after it finishes, if the two clash.

### Settings

Settings › Appearance gets an "XR headset" group, visible only on XR devices and found by settings search. It is labelled
"Experimental" until someone has tried it on a real headset. The user approved the settings marked *(added)*.

| Setting | Where | Choices |
|---|---|---|
| Space | XR headset group, floating switch | Home Space, Full Space |
| Open in *(added)* | XR headset group | Home Space (default), Full Space |
| Surroundings | XR headset group | My room (default), Virtual |
| Dim the room while watching *(added)* | XR headset group, AnimeWorld only | On (default), Off |
| Side panels *(added)* | Manga reader, novel reader, player | Shown (default), Hidden; one saved value for each of the three |
| Reader type in Full Space | Manga reader settings | Two pages (default), List, Pager, Flip, Curl |
| Reading direction, two-page mode | Manga reader settings | Right to left (default), Left to right |
| Screen size | Player | Small, Medium (default), Large |

- "Open in: Full Space" is applied by asking for Full Space at launch. If that fails, the app stays in Home Space.
- With side panels hidden, the chapter drawer and translations open the way they do in the flat layout, inside the window.
- There are no settings for panel distance, curve or tilt. Safe ranges need a real headset to judge.

## Manifests

In all three apps:

- `<uses-feature android:name="android.software.xr.api.spatial" android:required="false" />`, so phones can still install.
- `MainActivity` gets `android:configChanges="orientation|screenSize|screenLayout|smallestScreenSize"`. Google's docs say
  that resizing the main panel crashes without it.

**This changes phones, and the user approved it.** Rotating or resizing no longer restarts the activity; Compose lays out
again in place. Check on a phone, in each app: rotate on Browse, Details, reader, player, a dialog and a sheet; split
screen; and folding on a foldable emulator. Watch for code that relied on the restart, mainly the player's landscape
handoff, `isChangingConfigurations` checks, and resources chosen by orientation.

## Testing

- **Unit and UI tests** in shared code use a fake `SpatialLayout` that records bars and panels: each screen gives the right
  parts to the right place, and draws today's layout when the local is null.
- **`SpreadPager`:** pairing rules, wide pages, late sizes, shift by one, chapter ends, both directions, progress.
- **Player:** changing the surface keeps position, tracks, speed and play state.
- **XR emulator:** image `system-images;android-34;android-xr-preview-playstore;arm64-v8a`, a developer preview. Walk through
  every layout above in both spaces, for each app. If the preview image doesn't work, use `android-xr-v3-playstore`.
- **Phone regression:** the rotation checks above, and one normal session in each app.
- The user is asked before any emulator or device session.

**What the emulator can't show:** comfort, whether text is legible at a distance, and real frame rate, including whether
upscaling holds 72 frames a second. The user has no Android XR headset. Release notes say it was tested on the emulator only.

## Order of work

Each step can ship on its own.

1. Library update, module, the emulator check of the root, manifests, Home Space fixes.
2. Shared Full Space: rail, Details, space switch, surroundings, settings.
3. Anime player.
4. Manga reader.
5. Novel reader.

## Left to the builder

- Exact sizes, depths and angles, within the guidance above.
- File names and how screens are split, as long as shared modules have no XR types.
- Where the per-space reader type and screen size are stored.
- How panels are resized or moved by hand, if XR Compose gives it for free.
