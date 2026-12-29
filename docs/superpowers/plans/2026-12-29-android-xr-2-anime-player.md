# Android XR, plan 2 of 4: the AnimeWorld player in Full Space

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** In Full Space, an episode plays on a large screen of its own, with the controls in a small window below it and the show's episodes on a panel beside them.

**Architecture:** The view model takes over the player's lifetime, so changing where the picture is drawn never stops playback. `:animeworld:shared` defines what a spatial player needs and holds everything that can be tested without a headset; `:animeworld` supplies the XR version. `:kmpuiviews:xr` gets one new kind of registration, content for the shared `Subspace`, because only one `Subspace` may own the app window.

**Tech Stack:** Kotlin 2.5, Compose Multiplatform 1.13.0, Media3 1.11.1, Navigation3, Koin, DataStore, `androidx.xr.compose:compose:1.1.0-alpha01`, `androidx.xr.scenecore:scenecore:1.1.0-alpha03`.

**Spec:** `docs/superpowers/specs/2026-12-28-android-xr-design.md`, sections "Anime player", "Surroundings", "Settings" and "Must not happen".

**Branch:** `android-xr-2-anime-player`. Its pull request goes into `feature/android-xr`, not `develop`. Pull requests into a feature branch don't start CI, so every check runs locally.

## Global Constraints

- Phones, tablets, desktop and TV play video exactly as they do today. The only change they get is where the player object is built and released, with no visible effect.
- No `androidx.xr` types outside `:kmpuiviews:xr` and the three app modules. `:animeworld:shared` must not depend on XR, because AnimeWorld TV uses it.
- Changing space keeps the position, speed, tracks, volume and play state. Playback isn't restarted.
- Nothing covers the video while it plays.
- The way back to Home Space is always visible.
- Screen: 1500 x 844 dp, set back 260 dp, for Large. All sizes are starting points; Task 1 measures them at the system's later scale, 2.008.
- One compact control arrangement for all three player styles. It stays visible and has no timer.
- `VideoPlayerActivity` (local files opened from outside) stays flat.
- CI runs only `jvmTest` and `testAndroidHostTest`, so logic worth testing goes in shared modules.
- Lazy items use `Modifier.animateItem()`. No em dashes in docs, comments or strings.
- Emulators: `otaku_xr` and `Pixel_9_Android_14` may be used without asking. No other device.
- Changelog and docs say "Experimental" and "tested on the emulator only".
- After each task, report the remaining time estimate and the clock time.

## Review Focus

1. **The space changes while the player buffers, is paused, or has just ended.** The picture appears on the new surface with the same position and state; a paused player shows its frame, not black. (Tasks 2 and 4)
2. **An episode is picked in the panel, and loading fails or is cancelled.** The old episode is still there, paused where it was, and can go on. (Task 7)
3. **An episode is switched while the old player closes.** The new one keeps its title, poster, headers and episode list; the old one saves its position under its own key. (Tasks 2 and 7)
4. **The app is left, the headset is taken off, or Android kills the app during playback.** Sound stops, and the dimmed room and the video surface are released. (Tasks 4 and 8)
5. **A subtitle, speed or upscaling choice is made in one space.** It applies in the other. (Tasks 5 and 6)

## File map

`A` is `animeworld/shared/src`, `.../videoplayer` is `kotlin/com/programmersbox/anime/shared/videoplayer`.

| File | Responsibility |
|---|---|
| `A/androidMain/.../videoplayer/PlayerHolder.kt` | Builds, rebuilds and releases the ExoPlayer; owned by `VideoViewModel` |
| `A/androidMain/.../videoplayer/PlayerEvents.kt` | Errors, end of episode, tracks and video size, for both players |
| `A/androidMain/.../videoplayer/SpatialPlayer.kt` | `SpatialPlayer`, `LocalSpatialPlayer`, `SpatialPlayerState` |
| `A/commonMain/.../videoplayer/spatial/SpatialControls.kt` | The compact control bar |
| `A/commonMain/.../videoplayer/spatial/EpisodePanel.kt` | The episode list |
| `A/commonMain/.../videoplayer/spatial/SpatialPlayerSettings.kt` | `ScreenSize`, saved settings |
| `A/commonMain/.../StorageHolder.kt` | Clears only what belongs to one episode |
| `kmpuiviews/xr/.../xr/XrScene.kt` | `LocalXrScene`: registers content for the one `Subspace` |
| `kmpuiviews/xr/.../xr/XrVideoSurface.kt` | A `SpatialExternalSurface` that hands over its `Surface` |
| `animeworld/src/main/java/com/programmersbox/animeworld/xr/XrPlayer.kt` | Lays out screen, subtitles, controls, episodes |

---

### Task 1: Proof that the video works in space

Throwaway code in `animeworld/src/debug/`, never committed. Its result decides sizes, upscaling and menus.

- [ ] **Step 1: Write the spike.** An ExoPlayer with a local test video (made with ffmpeg: a counter, a grid and a tone) that moves between a flat `PlayerView` and a `SpatialExternalSurface` inside the existing `Subspace`, above a 900 x 180 dp main panel.
- [ ] **Step 2: Check each of these and write down the result, with screenshots:**
  - The picture shows, keeps its shape for 16:9, 4:3 and 21:9, and is not cropped.
  - Moving the surface back and forth 10 times while playing and while paused: position, sound and picture. What a paused player shows on a new surface, and what brings its frame back.
  - `setVideoEffects` (FSR and Anime4K) with this surface, live and after a rebuild.
  - A transparent `SpatialPanel` with a `SubtitleView` in front of the lower part of the picture. The surface can't draw in front of other panels.
  - `SpatialPopup` and `SpatialDialog` opened from a 180 dp high window: not cut off, and closed by Back.
  - `preferredPassthroughOpacity` at 0.3, and what happens with a virtual scene showing.
  - Which screen sizes and distances fit in view at scale 2.008, with the controls and a 360 dp end panel.
  - Whether the surface is destroyed when the app leaves Full Space, goes to the background, or the screen turns off, and in which order the callbacks come.
- [ ] **Step 3: Stop if video can't be shown or moved**, and report to the user. If only upscaling fails, it is off and its button hidden in Full Space, as the spec allows.
- [ ] **Step 4: Delete the spike and write the findings at the end of this plan.** Commit: `docs: record what the XR video surface can do`

### Task 2: The view model owns the player

**Files:**
- Create: `PlayerHolder.kt`, `PlayerEvents.kt`
- Modify: `VideoPlayerCompose.android.kt:597-920`, `VideoViewModel.kt`, `StorageHolder.kt`, `EpisodeVideoScreen.kt`
- Test: `A/androidHostTest/.../videoplayer/PlayerHolderTest.kt`, `A/commonTest/.../StorageHolderTest.kt`

**Interfaces:**
- Produces:

```kotlin
class PlayerHolder(private val build: (PlayerRequest) -> ExoPlayer) {
    val player: ExoPlayer?                    // snapshot state
    fun open(request: PlayerRequest): ExoPlayer   // returns the open one if there is one
    fun rebuild(request: PlayerRequest): ExoPlayer // same position, tracks, speed, playWhenReady
    fun close()                               // reports progress, saves the position, releases; safe twice
}
fun StorageHolder.clear(episode: NowPlaying?, storage: KmpStorage?)  // only if they are still the held ones
```

- [ ] **Step 1: Write the failing tests.**

```kotlin
@Test fun opening_twice_keeps_one_player()
@Test fun a_rebuild_keeps_position_tracks_speed_and_play_state()
@Test fun a_rebuild_releases_the_old_player_first_and_drops_its_listeners()
@Test fun closing_saves_the_position()            // ended -> 0
@Test fun closing_twice_saves_once()
@Test fun clearing_keeps_the_next_episode()       // hold(a), hold(b), clear(a) -> b is still held
```

- [ ] **Step 2: Run them.** `./gradlew :animeworld:shared:testAndroidHostTest :animeworld:shared:jvmTest`. Expected: FAIL.
- [ ] **Step 3: Move building and releasing into the holder.** `VideoViewModel.onCleared` closes it. Leaving the player screen for good must stop the sound at once, as today, and not only when the view model is cleared after the exit animation: the screen closes the holder on dispose, unless it only moves to another space or the activity is recreated.
- [ ] **Step 4: Run the tests again.** Expected: PASS.
- [ ] **Step 5: Check on `Pixel_9_Android_14`.** Play, resume, Back during playback, end of an episode, a failing link, upscaling Off to FSR and back, rotation, Home and return, leaving for the subtitle settings and back, and the 90% mark. Compare each with a build of `feature/android-xr`.
- [ ] **Step 6: Commit.** `refactor(anime): let the view model own the player`

### Task 3: A place for content in the one Subspace

**Files:**
- Create: `XrScene.kt`, `XrVideoSurface.kt`
- Modify: `XrSpatialRoot.kt`, `ProvideSpatialLayout.kt`

**Interfaces:**
- Produces:

```kotlin
@Stable interface XrScene {
    /** Draws [content] around the center of the app window while it is composed. The latest registration wins. */
    @Composable fun Content(content: @Composable @SubspaceComposable () -> Unit)
}
val LocalXrScene: ProvidableCompositionLocal<XrScene?>   // null outside Full Space

@Composable @SubspaceComposable
fun XrVideoSurface(modifier: SubspaceModifier, onSurface: (Surface?) -> Unit)  // null once it is gone
```

- [ ] **Step 1: Draw it in `XrSpatialRoot`**, in the same `Subspace` as the window and side panels, with the locals of the screen that registered it. It fades in and out with the side panels.
- [ ] **Step 2: Empty it when it leaves.** Removed panels keep running in this library version (see plan 1's findings), and `onSurface(null)` must be called before the surface is destroyed.
- [ ] **Step 3: Check on `otaku_xr`** that Browse, Details and the space switch are unchanged in all three apps.
- [ ] **Step 4: Commit.** `feat: let a screen draw in the shared Subspace`

### Task 4: The episode on its own screen

**Files:**
- Create: `SpatialPlayer.kt`, `animeworld/.../xr/XrPlayer.kt`
- Modify: `VideoPlayerCompose.android.kt` (`VideoPlayerContent`), `animeworld/.../MainActivity.kt`
- Test: `A/androidHostTest/.../videoplayer/PlayerOutputTest.kt`

**Interfaces:**
- Produces:

```kotlin
interface SpatialPlayer { @Composable fun Content(state: SpatialPlayerState) }
/** Null draws the player as today. */
val LocalSpatialPlayer: ProvidableCompositionLocal<SpatialPlayer?>

/** Where the picture goes. Clearing an output that isn't the current one does nothing. */
class PlayerOutput(player: () -> ExoPlayer?) { fun show(surface: Surface); fun clear(surface: Surface) }
```

- [ ] **Step 1: Write the failing tests.**

```kotlin
@Test fun a_new_surface_replaces_the_old_one()
@Test fun clearing_an_old_surface_keeps_the_new_one()
@Test fun a_rebuilt_player_gets_the_current_surface()
@Test fun a_paused_player_shows_its_frame_on_a_new_surface()   // as Task 1 found it has to be asked for
```

- [ ] **Step 2: Run them.** Expected: FAIL.
- [ ] **Step 3: Split `VideoPlayerContent`.** What both players need (attributes, events, cast, analytics, stopping in the background, hiding the nav bar) stays above the split. Below it is either today's `Box`, unchanged, or `LocalSpatialPlayer.current.Content(state)`.
- [ ] **Step 4: Lay out `XrPlayer`.** The screen as in the constraints. The window shrinks to the control bar with `LocalSpatialLayout.Panels`, 80 dp below the screen. Until Task 5 it holds play, pause and Back.
- [ ] **Step 5: Run the tests again.** Expected: PASS.
- [ ] **Step 6: Check on `otaku_xr`.** Enter and leave Full Space while playing, paused, buffering and right at the end; background and return; `am kill` and restore. There is no moment without a way back.
- [ ] **Step 7: Commit.** `feat(anime): play episodes on a screen of their own in Full Space`

### Task 5: The control bar

**Files:**
- Create: `SpatialControls.kt`
- Test: `A/jvmTest/.../videoplayer/spatial/SpatialControlsTest.kt`

**Interfaces:**
- Consumes: `PlayerChromeState`, `PlayerChromeActions`, the seek bar and buttons of `PlayerChrome.kt`.
- Produces: `@Composable fun SpatialControls(state, actions, buffering: Int?, error: String?, posterUrl: String?, volume: Float, onVolume: (Float) -> Unit, actionsEnd: @Composable RowScope.() -> Unit)`

- [ ] **Step 1: Write the failing tests.**

```kotlin
@Test fun every_control_fits_at_the_window_size()          // also at font scale 2
@Test fun controls_stay_visible_while_playing()
@Test fun buffering_shows_in_the_bar_with_the_poster()
@Test fun volume_opens_a_slider_and_changes_the_volume()
@Test fun each_control_calls_its_action()                   // play, back 30, forward 30, skip 90, seek, speed
```

- [ ] **Step 2: Run them.** Expected: FAIL.
- [ ] **Step 3: Implement.** Two rows: title and seek bar; buttons. Volume uses the same music stream as the swipe does today, and the level from before is restored on leaving, as today.
- [ ] **Step 4: Float Back and the space switch** off the start edge with `FloatingBar(SpatialEdge.Start)`. `XrSpatialRoot` also draws a bar with the switch above the window, where it would cover the screen: let a screen say that it brings its own switch.
- [ ] **Step 5: Run the tests again.** Expected: PASS.
- [ ] **Step 6: Commit.** `feat(anime): add player controls for Full Space`

### Task 6: Subtitles, upscaling and menus

**Files:**
- Modify: `XrPlayer.kt`, `SpatialPlayer.kt`
- Test: `A/androidHostTest/.../videoplayer/UpscalingSizeTest.kt`

- [ ] **Step 1: Subtitles.** The same `SubtitleView`, styling and `raisable()` cues, on a transparent panel just in front of the lower part of the screen. It takes no input.
- [ ] **Step 2: Upscaling.** The chain gets the video surface's size instead of the window's. There is no wipe. Hide the button if Task 1 found that it can't work.
- [ ] **Step 3: Menus.** Subtitle, upscaling and cast menus open as `SpatialPopup` or `SpatialDialog`, with today's contents. Back closes the menu first.
- [ ] **Step 4: Write and run the test** `a_new_output_size_reinstalls_the_chain`. Expected: PASS.
- [ ] **Step 5: Check on `otaku_xr`** with a sidecar subtitle, an embedded one, and none; the raise setting; every upscaling mode, playing and paused; and changing each choice in one space and reading it in the other.
- [ ] **Step 6: Commit.** `feat(anime): bring subtitles, upscaling and menus into Full Space`

### Task 7: The episode panel

**Files:**
- Create: `EpisodePanel.kt`
- Modify: `XrPlayer.kt`, `GenericAnime.kt`
- Test: `A/jvmTest/.../videoplayer/spatial/EpisodePanelTest.kt`

**Interfaces:**
- Consumes: `StorageHolder.nowPlaying`, read once when the player opens; `KmpGenericInfo.chapterOnClick`.
- Produces: `@Composable fun EpisodePanel(show: KmpInfoModel, current: KmpChapterModel, watchedUrls: Set<String>, loadingUrl: String?, listState: LazyListState, onPlay: (KmpChapterModel) -> Unit)`

- [ ] **Step 1: Write the failing tests.**

```kotlin
@Test fun the_current_episode_is_marked_and_in_view()
@Test fun picking_an_episode_plays_it()
@Test fun picking_the_current_episode_does_nothing()
@Test fun other_rows_wait_while_one_is_loading()
@Test fun duplicate_episode_links_do_not_crash()
```

- [ ] **Step 2: Run them.** Expected: FAIL.
- [ ] **Step 3: Implement the list**, in the order Details shows it. The scroll position lives in the screen, because state in a side panel is lost.
- [ ] **Step 4: Load through the existing `EpisodeLoader`.** Pause the current episode. Its overlay needs room for choosing a source, so the window grows to 620 x 700 dp while the loader has a state *(my call: the video is paused then, so covering part of it is fine)*. On cancel or failure the window shrinks back and the old episode can go on.
- [ ] **Step 5: Replace the player instead of stacking another.** Back from the new episode leads to Details, not to the last episode. History and the visit count are recorded as they are from Details.
- [ ] **Step 6: No panel without a show**, as with downloaded episodes from the Videos screen.
- [ ] **Step 7: Run the tests again.** Expected: PASS.
- [ ] **Step 8: Commit.** `feat(anime): pick the next episode beside the screen`

### Task 8: Settings and a dimmed room

**Files:**
- Create: `SpatialPlayerSettings.kt`
- Modify: `XrSettingsGroup.kt`, `XrSearchItems.kt`, `ApplySurroundings.kt`, `XrSurroundings.kt`, `strings.xml`, `XrPlayer.kt`
- Test: `SpatialPlayerSettingsTest.kt`, additions to `XrSettingsGroupTest.kt`, `XrSearchItemsTest.kt`, `ApplySurroundingsTest.kt`

**Interfaces:**
- Produces: `enum class ScreenSize { Small, Medium, Large }`; `playerScreenSize` (default Medium), `playerSidePanel` (default shown), `xrDimWhileWatching` (default on).

- [ ] **Step 1: Write the failing tests.**

```kotlin
@Test fun player_settings_keep_their_defaults_and_choices()
@Test fun the_dim_row_shows_only_in_animeworld()
@Test fun the_room_dims_while_playing_and_comes_back()        // paused, left, or setting off
@Test fun a_virtual_scene_is_not_dimmed()
```

- [ ] **Step 2: Run them.** Expected: FAIL.
- [ ] **Step 3: Screen size and side panel** are buttons in the control bar. The screen's size change is animated and keeps its center.
- [ ] **Step 4: Dimming** goes through the same code that applies the surroundings, so the two never fight over the passthrough value. Passthrough goes to 0.3 *(my call, to be judged on a headset)*. The system fades each change, so a pause shorter than 1.5 s changes nothing.
- [ ] **Step 5: The settings group** counts its rows from a list instead of by hand, and gains "Dim the room while watching". Search finds it.
- [ ] **Step 6: Run the tests again.** Expected: PASS.
- [ ] **Step 7: Commit.** `feat(anime): choose the screen size and dim the room`

### Task 9: Walkthrough, docs, and full test run

- [ ] **Step 1: Walk through on `otaku_xr`:** stream and download, each subtitle kind, switching episodes with one and with several sources, a failing source, casting (picker only, there is no receiver), all three player styles, all settings, and both spaces. `VideoPlayerActivity` still opens and returns.
- [ ] **Step 2: Repeat Review Focus 1 to 5 by hand** and record the results.
- [ ] **Step 3: Repeat Task 2's phone check** on `Pixel_9_Android_14`.
- [ ] **Step 4: Run everything.** `./gradlew jvmTest testAndroidHostTest --continue`, counting only this run's results; the TV app's unit tests; debug builds of the four apps; the iOS compile of the shared code; the module graph check.
- [ ] **Step 5: Start a minified AnimeWorld release build** on `otaku_xr`, play an episode in both spaces, and record its size against `feature/android-xr`.
- [ ] **Step 6: Docs.** Changelog, `docs/install.md` (it says the player shows in the normal window), and "Left for later" at the end of this plan.
- [ ] **Step 7: Commit.** `docs: describe the player in Full Space`
