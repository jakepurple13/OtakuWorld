# Global Search Redesign Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Replace the Global Search screen with a best match card above live source rows, with a proper screen for every state.

**Architecture:** `searchSources()` in core gains a time limit and reports failures in its result. Pure functions pick the best match and the screen state. `GlobalSearchSession` runs searches and exposes one `StateFlow`; the view model wraps it. Stateless composables draw it.

**Tech Stack:** Kotlin Multiplatform, Compose Multiplatform (Material 3 Expressive), coroutines, Koin, Room.

**Spec:** `docs/superpowers/specs/2026-12-25-global-search-redesign-design.md`. Look: `docs/mockups/global-search-screens.html`.

## Global Constraints

- All production code in `commonMain`. Do not change `SourceSearchScreen`, `SearchCoverCard`'s look, `SearchLanguagesSheet`, the source plugin contract, or `createConnectivity`.
- No new settings, no fuzzy matching, no search while typing.
- Source time limit: 30 seconds. Card buttons shown: 3. Placeholder rows: 3. Failure notes before collapsing: 3. Names in the no-matches line: 8. Segments before one continuous bar: 20. Start list width: 640 dp.
- Every lazy item uses `Modifier.animateItem()`. Lists use `padding + LocalNavHostPadding.current`.
- All text in `kmpuiviews/src/commonMain/composeResources/values/strings.xml`, prefix `gs_`, plurals where a count appears. Touch targets are at least 48 dp.
- View model tests: `clearAndJoin()` before `resetMain()`, never a longer timeout or sleep to fix a flake.
- Use the `noFirebase` variant. Ask the user before any device, emulator or desktop hands-on check.

## Review Focus

1. A source returns the same URL twice: shown once, no duplicate-key crash. (Task 3)
2. The same source is present twice in the source list: searched once, no duplicate-key crash. (Task 3)
3. Submitting only spaces: nothing runs and nothing is saved to recent searches. (Task 3)
4. A new search while an old one is slow: late old results never appear. (Task 3)
5. A very long title at 200% font size: card buttons stay visible and tappable. (Task 4)

## Files

`G` = `kmpuiviews/feature/globalsearch/src`, package `com.programmersbox.kmpuiviews.presentation.globalsearch`.

| File | Responsibility |
|---|---|
| `kmpuiviews/.../domain/SearchSources.kt` (modify) | time limit, failure in the result |
| `G/commonMain/.../BestMatch.kt` | title normalizing, card choice, hold |
| `G/commonMain/.../GlobalSearchUiState.kt` | outcomes, screen state, the function that picks it |
| `G/commonMain/.../GlobalSearchSession.kt` | runs, retries, holds, waits for network and sources |
| `G/commonMain/.../GlobalSearchComponents.kt` | status bar, source list, card, rows, notes |
| `G/commonMain/.../GlobalSearchStates.kt` | start, offline, no matches, all failed |
| `G/commonMain/.../GlobalSearchScreen.kt`, `GlobalSearchViewModel.kt` (rewrite) | assembly |

---

### Task 1: Time limit and failures in `searchSources`

**Files:** Modify `kmpuiviews/src/commonMain/kotlin/com/programmersbox/kmpuiviews/domain/SearchSources.kt`. Test: `kmpuiviews/src/jvmTest/.../domain/SearchSourcesTest.kt`

**Interfaces — Produces:**
```kotlin
data class SourceSearchResult(val source: KmpSourceInformation, val items: List<KmpItemModel>, val error: Throwable? = null)
fun searchSources(sources: List<KmpSourceInformation>, query: String, timeout: Duration = 30.seconds,
    onError: suspend (KmpSourceInformation, Throwable) -> Unit = { _, _ -> }): Flow<SourceSearchResult>
```

- [ ] **Step 1: Add failing tests**
  - `sourceThatNeverAnswersFailsAndOthersContinue`: A `awaitCancellation()`, B returns "Moon", `timeout = 50.milliseconds`. A's result has a non-null `error`, `onError` ran once for A, B has 1 item.
  - `sourceThatBlocksItsThreadStillTimesOut`: `onSearch` blocks on a `CountDownLatch` the test releases afterwards. The result arrives before the release, with `error` set.
  - `timeoutInsideASourceIsAFailure`: `onSearch = { withTimeout(1) { awaitCancellation() } }`. The flow completes and `error` is set.
  - In `throwingSourceEmitsEmptyAndOthersContinue`, also assert A's `error` is `IllegalStateException` and B's is null.
- [ ] **Step 2: Run, expect FAIL:** `./gradlew :kmpuiviews:jvmTest --tests "*SearchSourcesTest"`
- [ ] **Step 3: Implement.** Two parts are not obvious:
  - Start the source's search with `async` in its own `CoroutineScope(Dispatchers.IO)` and wait with `withContext(Dispatchers.IO) { withTimeout(timeout) { work.await() } }`, cancelling `work` in `finally`. A thread blocked inside an extension then cannot hold up the timeout, and `runTest`'s virtual clock cannot fire it early.
  - On `CancellationException`, call `currentCoroutineContext().ensureActive()` first. If that does not throw, the collector is still alive, so treat it as a source failure.
- [ ] **Step 4: Run, expect PASS**, including `cancelledCollectorDoesNotCallOnError`. Then `./gradlew :kmpuiviews:feature:details:jvmTest`, expect PASS.
- [ ] **Step 5: Commit** `fix: fail a source search that hangs or times out`

### Task 2: Best match and screen state

**Files:** Create `BestMatch.kt`, `GlobalSearchUiState.kt`. Test: `G/jvmTest/.../BestMatchTest.kt`, `GlobalSearchUiStateTest.kt`

**Interfaces — Produces:**
```kotlin
internal fun normalizeTitle(title: String): String
data class BestMatch(val key: String, val title: String, val copies: List<KmpItemModel>) // copies[0] gives cover and first button
/** [key] null means "hold no card". [order] is the urls of the copies when held. */
data class CardHold(val key: String?, val order: List<String>)
internal fun bestMatch(query: String, answers: List<List<KmpItemModel>>, favoriteUrls: Set<String>, hold: CardHold?): BestMatch?

sealed interface SourceOutcome {
    data object Searching; data object NoMatches; data object Failed
    data class Found(val items: List<KmpItemModel>)
}
data class SourceSearch(val source: KmpSourceInformation, val outcome: SourceOutcome) {
    val key: String      // "$packageName/$serviceName"
    val title: String    // displayName without the " ($language)" suffix, as SearchModel.title does today
}
data class SearchRun(val query: String, val sources: List<SourceSearch>, val answered: List<String> /* keys, arrival order */,
    val waitingForSources: Boolean = false, val waitingForNetwork: Boolean = false)

sealed interface GlobalSearchUiState {
    data object NoSources; data object Offline
    data class Start(val typed: String)
    data class AllFailed(val sourceCount: Int)
    data class NoMatches(val query: String, val answered: Int, val failed: List<SourceSearch>)
    data class Results(val query: String, val sources: List<SourceSearch>, val card: BestMatch?, val rows: List<ResultRow>,
        val resultCount: Int, val finished: Boolean)
}
data class ResultRow(val source: SourceSearch, val covers: List<KmpItemModel>, val total: Int)
internal fun globalSearchUiState(typed: String, run: SearchRun?, noSources: Boolean, favoriteUrls: Set<String>, hold: CardHold?): GlobalSearchUiState
```

- [ ] **Step 1: Write `BestMatchTest`** (fail first)
  - `normalizeTitle`: `"Re:Zero  - Starting Life!"` gives `"re zero starting life"`; `"呪術廻戦"` and `"나 혼자만 레벨업"` are unchanged; `"สวัสดี"` is unchanged (marks are kept); `"!!!"` gives `""`.
  - Query "one piece": "One Piece" on 1 source beats "One Piece Party" on 3.
  - Query "solo": "Solo Leveling" is picked. Query "hero academia": "My Hero Academia" on 2 sources is picked, on 1 source gives null. Query "less" with "Moonless" on 2 sources gives null.
  - Equal rank: most sources wins, then first to arrive.
  - Query "!!!" or titles "???" give null.
  - Same title twice in one source: one copy, the first.
  - Favorite's copy is first when not held. Held: `order` stays first, newcomers and late favorites go to the end.
  - `CardHold(null, …)` gives null even with an exact match; a held key wins over a better late match.
- [ ] **Step 2: Implement `BestMatch.kt`.** In `normalizeTitle`, keep letters, digits and characters whose category is `NON_SPACING_MARK`, `COMBINING_SPACING_MARK` or `ENCLOSING_MARK`; everything else becomes a space. Whole words means `" $title "` contains `" $query "`.
- [ ] **Step 3: Write `GlobalSearchUiStateTest`** (fail first)
  - The order from the spec: no sources wins over all; typed text different from `run.query` gives `Start` even offline; empty typed gives `Start`; `waitingForNetwork` gives `Offline`; all failed; finished with nothing gives `NoMatches`; otherwise `Results`.
  - A search with nothing found yet and one source still searching is `Results`, not `NoMatches`.
  - `waitingForSources` gives `Results` with no sources and `finished = false`.
  - Rows follow `answered`; the card's copy is left out of `covers` but counted in `total`; a second copy with another URL in the same source stays; a row with no covers left is dropped.
- [ ] **Step 4: Implement, run, expect PASS:** `./gradlew :kmpuiviews:feature:globalsearch:jvmTest`
- [ ] **Step 5: Commit** `feat: pick a best match and a state for global search`

### Task 3: `GlobalSearchSession`

**Files:** Create `GlobalSearchSession.kt`. Test: `G/jvmTest/.../GlobalSearchSessionTest.kt`

**Interfaces**
- Consumes: Tasks 1 and 2; `searchLanguagesState(...)`; `SourceRepository.hasLoaded`.
- Produces:
```kotlin
class GlobalSearchSession(
    scope: CoroutineScope, languages: Flow<SearchLanguagesState>, hasLoaded: StateFlow<Boolean>, connected: Flow<Boolean>,
    favoriteUrls: Flow<Set<String>>, typed: Flow<String>, onFirstFailure: suspend (KmpSourceInformation, Throwable) -> Unit,
    onFinished: (sourceCount: Int, resultCount: Int) -> Unit, timeout: Duration = 30.seconds,
) {
    val state: StateFlow<GlobalSearchUiState>
    val lastQuery: String?            // last submitted text
    fun search(query: String): Boolean // trims; false and no effect when blank
    fun searchNow()                    // "Try now": skips the network wait
    fun repeat()                       // last submitted text; no effect if none
    fun repeatIfSourcesChanged()       // compares the source keys now with the last run's
    fun retry(keys: Set<String>)
    fun hold()                         // only while searching and once something was found
}
```

- [ ] **Step 1: Write failing tests** with `FakeApiService`, a `MutableStateFlow` for each input, and `CompletableDeferred` gates to control when sources answer:
  - `outcomesPerSource`: found, no matches and failed each land on the right source; `finished` only after all three.
  - `rowsFollowArrivalOrder`.
  - `duplicateUrlsInOneSourceAreShownOnce` (Review Focus 1) and `sameSourceTwiceIsSearchedOnce` (2).
  - `blankSearchDoesNothing` (3): `search("  ")` is false, the state is unchanged.
  - `newSearchDropsLateResults` (4): gate the first search, start a second, open the gate; only the second's items appear.
  - `retryOnlySearchesThoseSources`: other sources' call count stays 1; the source goes back to `Searching`, then joins the end of `rows`. `newSearchCancelsRetry`.
  - `onFirstFailureRunsOncePerSourcePerSearch`: a retry that fails again does not call it.
  - `offlineWaitsThenRunsOnce`: connected false gives `Offline` and no calls; true runs it; toggling again does not re-run. `tryNowSearchesWhileOffline`. `resultsStayWhenConnectionDrops`.
  - `waitsForSourcesToLoad`: no calls and no `NoSources` until `hasLoaded`; then the search runs. `noSourcesOnceLoaded`.
  - `holdKeepsTheCard`: a better match arriving after `hold()` does not replace it; the next search clears the hold. `holdBeforeAnythingIsFoundIsIgnored`.
  - `repeatIfSourcesChangedOnlyRunsWhenTheyDid`, using the last submitted text while `typed` holds something else.
  - `favoriteAddedLaterUpdatesState`.
- [ ] **Step 2: Run, expect FAIL**, then implement. One `Job` for the search and one for retries, both cancelled by a new search. `state` is a `combine` of the inputs and the run, `stateIn(scope, Eagerly, Start(""))`.
- [ ] **Step 3: Run the test class 10 times** to catch races: `for i in $(seq 10); do ./gradlew :kmpuiviews:feature:globalsearch:jvmTest --tests "*GlobalSearchSessionTest" --rerun || break; done`. Expected: 10 passes.
- [ ] **Step 4: Commit** `feat: run global searches with retry, hold and offline wait`

### Task 4: Components

**Files:** Create `GlobalSearchComponents.kt`, `GlobalSearchStates.kt`; modify `strings.xml`, `G`'s `build.gradle.kts` (the `jvmTest` dependencies `:kmpuiviews:feature:settings` has for UI tests). Test: `G/jvmTest/.../GlobalSearchComponentsTest.kt`

**Interfaces — Produces** (all `internal`, stateless, each with a `Modifier`):
```kotlin
@Composable fun SearchStatusBar(state: Results, languages: SearchLanguagesState?, expanded: Boolean, onToggle: () -> Unit, onLanguages: () -> Unit)
@Composable fun SourceOutcomeList(sources: List<SourceSearch>, onRetry: (Set<String>) -> Unit)
@Composable fun BestMatchCard(card: BestMatch, favoriteUrls: Set<String>, sourceTitle: (KmpItemModel) -> String, onOpen: (KmpItemModel) -> Unit, onLongPress: (KmpItemModel) -> Unit)
@Composable fun SourceRow(row: ResultRow, favoriteUrls: Set<String>, onSeeAll: () -> Unit, onOpen: (KmpItemModel) -> Unit, onLongPress: (KmpItemModel) -> Unit)
@Composable fun BestMatchPlaceholder(); @Composable fun SourceRowPlaceholder(source: SourceSearch?)
@Composable fun FailedNote(sources: List<SourceSearch>, onRetry: (Set<String>) -> Unit); @Composable fun NoMatchesNote(sources: List<SourceSearch>)
fun LazyListScope.startItems(typed: String, recent: List<HistoryItem>, languages: SearchLanguagesState?, onSearch: (String) -> Unit, onDelete: (HistoryItem) -> Unit, onLanguages: () -> Unit)
@Composable fun OfflineMessage(onTryNow: () -> Unit)
@Composable fun AllFailedMessage(count: Int, onRetryAll: () -> Unit)
@Composable fun NoMatchesMessage(state: NoMatches, languages: SearchLanguagesState?, onRetry: () -> Unit, onLanguages: () -> Unit)
```

- [ ] **Step 1: Add strings** with the wording from the mockup. Exact copy the spec fixes: "Searching, %1$d of %2$d sources"; "31 results from 8 sources" (both parts plural); "You're offline" and "Your search runs when the connection is back."; "Try now"; "No source responded"; "Retry all"; "No matches for “%1$s”"; "Change languages"; "Best match"; "Search every source at once"; "Search for “%1$s”"; "Recent searches"; "No sources installed". Reuse `source_search_retry` and `browse_get_extensions`.
- [ ] **Step 2: Write failing UI tests**
  - Status text while searching and when finished; tapping it calls `onToggle`; 21 sources draw the continuous bar (test tag `gs_bar`) and 20 draw segments (`gs_segments`).
  - The source list shows a result count, "No matches", and "Failed, retry" that passes only that key.
  - The card shows 3 source buttons and "4 more" for 7 copies; tapping it shows all 7 and "Show less"; the first button and the cover both open `copies[0]`; the favorite's button has the heart.
  - `longTitleAtDoubleFontSizeKeepsButtons` (Review Focus 5): a 120-character title, font scale 2, 360 dp wide. The title is cut at 3 lines and the first button is displayed and clickable.
  - 3 failed sources give 3 notes; 4 give one with "Retry all" passing 4 keys. 9 names give 8 and "and 1 more".
  - The start list highlights the match, shows "Search for “ar”", and delete calls `onDelete`.
  - "Change languages" is absent when `languages.groups` is empty.
- [ ] **Step 3: Implement** to the mockup's layout with Material theme colours: card in `primaryContainer`, segments `primary` / `outline` / `error` / `surfaceContainerHighest`. The row cover is 2:3 with the title below (2 lines); reuse `ImageLoaderChoice`, `tabTarget` and `combineClickableWithIndication` as `SearchCoverCard` does. Shared element details:
  - Row covers and titles use `item.sharedItemKey()` as today.
  - The card keeps `selected: KmpItemModel` (starts as `copies[0]`). Its cover and title use `selected.sharedItemKey()`. A source button sets `selected`, waits one frame (`withFrameNanos`), then opens, so the card's cover flies for any source. Call `handOff()` only when `selected` is `copies[0]`.
  - Card buttons are a `FlowRow` in a `LookaheadScope` with `animateBounds`, as in `DetailsMoods.kt`.
- [ ] **Step 4: Run, expect PASS:** `./gradlew :kmpuiviews:feature:globalsearch:jvmTest`
- [ ] **Step 5: Commit** `feat: add the global search card, rows and messages`

### Task 5: Screen and view model

**Files:** Rewrite `GlobalSearchViewModel.kt`, `GlobalSearchScreen.kt` (keep `SearchCoverCard` as it is); modify `kmpuiviews/shell/.../di/ViewModelModule.kt:74`, `UIViews/.../utils/Previews.kt:62-83`. Test: `G/jvmTest/.../GlobalSearchViewModelTest.kt`, `GlobalSearchScreenTest.kt`

**Interfaces**
- Consumes: Tasks 3 and 4.
- Produces:
```kotlin
class GlobalSearchViewModel(handle: Screen.GlobalSearchScreen, sourceRepository: SourceRepository, historyDao: HistoryDao,
    favoritesRepository: FavoritesRepository, exceptionDao: ExceptionDao, settings: NewSettingsHandling,
    analytics: Analytics = NoOpAnalytics, sourceNamer: TelemetrySourceNamer? = null,
    connected: Flow<Boolean> = createConnectivity().statusUpdates.map { it.isConnected }) : ViewModel() {
    val searchText: TextFieldState           // never replaced, only edited
    val session: GlobalSearchSession
    val languages: StateFlow<SearchLanguagesState?>
    val favoriteUrls: StateFlow<Set<String>>
    val recent: StateFlow<List<HistoryItem>>  // filtered by the typed text
    fun submit(text: String)                 // sets the field, saves to recent, searches
    fun deleteRecent(item: HistoryItem)
    fun stopEditing(): Boolean               // puts lastQuery back; false if there was nothing to restore
}
```

- [ ] **Step 1: Write failing view model tests** using `createTestHistoryDatabase()`, `createTestItemDatabase()`, `createTestNewSettingsHandling()` and `FakeExceptionDao`: an initial title searches once and is not saved to recent; `submit("moon")` saves it and `submit(" ")` does not; clearing the field gives `Start` and `stopEditing()` brings the results back; a failing source adds 1 exception and 1 `SourceError`, and a failed retry adds none; one `Search` event per finished search; `%` and `_` typed in the field do not match every recent search.
- [ ] **Step 2: Implement the view model.** Filter `getAllHistory()` in Kotlin with `contains(ignoreCase = true)` rather than `LIKE`. In Koin use `viewModel { params -> GlobalSearchViewModel(params.get(), get(), …) }` without `connected`: `viewModelOf` would try to resolve the `Flow`.
- [ ] **Step 3: Write failing screen tests:** each `GlobalSearchUiState` shows its own content; tapping a recent search runs it; Back while editing restores results and a second Back is not consumed; a `LocalSearchFocusRequest` request focuses the field and is consumed.
- [ ] **Step 4: Implement the screen**
  - Top bar: `BackButton` and a plain `TextField` styled like the mockup, with `ImeAction.Search` and a clear button. Keep `setBlurKind` / `setBlurKindSource`. Search and recent taps hide the keyboard.
  - Body: one `LazyColumn` for start and results, keys `status`, `sources`, `card`, `row_<key>`, `wait_<key>`, `failed_<key>`, `none`. The card sits in `AnimatedContent` with `contentKey = { it?.key }`. Offline, all failed and no matches are single items. No sources uses the existing `NoSourcesInstalled(title, navActions::extensionList, onAddRepo = null, …)`.
  - Call `session.hold()` on the first pointer down in the list (`awaitFirstDown(requireUnconsumed = false)` in the initial pass) and on mouse wheel scroll.
  - Scroll to the top on a new search.
  - Keep `RegisterPageRefresh` (calls `session.repeat()`), `optionsKmpSheet`, `rememberBiometricOpening().openIfNotIncognito(item, OpenedFrom.SEARCH)`, and `navController.sourceSearch(serviceName, query)`. Closing the languages sheet calls `repeatIfSourcesChanged()`.
  - `isHorizontal` makes covers 128 dp instead of 104 dp and the card's cover 150 dp instead of 122 dp. The start list is at most 640 dp wide and centered.
- [ ] **Step 5: Remove what is left over:** `SearchModel`, `searchAllFlow`, the pull-to-refresh box, the carousel and now-unused imports. `GlobalSearchCoverPreview` in `Previews.kt` keeps working.
- [ ] **Step 6: Run, expect PASS** (run these together in one Gradle call so they share the build):

Run: `./gradlew :kmpuiviews:feature:globalsearch:jvmTest :kmpuiviews:shell:jvmTest :UIViews:compileNoFirebaseDebugKotlin :mangaworld:assembleNoFirebaseDebug :mangaworld:desktop:compileKotlinJvm`
Expected: BUILD SUCCESSFUL. If `UIViews` has no such task, use the one `./gradlew :UIViews:tasks --all | grep compile.*Debug.*Kotlin` lists.

- [ ] **Step 7: Commit** `feat: redesign global search around the best match`

### Task 6: Changelog and full check

**Files:** Modify `CHANGELOG.md` (`[Unreleased]`, All Platforms), and any page under `docs/` that `grep -rniE "global search" docs --include='*.md'` finds outside `superpowers/`

- [ ] **Step 1: Changelog.** New Features: the best match card with a button per source; the source status bar with Retry. Improvements: recent searches on the start screen; separate messages for no matches, failed sources, offline and no sources; a source that does not answer in 30 seconds counts as failed, on Details too. Leave the pull request link for when the PR exists.
- [ ] **Step 2: Full check:** `./gradlew test :mangaworld:assembleNoFirebaseDebug :animeworld:assembleNoFirebaseDebug :novelworld:assembleNoFirebaseDebug :mangaworld:desktop:compileKotlinJvm :animeworld:desktop:compileKotlinJvm`. Expected: BUILD SUCCESSFUL. Then `CI=true ./gradlew ciModuleGraph`; commit the JSON only if it changed.
- [ ] **Step 3: Commit** `docs: add the global search redesign to the changelog`

### Task 7: Hands-on check (ask the user first)

- [ ] **Step 1:** Ask before starting, and which device to use. Install with `assemble` and `adb -s <serial> install`, never a Gradle install task.
- [ ] **Step 2: Phone:** a known title, a partial title, a nonsense title; airplane mode, then back on, and Try now; retry a failing source; touch the list mid-search; open from each card button and swipe back (the cover returns to the card); long press; font size 200%; light, dark and blur on; a title sent from another screen's "Global search".
- [ ] **Step 3: Desktop and wide:** the search shortcut focuses the field, toolbar refresh, back in tabs, window resize, more than 20 sources.
- [ ] **Step 4:** Report what was checked and what was not. Do not favorite, delete or edit the user's own entries.
