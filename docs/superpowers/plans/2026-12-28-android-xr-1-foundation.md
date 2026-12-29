# Android XR, plan 1 of 4: Foundation

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** All three apps run in Home Space on the Android XR emulator, and a switch takes them into Full Space, where the rail floats, Details splits into two panels, and surroundings can be chosen.

**Architecture:** Shared code registers floating bars and side panels in a `SpatialSlots` registry through `LocalSpatialLayout`, which is null everywhere except Full Space. A new Android-only module, `:kmpuiviews:xr`, draws the registry with XR Compose around the app. Only the three phone apps depend on it.

**Tech Stack:** Kotlin 2.5, Compose Multiplatform 1.13.0, XR Compose 1.1.0-alpha01, SceneCore 1.1.0-alpha03, Navigation3, Koin, DataStore.

**Spec:** `docs/superpowers/specs/2026-12-28-android-xr-design.md`. Visual references are linked there.

## Global Constraints

- `androidx.xr.compose:compose` `1.1.0-alpha01`, `androidx.xr.scenecore:scenecore` `1.1.0-alpha03`. XR Runtime comes in through them. No XR Material 3, no ARCore.
- No `androidx.xr` import outside `:kmpuiviews:xr` and the three app modules. `:UIViews`, `:animeworld:shared` and `:animeworldtv` must not depend on `:kmpuiviews:xr`.
- With `LocalSpatialLayout` null, every screen draws exactly what it draws today.
- minSdk 28. XR feature is `android:required="false"`.
- Floating bars 20 dp off the edge, targets at least 48 dp, text at least 14 sp.
- Settings are visible and searchable only on XR devices, and labelled "Experimental".
- Lazy items use `Modifier.animateItem()`. Motion uses the theme's motion scheme.
- Build and test with `noFirebase`. The installed debug package ends in `.noFirebase.debug`.
- Ask the user before any emulator or device session, and use `adb -s <serial>`.
- Run `/verify` before commits that contain code. End commit messages with the session's attribution lines.
- After each task, report the remaining time estimate and the clock time.

## What waits for a later plan

| Piece | Plan |
|---|---|
| Anime player in space, episode panel, screen size, dimming, its Side panels setting | 2 |
| Two-page manga, reader panels and bars, Full Space reader type and direction, its Side panels setting | 3 |
| Novel reader panels and bars, keeping the place in the text, its Side panels setting | 4 |

Until then the readers and the player show in the window at its Browse size, with the shell's switch above. Each plan is written when the one before it is done, because Task 1 can change what they build on.

## Review Focus

1. **A phone is rotated with a dialog, sheet or half-typed search open.** The activity no longer restarts; nothing may be lost, cut off or left in the old size. (Task 3)
2. **Back is started and then cancelled between two screens with different panels.** The first screen's panels return, with no leftovers. (Task 2)
3. **The switch is pressed twice, or Full Space is refused.** One request runs at a time. On failure the app stays usable and says so. (Task 4)
4. **A menu or tooltip opens inside a side panel.** It appears at that panel, not in the app window. (Tasks 1 and 4)
5. **The app is in Full Space and Android kills and restores it, or the user leaves and returns.** Bars and panels match the actual space, not the remembered one. (Task 4)

## File map

| File | Responsibility |
|---|---|
| `kmpuiviews/src/commonMain/.../spatial/SpatialLayout.kt` | `SpatialEdge`, `SpatialLayout`, `LocalSpatialLayout`, `spatialWindowSize` |
| `kmpuiviews/src/commonMain/.../spatial/SpatialSlots.kt` | The registry and the layout that writes to it |
| `kmpuiviews/src/commonMain/.../spatial/SpaceController.kt` | `SpaceController`, `Space`, `Surroundings`, `LocalSpaceController`, saved settings |
| `kmpuiviews/designsystem/src/commonMain/.../presentation/components/SpaceSwitch.kt` | The Home / Full button |
| `kmpuiviews/xr/src/main/java/com/programmersbox/kmpuiviews/xr/XrSpatialRoot.kt` | Draws the registry |
| `.../xr/ProvideSpatialLayout.kt` | Fills the locals, applies "Open in" |
| `kmpuiviews/src/commonMain/.../spatial/RequestingSpaceController.kt` | One space request at a time; no XR types, so it is tested on the JVM |
| `.../xr/XrSurroundings.kt` | Applies the surroundings to the scene |
| `kmpuiviews/feature/settings/src/commonMain/.../settings/appearance/XrSearchItems.kt` | Settings search entries |
| `.../xr/XrModule.kt` | Koin module that registers them |
| `kmpuiviews/feature/settings/src/commonMain/.../settings/appearance/XrSettingsGroup.kt` | The settings group |

`...` in `kmpuiviews` paths is `kotlin/com/programmersbox/kmpuiviews`.

---

### Task 1: Module, libraries, and proof that the root works

**Files:**
- Modify: `gradle/android.versions.toml` (`composeXr`, `scenecore`), `settings.gradle.kts`, `ci/module-graph.json`, `UIViews/build.gradle.kts:134`
- Create: `kmpuiviews/xr/build.gradle.kts`
- Throwaway, never committed: a spike activity in `kmpuiviews/xr/src/debug/` with its own manifest entry, launched from MangaWorld debug

**Interfaces:**
- Produces: module `:kmpuiviews:xr`, namespace `com.programmersbox.kmpuiviews.xr`, plugin `otaku-library`, with `api(projects.kmpuiviews)`, `implementation(projects.kmpuiviews.designsystem)`, the Koin BOM (`:telemetry` exposes Koin without a version), the two XR libraries, and `testImplementation` of `TestDeps.junit` and coroutines test.

- [ ] **Step 1: Set the versions and add the module.** `composeXr = "1.1.0-alpha01"`, `scenecore = "1.1.0-alpha03"`. Remove the unused `xr` bundle, the ARCore and XR Material 3 entries only it used, and the commented line at `UIViews/build.gradle.kts:134`.
- [ ] **Step 2: Build it.** `./gradlew :kmpuiviews:xr:assembleDebug`. Expected: BUILD SUCCESSFUL. The module has no flavors.
- [ ] **Step 3: Regenerate the CI graph.** `CI=true ./gradlew ciModuleGraph`. Expected: `:kmpuiviews:xr` appears in `ci/module-graph.json`.
- [ ] **Step 4: Ask the user for an emulator session.** Then install `system-images;android-34;android-xr-preview-playstore;arm64-v8a` and create an AVD named `otaku_xr`. Fall back to `android-xr-v3-playstore` if it doesn't boot.
- [ ] **Step 5: Write the spike.** One `Subspace` with a `SpatialCurvedRow` around the content; two Navigation3 screens that register different side panels and window sizes, using the simplest registry that works.
- [ ] **Step 6: Check each of these and write down the result, with screenshots:**
  - The window and side panels change when moving forward, back, and on a cancelled predictive back, with no blank window.
  - Theme colors, `LocalNavActions` and a `koinViewModel()` from the screen work inside a side panel.
  - A dropdown menu opened in a side panel appears at that panel. If not, find which locals must come from the panel (`LocalView`, `LocalDensity`, `LocalConfiguration`, `LocalContext`).
  - Resizing the window works with the manifest's `configChanges`, and what happens without it.
  - An `Orbiter` outside the `Subspace` follows the resized window.
  - `requestFullSpace()` and `requestHomeSpace()` return `Success`, and `isSpatialUiEnabled` follows.
  - Whether a bar registered by a screen that is animating out flickers.
- [ ] **Step 7: Stop if the registry idea fails**, and report to the user. Otherwise delete the spike and add the findings that affect later tasks to the end of this plan.
- [ ] **Step 8: Commit.** `build: add the XR module and update XR Compose`

### Task 2: The registry, in shared code

**Files:**
- Create: `SpatialLayout.kt`, `SpatialSlots.kt`, `SpaceController.kt` (see the file map)
- Modify: `kmpuiviews/build.gradle.kts` (add `commonLibs.cmp.ui.test` and `compose.desktop.currentOs` to `jvmTest` if they are missing)
- Test: `kmpuiviews/src/jvmTest/kotlin/com/programmersbox/kmpuiviews/spatial/SpatialSlotsTest.kt`, `SpatialSettingsTest.kt`

**Interfaces:**
- Produces:

```kotlin
enum class SpatialEdge { Start, Top, Bottom }

interface SpatialLayout {
    @Composable fun FloatingBar(edge: SpatialEdge, content: @Composable () -> Unit)
    @Composable fun Panels(
        main: DpSize,
        start: (@Composable () -> Unit)? = null,
        end: (@Composable () -> Unit)? = null,
        sideWidth: Dp = 360.dp,
    )
}
val LocalSpatialLayout: ProvidableCompositionLocal<SpatialLayout?>   // default null

@Stable class PanelRequest(val main: DpSize, val start: SlotContent?, val end: SlotContent?, val sideWidth: Dp)
@Stable class SlotContent(val locals: CompositionLocalContext, val content: @Composable () -> Unit)
@Stable class SpatialSlots {
    val panels: PanelRequest?                       // latest registration, snapshot state
    fun bar(edge: SpatialEdge): SlotContent?        // latest registration for that edge
}
class RegisteringSpatialLayout(slots: SpatialSlots) : SpatialLayout

/** Expanded in Full Space, so narrow windows never pick the phone layout. */
fun spatialWindowSize(actual: WindowSizeClass, layout: SpatialLayout?): WindowSizeClass

enum class Space { Home, Full }
enum class Surroundings { MyRoom, Virtual }
@Stable interface SpaceController {
    val space: Space
    val surroundings: Surroundings
    val switching: Boolean
    fun enterFullSpace()
    fun exitFullSpace()
    fun setSurroundings(value: Surroundings)
}
val LocalSpaceController: ProvidableCompositionLocal<SpaceController?>   // default null

val xrOpenIn: DataStoreHandlerObject<String, Space>                 // key "xr_open_in", default Home
val xrSurroundings: DataStoreHandlerObject<String, Surroundings>    // key "xr_surroundings", default MyRoom
```

- [ ] **Step 1: Write the failing tests** with `runComposeUiTest`. A test host composes screens under a `RegisteringSpatialLayout` and draws `slots` beside them.

```kotlin
@Test fun the_latest_panels_win()                 // shell 1080x700, screen 620x700 -> main == DpSize(620.dp, 700.dp)
@Test fun leaving_a_screen_restores_the_one_below()   // remove the screen -> main == DpSize(1080.dp, 700.dp), end == null
@Test fun a_cancelled_back_leaves_no_leftovers()  // A shown, B composed over it then removed -> panels are A's, registered once
@Test fun edges_are_independent()                 // screen sets Top only -> Start is still the shell's
@Test fun a_bar_updates_when_its_screen_state_changes()   // text "1" becomes "2" without a new registration
@Test fun content_keeps_its_screens_locals()      // LocalTest provides "screen" at the screen, "root" at the root -> reads "screen"
@Test fun null_panels_are_not_registered()        // Panels(main, start = null, end = null) -> start and end are null

@Test fun phone_width_is_untouched_without_a_layout()   // Compact stays Compact
@Test fun full_space_is_always_expanded()               // Compact -> widthSizeClass == Expanded
@Test fun unknown_saved_values_fall_back()              // "xr_open_in" = "Moon" -> Home
```

- [ ] **Step 2: Run them.** `./gradlew :kmpuiviews:jvmTest --tests "*spatial*"`. Expected: FAIL, unresolved references.
- [ ] **Step 3: Implement.** Registrations are a snapshot list of holders added and removed in a `DisposableEffect`. Content and size go through `rememberUpdatedState`, so a change doesn't move the holder to the top. `locals` is `currentCompositionLocalContext`.
- [ ] **Step 4: Run the tests again.** Expected: PASS.
- [ ] **Step 5: Commit.** `feat: let screens register floating bars and side panels`

### Task 3: Manifests, activity hook, and Home Space

**Files:**
- Modify: `{mangaworld,animeworld,novelworld}/src/main/AndroidManifest.xml`
- Modify: `UIViews/src/main/java/com/programmersbox/uiviews/BaseMainActivity.kt`, `UIViews/src/main/java/com/programmersbox/uiviews/presentation/navigation/HomeNav.kt:30`
- Modify: `animeworld/shared/src/androidMain/kotlin/com/programmersbox/anime/shared/videoplayer/VideoPlayerCompose.android.kt:255-290`
- Create: `animeworld/shared/src/androidMain/kotlin/com/programmersbox/anime/shared/videoplayer/XrDevice.kt`
- Test: `animeworld/shared/src/androidHostTest/kotlin/com/programmersbox/anime/shared/videoplayer/XrDeviceTest.kt`

**Interfaces:**
- Produces: `@Composable protected open fun SpatialHost(content: @Composable () -> Unit) = content()` in `BaseMainActivity`, wrapped around `HomeNav`; `internal fun Context.isXrDevice(): Boolean`, which checks the system feature `android.software.xr.api.spatial`.

- [ ] **Step 1: Write the failing test** (Robolectric): `isXrDevice()` is false by default, and true after `shadowOf(packageManager).setSystemFeature("android.software.xr.api.spatial", true)`.
- [ ] **Step 2: Run it.** `./gradlew :animeworld:shared:testAndroidHostTest --tests "*XrDeviceTest"`. Expected: FAIL, unresolved reference.
- [ ] **Step 3: Implement it.** In the player, skip `requestedOrientation` and window brightness changes when it is true, and finish the loading handoff at once, since no rotation will come. Phones keep today's path.
- [ ] **Step 4: Edit the manifests.** Add `<uses-feature android:name="android.software.xr.api.spatial" android:required="false" />` and `android:configChanges="orientation|screenSize|screenLayout|smallestScreenSize"` on each `MainActivity`.
- [ ] **Step 5: Add the hook**, and make `HomeNav` use `spatialWindowSize(calculateWindowSizeClass(activity), LocalSpatialLayout.current)`.
- [ ] **Step 6: Search for code that relied on the restart.** `isChangingConfigurations`, `Configuration.orientation`, `remember { }` around a window size, and `values-land` or `layout-land` resources. List each with "fine" or a fix in the commit message.
- [ ] **Step 7: Run the tests and build.** `./gradlew :animeworld:shared:testAndroidHostTest :mangaworld:assembleNoFirebaseDebug :animeworld:assembleNoFirebaseDebug :novelworld:assembleNoFirebaseDebug :animeworldtv:assembleNoFirebaseDebug`. Expected: PASS and BUILD SUCCESSFUL.
- [ ] **Step 8: Ask the user for a phone emulator session, then check rotation.** In each app: Browse with a half-typed search, Details, reader or player, an open dialog, an open bottom sheet, and split screen. Expected: nothing closes, no text is lost, and layouts fill the new size. The player must still open in landscape, and return to portrait on leaving.
- [ ] **Step 9: Commit.** `feat: run in Home Space on Android XR and handle rotation in place`

### Task 4: Draw the registry in Full Space

**Files:**
- Create: `XrSpatialRoot.kt`, `ProvideSpatialLayout.kt`, `RequestingSpaceController.kt` (see the file map)
- Create: `kmpuiviews/designsystem/src/commonMain/.../presentation/components/SpaceSwitch.kt`
- Modify: `{mangaworld,animeworld,novelworld}/build.gradle.kts` and each `MainActivity.kt` (override `SpatialHost`)
- Test: `kmpuiviews/designsystem/src/jvmTest/.../presentation/components/SpaceSwitchTest.kt`, `kmpuiviews/src/jvmTest/kotlin/com/programmersbox/kmpuiviews/spatial/RequestingSpaceControllerTest.kt`

**Interfaces:**
- Consumes: Task 2's types, Task 3's `SpatialHost`.
- Produces:

```kotlin
@Composable fun ProvideSpatialLayout(content: @Composable () -> Unit)   // the only function apps call
@Composable internal fun XrSpatialRoot(slots: SpatialSlots)
enum class SpaceResult { Success, Unsupported, Error }
class RequestingSpaceController(
    scope: CoroutineScope,
    request: suspend (Space) -> SpaceResult,
    onFailed: () -> Unit,
) : SpaceController {
    fun onSystemSpace(space: Space)   // called from the composition when spatial UI turns on or off
}
@Composable fun SpaceSwitch(controller: SpaceController, modifier: Modifier = Modifier)
```

- [ ] **Step 1: Write the failing tests.** `request` is a fake, so no XR runtime is needed.

```kotlin
@Test fun a_second_press_while_switching_is_ignored()   // two enterFullSpace() calls -> request called once
@Test fun a_refused_request_keeps_the_space_and_reports()   // Error -> space == Home, onFailed called once, switching == false
@Test fun the_space_follows_the_system()                // system reports Home while Full was expected -> space == Home

@Test fun switch_says_where_it_goes()    // Home -> "Enter Full Space"; Full -> "Home Space"
@Test fun switch_is_disabled_while_switching()
```

- [ ] **Step 2: Run them.** `./gradlew :kmpuiviews:designsystem:jvmTest --tests "*SpaceSwitchTest"` and `./gradlew :kmpuiviews:jvmTest --tests "*RequestingSpaceControllerTest"`. Expected: FAIL.
- [ ] **Step 3: Implement the controller and switch.** `space` comes from `LocalSpatialCapabilities.current.isSpatialUiEnabled`, never from the last request. `onFailed` shows `InAppNotifier.error("Couldn't switch spaces", …)`.
- [ ] **Step 4: Implement `ProvideSpatialLayout`.** Not an XR device: call `content()` and nothing else. XR device: provide the controller always, and the layout only while spatial UI is enabled. The content stays at one place in the composition, so switching never rebuilds the app's screens.
- [ ] **Step 5: Implement `XrSpatialRoot`.** Panels: `Subspace { SpatialCurvedRow { … } }` around a `SpatialMainPanel` of size `main`. Side panels are `sideWidth` wide and as tall as `main`. Bars: `Orbiter` with `OrbiterPosition.CenterStart`, `TopCenter` or `BottomCenter`, 20 dp outside the edge, pill shape. Append `SpaceSwitch` to whatever holds the top edge. Provide each slot's `locals`, then the panel's own values for the locals Task 1 named.
- [ ] **Step 6: Animate.** Side panels fade and turn in from the window's edge, over the theme's default spatial spec, and fade when their screen closes. On entering Full Space the rail and side panels move out from the window; leaving reverses it. With system animations off, they appear at once.
- [ ] **Step 7: Wire the apps.** Each `MainActivity` overrides `SpatialHost` with `ProvideSpatialLayout`.
- [ ] **Step 8: Run the tests, then confirm the TV app is clean.** `./gradlew :animeworldtv:dependencies --configuration noFirebaseDebugRuntimeClasspath | grep androidx.xr`. Expected: tests PASS, no output from grep.
- [ ] **Step 9: Ask the user for an emulator session, then check.** Click, scroll and type inside a side panel, re-enter Full Space five times looking for white frames, and restore after `am kill`. Look at the untested list in the findings.
- [ ] **Step 10: Commit.** `feat: draw floating bars and side panels in Full Space`

### Task 5: The shell floats

**Files:**
- Modify: `kmpuiviews/shell/src/commonMain/kotlin/com/programmersbox/kmpuiviews/presentation/HomeNav.kt:181-207,555`
- Test: `kmpuiviews/shell/src/jvmTest/kotlin/com/programmersbox/kmpuiviews/presentation/SpatialShellTest.kt`

**Interfaces:**
- Consumes: `LocalSpatialLayout`, `LocalSpaceController`, `SpaceSwitch`.
- Produces: `@Composable internal fun ShellSpatial(layout: SpatialLayout, showNavBar: Boolean, rail: @Composable () -> Unit)`; the shell's window size `DpSize(840.dp, 700.dp)`.

- [ ] **Step 1: Write the failing tests.**

```kotlin
@Test fun the_rail_floats_in_full_space()             // Start edge shows the rail; the window has none
@Test fun the_rail_leaves_when_the_nav_bar_is_hidden()   // showNavBar = false -> no Start bar
@Test fun the_shell_sets_the_window_size()            // panels.main == DpSize(840.dp, 700.dp)
@Test fun the_top_edge_is_always_registered()         // showNavBar = false -> Top is still there, so the switch is too
@Test fun home_space_rail_ends_with_the_switch()      // controller present, layout null -> switch in the rail
@Test fun no_switch_without_xr()                      // both null -> no switch
```

- [ ] **Step 2: Run them.** `./gradlew :kmpuiviews:shell:jvmTest --tests "*SpatialShellTest"`. Expected: FAIL.
- [ ] **Step 3: Implement.** With a layout, register the rail, an empty top bar and the window size, and draw no rail in the row. The floating rail wraps its height instead of filling it.
- [ ] **Step 4: Run all shell tests.** `./gradlew :kmpuiviews:shell:jvmTest`. Expected: PASS.
- [ ] **Step 5: Commit.** `feat: float the side rail in Full Space`

### Task 6: Details as two panels

**Files:**
- Modify: `kmpuiviews/feature/details/src/commonMain/kotlin/com/programmersbox/kmpuiviews/presentation/details/DetailsLandscape.kt:281-640`
- Modify: `.../details/DetailsScreen.kt:534,637,669` (loading state)
- Test: `kmpuiviews/feature/details/src/jvmTest/kotlin/com/programmersbox/kmpuiviews/presentation/details/DetailsPanesTest.kt`

**Interfaces:**
- Consumes: `LocalSpatialLayout`.
- Produces: `@Composable internal fun DetailsPanes(header: @Composable () -> Unit, chapters: @Composable () -> Unit, modifier: Modifier = Modifier)`, used by both the loaded and loading states.

- [ ] **Step 1: Write the failing tests.**

```kotlin
@Test fun both_panes_share_the_window_without_a_layout()
@Test fun chapters_move_to_the_end_panel_in_full_space()   // end panel shows chapters, window shows only the header
@Test fun the_window_is_420_by_700()                       // panels.main == DpSize(420.dp, 700.dp), sideWidth == 400.dp
@Test fun chapter_scroll_survives_a_space_change()         // scroll to item 30, provide a layout -> item 30 still visible
@Test fun selecting_in_the_panel_updates_the_window()      // click in chapters -> count shown in the header pane
```

- [ ] **Step 2: Run them.** `./gradlew :kmpuiviews:feature:details:jvmTest --tests "*DetailsPanesTest"`. Expected: FAIL.
- [ ] **Step 3: Pull today's two panes into local composables** and pass them to `DetailsPanes`, which holds the existing `ListDetailPaneScaffold` for the flat case. No visual change without a layout.
- [ ] **Step 4: Check the chapter pane outside the window.** Swipe actions, context menus, tooltips and scrollbar must not rely on the window's size or scaffold padding.
- [ ] **Step 5: Run all Details tests.** `./gradlew :kmpuiviews:feature:details:jvmTest`. Expected: PASS.
- [ ] **Step 6: Commit.** `feat: split Details into two panels in Full Space`

### Task 7: Settings

**Files:**
- Create: `XrSettingsGroup.kt`, `XrSearchItems.kt`, `XrModule.kt` (see the file map)
- Modify: `.../settings/appearance/AppearanceScreen.kt`, `kmpuiviews/src/commonMain/composeResources/values/strings.xml`, `ProvideSpatialLayout.kt`, each app's Koin setup
- Test: `kmpuiviews/feature/settings/src/jvmTest/.../settings/appearance/XrSettingsGroupTest.kt`, `XrSearchItemsTest.kt` beside it

**Interfaces:**
- Consumes: `LocalSpaceController`, `xrOpenIn`, `xrSurroundings`.
- Produces: `@Composable fun XrSettingsGroup()`, which draws nothing when the controller is null; `val xrModule: Module`; `class XrSearchItems(isXrDevice: Boolean) : SearchRegistryItem`.

- [ ] **Step 1: Write the failing tests.**

```kotlin
@Test fun nothing_shows_without_xr()
@Test fun the_group_shows_space_open_in_and_surroundings()   // title "XR headset", label "Experimental"
@Test fun surroundings_explain_themselves_in_home_space()    // disabled, "Works in Full Space"
@Test fun picking_open_in_saves_it()                         // tap Full Space -> xrOpenIn.get() == Space.Full
@Test fun search_items_are_empty_on_phones()
@Test fun search_finds_xr_settings_on_a_headset()            // "headset", "full space" and "passthrough" each match
```

- [ ] **Step 2: Run them.** `./gradlew :kmpuiviews:feature:settings:jvmTest --tests "*XrSettingsGroupTest" --tests "*XrSearchItemsTest"`. Expected: FAIL.
- [ ] **Step 3: Implement.** Follow the segmented group style used on the same screen. Entries lead to `Screen.Settings.Appearance`.
- [ ] **Step 4: Apply "Open in".** `ProvideSpatialLayout` calls `enterFullSpace()` once per cold start when it is `Full`. A restored activity doesn't ask again (`rememberSaveable`).
- [ ] **Step 5: Run the tests again.** Expected: PASS.
- [ ] **Step 6: Commit.** `feat: add XR headset settings`

### Task 8: Surroundings

**Files:**
- Create: `kmpuiviews/xr/src/main/java/com/programmersbox/kmpuiviews/xr/XrSurroundings.kt`; modify `ProvideSpatialLayout.kt`
- Create: `scripts/xr/make_scenes.py`, and one `.glb` in each app: `{mangaworld,animeworld,novelworld}/src/main/assets/xr/surroundings.glb`

**Interfaces:**
- Consumes: `Surroundings`, SceneCore's `SpatialEnvironment` (`preferredSpatialEnvironment`, `preferredPassthroughOpacity`).

- [ ] **Step 1: My room.** Clear the preferred environment and set passthrough opacity to `1f`.
- [ ] **Step 2: Make the scenes.** The script writes flat-shaded shapes with the look mockup's colors: a dark theatre for anime, a rooftop at dusk for manga, a lake at night for novels. The floor sits at y = 0, and nothing is nearer than 3 m. Each file is under 5 MB.
- [ ] **Step 3: Virtual.** Load the app's `xr/surroundings.glb` as the environment geometry, off the main thread, and set passthrough opacity to `0f`. A missing or broken file falls back to the system's own environment.
- [ ] **Step 4: Check on the emulator** (ask first): switching both ways, the choice after a restart, and leaving Full Space. If the scenes look bad after one round of fixes, ship the system environment as Virtual, as the spec allows, and delete the scenes and the script.
- [ ] **Step 5: Commit.** `feat: choose your surroundings in Full Space`

### Task 9: Walkthrough, docs, and full test run

**Files:**
- Modify: `CHANGELOG.md` (`[Unreleased]`, Shared), `CLAUDE.md` (module table), the docs site's setup pages

- [ ] **Step 1: Ask the user, then walk through each app on the XR emulator, in both spaces.** Browse, Details, reader or player, Favorites, lists, notifications, global search, every Settings page, extensions, onboarding from a fresh install. Use sources as on a normal install, and only test items created for this.
- [ ] **Step 2: Fix what is broken.** Anything that belongs to plans 2 to 4 goes on a list at the end of this plan.
- [ ] **Step 3: Repeat Review Focus 1 to 5 by hand** and record the results.
- [ ] **Step 4: Run everything.** `./gradlew test`, then `python3 scripts/ci/affected_targets.py --base origin/develop --explain`. Expected: PASS, and the three phone apps are listed.
- [ ] **Step 5: Check a release build.** `./gradlew :mangaworld:assembleNoFirebaseRelease`, then start it on a phone emulator. Expected: no crash from code shrinking, with XR libraries present.
- [ ] **Step 6: Record the APK size change** for one app, before and after, in the PR text.
- [ ] **Step 7: Write the changelog entry.** It says "Experimental" and "tested on the emulator only".
- [ ] **Step 8: Commit.** `docs: describe Android XR support`

## Findings from Task 1

Checked with a throwaway spike on the XR emulator (`android-xr-preview-playstore`, API 34). The registry works as designed: after going forward, going back, and starting back then cancelling it, the window size, panels and bars were right each time. Starting and cancelling back was tried with synthetic events only. The system back key works; the system back gesture is untested.

**For Task 2**

- `rememberSaveable` inside a side panel is lost when the panel leaves, both on a space switch and on navigation. Bars were not tested. State that matters stays in the screen or its view model.
- With synthetic predictive back events, the screen being revealed registers at once, so the window takes its size before back is finished and changes back on cancel.

**For Task 3**

- Resizing without `configChanges` neither crashed nor restarted the activity on this image. Keep the attribute anyway: the KDoc of `SpatialMainPanel` (XR Compose 1.1.0-alpha01) says resizing the main panel crashes without it.

**For Task 4**

- **Empty a side panel's content yourself when it leaves.** XR Compose 1.1.0-alpha01 only detaches a removed `SpatialPanel`; its content keeps running, and its menus and tooltips still open. Hold a `present` state, set it to false in `onDispose`, and draw nothing when it is false.
- **Wrap slot content in `key(registration)`.** Otherwise the next screen's panel inherits the last one's remembered state, and for a moment its view model.
- **Give the `SpatialCurvedRow` a `requiredWidth`** of the window plus its side panels. The `Subspace` is only about 1384 dp wide by default and squeezes the last panel.
- Set `requiredWidth` on the row, not on the panels: on the panels it made the end panel overlap the window.
- **Keep the window centered.** With one side panel, put a `SpatialSpacer` of the same size on the other side. Without it the window sits off center, and moves further with every switch between the spaces.
- **Locals that come from the panel:** `LocalView` (or menus and tooltips open in the app window), `LocalFocusManager` (or clearing focus does nothing) and `LocalWindowInfo` (or `isWindowFocused` is false in the panel while its field has focus and takes text). Do not take `LocalConfiguration` from the panel: its value is out of date.
- Neither `LocalConfiguration` nor `LocalWindowInfo.containerSize` gives a side panel's size. Content that needs it must measure itself.
- Dialogs opened from a side panel appear in the app window whatever the locals, which is what the design wants.
- **Never pass a stored lambda straight to `Orbiter(content = …)`.** It keeps the first one it gets. Pass a lambda that reads the registry.
- Next to a 220 dp wide window, the top bar was also 220 dp wide and its buttons wrapped. A start bar is hidden behind a start panel, so a screen with a start panel needs another place for the rail's actions.
- Side panels change about 0.3 s before the system finishes resizing the window, and overlap it meanwhile. Fade new panels in once the window has its new size.
- `requestFullSpace()` can return `Success` at once while the app is still leaving Full Space. Run one request at a time and trust only `isSpatialUiEnabled`.
- Compose the `Subspace` and the `Orbiter`s only while `isSpatialUiEnabled` is true, next to the content and not around it. The window's remembered state then survives the switch, and Home Space gets its old window size back.
- The system scales the app 1.75 on the first Full Space entry after launch and 2.008 on later ones, so judge sizes at 2.008 (found in Task 5).
- CI runs only `jvmTest` and `testAndroidHostTest`, so logic worth testing goes in shared modules, not in `:kmpuiviews:xr`.

**Not tested or not explained**

- Two screenshots taken 3 s after re-entering Full Space were fully white. Not explained; five more cycles didn't show it.
- Typing in a side panel sometimes got no text, while the system's home window held focus. Not explained.
- Not tested: the system back gesture, pointer clicks inside side panels, process death and restore, right-to-left layout, a second density, and the system's own Full Space button.

## Findings from Task 9

- **A minified app needs `compileOnly` on `com.android.extensions.xr:extensions-xr`.** Google asks for it, in the app module, never as `implementation`. With `-dontwarn` instead, the build passes, but R8 renames the methods of the headset's callback interfaces and the app crashes at start with `AbstractMethodError`. Only a release build on the XR emulator shows this. Update its version together with the XR libraries.
- `LocalWindowInfo.containerSize` changes 0.2 to 0.7 s before the window's view really has the new size. Wait for the view's size, as `rememberWindowSize()` does.
- Emulator mouse clicks need a move event to the same spot first. Without it, the press lands on the previous spot, in every app.
- `screencap` sometimes returns a fully black picture while a recording shows none. Take the picture again.

## Left for later

**Plan 2 (AnimeWorld player)**

- `VideoPlayerActivity` opens from Full Space in a normal Home Space window, and closing it goes back to Full Space. It asks for landscape and sets the brightness, which mean little on a headset.
- The Settings group counts its rows by hand. Update the count when the player adds one.

**Plans 3 and 4 (readers)**

- Each reader has to hide the rail when it floats a start bar of its own.
- The wait for the resized window only compares sizes, so it can match an old one. When screens change from A to B and
  quickly back to A, the window can still have A's size from before while the system is about to resize it to B. A's side
  panels then come out before the window has settled. The readers change the window size more often, so check it there.

**Only testable on a headset**

- Scrolling a side panel, and the system back gesture with its cancel. The emulator gives side panels neither wheel nor drag input, and its image has no back gesture.
- Comfort, text size, colors, frame rate, and hand input.
- The scale changes between the first Full Space entry (1.75) and later ones (2.008).

**Other**

- The XR libraries add native code for all four CPU types. Leaving out the 32-bit ones would make the APK smaller.
- In the system's small floating window, the system's own overlay takes every press, so our Full Space button can't be reached there. The system's expand button brings back a normal window.
- `./gradlew test` hangs in `sharedutils`, with or without this work: `importCount`, `letterCountTest` and `fileInfoTest` each wait for `git ls-files` before reading its output, which no longer fits in the pipe. Turtle, which runs the command, waits up to 60 minutes each time. `dependencyInfo` next to them fails because it reads `build.gradle` files that no longer exist.
