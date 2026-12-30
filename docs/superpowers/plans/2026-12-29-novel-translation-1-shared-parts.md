# Novel Translation 1: Shared Parts — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Move the parts of MangaWorld's translation that aren't about page images into the `kmpuiviews` modules, with no change to how MangaWorld behaves, so NovelWorld can use them.

**Architecture:** Moves, not rewrites. Language codes, language packs, file helpers and per-title prefs go to core. The 文A button, popover frame and language lists go to `:kmpuiviews:designsystem` with plain parameters in place of manga types. Details gets a separate "show the badge" flag, and the Translation hub gets a slot for an app's own section.

**Tech Stack:** Kotlin Multiplatform, Compose Multiplatform (Material 3), Koin, kotlinx.serialization.

**Spec:** `docs/superpowers/specs/2026-12-29-novel-chapter-translation-design.md` ("What moves out of MangaWorld"). Plan 2 (`2026-12-29-novel-translation-2-reader.md`) depends on this one. This plan is its own pull request.

## Global Constraints

- MangaWorld's translation behaves exactly as before: same copy, test tags, timings, file locations and file contents.
- Existing manga tests change only in imports and names. An assertion that has to change means the move changed behaviour: stop and fix the move.
- `titles.json` and its `-recent-targets.json` keep their paths and JSON shape. There is no migration.
- Features never depend on each other or on shell. Shared composables go in `:kmpuiviews:designsystem`; models and expect/actual go in core.
- No `TODO()` in `iosMain`. iOS actuals that can't work throw `UnsupportedOperationException`, as today.
- Every lazy item keeps `Modifier.animateItem()`.
- Use `git mv` for whole-file moves so history follows. Build with `noFirebase` unless a step says `full`.
- Never print or commit anything from `google-services.json`.

## Review Focus

1. A user with an existing `titles.json` that includes lettering styles: every saved language, style and on/off state still loads. (Task 2)
2. A damaged or half-written `titles.json`: reads as empty and the next save works, as today. (Task 2)
3. An app that shows no chapter translation (AnimeWorld): Details shows neither badge nor Translate. (Task 5)
4. MangaWorld on `noFirebase`: 文A stays hidden and no language pack is ever asked for. (Task 3)
5. Holding 文A must not also toggle translation when the finger lifts. (Task 4)

---

### Task 1: Language codes and language packs in core

**Files:**
- Create: `kmpuiviews/src/commonMain/kotlin/com/programmersbox/kmpuiviews/translation/LanguageCodes.kt`
- Move: `mangaworld/pagetranslate/src/commonMain/.../pagetranslate/LanguagePacks.kt` → `kmpuiviews/src/commonMain/kotlin/com/programmersbox/kmpuiviews/translation/LanguagePacks.kt`
- Modify: `PagePipeline.kt:429-447`, `cache/TitlePrefs.kt` (`AUTO_DETECT`), `TranslateSetupSheet.kt:356`, and every import of the moved names (`git grep -lE "LanguagePacks|TranslatorPack|packLanguageName|packTimeoutMessage|statedLanguage|normalizeLang|primaryLang|isAutoDetect" -- 'mangaworld/*.kt'`)
- Test: `kmpuiviews/src/jvmTest/kotlin/com/programmersbox/kmpuiviews/translation/LanguageCodesTest.kt`

**Interfaces:**
- Produces, all public, package `com.programmersbox.kmpuiviews.translation`:
  - `const val AUTO_DETECT = "auto"`
  - `fun String.normalizeLang(): String`, `fun String.primaryLang(): String`, `fun String.isAutoDetect(): Boolean`, `fun statedLanguage(code: String?): String?`
  - `fun languageName(code: String): String` (the body now at `TranslateSetupSheet.kt:356`)
  - `LanguagePacks`, `TranslatorPack`, `TranslatorPackUnavailable`, `NoLanguagePacks`, `packLanguageName`, `packTimeoutMessage` with unchanged signatures

- [ ] **Step 1: Write the failing test**

```kotlin
class LanguageCodesTest {
    @Test fun `codes are normalized`() = assertEquals("ja-jp", " JA_jp ".normalizeLang())
    @Test fun `aliases use the translator's code`() {
        assertEquals("tl", "fil".primaryLang()); assertEquals("no", "nb-no".primaryLang()); assertEquals("no", "nn".primaryLang())
    }
    @Test fun `multi-language sources state nothing`() {
        listOf(null, "", "all", "other", "multi", "auto").forEach { assertNull(statedLanguage(it)) }
    }
    @Test fun `a regional code still has a name`() {
        assertEquals("Portuguese", languageName("pt-BR")); assertEquals("xx", languageName("xx"))
    }
}
```

- [ ] **Step 2:** Run `./gradlew :kmpuiviews:jvmTest --tests "*LanguageCodesTest"`. Expected: compile failure, unresolved names.
- [ ] **Step 3:** Move the code. Bodies stay as they are. `TitleTranslation.AUTO_DETECT` becomes `const val AUTO_DETECT = com.programmersbox.kmpuiviews.translation.AUTO_DETECT`, so its users don't change. Delete the manga copies.
- [ ] **Step 4:** Run `./gradlew :kmpuiviews:jvmTest --tests "*LanguageCodesTest" :mangaworld:pagetranslate:jvmTest :mangaworld:shared:jvmTest`. Expected: PASS.
- [ ] **Step 5:** Commit: `refactor(translation): move language codes and packs to core`

### Task 2: File helpers and per-title prefs in core

**Files:**
- Move: `CacheFileOps.kt` and its `jvmAndroid`/`ios` actuals from `mangaworld/pagetranslate/.../cache/` → `kmpuiviews/src/{commonMain,usesJvmMain,iosMain}/kotlin/com/programmersbox/kmpuiviews/translation/files/TranslationFiles*.kt`
- Create: `kmpuiviews/src/commonMain/kotlin/com/programmersbox/kmpuiviews/translation/TitleMapFile.kt`
- Modify: `mangaworld/pagetranslate/.../cache/TitlePrefs.kt`, and imports of the helpers in `pagetranslate`
- Test: `kmpuiviews/src/jvmTest/kotlin/com/programmersbox/kmpuiviews/translation/TitleMapFileTest.kt`, and the existing `TitlePrefsTest.kt`

**Interfaces:**
- Produces:
  - package `...kmpuiviews.translation.files`: the thirteen functions of `CacheFileOps.kt`, now public, same signatures. The iOS message becomes "Translation files are not supported on iOS".
  - `class TitleMapFile<T>(file: String, serializer: KSerializer<T>, recentFile: String = file.removeSuffix(".json") + "-recent-targets.json")` with `suspend fun get(itemUrl: String): T?`, `suspend fun set(itemUrl: String, value: T)`, `suspend fun recentTargets(): List<String>`, `suspend fun addRecentTarget(code: String)`, `companion { const val MAX_RECENT = 5 }`
- `TitlePrefs` keeps its constructor and methods and delegates to `TitleMapFile(file, TitleTranslation.serializer(), recentFile)`. `TitleTranslation` stays in manga unchanged, `LetterStyle` included. This is what makes a migration unnecessary.

- [ ] **Step 1: Write the failing tests**

```kotlin
// TitleMapFileTest, with @Serializable data class Sample(val a: Int, val b: String? = null) and a temp directory
@Test fun `values survive a new instance`()            // set("u", Sample(1)); a second TitleMapFile on the same file gets Sample(1)
@Test fun `a damaged file reads as empty and can be saved again`() // file text "{\"u\":"; get("u") == null; set then get returns the value
@Test fun `unknown fields are ignored`()               // {"u":{"a":1,"z":9}} gives Sample(1)
@Test fun `recent targets keep the last five, newest first`() // add en,es,fr,de,it,ja -> [ja,it,de,fr,es]; adding fr again moves it to the front

// TitlePrefsTest, added: the file as MangaWorld v34 writes it
@Test fun `an existing titles file keeps languages, style and on state`() {
    // {"https://m/1":{"enabled":true,"source":"ja","target":"es","style":{"sfx":false,"size":0.7},"remember":false}}
    assertEquals(TitleTranslation(true, "ja", "es", LetterStyle(size = 0.7f, sfx = false), remember = false), prefs.get("https://m/1"))
}
```

- [ ] **Step 2:** Run `./gradlew :kmpuiviews:jvmTest --tests "*TitleMapFileTest" :mangaworld:pagetranslate:jvmTest --tests "*TitlePrefsTest"`. Expected: `TitleMapFileTest` fails to compile. The new `TitlePrefsTest` case must already pass, since it records today's behaviour.
- [ ] **Step 3:** Move the helpers, extract `TitleMapFile` from the body of `TitlePrefs`, and delegate.
- [ ] **Step 4:** Run `./gradlew :kmpuiviews:jvmTest --tests "*TitleMapFileTest" :mangaworld:pagetranslate:jvmTest`. Expected: PASS.
- [ ] **Step 5:** Commit: `refactor(translation): move file helpers and title prefs storage to core`

### Task 3: Platform language packs

**Files:**
- Move: `mangaworld/src/main/java/com/programmersbox/mangaworld/MlKitLanguagePacks.kt` → `UIViews/src/main/java/com/programmersbox/uiviews/translation/MlKitLanguagePacks.kt`
- Move: `mangaworld/desktop/src/jvmMain/.../desktop/BergamotLanguagePacks.kt` → `kmpuiviews/feature/translation/src/jvmMain/kotlin/com/programmersbox/kmpuiviews/translation/bergamot/BergamotLanguagePacks.kt`, with its test to the matching `jvmTest` folder
- Modify: `GenericManga.kt:103`, `mangaworld/desktop/.../main.kt:187`, `UIViews/.../di/KmpInteropModule.kt`, `kmpuiviews/shell/src/jvmMain/.../di/AppModule.jvm.kt`

**Interfaces:**
- Produces: `single<LanguagePacks>` bound for every Android app in `kmpInterop` (`MlKitLanguagePacks(get())`) and for every desktop app in `AppModule.jvm.kt` (`BergamotLanguagePacks(get(), get())`). The two manga bindings are removed.

- [ ] **Step 1:** Move both classes and the test. The class bodies don't change.
- [ ] **Step 2:** Move the bindings.
- [ ] **Step 3:** Run `./gradlew :kmpuiviews:feature:translation:jvmTest --tests "*BergamotLanguagePacksTest" :mangaworld:assembleNoFirebaseDebug :animeworld:assembleNoFirebaseDebug :novelworld:assembleNoFirebaseDebug :mangaworld:desktop:jvmTest`. Expected: BUILD SUCCESSFUL. Any "definition override" for `LanguagePacks` means a binding was left behind.
- [ ] **Step 4:** Commit: `refactor(translation): bind language packs for every app`

### Task 4: Shared 文A button, popover and language lists

**Files:**
- Create in `kmpuiviews/designsystem/src/commonMain/kotlin/com/programmersbox/kmpuiviews/presentation/components/translate/`: `TranslateIconButton.kt`, `TranslatePopover.kt`, `TranslateLanguagePicker.kt`, `TranslateRows.kt`
- Modify: `mangaworld/shared/.../reader/translate/{TranslateButton,TranslateOptions,TranslateSetupSheet}.kt`, `translate/ChapterTranslatePrompt.kt`, `reader/AppBars.kt`, `reader/bar/ReaderBar.kt`
- Test: `kmpuiviews/designsystem/src/jvmTest/.../components/translate/TranslateLanguagePickerTest.kt`, `TranslateIconButtonTest.kt`

**Interfaces:**
- Produces (public):

```kotlin
const val TRANSLATE_LABEL = "文A"          // every test tag constant used by moved code moves too, same values
@Composable fun TranslateIconButton(on: Boolean, onClick: () -> Unit, description: String, modifier: Modifier = Modifier, label: String? = null, onHold: (() -> Unit)? = null)
@Composable fun Modifier.onHold(onHold: (() -> Unit)?): Modifier
@Composable fun TranslateAnchor(popover: @Composable () -> Unit, content: @Composable () -> Unit)
/** The frame only: growth, position, card. */
@Composable fun TranslatePopover(onDismiss: () -> Unit, content: @Composable () -> Unit)

data class LanguageRow(val code: String, val sub: String? = null)
/** [title] null = no header. */
data class LanguageSection(val title: String?, val rows: List<LanguageRow>)

@Composable fun LanguagePairRow(from: String, to: String, swapEnabled: Boolean, onFrom: () -> Unit, onSwap: () -> Unit, onTo: () -> Unit)
@Composable fun FromLanguageList(selected: String?, enabled: Boolean, sections: List<LanguageSection>, onPick: (String?) -> Unit, autoLabel: String = "Auto-detect", headerColor: Color = MaterialTheme.colorScheme.surfaceContainerLow, footer: (@Composable (Modifier) -> Unit)? = null)
@Composable fun ToLanguageList(selected: String?, recentTargets: suspend () -> List<String>, packsNeeded: suspend (List<String>) -> Set<String>, onPick: (String) -> Unit)
@Composable fun OptionRow(...)            // as today
@Composable fun OptionSwitchRow(...)      // as today
@Composable fun LemonButton(text: String, onClick: () -> Unit, enabled: Boolean = true)
sealed interface ToRow; fun toListRows(query: String, recent: List<String>): List<ToRow>
```

- Manga keeps: `translateButtonState`, `translateTargetLabel`, `fromSections`, `FromRow`, `readByUserReader`, `TranslateOptionsContent`, and the setup sheet. Its thin `TranslateIconButton` caller builds the description "Turn off page translation" / "Translate page" as today. `FromList` in manga becomes a wrapper that maps `fromSections` to two `LanguageSection`s ("Your readers", "Built in") and passes the "Need another script? Add a reader in Settings" line as `footer`.
- `Lemon`/`OnLemon` in manga stay, and shared code uses the equal `TranslateLemon`/`TranslateLemonInk`.

- [ ] **Step 1: Write the failing tests**

```kotlin
// TranslateIconButtonTest
@Test fun `a hold calls onHold and not onClick`()        // press past the long-press timeout, release: holds == 1, clicks == 0
@Test fun `a short press clicks`()                        // holds == 0, clicks == 1
// TranslateLanguagePickerTest
@Test fun `auto-detect is first and picks null`()
@Test fun `sections without rows show no header`()
@Test fun `without a target the From list is disabled and says so`() // "Set a target first"
@Test fun `search matches native names and codes`()       // toListRows("日本", emptyList()) and toListRows("ja", ...) both contain Language("ja")
@Test fun `a language that must download says pack needed`()
```

- [ ] **Step 2:** Run `./gradlew :kmpuiviews:designsystem:jvmTest --tests "*components.translate*"`. Expected: compile failure.
- [ ] **Step 3:** Move the code with the signatures above, then point manga at it.
- [ ] **Step 4:** Run `./gradlew :kmpuiviews:designsystem:jvmTest --tests "*components.translate*" :mangaworld:shared:jvmTest`. Expected: PASS, with `TranslateOptionsUiTest`, `TranslateOptionsTest` and `TranslateOverlayUiTest` changed in imports only.
- [ ] **Step 5:** Commit: `refactor(translation): share the translate button, popover and language lists`

### Task 5: Details badge flag and hub section slot

**Files:**
- Modify: `kmpuiviews/src/commonMain/.../GenericInfo.kt:119`, `.../translation/TranslationHubOptions.kt`
- Modify: `kmpuiviews/feature/details/src/commonMain/.../details/{DetailsViewModel,DetailsScreen,DetailsPortrait,DetailsLandscape}.kt`
- Modify: `kmpuiviews/feature/settings/src/commonMain/.../translationhub/TranslationHubScreen.kt`
- Test: `kmpuiviews/feature/details/src/jvmTest/.../ChapterTranslationRowTest.kt`, and the hub's existing test class (or a new `TranslationHubSectionTest.kt` beside it)

**Interfaces:**
- Produces:
  - `KmpGenericInfo.showsChapterTranslationStatus: Flow<Boolean> get() = supportsChapterTranslation`
  - `DetailsViewModel.showTranslationStatus: StateFlow<Boolean>`
  - The chapter row composable gains `showTranslationStatus: Boolean = canTranslate`. It drives the finish flash, the status line and `ChapterTrailingStatus` (`DetailsScreen.kt:886,887,997`). `canTranslate` keeps driving the selection bar and the right-click entries.
  - `TranslationHubOptions(chapterLanguageMode, links, section: (@Composable () -> Unit)? = null)`. The hub shows `section` between the target language row and "More".

- [ ] **Step 1: Write the failing tests**

```kotlin
@Test fun statusWithoutTranslate_showsBadgeAndNoMenuEntries()  // Translated("en"), canTranslate = false, showTranslationStatus = true: badge tag exists; no "Translate this chapter"
@Test fun neither_showsNothing()                               // both false: badge tag doesn't exist
@Test fun `an app's section shows on the hub`()                 // section = { Text("Novel reader") } is displayed; without it, it isn't
```

- [ ] **Step 2:** Run `./gradlew :kmpuiviews:feature:details:jvmTest --tests "*ChapterTranslationRowTest" :kmpuiviews:feature:settings:jvmTest --tests "*TranslationHub*"`. Expected: FAIL.
- [ ] **Step 3:** Implement, passing the flag through portrait and landscape next to `canTranslate`.
- [ ] **Step 4:** Run `./gradlew :kmpuiviews:feature:details:jvmTest :kmpuiviews:feature:settings:jvmTest`. Expected: PASS.
- [ ] **Step 5:** Commit: `feat(details): show translation status without offering translate`

### Task 6: Whole-branch check

- [ ] **Step 1:** Run `./gradlew :kmpuiviews:jvmTest :kmpuiviews:designsystem:jvmTest :kmpuiviews:feature:translation:jvmTest :kmpuiviews:shell:jvmTest :mangaworld:pagetranslate:jvmTest :mangaworld:shared:jvmTest :mangaworld:desktop:jvmTest`. Expected: PASS.
- [ ] **Step 2:** Run `./gradlew :mangaworld:assembleNoFirebaseDebug :animeworld:assembleNoFirebaseDebug :animeworldtv:assembleNoFirebaseDebug :novelworld:assembleNoFirebaseDebug :mangaworld:assembleFullDebug`. Expected: BUILD SUCCESSFUL. If `google-services.json` is missing here, say that `full` wasn't built.
- [ ] **Step 3:** Run `./gradlew -Potaku.includeIos=true :kmpuiviews:compileKotlinIosSimulatorArm64 :mangaworld:pagetranslate:compileKotlinIosSimulatorArm64`. Expected: BUILD SUCCESSFUL.
- [ ] **Step 4:** If any module dependency changed, run `CI=true ./gradlew -Potaku.includeIos=true ciModuleGraph` and commit `ci/module-graph.json`.
- [ ] **Step 5:** Ask the user before testing on a device. Then check on MangaWorld `full`: an already remembered title opens translated, first-run sheet on a new title, hold 文A, change To, pack download, Details Translate and badge.
- [ ] **Step 6:** Ask the user before pushing and opening the pull request.
