# AnimeWorld TV, plan 3 of 5: Library

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Everything someone has saved is on the TV: favorites, lists, history, bookmarks, notes, new episodes and downloaded episodes.

**Architecture:** Library, Updates and Downloads are new TV pages over the existing view models. Home's way of opening and resuming a saved title moves into a shared piece that all of these pages use. Downloads reuse the shared `EpisodeDownloader` and its worker, but save into the app's own folder and read that folder directly, because Android's media index doesn't list it.

**Tech Stack:** Kotlin, Compose, `androidx.tv:tv-material` 1.1.0, Navigation3 with Koin 4.2.2, Room 3, WorkManager, Media3 1.11.1, Robolectric 4.18.1.

**Spec:** `docs/superpowers/specs/2026-12-26-animeworld-tv-design.md` (Screens: Details, Library, Updates, Downloads; Downloads). Visual reference: https://claude.ai/artifact/L1T4bzNuDz6nzCEjuPAVCG (Side menu, Spotlight).

## Global Constraints

- No new Gradle module. Build and test with `noFirebase`. minSdk 28.
- TV screens use `androidx.tv.material3`, imported class by class. No `androidx.compose.material3` components on a TV screen.
- Dark only. No blur. Safe area 48 dp left and right, 28 dp top and bottom. Content beside the menu starts at `TvSizes.ContentStart`.
- Cards grow to 1.08 with a white outline. Buttons and rows invert to near-white when focused.
- Every screen sets a first focus. Lists and grids remember the last focused item. Back restores focus to the item that opened the screen.
- Lazy items use `Modifier.animateItem()` and unique keys.
- No screen may assume episode thumbnails or landscape art.
- Locked lists (`useBiometric`) never appear on the TV: neither their names nor their titles.
- MangaWorld, NovelWorld, phone AnimeWorld and the desktop apps look and behave exactly as before.
- No database version changes, and no new Supabase tables.
- Ask the user before any emulator or device session, and use `adb -s <serial>`.
- End commit messages with the session's attribution lines. Run `/verify` before commits that contain code.
- After each task, report the remaining time estimate and the clock time.

## Decisions the spec leaves open

These are the author's calls. The user can change any of them while reviewing this plan.

| Decision | Why |
|---|---|
| Favorites sort by title, episodes or date added, and filter by source, mood, recent, several sources or updates off | The mockup also shows last watched, genre and progress, but favorites don't store those |
| The TV doesn't ask to show notifications | Most TVs hide them. New episodes appear in Updates and on Home without them |
| OK on a History row resumes only if the show is in Continue watching. Otherwise it opens Details. | History saves the title, not the episode |
| A removed History or Updates row becomes an "Undo" row in the same place for 8 s | A banner can't be reached with the remote. The mockup's "Press Back to undo" would change what Back does |
| "Retry" on the errors page checks all failed titles again, not one source | That is what the shared check can do |
| The overview's graph shows episodes per hour, not minutes | Minutes aren't recorded |
| Downloads can be cancelled and retried, not paused | The shared downloader can't pause |
| Each download is started from an episode's hold menu, one at a time | As on the phone, because every episode may ask for a server |
| No "Select" chip in Details | The hold menu covers one episode and "all before" |
| Details still streams a downloaded episode; its hold menu has "Play the download" | As on the phone. OK in Downloads plays the file |
| A downloaded episode has no Up next, and doesn't move Continue watching | The player doesn't know its show while offline |
| If the chosen USB drive is missing, a download doesn't start and says why | It shouldn't silently fill the TV's own storage |
| A download doesn't start with less than 500 MB free | A TV with full storage misbehaves |
| Only drives that Android offers to apps are listed | Some TVs hide USB drives from apps. The page says so when none is found |
| Catch up, the phone's swipe-through of updates, is left out | The Updates list with its hold menu does the same job |

## What waits for a later plan

| Piece | Plan | Why |
|---|---|---|
| Open on phone, sending the error report to the phone, typing from the phone | 4 | Need the phone link |
| One rule for incognito titles | 4 | As ruled in plan 2 |
| AI parts: update summary, describe search, mood and name suggestions, "Why this title?" | 5 | The model setting is built there |
| Update interval, sources to skip, daily overview options, "mark watched when downloaded" | 5 | Settings is built there |
| Importing, exporting, and changing the cover of a list | 5 | They belong to backup |

## Review Focus

1. **The USB drive is pulled out** while an episode downloads or plays, or while Downloads is open. Rows disappear or fail with a reason; nothing crashes, and no saved episode is lost. (Tasks 9, 10)
2. **An episode or show name has `#`, `%`, `?` or non-Latin letters.** The saved file must play, find its subtitles and mark the right episode watched. (Task 9)
3. **A list is locked, renamed or deleted on another device while it is open here.** The page must close or update, never keep showing a locked list. (Task 4)
4. **The last item of a list, grid or tab is removed.** Focus must land on something, never nowhere. (Tasks 3 to 6)
5. **The TV is offline.** Library, Updates and Downloads must all open and show what is saved, without waiting for a source. (Tasks 3, 7, 10)

## File map

TV files are under `animeworldtv/src/main/java/com/programmersbox/animeworldtv/`, tests in the same package under `src/test`.

| File | Responsibility |
|---|---|
| `ui/TvComponents.kt`, `ui/TvTextPanel.kt`, `shell/TvRoot.kt` | Message page, typing in a panel, going to a menu page |
| `titles/TitleCard.kt`, `titles/TitleOpener.kt`, `titles/TitleHost.kt`, `titles/TitlePanel.kt`, `titles/AddToListPanel.kt` | A saved title: opening, resuming, its hold menu, its lists. Moved out of `home/` |
| `library/LibraryScreen.kt` | The Library page and its tabs |
| `library/{FavoritesTab,ListsTab,ListScreen,HistoryTab,SavedTab}.kt`, `library/UndoRow.kt` | One tab or page each |
| `details/DetailsPanels.kt`, `details/NotePanel.kt`, `details/MoodPanel.kt` | New actions in Details |
| `updates/{UpdatesScreen,UpdateErrorsScreen,OverviewScreen}.kt` | Updates |
| `downloads/EpisodeFiles.kt`, `downloads/DownloadsViewModel.kt`, `downloads/DownloadsScreen.kt` | Drives and saved files; the page |
| `animeworld/shared/src/androidMain/.../downloads/{EpisodeDownloadWorker,EpisodeDownloadRequests}.kt` | Saving without the storage permission; building a request |

**TV tests** below means `./gradlew :animeworldtv:testNoFirebaseDebugUnitTest`.

---

### Task 1: Clean up what plan 2 left

**Files:**
- Modify: `ui/TvComponents.kt`, `shell/{TvRoot,TvNavGraph}.kt`, `home/HomeScreen.kt`, `browse/BrowseScreen.kt`, `search/SearchScreen.kt`
- Modify: `animeworld/shared/src/commonMain/kotlin/com/programmersbox/anime/shared/EpisodeOrder.kt`
- Test: `animeworld/shared/src/commonTest/.../EpisodeOrderTest.kt`, `shell/TvRootTest.kt`

**Interfaces — Produces:**

```kotlin
/** [TvMessage] in the middle of a page beside the menu. */
@Composable fun TvPageMessage(title: String, text: String?, button: @Composable () -> Unit)
/** Goes back to [key] if it is on the stack, or else opens it as a menu page. */
fun Navigation3Actions.goToMenuPage(key: NavKey)
```

- [ ] **Step 1: Write the failing rule tests.** Dub episodes `d0, d1`, then Sub `s0, s1`, by `CHAPTER_GROUP`.

```kotlin
assertEquals("d0", resumeTarget(eps, setOf("d0", "d1")) { 0 }!!.episode.url)   // the dubbed ones are done: start over
assertEquals("s1", resumeTarget(eps, setOf("d0", "s0")) { 0 }!!.episode.url)
assertEquals("s0", resumeTarget(eps, setOf("s1")) { 0 }!!.episode.url)
```

- [ ] **Step 2: Write the failing shell test** `browse_goes_back_to_an_open_search`: with Search below Browse on the stack, Browse's Search chip returns to it and the stack holds it once.
- [ ] **Step 3: Run** `./gradlew :animeworld:shared:jvmTest --tests "*EpisodeOrderTest"`. Expected: the first and third assertions FAIL.
- [ ] **Step 4: Implement.** `resumeTarget` moves on within the group of the furthest episode, and starts that group over at its end. `TvShell.choose` and Browse's chip both use `goToMenuPage`. Home, Search and Browse use `TvPageMessage`; their texts stay as they are.
- [ ] **Step 5: Run** the TV tests and `./gradlew :animeworld:shared:jvmTest`. Expected: PASS.
- [ ] **Step 6: Commit.** `refactor(tv): share the message page and the menu's stack rule`

### Task 2: One way to open a saved title

**Files:**
- Create: `titles/{TitleCard,TitleOpener,TitleHost,TitlePanel,AddToListPanel}.kt`, `ui/TvTextPanel.kt`; delete `home/ResumeHost.kt`
- Modify: `home/{HomeViewModel,HomeScreen,Spotlight}.kt`, `browse/BrowseScreen.kt`, `search/{SearchScreen,SearchResults}.kt`, `extensions/RepoLinkPanel.kt`, `GenericAnimeTv.kt`
- Test: `titles/{TitleOpenerTest,AddToListPanelTest}.kt`, `ui/TvTextPanelTest.kt`, `home/{HomeViewModelTest,HomeScreenTest}.kt`

**Interfaces — Produces:**

```kotlin
/** `HomeCard`, renamed. Its fields stay. */
data class TitleCard(…)

/** What `HomeViewModel` had: finding the source, resuming, opening. One per page, in its view model's scope. */
class TitleOpener(sourceRepository: SourceRepository, favoritesRepository: FavoritesRepository, scope: CoroutineScope) {
    val state: ResumeState?
    val favorites: StateFlow<Set<String>>
    fun open(card: TitleCard, show: (KmpItemModel) -> Unit)
    fun resume(card: TitleCard, play: suspend (KmpChapterModel, KmpInfoModel) -> Unit)
    fun cancel()
    fun setFavorite(card: TitleCard, favorite: Boolean)
}
class TitlesViewModel(…) : ViewModel() { val opener: TitleOpener }     // for pages without their own

class TitleActions(val open: (TitleCard) -> Unit, val resume: (TitleCard) -> Unit, val cancel: () -> Unit,
                   val setFavorite: (TitleCard, Boolean) -> Unit, val getExtensions: () -> Unit)
@Composable fun rememberTitleActions(opener: TitleOpener): TitleActions
@Composable internal fun TitleHost(state: ResumeState?, actions: TitleActions)       // was ResumeHost

/** Resume episode, Details, the favorite row, Add to list, then [extra]. */
@Composable internal fun TitlePanel(card: TitleCard?, favorite: Boolean, actions: TitleActions, onAddToList: () -> Unit,
                                    extra: List<TvPanelItem>, onDismiss: () -> Unit)
@Composable internal fun AddToListPanel(card: TitleCard?, onDismiss: () -> Unit)

/** One text field with a button. [onDone] returns what is wrong with the text, or null to close. */
@Composable fun TvTextPanel(visible: Boolean, title: String, subtitle: String?, initial: String, button: String,
                            singleLine: Boolean, keyboard: KeyboardType, onDone: suspend (String) -> String?, onDismiss: () -> Unit)
```

- [ ] **Step 1: Move the code.** The `resume_*`, `cancelling_*` and `open` tests of `HomeViewModelTest` move to `TitleOpenerTest` with it. Nothing on Home changes. Run the TV tests. Expected: PASS.
- [ ] **Step 2: Write the failing tests.**

| Test | Asserts |
|---|---|
| `lists_show_a_check` | a row per list with its count; a check on those that have the title; OK adds or removes it and the panel stays open |
| `locked_lists_are_not_offered` | `useBiometric = true`: no row |
| `a_new_list_gets_the_title` | "New list", a name, Create: the list exists with this title in it; a blank name says "Type a name first." |
| `every_cover_has_add_to_list` | in the hold menus of Home, Browse and Search |
| `text_panel_keys` | the field has focus; OK opens the keyboard; Down goes to the button; Back closes the keyboard first and then the panel; the text survives a failed `onDone` |

- [ ] **Step 3: Run the TV tests.** Expected: FAIL to compile.
- [ ] **Step 4: Implement.** `TvTextPanel` is `RepoLinkPanel`'s field and key handling; `RepoLinkPanel` then uses it. Lists change through `ListRepository`, so sync sees it.
- [ ] **Step 5: Run the TV tests.** Expected: PASS.
- [ ] **Step 6: Commit.** `feat(tv): add titles to lists from any cover`

### Task 3: Library with Favorites

**Files:**
- Create: `library/{LibraryScreen,FavoritesTab}.kt`; modify `shell/{SideMenu,TvNavGraph}.kt`
- Test: `library/{LibraryScreenTest,FavoritesTabTest}.kt`, `TvKoinTest.kt`

**Interfaces:**
- Consumes: Task 2; `FavoriteViewModel` (`sections`, `sort`, `quickFilters`, `sourceCounts`, `moodCounts`, `searchText`, `resetFilters`).
- Produces: `TvDestination.Library(Screen.FavoriteScreen, "Library")` after Browse; `enum class LibraryTab { Favorites, Lists, History, Saved }`; a saveable current tab; tab labels "Favorites", "Lists", "History", "Bookmarks and notes".

- [ ] **Step 1: Write the failing tests.**

| Test | Asserts |
|---|---|
| `the_tab_has_focus_first` | the current tab's chip; Down goes into the tab; Up from its first row returns to that chip |
| `tabs_are_remembered` | open Details from the second tab and go back: same tab, same item |
| `favorites_grid` | seven columns; the count reads "42 titles"; OK opens Details; hold opens `TitlePanel` |
| `a_title_from_two_sources` | one cover; OK opens a panel "Choose a source" |
| `sort_and_filter` | Sort offers Title, Episodes, Date added. Filter's panel lists quick filters, sources and moods with counts, stays open, and has "Clear filters" when any is on; the chip shows how many are on |
| `search_favorites` | the text panel filters as in the phone app; the chip then shows the query, and OK on it with a query offers Change and Clear |
| `nothing_matches` | "Clear filters" has focus |
| `no_favorites_yet` | "No favorites yet" with "Browse titles" |
| `removing_the_last_favorite_keeps_focus` | focus goes to the message's button |
| `it_opens_offline` | no source has loaded: the covers show, and OK shows `ResumeState.Loading` with Cancel |

- [ ] **Step 2: Run the TV tests.** Expected: FAIL to compile.
- [ ] **Step 3: Implement.** Section headers are left out while sorting by title, because the grid is one block in the mockup; search keeps the order of its matches. Only the current tab is composed.
- [ ] **Step 4: Run the TV tests.** Expected: PASS.
- [ ] **Step 5: Commit.** `feat(tv): add Library with Favorites`

### Task 4: Lists

**Files:**
- Create: `library/{ListsTab,ListScreen}.kt`; modify `library/LibraryScreen.kt`, `home/HomeScreen.kt`, `shell/TvNavGraph.kt`
- Test: `library/{ListsTabTest,ListScreenTest}.kt`

**Interfaces:**
- Consumes: `OtakuListViewModel.customLists`, `OtakuCustomListViewModel` (`items`, `sort`, `removeItems`, `updateDetails`, `deleteAll`, `listMoods`, `toggleMood`), `TvTextPanel`, `TitlePanel`.
- Produces: `navigation<Screen.CustomListScreen.CustomListItem> { ListScreen(…) }`.

- [ ] **Step 1: Write the failing tests.**

| Test | Asserts |
|---|---|
| `lists_are_cards` | three columns, up to three stacked covers of the list's own titles, "12 titles"; the last card is "New list" |
| `locked_lists_are_not_shown` | no card, and no hint that one exists |
| `a_list_shows_all_of_its_titles` | more than 20; hold offers "Remove from this list" |
| `list_actions` | Rename, Sort (Recently added, Title, Source), Moods, Delete list. Delete asks once more, with Cancel focused |
| `a_list_that_gets_locked_closes` | it becomes locked, or is deleted, while open: back to Library. A `CustomListItem` key for a locked list never shows its content |
| `home_rows_lead_to_the_list` | the last card of a list's row on Home is "Show all" when the list has more than 20 titles |

- [ ] **Step 2: Run the TV tests.** Expected: FAIL to compile. **Step 3: Implement.** Rerun: PASS.
- [ ] **Step 4: Commit.** `feat(tv): add lists`

### Task 5: History

**Files:**
- Create: `library/{HistoryTab,UndoRow}.kt`; modify `library/LibraryScreen.kt`
- Test: `library/HistoryTabTest.kt`

**Interfaces:**
- Consumes: `HistoryViewModel` (`groups`, `removeWithUndo`, `undoRemoval`, `commitRemoval`, `clearAll`, `updateSourceFilter`), `HistoryDao.getContinueWatching()`.
- Produces:

```kotlin
/** Keeps a removed row's place in a list as an Undo row for [UNDO_MILLIS]. */
const val UNDO_MILLIS = 8_000L
@Stable class Removals<T, B>(remove: (T) -> B?, undo: (B) -> Unit, commit: (B) -> Unit, scope: CoroutineScope)
```

- [ ] **Step 1: Write the failing tests.**

| Test | Asserts |
|---|---|
| `rows_are_grouped_by_day` | Today, Yesterday, This week, then months; a row has the cover, the title and the time |
| `a_started_show_resumes` | it is in Continue watching: the row reads "Part 3, 14 min left", and OK resumes that episode |
| `other_rows_open_details` | OK opens Details |
| `removing_offers_undo` | hold, "Remove from history": the row reads "Removed. Press OK to undo" and keeps focus; OK brings it back; after 8 s it is gone, also from Continue watching, and the next row has focus |
| `leaving_finishes_the_removal` | the page closes within 8 s: the row is deleted |
| `clear_all` | asks once more, with Cancel focused |
| `an_empty_history` | "Nothing watched yet" with "Browse titles" |

- [ ] **Step 2: Run the TV tests.** Expected: FAIL to compile. **Step 3: Implement.** Rerun: PASS.
- [ ] **Step 4: Commit.** `feat(tv): add History`

### Task 6: Bookmarks, notes and the rest of Details

**Files:**
- Create: `library/SavedTab.kt`, `details/{NotePanel,MoodPanel}.kt`; modify `details/{DetailsScreen,DetailsPanels,EpisodeList}.kt`, `library/LibraryScreen.kt`
- Test: `library/SavedTabTest.kt`, `details/DetailsScreenTest.kt`

**Interfaces:**
- Consumes: `BookmarkChaptersViewModel`, `AllNotesViewModel`, `DetailsNotesViewModel(itemUrl, itemTitle)`, `DetailsViewModel` (`moods`, `toggleBookmark`, `bookmarkedChapterUrls`, `toggleNotify`, `dbModel`, `translateDescription`), `TranslationModelHandler.isAvailable`, `AddToListPanel`.
- Produces: `DetailsUi` gets `bookmarks: Set<String>`, `note: String?`, `updatesOff: Boolean?` (null when it isn't a favorite) and `canTranslate: Boolean`.

- [ ] **Step 1: Write the failing tests.**

| Test | Asserts |
|---|---|
| `details_buttons` | second row of icon buttons: Add to list, Find in other sources, Notes, Translate, More, each with a content description. Translate only when `isAvailable` and there is a description |
| `find_in_other_sources` | opens Search with this title already searched; Back returns to the button |
| `a_note_is_written_here` | the Notes panel shows the note; Edit opens the text panel; saving blank text deletes it; Details shows one line of the note |
| `moods` | in More, only for favorites: a checked row per mood, own moods, and "New mood" |
| `hide_from_updates` | in More, only for favorites; the row names the other state afterwards |
| `bookmark_an_episode` | in the hold menu, "Bookmark" or "Remove bookmark"; the row shows a bookmark icon |
| `saved_tab` | bookmarks left, notes right; OK on a bookmark opens its Details with that episode focused; OK on a note opens the whole note with Edit, Details and Delete |
| `a_note_without_a_known_title` | its show is in no favorite, list or history: the note opens, without a Details button |
| `an_empty_column` | says so and can't take focus; with both empty the tab's chip keeps focus |

- [ ] **Step 2: Run the TV tests.** Expected: FAIL to compile.
- [ ] **Step 3: Implement.** A note holds only its item's URL and title, so cover and source come from the favorites, history or lists with that URL. The episode to focus travels in the TV's own field beside the Details key, not in the shared `Screen.DetailsScreen.Details`.
- [ ] **Step 4: Run the TV tests.** Expected: PASS.
- [ ] **Step 5: Commit.** `feat(tv): add bookmarks, notes and moods`

### Task 7: Updates and their errors

**Files:**
- Create: `updates/{UpdatesScreen,UpdateErrorsScreen}.kt`; modify `shell/{SideMenu,TvNavGraph}.kt`
- Test: `updates/{UpdatesScreenTest,UpdateErrorsScreenTest}.kt`

**Interfaces:**
- Consumes: `NotificationScreenViewModel` (`dayBuckets`, `deleteWithUndo`, `undoDeletion`, `commitDeletion`, `deleteAllNotifications`), `WorkRepository` (`checkManually`, `manualCheck`, `allWorkCheck`), `UpdateCheckReportStore.report`, `UpdateCheckErrorsViewModel` (`report`, `groups`, `retryFailed`, `messages`), `Removals`.
- Produces: `TvDestination.Updates(Screen.NotificationScreen, "Updates")` after Library; `navigation<Screen.UpdateCheckErrors>`.

- [ ] **Step 1: Write the failing tests.**

| Test | Asserts |
|---|---|
| `check_now_has_focus` | and starts one check, off the main thread; while a check runs it reads "Checking 12 of 42" and a second press starts nothing |
| `the_timeline` | Today, Yesterday, This week, Older; a row has the cover, the title and `summaryText`; OK opens Details |
| `removing_offers_undo` | as in History; "Remove all" asks once more |
| `the_errors_button` | "2 errors" only when the last report `hasProblems` |
| `errors_page` | "38 of 42 favorites were checked", a row per source with its reason and number of titles; OK lists the titles with their messages; "Retry" has focus and says when a check is already running |
| `a_retry_that_fixes_everything` | the page says "Everything was checked" with "Go back" |
| `nothing_new` | the text differs with no favorites ("Add favorites to see their new episodes here") and with none new |
| `it_opens_offline` | the saved rows show |

- [ ] **Step 2: Run the TV tests.** Expected: FAIL to compile. **Step 3: Implement.** Rerun: PASS.
- [ ] **Step 4: Commit.** `feat(tv): add Updates`

### Task 8: Daily overview

**Files:**
- Create: `updates/OverviewScreen.kt`; modify `updates/UpdatesScreen.kt`, `shell/TvNavGraph.kt`
- Test: `updates/OverviewScreenTest.kt`

**Interfaces:**
- Consumes: `DailyOverviewViewModel.uiState`, `DailyFacts` (`readCount`, `readsByHour`, `lastRead`, `updates`, `isQuiet`), `TitleOpener`.
- Produces: `navigation<Screen.DailyOverview>(metadata = FullScreenMetadata)`; `fun hourRange(readsByHour: List<Int>): IntRange`; a "Yesterday" button on Updates.

- [ ] **Step 1: Write the failing tests.** `hourRange`: episodes at 19, 20 and 22 give `18..23`; only at 0 gives `0..5`; at 1 and 23 gives `0..23`; it is always at least six hours long and inside the day.

| Test | Asserts |
|---|---|
| `yesterday` | "Yesterday you watched 4 episodes", the summary text, and a bar per hour with its count; the tallest is in the accent color |
| `keep_going` | has focus and resumes the show watched last, or opens its Details when it isn't in Continue watching |
| `a_quiet_day` | `readCount` is 0, also when there were updates: "Nothing watched yesterday", no graph, and "Go back" has focus; the updates still show |
| `the_text_arrives_later` | facts show first, and focus doesn't move when the summary comes |

- [ ] **Step 2: Run the TV tests.** Expected: FAIL to compile.
- [ ] **Step 3: Implement.** `needsSetup` isn't shown, because the TV has no AI setting yet. Bars grow once over 450 ms, drawn from one `Animatable`.
- [ ] **Step 4: Run the TV tests.** Expected: PASS.
- [ ] **Step 5: Commit.** `feat(tv): add the daily overview`

### Task 9: Saving episodes on the TV

**Files:**
- Create: `animeworld/shared/src/androidMain/.../downloads/EpisodeDownloadRequests.kt`, `downloads/EpisodeFiles.kt`
- Modify: `animeworld/shared/src/androidMain/.../downloads/EpisodeDownloadWorker.kt`, `animeworld/src/main/java/com/programmersbox/animeworld/GenericAnime.kt`, `datastore/src/commonMain/.../DataStoreHandling.kt`, `GenericAnimeTv.kt`, `player/LoadingHost.kt`
- Test: `animeworld/shared/src/androidHostTest/.../downloads/{EpisodeDownloadRequestsTest,StorageAccessTest}.kt`, `downloads/{EpisodeFilesTest,StartDownloadTest}.kt`, `player/{LoadingHostTest,TvPlayerViewModelTest}.kt`

**Interfaces — Produces:**

```kotlin
// animeworld:shared, taken out of GenericAnime.enqueueResolved, which then uses it
fun episodeDownloadRequest(storage: KmpStorage, episode: KmpChapterModel, show: KmpInfoModel, folder: String): EpisodeDownloadRequest
/** False for a folder that belongs to this app on any drive. */
fun needsStorageAccess(context: Context, folder: String): Boolean

// TV
/** @param id the volume's UUID, or "" for the TV's own storage */
data class DownloadDrive(val id: String, val name: String, val folder: File, val freeBytes: Long, val totalBytes: Long)
data class SavedEpisode(val file: File, val show: String, val episode: String?, val sidecar: DownloadSidecar?,
                        val sizeBytes: Long, val savedAt: Long, val driveId: String)
class EpisodeFiles(context: Context) {
    fun drives(): List<DownloadDrive>                 // the TV's own storage first
    fun observe(): Flow<List<SavedEpisode>>           // newest first
    fun refresh()
    suspend fun delete(episodes: List<SavedEpisode>)  // with subtitles, sidecar and saved position
}
fun SavedEpisode.toVideoScreen(): VideoScreen
// DataStoreHandling
val tvDownloadDrive = DataStoreHandler(key = stringPreferencesKey("tvDownloadDrive"), defaultValue = "")
```

- [ ] **Step 1: Write the failing shared tests.** `needsStorageAccess` is false for each of `getExternalFilesDirs(null)`, for `filesDir` and for folders in them; true for `/storage/emulated/0/Movies` and for a folder whose name only starts with the app's folder name. The worker runs without the permission for an own folder, and still fails with today's two messages for a public one. `episodeDownloadRequest` gives the URL, headers, title and sidecar that `GenericAnime` builds today.
- [ ] **Step 2: Write the failing TV tests.**

| Test | Asserts |
|---|---|
| `drives` | one per folder of `getExternalFilesDirs(null)`; null entries and unmounted ones are skipped; episodes go into its `Episodes` folder |
| `saved_episodes` | `.part` files, subtitles and sidecars aren't listed; an episode without a sidecar is |
| `odd_names_play` | `Show #1 100% - Episode 5?` and a Japanese name: `toVideoScreen().showPath` leads `PlaybackSession` to the same file, its subtitles and its sidecar |
| `deleting_removes_everything` | the video, its subtitles, the sidecar and its saved position; a neighbor `Episode 12.5` stays when `Episode 12` goes |
| `a_drive_that_disappears` | its rows go, others stay, and `delete` on a file that is gone doesn't throw |
| `it_does_not_start` | the chosen drive is missing: "The USB drive isn't connected"; under 500 MB free: "Not enough space". The source isn't asked in either case |
| `choosing_a_server` | a download with two streams opens the server panel titled "Download <episode>"; one stream starts at once, and the page under it stays usable; a failure is a banner |
| `playing_a_file_forgets_the_last_stream` | after a stream, a saved episode plays its own file, and its title comes from the file |

- [ ] **Step 3: Run** `./gradlew :animeworld:shared:testAndroidHostTest` and the TV tests. Expected: FAIL to compile.
- [ ] **Step 4: Implement.** `showPath` is `Uri.fromFile(file).toString()`, which `OfflineSubtitles.resolveVideoFile` already understands. `StorageHolder` is cleared before a file plays. `observe()` reads the folders again after `refresh()`, on `ACTION_MEDIA_MOUNTED`, `ACTION_MEDIA_EJECT` and `ACTION_MEDIA_REMOVED`, and when the download queue changes. `DownloadSidecarRoots` returns every drive's folder. `LoadingHostState.load` stays limited to Play; the server panel also accepts Download.
- [ ] **Step 5: Rerun Step 3,** then `./gradlew :animeworld:assembleNoFirebaseDebug :animeworld:shared:jvmTest`. Expected: PASS and BUILD SUCCESSFUL.
- [ ] **Step 6: Commit.** `feat(tv): save episodes on the TV`

### Task 10: The Downloads page

**Files:**
- Create: `downloads/{DownloadsViewModel,DownloadsScreen}.kt`; modify `shell/{SideMenu,TvNavGraph}.kt`, `GenericAnimeTv.kt`, `details/{DetailsScreen,DetailsPanels,EpisodeList}.kt`
- Test: `downloads/{DownloadsViewModelTest,DownloadsScreenTest}.kt`, `details/DetailsScreenTest.kt`, `TvKoinTest.kt`

**Interfaces:**
- Consumes: Task 9; `DownloadQueueSource` (`observe`, `cancel`, `retry`, `remove`), `QueuedDownload.statusLabel()`, `formatBytes`, `FavoritesRepository.getChapters`.
- Produces: `@Serializable data object TvDownloads : NavKey`; `TvDestination.Downloads(TvDownloads, "Downloads")` after Updates; `GenericAnimeTv.observeChapterDownloadStates`, which joins the loader, the queue and the saved files; `DetailsActions` gets `download`, `cancelDownload`, `playDownload` and `deleteDownload`.

- [ ] **Step 1: Write the failing tests.**

| Test | Asserts |
|---|---|
| `the_page` | "6.8 GB free of 8 GB on this TV" with a bar; the queue left, saved episodes right; and "Deleting the app also deletes these episodes." |
| `queue_rows` | running with a bar and `statusLabel()`, waiting, failed with its reason. OK opens Cancel, or Retry and Remove |
| `a_saved_episode_plays` | OK plays the file without asking any source; hold has Play, Details and Delete |
| `finishing_keeps_focus` | the focused running download finishes: focus goes to the next row of the queue, or to the saved episode when the queue is empty |
| `free_up_space` | a panel with every saved episode, watched ones first and checked; its first row reads "Delete 3 episodes, 1.2 GB" and changes with the checks; with none checked it does nothing |
| `watched_comes_from_the_database` | an episode counts as watched when its sidecar's URL is watched, because the TV clears the position at the end |
| `save_to` | the drives with their free space, a check on the chosen one; with only one, "No USB drive found. Some TVs don't let apps use them." |
| `nothing_downloaded` | "Hold OK on an episode to download it" with "Open Library" |
| `details_shows_downloads` | the row has a download icon, or its percentage; the hold menu has Download, Cancel download, or Play the download and Delete the download |

- [ ] **Step 2: Run the TV tests.** Expected: FAIL to compile.
- [ ] **Step 3: Implement.** Covers come from favorites or history by the sidecar's `itemUrl`, with the plain cover otherwise. Progress is read while drawing, so a running download recomposes only its own text.
- [ ] **Step 4: Run the TV tests.** Expected: PASS.
- [ ] **Step 5: Commit.** `feat(tv): add Downloads`

### Task 11: Check the whole thing

**Files:** Modify: `CHANGELOG.md` (`[Unreleased]`)

- [ ] **Step 1: Run everything affected.** `./gradlew jvmTest testAndroidHostTest :animeworldtv:testNoFirebaseDebugUnitTest --continue`. Expected: PASS. Report any failure with its output, and check known flaky tests against `origin/develop` before calling them unrelated.
- [ ] **Step 2: Build every app.** `./gradlew :animeworldtv:assembleNoFirebaseDebug :animeworldtv:assembleNoFirebaseRelease :animeworld:assembleNoFirebaseDebug :mangaworld:assembleNoFirebaseDebug :novelworld:assembleNoFirebaseDebug :animeworld:desktop:compileKotlinJvm :mangaworld:desktop:compileKotlinJvm :novelworld:desktop:compileKotlinJvm`, then `CI=true ./gradlew ciModuleGraph --check`. Expected: BUILD SUCCESSFUL and up to date.
- [ ] **Step 3: Ask the user, then check on the TV emulator** with only the remote keys: every Library tab, a new list and note, remove and undo, Check now, the overview, downloading and playing an episode with the network off, free up space. For the USB drive use Android's virtual disk (`adb -s <serial> shell sm set-virtual-disk true`), pull it out during a download, and turn it off again afterwards. Delete only what this check created.
- [ ] **Step 4: Ask the user to check phone AnimeWorld:** download an episode and play it, because its worker and request code changed.
- [ ] **Step 5: Write the changelog entry and commit.** `docs: add TV Library, Updates and Downloads to the changelog`
