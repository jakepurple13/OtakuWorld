# Translation Settings Hub, Language Picking and Translate from Downloads — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Add a Translation settings hub with a chapter language-mode setting, add From/To pickers to the
chapter-translation sheet (tap and hold on 文A), and let chapters be translated from the MangaWorld Downloads
screen.

**Architecture:**
- **Hub and setting.** Core settings and the hub screen live in kmpuiviews. MangaWorld turns on the chapter
  section and contributes a "Manga page translation" link through a core `TranslationHubOptions` Koin binding.
- **Requests.** `ChapterTranslateRequests` stops resolving the pair from title prefs. Every run starts from
  auto-detect and the global target. The sheet can change the pair, and the pair is frozen into the queue entry
  (both queues already do this).
- **Downloads.** The Downloads screen builds chapter groups from each chapter folder's `.otaku.json` sidecar
  and calls the same requests controller.

**Tech Stack:** Kotlin Multiplatform, Compose Multiplatform (Material 3), Koin + koin-navigation3, Navigation 3,
DataStore proto, WorkManager (Android queue), kotlinx.coroutines test.

**Spec:** `docs/superpowers/specs/2026-12-11-translation-settings-and-downloads-translate-design.md`. Mockups:
- `/private/tmp/claude-501/-Users-jacobrein-StudioProjects-OtakuWorld/78ddbcf1-c79b-4b1f-9330-5f2d19fd6baf/scratchpad/trflow/index.html`
- `/private/tmp/claude-501/-Users-jacobrein-StudioProjects-OtakuWorld/78ddbcf1-c79b-4b1f-9330-5f2d19fd6baf/scratchpad/dltranslate/index.html` (option D, Row states, Desktop tabs)

## Global Constraints

### Behaviour and copy

- **Modes.** The two modes are *Ask every time* and *Hold to pick*. The default is **Hold to pick**. The mode
  governs chapter translation in Details and Downloads only; the reader's 文A is untouched.
- **Hold to pick.** A tap translates at once from auto-detect (`source = null`) to the default target. A hold
  opens the sheet.
- **Ask every time.** A tap opens the sheet. A hold also opens the sheet.
- **The sheet also always opens** on the first use (`!promptSeen`) and whenever something is missing (models,
  engine, no target).
- **Sheet prefill.** From = Auto-detect, To = the default target (`settings.translationTargetLanguage`).
- **No per-title memory.** The pair picked in the sheet applies to that run only. Nothing is written to title
  prefs.
- **Sheet captions** (exact copy):
  - When To equals the default: `"To is your default (Settings › Translation)"`.
  - Otherwise: `"Just this time · your default stays <English name>"`.
- **Sheet line in Downloads** (exact copy): `"Translates the downloaded pages."`.
- **Mixed-title From label.** With chapters from more than one title, the From label reads `"Auto-detect"`, and
  its list item reads `"Auto-detect (each chapter)"`.
- **Enqueue toast.**
  - Title: `"Translating N chapter"` for N == 1, `"Translating N chapters"` otherwise.
  - Subtitle: `"<From> → <To>"`, plus `" · skipped K"` when K > 0. `<From>` is `"Auto-detect"` or the
    language's English name.
- **Old downloads.** A download with no sidecar shows the tag `"no source info"` and is never enqueued.
- **Desktop right-click.** The menu items are `"Translate chapter"` and `"Cancel translation"`. Both are hidden
  when the chapter has no sidecar.

### Code rules

- **Settings storage.** The proto field is `chapterLanguageMode = 53` in `datastore/src/commonMain/proto/settings.proto`.
  The enum is `ChapterLanguageMode { HoldToPick = 0; AskEveryTime = 1; }`.
- **Module rules.**
  - Features never depend on each other or on the shell.
  - Shared composables go in `:kmpuiviews:designsystem`.
  - Every lazy item uses `Modifier.animateItem()`.
- **Bottom sheet.** The phone sheet uses `rememberModalBottomSheetState(skipPartiallyExpanded = true)`. Desktop
  uses an `AlertDialog`.
- **Commits** end with `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`. Never commit
  `mangaworld/google-services.json`.

## Review Focus

1. **A chapter queued or running when Delete is confirmed from Downloads.** The translation must be cancelled
   before the folder goes. No "Translation failed" notification may appear, and no `.translated/` folder may be
   recreated. Test: Task 7, `delete_cancelsTranslationFirst`.
2. **A mixed selection where some chapters have no sidecar.** The sidecar-less chapters are skipped and counted
   in the toast. The others still enqueue, grouped per title. Test: Task 7, `translateSelected_groupsByTitle_skipsNoSidecar`.
3. **Picking a To different from the default in the sheet.** The run uses the picked To. The default setting is
   unchanged afterwards, and no title pref is written. Test: Task 4, `confirm_usesPickedPair_keepsDefault`.
4. **Changing From in the sheet to a language whose models are missing.** The missing-model rows refresh for the
   new From, and Translate stays disabled until they're downloaded. Test: Task 4, `setLanguages_refreshesMissing`.
5. **A chapter already translated into the picked To.** It is skipped silently. Only when every chapter is
   skipped this way does the existing "already in <language>" notice show. Test: Task 4,
   `request_skipsAlreadyTranslatedInPickedTarget`.

---

### Task 1: Language-mode setting, hub view model and hub screen

**Files:**
- Modify: `datastore/src/commonMain/proto/settings.proto` (enum + field 53)
- Modify: `datastore/src/commonMain/kotlin/com/programmersbox/datastore/SettingsHandling.kt` (next to `translationTargetLanguage`, L224)
- Create: `kmpuiviews/src/commonMain/kotlin/com/programmersbox/kmpuiviews/translation/TranslationHubOptions.kt`
- Modify: `kmpuiviews/src/commonMain/kotlin/com/programmersbox/kmpuiviews/presentation/Screen.kt` (inside `Settings`, after `Translation` L51)
- Modify: `kmpuiviews/src/commonMain/kotlin/com/programmersbox/kmpuiviews/presentation/navactions/NavigationActions.kt` (L76) and `Navigation3Actions.kt` (L216)
- Modify: `kmpuiviews/feature/quickactions/src/commonTest/.../QuickActionsViewModelTest.kt` (fake NavigationActions, L165)
- Create: `kmpuiviews/feature/settings/src/commonMain/kotlin/com/programmersbox/kmpuiviews/presentation/settings/translationhub/TranslationHubViewModel.kt`
- Create: `kmpuiviews/feature/settings/src/commonMain/kotlin/com/programmersbox/kmpuiviews/presentation/settings/translationhub/TranslationHubScreen.kt`
- Test: `kmpuiviews/feature/settings/src/jvmTest/kotlin/com/programmersbox/kmpuiviews/presentation/settings/translationhub/TranslationHubViewModelTest.kt`

**Interfaces:**
- Produces:
  - `NewSettingsHandling.chapterLanguageMode: ProtoStoreHandler<ChapterLanguageMode>` (default `HoldToPick`).
  - `data class TranslationHubLink(val title: String, val subtitle: String, val key: NavKey)`.
  - `data class TranslationHubOptions(val chapterLanguageMode: Boolean = false, val links: List<TranslationHubLink> = emptyList())`.
    The hub reads it with `getKoin().getOrNull<TranslationHubOptions>() ?: TranslationHubOptions()`.
  - `Screen.Settings.TranslationModels : Screen("translation_models")`.
  - `NavigationActions.translationModels()` and `NavigationActions.navigateTo(key: NavKey)`.
  - `class TranslationHubViewModel(settings: NewSettingsHandling) : ViewModel()`:
    - `val state: StateFlow<TranslationHubState>`, where
      `data class TranslationHubState(val mode: ChapterLanguageMode, val target: TranslationLanguage)`.
    - `fun setMode(mode: ChapterLanguageMode)`.
    - `fun setTarget(code: String)`.
  - `@Composable fun TranslationHubScreen(vm: TranslationHubViewModel = koinViewModel())`.

- [ ] **Step 1: Write the failing test.** `TranslationHubViewModelTest` uses
      `createTestNewSettingsHandling()`, `Dispatchers.setMain`, and `clearAndJoin()` before `resetMain`, per the
      project's VM test rules.
  ```kotlin
  @Test fun defaults_holdToPick_english() = runTest {
      val vm = TranslationHubViewModel(settings)
      val s = vm.state.first { it.target.code.isNotEmpty() }
      assertEquals(ChapterLanguageMode.HoldToPick, s.mode)
      assertEquals("en", s.target.code)
  }
  @Test fun setMode_and_setTarget_persist() = runTest {
      val vm = TranslationHubViewModel(settings)
      vm.setMode(ChapterLanguageMode.AskEveryTime); vm.setTarget("es")
      assertEquals(ChapterLanguageMode.AskEveryTime, settings.chapterLanguageMode.asFlow().first { it == ChapterLanguageMode.AskEveryTime })
      assertEquals("es", settings.translationTargetLanguage.asFlow().first { it == "es" })
  }
  ```
- [ ] **Step 2: Run the test and confirm it fails.** Run
      `./gradlew :kmpuiviews:feature:settings:jvmTest --tests "*TranslationHubViewModelTest"`. Expected: FAIL,
      because the code doesn't compile (unresolved `chapterLanguageMode`).
- [ ] **Step 3: Add the setting.**
  - Add the proto enum and field 53.
  - Add `chapterLanguageMode` as a `ProtoStoreHandler`, the same pattern as `translationTargetLanguage`, with
    `defaultValue = ChapterLanguageMode.HoldToPick`.
- [ ] **Step 4: Add the core navigation pieces.**
  - Add `TranslationHubOptions` and `TranslationHubLink`, and the `TranslationModels` key.
  - Add both NavigationActions methods: `translationModels()` navigates to `Screen.Settings.TranslationModels`,
    and `navigateTo(key)` navigates to `key`.
  - Add the methods to the quick-actions fake.
- [ ] **Step 5: Implement the view model and the screen.**
  - **View model:** `TranslationHubViewModel`.
  - **Screen layout** (mirrors the trflow mockup, step 2): a Scaffold with a back arrow and the title
    "Translation". Under it:
    - **"Chapter translation" section,** shown only when `options.chapterLanguageMode`:
      - a label "Choosing languages";
      - a `SingleChoiceSegmentedButtonRow` with "Ask every time" and "Hold to pick";
      - a helper line that changes with the choice, using the mockup's copy.
    - **"Translate to" row,** always shown. It shows the target's English name and opens the existing
      `LanguagePicker` from `translationmodels/TranslationSheetParts.kt`, which calls `vm.setTarget`.
    - **"More" section:**
      - The "Translation models" row (subtitle "Language packs for translating text") calls
        `navActions.translationModels()`.
      - Then one row per `options.links` entry calls `navActions.navigateTo(link.key)`.
  - Register `viewModelOf(::TranslationHubViewModel)` wherever `TranslationViewModel` is registered.
- [ ] **Step 6: Run the test and confirm it passes.** Run the Step 2 command. Expected: PASS.
- [ ] **Step 7: Commit** with `feat(settings): Translation hub with chapter language mode`.

### Task 2: Wire the hub into Settings and turn Translation models into a page

**Files:**
- Modify: `kmpuiviews/feature/settings/.../settings/SettingScreen.kt` (a row after Integrations, ~L204-214)
- Modify: `kmpuiviews/feature/settings/.../integrations/IntegrationsScreen.kt` (remove the L46 and L58-63 translation row)
- Modify: `kmpuiviews/feature/settings/.../translationmodels/TranslationScreen.kt`:
  - `showTranslationScreen()` becomes `TranslationModelsScreen()` (a page).
  - Remove the `TargetLanguageCard` item at L178 and the `sections` param.
- Modify: `kmpuiviews/shell/src/commonMain/.../navigation/Nav3Graph.kt`: add
  `detailEntry<Screen.Settings.Translation> { TranslationHubScreen() }` next to Integrations (L376).
- Modify: `kmpuiviews/shell/src/androidMain/kotlin/com/programmersbox/kmpuiviews/di/ViewModelModule.android.kt`:
  `navigation<Screen.Settings.TranslationModels>(metadata = ListDetailSceneStrategy.detailPane(SettingsSceneKey)) { TranslationModelsScreen() }`
- Modify: `kmpuiviews/shell/src/jvmMain/.../di/ViewModelModule.jvm.kt:30`: re-key `DesktopTranslationScreen()` to
  `Screen.Settings.TranslationModels`.
- Modify: `kmpuiviews/feature/translation/src/jvmMain/.../ui/DesktopTranslationScreen.kt` and
  `DesktopTranslationViewModel.kt`:
  - Remove the target-language picker and its `setTarget` (L162).
  - Remove the `sections` param.
- Delete: `kmpuiviews/src/commonMain/.../translation/TranslationSettingsSection.kt`,
  `TranslationScreenSectionsTest.kt` and `DesktopTranslationScreenSectionsTest.kt`. Their only provider moves to
  a page in Task 3.
- Modify: `kmpuiviews/shell/src/jvmMain/.../tabs/TabKeys.kt:52`: add `Screen.Settings.TranslationModels` beside `Translation`.
- Modify: `kmpuiviews/feature/settings/.../search/SettingsScreenDisplayNames.kt:32`: add
  `Screen.Settings.TranslationModels -> "Translation models"`.
- Modify: `kmpuiviews/src/commonMain/.../Platform.kt:105` and its actuals: delete `hasTranslationSettingsPage`
  (Integrations was its only user).
- Modify: `navgraph/overrides/*.navgraph` as `:navgraph:jvmTest` demands.
- Test: `SettingsScreenDisplayNamesTest.kt`, `TabKeysTest.kt`, `RepoGraphTest`.

**Interfaces:**
- Consumes from Task 1: `TranslationHubScreen`, `Screen.Settings.TranslationModels`,
  `NavigationActions.translationModels()`, `NewSettingsHandling.chapterLanguageMode`.
- Produces: `@Composable fun TranslationModelsScreen(vm: TranslationViewModel = koinViewModel())`, a Scaffold
  with a back arrow, the title "Translation models", and today's `MainList` content.

- [ ] **Step 1: Write the failing tests.**
  - In `SettingsScreenDisplayNamesTest`, assert
    `assertEquals("Translation models", displayName(Screen.Settings.TranslationModels))` (match the file's
    existing helper).
  - In `TabKeysTest`, assert `Screen.Settings.TranslationModels` maps to `TabKey.Settings`.
- [ ] **Step 2: Run them and confirm they fail.** Run
      `./gradlew :kmpuiviews:feature:settings:jvmTest --tests "*SettingsScreenDisplayNamesTest" :kmpuiviews:shell:jvmTest --tests "*TabKeysTest"`.
      Expected: FAIL.
- [ ] **Step 3: Make the code changes listed under Files.**
  - **Settings row.** It uses `Icons.Default.Translate`, the title "Translation", and
    `navigationActions::translationSettings`.
  - **Row subtitle.** It reads `"Translate to <English name>"`, plus `" · Hold to pick"` or
    `" · Ask every time"` when `TranslationHubOptions.chapterLanguageMode` is true. It is read from
    `NewSettingsHandling` via `rememberPreference()`.
- [ ] **Step 4: Run the Step 2 command, then `./gradlew :navgraph:jvmTest`.**
  - For any "no way in to <id>" failure, add the edge to the matching override file. Copy the id exactly from
    the failure message, e.g. `edge Settings.Translation -> Settings.TranslationModels : TranslationHubScreen.kt translationModels`
    if the scan misses the call.
  - Expected: PASS for all.
- [ ] **Step 5: Compile both platforms.** Run
      `./gradlew :kmpuiviews:shell:compileKotlinJvm :mangaworld:assembleNoFirebaseDebug :animeworld:assembleNoFirebaseDebug :novelworld:assembleNoFirebaseDebug`.
      Expected: BUILD SUCCESSFUL.
- [ ] **Step 6: Commit** with `feat(settings): Translation row in Settings; models become a page under the hub`.

### Task 3: MangaWorld contributes the chapter section and the Manga page translation page

**Files:**
- Modify: `mangaworld/shared/src/commonMain/kotlin/com/programmersbox/manga/shared/translate/PageTranslationSettings.kt`
  (L217-240)
- Create: `mangaworld/shared/src/commonMain/kotlin/com/programmersbox/manga/shared/translate/MangaPageTranslationScreen.kt`
- Modify: `mangaworld/shared/src/commonMain/kotlin/com/programmersbox/manga/shared/MangaModule.kt` (next to L51)
- Modify: `navgraph/overrides/mangaworld.navgraph`
- Test: `mangaworld/shared/src/jvmTest/kotlin/com/programmersbox/manga/shared/translate/PageTranslationSettingsTest.kt`

**Interfaces:**
- Consumes from Task 1: `TranslationHubOptions` and `TranslationHubLink`.
- Produces:
  - `@Serializable data object MangaPageTranslationRoute : NavKey`.
  - `@Composable fun MangaPageTranslationScreen()`: a Scaffold with a back arrow and the title
    "Manga page translation". Its body is
    `koinInject<PageTranslationSettingsSection>().Content(Modifier.fillMaxWidth())`, scrollable.
  - `PageTranslationSettingsSection` drops `: TranslationSettingsSection` and keeps `@Composable fun Content(modifier)`.
  - `Module.pageTranslationSettings(table)` binds:
    - `single { PageTranslationSettingsSection(table) }`
    - `single { TranslationHubOptions(chapterLanguageMode = true, links = listOf(TranslationHubLink("Manga page translation", "Text finder, readers, cleaner, translated pages", MangaPageTranslationRoute))) }`

- [ ] **Step 1: Write the failing test.** In `PageTranslationSettingsTest`, start a Koin app with
      `module { pageTranslationSettings(table = false) }` plus the fakes the existing tests use, then assert:
  ```kotlin
  val options = koin.get<TranslationHubOptions>()
  assertTrue(options.chapterLanguageMode)
  assertEquals(listOf(MangaPageTranslationRoute), options.links.map { it.key })
  ```
- [ ] **Step 2: Run it and confirm it fails.** Run
      `./gradlew :mangaworld:shared:jvmTest --tests "*PageTranslationSettingsTest"`. Expected: FAIL.
- [ ] **Step 3: Implement the bindings and the screen.**
  - Add the bindings, the route and the screen.
  - Register `navigation<MangaPageTranslationRoute> { MangaPageTranslationScreen() }` in `mangaSharedModule()`.
  - Add `edge Settings.Translation -> MangaPageTranslationRoute : TranslationHubScreen.kt link` to
    `mangaworld.navgraph`. Use the ids the navgraph test prints.
- [ ] **Step 4: Run the tests.** Run the Step 2 command, then `./gradlew :navgraph:jvmTest`. Expected: PASS.
- [ ] **Step 5: Commit** with `feat(mangaworld): Manga page translation page and hub options`.

### Task 4: Requests take a per-run pair, chapter groups and the language mode

**Files:**
- Modify: `mangaworld/pagetranslate/src/commonMain/kotlin/com/programmersbox/manga/pagetranslate/chapter/ChapterTranslator.kt`
  (beside `pairFor` L71)
- Modify: `mangaworld/shared/src/commonMain/kotlin/com/programmersbox/manga/shared/translate/ChapterTranslateRequests.kt`
- Modify: `mangaworld/shared/src/commonMain/kotlin/com/programmersbox/manga/shared/translate/ChapterTranslateQueue.kt` (L17)
- Modify: `mangaworld/shared/src/androidMain/.../translate/WorkManagerChapterTranslateQueue.kt`
  (`cancelNow` L149 becomes the override)
- Modify: `mangaworld/shared/src/commonMain/kotlin/com/programmersbox/manga/shared/GenericSharedManga.kt` (L120)
- Test: `mangaworld/pagetranslate/src/jvmTest/.../chapter/ChapterTranslatorTest.kt`,
  `mangaworld/shared/src/jvmTest/.../translate/ChapterTranslatePromptTest.kt`, `ChapterTranslateFakes.kt`

**Interfaces:**
- Produces in `ChapterTranslator`:
  - `suspend fun defaultPair(itemUrl: String): ChapterPair?`. Its value is
    `ChapterPair(source = null, target = <global target or return null>, style = title?.style ?: LetterStyle())`.
  - `suspend fun missingFor(source: String?): List<ModelFile>`, which uses `scriptsFor(source)` and the
    `models.missing` used by `setupNeed`.
- Produces in `ChapterTranslateSetup`, replacing `pairFor` and `missingModels`:
  - `suspend fun defaultPair(itemUrl: String): ChapterPair?`
  - `suspend fun missingModels(source: String?): List<ModelFile>`
  - `suspend fun askEveryTime(): Boolean`, which reads `settings.chapterLanguageMode`.
    `DefaultChapterTranslateSetup` gains a `settings: NewSettingsHandling` constructor parameter.
- Produces in `ChapterTranslateRequests.kt`:
  - `data class ChapterGroup(val chapters: List<KmpChapterModel>, val mangaTitle: String, val itemUrl: String)`.
  - `data class ChapterPrompt(val groups: List<ChapterGroup>, val pair: ChapterPair?, val defaultTarget: String?, val missing: List<ModelFile>, val engineReady: Boolean, val downloaded: Boolean, val skipped: Int)`:
    - `val chapterCount: Int` is the total of the groups' chapter counts.
    - `val ready: Boolean` keeps today's meaning.
  - `ChapterTranslateRequests`:
    - `fun request(chapters: List<KmpChapterModel>, mangaTitle: String, itemUrl: String, pick: Boolean = false)`.
      The `sourceLang` parameter is removed.
    - `fun requestGroups(groups: List<ChapterGroup>, pick: Boolean, downloaded: Boolean, skippedNoSource: Int)`.
    - `fun setLanguages(source: String?, target: String)` updates the open prompt's pair and refreshes
      `missing`.
    - `suspend fun cancelNow(chapterUrl: String)`.
- Produces in `ChapterTranslateQueue`: `suspend fun cancelNow(chapterUrl: String) = cancel(chapterUrl)` (default).
  The Android queue overrides it with its existing `cancelNow`.
- Produces in `KmpGenericInfo` (`kmpuiviews/src/commonMain/.../GenericInfo.kt:125`):
  `fun translateChapters(chapters, infoModel, pick: Boolean = false)`. `GenericSharedManga` forwards `pick`;
  `FakeKmpGenericInfo` (`kmpuiviews/testing/src/jvmMain/.../testing/Fakes.kt:128`) matches the new signature.

**Behaviour of `requestGroups`** (`request` is `requestGroups(listOf(ChapterGroup(...)), pick, downloaded = false, skippedNoSource = 0)`):
1. `pair = setup.defaultPair(groups.first().itemUrl)`.
2. For each group, compute the chapters to enqueue (`rest`):
   - drop the chapters whose url is queued or running (queue rows);
   - drop the chapters whose `storedTargets[url] == pair.target`.
3. Decide whether to open the sheet. The prompt opens when any of these holds:
   - `pick`;
   - `setup.askEveryTime()`;
   - `!setup.promptSeen()`;
   - `!prompt.ready`.
4. When the sheet doesn't open, enqueue each group's `rest` with `pair`.
5. `confirm()` enqueues with the prompt's current pair.
   - The skips are recomputed against that pair's target.
   - It calls `markPromptSeen()`.
   - It never writes title prefs or the global target.
6. Notices:
   - When every chapter is already in the target, show the existing `alreadyTranslated` notice and do nothing
     else.
   - Otherwise show `notifier.success(title, subtitle)`, using the Global Constraints copy.
   - K is the number of chapters skipped as done, plus those skipped as running, plus `skippedNoSource`.

- [ ] **Step 1: Write the failing tests.**
  - In `ChapterTranslatorTest`:
    - `defaultPair_isAutoDetectToGlobalTarget`. With a title pref of `ja→es`, it asserts
      `ChapterPair(null, "en", style)` when the global target is "en".
    - `missingFor_null_needsEveryScript`. It asserts the union of the models for `SourceScript.Japanese` and
      `SourceScript.PaddleBuiltIn`.
  - In `ChapterTranslatePromptTest`, update `FakeChapterSetup` to the new members (`defaultPair` returns `pair`;
    `missingModels(source)` returns `missing`; `ask = false`), then add these tests:
  ```kotlin
  @Test fun holdToPick_tap_enqueuesAutoToDefault_noPrompt()  // seen=true, ask=false, pick=false -> queue.enqueued.single().second == ChapterPair(null,"en",LetterStyle()); prompt.value == null
  @Test fun askEveryTime_tap_opensPrompt()                    // ask=true -> prompt.value != null, nothing enqueued
  @Test fun pick_opensPrompt_evenWhenReady()                  // pick=true -> prompt.value != null
  @Test fun confirm_usesPickedPair_keepsDefault()             // setLanguages("ja","es"); confirm() -> enqueued pair == ChapterPair("ja","es",LetterStyle()); setup.defaultPair still target "en"; no title-pref write (FakeChapterSetup records none)
  @Test fun setLanguages_refreshesMissing()                   // fake missingModels("ko") = listOf(modelFile("ko")) -> after setLanguages("ko","en") prompt.missing == that list and ready == false
  @Test fun request_skipsAlreadyTranslatedInPickedTarget()    // stored = {url1:"en"}; request [1,2] -> only 2 enqueued; request [1] alone -> notifier info "already in English", nothing enqueued
  @Test fun requestGroups_enqueuesOncePerTitle_toastCountsSkips() // two groups (A:[1,2], B:[3]), skippedNoSource=1 -> two enqueue calls (A then B) with same pair; notifier.success title "Translating 3 chapters", subtitle "Auto-detect → English · skipped 1"
  ```
- [ ] **Step 2: Run the tests and confirm they fail.** Run
      `./gradlew :mangaworld:pagetranslate:jvmTest --tests "*ChapterTranslatorTest" :mangaworld:shared:jvmTest --tests "*ChapterTranslatePromptTest"`.
      Expected: FAIL (compile errors).
- [ ] **Step 3: Implement the Interfaces and the Behaviour above.**
  - `ChapterTranslatePrompt.kt` keeps compiling: read `prompt.groups.first().chapters` where it used
    `prompt.chapters`. Task 5 reworks the UI.
  - Update `ChapterTranslationStatesTest` and any other test that builds `ChapterTranslateRequests` or
    `ChapterPrompt` so they compile.
- [ ] **Step 4: Run all the module tests.** Run
      `./gradlew :mangaworld:pagetranslate:jvmTest :mangaworld:shared:jvmTest :kmpuiviews:feature:details:jvmTest`.
      Expected: PASS.
- [ ] **Step 5: Commit** with `feat(mangaworld): per-run language pair, chapter groups and language mode in chapter requests`.

### Task 5: From/To pickers in the chapter sheet

**Files:**
- Modify: `mangaworld/shared/src/commonMain/kotlin/com/programmersbox/manga/shared/translate/ChapterTranslatePrompt.kt`
  (`ChapterTranslatePrompt` L76, `PromptTitle` L136, `PromptBody` L147-185)
- Test: `mangaworld/shared/src/jvmTest/kotlin/com/programmersbox/manga/shared/translate/ChapterTranslatePromptUiTest.kt` (create)

**Interfaces:**
- Consumes from Task 4: `ChapterPrompt` and `ChapterTranslateRequests.setLanguages`.
- Produces: `ChapterTranslatePrompt(prompt, progress, error, asDialog, onDownload, onTranslate, onCancel, onOpenTranslationSettings, onLanguages: (source: String?, target: String) -> Unit)`.
  `ChapterTranslatePromptHost` passes `requests::setLanguages`.
- Produces these tags: `CHAPTER_PROMPT_FROM_TAG = "chapterPromptFrom"`, `CHAPTER_PROMPT_TO_TAG = "chapterPromptTo"`.

- [ ] **Step 1: Write the failing UI tests.** Use `runComposeUiTest`, the pattern of the existing
      `ChapterTranslatePromptTest` UI tests if any, else the project's `:kmpuiviews:testing` setup.
  ```kotlin
  @Test fun title_countsAllGroups()          // groups of 2 + 1 chapters -> "Translate 3 chapters" shown
  @Test fun from_autoDetect_to_default()     // pair(null,"en"), defaultTarget "en" -> From shows "Auto-detect", To shows "English", caption "To is your default (Settings › Translation)"
  @Test fun pickTo_callsOnLanguages_andCaptionChanges() // open To, click "Spanish" -> onLanguages(null,"es"); recomposed with pair target "es" -> "Just this time · your default stays English"
  @Test fun downloaded_showsDownloadedLine() // downloaded=true -> "Translates the downloaded pages." shown
  @Test fun mixedTitles_fromItemLabel()      // 2 groups, open From -> "Auto-detect (each chapter)" item exists
  ```
- [ ] **Step 2: Run the tests and confirm they fail.** Run
      `./gradlew :mangaworld:shared:jvmTest --tests "*ChapterTranslatePromptUiTest"`. Expected: FAIL.
- [ ] **Step 3: Implement the sheet changes.**
  - **Pair card.** Replace the "From this title's settings" card with the pair row (mockup step 5): two
    outlined fields, From → To, each tagged. Tapping a field expands an inline list below it.
  - **From list.** Auto-detect first, then the reader's source languages: reuse `FromList(PageLanguages(...))`
    from `reader/translate/TranslateOptions.kt:346`, as `TranslateSetupSheet.kt:150` does.
  - **To list.** `TranslationLanguages.all`, showing each `englishName`.
  - **Caption.** The caption copy from Global Constraints.
  - **Sheet line.** When `downloaded`, the first-time line is the downloaded copy.
  - **Title.** It uses `prompt.chapterCount`.
  - **Keep as is:** the `pair == null` branch, the model rows and the engine branch.
  - **Lists.** Every lazy item gets `Modifier.animateItem()`.
- [ ] **Step 4: Run the tests and confirm they pass.** Run the Step 2 command, then
      `./gradlew :mangaworld:shared:jvmTest`. Expected: PASS.
- [ ] **Step 5: Commit** with `feat(mangaworld): From/To pickers in the chapter translate sheet`.

### Task 6: Shared 文A button with hold, and shared row status, used by Details

**Files:**
- Create: `kmpuiviews/designsystem/src/commonMain/kotlin/com/programmersbox/kmpuiviews/presentation/components/TranslateActionButton.kt`
- Move: `ChapterTrailingStatus`, its private helpers, `statusLine()`, `code()` and `translateArcColor` from
  `kmpuiviews/feature/details/.../details/ChapterTranslationIndicator.kt` to
  `kmpuiviews/designsystem/.../components/ChapterTranslationStatus.kt`, made public.
- Modify: `kmpuiviews/feature/details/.../details/ChapterSelection.kt`:
  - Delete the private `TranslateSelectionButton` (L480); use the new button at L347-370.
  - Delete `SelectionTranslateMode` and use the designsystem one.
- Modify: `kmpuiviews/feature/details/.../details/DetailsScreen.kt`: `DetailsActions.onTranslate` (L477) takes
  `(List<KmpChapterModel>, pick: Boolean)`; L376 passes `pick` to `genericInfo.translateChapters`; the L877 menu
  passes `false`.
- Test: `kmpuiviews/designsystem/src/jvmTest/.../components/TranslateActionButtonTest.kt` (create);
  `ChapterTranslationRowTest.kt` (update the imports).

**Interfaces:**
- Produces in `:kmpuiviews:designsystem`:
  - `enum class SelectionTranslateMode { Hidden, Translate, Cancel }`, moved from details.
  - `@Composable fun TranslateActionButton(mode: SelectionTranslateMode, count: Int, onClick: () -> Unit, onLongClick: () -> Unit, modifier: Modifier = Modifier)`:
    - Lemon filled circle, 文A, ✕ on Cancel. The content descriptions are unchanged from today's button.
    - `combinedClickable` with `onLongClick`; on Cancel, a long-press does nothing.
    - While pressed, a ring around the button fills over `LocalViewConfiguration.current.longPressTimeoutMillis`
      (`animateFloatAsState` on press, driven by `collectIsPressedAsState`). It is skipped under reduced motion.
    - Tooltip text: `"Translate N chapter(s)"` or `"Cancel translation"`.
  - `@Composable fun ChapterTrailingStatus(translation: ChapterTranslationUiState, modifier: Modifier = Modifier, download: @Composable () -> Unit)`
    and `fun ChapterTranslationUiState.statusLine(): String?`, both public.

- [ ] **Step 1: Write the failing tests.**
  ```kotlin
  @Test fun tap_callsOnClick()          // performClick on node with content description of Translate mode -> onClick once, onLongClick 0
  @Test fun longPress_callsOnLongClick() // performTouchInput { longClick() } -> onLongClick once, onClick 0
  @Test fun cancelMode_longPress_noop()  // mode Cancel, longClick -> onLongClick 0
  ```
- [ ] **Step 2: Run the tests and confirm they fail.** Run
      `./gradlew :kmpuiviews:designsystem:jvmTest --tests "*TranslateActionButtonTest"`. Expected: FAIL.
- [ ] **Step 3: Implement the button, move the code and rewire Details.**
  - **Selection bar.** A long-press calls `detailsActions.onTranslate(selected, true)`, a tap calls
    `(selected, false)`, and both then call `selection.onClear()`.
  - **Dependency.** If `:kmpuiviews:designsystem` lacks a dependency the moved code needs, add it to that
    module's `build.gradle.kts`. Then run `CI=true ./gradlew ciModuleGraph` and commit `ci/module-graph.json`.
- [ ] **Step 4: Run the tests.** Run
      `./gradlew :kmpuiviews:designsystem:jvmTest :kmpuiviews:feature:details:jvmTest :mangaworld:shared:jvmTest`.
      Expected: PASS.
- [ ] **Step 5: Commit** with `feat(details): hold 文A to pick languages; shared translate button and row status`.

### Task 7: Downloads view model: translate, states and cancel on delete

**Files:**
- Modify: `mangaworld/shared/src/commonMain/kotlin/com/programmersbox/manga/shared/downloads/DownloadViewModel.kt`
- Modify: `mangaworld/shared/src/commonMain/kotlin/com/programmersbox/manga/shared/MangaModule.kt`:
  `viewModelOf(::DownloadViewModel)` becomes `viewModel { DownloadViewModel(get(), get(), get(), getOrNull()) }`.
- Modify: `mangaworld/shared/src/commonMain/kotlin/com/programmersbox/manga/shared/translate/ChapterTranslateRequests.kt`
- Create: `mangaworld/shared/src/commonMain/kotlin/com/programmersbox/manga/shared/downloads/DownloadTranslate.kt`
- Test: `mangaworld/shared/src/jvmTest/kotlin/com/programmersbox/manga/shared/downloads/DownloadTranslateTest.kt` (create)

**Interfaces:**
- Consumes from Task 4: `ChapterGroup`, `requestGroups` and `cancelNow`.
- Produces in `DownloadTranslate.kt` (pure, internal):
  - `internal data class DownloadTranslatePlan(val groups: List<ChapterGroup>, val skippedNoSource: Int)`.
  - `internal fun planTranslate(selection: Set<String>, downloaded: Map<String, Map<String, List<DownloadedChapters>>>, sidecars: Map<String, DownloadSidecar?>): DownloadTranslatePlan`:
    - It groups by `(folderName, sidecar.itemUrl)` in the order of `downloaded`.
    - Each chapter is `KmpChapterModel(sidecar.chapterName, sidecar.chapterUrl, "", sidecar.itemUrl, DownloadedChapterSource)`.
    - `mangaTitle` is `DownloadedChapters.folderName`.
  - `internal object DownloadedChapterSource : KmpApiService { override val baseUrl = "" }`.
  - `internal fun selectionTranslateMode(selection: Set<String>, sidecars: Map<String, DownloadSidecar?>, states: Map<String /*chapterFolder*/, ChapterTranslationUiState>, available: Boolean): SelectionTranslateMode`.
    It returns:
    - `Hidden` when `!available`;
    - `Cancel` when every selected chapter with a sidecar is `Queued`, `Translating` or `WaitingForWifi`;
    - `Translate` otherwise.
- Produces in `ChapterTranslateRequests`:
  - `fun observeFolderStates(folders: Flow<Map<String /*chapterUrl*/, String /*chapterFolder*/>>): Flow<Map<String /*chapterUrl*/, ChapterTranslationUiState>>`.
  - It uses `queue.observe()`, `storedTargets(folders)` on `io` and `mergeTranslationStates`.
  - The stored targets are re-read when `folders` changes and whenever a queue row turns `Succeeded`.
- Produces in `DownloadViewModel(downloadedMediaHandler, mangaDownloadManager, favoritesRepository, translation: ChapterTranslateRequests?)`:
  - `val translationStates: StateFlow<Map<String /*chapterFolder*/, ChapterTranslationUiState>>`.
  - `fun translateSelected(selection: Set<String>, pick: Boolean)`.
  - `fun cancelTranslation(selection: Set<String>)`.
  - `val canTranslate: Boolean`, which is `translation?.available == true`.
  - `delete` and `deleteChapters` first call `translation?.cancelNow(sidecar.chapterUrl)` for every chapter that
    has a sidecar, then delete.

- [ ] **Step 1: Write the failing tests** with the fakes from `ChapterTranslateFakes.kt`, building
      `ChapterTranslateRequests` as `ChapterTranslatePromptTest` does:
  ```kotlin
  @Test fun translateSelected_groupsByTitle_skipsNoSidecar() // folders: A/c1 (sidecar itemUrl ia), A/c2 (no sidecar), B/c3 (sidecar ib) -> plan.groups == [A:[c1], B:[c3]] with mangaTitle "A","B"; skippedNoSource == 1
  @Test fun plan_chapterNameMatchesFolderLookup()            // sidecar chapterName "Ch. 4: Start?" -> chapter.name == that name (sanitize() of it == the folder's name, so getDownloadedChapterPath finds it)
  @Test fun mode_cancelWhenAllRunning_translateOtherwise()   // states Translating for every selected sidecar chapter -> Cancel; one None -> Translate; available=false -> Hidden
  @Test fun delete_cancelsTranslationFirst()                 // FakeChapterQueue records an ordered event log; VM.deleteChapters on a running chapter -> "cancel:<url>" logged before the handler's delete call
  @Test fun folderStates_mapsQueueAndStore()                 // queue row Translating for url1, stored {url2:"en"} -> {url1: Translating, url2: Translated("en")}
  ```
- [ ] **Step 2: Run the tests and confirm they fail.** Run
      `./gradlew :mangaworld:shared:jvmTest --tests "*DownloadTranslateTest"`. Expected: FAIL.
- [ ] **Step 3: Implement the Interfaces above.**
  - `translateSelected` calls
    `translation.requestGroups(plan.groups, pick, downloaded = true, plan.skippedNoSource)`.
  - When `plan.groups` is empty, it shows `notifier.info("Nothing to translate", "Skipped N without source info")`
    through the requests' notifier. Add `fun notifyNothingToTranslate(skipped: Int)` to `ChapterTranslateRequests`
    for this.
- [ ] **Step 4: Run the module tests.** Run `./gradlew :mangaworld:shared:jvmTest`. Expected: PASS.
- [ ] **Step 5: Commit** with `feat(mangaworld): Downloads translate planning, row states and cancel-before-delete`.

### Task 8: Downloads UI: 文A in the bar, row states, header summary and desktop menu

**Files:**
- Modify: `mangaworld/shared/src/commonMain/kotlin/com/programmersbox/manga/shared/downloads/DownloadScreen.kt`:
  - `SelectionBar` (L318; action row L359-398; call site L282-296).
  - `ChapterItem` (L692; header around the manga row; chapter `ListItem` L910).
  - Render `DialogSetups`-equivalent: `ChapterTranslatePromptHost(requests, asDialog = <desktop>, onOpenTranslationSettings = navigationActions::translationSettings)`
    when `translation != null`.
- Modify: `mangaworld/shared/src/commonMain/kotlin/com/programmersbox/manga/shared/downloads/DownloadChapterMenu.kt`
  and its jvm/android/ios actuals.
- Test: `mangaworld/shared/src/jvmTest/kotlin/com/programmersbox/manga/shared/downloads/DownloadTranslateUiTest.kt` (create)

**Interfaces:**
- Consumes:
  - From Task 6: `TranslateActionButton`, `ChapterTrailingStatus` and `statusLine()`.
  - From Task 7: the `DownloadViewModel` members and `selectionTranslateMode`.
- Produces:
  - `SelectionBar(..., translateMode: SelectionTranslateMode, onTranslate: (pick: Boolean) -> Unit, onCancelTranslate: () -> Unit)`.
  - `DownloadChapterMenu(read, onToggleRead, onDelete, translate: ChapterTranslateMenu?, content)`, with
    `data class ChapterTranslateMenu(val running: Boolean, val onClick: () -> Unit)`.
  - `asDialog` for the prompt: reuse the platform flag the Details host gets (`chapterPromptAsDialog`). Expose it
    as an `internal expect val chapterPromptAsDialogDefault: Boolean` in downloads, with jvm = true and others =
    false.

- [ ] **Step 1: Write the failing UI tests** with `runComposeUiTest`. Render `SelectionBar` and a single
      `ChapterItem` with fake state:
  ```kotlin
  @Test fun bar_showsTranslateBetweenUnreadAndDelete() // translateMode=Translate -> node with content description "Translate 2 chapters" exists; its left bound > Unread's right bound and < Delete's left bound
  @Test fun bar_tap_and_hold()                         // click -> onTranslate(false); longClick -> onTranslate(true)
  @Test fun bar_cancelMode_callsCancel()               // translateMode=Cancel, click -> onCancelTranslate once
  @Test fun row_showsStatusAndBadge()                  // translationStates {folder: Translated("en")} -> text "EN"; {folder: Queued()} -> statusLine text shown
  @Test fun row_noSidecar_showsTag()                   // sidecar null -> "no source info"
  @Test fun header_summarizes()                        // 2 chapters Translated("en") -> header contains "2 in EN"; 1 Translating -> "1 translating"
  ```
- [ ] **Step 2: Run the tests and confirm they fail.** Run
      `./gradlew :mangaworld:shared:jvmTest --tests "*DownloadTranslateUiTest"`. Expected: FAIL.
- [ ] **Step 3: Implement the UI.**
  - **Bar button.** `TranslateActionButton` sits in the action row between Unread and Delete, with no weight
    (fixed 48dp). Read, Unread and Delete keep `weight(1f)`. It is hidden when the mode is `Hidden`.
  - **Bar actions.**
    - `onTranslate(pick)` calls `viewModel.translateSelected(selection, pick)`, then leaves selecting mode.
    - Cancel calls `viewModel.cancelTranslation(selection)`.
  - **Chapter rows.** The `ListItem` trailing content becomes `ChapterTrailingStatus(state) { <existing trailing content> }`.
    - The supporting text shows `state.statusLine()` when it isn't null.
    - It shows `"no source info"` (labelSmall, onSurfaceVariant) when the sidecar is null.
  - **Manga header.** It appends `" · N in <CODE>"` when N > 0 chapters are Translated (the most common code),
    else `" · N translating"` when any are Queued, Translating or WaitingForWifi.
  - **Desktop menu.**
    - The jvm actual adds `ContextMenuItem(if (running) "Cancel translation" else "Translate chapter", onClick)`
      when `translate != null`.
    - The Android and iOS actuals ignore it.
    - The screen passes null when there's no sidecar or `!canTranslate`.
    - Translate runs `translateSelected(setOf(folder), pick = false)`; Cancel runs `cancelTranslation(setOf(folder))`.
- [ ] **Step 4: Run the tests and the builds.** Run
      `./gradlew :mangaworld:shared:jvmTest :mangaworld:assembleNoFirebaseDebug :mangaworld:desktop:compileKotlinJvm`.
      Expected: PASS and BUILD SUCCESSFUL.
- [ ] **Step 5: Commit** with `feat(mangaworld): translate downloaded chapters from the Downloads screen`.
