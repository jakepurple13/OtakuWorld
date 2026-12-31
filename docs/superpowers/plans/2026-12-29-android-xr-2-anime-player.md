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
- Screen: 1500 x 844 dp, set back 700 dp, for Large. Sizes and places are the ones in "Findings from Task 1", measured at the system's later scale, 2.008. **Where a task and the findings differ, the findings win.**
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
| `kmpuiviews/xr/.../xr/XrVideoSurface.kt` | A `SurfaceEntity` of a fixed pixel size that hands over its `Surface` |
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
- Modify: `XrSpatialRoot.kt`, `ProvideSpatialLayout.kt`, `SpatialLayout.kt`, `SpatialSlots.kt`, `PanelStage.kt`
- Test: additions to `SpatialSlotsTest.kt` and `PanelStageTest.kt`

**Interfaces:**
- Produces:

```kotlin
@Stable interface XrScene {
    /** Draws [content] around the center of the app window while it is composed. The latest registration wins. */
    @Composable fun Content(content: @Composable @SubspaceComposable () -> Unit)
}
val LocalXrScene: ProvidableCompositionLocal<XrScene?>   // null outside Full Space

/** The surface always has [pixels] pixels, whatever its size in space. */
@Composable @SubspaceComposable
fun XrVideoSurface(
    pixels: IntSize,
    modifier: SubspaceModifier,
    onCreated: (Surface, IntSize) -> Unit,
    onDestroyed: (Surface) -> Unit,   // the surface is still valid during the call
)

/** A flat panel for scene content. Its content is disposed when it leaves, like a side panel's. */
@Composable @SubspaceComposable
fun XrScenePanel(modifier: SubspaceModifier, content: @Composable () -> Unit)
```

- `SpatialLayout.Panels` gains `lowered: Dp = 0.dp`, how far the window sits below the center.

- [ ] **Step 1: Draw it in `XrSpatialRoot`**, in the same `Subspace` as the window and side panels, with the locals of the screen that registered it. It fades in and out with the side panels.
- [ ] **Step 2: Empty it when it leaves.** Removed panels keep running in this library version (see plan 1's findings), and `onDestroyed` must be called before the surface is destroyed. Set the entity's pixel dimensions before `onCreated`.
- [ ] **Step 3: Lower the window.** Test first: `lowered` follows the registration, and is 0 while leaving. The window goes back to the center before `requestHomeSpace()` is called, and is lowered again after entering; the request waits for that. Find the shortest wait that is safe. Check five round trips, and also leaving with the system's own button.
- [ ] **Step 4: Check on `otaku_xr`** that Browse, Details and the space switch are unchanged in all three apps.
- [ ] **Step 5: Commit.** `feat: let a screen draw in the shared Subspace`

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
class PlayerOutput(player: () -> ExoPlayer?) { fun show(surface: Surface, pixels: IntSize); fun clear(surface: Surface) }

/** The picture's shape from the selected video track; `player.videoSize` stays empty with upscaling. */
fun Tracks.videoAspectRatio(): Float?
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
- [ ] **Step 4: Lay out `XrPlayer`** at Medium: screen, and a 900 x 180 dp window lowered by 385 dp with `LocalSpatialLayout.Panels`. The surface has 2560 x 1440 pixels, and both it and its quad are fitted to the video's shape. Until Task 5 the window holds play, pause and Back.
- [ ] **Step 4b: Stop in `onStop`, also in Full Space,** where the surface outlives the background and the sound would go on. `VideoPlayerActivity` skips its landscape request and brightness on XR devices.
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
- [ ] **Step 4: Put Back beside the space switch** with `FloatingBar(SpatialEdge.Top)`. That bar sits between the window and the screen and covers neither.
- [ ] **Step 5: Run the tests again.** Expected: PASS.
- [ ] **Step 6: Commit.** `feat(anime): add player controls for Full Space`

### Task 6: Subtitles, upscaling and menus

**Files:**
- Modify: `XrPlayer.kt`, `SpatialPlayer.kt`
- Test: `A/androidHostTest/.../videoplayer/UpscalingSizeTest.kt`

- [ ] **Step 1: Subtitles.** `SubtitleOverlay` on a transparent panel of the picture's fitted size, 20 dp in front of it.
- [ ] **Step 2: Upscaling.** The chain gets the video surface's pixel size instead of the window's. There is no wipe.
- [ ] **Step 3: Menus.** Subtitle, upscaling and cast menus open as `SpatialPopup` below the picture, at most 256 dp high and scrolling, with today's contents taken out of their Material dropdowns and sheets. Back closes the menu first. `:animeworld:shared` draws them through a slot that `XrPlayer` fills, since it has no XR types.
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
- [ ] **Step 3: Implement the list**, in the order Details shows it, on an `XrScenePanel` at the place the findings give for the screen size. The scroll position lives in the screen, because state in a side panel is lost.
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
@Test fun the_room_dims_while_playing_and_brightens_on_pause()
@Test fun opening_and_leaving_the_player_each_change_the_environment_once()
@Test fun pausing_never_uses_full_opacity()        // 1.0 blacks out the video
@Test fun turning_the_setting_off_brings_the_room_back()
@Test fun a_virtual_scene_is_not_dimmed()
```

- [ ] **Step 2: Run them.** Expected: FAIL.
- [ ] **Step 3: Screen size and side panel** are buttons in the control bar. The screen's size change is animated and keeps its center.
- [ ] **Step 4: Dimming** goes through the same code that applies the surroundings, so the two never fight over the passthrough value. Opening the player sets the black environment and 0.99 once, which blacks out the view for about a second, best together with the space change. While it is open, passthrough moves smoothly between 0.99 (paused) and 0.3 (playing) *(my call, to be judged on a headset)*. Leaving restores the surroundings once. `xrDimWhileWatching` lives in core beside `xrSurroundings`, because the settings module can't see `:animeworld:shared`.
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

## Findings from Task 1

Checked with a throwaway spike on `otaku_xr` (Media3 1.11.1, XR Compose 1.1.0-alpha01, SceneCore 1.1.0-alpha03). **Video, moving it, subtitles, upscaling, menus and dimming all work**, each under the conditions below. "Measured" means seen in logs or screenshots on the emulator. The emulator says nothing about real frame rate, and its view (about 80 degrees) is not a headset's.

**Changes this makes to the plan**

- The video surface is a `SurfaceEntity` in a `SceneCoreEntity`, not a `SpatialExternalSurface` (Tasks 3 and 6).
- `PlayerOutput.show` needs a size as well as a `Surface` (Tasks 3, 4 and 6).
- The screen sits 700 dp back, not 260, and the window moves down (Task 4).
- Dimming needs a black environment, and must never use exactly 1.0 for the bright end while it is in use (Task 8).

### For Tasks 3 and 4: the surface

- `SpatialExternalSurface` shows video, but has no way to set its size in pixels, and the upscaling pipeline needs one. This works for both:

```kotlin
// SurfaceEntity.setSurfacePixelDimensions needs ExperimentalSurfaceEntityPixelDimensionsApi
val pixelsPerMeter = session.scene.virtualPixelDensity.pixelsPerMeter
val entity = remember {
    SurfaceEntity.create(session = session, stereoMode = SurfaceEntity.StereoMode.MONO, parent = session.scene.activitySpace)
}
SceneCoreEntity(factory = { entity }, modifier = place, sizeAdapter = adapter)
// adapter.onLayoutSizeChanged(entity, size):
//   entity.shape = SurfaceEntity.Shape.Quad(FloatSize2d(size.width / pixelsPerMeter, size.height / pixelsPerMeter))
DisposableEffect(entity) {
    val surface = entity.getSurface()
    entity.setSurfacePixelDimensions(IntSize2d(width, height))              // first
    player.setVideoSurfaceHolder(SizedHolder(surface, width, height))       // second
    onDispose { player.clearVideoSurface(surface) }
}
```

- `SizedHolder` is a small `SurfaceHolder` of our own. Only `getSurface`, `getSurfaceFrame` (`Rect(0, 0, width, height)`) and the callbacks do something. To change the size, set the entity's pixel dimensions, then call `surfaceChanged` on the callbacks.
- Set the pixel dimensions before the player gets the surface. The other way round, a paused player with upscaling showed one solid color.
- Release with `clearVideoSurface(surface)`, never `clearVideoSurface()`. The flat view sometimes takes the player before the old surface reports that it is gone, and the version with an argument then does nothing.
- The surface stretches the picture to its quad. Fit the quad to the video's shape in the size's box: for Large, 16:9 is 1500 x 844, 4:3 is 1125 x 844, 21:9 is 1500 x 643. With that, 1280x720, 960x720, 1680x720 and 854x480 videos were whole and undistorted.
- Take the shape from the selected video track in `onTracksChanged` (`width * pixelWidthHeightRatio / height`, and its rotation). With upscaling, `onVideoSizeChanged` never comes and `player.videoSize` stays 0x0.

### For Task 4: moving between the spaces

- **Playing, 10 round trips:** position within 10 ms of the clock, no rebuffering, same decoder, audio track never recreated, no audio underrun. Sound was judged from these logs, not heard. With Anime4K, 5 round trips: about 45 ms behind, 2 frames dropped.
- A screen recording shows about 130 ms without a picture at each move, and no black flash.
- **Paused, 10 round trips:** the picture comes back by itself each time. Without upscaling it runs one or two frames ahead per move, while the position stays the same (0.7 s after 20 moves).
- To get the exact frame back after a move, use `seekTo(position + 1)`. `seekTo(currentPosition)` does nothing. With upscaling no seek is needed.
- **Order on entering:** the flat view lets go; the scene registers; `isSpatialUiEnabled` is true within about 150 ms; the surface exists about 50 ms later; the first frame comes 15 to 45 ms after that.
- **Order on leaving:** surface size 0x0, then the surface's dispose (it is still valid then), 5 to 10 ms around the scene's own dispose in either order; `isSpatialUiEnabled` is false about 30 ms later; first flat frame within about 40 ms.
- Each entry makes a new `Surface`.

| Event | Surface | Player |
|---|---|---|
| Home key and return | kept, same `Surface` | goes on playing unless told to stop |
| Screen off and on | kept, same `Surface` | goes on playing unless told to stop |
| Leaving Full Space | destroyed | moves to the flat view |
| `finish()` | destroyed after `onStop`, before `onDestroy` | must be released |

- So neither the surface nor its callbacks can stop the sound. **Stop in `onStop`.** Screen off gives `onPause` and `onStop` within 60 ms; the Home key gives `onStop` about 1.5 s after `onPause`.
- After returning, paused or playing, with or without upscaling, the right picture was there with no extra call. Playing on in the background with upscaling dropped 88 frames in 6 s.

### For Task 4: screen, window and sizes at scale 2.008

Offsets are in dp from the center of the `Subspace`. The viewer is about 700 dp in front of `z = 0` (calculated from screenshots).

| Size | Screen (16:9) | Screen y, z | Episode panel, 360 wide: center x, z |
|---|---|---|---|
| Large | 1500 x 844 | 0, -700 | 892, -600 |
| Medium | 1200 x 675 | 0, -700 | 690, -450 |
| Small | 900 x 506 | 0, -700 | 530, -300 |

- The window is 900 x 180 at `y = -385`, `z = 0` for all three. All three rows fit in view with the window (Large's panel only just), nothing overlaps, and the Home Space bar sits between window and screen.
- Seen from the front, the gap between Large and the window is about 84 dp, close to the 80 dp planned.
- At the planned 260 dp back, Large filled 94% of the view, the panel was out of view, and the Home Space bar covered the picture.
- A window left in the center pushes the screen out of view at the top, so the window has to move, with `offset` on its `SpatialCurvedRow`.
- **Set that offset back to 0 before `requestHomeSpace()`**, and lower the window again after entering. Otherwise Home Space opens where the lowered window was, the next entry starts from there, and each round trip sinks further, until the window is out of view. The spike waited 1 s after the reset; shorter waits are untested.
- A panel at the screen's own distance has text half as large as the window's. Nearer is easier to read, and only Medium and Small have room for it. For Large, `z = -583` is the calculated limit.
- `rotate(yaw = -20f)` turns the end panel toward the viewer. At Medium it just fits beside the screen. Not needed.
- After the Home key and return, the scale looked like 1.75 again. Everything is smaller then, so it still fits.

### For Task 5: controls

- Pointer clicks (the emulator's mouse) reach the window and its buttons while the video plays behind it.
- Clicking the video does nothing by itself. If a click should play or pause, a transparent panel has to take it.
- The system Back key reaches the screen's own `BackHandler` only when no menu is open.

### For Task 6: subtitles

- A transparent `SpatialPanel` with the screen's size and offset, 20 dp nearer (`z = -680`), draws in front of the picture and lets it show through. The existing `SubtitleOverlay(player, settings, modifier)` works in it unchanged and puts the text at the bottom of the picture.
- 20, 1, 0 and even -5 dp all drew in front on the emulator. Keep 20.
- Checked with 16:9 only. For 4:3 and 21:9, give the panel the fitted size of the video, not of the box, so the text stays on the picture.

### For Task 6: upscaling

Keep the button: FSR and Anime4K both work, and their output differs from Off and from each other.

| Surface and handover | With the pipeline |
|---|---|
| `SpatialExternalSurface`, `setVideoSurface` | picture freezes, sound goes on, no error |
| `SpatialExternalSurface`, `SizedHolder` | one solid color (a 1x1 buffer) |
| `SurfaceEntity` with pixel dimensions, `SizedHolder` | correct |

- Changing the mode live works, playing and paused. Rebuilding the player from Off to a mode and back keeps the position and works on the same surface.
- Use a **fixed** pixel box, 2560 x 1440, fitted to the video's shape, whatever the screen size. Changing the screen size then never touches the pipeline, and a paused picture stays right. The chain itself stops at twice the source size.
- With upscaling, a paused picture in the flat view looks stretched while the window is still resizing. It is right once the window settles.

### For Task 6: menus

| Opened from the 180 dp window | Result |
|---|---|
| `SpatialPopup` | whole, may be larger than the window |
| `SpatialDialog` | whole, but centered on the low window: ten items ran out of view at the bottom |
| `DropdownMenu`, `AlertDialog`, `ModalBottomSheet` | cut to the window's 180 dp |

- **Use `SpatialPopup`, below the picture:** `alignment = Alignment.BottomStart`, `offset = IntOffset(0, 116.dp)` in pixels from a button in the top row, content at most 256 dp high and scrolling. Eight items fit this way without covering the video. Opening upward covers it.
- Use `SpatialDialog` only for short content.
- Back closed all five, and the screen's own `BackHandler` didn't run. Items take clicks.
- A click outside closes both: in the window, on the video, or on nothing. With a popup that isn't focusable, a click on another control closes it **and** presses that control. With a dialog the click only closes it. `focusable = true` was checked for Back only.
- Existing menus that use Material's dropdowns, dialogs or sheets can't be reused as they are. Their contents can.

### For Task 8: dimming

- `preferredPassthroughOpacity = 0.3f` alone does **not** dim. Without a preferred environment the room was replaced by the system's own home scene (opacity went to 0.0).
- **It works with `preferredSpatialEnvironment = SpatialEnvironmentPreference(null, null)` set first.** The room is then clearly darker; video and window keep their brightness.
- **Every change to or from 1.0 fades the whole view to black and back, video and window included**, for about 1 s. `currentPassthroughOpacity` reports the new value about 0.55 s after the call.
- **Changes between values below 1.0 have no black fade** and arrive in about 20 ms, so the app can animate them. Over seven steps from 0.99 to 0.3 the room got darker step by step, and the video's brightness stayed the same.
- So: go to the black environment and 0.99 once, when the player opens in Full Space, ideally together with the space change. While it is open, animate between 0.99 and 0.3. Go back to the user's surroundings once, on leaving. Then pausing never blacks out the video. Combining it with the space change is untested.
- Setting the environment back to null while opacity is 1.0 shows no change.
- **With a virtual scene showing, 0.3 brings the real room back** at 30%, and the scene can't be seen. Don't touch the opacity then, as the plan's test says.
- Going from a virtual scene to My room leaves the old scene set as the environment. Set the black environment explicitly instead of relying on what is there.

### Not tested or not explained

- Real hardware: frame rate, brightness, what fits in view, and how far away feels right.
- Leaving with the system's own Full Space button, taking off the headset, process death, and `am kill`. The window offset can't be reset first in those cases.
- HDR, protected (DRM), streamed and rotated video. All tests used local H.264 files of up to 1680x720.
- Changing the space while buffering or right after the end.
- Untagged video had slightly different colors in space than in the flat view (near-black was darker, greens less strong). Not explained.
- `adb shell input mouse` and `input tap` don't reach a window in Full Space. `adb emu event mouse x y 0 1`, after a move with button 0, does. In one run the system's home window had taken the focus, and only restarting the app gave it back.

## Left for later

**Found in the walkthrough**

- A move between the spaces ends in "Playback failed: Unexpected runtime error" when the upscaling pipeline holds on to its surface for longer than 5 seconds. It was 2 seconds, Media3's own limit, which a busy emulator could pass. The app stands still while it waits.
- When that error comes in Home Space, it can go back two pages instead of one.
- With upscaling on, a paused picture keeps its old size after the window is resized, until Play. That is the price of the fix for the frozen paused player.
- After the system closes the activity in the background and brings it back, the episode panel is gone. The episode plays on return instead of staying paused.
- After the app's task is cleared with an episode open, the player opens again in Home Space.
- Closing a menu with a click on the control bar can leave a "0:00" bubble on the seek bar until the pointer moves over the window.
- A local file opened in `VideoPlayerActivity` over an open episode gets a window as low as the control bar.
- With an error showing, a long title is cut although there is still some room.
- In light theme with upscaling, the flat player's dark buttons are hard to read on the black bars beside the picture.

**Known from the build**

- After the subtitle settings, a subtitle chosen by hand goes back to the default. It did so before this plan too.
- A source that answers just after half a second makes the window grow and shrink at once.
- After the app is killed in the background it starts on Browse, not in the player. The place in the episode is kept.
- A paused stream loads again on each change of space, so its picture can come late on a slow connection.
- The episode panel uses the source's order, because the Reverse button on Details isn't saved.
- Downloaded videos have no episode panel.

**Not checked**

- A real headset: comfort, text size, brightness, frame rate (also with upscaling), what fits in view with a large screen, and input with eyes and hands.
- Scrolling the episode panel or a menu by dragging, and a real back gesture. The emulator can do neither.
- Casting to a real receiver. The Cast button stays hidden when none is near.
- HDR, protected (DRM) and rotated video, and Anime4K on a phone.
- Real sound, and a screen reader.
