# AnimeWorld TV, plan 2 of 5: Home

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** The TV app opens on a Home page that continues what someone was watching, moves on to the next episode by itself, and finds any title across all sources.

**Architecture:** The shared `PlaybackSession` writes a new `ContinueWatching` table, so the phone and TV players both fill it. Next, Previous and Up next share one episode-order rule and ask `EpisodeLoader` for the same stream label again. Home and Search are new TV screens over the existing `RecentViewModel` and `GlobalSearchViewModel`, plus one small TV view model for the saved rows.

**Tech Stack:** Kotlin, Compose, `androidx.tv:tv-material` 1.1.0, Navigation3 with Koin 4.2.2, Room 3, Media3 1.11.1, Robolectric 4.18.1.

**Spec:** `docs/superpowers/specs/2026-12-26-animeworld-tv-design.md` (Screens: Home, Search; Player: Up next, Continue watching). Visual reference: https://claude.ai/artifact/L1T4bzNuDz6nzCEjuPAVCG (Side menu, Spotlight).

## Global Constraints

- No new Gradle module. Build and test with `noFirebase`. minSdk 28.
- TV screens use `androidx.tv.material3`, imported class by class. No `androidx.compose.material3` components on a TV screen.
- Dark only. No blur. Safe area 48 dp left and right, 28 dp top and bottom. Content beside the menu starts at `TvSizes.ContentStart`.
- Cards grow to 1.08 with a white outline. Buttons and rows invert to near-white when focused.
- Every screen sets a first focus. Rows remember the last focused item. Back restores focus to the item that opened the screen.
- Lazy items use `Modifier.animateItem()` and unique keys.
- No screen may assume episode thumbnails or landscape art.
- MangaWorld, NovelWorld, phone AnimeWorld and the desktop apps look and behave exactly as before. The phone only writes the new table.
- No new Supabase tables. Continue watching isn't synced and isn't in the backup yet.
- Ask the user before any emulator or device session, and use `adb -s <serial>`.
- End commit messages with the session's attribution lines. Run `/verify` before commits that contain code.
- After each task, report the remaining time estimate and the clock time.

## Decisions the spec leaves open

These are the author's calls. The user can change any of them while reviewing this plan.

| Decision | Why |
|---|---|
| In videos shorter than 5 minutes, Up next appears in the last 10% instead of the last 30 s | Otherwise it would move on before the 90% watched mark |
| The countdown always runs its full 10 s, over the last picture if the video ends first | Skipping to the end still leaves time to press Stay |
| The countdown stops while the video is paused, a panel is open, or the app is in the background | Nothing should start playing unseen |
| Nothing is written to Continue watching until 10 s have played | Opening the wrong episode shouldn't replace the right one |
| Incognito sources and titles are never written to Continue watching | History already works that way |
| Deleting a title from History, or clearing it, also deletes its Continue watching entry, on the phone too | The phone has no other way to delete it |
| OK on a Continue watching card plays at once; its hold menu has Details and Remove | As in the mockup |
| "Autoplay next episode" sits in the player's Picture and speed panel until plan 5 builds Settings | It must be possible to turn it off now |
| Search starts 600 ms after the last letter, with 2 letters or more | Each search asks every source |

## What waits for a later plan

| Piece | Plan | Why |
|---|---|---|
| Add to list in a cover's menu; all of a list on one page | 3 | Lists get their screens there |
| Typing from the phone; sending Continue watching during setup | 4 | Needs the phone link |
| More than the first page of one source's search results | 5 | Needs its own grid page; Browse covers one source until then |
| Autoplay switch in Settings | 5 | Settings is built there |

## Review Focus

1. **The TV is switched to another input during the countdown.** The next episode must not start in the background. (Task 4)
2. **A saved title's extension was removed, or its site is down.** The card must say so and offer a way on, never crash or load forever. (Task 6)
3. **The remote is held Right across a long row, or into the end of a video.** Covers and gradients for passed titles must not load, and the held key must not press Play now. (Tasks 4, 6)
4. **Results arrive while someone is moving through them.** The focused cover must stay where it is and keep focus. (Task 7)
5. **The same episode URL is listed twice in a show.** Next must go to a different episode, not repeat this one forever. (Task 2)

## File map

TV files are under `animeworldtv/src/main/java/com/programmersbox/animeworldtv/`, tests in the same package under `src/test`.

| File | Responsibility |
|---|---|
| `favoritesdatabase/.../HistoryDatabase.kt` | `ContinueWatching` table, its queries, version 4 |
| `animeworld/shared/src/commonMain/.../EpisodeOrder.kt` | Next and previous episode |
| `animeworld/shared/src/commonMain/.../ContinueWatchingLog.kt` | What to save, and saving it |
| `animeworld/shared/src/androidMain/.../videoplayer/PlaybackSession.kt` | When to save it |
| `animeworld/shared/src/commonMain/.../episodeload/EpisodeLoader.kt` | Remembers and reuses the stream label |
| `player/UpNext.kt` | Up next rules and card |
| `home/HomeViewModel.kt`, `home/HomeScreen.kt`, `home/Spotlight.kt`, `home/ResumeHost.kt` | Home |
| `search/SearchScreen.kt`, `search/SearchKeyboard.kt`, `search/SearchResults.kt` | Search |
| `shell/SideMenu.kt`, `shell/TvRoot.kt`, `shell/TvNavGraph.kt` | New menu entries; Home becomes the start page |

**TV tests** below means `./gradlew :animeworldtv:testNoFirebaseDebugUnitTest`.

---

### Task 1: The Continue watching table

**Files:**
- Modify: `favoritesdatabase/src/commonMain/kotlin/com/programmersbox/favoritesdatabase/HistoryDatabase.kt`
- Modify: `kmpuiviews/shell/src/commonMain/kotlin/com/programmersbox/kmpuiviews/presentation/history/HistoryViewModel.kt` (`clearAll`, `delete`, `onCleared`)
- Create: `favoritesdatabase/schemas/com.programmersbox.favoritesdatabase.HistoryDatabase/4.json` (generated)
- Test: `favoritesdatabase/src/jvmTest/kotlin/com/programmersbox/favoritesdatabase/{HistoryDaoTest,HistoryDatabaseMigration3To4Test}.kt`, `kmpuiviews/shell/src/jvmTest/.../history/HistoryViewModelTest.kt`

**Interfaces — Produces:**

```kotlin
@Entity(tableName = "ContinueWatching")
data class ContinueWatching(
    @PrimaryKey val itemUrl: String, val source: String, val title: String, val imageUrl: String,
    val episodeUrl: String, val episodeName: String, val positionMs: Long, val durationMs: Long, val time: Long,
)
// In HistoryDao, so nothing has to be wired up anew
fun getContinueWatching(): Flow<List<ContinueWatching>>          // newest first
suspend fun saveContinueWatching(row: ContinueWatching)          // replaces the show's row
suspend fun deleteContinueWatching(itemUrl: String)
suspend fun deleteAllContinueWatching()
```

`source` is the `serviceName`. `durationMs` is 0 while unknown.

- [ ] **Step 1: Write the failing tests.** `one_row_per_show`: saving episode 1, then episode 2 of the same `itemUrl` leaves one row with episode 2. `newest_first`: rows with times 1, 3, 2 come back as 3, 2, 1. Migration, in the style of `ListDatabaseMigration13To14Test`: a version 3 file with one `History` and one `RecentlyViewed` row opens at version 4 with both rows intact and `getContinueWatching()` empty. `HistoryViewModelTest`: `clearAll()` empties the table; a committed removal deletes the row with the same URL and keeps the others; an undone removal keeps it.
- [ ] **Step 2: Run** `./gradlew :favoritesdatabase:jvmTest --tests "*History*" :kmpuiviews:shell:jvmTest --tests "*HistoryViewModelTest"`. Expected: FAIL to compile.
- [ ] **Step 3: Implement** with version 4 and `AutoMigration(from = 3, to = 4)`, which is enough for a new table. No Supabase columns.
- [ ] **Step 4: Rerun Step 2,** then `./gradlew :favoritesdatabase:jvmTest :favoritesdatabase:supabase-integration:jvmTest`. Expected: PASS, and `4.json` exists.
- [ ] **Step 5: Commit.** `feat: add a Continue watching table`

### Task 2: Both players fill it

**Files:**
- Modify: `animeworld/shared/src/commonMain/kotlin/com/programmersbox/anime/shared/EpisodeOrder.kt`
- Create: `animeworld/shared/src/commonMain/kotlin/com/programmersbox/anime/shared/ContinueWatchingLog.kt`
- Modify: `animeworld/shared/src/androidMain/.../videoplayer/{PlaybackSession,VideoViewModel,VideoPlayerCompose.android}.kt`, `animeworld/src/main/java/com/programmersbox/animeworld/GenericAnime.kt`, `GenericAnimeTv.kt`, `player/TvPlayerViewModel.kt`
- Test: `animeworld/shared/src/commonTest/.../{EpisodeOrderTest,ContinueWatchingLogTest}.kt`, `animeworldtv/src/test/.../player/PlaybackSessionTest.kt`

**Interfaces:**
- Consumes: Task 1; `NowPlaying(show, episode)`; `FavoritesRepository.isIncognito`.
- Produces:

```kotlin
/** Null when [url] is the newest episode or isn't in the show. */
fun KmpInfoModel.nextEpisode(url: String): KmpChapterModel?
fun KmpInfoModel.previousEpisode(url: String): KmpChapterModel?

sealed interface ContinueChange {
    data class Save(val row: ContinueWatching) : ContinueChange
    data class Remove(val itemUrl: String) : ContinueChange
}
/** Null when there is nothing to save, because the length is unknown. */
fun continueChange(playing: NowPlaying, positionMs: Long, durationMs: Long, nowMs: Long): ContinueChange?

class ContinueWatchingLog(historyDao: HistoryDao, favoritesRepository: FavoritesRepository) {
    /** Saved in the order of the calls, also after the player is gone. */
    fun save(playing: NowPlaying, positionMs: Long, durationMs: Long)
}
```

`PlaybackSession` gets two more constructor parameters: `nowPlaying: NowPlaying?` and `continueWatching: ContinueWatchingLog`.

- [ ] **Step 1: Write the failing rule tests.** Episodes `e0..e4`, oldest first.

```kotlin
assertEquals("e3", show.nextEpisode("e2")?.url)
assertEquals("e1", show.previousEpisode("e2")?.url)
assertNull(show.nextEpisode("e4")); assertNull(show.previousEpisode("e0")); assertNull(show.nextEpisode("gone"))
assertEquals("e2", showOf("e0", "e1", "e1", "e2").nextEpisode("e1")?.url)       // listed twice
assertEquals("e0", showOf("e0", "e1", "e1", "e2").previousEpisode("e1")?.url)

// 89%: this episode. 90%: the next one from its start. 90% of the last one: gone.
continueChange(playing("e2"), 890, 1_000, now)   // Save: e2, position 890, duration 1000
continueChange(playing("e2"), 900, 1_000, now)   // Save: e3, position 0, duration 0
continueChange(playing("e4"), 900, 1_000, now)   // Remove
continueChange(playing("e2"), 500, -1, now)      // null
```

`ContinueWatchingLog`: an incognito source and an incognito title save nothing; a Save followed at once by a Remove leaves no row.

- [ ] **Step 2: Run** `./gradlew :animeworld:shared:jvmTest --tests "*EpisodeOrderTest" --tests "*ContinueWatchingLogTest"`. Expected: FAIL to compile. Implement. Rerun: PASS.
- [ ] **Step 3: Write the failing `PlaybackSessionTest` cases,** with progress reported every 500 ms as both players do.

| Test | Asserts |
|---|---|
| `nothing_is_saved_in_the_first_ten_seconds` | the position moved 9 s, then `savePosition`: no row |
| `it_is_saved_every_ten_seconds` | 60 s of playing makes at most 6 writes |
| `pausing_saves_it` | the position moved 12 s and then stands still for two reports: the row has that position |
| `leaving_saves_it` | the position moved 14 s, then `savePosition`: the row has that position |
| `a_download_or_a_link_alone_saves_nothing` | `downloadOrStream = true`, and `nowPlaying = null` |
| `a_live_stream_saves_nothing` | a player whose item is live |

- [ ] **Step 4: Run the TV tests.** Expected: FAIL to compile.
- [ ] **Step 5: Implement in `PlaybackSession`,** inside `onPlaybackProgress` and `savePosition`, so when and how the player screens report stays as it is. `nowPlaying` counts only when its episode URL equals the `VideoScreen`'s `episodeUrl`. `ContinueWatchingLog` is a `singleOf` in both apps' modules; `VideoPlayerCompose.android.kt` injects it for `VideoViewModel`.
- [ ] **Step 6: Run** the TV tests, `./gradlew :animeworld:shared:jvmTest :animeworld:shared:testAndroidHostTest :animeworld:assembleNoFirebaseDebug :animeworld:desktop:compileKotlinJvm`. Expected: PASS and BUILD SUCCESSFUL.
- [ ] **Step 7: Commit.** `feat: remember what to continue watching`

### Task 3: Next and Previous

**Files:**
- Modify: `animeworld/shared/src/commonMain/.../episodeload/EpisodeLoader.kt`, `.../GenericSharedAnime.kt`, `GenericAnimeTv.kt`, `player/{PlayerKeys,PlayerBars,PlayerScreen}.kt`, `shell/TvNavGraph.kt`
- Test: `animeworld/shared/src/commonTest/kotlin/com/programmersbox/anime/shared/episodeload/EpisodeLoaderTest.kt`, `player/{PlayerKeysTest,PlayerScreenTest,PlayerPageTest}.kt`

**Interfaces:**
- Consumes: `nextEpisode`, `previousEpisode` (Task 2); `TvPlayerViewModel.prepareToSwitch()`.
- Produces:

```kotlin
class EpisodeLoader {
    /** Source and quality of the stream that was last handed to the player, such as "Vidwave 1080p". */
    val playedLabel: String?
    /** [preferredLabel] picks the stream with that label. Without one, or with no match, the user chooses as before. */
    suspend fun load(action, model, infoModel, onResolved, onDownloadFailed, preferredLabel: String? = null)
}
/** Plays [episode] from the same server as the one before it, if it is offered. */
suspend fun GenericAnimeTv.playFromSameServer(episode: KmpChapterModel, show: KmpInfoModel, navController: NavigationActions)
enum class PlayerAction { …, Next, Previous }
```

- [ ] **Step 1: Write the failing loader tests.** Two streams, `preferredLabel` matches the second: it resolves without `ChooseSource`. No match: `ChooseSource`. Two streams with that label: the first. The preferred stream fails to resolve: `Failed` with `canPickOther = true`. `playedLabel` is set for a picked stream and for a single one, and a cancelled load leaves it as it was.
- [ ] **Step 2: Write the failing player tests.** `Key.MediaNext` and `Key.MediaPrevious` give `Next` and `Previous` with the bars shown or hidden. The bars show Previous right of Episodes, and Next left of Subtitles, as in the mockup. The first episode has no Previous button and the last has no Next button; their media keys then do nothing. Next calls `prepareToSwitch`, then loads the next episode, in that order. While a cancelled load still blocks the loader, Next leaves the video playing and shows the existing banner.
- [ ] **Step 3: Run** the TV tests and `./gradlew :animeworld:shared:jvmTest`. Expected: FAIL to compile.
- [ ] **Step 4: Implement.** The label is the one `ChooseSource` already builds from `source` and `quality`; make that a function instead of building it twice. `PlayerScreen`'s existing `onSwitch` becomes the one way to change episodes. The Episodes panel and Server keep asking for a server as they do now.
- [ ] **Step 5: Rerun Step 3.** Expected: PASS.
- [ ] **Step 6: Commit.** `feat(tv): add Next and Previous`

### Task 4: Up next

**Files:**
- Create: `player/UpNext.kt`; modify `player/{PlayerScreen,PlayerPanels,TvPlayerViewModel}.kt`, `datastore/src/commonMain/kotlin/com/programmersbox/datastore/DataStoreHandling.kt`
- Test: `player/{UpNextTest,PlayerPageTest,PlayerPanelsTest}.kt`

**Interfaces:**
- Consumes: Task 3.
- Produces:

```kotlin
const val COUNTDOWN_MILLIS = 10_000
/** The last 30 seconds, or the last tenth of a video shorter than 5 minutes. */
fun upNextWindowMs(durationMs: Long): Long
fun isUpNext(positionMs: Long, durationMs: Long): Boolean
@Composable internal fun BoxScope.UpNextCard(episode: String?, running: Boolean, onPlay: () -> Unit, onStay: () -> Unit)
// DataStoreHandling
val autoplayNextEpisode = DataStoreHandler(key = booleanPreferencesKey("autoplayNextEpisode"), defaultValue = true)
```

- [ ] **Step 1: Write the failing rule tests.**

```kotlin
assertEquals(30_000, upNextWindowMs(24 * 60_000))
assertEquals(30_000, upNextWindowMs(300_000))
assertEquals(12_000, upNextWindowMs(120_000))
assertTrue(isUpNext(570_000, 600_000)); assertFalse(isUpNext(569_999, 600_000))
assertFalse(isUpNext(50_000, 0)); assertFalse(isUpNext(50_000, C.TIME_UNSET))
```

- [ ] **Step 2: Write the failing player tests** with the test clock and `TestPlayer`.

| Test | Asserts |
|---|---|
| `it_plays_the_next_episode_after_ten_seconds` | 30 s left: card names the next episode, "Play now" has focus; after 10 s the next episode loads once |
| `stay_cancels_for_this_episode` | Stay, and Back, close the card; seeking back and into the last 30 s again doesn't bring it back; at the end the page closes as before |
| `play_now_does_not_wait` | OK on "Play now" loads the next episode at once, and only once if pressed twice |
| `seeking_back_starts_over` | leaving the last 30 s hides the card; coming back shows 10 again |
| `the_countdown_waits` | paused, with a panel open, or with the lifecycle below STARTED, 60 s pass and nothing loads; it goes on afterwards |
| `the_end_does_not_cut_it_short` | the video ends 3 s into the countdown: the page stays open and the next episode loads after the other 7 s |
| `a_held_key_does_not_press_it` | Right is held as the card appears: focus and the card wait for the release; an OK in its first 500 ms does nothing |
| `no_card` | with no next episode, a live stream, or autoplay off |
| `the_finished_episode_starts_over` | after moving on, the old episode's saved position is 0 |

- [ ] **Step 3: Run the TV tests.** Expected: FAIL to compile.
- [ ] **Step 4: Implement.** The card is 360 dp wide, 48 dp from the right and 36 dp from the bottom, color `#201E28`, 20 dp corners: a 72 dp ring with the seconds in it, "Up next", the episode name, "Play now" and "Stay". It slides up over 450 ms; the ring is one linear `Animatable`, read while drawing. The bars hide when it appears. While it shows, arrows and OK belong to it, as they do to a panel; media keys keep working. Subtitles end left of it. A load that is cancelled or fails returns to the stopped video without a second countdown.
- [ ] **Step 5: Add "Autoplay next episode"** to the Picture and speed panel as a row with On or Off. It applies at once and the panel stays open. Test: turning it off during an open panel means no card after closing it.
- [ ] **Step 6: Run the TV tests.** Expected: PASS.
- [ ] **Step 7: Commit.** `feat(tv): play the next episode by itself`

### Task 5: What Home shows

**Files:**
- Create: `home/HomeViewModel.kt`; modify `GenericAnimeTv.kt` (`tvAppModule`)
- Test: `home/HomeViewModelTest.kt`

**Interfaces:**
- Consumes: Task 1; `ItemDao.getAllNotificationsFlow()`, `ListRepository.getAllLists()`, `FavoritesRepository`, `SourceRepository`.
- Produces:

```kotlin
/** One card. [source] is null when its extension isn't installed. */
data class HomeCard(val key: String, val title: String, val description: String, val url: String, val imageUrl: String,
                    val sourceName: String, val source: KmpApiService?, val headers: Map<String, Any> = emptyMap(),
                    val resume: ContinueWatching? = null)
data class HomeRow(val key: String, val title: String, val cards: List<HomeCard>)

/** [recent] is null while there is no source or nothing has loaded. */
fun homeRows(continuing: List<ContinueWatching>, updates: List<NotificationItem>, recent: HomeRow?,
             lists: List<CustomList>, sources: SourceRepository): List<HomeRow>

class HomeViewModel(…) : ViewModel() {
    /** Null until every database answered once, so that no row appears above the focused one. */
    val saved: StateFlow<SavedRows?>
    fun remove(card: HomeCard)                    // from Continue watching
    fun setFavorite(card: HomeCard, favorite: Boolean)
    val resuming: ResumeState?
    fun resume(card: HomeCard, play: suspend (KmpChapterModel, KmpInfoModel) -> Unit)
    fun cancelResume()
}
sealed interface ResumeState { val card: HomeCard
    data class Loading(override val card: HomeCard) : ResumeState
    data class Failed(override val card: HomeCard) : ResumeState
    data class NotInstalled(override val card: HomeCard) : ResumeState
    data class EpisodeGone(override val card: HomeCard) : ResumeState }
```

`SavedRows` holds the three database lists and the favorite URLs. The recent row comes from `RecentViewModel`, which Home uses as it is.

- [ ] **Step 1: Write the failing tests.**

| Test | Asserts |
|---|---|
| `rows_are_in_order` | "Continue watching", "New episodes in your favorites", "Recent on <source>", then "From your list “<name>”" per list |
| `empty_rows_are_left_out` | also a list with no titles |
| `locked_lists_never_appear` | `useBiometric = true`: neither its name nor its titles are in the result |
| `keys_are_unique` | one title in three rows, and twice in a list: every key differs, and the repeat in the list is dropped |
| `rows_hold_at_most_twenty` | the first 20, newest first for updates |
| `resume_plays_the_saved_episode` | loads the show from its source and calls `play` with the saved episode and the whole show |
| `resume_says_what_went_wrong` | no extension: `NotInstalled`; the source throws or gives nothing in 30 s: `Failed`; the show no longer has the episode: `EpisodeGone` |
| `cancelling_never_plays` | the source ignores cancelling and answers later: `play` isn't called |
| `remove_deletes_only_that_show` | the others stay |

- [ ] **Step 2: Run the TV tests.** Expected: FAIL to compile. **Step 3: Implement.** Rerun: PASS.
- [ ] **Step 4: Commit.** `feat(tv): collect the rows of Home`

### Task 6: Home with the Spotlight

**Files:**
- Create: `home/{HomeScreen,Spotlight,ResumeHost}.kt`; modify `shell/{SideMenu,TvRoot,TvNavGraph}.kt`, `GenericAnimeTv.kt`, `ui/TvComponents.kt`
- Test: `home/HomeScreenTest.kt`, `shell/{TvBackTest,TvRootTest}.kt`, `TvKoinTest.kt`

**Interfaces:**
- Consumes: Task 5, `RecentViewModel`, `TvCoverCard`, `TvCoverBackground`, `TvFocusMemory`, `LoadingHost`'s full-screen layout.
- Produces: `@Serializable data object TvHome : NavKey`; `TvDestination.Home` first in the menu; `@Composable fun TvWideCard(title, detail, imageUrl, headers, progress: Float?, onClick, onHold, modifier)`; `navigation<TvHome>`; a stateless `HomeContent(ui, actions)`.

- [ ] **Step 1: Write the failing tests.**

| Test | Asserts |
|---|---|
| `the_app_starts_on_home` | the first page is `TvHome`; Back from Browse goes there; Back there opens the menu, and again leaves the app |
| `first_card_has_focus` | the first card of the first row, once the rows are known |
| `rows_remember_their_place` | third card of row 1, Down, Up: the third card again |
| `back_returns_to_the_card` | open Details from row 3 and go back: that card has focus and is on screen |
| `spotlight_waits_150_ms` | five Rights 50 ms apart change it once, to the last title |
| `a_focused_row_moves_to_the_top` | its heading and all of its cards are visible under the Spotlight |
| `continue_card_plays_and_the_rest_open_details` | OK on each kind |
| `hold_menus` | Continue watching: Resume episode, Details, Add to or Remove from favorites, Remove from Continue watching. Others: Details and the favorite row |
| `removing_the_focused_card_keeps_focus` | the next card; or the next row when it was the only one |
| `no_source_offers_extensions` | saved rows still show; with none, "Get extensions" has focus |
| `a_failed_source_does_not_hide_the_rest` | saved rows show; with none, "Try again" has focus and reloads |
| `a_removed_extension_is_explained` | OK on a card without a source: "<name> isn't installed" with "Get extensions" and "Go back" |
| `resume_errors` | `Failed` offers "Try again", "Details" and "Go back"; `EpisodeGone` opens Details |

- [ ] **Step 2: Run the TV tests.** Expected: FAIL to compile.
- [ ] **Step 3: Implement the page.** The Spotlight is 212 dp high: the title at 38 sp on up to two lines, one detail line, up to three lines of description in 520 dp, and the cover at 126×188 dp on the right. The detail line is the source; for Continue watching it is "Episode name, 14 min left" with a progress bar. Genres and episode counts aren't shown, because knowing them means loading every focused show. Rows scroll in the rest of the page. Cards are `TvCoverCard`, and 236×96 dp `TvWideCard`s for Continue watching, which grow to 1.05.
- [ ] **Step 4: Motion and cost.** After 150 ms the text changes with `AnimatedContent` and the background colors with `animateColorAsState`. Moving focus recomposes neither the rows nor the cards that didn't change, and only the title that focus rests on loads a large cover and colors. The cover flies into Details as from Browse.
- [ ] **Step 5: Make it home.** `tvAppModule` provides `Navigation3Actions(TvHome)` in place of the shared one; `TvKoinTest` checks that this is the one that both `NavigationActions` and `Navigator` give. `ResumeHost` shows `ResumeState.Loading` with the loading screen's layout and Cancel, so nothing flickers when `EpisodeLoader` takes over.
- [ ] **Step 6: Run the TV tests.** Expected: PASS.
- [ ] **Step 7: Commit.** `feat(tv): add Home with the Spotlight`

### Task 7: Search

**Files:**
- Create: `search/{SearchScreen,SearchKeyboard,SearchResults}.kt`; modify `shell/{SideMenu,TvNavGraph}.kt`, `browse/BrowseScreen.kt`, `animeworldtv/src/main/AndroidManifest.xml`
- Modify: `kmpuiviews/feature/globalsearch/src/commonMain/.../GlobalSearchViewModel.kt`
- Test: `search/SearchScreenTest.kt`, `kmpuiviews/feature/globalsearch/src/jvmTest/.../GlobalSearchViewModelTest.kt`

**Interfaces:**
- Consumes: `GlobalSearchViewModel` (`searchText`, `recent`, `session`, `favoriteUrls`), `GlobalSearchUiState`, `BestMatch.copies`.
- Produces: `TvDestination.Search(Screen.GlobalSearchScreen())` after Home; `navigation<Screen.GlobalSearchScreen>`; `fun GlobalSearchViewModel.addToRecent(text: String)`, taken out of `submit`, which behaves as before.

- [ ] **Step 1: Write the failing tests.**

| Test | Asserts |
|---|---|
| `letters_type` | a to z, 0 to 9, space and delete change the text; holding delete keeps deleting; the first key has focus |
| `it_searches_when_typing_stops` | "na" typed 200 ms apart starts one search, 600 ms after the "a"; one letter starts none |
| `old_results_stay_until_new_ones_come` | adding a letter doesn't empty the page; deleting all of it shows the recent searches |
| `a_real_keyboard_types` | letter, digit, Space and Backspace key events work wherever focus is, and Space doesn't press the focused key |
| `voice` | the mic key exists only when something handles `ACTION_RECOGNIZE_SPEECH`; its text replaces what was typed and is searched at once, even one character; cancelling changes nothing |
| `best_match_offers_every_source` | one button per copy, a heart on favorites; OK opens that source's Details |
| `focus_holds_the_results` | with focus on a cover, a slower source answers: that cover keeps focus and its place, and no card appears above it |
| `recent_searches` | OK searches again; hold offers Remove; a search is saved when a result is opened, by voice, or picked from here, not for each pause in typing |
| `every_state_has_somewhere_to_go` | no sources: "Get extensions"; offline: "Search anyway"; all failed: "Try again"; nothing found: a text with the query, and focus stays on the letters |
| `right_and_left` | Right from the last column goes to the results and Left comes back to the same key; Left from the first column opens the menu |

- [ ] **Step 2: Run** the TV tests and `./gradlew :kmpuiviews:feature:globalsearch:jvmTest`. Expected: FAIL to compile.
- [ ] **Step 3: Implement.** Left, 270 dp: the text, six columns of 38 dp keys, a row with space, delete and mic, then "3 of 4 sources answered" with a bar. Right: the best match card (cover 84×124 dp), then a row per source, in the order they answered. Failed sources come last with "Try again". Typing calls `session.search`; entering the results calls `session.hold()`. The manifest gets a `<queries>` entry for the speech intent and no microphone permission, because the recognizer is another app.
- [ ] **Step 4: Add a Search chip to Browse** after the list chips. It opens Search.
- [ ] **Step 5: Rerun Step 2.** Expected: PASS.
- [ ] **Step 6: Commit.** `feat(tv): add Search`

### Task 8: Check the whole thing

**Files:** Modify: `CHANGELOG.md` (`[Unreleased]`)

- [ ] **Step 1: Run everything affected.** `./gradlew jvmTest testAndroidHostTest :animeworldtv:testNoFirebaseDebugUnitTest --continue`. Expected: PASS. Report any failure with its output, and check known flaky tests against `origin/develop` before calling them unrelated.
- [ ] **Step 2: Build every app.** `./gradlew :animeworldtv:assembleNoFirebaseDebug :animeworldtv:assembleNoFirebaseRelease :animeworld:assembleNoFirebaseDebug :mangaworld:assembleNoFirebaseDebug :novelworld:assembleNoFirebaseDebug :animeworld:desktop:compileKotlinJvm :mangaworld:desktop:compileKotlinJvm :novelworld:desktop:compileKotlinJvm`, then `CI=true ./gradlew ciModuleGraph --check`. Expected: BUILD SUCCESSFUL and up to date.
- [ ] **Step 3: Ask the user, then check on the TV emulator** with only the remote keys: Home with and without saved rows, Spotlight, resume from Home, Next, the countdown, Stay, pressing the TV's Home button during the countdown, autoplay off, a search by letters and by keyboard, back to the same card everywhere.
- [ ] **Step 4: Ask the user to check phone AnimeWorld:** play, leave and resume a stream and a download, and clear the history. **Warn first:** this version raises `history.db` to version 4, so the app can't go back to an older build afterwards without clearing its data.
- [ ] **Step 5: Write the changelog entry and commit.** `docs: add TV Home and Search to the changelog`
