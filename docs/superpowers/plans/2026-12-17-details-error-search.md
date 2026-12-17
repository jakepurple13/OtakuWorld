# Details Error Search Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** When Details fails to load, offer the same title from other sources. With the new setting on, search inline (layout C). With it off, show Find elsewhere, which opens Global Search (layout D). Retry stays in both.

**Architecture:** A new proto boolean drives the choice. A small core helper (`searchSources`) streams one result per source; `DetailsViewModel` runs it once on the first failure, skipping the failing source. A new `NavigationActions.replaceDetails` swaps the broken Details entry for the picked one (Android back stack and desktop tab history).

**Tech Stack:** Kotlin Multiplatform, Compose Multiplatform (Material 3 Expressive), Koin, DataStore protobuf, Navigation3, kotlinx.coroutines Flow.

**Spec:** `docs/superpowers/specs/2026-12-17-details-error-search-design.md` (mockup `docs/mockups/details-error-search.html`)

## Global Constraints

- Setting proto: `bool detailsErrorAutoSearch = 56;` in `datastore/src/commonMain/proto/settings.proto`; default `false`.
- Setting title "Search other sources when Details fails"; summary "Look for the same title elsewhere as soon as a page won't load. Skips the source that failed."
- ⋮ menu item text: "Auto-search other sources".
- Error headline "Couldn't load from %1$s" (source display name); body is the exception message, or "Unknown error".
- Section header "Found on other sources"; link "See all"; status rows "Searching…", "%1$d result(s)" (plural), "No match".
- Button "Find elsewhere". Promote it to filled (Retry to tonal) when `failedLoads >= 3` (two failed retries).
- Auto-search starts on the first failure only (or when the ⋮ toggle turns it on during an error), never on a failed Retry, and skips the source whose `serviceName` failed.
- No Exact/Close match chips.
- New strings go in `kmpuiviews/src/commonMain/composeResources/values/strings.xml` (core `Res`).
- Every lazy item gets `Modifier.animateItem()`.
- Features never depend on each other; no new module dependencies, so `ci/module-graph.json` does not change.

## Review Focus

- Retry succeeds while the inline search is still running: the section must vanish and the search job must be cancelled (Task 4 test `successfulRetryCancelsSearch`).
- No other sources installed (only the failing one): C shows no spinner forever, just the header with no rows. `otherSources` becomes an empty list (Task 4 test `noOtherSourcesGivesEmptyList`).
- A source whose search throws: it shows No match and the others keep going (Task 2 test `throwingSourceEmitsEmptyAndOthersContinue`).
- Setting turned on from the ⋮ menu after the first failure: the search starts then; off clears it; on again searches again (Task 4 test `togglingSettingOnErrorStartsAndClearsSearch`).
- Desktop replace in a tab with forward history: replace swaps the current entry only, and the back stack rebuilds once (Task 3 test `replaceCurrentKeepsEarlierEntriesAndDropsForward`).

---

### Task 1: The setting

**Files:**
- Modify: `datastore/src/commonMain/proto/settings.proto` (add field 56 at the end of `message Settings`)
- Modify: `datastore/src/commonMain/kotlin/com/programmersbox/datastore/SettingsHandling.kt` (next to `notifyOnReboot`)
- Modify: `kmpuiviews/feature/settings/src/commonMain/kotlin/com/programmersbox/kmpuiviews/presentation/settings/behavior/BehaviorScreen.kt`
- Modify: `kmpuiviews/feature/settings/src/commonMain/kotlin/com/programmersbox/kmpuiviews/presentation/settings/search/SettingsSearchRegistry.kt`
- Modify: `kmpuiviews/src/commonMain/composeResources/values/strings.xml`
- Test: `kmpuiviews/feature/settings/src/commonTest/kotlin/com/programmersbox/kmpuiviews/settings/SettingsSearchRegistryTargetsTest.kt`

**Interfaces:**
- Produces: `NewSettingsHandling.detailsErrorAutoSearch: ProtoStoreHandler<Settings, Boolean>` (`asFlow()`, `get()`, `set()`, `rememberPreference()`).
- Produces strings: `details_error_auto_search_title`, `details_error_auto_search_summary`.

- [ ] **Step 1: Write the failing test** in `SettingsSearchRegistryTargetsTest`:

```kotlin
@Test
fun detailsErrorAutoSearchTargetsBehavior() {
    val entry = items.single { it.highlightKey == "details_error_auto_search" }
    assertEquals(Screen.Settings.Behavior, entry.targetScreen)
    assertEquals(listOf(Screen.Settings.Behavior), entry.breadcrumb)
}
```

- [ ] **Step 2: Run it and confirm it fails**

Run: `./gradlew :kmpuiviews:feature:settings:jvmTest --tests "*SettingsSearchRegistryTargetsTest*"`
Expected: FAIL (`NoSuchElementException`, no entry with that key).

- [ ] **Step 3: Implement**
  - Proto: `bool detailsErrorAutoSearch = 56;`.
  - `val detailsErrorAutoSearch = ProtoStoreHandler(preferences = preferences, key = { it.detailsErrorAutoSearch }, update = { copy(detailsErrorAutoSearch = it) }, defaultValue = false)`.
  - `BehaviorScreen`: below the `CategoryGroupListItem` of links, before `composeSettingsDsl.behaviorSettings()`, add a `SwitchSetting` bound to `settings.detailsErrorAutoSearch.rememberPreference()` (inject `NewSettingsHandling` with `koinInject()` as a default parameter), icon `Icons.Default.TravelExplore`, title and summary from the new strings.
  - Registry: a `SettingSearchItem` with displayName "Search other sources when Details fails", keywords `listOf("details", "error", "search", "other sources", "find elsewhere")`, breadcrumb `listOf(Screen.Settings.Behavior)`, targetScreen `Screen.Settings.Behavior`, highlightKey `"details_error_auto_search"`.

- [ ] **Step 4: Run the test again and confirm it passes** (same command). Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add datastore kmpuiviews/feature/settings kmpuiviews/src/commonMain/composeResources
git commit -m "feat(settings): add Details error auto-search setting"
```

---

### Task 2: Core multi-source search helper

**Files:**
- Create: `kmpuiviews/src/commonMain/kotlin/com/programmersbox/kmpuiviews/domain/SearchSources.kt`
- Modify: `kmpuiviews/testing/src/jvmMain/kotlin/com/programmersbox/kmpuiviews/testing/FakeApiService.kt`
- Test: `kmpuiviews/src/jvmTest/kotlin/com/programmersbox/kmpuiviews/domain/SearchSourcesTest.kt`

**Interfaces:**
- Produces:
  ```kotlin
  data class SourceSearchResult(val source: KmpSourceInformation, val items: List<KmpItemModel>)

  /** Searches every source in parallel; emits one result per source as each finishes. A source that throws emits an empty list after [onError]. */
  fun searchSources(
      sources: List<KmpSourceInformation>,
      query: String,
      onError: suspend (KmpSourceInformation, Throwable) -> Unit = { _, _ -> },
  ): Flow<SourceSearchResult>
  ```
- Produces on `FakeApiService`: a new constructor parameter `onSearch: suspend (String) -> List<String> = { emptyList() }` (result titles; urls = `"$serviceName/$title"`) and an `override suspend fun search(...)` that maps them to `KmpItemModel`s.

- [ ] **Step 1: Write the failing tests** in `SearchSourcesTest` (use `SourceRepository().register(...)`'s `KmpSourceInformation` shape, or build `KmpSourceInformation(apiService = it, name = it.serviceName, icon = null, packageName = it.serviceName)` directly):
  - `emitsOneResultPerSource`: sources A (returns `["Moon"]`) and B (returns `[]`). Collect `toList()`. Assert 2 results; A's items have titles `["Moon"]`; B's items are empty.
  - `throwingSourceEmitsEmptyAndOthersContinue`: A's `onSearch` throws `IllegalStateException("down")`, B returns `["Moon"]`. Assert both emitted, A empty, B has one item, and `onError` got A with the `IllegalStateException`.
  - `emptySourcesCompletesEmpty`: `searchSources(emptyList(), "x").toList()` is empty.

- [ ] **Step 2: Run and confirm failure**

Run: `./gradlew :kmpuiviews:jvmTest --tests "*SearchSourcesTest*"`
Expected: FAIL, unresolved reference `searchSources`.

- [ ] **Step 3: Implement `searchSources`** with `channelFlow`: one `launch` per source calling `apiService.searchSourceList(query, list = emptyList()).first()` on `Dispatchers.IO`, inside `try/catch` (call `onError`, then send an empty result). Do not use `dispatchIoAndCatchList`: it pulls Koin's crash reporter, which tests don't start.

- [ ] **Step 4: Run and confirm the tests pass** (same command).

- [ ] **Step 5: Commit**

```bash
git add kmpuiviews/src kmpuiviews/testing
git commit -m "feat(core): add searchSources multi-source search helper"
```

---

### Task 3: `replaceDetails` navigation

**Files:**
- Modify: `kmpuiviews/src/commonMain/kotlin/com/programmersbox/kmpuiviews/presentation/navactions/NavigationActions.kt`
- Modify: `kmpuiviews/src/commonMain/kotlin/com/programmersbox/kmpuiviews/presentation/navactions/Navigation3Actions.kt`
- Modify: `kmpuiviews/shell/src/jvmMain/kotlin/com/programmersbox/kmpuiviews/tabs/TabHistory.kt`
- Modify: `kmpuiviews/shell/src/jvmMain/kotlin/com/programmersbox/kmpuiviews/tabs/TabNavigation3Actions.kt`
- Test: `kmpuiviews/shell/src/jvmTest/kotlin/com/programmersbox/kmpuiviews/tabs/TabHistoryTest.kt`, `.../TabNavigation3ActionsTest.kt`

**Interfaces:**
- Produces: `NavigationActions.replaceDetails(model: KmpItemModel, from: String = OpenedFrom.OTHER)`. Interface default body: `details(model, from)`.
- Produces: `Navigation3Actions.protected open fun replaceTop(key: NavKey)` (runs the interceptor like `push`, then `navBackStack.removeLast()` and `navBackStack.add(key)`), and `override fun replaceDetails` that builds the key through a new `private fun detailsKey(model: KmpItemModel, from: String): Screen.DetailsScreen.Details` (also used by the existing `details(model, from)`).
- Produces: `TabHistory.replaceCurrent(key: NavKey)` and `TabNavigation3Actions.override fun replaceTop(key: NavKey)` = interceptor check, then `change { history.replaceCurrent(key) }`.

- [ ] **Step 1: Write the failing tests**
  - `TabHistoryTest.replaceCurrentKeepsEarlierEntriesAndDropsForward`: history `[A, B, C]`, `back()` to B, `replaceCurrent(D)`. Assert `entries == [A, D]`, `index == 1`, `canGoForward == false`.
  - `TabHistoryTest.replaceCurrentOnStartEntry`: `TabHistory(A).replaceCurrent(B)`. Assert `entries == [B]`.
  - `TabNavigation3ActionsTest.replaceDetailsSwapsTopOfBackStack`: start Recent, `details(modelA)`, `replaceDetails(modelB)`. Assert the back stack is `[RecentScreen, Details(B)]`.

- [ ] **Step 2: Run and confirm failure**

Run: `./gradlew :kmpuiviews:shell:jvmTest --tests "*TabHistoryTest*" --tests "*TabNavigation3ActionsTest*"`
Expected: FAIL, unresolved `replaceCurrent` / `replaceDetails`.

- [ ] **Step 3: Implement** the interface default, `detailsKey`, `replaceTop`, the `Navigation3Actions` override, `TabHistory.replaceCurrent` (truncate entries after `index`, then set `_entries[index] = key`), and the `TabNavigation3Actions` override.

- [ ] **Step 4: Run the tests and confirm they pass** (same command), then run `./gradlew :navgraph:test :kmpuiviews:feature:quickactions:jvmTest`. Expected: PASS. `RecordingNav` relies on the interface default.

- [ ] **Step 5: Commit**

```bash
git add kmpuiviews/src kmpuiviews/shell
git commit -m "feat(nav): add replaceDetails for Android and desktop tabs"
```

---

### Task 4: DetailsViewModel auto-search state

**Files:**
- Modify: `kmpuiviews/feature/details/src/commonMain/kotlin/com/programmersbox/kmpuiviews/presentation/details/DetailsViewModel.kt`
- Create: `kmpuiviews/feature/details/src/commonMain/kotlin/com/programmersbox/kmpuiviews/presentation/details/OtherSources.kt`
- Test: `kmpuiviews/feature/details/src/jvmTest/kotlin/com/programmersbox/kmpuiviews/presentation/details/DetailsViewModelTest.kt`

**Interfaces:**
- Consumes: `NewSettingsHandling.detailsErrorAutoSearch` (Task 1), `searchSources` (Task 2), `searchLanguagesState(sourceRepository, settings).first().sourcesToSearch()`.
- Produces in `OtherSources.kt`:
  ```kotlin
  enum class OtherSourceStatus { Searching, Found, NoMatch }
  data class OtherSourceRow(
      val serviceName: String,
      val sourceName: String,        // apiService.displayName
      val status: OtherSourceStatus,
      val items: List<KmpItemModel> = emptyList(),
  )
  ```
- Produces on `DetailsViewModel`:
  - New constructor parameter `private val settings: NewSettingsHandling`, placed before `analytics` (`viewModelOf` resolves it).
  - `var otherSources: List<OtherSourceRow>? by mutableStateOf(null); private set`. `null` = layout D or not started; a list = layout C rows in source order, each `Searching` until its result lands.
  - `var failedLoads: Int by mutableIntStateOf(0); private set`, plus `val promoteFindElsewhere: Boolean get() = failedLoads >= 3`.
  - `val autoSearchOnError: StateFlow<Boolean>` (settings flow, `stateIn(viewModelScope, Eagerly, false)`), and `fun setAutoSearchOnError(on: Boolean)`. It writes the setting; turning it off cancels the job and sets `otherSources = null`.
- Behavior: in `onLoadFailed`, when not a failed refresh of Success, increment `failedLoads`. Start the search when the setting is true and no search has run on this screen. Also collect `autoSearchOnError`: when it turns true while `detailState is Error` and `otherSources == null`, start it. A failed Retry never starts one. In `onLoaded`, cancel the search job and set `otherSources = null`. Exclude `itemModel.source.serviceName`. Send search errors to `exceptionDao.insertException`.

- [ ] **Step 1: Write the failing tests.** Extend the test `viewModel(...)` helper with `settings: NewSettingsHandling = createTestNewSettingsHandling()`. Register failing and other sources with `FakeApiService` (failing: `onItemInfo = { throw IllegalStateException("down") }`; others: `onSearch`). Tests:
  - `settingOffNoSearch`: setting false. After Error, `otherSources == null` and `failedLoads == 1`.
  - `firstFailureSearchesOtherSourcesSkippingFailing`: setting true, sources Failing + A(`["Example"]`) + B(`[]`). Await rows. Assert the serviceNames are `[A, B]` (no Failing), A is `Found` with 1 item, B is `NoMatch`.
  - `retryFailureDoesNotSearchAgain`: setting true. After the first search completes, count A's search calls, `refresh()`, await `failedLoads == 2`. Assert A's search calls did not change.
  - `promoteAfterTwoFailedRetries`: setting false; fail, refresh, refresh. Assert `failedLoads == 3` and `promoteFindElsewhere`.
  - `successfulRetryCancelsSearch`: setting true. A's `onSearch` suspends on a `CompletableDeferred`. The failing source fails once, then succeeds on `refresh()`. Assert state becomes Success and `otherSources == null`.
  - `noOtherSourcesGivesEmptyList`: setting true, only the failing source. Assert `otherSources == emptyList()`.
  - `togglingSettingOnErrorStartsAndClearsSearch`: setting false. After Error, `setAutoSearchOnError(true)`; await rows; assert A's search count == 1. `setAutoSearchOnError(false)`; assert `otherSources == null`. `setAutoSearchOnError(true)`; await rows; assert A's search count == 2 (off cleared the rows, so on searches again).
  - Use `awaitCondition`, `clearAndJoin()` teardown, and single-thread Main as the file already does (see memory feedback on VM test teardown).

- [ ] **Step 2: Run and confirm failure**

Run: `./gradlew :kmpuiviews:feature:details:jvmTest --tests "*DetailsViewModelTest*"`
Expected: FAIL to compile (missing `settings`, `otherSources`, `failedLoads`, `FakeApiService.onSearch` if Task 2 is not merged).

- [ ] **Step 3: Implement** the interfaces above in `DetailsViewModel` and `OtherSources.kt`.

- [ ] **Step 4: Run the whole details test suite and confirm it passes** (same command, without the filter): `./gradlew :kmpuiviews:feature:details:jvmTest`.

- [ ] **Step 5: Commit**

```bash
git add kmpuiviews/feature/details
git commit -m "feat(details): search other sources on first load failure"
```

---

### Task 5: Error screen UI (layouts C and D, ⋮ menu)

**Files:**
- Modify: `kmpuiviews/feature/details/src/commonMain/kotlin/com/programmersbox/kmpuiviews/presentation/details/DetailsScreen.kt` (`DetailError`, lines ~765-830)
- Create: `kmpuiviews/feature/details/src/commonMain/kotlin/com/programmersbox/kmpuiviews/presentation/details/DetailErrorContent.kt`
- Modify: `kmpuiviews/src/commonMain/composeResources/values/strings.xml`
- Test: `kmpuiviews/feature/details/src/jvmTest/kotlin/com/programmersbox/kmpuiviews/presentation/details/DetailErrorContentTest.kt`

**Interfaces:**
- Consumes: Task 4 VM members, `NavigationActions.globalSearch(title)`, `NavigationActions.replaceDetails(model)`, `DetailErrorRetry`.
- Produces: a stateless `@Composable internal fun DetailErrorContent(sourceName: String, message: String?, isRefreshing: Boolean, otherSources: List<OtherSourceRow>?, promoteFindElsewhere: Boolean, onRetry: () -> Unit, onFindElsewhere: () -> Unit, onOpen: (KmpItemModel) -> Unit, modifier: Modifier = Modifier)`. `otherSources == null` renders D; a list renders C. Switch with `AnimatedContent(targetState = otherSources != null)`.
- New strings: `details_error_title` ("Couldn't load from %1$s"), `details_error_unknown` ("Unknown error"), `details_find_elsewhere` ("Find elsewhere"), `details_other_sources_title` ("Found on other sources"), `details_other_sources_see_all` ("See all"), `details_other_source_searching` ("Searching…"), plural `details_other_source_results` ("%1$d result" / "%1$d results"), `details_other_source_no_match` ("No match"), `details_error_auto_search_menu` ("Auto-search other sources").

- [ ] **Step 1: Write the failing Compose UI tests** in `DetailErrorContentTest` (use `runComposeUiTest`, the same as `DetailRefreshMenuTest`):
  - `layoutDShowsFindElsewhere`: `otherSources = null`. Click "Find elsewhere" and assert `onFindElsewhere` was called once.
  - `layoutCShowsRowsAndOpensMatch`: rows A Found(1 item "Moon"), B NoMatch, C Searching. Assert "Found on other sources", "1 result", "No match" and "Searching…" are shown. Click the node with text "Moon" and assert `onOpen` got that item.
  - `seeAllCallsFindElsewhere`: in C, click "See all" and assert `onFindElsewhere` was called.
  - `headlineUsesSourceName`: `sourceName = "MangaDex"`, `message = null`. Assert "Couldn't load from MangaDex" and "Unknown error" are shown.

- [ ] **Step 2: Run and confirm failure**

Run: `./gradlew :kmpuiviews:feature:details:jvmTest --tests "*DetailErrorContentTest*"`
Expected: FAIL, unresolved `DetailErrorContent`.

- [ ] **Step 3: Implement `DetailErrorContent`.** D: a `Row` with `DetailErrorRetry` and a Find elsewhere `Button` (container colors through `animateColorAsState`: primary when `promoteFindElsewhere`, otherwise secondaryContainer; order Find elsewhere first when promoted). C: the card with Retry and Show error, then a header row (title, `LoadingIndicator` while any row is `Searching`, "See all" `TextButton`), a `LazyRow` of `Found` rows' first item (cover via the app's existing cover composable, title, source name, `Modifier.animateItem()`), then status rows. Wire `DetailError`: pass the VM state and `navActions.globalSearch(title)` / `navActions.replaceDetails(item)`; swap the empty `MoreVert` `onClick` for a `DropdownMenu` holding a `DropdownMenuItem` with a trailing `Checkbox` bound to `details.autoSearchOnError.collectAsState()` → `details.setAutoSearchOnError(!it)`.

- [ ] **Step 4: Run the tests and confirm they pass** (same command), then build:

Run: `./gradlew :kmpuiviews:feature:details:jvmTest :mangaworld:assembleNoFirebaseDebug :mangaworld:desktop:compileKotlinJvm`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 5: Commit**

```bash
git add kmpuiviews/feature/details kmpuiviews/src/commonMain/composeResources
git commit -m "feat(details): error screen offers other sources and Find elsewhere"
```

---

### Task 6: Hand checks (ask the user first)

- [ ] **Step 1:** Ask the user before any device or desktop test. Then install `:mangaworld:assembleNoFirebaseDebug` on one device with `adb -s <serial> install`. Force an error: turn on airplane mode, open an item not in the cache, then turn it off before searching, or use a source known to fail.
- [ ] **Step 2:** Check D: Find elsewhere opens Global Search with the title, and after two failed retries the buttons swap.
- [ ] **Step 3:** Check C: turn on the ⋮ item, rows stream in, the failing source is not listed, and tapping a cover replaces the page (Back goes to the list). Watch the replace animation. If it plays as a pop or looks broken, report it; the agreed fallback is a push.
- [ ] **Step 4:** Desktop: `./gradlew :mangaworld:desktop:run`. Retry is hidden (toolbar Refresh), Find elsewhere works, and replace in a tab leaves one history entry.
