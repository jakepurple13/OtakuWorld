# AnimeWorld TV, plan 5 of 5: The rest

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** AnimeWorld TV has its settings, extensions, account, updates and screensaver, and ships with the next release.

**Architecture:** One Settings page with two panes draws every setting from a small set of row types, over the view models and stores the phone already uses. Extensions, Account and App update are pages of their own that Settings opens. The player gets the phone's three styles by swapping only its bars. The release workflow builds the TV app next to the others, but a failed TV build never blocks a release.

**Tech Stack:** Kotlin, Compose, `androidx.tv:tv-material` 1.1.0, Navigation3 with Koin 4.2.2, Media3 1.11.1, WorkManager, Android `DreamService`, Robolectric 4.18.1, GitHub Actions.

**Spec:** `docs/superpowers/specs/2026-12-26-animeworld-tv-design.md` (Screens: Settings, Extensions, Account, App update, Screensaver; Player; Supabase sync; Build, CI and release). Visual reference: https://claude.ai/artifact/L1T4bzNuDz6nzCEjuPAVCG (Settings, Extensions, Account, App update, Player styles, Screensaver).

**Starts from:** the end of plan 4. If plan 3 or 4 changed a name used here, the ledger of this plan records the new one before Task 1.

## Global Constraints

- No new Gradle module. Build and test with `noFirebase`. minSdk 28.
- TV screens use `androidx.tv.material3`, imported class by class. No `androidx.compose.material3` components on a TV screen.
- Dark only. No blur. Safe area 48 dp left and right, 28 dp top and bottom. Content beside the menu starts at `TvSizes.ContentStart`.
- Cards grow to 1.08 with a white outline. Buttons and rows invert to near-white when focused.
- Every screen sets a first focus. Lists and grids remember the last focused item. Back restores focus to the item that opened the screen.
- Lazy items use `Modifier.animateItem()` and unique keys.
- Settings are the same stored values as on the phone. No second copy of a setting, except those marked TV only.
- Left out, as the spec says: cast sender, brightness and volume drags, pinch zoom, battery alert, floating bar, widget, blur settings, QR scanner, biometrics, web view, navigation-map debug screen.
- Upscaling is off by default and offered only when `UpscalingSupport` allows it. On-device AI is offered only where a model runs.
- Sign-in on the TV is email and password, or creating an account. Nothing that needs a browser or Credential Manager.
- Locked lists (`useBiometric`) never appear on the TV: neither their names nor their titles.
- MangaWorld, NovelWorld, phone AnimeWorld and the desktop apps look and behave exactly as before.
- No database version changes, and no new Supabase tables.
- Ask the user before any emulator or device session, and use `adb -s <serial>`. Ask before pushing anything that starts a workflow.
- End commit messages with the session's attribution lines. Run `/verify` before commits that contain code.
- After each task, report the remaining time estimate and the clock time.

## Decisions the spec leaves open

These are the author's calls. The user can change any of them while reviewing this plan.

| Decision | Why |
|---|---|
| Settings replaces Extensions in the side menu. Extensions is its first section after Account. | The mockup's menu has no Extensions item |
| The theme colors on offer are Crimson (the default), Blue, Green, Yellow, Cyan, Magenta and Custom from the phone's list, stored as TV only | The phone's default is made from the wallpaper, which a TV doesn't have |
| No light theme and no "expressive" or palette-style choice | The TV is dark only |
| "Card size" is TV only: Small, Normal, Large | The phone's grid setting counts columns for a phone |
| "Color details from cover" uses the phone's setting | Same meaning |
| Color vision correction needs Android 12 and changes the menus and covers, not the video | As on the phone |
| Player blur doesn't exist on the TV. Cinematic fades to black instead. | No blur on TVs |
| CloudStream plugins with their own settings window open it in its own activity. If the remote can't reach something in it, that is the plugin's. | The window is the plugin's Android UI |
| Backups are saved to the TV's own folder, a USB drive, or a linked phone. Restoring reads the same places. | Many TVs have no file picker |
| "Free up space" shows what each part uses: downloads, image cache, AI model, temporary files | The mockup only names it |
| Account statistics shows the phone's numbers and heat map on one page | Same view model |
| Dictionary, URL opener, tips and hidden gestures are not on the TV | They are for reading and touch |
| The screensaver has the cover carousel, statistics and history feed, not the phone's dashboard or list rotation | The dashboard shows a battery. The list rotation could show a locked list |
| One TV APK per flavor with arm64-v8a and armeabi-v7a, no x86 | The update file has one name per flavor. x86 TVs are emulators |
| A failed TV build doesn't block a release | Three other apps ship with it |

## Review Focus

1. **A sync password is wrong, the project is paused, or the schema is out of date.** The TV must say which one it is and what to do. It must never sign out or lose local data. (Task 7)
2. **An update or a restore is interrupted**: the TV is unplugged, the drive is pulled out, or storage is full. The app must start again with its old data. (Tasks 8, 10)
3. **A setting is changed on the TV while sync brings another value for it**, or while an episode plays. The page shows the stored value, and the player follows it without restarting. (Tasks 1, 2, 3)
4. **The TV has 1 to 2 GB of memory.** Upscaling, AI and the screensaver must be hidden or cheap, and never the reason the app is closed. (Tasks 3, 9, 11)
5. **Focus in two panes.** Going between them, a row that disappears because another one was switched off, and Back from a page or panel must always land somewhere sensible. (Tasks 1, 4, 5)

## File map

TV files are under `animeworldtv/src/main/java/com/programmersbox/animeworldtv/`, tests in the same package under `src/test`.

| File | Responsibility |
|---|---|
| `settings/{SettingsScreen,SettingsRows,SettingsSection}.kt` | The two panes, the row types, the list of sections |
| `settings/sections/*.kt` | One file per section |
| `settings/{SubtitleStylePage,SourceOrderPage,SkippedSourcesPage,IncognitoPage}.kt` | Pages that need the whole width |
| `player/styles/{ClassicBars,FloatingBars,CinematicBars}.kt` | The three looks of the player |
| `player/PlayerScreen.kt`, `player/TvPlayerViewModel.kt` | Upscaling in the player |
| `extensions/*` | Installed, Catalog, CloudStream, Repos, source preferences |
| `account/{AccountScreen,SignInScreen,StatisticsScreen}.kt` | Sync |
| `data/{BackupPlaces,BackupScreen,RestoreScreen,StorageScreen}.kt` | Data |
| `about/{AppUpdateScreen,ReleaseNotesScreen,DiagnosticsScreens}.kt` | About |
| `screensaver/{TvScreensaverService,TvScreensaver}.kt` | The Daydream |
| `ui/TvTheme.kt` | Theme colors, color vision |
| `.github/workflows/*`, `scripts/ci/affected_targets.py`, `docs/setup/animeworld-tv.md` | Build, release, help |

---

### Task 1: Settings, two panes

**Files:**
- Create: `settings/{SettingsScreen,SettingsRows,SettingsSection}.kt`, `settings/sections/PlayerSection.kt`
- Modify: `shell/{SideMenu,TvNavGraph}.kt`, `UpNext` (reads the switch)
- Test: `settings/{SettingsScreenTest,SettingsRowsTest}.kt`, `shell/SideMenuTest.kt`

**Interfaces — Produces:**

```kotlin
enum class SettingsSection(val title: String, val icon: ImageVector) { Account, Sources, Player, Appearance, Updates, Ai, Privacy, Data, About }

sealed interface SettingsRow { val key: String; val title: String; val detail: String? }
class OpenRow(…, val value: String? = null, val onClick: () -> Unit) : SettingsRow
class SwitchRow(…, val on: Boolean, val onChange: (Boolean) -> Unit) : SettingsRow
/** Opens the panel with one choice each. */
class ChoiceRow<T>(…, val options: List<T>, val selected: T, val label: (T) -> String, val onSelect: (T) -> Unit) : SettingsRow
/** Left and Right change it while it has focus. */
class StepRow(…, val value: String, val onStep: (up: Boolean) -> Unit) : SettingsRow
class InfoRow(…) : SettingsRow                        // can have focus, does nothing

@Composable internal fun SettingsRows(rows: List<SettingsRow>)
```

- [ ] **Step 1: Write the failing tests.**

| Test | Asserts |
|---|---|
| `the_right_pane_follows_the_left` | moving down on the left shows each section's rows without pressing OK |
| `right_and_left_move_between_panes` | Right goes to the last focused row of that section, or its first; Left goes back to the section |
| `back_goes_left_first` | Back in the right pane goes to the section, then leaves the page |
| `step_rows_keep_left_and_right` | Left in a `StepRow` changes the value; Back leaves the pane |
| `a_row_that_goes_away` | a switch that removes the row below it keeps focus on the switch |
| `opening_a_page_and_back` | focus returns to the row that opened it |
| `a_value_from_sync_shows` | the store changes while the page is open: the row shows it |
| `autoplay_off_means_off` | "Autoplay next episode" off: no Up next card, also for the episode that plays now |
| `the_menu_has_settings` | Settings instead of Extensions; an old stack with Extensions still opens |

- [ ] **Step 2: Run** `./gradlew :animeworldtv:testNoFirebaseDebugUnitTest`. Expected: FAIL to compile.
- [ ] **Step 3: Implement.** Player section now: "Autoplay next episode" and "Ignore SSL errors" (the phone's `ignore_ssl`). Sections without rows yet aren't shown. Extensions moves under Sources, and Linked phones under Account.
- [ ] **Step 4: Run the TV tests.** Expected: PASS.
- [ ] **Step 5: Commit.** `feat(tv): add Settings`

---

### Task 2: Player styles

**Files:**
- Create: `player/styles/{ClassicBars,FloatingBars,CinematicBars}.kt`, `settings/PlayerStylePicker.kt`
- Modify: `player/{PlayerBars,PlayerScreen}.kt`, `settings/sections/PlayerSection.kt`, `setup/SetupScreen.kt`
- Test: `player/styles/PlayerStylesTest.kt`, `settings/PlayerStylePickerTest.kt`

**Interfaces — Produces:** `@Composable internal fun PlayerBars(style: PlayerStyle, ui: PlayerUiState, …)`; `@Composable internal fun PlayerStylePicker(selected: PlayerStyle, onSelect: (PlayerStyle) -> Unit)` with a small drawn preview of each.

- [ ] **Step 1: Write the failing tests.**

| Test | Asserts |
|---|---|
| `every_style_has_every_control` | for all three: the same controls, in the same order for the remote, with the same labels |
| `keys_dont_change` | the player's existing key tests run for all three styles |
| `changes_while_playing` | the setting changes: new bars, the same player, no jump in position |
| `up_next_fits_all` | the Up next card covers no control in any style |
| `first_run_asks_for_it` | after setup: "Pick a player style", focus on Classic, "Start watching" goes Home |

- [ ] **Step 2: Run the TV tests.** Expected: FAIL to compile.
- [ ] **Step 3: Implement.** The style is `videoPlayerStyle`. Texts of the picker: "Full-width bars that slide in", "Rounded pills and a dock", "No boxes, soft fade at the edges".
- [ ] **Step 4: Run the TV tests.** Expected: PASS.
- [ ] **Step 5: Commit.** `feat(tv): add the Floating and Cinematic player`

---

### Task 3: Upscaling and the subtitle page

**Files:**
- Create: `settings/SubtitleStylePage.kt`
- Modify: `player/{TvPlayerViewModel,PlayerScreen,PlayerPanels}.kt`, `settings/sections/PlayerSection.kt`; `animeworld/shared` `videoplayer/upscaling/` only where something is `internal`
- Test: `player/UpscalingTest.kt`, `settings/SubtitleStylePageTest.kt`

- [ ] **Step 1: Write the failing tests.**

| Test | Asserts |
|---|---|
| `hidden_without_support` | `UpscalingSupport.None`: no row in Settings and none in the player's panel |
| `only_what_is_allowed` | `FsrOnly`: Off and FSR; a stored Anime4K plays as `effective(support)` |
| `off_is_the_stock_player` | with Off, no video effect is set on the player |
| `changes_live` | from the player's panel, without a new source or a jump |
| `hdr_stays_alone` | an HDR video gets no effect |
| `every_style_option` | size, font, text color, edge, background, raise, "Use styles from file", preferred languages, "Skip signs and songs", "Turn on by itself", reset; each changes the stored `SubtitleStyle` |
| `preview_follows` | the preview line on the right shows each change at once |
| `opens_from_the_player` | the player's subtitle panel has "Font, color and edge"; Back returns to the same position in the episode |

- [ ] **Step 2: Run the TV tests.** Expected: FAIL.
- [ ] **Step 3: Implement** with `UpscalingModeHolder`, `upscalingEffects` and `AndroidUpscalingSupport`, as the phone's player does. A screen of 4K gets its target size from `upscaleTarget`.
- [ ] **Step 4: Run the TV tests.** Expected: PASS.
- [ ] **Step 5: Commit.** `feat(tv): add upscaling and all subtitle options`

---

### Task 4: Appearance

**Files:**
- Create: `settings/sections/AppearanceSection.kt`
- Modify: `ui/{TvTheme,TvGrid,TvComponents}.kt`, `details/` (cover colors), `datastore` keys through `DataStoreHandler` in the TV module, `DataStoreHandling.deviceOnlyKeys`
- Test: `ui/TvThemeTest.kt`, `settings/AppearanceSectionTest.kt`

**Interfaces — Produces:** `val tvThemeColor`, `val tvCustomColor`, `val tvCardSize` (`DataStoreHandler`s, TV only); `fun tvColors(theme: TvThemeColor, custom: Color, amoled: Boolean): ColorScheme`.

- [ ] **Step 1: Write the failing tests.**

| Test | Asserts |
|---|---|
| `crimson_is_unchanged` | the default scheme equals today's `TvColors` |
| `readable_in_every_color` | text on background, on panels and on focused rows has a contrast of at least 4.5 for every theme color, also with a very dark and a very light custom color |
| `amoled_is_black` | background and menu are `#000000`; panels stay apart from it |
| `cover_colors` | off: Details uses the theme's colors |
| `card_sizes` | Small, Normal and Large change the columns of every grid and the covers of every row; focus stays on the same title |
| `color_vision` | the row is hidden below Android 12; type, strength and "Correct" or "Simulate" reach the effect around `TvRoot`, and the player's video isn't inside it |
| `tv_only_keys_stay_here` | none of the three keys is in a backup |

- [ ] **Step 2: Run the TV tests.** Expected: FAIL to compile.
- [ ] **Step 3: Implement.** Theme colors are made from one seed with `material-kolor`, which shared code already uses. Then only the roles listed in `TvColors` are taken.
- [ ] **Step 4: Run the TV tests.** Expected: PASS.
- [ ] **Step 5: Commit.** `feat(tv): add theme, card size and color vision settings`

---

### Task 5: Sources and extensions

**Files:**
- Create: `extensions/{ExtensionPanel,ReposScreen,SourcePreferences}.kt`, `settings/{SourceOrderPage,SkippedSourcesPage}.kt`, `settings/sections/{SourcesSection,UpdatesSection}.kt`
- Modify: `extensions/{ExtensionsScreen,ExtensionRows}.kt`, `updates/OverviewScreen.kt`, `search/` (languages, more results), `shell/TvNavGraph.kt`
- Test: `extensions/{ExtensionsScreenTest,ReposScreenTest,SourcePreferencesTest}.kt`, `settings/{SourceOrderPageTest,UpdatesSectionTest}.kt`, `search/SearchScreenTest.kt`

**Interfaces — Consumes:** `ExtensionListViewModel`, `UpdateSourcesViewModel`, `NotificationSettingsViewModel` (`stepInterval`, `updateShouldCheck`, `cycleNetwork`), `DailyOverviewSettings`.

- [ ] **Step 1: Write the failing tests.**

| Test | Asserts |
|---|---|
| `three_chips` | Installed, Catalog, CloudStream; two columns; "Repos" and "Update all (3)"; focus rests on the first extension |
| `hold_for_more` | update, preferences (only for `KmpConfigurableApiService`), trust, "Skip in update checks", uninstall |
| `an_error_says_why` | a failed install keeps its row with the reason and "Try again" |
| `repos_can_be_removed` | asks first; "Add a repo link" uses `RepoLinkPanel`; a repo that failed to load says so |
| `aniyomi_preferences` | switches, lists, several choices and text from a test extension's preference screen can be changed with the remote and are stored where the phone stores them |
| `source_order` | OK picks a source up, Up and Down move it, OK puts it down, Back cancels |
| `check_interval` | Left and Right step it as on the phone; switched off, the rows below go away; "Skipped sources" lists every extension with favorites |
| `overview_options` | the daily overview's own switches and time |
| `more_results` | in Search, the last card of a source row is "More", which loads the next page into the row |

- [ ] **Step 2: Run the TV tests.** Expected: FAIL.
- [ ] **Step 3: Implement.** Aniyomi preferences are read from the extension's `PreferenceScreen` and drawn as `SettingsRow`s, not in the phone's fragment, which has no TV focus. An unknown kind of preference becomes an `InfoRow` that says it can be changed on the phone. CloudStream plugins open the existing `CloudstreamSettingsActivity`.
- [ ] **Step 4: Run the TV tests,** and `:animeworld:assembleNoFirebaseDebug`. Expected: PASS.
- [ ] **Step 5: Commit.** `feat(tv): manage extensions, sources and update checks`

---

### Task 6: Privacy, and marking downloads

**Files:**
- Create: `settings/IncognitoPage.kt`, `settings/sections/PrivacySection.kt`
- Modify: `details/` (action "Incognito"), `settings/sections/PlayerSection.kt`
- Test: `settings/{IncognitoPageTest,PrivacySectionTest}.kt`

- [ ] **Step 1: Write the failing tests.**

| Test | Asserts |
|---|---|
| `sources_can_be_incognito` | a switch per installed source through `IncognitoRepository`; Home hides its titles at once |
| `a_title_can_be_incognito` | from Details; Details then shows it |
| `history_limit` | steps as on the phone, with "No limit" at the end |
| `clear_history` | asks first, then empties History and Continue watching |
| `sharing_is_a_choice` | "Usage" and "Crash reports" use the phone's stored values, with what is sent in plain words; shown only where the phone shows them |
| `mark_when_downloaded` | the phone's `markReadOnDownload` |

- [ ] **Step 2: Run the TV tests.** Expected: FAIL to compile.
- [ ] **Step 3: Implement.** The help text of a locked list feature isn't shown until the PIN exists.
- [ ] **Step 4: Run the TV tests.** Expected: PASS.
- [ ] **Step 5: Commit.** `feat(tv): add the privacy settings`

---

### Task 7: Account and sync

**Files:**
- Create: `account/{AccountScreen,SignInScreen,StatisticsScreen}.kt`, `settings/sections/AccountSection.kt`
- Modify: `shell/TvNavGraph.kt`, `setup/SyncSignIn.kt` (shared with setup)
- Test: `account/{AccountScreenTest,SignInScreenTest,StatisticsScreenTest}.kt`

**Interfaces — Consumes:** `SupabaseConfigViewModel` (`testConnection`, `save`, `clear`, `saveSyncConfig`), `AuthViewModel` (`authState`, `signInWithEmail`, `signUpWithEmail`, `confirmLogout`), `SyncViewModel` (`syncState`, `triggerSync`), `BackupPreferencesViewModel`, `AccountInfoViewModel`, plan 4's `LinkServer` and `typedFromPhone`.

- [ ] **Step 1: Write the failing tests.**

| Test | Asserts |
|---|---|
| `two_ways_to_sign_in` | "Sign in with your phone" (the QR code, or the linked phone's sheet if one is connected) and "Type it with the remote" |
| `typing_it` | project URL, anon key, "Test connection", then email and password with "Sign in" and "Create account"; each field can be filled from the phone; what was typed survives an error |
| `each_error_says_what_to_do` | wrong password; no network; project paused or not reachable; email not confirmed yet |
| `status` | the email, last sync, `Realtime`, `Polling` or `Offline`, and "Sync now", which can't be pressed twice |
| `schema_out_of_date` | `SchemaOutdatedException`: "Your sync database needs an update" with a QR code to the migration page; the rest of the page still works |
| `what_syncs` | a switch per table through `BackupPreferencesViewModel`; interval and retries under "Advanced" |
| `sign_out` | asks first; the data on the TV stays |
| `statistics` | favorites, episodes, time, heat map and top day from `AccountInfoViewModel`; readable without favorites |
| `works_on_ethernet` | an unmetered Ethernet network uses Realtime, not polling |

- [ ] **Step 2: Run the TV tests.** Expected: FAIL to compile.
- [ ] **Step 3: Implement.** The migration page's address is the help site's sync page, because a phone can't run SQL from a file on GitHub.
- [ ] **Step 4: Run the TV tests.** Expected: PASS.
- [ ] **Step 5: Commit.** `feat(tv): sign in to sync and see its status`

---

### Task 8: Data

**Files:**
- Create: `data/{BackupPlaces,BackupScreen,RestoreScreen,StorageScreen}.kt`, `settings/sections/DataSection.kt`
- Modify: `library/ListScreen.kt` (import, export, cover), `S/commonMain/link/LinkMessages.kt` (`BackupStart`, `BackupData`, `BackupEnd`), phone `LinkTvScreen.kt`
- Test: `data/{BackupPlacesTest,BackupScreenTest,RestoreScreenTest,StorageScreenTest}.kt`, `library/ListScreenTest.kt`

**Interfaces — Produces:**

```kotlin
/** Where backups can be: the app's own folder on each drive, and a linked phone. */
class BackupPlaces(…) {
    val places: StateFlow<List<BackupPlace>>
    suspend fun backups(): List<SavedBackup>          // newest first, from all drives
    suspend fun save(place: BackupPlace, keys: Set<String>): Result<SavedBackup>
}
```

- [ ] **Step 1: Write the failing tests.**

| Test | Asserts |
|---|---|
| `backup_to_a_place` | the parts, all on; TV, USB drive, phone; the file is `animeworld-tv-2026-12-26.zip`, with a number if it exists |
| `an_unfinished_backup_is_no_backup` | the drive goes away or is full: an error, and no broken file in the list |
| `restore_shows_whats_inside` | each part with its count from `peekBackup`; "Restore" asks first |
| `restore_keeps_tv_settings` | theme, card size, download drive, linked phones and the TV's name are the same after it |
| `from_a_phone_backup` | a backup made by the phone app restores; parts that the TV doesn't know are skipped |
| `one_bad_part` | the others are restored and the page names the bad one |
| `uninstalling_deletes_them` | the page says that backups on the TV go away with the app |
| `free_up_space` | the four parts with their sizes; clearing the image cache asks nothing, deleting downloads asks |
| `lists` | a list can be exported and imported as a file in the same places, and get the cover of one of its titles |

- [ ] **Step 2: Run the TV tests.** Expected: FAIL to compile.
- [ ] **Step 3: Implement.** Write to a temporary file in the same folder and rename it when it is complete. The phone asks where to save what it gets, with its own file picker.
- [ ] **Step 4: Run the tests of both modules.** Expected: PASS.
- [ ] **Step 5: Commit.** `feat(tv): back up, restore and free up space`

---

### Task 9: AI and translation

**Files:**
- Create: `settings/sections/AiSection.kt`, `ui/AiText.kt`
- Modify: `updates/UpdatesScreen.kt` (summary), `search/SearchScreen.kt` (describe it), `library/` (mood and name suggestions), `details/` ("Why this title?", recap), `GenericAnimeTv.kt`
- Test: `settings/AiSectionTest.kt`, one test in each changed page's test

- [ ] **Step 1: Write the failing tests.**

| Test | Asserts |
|---|---|
| `not_on_a_small_tv` | less than 4 GB or a 32-bit system: "Needs a TV with 4 GB memory", no download, and none of the AI parts anywhere |
| `the_model` | download with size and progress, cancel, delete; asks before a metered network; the drive check of downloads applies |
| `features` | the phone's switches, only those that exist on the TV |
| `without_a_model` | the update summary and daily overview use the existing template text; the other parts aren't shown |
| `never_in_the_way` | a page opens and keeps its focus while the text is still being made; leaving the page stops it |
| `not_while_playing` | no generation starts while the player is open |
| `translate_to` | the language list; it applies to Details' "Translate" |

- [ ] **Step 2: Run the TV tests.** Expected: FAIL to compile.
- [ ] **Step 3: Implement** over `AiSettingsViewModel` and `recommend(DeviceSpecs)`. The smallest model is the only one offered below 7 GB.
- [ ] **Step 4: Run the TV tests.** Expected: PASS.
- [ ] **Step 5: Commit.** `feat(tv): add AI features where the TV can run them`

---

### Task 10: About, and updating the app

**Files:**
- Create: `about/{AppUpdateScreen,ReleaseNotesScreen,DiagnosticsScreens}.kt`, `settings/sections/AboutSection.kt`
- Modify: `GenericAnimeTv.kt` (`apkString`), `home/HomeScreen.kt` (one row when an update is offered)
- Test: `about/{AppUpdateScreenTest,ReleaseNotesScreenTest,DiagnosticsScreensTest}.kt`, `GenericAnimeTvTest.kt`

**Interfaces — Consumes:** `AppUpdateViewModel` (`state`, `download`, `cancelDownload`, `install`, `check`, `skip`, `remindLater`), `UpdatePhase`, `ReleaseNotesViewModel`, `ExceptionViewModel`, `WorkerInfoViewModel`.

- [ ] **Step 1: Write the failing tests.**

| Test | Asserts |
|---|---|
| `the_tvs_file` | `noFirebase` gets `animetvNoFirebaseFile`, `full` gets `animetvFile` |
| `no_tv_file_no_offer` | the release has no TV APK (the file is missing or its size can't be read): no prompt on Home, and About says "Up to date" |
| `every_phase_has_a_page` | each `UpdatePhase` shows its text and one focused button; "34.0.0 to 34.1.0", the size, "Install allowed", "Enough space" |
| `asks_for_permission_first` | without "install unknown apps": a button to that setting, and the download goes on after returning |
| `not_enough_space` | says how much is missing and opens Free up space |
| `whats_new` | the release notes of the TV and Android, without desktop entries |
| `errors_and_tasks` | exceptions with details and "Send to phone" (plan 4's QR panel), background tasks with "Run now" |
| `licenses_and_version` | version, build, commit |

- [ ] **Step 2: Run the TV tests.** Expected: FAIL to compile.
- [ ] **Step 3: Implement.** Whether the TV APK exists is asked with `AppUpdateRepository.apkSize`. Links (GitHub, Discord) open as QR codes.
- [ ] **Step 4: Run the TV tests.** Expected: PASS.
- [ ] **Step 5: Commit.** `feat(tv): update the app from its About page`

---

### Task 11: Screensaver

**Files:**
- Create: `screensaver/{TvScreensaverService,TvScreensaver}.kt`
- Modify: `AndroidManifest.xml` (removes the shared `ScreensaverService`, adds the TV's), `settings/sections/AppearanceSection.kt`
- Test: `screensaver/TvScreensaverTest.kt`

**Interfaces — Consumes:** `CoverCarouselViewModel`, `StatsDashboardViewModel`, `HistoryFeedViewModel`.

- [ ] **Step 1: Write the failing tests.**

| Test | Asserts |
|---|---|
| `three_kinds` | carousel, statistics, history; a stored kind that the TV doesn't have shows the carousel |
| `nothing_private` | no title of a locked list and none that is incognito |
| `nothing_stands_still` | every element moves at least 24 dp within 2 minutes, and nothing is brighter than 60% white |
| `an_empty_library` | the clock alone |
| `new_episodes` | "1 new episode" and "3 new episodes" below the title |
| `any_key_ends_it` | and the app behind it is where it was |
| `stops_working_when_it_stops` | no running animation or collector after it is detached |

- [ ] **Step 2: Run the TV tests.** Expected: FAIL to compile.
- [ ] **Step 3: Implement.** Covers are loaded at the size they are drawn, two at a time. Settings has "Screensaver" with the kind and "Set as this TV's screensaver", which opens the system page if the TV has one, or says where to find it.
- [ ] **Step 4: Run the TV tests.** Expected: PASS.
- [ ] **Step 5: Commit.** `feat(tv): add a screensaver`

---

### Task 12: Build, CI and release

**Files:**
- Modify: `animeworldtv/build.gradle.kts` (ABIs, signing as the phone's), `.github/workflows/{animeworldtv_build.yaml,main_release.yml,nightly_release.yaml,build_check.yaml}`, `scripts/ci/affected_targets.py` and its tests, `ci/module-graph.json`, `docs/{CI,RELEASING}.md`
- Test: `scripts/ci/` tests; a local release build

- [ ] **Step 1: Write the failing tests.** In `scripts/ci/test_affected_targets.py`: a change under `animeworldtv/` builds the TV app and nothing else; a change in `animeworld/shared` builds it too; a change in `docs/` doesn't.
- [ ] **Step 2: Run** `python3 scripts/ci/test_affected_targets.py`. Expected: FAIL.
- [ ] **Step 3: APK.** Take over the phone app's release settings from `animeworld/build.gradle.kts`: `isMinifyEnabled`, `isShrinkResources`, compressed dex and libraries, `releaseAbis`, and its `proguard-rules.pro` plus what the link's Ktor server and messages need. Leave out the barcode scanner's libraries (`libbarhopper_v3.so`), which the TV can't use. Expected: `:animeworldtv:assembleNoFirebaseRelease -PreleaseAbis=arm64-v8a,armeabi-v7a` is no bigger than the phone's release APK built the same way (today it is 241 MB, unshrunk). Write both sizes into the commit message.
- [ ] **Step 4: Workflows.** `animeworldtv_build.yaml` follows `animeworld_build.yaml`: same Java, Gradle and version steps, and `NO_FIREBASE_ONLY`. If the secret `ANIME_SERVICES_TWO` is empty, or has no client for `com.programmersbox.animeworldtv`, only `noFirebase` is built, and the job says so in its summary. File names: `animeworldtv-release.apk`, `animeworldtv-no-firebase-release.apk`, the ones `update.json` already names. Pull requests, nightly and release call it. The `release` job lists it in `needs`, but its `if` doesn't ask for its success.
- [ ] **Step 5: Check the shrunk app.** With the user's OK for the emulator, install the release build: load an Aniyomi and a CloudStream extension, play an episode, link a phone, restore a backup. Code that extensions reach by name is what R8 breaks.
- [ ] **Step 6: Run** the script's tests, `CI=true ./gradlew ciModuleGraph --check`, and a syntax check of the workflows (`actionlint` if it is installed). Expected: PASS. Really running the workflows needs a push, so list it as not checked until the PR runs.
- [ ] **Step 7: Commit.** `ci: build and release AnimeWorld TV`

---

### Task 13: Help, and checking the whole

**Files:**
- Create: `docs/setup/animeworld-tv.md`
- Modify: `docs/{index,install,faq,sync}.md`, `zensical.toml`, `README.md` (the TV part at line 312 is from the old app), `CHANGELOG.md`, `CLAUDE.md` if a build command or module changed

- [ ] **Step 1: Write the help page.** Installing on a TV (Downloader app, USB drive, `adb`), allowing installs, first run with and without a phone, playing from the phone, downloads and USB drives, sync, updating, what the TV doesn't have. In plain words, as the other setup pages.
- [ ] **Step 2: Build the docs site** the way `docs/CI.md` or the docs workflow does. Expected: no broken link.
- [ ] **Step 3: Run everything.** `./gradlew jvmTest testAndroidHostTest :animeworldtv:testNoFirebaseDebugUnitTest --continue`, the debug builds of all apps, `:mangaworld:desktop:compileKotlinJvm`, `CI=true ./gradlew ciModuleGraph --check`. Expected: all pass.
- [ ] **Step 4: Ask the user** for a session with the TV emulator, and for a real TV if they have one.
- [ ] **Step 5: With their OK, check by hand:** every Settings section with the remote, the three player styles, upscaling on a real TV, one extension's preferences, sync sign-in with a test account, backup to the TV and restore, the update page against the current release, the screensaver for 5 minutes, and the release build on a 32-bit TV if there is one. Watch memory in the player and the screensaver. Use only test titles.
- [ ] **Step 6: Changelog.** Under Unreleased, one entry for AnimeWorld TV that covers all five plans, for people who never saw the old TV app.
- [ ] **Step 7: Commit.** `docs: explain how to install and use AnimeWorld TV`

## After this plan

Not in version one, by the user's decisions or because the spec leaves them out: the PIN lock, tracking with AniList, MyAnimeList and Kitsu, Continue watching in Supabase sync, and opening the TV app from the phone while it is closed. Merging `feature/animeworld-tv` into `develop` and releasing it are the user's to start.
