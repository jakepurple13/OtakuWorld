# AnimeWorld TV, plan 6: Onboarding

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** A new TV leads its user through look, sources, player, data, updates and the remote, asks for the permissions it needs, and can do so again from Settings.

**Architecture:** One page, `OnboardingKey`, shows the current step and swaps its content, so that the picture, the progress bar and the rows can move between steps. Which step is next is decided by `TvOnboarding`, a Koin single that outlives the activity. `SetupPages` keeps the welcome page and the phone's setup, and hands over to it. Steps draw `SettingsRows` over the stores that Settings uses. The theme sweep is the phone's `ColorSweepHost`, around the whole TV app.

**Tech Stack:** Kotlin, Compose, `androidx.tv:tv-material` 1.1.0, Navigation3 with Koin 4.2.2, DataStore, Robolectric 4.18.1.

**Spec:** `docs/superpowers/specs/2026-12-27-animeworld-tv-onboarding-design.md`. Visual reference: https://claude.ai/artifact/45uXH6uhWqeM4ejgGZKECj ("Guided steps").

**Starts from:** the end of plan 5, on the branch `animeworld-tv-6-onboarding`. If tasks 5 to 13 of plan 5 changed a name used here, the ledger of this plan records the new one before Task 1.

`T/` is `animeworldtv/src/main/java/com/programmersbox/animeworldtv/`. Tests are in the same packages under `src/test`.

## Global Constraints

- No new Gradle module. Build and test with `noFirebase`. minSdk 28.
- TV screens use `androidx.tv.material3`, imported class by class. No `androidx.compose.material3` components on a TV screen.
- Dark only. No blur. Safe area 48 dp left and right, 28 dp top and bottom.
- Every page has a focused item at any time. Next has focus when a step opens. Back restores focus to the item that opened a page.
- Readable and not cut off at font scale 1.3 and with large cards.
- Lazy items use `Modifier.animateItem()` and unique keys.
- Steps store the same values as Settings, at once. The only new stored value is `TV_SETUP_STARTED`.
- With animations off in the TV's settings, every change is immediate, without sweep and confetti.
- The phone and desktop apps look and behave exactly as before.
- No database version changes, no Supabase tables, no new messages between phone and TV.
- Locked lists (`useBiometric`) never appear on the TV.
- Ask the user before any device session that isn't the TV emulator, and use `adb -s <serial>`.
- Don't merge anything. End commit messages with the session's attribution lines.
- After each task, report the remaining time estimate and the clock time.

## Decisions the spec leaves open

| Decision | Why |
|---|---|
| One navigation key for all steps, and the step in `TvOnboarding` | Shapes and rows can only move between steps on one page. Android's install pages can end the activity, and a Koin single survives that |
| The started mark wins over `hasGoneThroughOnboarding` | A restored backup can set the second one in the middle of the setup. The phone's backup code stays as it is |
| The new colors are made before the sweep starts, and shown without waiting for the store | Writing and reading back takes longer than a frame, so the circle would open onto the old colors |
| `ColorSweepHost` stays in `kmpuiviews:feature:onboarding` | It is public, and the TV already gets that module through `kmpuiviews:shell` |

## Review Focus

- **The app is closed after an extension was installed, but before the end:** Welcome comes again, not Home. (Task 2)
- **Fast presses:** OK twice on Next moves one step, and moving quickly over the colors starts one sweep. (Tasks 1 and 2)
- **Android refuses to ask for notifications anymore:** the row leads to the TV's settings, and Next still goes on. (Task 5)
- **A backup with settings is restored in the middle:** look, player style and the setup itself stay as they were. (Task 4)
- **The setup is run again on a TV with a full library:** nothing is lost, and closing the app doesn't bring the first run back. (Task 7)

---

### Task 1: The theme changes with a sweep

**Files:**
- Modify: `T/ui/TvAppearance.kt`, `T/ui/TvTheme.kt` or the root that calls it, `T/settings/sections/AppearanceSection.kt`
- Test: `ui/TvAppearanceTest.kt`, `settings/AppearanceSectionTest.kt`

**Interfaces — Consumes:** `ColorSweepHost`, `LocalColorSweep`, `onboardingReducedMotion()` from `com.programmersbox.kmpuiviews.presentation.onboarding.motion`.

**Produces:**

```kotlin
data class TvLook(val theme: TvThemeColor, val custom: TvCustomColor, val amoled: Boolean)

// in TvAppearance
val look: TvLook
/** Shows [look] at once and stores it. A stored value that comes in later and is the same changes nothing. */
suspend fun change(look: TvLook, from: Offset?, sweep: ((Offset, () -> Unit) -> Unit)?)

/** Changes the look with a sweep from the middle of the item that has focus. */
@Composable internal fun rememberLookChange(): (TvLook) -> Unit
```

- [ ] **Step 1: Write the failing tests.**

| Test | Asserts |
|---|---|
| `the_new_colors_are_there_when_the_sweep_starts` | when the host applies the change, `colors` is the new scheme in the same frame, with a store that takes 500 ms to write |
| `the_store_follows` | theme, custom color and AMOLED are stored; the value coming back doesn't make a second change |
| `a_failed_write_shows_what_is_stored` | the look goes back to the stored one |
| `from_the_item_with_focus` | the sweep's origin is the middle of the focused item in root coordinates |
| `a_second_change_ends_the_first` | the last look wins, and nothing of the first stays on screen |
| `reduced_motion` | the look changes at once, and nothing is captured |
| `settings_use_it` | theme, custom color and AMOLED in Appearance sweep; focus stays on the row |

- [ ] **Step 2: Run the TV tests.** `./gradlew :animeworldtv:testNoFirebaseDebugUnitTest`. Expected: FAIL to compile.
- [ ] **Step 3: Implement.** The host goes around everything the app draws, side menu included, and inside the color vision effect, or the frozen picture would be corrected twice. Colors are made on `Dispatchers.Default` before the sweep. The look is never changed while the player is open.
- [ ] **Step 4: Run the TV tests.** Expected: PASS.
- [ ] **Step 5: Commit.** `feat(tv): sweep in a new theme`

---

### Task 2: The steps, and plugging in sources

**Files:**
- Create: `T/onboarding/{TvOnboarding,OnboardingScreen,OnboardingFrame,SourcesStep}.kt`
- Modify: `T/setup/SetupPages.kt`, `T/setup/SetupScreen.kt`, `T/shell/TvNavGraph.kt`, `T/GenericAnimeTv.kt`, `datastore/src/commonMain/kotlin/com/programmersbox/datastore/DataStoreHandling.kt` (`TV_SETUP_STARTED`, also in `deviceOnlyKeys`)
- Delete: `SetupExtensionsKey`, `SetupStyleKey`, `SetupStyleScreen`
- Test: `onboarding/{TvOnboardingTest,OnboardingScreenTest,SourcesStepTest}.kt`, `setup/{NewTvTest,SetupScreenTest}.kt`

**Interfaces — Produces:**

```kotlin
@Serializable data object OnboardingKey : NavKey

enum class OnboardingStep { Look, Sources, Player, Data, Updates, Tips, Done }

class TvOnboarding(…) {
    val step: StateFlow<OnboardingStep>
    /** The steps of the way the user is on, without [OnboardingStep.Done]. For the progress bar. */
    val way: StateFlow<List<OnboardingStep>>
    fun start(withPhone: Boolean)
    fun next()
    fun back()
    fun skip()
    fun finish()
}

/** What a step shows. A step that isn't in [OnboardingSteps] is left out. */
internal interface StepContent {
    val title: String
    val text: String
    val icon: ImageVector
    val shape: RoundedPolygon
    @Composable fun Rows(modifier: Modifier)
}
internal val OnboardingSteps: Map<OnboardingStep, StepContent>
```

- [ ] **Step 1: Write the failing tests.**

| Test | Asserts |
|---|---|
| `with_the_remote` | Welcome, then every step in the order of the enum; Next has focus on each; OK all the way ends on Home |
| `with_the_phone` | after the phone's setup comes Look; Sources is left out if an extension is installed or being installed; Data is left out only if a backup or a sync account arrived in full |
| `a_part_that_failed_counts_as_missing` | failed, skipped and partly restored each bring the step back |
| `decided_when_it_is_reached` | an extension that finishes during Look leaves Sources out |
| `back` | goes one step back, from the first to Welcome; from a page opened by a row, back to that row |
| `two_presses_move_one_step` | OK twice within the animation moves one step |
| `skip_asks` | the spec's text; "Go on" returns to the button; "Skip" goes to Home and ends the first run |
| `closed_in_the_middle` | with an extension, a favorite and `hasGoneThroughOnboarding` set by a restore, a new process starts at Welcome |
| `a_new_activity_keeps_the_step` | the activity is recreated while an install page is open: same step, same row |
| `a_tv_in_use_never_sees_it` | used TV without marks, and one that finished the first run of plan 4 or 5 |
| `the_phone_comes_in_during_a_step` | its setup opens on top and leads back to the step; something to play leaves the steps underneath |
| `sources_step` | Allow installs, Add a repo, Pick extensions, each with how far it is; the first shows "Allowed" after returning; without an install page the panel says where to look; CloudStream plugins don't need the permission |
| `large_text` | font scale 1.3: nothing is cut off, and the rows scroll to the focus |

- [ ] **Step 2: Run the TV tests.** Expected: FAIL to compile.
- [ ] **Step 3: Implement.** `isNew()` asks in this order: started mark set, then new; `hasGoneThroughOnboarding`, then not new; not used, then set the started mark, new; used, then store as done. Finishing and skipping store as done and clear the started mark, in one edit. `SetupPages.end()` and `endFirstRun()` lead to `start(withPhone = true)`. Between steps the shape morphs, the bar moves on and the rows come in one after another; only the rows take part in the change of content, so that Next keeps its focus.
- [ ] **Step 4: Run the TV tests and `:datastore:jvmTest`,** and build `:animeworld:assembleNoFirebaseDebug`. Expected: PASS.
- [ ] **Step 5: Commit.** `feat(tv): lead a new user through the setup`

---

### Task 3: Look and player

**Files:**
- Create: `T/onboarding/{LookStep,PlayerStep}.kt`
- Modify: `T/settings/sections/AppearanceSection.kt` and `T/settings/PlayerStylePicker.kt` (share rows and style cards), `T/onboarding/TvOnboarding.kt`
- Test: `onboarding/{LookStepTest,PlayerStepTest}.kt`

**Interfaces — Consumes:** `rememberLookChange()`, `PlayerStylePicker`'s cards, `SubtitleStylePage`, plan 5's `ChoiceRow`, `SwitchRow`, `OpenRow`.

- [ ] **Step 1: Write the failing tests.**

| Test | Asserts |
|---|---|
| `resting_chooses` | 500 ms on a color stores it and sweeps; passing over five colors faster than that starts one sweep, for the last; OK is immediate |
| `coming_back_lands_on_the_current_color` | from the rows and from Next; it changes nothing |
| `leaving_before_the_rest` | the step is left within 500 ms: the look stays |
| `custom_shows_its_colors` | the row "Custom color" is there only with Custom |
| `covers_follow_the_card_size` | the sample covers have the size of `TvCardSize` |
| `color_vision_is_one_row` | type, mode and strength are in its panel; not there where `colorVisionSupported()` is false |
| `player_step` | three styles with the current one marked, the subtitle switch, languages, and the subtitle page, which returns to its row |
| `same_as_settings` | each change shows in Settings and the other way round |

- [ ] **Step 2: Run the TV tests.** Expected: FAIL to compile.
- [ ] **Step 3: Implement.** The sample covers are drawn. No row is written twice: Settings and the steps call the same function for it.
- [ ] **Step 4: Run the TV tests.** Expected: PASS.
- [ ] **Step 5: Commit.** `feat(tv): choose the look and the player during setup`

---

### Task 4: Bring your data

**Files:**
- Create: `T/onboarding/DataStep.kt`
- Modify: `T/data/RestoreScreen.kt` (its parts can start switched off), `T/shell/TvNavGraph.kt`
- Test: `onboarding/DataStepTest.kt`, `data/RestoreScreenTest.kt`

**Interfaces — Consumes:** plan 5's `SignInScreen`, `RestoreScreen`, `AuthViewModel.authState`, `SyncViewModel.syncState`; plan 4's `PullFirstEngine`.

- [ ] **Step 1: Write the failing tests.**

| Test | Asserts |
|---|---|
| `both_rows` | sign-in opens plan 5's page with both ways; after it, the row shows the email and the state of the first sync |
| `a_restore_leaves_settings_out` | from this step, the settings parts are switched off and can be switched on; from Settings, the page is as before |
| `restored_settings_dont_end_the_setup` | a backup from a phone that is set up, with settings on: the setup goes on, and theme color and card size stay |
| `restore_after_sign_in` | the sync reads the account before it sends anything |
| `an_error_stays_in_the_row` | sign-in or restore failed: the row says so, and Next goes on |

- [ ] **Step 2: Run the TV tests.** Expected: FAIL to compile.
- [ ] **Step 3: Implement.**
- [ ] **Step 4: Run the TV tests.** Expected: PASS.
- [ ] **Step 5: Commit.** `feat(tv): sign in or restore during setup`

---

### Task 5: Updates, and permission to notify

**Files:**
- Create: `T/onboarding/UpdatesStep.kt`, `T/ui/NotificationAccess.kt`
- Modify: `T/settings/sections/UpdatesSection.kt`, `animeworldtv/src/main/AndroidManifest.xml`
- Test: `onboarding/UpdatesStepTest.kt`, `ui/NotificationAccessTest.kt`, `settings/UpdatesSectionTest.kt`

**Interfaces — Produces:**

```kotlin
@Stable internal class NotificationAccess {
    val isAllowed: Boolean
    /** Asks, or opens the app's page in the TV's settings if Android doesn't ask anymore. [onAnswer] runs after either. */
    fun ask(onAnswer: () -> Unit = {})
}
@Composable internal fun rememberNotificationAccess(): NotificationAccess
```

- [ ] **Step 1: Write the failing tests.**

| Test | Asserts |
|---|---|
| `the_check_hides_its_rows` | off: "How often" and "Show notifications" are gone, and focus stays on the switch |
| `the_row_asks` | Android 13 and newer: the question, then "Allowed"; Android 12 and older: allowed unless the TV has them switched off |
| `next_asks_once` | check on and no answer yet: Next asks, and any answer leads on; not again after Back and Next; not with the check off |
| `refused_for_good` | the row opens the TV's settings page and updates after returning; without such a page, a panel says where to look; Next goes on without asking |
| `answered_after_a_new_activity` | the activity is recreated during the question: the setup is on the same step, and Next works |
| `also_in_settings` | the same row in Updates, below the check |
| `manifest` | the merged manifest of the TV app has no `CAMERA`, `USE_BIOMETRIC` or `USE_FINGERPRINT` |

- [ ] **Step 2: Run the TV tests.** Expected: FAIL.
- [ ] **Step 3: Implement.** Follow `animeworld/shared/.../link/LocalNetworkAccess.kt` for telling "not asked yet" from "refused for good". Before removing the three permissions with `tools:node="remove"`, search for what uses them on the TV. If something does, leave that one and say so in the report.
- [ ] **Step 4: Run the TV tests,** and build `:animeworldtv:assembleNoFirebaseDebug`. Expected: PASS.
- [ ] **Step 5: Commit.** `feat(tv): ask before notifying about new episodes`

---

### Task 6: Three things to try

**Files:**
- Create: `T/onboarding/{TipsStep,SamplePlayer}.kt`
- Test: `onboarding/TipsStepTest.kt`

- [ ] **Step 1: Write the failing tests.**

| Test | Asserts |
|---|---|
| `hold_ok` | holding OK on the sample cover opens the sample menu and checks the first line; a short OK says to hold it; nothing in the menu does anything real, and Back closes it |
| `player_keys` | OK on the second or third line opens the sample player; Left and Right move its bar by 10 seconds and check the second line; Down opens a sample list and checks the third; Back closes the list, then the player, and returns to the line |
| `same_keys_as_the_player` | the sample player gets its actions from `PlayerKeys`, so a changed key changes both |
| `nothing_has_to_be_tried` | Next has focus and works at once |

- [ ] **Step 2: Run the TV tests.** Expected: FAIL to compile.
- [ ] **Step 3: Implement.** The sample player is drawn with the bars of the chosen style. No video and no `ExoPlayer`.
- [ ] **Step 4: Run the TV tests.** Expected: PASS.
- [ ] **Step 5: Commit.** `feat(tv): try the remote during setup`

---

### Task 7: All set, and running it again

**Files:**
- Create: `T/onboarding/DoneStep.kt`
- Modify: `T/settings/sections/AboutSection.kt`, `T/setup/{SetupPages,WelcomeScreen}.kt`, `T/onboarding/TvOnboarding.kt`
- Test: `onboarding/DoneStepTest.kt`, `settings/AboutSectionTest.kt`, `setup/NewTvTest.kt`

**Interfaces — Produces:** `fun SetupPages.runAgain()`; `StepContent.summary(): StepSummary` with `text: String` and `isMissing: Boolean`.

- [ ] **Step 1: Write the failing tests.**

| Test | Asserts |
|---|---|
| `a_line_for_each_step` | what is set now, also for steps that were left out |
| `what_is_missing` | a warning for no sources, and for notifications off while the check is on; none with the check off |
| `ok_goes_back_to_a_step` | the step has "Done" in place of Next and Skip; it and Back return to the line, which is up to date |
| `start_watching` | has focus, goes to Home and ends the first run |
| `confetti_only_with_motion` | not there with reduced motion, and never takes focus |
| `run_setup_again` | Settings, About: opens Welcome on top; the steps show what is set; favorites, extensions, sync and settings are the same after it |
| `back_from_welcome` | returns to the row in About; finishing and skipping go to Home |
| `closed_while_running_again` | the next start opens Home |
| `with_the_phone_again` | the phone's setup works and leads on to Look |

- [ ] **Step 2: Run the TV tests.** Expected: FAIL to compile.
- [ ] **Step 3: Implement.** `runAgain()` never sets the started mark. The phone's `Confetti` can be used if it works without `androidx.compose.material3` on the TV; otherwise draw it.
- [ ] **Step 4: Run the TV tests.** Expected: PASS.
- [ ] **Step 5: Commit.** `feat(tv): sum up the setup and run it again`

---

### Task 8: Help, and checking the whole

**Files:**
- Modify: the TV help page of plan 5's Task 13, `CHANGELOG.md`

- [ ] **Step 1: Update the help page:** the first run with and without a phone, the permissions with what doesn't work without them, and "Run setup again".
- [ ] **Step 2: Add a line to `CHANGELOG.md`** under `[Unreleased]`, in the style of the lines there.
- [ ] **Step 3: Run everything.** `./gradlew jvmTest testAndroidHostTest :animeworldtv:testNoFirebaseDebugUnitTest :animeworldtv:assembleNoFirebaseDebug :animeworldtv:assembleNoFirebaseRelease :animeworld:assembleNoFirebaseDebug :mangaworld:assembleNoFirebaseDebug :novelworld:assembleNoFirebaseDebug --continue`, then `CI=true ./gradlew ciModuleGraph --check`. Expected: PASS.
- [ ] **Step 4: Check on the TV emulator:** a first run with the remote from start to end, one with the stand-in phone, one that is closed in the middle, "Run setup again", the sweep with slowed-down animations, font scale 1.3, and the notification question with "Allow" and "Don't allow".
- [ ] **Step 5: Commit, push and open a pull request into `feature/animeworld-tv`.** Don't merge it.
- [ ] **Step 6: List for the user what only they can check:** the whole setup on a real TV, with a real phone, and the install and notification pages of their TV's maker.
