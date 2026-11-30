# Player Picture Size (Zoom) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Let AnimeWorld viewers on Desktop and Android change how the video fills the screen (Fit, Fill, Stretch, 1:1 on Desktop) and zoom 50–300% with panning, from a picture-size popover and gestures, remembered per show.

**Architecture:** One pure model in `commonMain` (`PictureSize` + geometry and snapping functions) drives both players. A shared `PictureSizePopover` composable sits in each player's chrome action slot. Desktop applies the geometry when it draws the frame in `VideoFrame`; Android applies it as scale/translation on `PlayerView.videoSurfaceView`. Per-show choices live in one DataStore preference keyed by show URL.

**Tech Stack:** Kotlin Multiplatform, Compose Multiplatform, kotlinx.serialization, DataStore (`DataStoreHandlerObject`), vlcj (Desktop), Media3 `PlayerView` (Android).

**Spec:** Approved mockups. Desktop (variant C): https://claude.ai/artifact/GnbDXD5914fdYtw63WWpAV. Android (popover chosen over bottom sheet): https://claude.ai/artifact/FeNQsAQEWJC5LqWUcF9KRp. The decisions below are the spec where the mockups and the code disagree.

## Global Constraints

- Presets: Desktop `Fit`, `Fill`, `Stretch`, `1:1`. Android `Fit`, `Fill`, `Stretch` (no 1:1). Default `Fit`, zoom 100%.
- Zoom range 50%–300% (`0.5f..3f`). Slider step 5%. Keyboard step ±10 percentage points.
- Snapping (pinch, Ctrl/⌘ + scroll): within ±4% of Fit or Fill the level becomes exactly that preset. On release (Android) within ±8% it snaps.
- Pan only while the picture overflows the screen; never persisted; reset on a new episode and on preset change.
- Plain mouse scroll stays volume on Desktop. Ctrl or ⌘ + scroll zooms around the pointer.
- Desktop keys: `Z` cycles Fit → Fill → Stretch → 1:1 → Fit. `Shift+Z` resets to Fit. `=`/`+` zoom in, `-` zoom out. **`0` is NOT reset**: digits already jump to 0–90% of the episode.
- Android: pinch zooms, two-finger drag pans. One-finger vertical drag (brightness/volume), horizontal drag (seek), tap and double-tap (play/pause) are unchanged.
- Android haptic tick when a pinch snaps to Fit or Fill: `HapticFeedbackType.SegmentTick`.
- "Remember for this show" switch: on by default; while on, every change saves for the show; turning it off deletes the show's entry and stops saving until turned on again. Hidden when the show URL is unknown (downloaded files).
- A saved value equal to the default (Fit, 100%) removes the show's entry instead of storing it.
- Copy: popover title "Picture size"; switch "Remember for this show"; hint "Pinch the video to zoom. Two fingers move it." (Android) / "Drag the picture to move it when it's bigger than the screen." (Desktop). HUD texts: preset name, or `"<n>%"`.
- Every lazy/animated item rule from the repo applies; popover enter/exit uses `AnimatedVisibility` with `fadeIn() + scaleIn(transformOrigin = …)` matching the anchor corner.

## Review Focus

1. A second finger lands during a one-finger seek drag on Android: the seek ends with playback resumed (today `onDragEnd` resumes play; a cancelled drag must too), and the zoom doesn't jump. Test in Task 5.
2. The video size changes mid-playback (HLS quality switch, next episode): zoom level kept, pan re-clamped, Fill recomputed, no black gap at an edge. Test in Task 1 (`clampsPanAfterVideoShrinks`).
3. Window resize, fullscreen toggle or rotation while zoomed: same expectation as 2. Covered by the same pure function; Task 4 and 5 recompute on size change.
4. A downloaded file plays (no show URL): the switch is hidden, nothing is saved, nothing crashes. Test in Task 3 (`hidesRememberSwitchWithoutShow`) and Task 2 (`nullShowUrlNeverSaves`).
5. The stored JSON is corrupt or names an unknown preset: falls back to Fit without crashing the player. Test in Task 2 (`corruptStoreReadsAsEmpty`).

---

### Task 1: Picture-size model and geometry

**Files:**
- Create: `animeworld/shared/src/commonMain/kotlin/com/programmersbox/anime/shared/videoplayer/PictureSize.kt`
- Test: `animeworld/shared/src/commonTest/kotlin/com/programmersbox/anime/shared/videoplayer/PictureSizeTest.kt`

**Interfaces:**
- Produces:
  - `@Serializable enum class PicturePreset(val label: String) { Fit("Fit"), Fill("Fill"), Stretch("Stretch"), Original("1:1") }`
  - `@Serializable data class PictureSize(val preset: PicturePreset = PicturePreset.Fit, val zoom: Float = 1f)` — `zoom` multiplies the preset's base scale; ignored for `Stretch`. `companion object { val Default = PictureSize() }`
  - `data class PictureTransform(val left: Float, val top: Float, val width: Float, val height: Float)` with `fun scaleX(fitWidth: Float)` / `scaleY(fitHeight: Float)` helpers returning `width / fitWidth`, `height / fitHeight`.
  - `fun pictureTransform(container: Size, video: Size, size: PictureSize, pan: Offset): PictureTransform` — `video` in pixels; `Original` base = 1 container px per video px. Pan is clamped inside (see `clampPan`).
  - `fun clampPan(container: Size, picture: Size, pan: Offset): Offset` — each axis to `±max(0, (picture - container) / 2)`.
  - `fun fillZoom(container: Size, video: Size): Float` — Fill base ÷ Fit base.
  - `fun zoomTo(current: PictureSize, targetFitRelative: Float, fillZoom: Float): PictureSize` — clamps to `0.5f..3f` and snaps within ±4% (relative) of `1f` → `PictureSize(Fit)` or of `fillZoom` → `PictureSize(Fill)`; otherwise `PictureSize(Fit, z)`. Callers convert the current size to a Fit-relative level with `fitRelative(size, fillZoom)`.
  - `fun fitRelative(size: PictureSize, fillZoom: Float): Float` — Fit→zoom, Fill→zoom×fillZoom; Stretch/Original→1f.
  - `fun settle(size: PictureSize, fillZoom: Float): PictureSize` — release snap within ±8%.
  - `fun PictureSize.nextPreset(presets: List<PicturePreset>): PictureSize` — next preset in list order, zoom 1.
  - `fun zoomAnchoredPan(pan: Offset, anchor: Offset, ratio: Float): Offset` — keeps the point under `anchor` (relative to container center) still: `(pan - anchor) * ratio + anchor`.

- [ ] **Step 1: Write the failing tests** (`kotlin.test`, `Size`/`Offset` from `androidx.compose.ui.geometry`)

```kotlin
private val screen = Size(3440f, 1440f)   // 21:9
private val video = Size(1920f, 1080f)

@Test fun fitLetterboxesAndCenters() {
    val t = pictureTransform(screen, video, PictureSize.Default, Offset.Zero)
    assertEquals(2560f, t.width, 0.5f); assertEquals(1440f, t.height, 0.5f)
    assertEquals(440f, t.left, 0.5f); assertEquals(0f, t.top, 0.5f)
}
@Test fun fillCoversScreen() {
    val t = pictureTransform(screen, video, PictureSize(PicturePreset.Fill), Offset.Zero)
    assertEquals(3440f, t.width, 0.5f); assertTrue(t.height > 1440f)
}
@Test fun stretchMatchesScreenIgnoringZoom() {
    val t = pictureTransform(screen, video, PictureSize(PicturePreset.Stretch, zoom = 2f), Offset.Zero)
    assertEquals(3440f, t.width, 0.5f); assertEquals(1440f, t.height, 0.5f)
}
@Test fun originalIsOnePixelPerPixel() {
    val t = pictureTransform(screen, video, PictureSize(PicturePreset.Original), Offset.Zero)
    assertEquals(1920f, t.width, 0.5f); assertEquals(1080f, t.height, 0.5f)
}
@Test fun zoomOutShrinksBelowFit() {
    val t = pictureTransform(screen, video, PictureSize(zoom = 0.5f), Offset.Zero)
    assertEquals(1280f, t.width, 0.5f)
}
@Test fun panIsClampedToOverflow() {
    val t = pictureTransform(screen, video, PictureSize(zoom = 2f), Offset(10_000f, -10_000f))
    assertEquals(0f, t.left, 0.5f)                       // right-most pan shows the left edge
    assertEquals(1440f - t.height, t.top, 0.5f)
}
@Test fun noPanWhenPictureFits() {
    assertEquals(Offset.Zero, clampPan(screen, Size(2560f, 1440f), Offset(300f, 40f)))
}
@Test fun clampsPanAfterVideoShrinks() {   // Review Focus 2: quality switch / resize
    // A pan kept from a wider picture: 1.2x Fit of a 16:9 video on 21:9 is 3072x1728, so x has no room to pan.
    val t = pictureTransform(screen, Size(640f, 360f), PictureSize(zoom = 1.2f), Offset(2000f, 2000f))
    assertEquals(184f, t.left, 0.5f)                    // (3440 - 3072) / 2, centered
    assertEquals(0f, t.top, 0.5f)                       // y clamped to the 288 px overflow: top edge shows
}
@Test fun zoomSnapsToFitAndFill() {
    val fill = fillZoom(screen, video)                    // 1.34375
    assertEquals(PictureSize(PicturePreset.Fit), zoomTo(PictureSize(zoom = 1.2f), 1.03f, fill))
    assertEquals(PictureSize(PicturePreset.Fill), zoomTo(PictureSize(zoom = 1.2f), fill * 0.97f, fill))
    assertEquals(PictureSize(PicturePreset.Fit, 1.2f), zoomTo(PictureSize.Default, 1.2f, fill))
}
@Test fun zoomClampsToRange() {
    assertEquals(0.5f, zoomTo(PictureSize.Default, 0.1f, 1.3f).zoom)
    assertEquals(3f, zoomTo(PictureSize.Default, 9f, 1.3f).zoom)
}
@Test fun settleSnapsWithinEightPercent() {
    assertEquals(PictureSize(PicturePreset.Fit), settle(PictureSize(zoom = 1.07f), 1.34f))
    assertEquals(PictureSize(PicturePreset.Fit, 1.15f), settle(PictureSize(zoom = 1.15f), 1.34f))
}
@Test fun nextPresetCyclesAndResetsZoom() {
    val desktop = PicturePreset.entries
    assertEquals(PictureSize(PicturePreset.Fill), PictureSize(PicturePreset.Fit, 2f).nextPreset(desktop))
    assertEquals(PictureSize(PicturePreset.Fit), PictureSize(PicturePreset.Original).nextPreset(desktop))
    val android = listOf(PicturePreset.Fit, PicturePreset.Fill, PicturePreset.Stretch)
    assertEquals(PictureSize(PicturePreset.Fit), PictureSize(PicturePreset.Stretch).nextPreset(android))
}
@Test fun anchoredZoomKeepsPointStill() {
    assertEquals(Offset(-100f, 0f), zoomAnchoredPan(Offset.Zero, Offset(100f, 0f), 2f))
}
```

- [ ] **Step 2: Run to verify failure**

Run: `./gradlew :animeworld:shared:jvmTest --tests "com.programmersbox.anime.shared.videoplayer.PictureSizeTest"`
Expected: FAIL, unresolved references.

- [ ] **Step 3: Implement the interfaces above in `PictureSize.kt`.** `nextPreset` on a preset missing from the list (Original on Android) returns the list's first entry.

- [ ] **Step 4: Run to verify pass** — same command, all green.

- [ ] **Step 5: Commit** `feat(anime-player): picture size model and geometry`

---

### Task 2: Per-show memory and show URL plumbing

**Files:**
- Modify: `animeworld/shared/src/commonMain/kotlin/com/programmersbox/anime/shared/StorageHolder.kt` (add `var showUrl: String? = null`)
- Modify: `animeworld/desktop/src/jvmMain/kotlin/com/programmersbox/desktop/GenericAnimeDesktop.kt:97-99` (set `showUrl = infoModel.url`)
- Modify: `animeworld/src/main/java/com/programmersbox/animeworld/GenericAnime.kt:260-263` (same)
- Modify: `animeworld/shared/src/androidMain/kotlin/com/programmersbox/anime/shared/videoplayer/VideoViewModel.kt:244-246` (clear `showUrl`)
- Modify: `animeworld/shared/src/commonMain/kotlin/com/programmersbox/anime/shared/videoplayer/VideoPlayerSettings.kt` (new preference)
- Create: `animeworld/shared/src/commonMain/kotlin/com/programmersbox/anime/shared/videoplayer/PictureSizeMemory.kt`
- Test: `animeworld/shared/src/commonTest/kotlin/com/programmersbox/anime/shared/videoplayer/PictureSizeMemoryTest.kt`

**Interfaces:**
- Consumes: `PictureSize`, `PictureSize.Default` (Task 1).
- Produces:
  - `val videoPlayerPictureSizes: DataStoreHandlerObject<String, Map<String, PictureSize>>` — key `stringPreferencesKey("video_player_picture_sizes")`, default `emptyMap()`, JSON via `kotlinx.serialization`; `mapToType` returns `emptyMap()` when decoding throws.
  - `fun decodePictureSizes(json: String): Map<String, PictureSize>` / `fun encodePictureSizes(map: Map<String, PictureSize>): String` (used by the handler; `Json { ignoreUnknownKeys = true }`; any exception → empty map).
  - `fun Map<String, PictureSize>.withPictureSize(showUrl: String?, size: PictureSize?): Map<String, PictureSize>` — null `showUrl` returns `this`; null or `Default` size removes the entry; otherwise puts it.
  - `fun Map<String, PictureSize>.pictureSizeFor(showUrl: String?): PictureSize` — `Default` when absent or `showUrl` null.

- [ ] **Step 1: Write failing tests**

```kotlin
@Test fun savesAndReads() {
    val m = emptyMap<String, PictureSize>().withPictureSize("show/1", PictureSize(PicturePreset.Fill))
    assertEquals(PictureSize(PicturePreset.Fill), m.pictureSizeFor("show/1"))
}
@Test fun defaultRemovesEntry() {
    val m = mapOf("show/1" to PictureSize(PicturePreset.Fill)).withPictureSize("show/1", PictureSize.Default)
    assertTrue(m.isEmpty())
}
@Test fun nullSizeRemovesEntry() { /* withPictureSize("show/1", null) on a 1-entry map → empty */ }
@Test fun nullShowUrlNeverSaves() {   // Review Focus 4
    assertTrue(emptyMap<String, PictureSize>().withPictureSize(null, PictureSize(PicturePreset.Fill)).isEmpty())
    assertEquals(PictureSize.Default, mapOf("x" to PictureSize(PicturePreset.Fill)).pictureSizeFor(null))
}
@Test fun roundTripsJson() {
    val m = mapOf("a" to PictureSize(PicturePreset.Fit, 1.5f), "b" to PictureSize(PicturePreset.Original))
    assertEquals(m, decodePictureSizes(encodePictureSizes(m)))
}
@Test fun corruptStoreReadsAsEmpty() {   // Review Focus 5
    assertTrue(decodePictureSizes("{not json").isEmpty())
    assertTrue(decodePictureSizes("""{"a":{"preset":"Huge","zoom":2.0}}""").isEmpty())
}
```

- [ ] **Step 2: Run to verify failure** — `./gradlew :animeworld:shared:jvmTest --tests "*.PictureSizeMemoryTest"`, unresolved references.
- [ ] **Step 3: Implement `PictureSizeMemory.kt`, the preference, and the `showUrl` plumbing.**
- [ ] **Step 4: Run to verify pass**, then `./gradlew :animeworld:shared:jvmTest :animeworld:compileNoFirebaseDebugKotlin :animeworld:desktop:compileKotlinJvm` to catch the plumbing.
- [ ] **Step 5: Commit** `feat(anime-player): remember picture size per show`

---

### Task 3: Shared picture-size popover

**Files:**
- Create: `animeworld/shared/src/commonMain/kotlin/com/programmersbox/anime/shared/videoplayer/PictureSizePopover.kt`
- Test: `animeworld/shared/src/jvmTest/kotlin/com/programmersbox/anime/shared/videoplayer/PictureSizePopoverTest.kt` (`runComposeUiTest`, as in `onboarding/PlayerSetupStepTest.kt`)

**Interfaces:**
- Consumes: Task 1 types.
- Produces:
  - `@Composable fun PictureSizeButton(size: PictureSize, presets: List<PicturePreset>, remember: Boolean?, hint: String, onSizeChange: (PictureSize) -> Unit, onRememberChange: (Boolean) -> Unit, onOpenChange: (Boolean) -> Unit = {})` — an `IconButton` (icon `Icons.Default.AspectRatio`, content description `"Picture size"`, tinted with the primary color when `size != PictureSize.Default`) that toggles a `Popup` anchored to itself, aligned so it grows away from the nearest screen corner. `remember == null` hides the switch. `onOpenChange` lets Desktop keep bars visible while open.
  - Popup content `PictureSizePanel(...)` (internal, same params minus button): title row "Picture size" with the current level text (`preset.label`, or `"${(zoom*100).roundToInt()}%"` when zoom ≠ 1); `SingleChoiceSegmentedButtonRow` of `presets`; `Slider(valueRange = 50f..300f, steps = 49)` disabled for Stretch, writing `PictureSize(Fit, value/100)` (snapping via `zoomTo` is for gestures only); the hint text; the switch row; a "Reset to Fit" `TextButton`.
  - Esc and an outside click close the popup (`PopupProperties(focusable = true, dismissOnClickOutside = true)`).

- [ ] **Step 1: Write failing UI tests**: `presetClickReportsPreset` (click "Fill" → `onSizeChange(PictureSize(Fill))`), `sliderDisabledForStretch`, `resetReportsDefault`, `hidesRememberSwitchWithoutShow` (`remember = null` → no node with text "Remember for this show"), `showsZoomPercent` (`PictureSize(Fit, 1.5f)` → text "150%").
- [ ] **Step 2: Run to verify failure** — `./gradlew :animeworld:shared:jvmTest --tests "*.PictureSizePopoverTest"`.
- [ ] **Step 3: Implement.**
- [ ] **Step 4: Run to verify pass.**
- [ ] **Step 5: Commit** `feat(anime-player): picture size popover`

---

### Task 4: Desktop wiring

**Files:**
- Modify: `animeworld/shared/src/jvmMain/kotlin/com/programmersbox/anime/shared/videoplayer/DesktopPlayerScreen.kt` (`VideoFrame` at :514, scroll handler at :343, `onKey` at :267, `bottomActions` at :414)
- Modify: `animeworld/shared/src/jvmMain/kotlin/com/programmersbox/anime/shared/videoplayer/DesktopPlayerOverlays.kt:194` (`PlayerShortcuts`)
- Create: `animeworld/shared/src/jvmMain/kotlin/com/programmersbox/anime/shared/videoplayer/DesktopPictureZoom.kt`
- Test: `animeworld/shared/src/jvmTest/kotlin/com/programmersbox/anime/shared/videoplayer/DesktopPictureZoomTest.kt`, update `PlayerShortcutsTest.kt`

**Interfaces:**
- Consumes: Tasks 1–3, `storageHolder.showUrl`, `videoPlayerPictureSizes`.
- Produces:
  - `internal sealed interface ZoomKey { data object Cycle; data object Reset; data object In; data object Out }` and `internal fun zoomKeyFor(key: Key, shift: Boolean): ZoomKey?` — `Z`→Cycle, `Shift+Z`→Reset, `Key.Equals`/`Key.Plus`/`Key.NumPadAdd`→In, `Key.Minus`/`Key.NumPadSubtract`→Out.
  - `internal fun scrollZoomRatio(scrollDeltaY: Float): Float = 1.1f.pow(-scrollDeltaY)`.
  - `VideoFrame(frame, size: State<PictureSize>, pan: State<Offset>, modifier)` draws with `pictureTransform(...)` (still reading state only in the draw phase; animate `left/top/width/height` with `animateRectAsState` keyed on non-drag changes, snap during drags).

- [ ] **Step 1: Write failing tests**: `zoomKeyFor` table (Z, Shift+Z, =, +, -, numpad, and `Key.Zero` → null), `scrollZoomRatio(-1f) == 1.1f`, and `PlayerShortcutsTest.keysTextMatchesTodaysSheet` expecting four new rows right after `"[ / ]"`, keys text `"Z"`, `"Shift + Z"`, `"+ / -"`, `"Ctrl/⌘ + wheel"`, with labels "Picture size: next preset", "Picture size: reset", "Zoom in / out", "Zoom around the pointer" (`ShortcutEntry(listOf("Shift", "Z"), …, separator = " + ")`).
- [ ] **Step 2: Run to verify failure** — `./gradlew :animeworld:shared:jvmTest --tests "*.DesktopPictureZoomTest" --tests "*.PlayerShortcutsTest"`.
- [ ] **Step 3: Implement** in this order: state (`PictureSize` loaded from `videoPlayerPictureSizes` for `storageHolder.showUrl`, pan `Offset`, `rememberSwitch = true`), `VideoFrame` geometry, scroll (`isCtrlPressed || isMetaPressed` → `zoomTo(..., fitRelative * scrollZoomRatio)` + `zoomAnchoredPan`; else volume as today), drag pan (`detectDragGestures` in its own `pointerInput`, active only while the transform overflows), keys in `onKey` before the digit branch, `PictureSizeButton` in `bottomActions` before fullscreen, HUD via the existing `feedback.hud(Icons.Default.AspectRatio, text)`. Save to the store on every committed change while the switch is on (debounced 300 ms); switch off → `withPictureSize(showUrl, null)`. Reset pan when `PlayerSource` changes.
- [ ] **Step 4: Run tests**, then `./gradlew :animeworld:desktop:run` and check by hand: each preset on a 1080p stream; Ctrl/⌘+scroll zooms around the pointer and snaps at Fit/Fill; drag pans only when overflowing; window resize and fullscreen re-clamp; plain scroll still changes volume; mini player unaffected; reopen the show restores the size.
- [ ] **Step 5: Commit** `feat(anime-desktop): picture size and zoom in the player`

---

### Task 5: Android wiring

**Files:**
- Modify: `animeworld/shared/src/androidMain/kotlin/com/programmersbox/anime/shared/videoplayer/VideoPlayerCompose.android.kt` (`AndroidView` factory at :563, `topActions` at :402, `detectMediaPlayerGesture` at :944)
- Create: `animeworld/shared/src/androidMain/kotlin/com/programmersbox/anime/shared/videoplayer/PinchZoom.kt`
- Test: `animeworld/shared/src/androidHostTest/kotlin/com/programmersbox/anime/shared/videoplayer/PinchZoomTest.kt`

**Interfaces:**
- Consumes: Tasks 1–3, `storageHolder.showUrl`.
- Produces:
  - `fun Modifier.pinchZoom(enabled: Boolean, onGesture: (centroid: Offset, zoomRatio: Float, panDelta: Offset) -> Unit, onEnd: () -> Unit): Modifier` — `awaitEachGesture` on `PointerEventPass.Initial`; does nothing until a second pointer is down, then consumes every change so the one-finger detectors cancel; ends when fewer than 2 pointers remain.
  - `internal fun applySurfaceTransform(view: View, transform: PictureTransform, fit: Size, container: Size)` — sets `scaleX/scaleY` (`transform.scaleX(fit.width)` …) and `translationX/Y` (`transform.left + transform.width/2 - container.width/2`, same for y) on `PlayerView.videoSurfaceView`. `resizeMode` stays `RESIZE_MODE_FIT`.
  - Video size from `exoPlayer.videoSize` (`width * pixelWidthHeightRatio`, `height`), updated in `Player.Listener.onVideoSizeChanged`.

- [ ] **Step 1: Write failing tests**: `applySurfaceTransform` on a plain `View` (Robolectric if `androidHostTest` already uses it; otherwise assert on a tiny pure `surfaceTransformValues(...)` returning the four floats) for Fit (1,1,0,0), Fill on 20:9, and a panned 2× zoom. Plus `dragCancelResumesPlayback`: refactor the horizontal drag in `detectMediaPlayerGesture` to pass `onDragCancel = onDragEnd`, and test that the function wiring calls `onDragEnd` when the drag is cancelled (Review Focus 1). If gesture testing needs a device, keep the refactor and move this check to Step 4.
- [ ] **Step 2: Run to verify failure** — `./gradlew :animeworld:shared:testAndroidHostTest --tests "*.PinchZoomTest"` (use the module's existing host-test task name).
- [ ] **Step 3: Implement**: `pinchZoom` on the gesture box modifier; `zoomTo` with the haptic tick when the result's preset changes to Fit/Fill; `settle` on end; `PictureSizeButton(presets = listOf(Fit, Fill, Stretch), hint = "Pinch the video to zoom. Two fingers move it.")` in `topActions` before the cast button; apply the transform whenever size, pan, video size or view size changes; hide bars while pinching; persist like Desktop.
- [ ] **Step 4: Device check** on the Samsung (`adb -s R5CX12GDWPZ`) with `./gradlew :animeworld:assembleNoFirebaseDebug` then `adb -s R5CX12GDWPZ install -r animeworld/build/outputs/apk/noFirebase/debug/*.apk` (gradle install hits every device). Check both blur on (TextureView) and blur off (SurfaceView): pinch to Fill ticks once; two-finger pan; one-finger brightness/volume/seek still work; second finger during a seek drag leaves playback running; subtitles stay on screen while zoomed; rotate and return keeps the size.
- [ ] **Step 5: Commit** `feat(anime-android): pinch zoom and picture size popover`

---

### Task 6: Changelog

**Files:** Modify: `CHANGELOG.md` (Unreleased → AnimeWorld section, one bullet: "Picture size in the video player: Fit, Fill, Stretch (and 1:1 on Desktop), zoom from 50% to 300% with pinch or Ctrl/⌘ + scroll, remembered per show.")

- [ ] **Step 1: Add the bullet. Step 2: Commit** `docs(changelog): player picture size`
