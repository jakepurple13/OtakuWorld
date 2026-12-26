# AnimeWorld TV, plan 1 of 5: Watch something

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** The existing `:animeworldtv` module builds again and, using only a remote, someone can install an extension, browse a source, open a show and watch an episode.

**Architecture:** The TV app extends the shared `OtakuApp` and `GenericSharedAnime`, reuses the phone's view models, and registers its own Compose for TV screens for the existing `NavKey`s. The phone's navigation graph moves out of `kmpModule` so the TV can leave it out. Playback logic that isn't phone-only moves from `VideoViewModel` into a `PlaybackSession` both players use.

**Tech Stack:** Kotlin, Compose, `androidx.tv:tv-material` 1.1.0, Navigation3 with Koin 4.2.2, Media3 1.11.1 (`media3-ui-compose`), Robolectric 4.18.1 for focus tests.

**Spec:** `docs/superpowers/specs/2026-12-26-animeworld-tv-design.md`. Visual reference: https://claude.ai/artifact/L1T4bzNuDz6nzCEjuPAVCG (Side menu, Spotlight).

## Global Constraints

- No new Gradle module. Package, namespace and app ID stay `com.programmersbox.animeworldtv`. Manifest banner and icon stay.
- Two flavors, `noFirebase` and `full`; minSdk 28. Build and test with `noFirebase`.
- TV screens use `androidx.tv.material3`, imported class by class. No `androidx.compose.material3` components on a TV screen.
- Dark only. No blur. Safe area 48 dp left and right, 28 dp top and bottom.
- Cards grow to 1.08 with a white outline. Buttons and rows invert to near-white when focused.
- Every screen sets a first focus. Rows and grids remember the last focused item. Back restores focus to the item that opened the screen.
- Lazy items use `Modifier.animateItem()`.
- No screen may assume episode thumbnails or landscape art.
- MangaWorld, NovelWorld, phone AnimeWorld and the desktop apps must behave exactly as before.
- Ask the user before any emulator or device session, and use `adb -s <serial>`.
- End commit messages with the session's attribution lines. Run `/verify` before commits that contain code.
- After each task, report the remaining time estimate and the clock time.

## What waits for a later plan

| Piece | Plan | Why |
|---|---|---|
| Next and Previous buttons, Up next | 2 | They need the episode-order rules that Up next adds. |
| Lists, notes, moods, translate, bookmark and download actions in Details | 3 | They open Library features. |
| Open on phone | 4 | Needs the phone link. |
| Player styles Floating and Cinematic, upscaling, theme choices, full subtitle style page | 5 | Each is a setting, and Settings is built there. Plan 1 ships the Classic style and the Crimson theme. |
| CI build target for the TV app | 5 | As in the spec. Until then a break in the TV app shows only in a local build. |

## Review Focus

1. **Hold OK opens a panel, then the finger lifts.** That key-up must not press the panel's first row. (Task 3)
2. **A show lists the same episode URL twice, or has 1,000+ episodes.** The list must not crash on duplicate keys, and must stay usable. (Task 7)
3. **The focused item disappears** (source changed, list refreshed). Focus must land on another item, never nowhere. (Task 3)
4. **Switching episode or server from inside the player.** The old player closing must not wipe the new episode's stream data, and the old position must be saved first. (Task 10)
5. **A stream with no known length, or Right held down near the end.** Jumping must neither crash nor skip past the end and close the player. (Task 10)

## File map

New files are under `animeworldtv/src/main/java/com/programmersbox/animeworldtv/` unless a full path is given.

| File | Responsibility |
|---|---|
| `AnimeWorldTV.kt`, `MainActivity.kt` | App start and the one activity |
| `GenericAnimeTv.kt` | `GenericInfo` for the TV, `tvAppModule` |
| `ui/TvTheme.kt` | Colors, type, safe area sizes |
| `ui/TvFocus.kt` | `TvFocusMemory` and its modifiers |
| `ui/TvComponents.kt` | Cover card, buttons, chips, list row |
| `ui/TvPanel.kt` | The one right-side panel every choice uses |
| `ui/TvCover.kt` | Cover image and the background made from its colors |
| `shell/TvRoot.kt`, `shell/SideMenu.kt`, `shell/TvNavGraph.kt` | Side menu, navigation host, screen registration |
| `browse/BrowseScreen.kt`, `extensions/ExtensionsScreen.kt`, `details/DetailsScreen.kt` | Screens |
| `player/LoadingHost.kt` | Server panel and full-screen loading |
| `player/PlayerScreen.kt`, `player/PlayerKeys.kt`, `player/JumpSeeker.kt`, `player/PlayerPanels.kt`, `player/TvPlayerViewModel.kt` | Player |
| `animeworld/shared/src/androidMain/.../videoplayer/PlaybackSession.kt` | Playback logic shared with the phone |
| `animeworld/shared/src/androidMain/.../videoplayer/SubtitleOverlay.kt` | Styled subtitles over any player surface |
| `animeworld/shared/src/commonMain/.../EpisodeOrder.kt` | Episode order, ranges, resume target |

Test command for the TV module, called **TV tests** below:
`./gradlew :animeworldtv:testNoFirebaseDebugUnitTest`

---

### Task 1: Let an app choose its navigation graph and its sync ID

**Files:**
- Modify: `kmpuiviews/shell/src/commonMain/kotlin/com/programmersbox/kmpuiviews/di/AppModule.kt:177,190`
- Modify: `kmpuiviews/shell/src/androidMain/kotlin/com/programmersbox/kmpuiviews/KmpOtakuApp.kt`
- Modify: `kmpuiviews/shell/src/jvmMain/kotlin/com/programmersbox/kmpuiviews/DesktopUi.kt:308,634`
- Modify: `kmpuiviews/src/commonMain/kotlin/com/programmersbox/kmpuiviews/utils/DIClasses.kt`
- Modify: `UIViews/src/main/java/com/programmersbox/uiviews/di/KmpInteropModule.kt`, `UIViews/src/main/java/com/programmersbox/uiviews/OtakuApp.kt`
- Test: `kmpuiviews/shell/src/jvmTest/kotlin/com/programmersbox/kmpuiviews/di/NavGraphSplitTest.kt`, `.../di/KoinGraphTest.kt`

**Interfaces:**
- Produces: `KmpOtakuApp.navigationGraph: Module` (`protected open val`, default `buildKmpGraph()`); `AppConfig(..., val syncAppId: String = appName.lowercase())`; `OtakuApp.syncAppId: String?` (`open val`, default `null`, meaning "use the app name").

- [ ] **Step 1: Write the failing test.** Collect the definition keys of a module and everything it includes (`Module.mappings` with `@OptIn(KoinInternalApi::class)`).

```kotlin
@Test fun kmpModule_has_no_screens() =
    assertTrue(kmpModule.allKeys().none { "RecentScreen" in it })

// Guards the test above: proves the search text finds screens where they are
@Test fun buildKmpGraph_has_the_screens() =
    assertTrue(buildKmpGraph().allKeys().any { "RecentScreen" in it })

@Test fun syncAppId_defaults_to_the_app_name() =
    assertEquals("animeworld", AppConfig("AnimeWorld", BuildType.NoFirebase, false).syncAppId)

@Test fun syncAppId_can_differ_from_the_app_name() =
    assertEquals("animeworld", AppConfig("AnimeWorldTV", BuildType.NoFirebase, false, syncAppId = "animeworld").syncAppId)
```

- [ ] **Step 2: Run it.** `./gradlew :kmpuiviews:shell:jvmTest --tests "*NavGraphSplitTest"`. Expected: FAIL (`syncAppId` doesn't exist).
- [ ] **Step 3: Implement.** Remove `buildKmpGraph()` from `appModule`'s `includes`. `koinSetup()` includes `navigationGraph`. Both `includes(kmpModule, …, desktopTabsModule)` calls in `DesktopUi` add `buildKmpGraph()`; the headless sync calls at 209 and 256 show no UI and stay as they are. `KoinGraphTest` includes `buildKmpGraph()` too, so it still verifies the screens. `SupabaseAppId` is built from `AppConfig.syncAppId`; `kmpInterop` passes `(androidApplication() as? OtakuApp)?.syncAppId` when it isn't null.
- [ ] **Step 4: Make `shortcutSetup()` safe on TVs.** `getSystemService(ShortcutManager::class.java)` can return null on devices without that service: return early then.
- [ ] **Step 5: Run the shell tests.** `./gradlew :kmpuiviews:shell:jvmTest`. Expected: PASS, including `KoinGraphTest` and `HeadlessKoinTest`.
- [ ] **Step 6: Build every existing app.** `./gradlew :mangaworld:assembleNoFirebaseDebug :animeworld:assembleNoFirebaseDebug :novelworld:assembleNoFirebaseDebug :mangaworld:desktop:compileKotlinJvm :animeworld:desktop:compileKotlinJvm :novelworld:desktop:compileKotlinJvm`. Expected: BUILD SUCCESSFUL.
- [ ] **Step 7: Commit.** `refactor: let each app choose its navigation graph and sync ID`

### Task 2: The TV module builds and starts

**Files:**
- Modify: `settings.gradle.kts:80`, `animeworldtv/build.gradle.kts`, `animeworldtv/src/main/AndroidManifest.xml`, `animeworldtv/src/main/res/values/{strings,themes,colors}.xml`, `gradle/android.versions.toml`, `ci/module-graph.json`
- Modify: `UIViews/src/main/java/com/programmersbox/uiviews/ExampleSourceSetup.kt` (`internal` → public)
- Rewrite: `AnimeWorldTV.kt`, `MainActivity.kt`
- Create: `GenericAnimeTv.kt`
- Create: `animeworld/shared/src/commonMain/kotlin/com/programmersbox/anime/shared/EpisodeVideoScreen.kt`
- Modify: `animeworld/src/main/java/com/programmersbox/animeworld/GenericAnime.kt` (`playOrCast` uses the shared function)
- Delete: every other `.kt` file in `animeworldtv`, all of `res/layout`, `res/xml/leanback_preferences.xml`, `res/drawable/{movie.png,default_background.xml}`
- Test: `animeworldtv/src/test/java/com/programmersbox/animeworldtv/{TvKoinTest,TvFocusHarnessTest}.kt`, `animeworld/shared/src/commonTest/.../EpisodeVideoScreenTest.kt`

All Leanback code goes now, not screen by screen as the spec says: it depends on the removed `:anime_sources` module, so the module cannot compile with it. The old `compose` package goes with it: `FocusGroup.kt` predates `focusRestorer`, and the rest is tied to the old models. Git history keeps both.

**Interfaces:**
- Consumes: `navigationGraph`, `syncAppId` (Task 1).
- Produces:
  - `class AnimeWorldTV : OtakuApp()` with `syncAppId = "animeworld"`, `navigationGraph = tvNavGraph()`, the same `createFirebaseIds()` values as `AnimeApp`, and no shortcuts.
  - `val tvAppModule: Module`; `fun tvNavGraph(): Module` in `shell/TvNavGraph.kt` (empty for now).
  - `class GenericAnimeTv(...) : GenericSharedAnime(appConfig), GenericInfo`
  - `fun episodeVideoScreen(storage: KmpStorage, model: KmpChapterModel, infoModel: KmpInfoModel, seedColor: Int?): VideoScreen`
  - `fun StorageHolder.hold(storage: KmpStorage, model: KmpChapterModel, infoModel: KmpInfoModel)`
  - `data class NowPlaying(val show: KmpInfoModel, val episode: KmpChapterModel)` and `StorageHolder.nowPlaying: NowPlaying?`, set by `hold`.
  - Test helpers in `animeworldtv/src/test/java/com/programmersbox/animeworldtv/TvKeys.kt`: `fun ComposeTestRule.press(key: Key, times: Int = 1)` and `fun ComposeTestRule.hold(key: Key)` (key-down, repeats past the long-press time, key-up).

- [ ] **Step 1: Write the shared test** `episodeVideoScreen_carries_the_resume_and_watched_keys`: for a storage with link `https://cdn/x.m3u8` and header `referer = https://site`, the result has `showPath = "https://cdn/x.m3u8"`, `referer = "https://site"`, `episodeUrl` and `episodeName` from the episode, `itemUrl` from the show, `downloadOrStream = false`. A second case without the header falls back to `storage.source`.
- [ ] **Step 2: Run it.** `./gradlew :animeworld:shared:jvmTest --tests "*EpisodeVideoScreenTest"`. Expected: FAIL to compile.
- [ ] **Step 3: Move the non-casting half of `GenericAnime.playOrCast`** into the two functions, and call them from there. Rerun: PASS.
- [ ] **Step 4: Set up the module.** Uncomment `":animeworldtv"`. Rewrite the build file after `animeworld/build.gradle.kts`: same dependencies minus baseline profile, cast, file chooser, slide-to-act, recycler and Glide/KSP; plus `tv-material`, `media3-ui-compose` (new catalog entry `exoplayeruicompose`, version `media3Version`), `projects.kmpuiviews.shell`. Tests get JUnit 4, Robolectric 4.18.1, `ui-test-junit4`, `ui-test-manifest` and `koin-test`, with `testOptions.unitTests.isIncludeAndroidResources = true`. Add `animeworld/src/examples/assets` as a static asset folder for debug only, so the built-in Example source plays without internet.
- [ ] **Step 5: Manifest.** One activity, `MainActivity`, keeping `LEANBACK_LAUNCHER`, banner and landscape; `android:launchMode="singleTask"`; `configChanges="keyboard|keyboardHidden|navigation|screenSize|smallestScreenSize|screenLayout|uiMode"`. Keep `leanback` required and `touchscreen` not required. Permissions: `INTERNET`, `ACCESS_NETWORK_STATE`, `WAKE_LOCK`, `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_DATA_SYNC`, plus whatever `animeworld`'s merged manifest has for installing and seeing extension APKs. No storage permissions. The theme parent becomes a plain dark no-action-bar theme.
- [ ] **Step 6: `tvAppModule`.** `GenericAnimeTv` with `bindsGenericInfo()`, `NotificationLogo`, `StorageHolder`, `SubtitleSettingsRepository`, `Zipper`, `Backup`, `SystemAlerter`, `DownloadSidecarRoots` (the app's own `getExternalFilesDir(null)`), `aniyomiModule`, `cloudstreamModule`. In `GenericAnimeTv`: `deepLinkUri = "animeworldtv://"`, `updateUnit = Episodes`, `apkString` returns null until plan 5 so the phone APK is never offered on a TV, `canStartDownload()` returns false until plan 3, `playOrCast` calls `hold(...)` then navigates.
- [ ] **Step 7: `MainActivity`.** Do what `BaseMainActivity.onCreate` does for `SetupRepository.setup`, `JsExtensionSourceBridge` and the example sources; skip onboarding, What's new, insets and deep links. Content is an empty near-black screen.
- [ ] **Step 8: Write `TvKoinTest`,** in the style of `KoinGraphTest`: verify `tvAppModule` + `kmpModule` + `tvNavGraph()` + the `UIViews` modules, and assert that `tvAppModule` and `tvNavGraph()` hold no `VideoViewerRoute` or cast definitions.
- [ ] **Step 9: Prove the focus test setup** in `TvFocusHarnessTest`: two TV `Button`s in a `Row`; the first requests focus; after `press(Key.DirectionRight)` the second `assertIsFocused()`; after `press(Key.DirectionCenter)` its click ran once. Use `@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-notouch")`. If the buttons can't take focus because the test starts in touch mode, provide a `LocalInputModeManager` that reports `InputMode.Keyboard`. **If neither works, stop and tell the user:** the fallback is instrumented tests on a TV emulator, which changes how every later task is tested.
- [ ] **Step 10: Run.** TV tests, then `./gradlew :animeworldtv:assembleNoFirebaseDebug :animeworld:assembleNoFirebaseDebug`. Expected: PASS and BUILD SUCCESSFUL.
- [ ] **Step 11: Update the CI graph.** `CI=true ./gradlew ciModuleGraph`, then `python3 scripts/ci/test_affected_targets.py`. Expected: OK; `animeworldtv/` files still build no CI target.
- [ ] **Step 12: Commit.** `feat(tv): bring the animeworldtv module back on Compose`

### Task 3: Theme, focus memory and the shared pieces

**Files:**
- Create: `ui/TvTheme.kt`, `ui/TvFocus.kt`, `ui/TvComponents.kt`, `ui/TvPanel.kt`, `ui/TvCover.kt`
- Test: `animeworldtv/src/test/java/com/programmersbox/animeworldtv/ui/{TvFocusTest,TvPanelTest}.kt`

**Interfaces — Produces:**

```kotlin
@Composable fun TvTheme(content: @Composable () -> Unit)
object TvSizes { val SafeX = 48.dp; val SafeY = 28.dp; val RailClosed = 64.dp; val RailOpen = 204.dp
                 val ContentStart = 88.dp; val PanelWidth = 340.dp; val CoverWidth = 98.dp; val CoverHeight = 146.dp }

@Stable class TvFocusMemory { val lastKey: String? }
@Composable fun rememberTvFocusMemory(): TvFocusMemory          // survives leaving and returning to the screen
fun Modifier.focusMemory(memory: TvFocusMemory, key: String): Modifier
/** Focuses lastKey if it is still in [keys], else [first]. Runs on entry and when the focused key leaves [keys]. */
@Composable fun RestoreFocus(memory: TvFocusMemory, keys: List<String>, first: String?)

@Composable fun TvCoverCard(title: String, imageUrl: String, headers: Map<String, Any>, onClick: () -> Unit,
                            onHold: () -> Unit, modifier: Modifier = Modifier, badge: ImageVector? = null)
@Composable fun TvButton(text: String?, onClick: () -> Unit, modifier: Modifier = Modifier, icon: ImageVector? = null, primary: Boolean = false)
@Composable fun TvChip(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier)
@Composable fun TvRow(title: String, onClick: () -> Unit, modifier: Modifier = Modifier, detail: String? = null,
                      leading: ImageVector? = null, trailing: ImageVector? = null, selected: Boolean = false, onHold: (() -> Unit)? = null)

data class TvPanelItem(val key: String, val title: String, val detail: String? = null, val icon: ImageVector? = null,
                       val header: String? = null, val selected: Boolean = false, val closes: Boolean = true, val onClick: () -> Unit)
@Composable fun TvPanel(visible: Boolean, title: String, subtitle: String?, items: List<TvPanelItem>, onDismiss: () -> Unit)

@Composable fun TvCoverBackground(imageUrl: String?, headers: Map<String, Any>, modifier: Modifier = Modifier)
```

- [ ] **Step 1: Write the failing tests.**

| Test | Asserts |
|---|---|
| `first_item_is_focused_on_entry` | with nothing remembered, `first` has focus |
| `focus_returns_to_the_item_that_opened_a_screen` | focus item 3, hide the screen (`SaveableStateHolder`), show it again: item 3 has focus |
| `focus_moves_on_when_the_focused_item_disappears` | focus item 3, remove it from the list: some remaining item has focus |
| `panel_focuses_the_selected_row` | the `selected` row, or the first row when none is selected, has focus |
| `panel_keeps_focus_inside` | Left, Up on the first row and Down on the last row leave focus in the panel |
| `letting_go_of_hold_does_not_press_the_panel` | `hold(Key.DirectionCenter)` on a card opens the panel; after the key-up no panel item was clicked and the panel is still open; a new press clicks it once |
| `back_closes_the_panel_and_restores_focus` | the card has focus again |

- [ ] **Step 2: Run the TV tests.** Expected: FAIL to compile.
- [ ] **Step 3: Implement.** Colors from the mockup: background `#111016`, panel `#201E28`, open menu `#1C1A23`, primary `#E12D4B`, primary soft `#FFB2BA`, selected `#6B2734`, focused surface `#F3EFF4` with text `#17151C`, dim text `#C9C2CD`, progress `#FF6D80`. The panel ignores OK until it has seen a fresh key-down with `repeatCount == 0`; it uses `focusProperties` to cancel leaving, and `BackHandler` to close. It enters with `slideInHorizontally` over 360 ms with a 60% black scrim. Covers use the shared `ImageLoaderChoice`. The background is a gradient from the cover's palette, computed off the main thread, and stays plain when there is no cover.
- [ ] **Step 4: Run the TV tests.** Expected: PASS.
- [ ] **Step 5: Commit.** `feat(tv): add the theme, focus memory and shared components`

### Task 4: Side menu and navigation

**Files:**
- Create: `shell/TvRoot.kt`, `shell/SideMenu.kt`; modify `shell/TvNavGraph.kt`, `MainActivity.kt`
- Test: `animeworldtv/src/test/java/com/programmersbox/animeworldtv/shell/{TvBackTest,SideMenuTest}.kt`

**Interfaces:**
- Consumes: Task 3.
- Produces:
  - `enum class TvDestination(val key: NavKey, val label: String, val icon: ImageVector)` with `Browse(Screen.RecentScreen)` and `Extensions(Screen.ExtensionListScreen)`. Later plans add theirs; the menu never shows an entry that goes nowhere.
  - `enum class TvBackAction { Pop, GoHome, OpenMenu, LeaveApp }` and `fun tvBackAction(stackSize: Int, atHome: Boolean, menuOpen: Boolean): TvBackAction`
  - `@Composable fun TvRoot()`
  - `val FullScreenMetadata: Map<String, Any>` for entries that hide the side menu (Details, player).

- [ ] **Step 1: Write the failing tests.** `tvBackAction`: a page above a top-level screen gives `Pop`; a top-level screen that isn't home gives `GoHome`; home with the menu closed gives `OpenMenu`; home with the menu open gives `LeaveApp`. `SideMenuTest`: Left from the first column opens the menu and focuses the current destination; Right closes it and focus returns to the item it left; OK on a destination opens it and closes the menu; opening the menu doesn't move the page content (same bounds before and after).
- [ ] **Step 2: Run the TV tests.** Expected: FAIL to compile.
- [ ] **Step 3: Implement.** `TvRoot` provides what shared code reads (`LocalNavActions`, `LocalNav3Actions`, `LocalWindowSizeClass` and the contents of `KmpLocalCompositionSetup`), then draws a `NavDisplay` over `Navigation3Actions.backStack` with `koinEntryProvider()`, `rememberSaveableStateHolderNavEntryDecorator()` and `rememberViewModelStoreNavEntryDecorator()`, the side menu over it, and `InAppBannerHost(topEnd = true)`. Until plan 2 builds Home, Browse is home. The shared `InAppBannerHost` is the one phone component allowed here; it must not take focus.
- [ ] **Step 4: Run the TV tests.** Expected: PASS.
- [ ] **Step 5: Commit.** `feat(tv): add the side menu and navigation`

### Task 5: Browse

**Files:**
- Create: `browse/BrowseScreen.kt`; modify `shell/TvNavGraph.kt`
- Test: `animeworldtv/src/test/java/com/programmersbox/animeworldtv/browse/BrowseScreenTest.kt`

**Interfaces:**
- Consumes: `RecentViewModel` (`currentSource`, `sources`, `sourcesLoaded`, `visibleList`, `secondList`, `selectList`, `feed`, `favoriteList`, `favoriteAction`), Tasks 3 and 4.
- Produces: `navigation<Screen.RecentScreen>`; a stateless `BrowseContent(state: BrowseUi, actions: BrowseActions)` that the test drives without Koin.

- [ ] **Step 1: Write the failing tests.**

| Test | Asserts |
|---|---|
| `first_cover_is_focused_once_items_load` | the source button has focus while loading, the first cover once items arrive, unless the user already moved |
| `nearing_the_end_loads_more` | focusing an item in the second-to-last loaded row calls `loadMore` once |
| `no_source_offers_extensions` | with `sourcesLoaded` and no source: "Get extensions" is focused and opens Extensions |
| `failed_load_offers_retry` | with an empty feed and `lastLoadFailed`: "Try again" is focused and calls `reset` |
| `second_list_names_its_chip` | `SecondList.Popular` reads "Popular", `All` reads "All", `SameAsRecent` shows no list chips |
| `hold_ok_opens_the_cover_menu` | the panel lists Details, then Add to favorites or Remove from favorites |

- [ ] **Step 2: Run the TV tests.** Expected: FAIL to compile.
- [ ] **Step 3: Implement.** Top row: source button, then the Recent chip and the source's second list. Below: a grid of 7 fixed columns, 98 dp wide, 20 dp and 21 dp gaps. The source panel lists `sources`, marks the current one, stores a pick with `dataStoreHandling.currentService.set(serviceName)`, and ends with "Get more extensions". OK on a cover calls `navActions.details(model, OpenedFrom.RECENT)`. Leave the mockup's search chip out until plan 2.
- [ ] **Step 4: Run the TV tests.** Expected: PASS.
- [ ] **Step 5: Commit.** `feat(tv): add Browse`

### Task 6: A plain Extensions screen

**Files:**
- Create: `extensions/ExtensionsScreen.kt`; modify `shell/TvNavGraph.kt`
- Test: `animeworldtv/src/test/java/com/programmersbox/animeworldtv/extensions/ExtensionsScreenTest.kt`

**Interfaces:**
- Consumes: `ExtensionListViewModel` (`installedItems`, `catalogs`, `customCatalogs`, `install`, `updateAll`, `uninstall`, `trust`, `addCustomUrl`, `retry`).
- Produces: `navigation<Screen.ExtensionListScreen>`; `fun extensionRows(installed: List<InstalledItem>, catalogs: Map<String, CatalogUi>): List<ExtensionRow>` where `ExtensionRow` is a header, an installed item, an available item, a loading line or an error line.

- [ ] **Step 1: Write the failing tests.** `extensionRows`: installed items come first, with updates before the rest; an extension that is installed isn't repeated under its catalog; a catalog in `Error` gives one row whose action is retry. Screen: the first row has focus; OK on an available item calls `install`; OK on an installed one opens a panel with Update (only when there is one), Trust (only when untrusted) and Uninstall.
- [ ] **Step 2: Run the TV tests.** Expected: FAIL to compile.
- [ ] **Step 3: Implement** one lazy list with install progress in each row's detail text, and an "Add a repo link" row that opens a text field in the panel. In that field Back first closes the keyboard, then the panel. Before the first APK install, if `packageManager.canRequestPackageInstalls()` is false, open Android's "Install unknown apps" page for this app.
- [ ] **Step 4: Run the TV tests.** Expected: PASS.
- [ ] **Step 5: Commit.** `feat(tv): add a basic Extensions screen`

### Task 7: Details

**Files:**
- Create: `details/DetailsScreen.kt`, `animeworld/shared/src/commonMain/kotlin/com/programmersbox/anime/shared/EpisodeOrder.kt`; modify `shell/TvNavGraph.kt`, `GenericSharedAnime.kt` (`gridItemKeys` becomes public)
- Test: `animeworld/shared/src/commonTest/kotlin/com/programmersbox/anime/shared/EpisodeOrderTest.kt`, `animeworldtv/src/test/java/com/programmersbox/animeworldtv/details/DetailsScreenTest.kt`

**Interfaces:**
- Consumes: `DetailsViewModel` (`currentState`, `chapters`, `description`, `markAs`, `markChaptersAs`, `favoriteAction`, `refresh`, `otherSources`, `failedLoads`), `Context.streamPositions()`.
- Produces:

```kotlin
/** Sources list the newest episode first. */
fun KmpInfoModel.episodesOldestFirst(): List<KmpChapterModel>
/** 1-based ranges, oldest first. One range when [count] <= [size]. */
fun episodeRanges(count: Int, size: Int = 24): List<IntRange>
data class ResumeTarget(val index: Int, val episode: KmpChapterModel, val positionMs: Long)
/** [oldestFirst] with the watched URLs and saved positions. Null only when there are no episodes. */
fun resumeTarget(oldestFirst: List<KmpChapterModel>, watched: Set<String>, position: (String) -> Long): ResumeTarget?
```

- [ ] **Step 1: Write the failing `EpisodeOrderTest`.**

```kotlin
assertEquals(listOf(1..24, 25..48, 49..50), episodeRanges(50))
assertEquals(listOf(1..24), episodeRanges(24))
assertEquals(emptyList(), episodeRanges(0))
// The furthest episode that is watched or started decides
assertEquals(0, resumeTarget(eps(5), emptySet()) { 0 }!!.index)                       // nothing seen: first
assertEquals(3, resumeTarget(eps(5), setOf("e0", "e2")) { 0 }!!.index)                // last seen + 1
assertEquals(2 to 90_000L, resumeTarget(eps(5), setOf("e0")) { if (it == "e2") 90_000 else 0 }!!.let { it.index to it.positionMs })
assertEquals(0 to 0L, resumeTarget(eps(2), setOf("e0", "e1")) { 0 }!!.let { it.index to it.positionMs })  // all seen: start over
assertNull(resumeTarget(emptyList(), emptySet()) { 0 })
```

- [ ] **Step 2: Run** `./gradlew :animeworld:shared:jvmTest --tests "*EpisodeOrderTest"`. Expected: FAIL. Implement the three functions. Rerun: PASS.
- [ ] **Step 3: Write the failing `DetailsScreenTest`.**

| Test | Asserts |
|---|---|
| `play_button_is_focused_and_names_the_episode` | "Play episode 1", or "Resume episode 3" when position > 0 |
| `right_goes_to_the_episode_to_resume` | from the actions, Right focuses the resume target's row, and Left goes back to the same button |
| `opens_on_the_range_that_holds_the_resume_target` | 50 episodes, 30 watched: chip 25–48 is selected |
| `duplicate_episode_urls_do_not_crash` | two rows with the same URL both show, and OK on the second plays the second |
| `a_thousand_episodes_show_only_one_range` | 1,000 episodes: at most 24 rows exist, and the range chips scroll |
| `hold_ok_on_an_episode` | panel: Play, Mark as watched or not watched, Mark all before as watched |
| `error_shows_other_sources` | a failed load focuses "Try again"; found titles from other sources open in place of this page |
| `more_shows_the_full_description` | a long description is cut at 4 lines and opens in full from "More" |

- [ ] **Step 4: Implement.** Left column 440 dp: cover 120×178 dp, title, genres, source and count, description, then Play, Favorite, More. More holds Read description, Refresh from source, Mark all as watched. Right: range chips, a Newest/Oldest chip, then rows with a watched, resume or empty icon and the date. Row keys come from `gridItemKeys`. The page hides the side menu.
- [ ] **Step 5: Motion.** Wrap `TvRoot`'s `NavDisplay` in a `SharedTransitionLayout` and share the cover between Browse and Details, keyed by `sharedItemKey`, so the cover flies in and back.
- [ ] **Step 6: Run** both test sets. Expected: PASS.
- [ ] **Step 7: Commit.** `feat(tv): add Details`

### Task 8: Pull the shared playback logic out of the phone's view model

**Files:**
- Create: `animeworld/shared/src/androidMain/kotlin/com/programmersbox/anime/shared/videoplayer/{PlaybackSession,SubtitleOverlay}.kt`
- Modify: `.../videoplayer/VideoViewModel.kt`, `.../videoplayer/VideoPlayerCompose.android.kt:377-420`
- Test: `animeworldtv/src/test/java/com/programmersbox/animeworldtv/player/PlaybackSessionTest.kt` (Robolectric, because it needs real `SharedPreferences`)

**Interfaces — Produces:**

```kotlin
class PlaybackSession(videoScreen: VideoScreen, private val context: Context, storage: KmpStorage?,
                      val subtitleSettings: SubtitleSettingsRepository, downloadReadMarker: DownloadReadMarker,
                      scope: CoroutineScope) {
    val showPath: String; val downloadOrStream: Boolean; val requestHeaders: Map<String, String>
    val localFile: File?; val subtitles: List<KmpSubtitle>; val mimeType: String?; val resumeKey: String
    val initialSubtitleStyle: SubtitleStyle?; val defaultSubtitle: Int?
    var player: ExoPlayer?
    val textTracks: List<TextTrackOption>
    fun updateTextTracks(tracks: Tracks); fun selectTextTrack(option: TextTrackOption?)
    fun onPlaybackProgress(positionMs: Long, durationMs: Long)   // marks watched once, at 90%
    fun loadPosition(): Long; fun savePosition(positionMs: Long)
    fun mediaSource(ignoreSsl: Boolean): MediaSource
}
@Composable fun SubtitleOverlay(player: Player, settings: SubtitleSettingsRepository, modifier: Modifier = Modifier)
```

- [ ] **Step 1: Write the failing tests:** a stream saves and loads under its episode URL, so a new signed link still resumes; a download uses its path; a stream with only an old entry under the resolved link loads that one; saving a stream removes old `http` entries from "videos"; progress at 89% marks nothing and at 90% marks once.
- [ ] **Step 2: Run the TV tests.** Expected: FAIL to compile.
- [ ] **Step 3: Move the code.** `VideoViewModel` keeps its public members and passes them to a private `PlaybackSession`; battery, pinch zoom, gestures, casting and controls visibility stay in it. The source-building block in `VideoPlayerContent` becomes `mediaSource(ignoreSsl)`. This is a move: no behavior changes, and existing comments go with their code. `SubtitleOverlay` is new and uses the existing `raisable()`, `toCaptionSpec()` and `SubtitleView.apply`; the phone keeps its own copy inside `VideoPlayer`.
- [ ] **Step 4: Run** the TV tests, `./gradlew :animeworld:shared:testAndroidHostTest :animeworld:shared:jvmTest`, and `./gradlew :animeworld:assembleNoFirebaseDebug`. Expected: PASS and BUILD SUCCESSFUL.
- [ ] **Step 5: Commit.** `refactor: share playback logic between the phone and TV players`

### Task 9: Server choice and loading

**Files:**
- Create: `player/LoadingHost.kt`; modify `GenericAnimeTv.kt`, `shell/TvRoot.kt`
- Test: `animeworldtv/src/test/java/com/programmersbox/animeworldtv/player/LoadingHostTest.kt`

**Interfaces:**
- Consumes: `EpisodeLoader`, `EpisodeLoadStep`, `EpisodeLoadDecision`, `groupedByServer()`, `serverLabels()`.
- Produces: `@Composable fun LoadingHost(loader: EpisodeLoader)`, drawn by `TvRoot` above every screen.

- [ ] **Step 1: Write the failing tests** with a real `EpisodeLoader` and a fake source: one stream shows no panel; two streams show the panel with server headers and the first stream focused; OK sends `Pick`; Back in the panel cancels and focus returns to the episode row; Back while resolving cancels; a failure focuses "Try again" and shows "Other server" only when `canPickOther`; keys never reach the page underneath.
- [ ] **Step 2: Run the TV tests.** Expected: FAIL to compile.
- [ ] **Step 3: Implement.** `ChooseSource` uses `TvPanel` over the page. The other steps are full screen: cover 140×208 dp, episode, show, "Resuming at 10:22" when there is a saved position, progress ring, Cancel. Draw it as a normal overlay, not a `Dialog`: the phone's version needs a separate window only because of rotation.
- [ ] **Step 4: Run the TV tests.** Expected: PASS.
- [ ] **Step 5: Commit.** `feat(tv): add server choice and the loading screen`

### Task 10: The player

**Files:**
- Create: `player/{TvPlayerViewModel,PlayerScreen,PlayerKeys,JumpSeeker}.kt`; modify `shell/TvNavGraph.kt`, `GenericAnimeTv.kt`
- Test: `animeworldtv/src/test/java/com/programmersbox/animeworldtv/player/{PlayerKeysTest,JumpSeekerTest,TvPlayerViewModelTest,PlayerScreenTest}.kt`

**Interfaces:**
- Consumes: `PlaybackSession`, `SubtitleOverlay`, `StorageHolder.nowPlaying`.
- Produces:

```kotlin
enum class PlayerAction { JumpBack, JumpForward, TogglePause, Play, Pause, ShowBars, HideBars, OpenEpisodes, Leave }
/** Null leaves the key to focus movement. */
fun playerAction(key: Key, barsVisible: Boolean): PlayerAction?

class JumpSeeker(private val stepMs: Long = 10_000, private val windowMs: Long = 1_000) {
    data class Jump(val targetMs: Long, val totalSeconds: Int)
    /** [direction] is -1 or 1. [durationMs] <= 0 means unknown. */
    fun press(direction: Int, positionMs: Long, durationMs: Long, nowMs: Long): Jump
}
class TvPlayerViewModel(videoScreen: VideoScreen, context: Context, storageHolder: StorageHolder, …) : ViewModel() {
    val session: PlaybackSession; val nowPlaying: NowPlaying?
    /** Saves the position and stops playback. Call before loading another episode or server. */
    fun prepareToSwitch()
}
```

- [ ] **Step 1: Write `PlayerKeysTest`.** Bars hidden: Left/Right jump, OK toggles pause, Up shows bars, Down opens episodes, Back leaves. Bars shown: arrows and OK return null, Back hides bars. In both: media Play/Pause, Play, Pause, Rewind and Fast-forward work; media Stop leaves.
- [ ] **Step 2: Write `JumpSeekerTest`.**

```kotlin
val s = JumpSeeker()
assertEquals(Jump(70_000, 10), s.press(1, 60_000, 600_000, nowMs = 0))
assertEquals(Jump(80_000, 20), s.press(1, 70_000, 600_000, nowMs = 500))      // adds up
assertEquals(Jump(90_000, 10), s.press(1, 80_000, 600_000, nowMs = 2_000))     // too late: starts again
assertEquals(Jump(80_000, 10), s.press(-1, 90_000, 600_000, nowMs = 2_100))    // other way: starts again
assertEquals(0L, JumpSeeker().press(-1, 4_000, 600_000, 0).targetMs)
assertEquals(599_000L, JumpSeeker().press(1, 595_000, 600_000, 0).targetMs)    // never past the end
assertEquals(70_000L, JumpSeeker().press(1, 60_000, C.TIME_UNSET, 0).targetMs) // unknown length
```

- [ ] **Step 3: Write `TvPlayerViewModelTest`.** `closing_the_old_player_keeps_the_new_episode`: build view model A, call `storageHolder.hold` for episode B, build view model B, clear A: the holder still has B's storage and `nowPlaying`. `closing_the_last_player_clears_the_holder`. `prepareToSwitch_saves_the_position_first`: the saved position equals the player's position before the next load starts.
- [ ] **Step 4: Run the TV tests.** Expected: FAIL to compile. Implement the three units. Rerun: those tests PASS.
- [ ] **Step 5: Write `PlayerScreenTest`** against a stateless `PlayerContent` with a fake `Player`: bars show at start with play/pause focused; they hide after 5 s of playing without a key press (test clock), any key restarts the 5 s, and they stay while paused; Up on hidden bars shows them with play/pause focused; three Right presses show "30"; the timeline takes focus and Left/Right on it move 10 s; Back hides the bars first and leaves second.
- [ ] **Step 6: Implement `PlayerScreen`.** `PlayerSurface` (SurfaceView), `SubtitleOverlay`, Classic bars. Top: episode name and show. Bottom: position, timeline, length; then Episodes on the left, Back 10, Play/Pause, Forward 10 and Skip +1:30 in the middle, Subtitles and Picture and speed on the right. Subtitles rise from 44 dp to 158 dp above the bottom while the bars show. The view model builds the player with the same audio attributes, `handleAudioBecomingNoisy` and `ignoreSsl` setting as the phone's `buildExoPlayer`, without the upscaling pipeline.
- [ ] **Step 7: Playback rules.** Call `episodeLoader.finishHandoff()` after the first drawn frame of the player screen. Feed progress to the session every 500 ms. Save the position on pause, on leaving and when the app goes to the background, which also pauses. At the end, save 0 and go back to Details. On an error, show a banner and go back. Keep the screen on while playing. `GenericAnimeTv.playOrCast` replaces the top entry when it is already a `VideoScreen`, so switching episodes never stacks players.
- [ ] **Step 8: Run the TV tests.** Expected: PASS.
- [ ] **Step 9: Commit.** `feat(tv): add the player`

### Task 11: Player panels

**Files:**
- Create: `player/PlayerPanels.kt`; modify `player/PlayerScreen.kt`
- Test: `animeworldtv/src/test/java/com/programmersbox/animeworldtv/player/PlayerPanelsTest.kt`

**Interfaces — Produces:**

```kotlin
enum class PlayerPanel { Episodes, Subtitles, Picture, Speed, PictureSize, Audio }
data class AudioOption(val group: Tracks.Group, val trackIndex: Int, val label: String, val selected: Boolean)
fun audioOptions(tracks: Tracks): List<AudioOption>
enum class TvPictureSize { Fit, Fill, Stretch }
val PlaybackSpeeds = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f)
```

- [ ] **Step 1: Write the failing tests.** Subtitles lists Off and every text track, with the current one selected, and a pick applies while the panel stays open. Audio is offered only with two or more tracks; two tracks with no language read "Track 1" and "Track 2". Speed marks 1× at first. The Episodes panel opens on the playing episode, marked "Playing"; picking another calls `prepareToSwitch` and then the loader, in that order; picking the playing one only closes the panel. Server is offered only when `nowPlaying` is known and reloads the same episode through the loader. Bars don't hide while a panel is open, and closing it returns focus to the button that opened it, or to nothing visible when it was opened with Down.
- [ ] **Step 2: Run the TV tests.** Expected: FAIL to compile.
- [ ] **Step 3: Implement** with `TvPanel`. Picture and speed holds Picture size, Speed, Audio track and Server; the first three open their own list, and Back returns one level. Fit, Fill and Stretch map to `ContentScale.Fit`, `Crop` and `FillBounds`, and last until the player closes. Subtitle size and raise go through the existing `SubtitleSettingsRepository`.
- [ ] **Step 4: Run the TV tests.** Expected: PASS.
- [ ] **Step 5: Commit.** `feat(tv): add the player panels`

### Task 12: Check the whole thing

**Files:**
- Modify: `CHANGELOG.md` (`[Unreleased]`), `CLAUDE.md` (add `animeworldtv` to the module table)

- [ ] **Step 1: Run everything affected.** `./gradlew jvmTest testAndroidHostTest :animeworldtv:testNoFirebaseDebugUnitTest --continue`. Expected: PASS. Report any failure with its output, and check known flaky tests against `develop` before calling them unrelated.
- [ ] **Step 2: Build every app.** `./gradlew :animeworldtv:assembleNoFirebaseDebug :animeworldtv:assembleNoFirebaseRelease :animeworld:assembleNoFirebaseDebug :mangaworld:assembleNoFirebaseDebug :novelworld:assembleNoFirebaseDebug`, and the three desktop `compileKotlinJvm` tasks. Expected: BUILD SUCCESSFUL.
- [ ] **Step 3: Check the CI graph.** `CI=true ./gradlew ciModuleGraph --check`. Expected: up to date.
- [ ] **Step 4: Ask the user before any hands-on check.** This Mac has no Android TV system image yet, so say that it needs a download first. With their OK, on an Android TV emulator and only with the remote keys: install, open, get an extension, browse, open a show, play the Example clip, jump, pause, change subtitles, switch episode, leave, resume. Then on their real TV if they want.
- [ ] **Step 5: Ask the user to check phone AnimeWorld playback,** because Task 8 moved its code: play a stream, leave, resume, switch subtitles, cast.
- [ ] **Step 6: Write the changelog entry and commit.** `docs: add AnimeWorld TV to the changelog`
