# Browse Screen Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Turn Recent into Browse: a ghost-grid empty state, a Recent/Popular menu under the title, source search in the top bar, and no All screen.

**Architecture:** `RecentViewModel` owns two `SourceFeed`s (recent, second list), each with its own items, paging and grid state. `KmpApiService.secondList` says what `allList` returns, which drives the menu label or hides the menu. `SourceRepository.hasLoaded` separates "still loading" from "nothing installed". All is removed last, once Browse covers everything it did.

**Tech Stack:** Kotlin Multiplatform, Compose Multiplatform (Material 3 Expressive), Navigation3, Koin, Wire protobuf DataStore, kotlin.test, Compose UI test.

**Spec:** `docs/superpowers/specs/2026-12-24-browse-screen-design.md`
**Mockup:** https://claude.ai/artifact/CzyvXiSt7arERnsYNaZsvr

## Global Constraints

- The first tab's label is "Browse" with `Icons.Default.Explore`. `Screen.RecentScreen` and its route `"recent"` do not change. Class and file names in `presentation/recent/` stay.
- The app opens on Recent. The choice is held in the ViewModel only, never saved, and carries across sources.
- Menu labels: "Recent" with "Popular" or "All". No menu when the second list is the same as Recent.
- Copy: title "Nothing to read yet" ("Nothing to watch yet" in AnimeWorld), body "Extensions connect the app to sites. Add one and its titles fill this page.", buttons "Get extensions" and "Add a repo link", search placeholder "Search %1$s".
- `MiddleNavigationAction.All = 0` stays in `settings.proto` for reading only. Never renumber the enum.
- `Settings.showAll = 5` stays in the proto. Only its accessor goes.
- Telemetry values stay: `SourceError.RECENT`/`ALL`, `OpenedFrom.RECENT`/`ALL`, `Search.SOURCE`.
- Strings go in `kmpuiviews/src/commonMain/composeResources/values/strings.xml`.
- Lazy items get `Modifier.animateItem()`. Endless motion stops when `rememberReducedMotion()` is true.
- ViewModel tests: single-thread Main (`setMain(newSingleThreadContext("main"))`), poll on Main, and `viewModelStore.clearAndJoin()` before `resetMain()`. No sleeps, no raised timeouts.
- Ask the user before any device, emulator or desktop hands-on check.
- iOS source sets compile only with `-Potaku.includeIos=true`.

- The worktree has no `local.properties`. Copy it from the main checkout before the first Android build; never commit it.

## Review Focus

1. **Fast switching while a page is loading.** Switch to Popular, then source, before the first load returns. Expected: no titles from the old source or the other list. Task 3, `lateResultFromOldSourceIsDropped`.
2. **The extension loader throws at launch.** Expected: the empty state still appears, not placeholders forever. Task 1, `failedLoadStillCountsAsLoaded`.
3. **The last extension is removed while Browse is open on Popular.** Expected: the ghost grid shows, with no menu, search or old titles. Task 3, `removingLastSourceClearsBrowse`.
4. **Popular chosen, then a source with no latest list.** Expected: it shows its one list; going back to a normal source shows Popular again. Task 3, `sameAsRecentSourceKeepsChoiceForNextSource`.
5. **Saved "Multiple" pair of All and Favorites, in either order.** Expected: Search and Favorites, never two of the same button. Task 2, `multiplePairNeverRepeatsFavorites`.

## File map

- `kmpmodels/.../ApiService.kt`, `SourceRepository.kt`: `SecondList`, `hasLoaded`.
- `mihonsupport/.../MihonApiService.kt`, `source_utilities/aniyomi/.../AniyomiApiService.kt`: `secondList`.
- `sharedutils/kmpextensionloader` android and jvm `SourceLoader.kt`: mark loaded on failure.
- `datastore/.../MiddleNavigationActions.kt` (new), `SettingsHandling.kt`: default and mapping.
- `kmpuiviews/shell/.../presentation/recent/`: `SourceFeed.kt` (new), `BrowseTitle.kt` (new), `BrowseSearch.kt` (new), `RecentViewModel.kt`, `RecentScreen.kt`.
- `kmpuiviews/designsystem/.../components/NoSourcesInstalled.kt`: ghost grid.
- `kmpuiviews/feature/settings/.../extensions/CustomReposSheetHost.kt` (new), `ExtensionListScreen.kt`.
- Removed: `kmpuiviews/shell/.../presentation/all/`.

---

### Task 1: Say what the second list is, and when sources have loaded

**Files:**
- Modify: `kmpmodels/src/commonMain/kotlin/com/programmersbox/kmpmodels/ApiService.kt`, `SourceRepository.kt`
- Modify: `mihonsupport/src/jvmAndroidShared/kotlin/com/programmersbox/mihon/MihonApiService.kt`, `source_utilities/aniyomi/src/jvmAndroidShared/kotlin/com/programmersbox/aniyomi/AniyomiApiService.kt`
- Modify: `sharedutils/kmpextensionloader/src/{androidMain,jvmMain}/kotlin/com/programmersbox/kmpextensionloader/SourceLoader.kt`
- Test: `kmpmodels/src/commonTest/kotlin/com/programmersbox/kmpmodels/SourceRepositoryLoadedTest.kt` (new), `MihonSourceMapperTest.kt`, `AniyomiSourceMapperTest.kt`

**Interfaces:**
- Produces: `enum class SecondList { Popular, All, SameAsRecent }`; `val KmpApiService.secondList: SecondList get() = SecondList.All` (interface member); `SourceRepository.hasLoaded: StateFlow<Boolean>`; `SourceRepository.markLoaded()`.

- [ ] **Step 1: Write failing tests**

```kotlin
// SourceRepositoryLoadedTest
@Test fun startsNotLoaded() = assertFalse(SourceRepository().hasLoaded.value)
@Test fun emptySetSourcesCountsAsLoaded() {
    val r = SourceRepository(); r.setSources(emptyList()); assertTrue(r.hasLoaded.value)
}
@Test fun addSourceAloneDoesNotCountAsLoaded() { /* addSource(info) -> hasLoaded false */ }
@Test fun failedLoadStillCountsAsLoaded() {
    val r = SourceRepository(); r.markLoaded()
    assertTrue(r.hasLoaded.value); assertTrue(r.list.isEmpty())
}
// MihonSourceMapperTest, and the same pair in AniyomiSourceMapperTest
assertEquals(SecondList.Popular, mihonApiService(FakeCatalogueSource(supportsLatest = true)).secondList)
assertEquals(SecondList.SameAsRecent, mihonApiService(FakeCatalogueSource(supportsLatest = false)).secondList)
```

- [ ] **Step 2: Run, expect unresolved references**

Run: `./gradlew :kmpmodels:jvmTest :mihonsupport:jvmTest :source_utilities:aniyomi:jvmTest`

- [ ] **Step 3: Implement.** `setSources` sets `hasLoaded` after updating the list. In both `SourceLoader`s, wrap `load`/`blockingLoad` bodies so `markLoaded()` runs in `finally`; exceptions still propagate. Leave the iOS stub alone. CloudStream, JS and mapped older plugins keep the `All` default.
- [ ] **Step 4: Run the same command, expect PASS**
- [ ] **Step 5: Commit** `feat: tell apart popular, all and repeated source lists`

### Task 2: Favorites as the default middle button

**Files:**
- Create: `datastore/src/commonMain/kotlin/com/programmersbox/datastore/MiddleNavigationActions.kt`
- Modify: `datastore/.../SettingsHandling.kt:63-66,330-344`, `kmpuiviews/designsystem/.../components/MiddleNavAction.kt`, `kmpuiviews/feature/settings/.../general/GeneralSettings.kt:396,461`, `kmpuiviews/feature/settings/.../behavior/LayoutPreview.kt`, `kmpuiviews/feature/onboarding/.../steps/LayoutStep.kt:69-76`
- Test: `kmpuiviews/src/jvmTest/kotlin/com/programmersbox/kmpuiviews/datastore/MiddleNavigationActionsTest.kt` (new), `LayoutSourcesStepTest.kt`

**Interfaces:**
- Produces: `fun MiddleNavigationAction.orFavorites(): MiddleNavigationAction`; `fun MiddleMultipleActions.withoutAll(): MiddleMultipleActions`; `val selectableMiddleActions: List<MiddleNavigationAction>` = Favorites, Notifications, Lists, Search, Multiple.

- [ ] **Step 1: Write failing tests**

```kotlin
@Test fun savedAllBecomesFavorites() = assertEquals(Favorites, All.orFavorites())
@Test fun otherChoicesAreKept() = (entries - All).forEach { assertEquals(it, it.orFavorites()) }
@Test fun multiplePairNeverRepeatsFavorites() {
    assertEquals(MiddleMultipleActions(Search, Favorites), MiddleMultipleActions(All, Favorites).withoutAll())
    assertEquals(MiddleMultipleActions(Favorites, Search), MiddleMultipleActions(Favorites, All).withoutAll())
    assertEquals(MiddleMultipleActions(Favorites, Notifications), MiddleMultipleActions(All, Notifications).withoutAll())
    assertEquals(MiddleMultipleActions(Favorites, Search), MiddleMultipleActions(All, All).withoutAll())
}
@Test fun allIsNotSelectable() = assertFalse(All in selectableMiddleActions)
// LayoutSourcesStepTest: middleOptions == [Favorites, Notifications, Lists, Search]; the "Favorites" chip starts selected
```

- [ ] **Step 2: Run, expect FAIL**: `./gradlew :kmpuiviews:jvmTest --tests "*MiddleNavigationActionsTest" :kmpuiviews:feature:onboarding:jvmTest`
- [ ] **Step 3: Implement.** Apply the mapping in the `key` lambdas of `rememberMiddleNavigationAction` and `rememberMiddleMultipleActions`. Defaults become `Favorites` and `(Favorites, Notifications)`. Every picker uses `selectableMiddleActions` (without `Multiple` for pairs and onboarding). `MiddleNavigationAction.All.item` returns the Favorites item until Task 6. Change "Recent, All and Search" to "Browse and Search" in `SourcesStep.kt:102` (and `LayoutSourcesStepTest:132`), and "Recent, All, Search" to "Browse, Search" in `Tip.kt:11`.
- [ ] **Step 4: Run, expect PASS**, plus `:kmpuiviews:feature:settings:jvmTest`
- [ ] **Step 5: Commit** `feat: make Favorites the default middle button`

### Task 3: Two feeds and source search in RecentViewModel

**Files:**
- Create: `kmpuiviews/shell/src/commonMain/kotlin/com/programmersbox/kmpuiviews/presentation/recent/SourceFeed.kt`
- Modify: `.../recent/RecentViewModel.kt`
- Modify: `kmpuiviews/testing/.../FakeApiService.kt`: add `allUrls`, `secondList`, `recentGate: CompletableDeferred<Unit>?` constructor parameters with defaults, and an `allCalls` counter
- Test: `kmpuiviews/shell/src/jvmTest/kotlin/com/programmersbox/kmpuiviews/presentation/recent/RecentViewModelTest.kt` (new)

**Interfaces:**
- Consumes: `secondList`, `hasLoaded` (Task 1).
- Produces:

```kotlin
enum class BrowseList { Recent, Second }

/** One paged list of the current source. */
class SourceFeed(
    private val scope: CoroutineScope,
    private val load: (KmpApiService, page: Int) -> Flow<List<KmpItemModel>>,
    private val onError: suspend (KmpApiService, Throwable) -> Unit,
) {
    val items: List<KmpItemModel>      // distinct by url
    val gridState: LazyGridState
    val isRefreshing: Boolean
    val lastLoadFailed: Boolean
    val hasStarted: Boolean
    fun setSource(source: KmpApiService?)  // cancel, clear, page 1, scroll to top; does not load
    fun ensureLoaded(); fun reset(); fun loadMore()
}

// RecentViewModel
val selectedList: BrowseList; fun selectList(list: BrowseList)
val visibleList: BrowseList            // Recent when secondList == SameAsRecent
val secondList: SecondList?            // null with no source
val feed: SourceFeed                   // the visible one
val sourcesLoaded: Boolean
var searchText: String; val searchResults: List<KmpItemModel>; val isSearching: Boolean
fun search(); fun clearSearch()
```

- [ ] **Step 1: Write failing tests** using `FakeApiService`, `register`, and the fakes in `:kmpuiviews:testing`

```kotlin
opensOnRecent                     // selectedList == Recent, allCalls == 0
secondListLoadsOnFirstOpenOnly    // select Second, Recent, Second -> allCalls == 1
feedsPageSeparately               // loadMore on Second leaves Recent's items and recentCalls unchanged
switchingBackKeepsGridState       // feed.gridState is the same instance as before the switch
choiceCarriesToNextSource         // Second chosen, emit source B -> visibleList == Second, B.allCalls == 1, B.recentCalls == 0
sameAsRecentSourceKeepsChoiceForNextSource // SameAsRecent source -> visibleList == Recent; next Popular source -> Second
lateResultFromOldSourceIsDropped  // gate A.recent, emit B, open the gate -> items contain only B's urls
removingLastSourceClearsBrowse    // setSources(empty), currentSource null -> feed.items empty, secondList null, searchText ""
failedSecondListLogsAll           // allList throws -> SourceError.ALL logged; reset() retries the second list only
searchUsesCurrentSource           // searchText = "x"; search() -> searchResults from onSearch, Search.SOURCE logged
changingSourceClearsSearch
```

- [ ] **Step 2: Run, expect FAIL**: `./gradlew :kmpuiviews:shell:jvmTest --tests "*RecentViewModelTest"`
- [ ] **Step 3: Implement.** Move the current load, retry banner, exception logging and crash reporting into `onError`; the retry action resets the feed that failed. Move `search()` from `AllViewModel`, passing the visible feed's items as `list`. Reconnecting retries the visible feed when it is empty and failed. If `CurrentSourceRepository` keeps a removed source, treat the source as null when `hasLoaded` is true and `sources` is empty.
- [ ] **Step 4: Run, expect PASS**; run it five times to catch flakes
- [ ] **Step 5: Commit** `feat: load recent and popular in one view model`

### Task 4: Ghost grid empty state

**Files:**
- Modify: `kmpuiviews/designsystem/.../components/NoSourcesInstalled.kt`
- Create: `kmpuiviews/feature/settings/.../settings/extensions/CustomReposSheetHost.kt`
- Modify: `.../extensions/ExtensionListScreen.kt:116-140` (use the host), `.../recent/RecentScreen.kt`, `strings.xml`
- Test: `kmpuiviews/designsystem/src/jvmTest/.../components/NoSourcesInstalledTest.kt` (new), `kmpuiviews/shell/src/jvmTest/.../recent/RecentScreenTest.kt` (new)

**Interfaces:**
- Consumes: `sourcesLoaded` (Task 3).
- Produces: `fun NoSourcesInstalled(title: String, onGetExtensions: () -> Unit, onAddRepo: () -> Unit, contentPadding: PaddingValues, modifier: Modifier = Modifier)`; `fun CustomReposSheetHost(onDismissRequest: () -> Unit, viewModel: ExtensionListViewModel = koinViewModel())`; `internal enum class BrowseContent { Loading, Empty, List }` and `internal fun browseContent(sourcesLoaded: Boolean, hasSources: Boolean, hasItems: Boolean): BrowseContent`.

- [ ] **Step 1: Write failing tests**

```kotlin
// NoSourcesInstalledTest: both buttons call their own callback; the ghost grid has no semantics
//   (its tag "ghost_grid" exists only in the unmerged tree) and does not scroll
// RecentScreenTest
assertEquals(Loading, browseContent(sourcesLoaded = false, hasSources = false, hasItems = false))
assertEquals(Empty, browseContent(true, false, false))
assertEquals(Loading, browseContent(true, true, false))
assertEquals(List, browseContent(false, true, true))
```

- [ ] **Step 2: Run, expect FAIL**: `./gradlew :kmpuiviews:designsystem:jvmTest :kmpuiviews:shell:jvmTest`
- [ ] **Step 3: Implement the empty state.** Grid: `LazyVerticalGrid(columns = adaptiveGridCell(), userScrollEnabled = false)`, 4 dp gaps, enough slots to pass the bottom edge, cover-card size and corner shape, 2 dp dashed `outlineVariant` border over `surfaceContainerLow`. Alpha runs 1 to 0.45 over 3 s, offset per slot, read inside `graphicsLayer`. Card: `surfaceContainer`, 28 dp corners, at the bottom above `LocalNavHostPadding` when the width is compact, otherwise centered with a 360 dp maximum.
- [ ] **Step 4: Wire it in RecentScreen.** Switch on `browseContent` with `AnimatedContent`: the empty state fades and scales to 0.96, and the first 12 covers fade and scale from 0.7 with a 45 ms step, once per arrival from `Empty`. Under reduced motion use a plain fade. In `Empty`, the bar shows the tab name and only the quick actions bolt. "Get extensions" calls `navActions.extensionList()`; "Add a repo link" shows `CustomReposSheetHost`.
- [ ] **Step 5: Run, expect PASS**, plus `:kmpuiviews:feature:settings:jvmTest`
- [ ] **Step 6: Commit** `feat: ghost grid when no extensions are installed`

### Task 5: Title menu and search on Browse

**Files:**
- Create: `.../recent/BrowseTitle.kt`, `.../recent/BrowseSearch.kt`
- Modify: `.../recent/RecentScreen.kt`, `strings.xml`
- Test: `.../recent/BrowseTitleTest.kt`, `BrowseSearchTest.kt` (new, shell jvmTest)

**Interfaces:**
- Consumes: Task 3's ViewModel API.
- Produces: `internal fun BrowseTitle(sourceName: String, selected: BrowseList, secondList: SecondList?, onSelect: (BrowseList) -> Unit)`; `internal fun BrowseSearch(visible: Boolean, sourceName: String, viewModel: RecentViewModel, onOpen: (KmpItemModel) -> Unit, onLongPress: (KmpItemModel) -> Unit, onClose: () -> Unit)`.

- [ ] **Step 1: Write failing tests**

```kotlin
// BrowseTitleTest
popularSourceOffersRecentAndPopular   // tap "Recent" -> menu nodes "Recent", "Popular"; tap Popular -> onSelect(Second)
allSourceOffersRecentAndAll
sameAsRecentShowsNoMenu               // no node with "Recent", "Popular" or "All"; source name shown
selectedItemIsMarked                  // selected semantics on the current list
// BrowseSearchTest
backClosesSearchBeforeLeaving         // back -> onClose called, results cleared
submittingSearchesCurrentSource
openingAResultCallsOnOpen
```

- [ ] **Step 2: Run, expect FAIL**: `./gradlew :kmpuiviews:shell:jvmTest --tests "*Browse*"`
- [ ] **Step 3: Implement the title.** Source name on one line with ellipsis, the list label below in `labelLarge` and `primary`, with an arrow that turns 180°. The whole title is one 48 dp target that opens a `DropdownMenu` with `History`, `Whatshot` (Popular) and `GridView` (All) icons. Keep the existing slide when the source changes.
- [ ] **Step 4: Implement search.** Reuse the results body from `AllScreen` (`info.SearchListView`, long-press options sheet, biometric check), opened by a search icon placed before the source icon. The field takes focus on open.
- [ ] **Step 5: Connect the screen.** The list area slides sideways between feeds with `AnimatedContent`, second list from the end side. Paging uses `canScroll` for Recent and `canScrollAll` for the second. `RegisterPageRefresh`, pull to refresh and scroll-to-top use `viewModel.feed`. Titles opened from Recent log `OpenedFrom.RECENT`; from the second list and search, `OpenedFrom.ALL`.
- [ ] **Step 6: Run, expect PASS**, then `./gradlew :mangaworld:assembleNoFirebaseDebug`
- [ ] **Step 7: Commit** `feat: switch lists and search from the Browse title bar`

### Task 6: Remove All and rename the tab

**Files:**
- Delete: `kmpuiviews/shell/.../presentation/all/AllScreen.kt`, `AllViewModel.kt`
- Modify: `Screen.kt`, `NavigationActions.kt`, `Navigation3Actions.kt` (`all()`), shell and UIViews `Nav3Graph.kt`, `HomeNav.kt`, `HomeTab.kt`, `TabPrefs.kt:236`, `ViewModelModule.kt`, `MiddleNavAction.kt`, `GenericInfo.kt` (`AllListView`), UIViews `Previews.kt`, `SettingsHandling.kt` (`rememberShowAll`), `strings.xml`, `navgraph/overrides/common.navgraph:13,24` (drop `AllScreen`)
- Modify tests: `TabKeysTest`, `TabNavigation3ActionsTest`, `NavMotionTest`, `Navigation3ActionsTest`, `HomeSidebarTest`, `QuickActionsViewModelTest`
- Docs: `docs/index.md`, `docs/extensions.md`, `docs/performance.md`, `CHANGELOG.md`

- [ ] **Step 1: Write a failing test** in the desktop tab restore tests: `savedAllTabIsSkippedOnRestore`, restoring saved tabs that contain the serialized `AllScreen` key gives the other tabs and no crash. Capture the serialized text before deleting the key.
- [ ] **Step 2: Change the existing tests**: replace `Screen.AllScreen` with `Screen.FavoriteScreen` where the test only needs a second section, otherwise drop the case. Run and expect the new test to fail.
- [ ] **Step 3: Delete All** and everything above that only served it. Keep `Res.string.all`: History and Notifications use it. `MiddleNavigationAction.All.item` keeps returning Favorites. Leave generated baseline profiles alone; CI regenerates them.
- [ ] **Step 4: Rename.** Add string `browse` = "Browse" and use it with `Icons.Default.Explore`/`Icons.Outlined.Explore` in the bottom bar, floating bar, rail, desktop sidebar and Layout preview. `Res.string.recent` stays for the menu item.
- [ ] **Step 5: Update docs and changelog.** User docs say Browse where they said Recent or All. Add under `[Unreleased]`, All Platforms: the empty state, the Recent/Popular menu and source search, the removal of All, and Favorites as the default middle button (say that a saved All moves to Favorites).
- [ ] **Step 6: Check nothing is left**

Run: `grep -rnE "AllScreen|AllViewModel|rememberShowAll|AllListView" --include='*.kt' . | grep -v /build/`
Expected: only the fixture text in `navgraph/src/test`. `grep AllScreen navgraph/overrides/*` gives no output, and the navgraph orphan check in `test` passes.

- [ ] **Step 7: Full check**

Run: `./gradlew test :mangaworld:assembleNoFirebaseDebug :animeworld:assembleNoFirebaseDebug :novelworld:assembleNoFirebaseDebug :mangaworld:desktop:compileKotlinJvm :animeworld:desktop:compileKotlinJvm`
Expected: BUILD SUCCESSFUL. Also run `CI=true ./gradlew ciModuleGraph`; commit the JSON only if it changed.

- [ ] **Step 8: Commit** `feat!: replace the All screen with Browse`

### Task 7: Hands-on check (ask the user first)

- [ ] **Step 1:** Ask before starting. Use an emulator with the `.noFirebase.debug` app and no extensions.
- [ ] **Step 2:** Check: launch with no extensions (no flash with one installed), both buttons, first install filling the grid, menu switch and scroll position, a source with no latest list, search and back, Favorites in the middle, upgrade over an install that saved All, tablet rail, light and dark, reduced motion.
- [ ] **Step 3:** Desktop: sidebar, toolbar refresh on both lists, search, and saved tabs. AnimeWorld: a CloudStream source shows "All".
- [ ] **Step 4:** Report what was checked and what was not.
