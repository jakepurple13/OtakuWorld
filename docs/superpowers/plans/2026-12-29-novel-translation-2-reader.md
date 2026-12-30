# Novel Translation 2: NovelWorld Reader — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Translate the open chapter in NovelWorld's reader with one tap on 文A, keep the reader's place, save translations, and have the next chapter ready.

**Architecture:** Three layers in `novelworld:shared`, package `com.programmersbox.novel.shared.translate`. A pure `ChapterTranslationRun` turns blocks into per-block states. A `NovelTranslationController`, owned by `ReadViewModel`, handles languages, setup, the open chapter and the next one. The reader UI only reads the controller's interface. Saved text sits behind a `NovelTranslationStore` with disk and memory versions.

**Tech Stack:** Kotlin Multiplatform, Compose Multiplatform (Material 3), Koin, DataStore, kotlinx.serialization, kotlinx.coroutines test.

**Spec:** `docs/superpowers/specs/2026-12-29-novel-chapter-translation-design.md`. Mockup: `docs/mockups/novel-translation.html`. The spec wins over the mockup.

**Needs:** Plan 1 (`2026-12-29-novel-translation-1-shared-parts.md`). Both plans go into `feature/novel-translation`, not `develop`.

## Global Constraints

- A tap toggles and a hold opens the options. 文A is the fourth bottom-bar item, labelled "Translate".
- Translation replaces the original by default. "Both languages" and "Side by side" (reader at least 840 dp wide, else Both) are options.
- Text on screen never moves when a translation arrives, is toggled, or the display option changes: 1 px tolerance.
- A failure never replaces text with an error and never presents the original as a translation.
- Limits: detection sample 1,000 characters; block split over 2,000 characters; 3 failures in a row stop a run; translate timeout 90 s; pack timeout 3 minutes; finished chip hides after 3 s; saved text at most 100 MB.
- Saved data lives outside backups: Android `noBackupFilesDir/noveltranslate`, desktop `<userDataDir>/noveltranslate`.
- Incognito sources write nothing to disk: no text, languages or on/off state.
- No Translate action on Details. 文A is hidden on `noFirebase` Android and iOS.
- One `TranslationHandler` per reader, shared by the open and next chapter. Never call it from two coroutines at once.
- One block changing recomposes only that block. Never create a new `ReaderPage` for a block change.
- Reduced motion (`rememberReducedMotion()`) turns all new motion off.
- New user-facing strings follow the file they sit in: string resources where the novel reader already uses them.
- View-model tests: one-thread Main, `clearAndJoin()` before `resetMain`, polls instead of sleeps, no raised timeouts.

## Review Focus

1. Switching chapters quickly while a block is being translated: the late result must never appear in, or be saved to, the new chapter. (Task 4)
2. The source edits a chapter, inserting a paragraph near the top: the other paragraphs keep their saved translations and edits. (Task 2)
3. The same short line many times in one chapter ("……", "はい。"): editing one doesn't change the others. (Task 2)
4. Turning translation on far down a long plain-text chapter: the same sentence stays at the top of the screen. (Task 6)
5. A chapter of 3,000 blocks: scrolling stays smooth while blocks finish, and the button for more blocks still works. (Task 6)

---

### Task 1: Text rules

**Files:**
- Create: `novelworld/shared/src/commonMain/kotlin/com/programmersbox/novel/shared/translate/TranslatableText.kt`
- Test: `novelworld/shared/src/jvmTest/kotlin/com/programmersbox/novel/shared/translate/TranslatableTextTest.kt`

**Interfaces:**
- Produces:

```kotlin
/** [key]: hash of the text plus which occurrence it is, e.g. "9f2c…#0". [index]: position in the chapter's blocks. */
data class TranslatableBlock(val index: Int, val key: String, val text: String)
fun List<ChapterBlock>.translatable(): List<TranslatableBlock>
fun splitPlainText(text: String): List<ChapterBlock.Paragraph>
fun splitLongText(text: String, max: Int = 2_000): List<String>
/** The block's text as [translation], keeping a style that covers all of the original. */
fun ChapterBlock.withTranslation(translation: String): ChapterBlock
fun detectionSample(blocks: List<TranslatableBlock>, max: Int = 1_000): String
```

- [ ] **Step 1: Write the failing tests**

```kotlin
@Test fun `only text blocks with letters are translated`()
    // Paragraph("a"), Image, Divider, Paragraph("***"), Paragraph("……"), Preformatted("x"), Heading("b"), Quote("c"), ListItem("d") -> texts [a, b, c, d]
@Test fun `equal texts get different keys`()               // two Paragraph("はい。") -> keys end in #0 and #1, same hash
@Test fun `inserting a block keeps the other keys`()
@Test fun `plain text splits on line breaks and drops blank lines`() // "a\n\nb\r\nc" -> [a, b, c]
@Test fun `long text splits at sentence ends and joins back unchanged`() // parts.joinToString("") == text; each <= 2000; works for "。" and ". "
@Test fun `a long text without sentence ends still splits`() // 5,000 × "あ" -> 3 parts, never inside a surrogate pair
@Test fun `a fully bold paragraph stays bold`()
@Test fun `a partly bold or linked paragraph loses that styling`()
@Test fun `block type, heading level, list marker and depth stay`()
@Test fun `the sample skips headings when there is body text`()
```

- [ ] **Step 2:** Run `./gradlew :novelworld:shared:jvmTest --tests "*TranslatableTextTest"`. Expected: compile failure.
- [ ] **Step 3:** Implement. "Has letters" is `text.any(Char::isLetter)`. A style covers the block when its span contains every non-whitespace character. The hash is `sha1Hex` from core, first 16 characters, over trimmed text.
- [ ] **Step 4:** Run the same command. Expected: PASS.
- [ ] **Step 5:** Commit: `feat(novel): text rules for chapter translation`

### Task 2: Saved translations

**Files:**
- Create: `.../translate/NovelTranslationStore.kt`, `.../translate/DiskNovelTranslationStore.kt`, `.../translate/MemoryNovelTranslationStore.kt`, `.../translate/NovelTitlePrefs.kt`
- Test: `.../jvmTest/.../translate/NovelTranslationStoreTest.kt`

**Interfaces:**
- Consumes: core `translation.files.*`, `TitleMapFile<T>`, `TranslatableBlock.key`
- Produces:

```kotlin
@Serializable data class SavedBlock(val text: String, val edited: Boolean = false)
@Serializable data class SavedChapter(val version: Int = 1, val itemUrl: String, val chapterUrl: String, val source: String, val target: String, val blocks: Map<String, SavedBlock>, val complete: Boolean)
interface NovelTranslationStore {
    suspend fun load(itemUrl: String, chapterUrl: String, target: String): SavedChapter?
    suspend fun save(chapter: SavedChapter)
    suspend fun delete(itemUrl: String, chapterUrl: String, target: String)
    /** Chapter URL to the targets it is completely translated into. */
    fun completeTargets(itemUrl: String): Flow<Map<String, Set<String>>>
    val usage: Flow<StoreUsage>          // data class StoreUsage(val chapters: Int, val bytes: Long)
    suspend fun clear()
}
class DiskNovelTranslationStore(dir: String, maxBytes: Long = 100_000_000, io: CoroutineDispatcher = Dispatchers.IO) : NovelTranslationStore
class MemoryNovelTranslationStore : NovelTranslationStore
/** The saved text usable for [source]: other languages' unedited blocks are dropped and the chapter is then incomplete. */
fun SavedChapter.validFor(source: String): SavedChapter

@Serializable data class NovelTitleLanguages(val enabled: Boolean, val source: String?, val target: String?, val remember: Boolean = true)
interface NovelTitlePrefs { suspend fun get(itemUrl: String): NovelTitleLanguages?; suspend fun set(itemUrl: String, value: NovelTitleLanguages); fun observe(itemUrl: String): Flow<NovelTitleLanguages?>; suspend fun recentTargets(): List<String>; suspend fun addRecentTarget(code: String) }
class DiskNovelTitlePrefs(file: String) : NovelTitlePrefs      // over TitleMapFile
class MemoryNovelTitlePrefs(private val disk: NovelTitlePrefs) : NovelTitlePrefs // reads recent targets from disk, writes nothing
```

- Layout: `<dir>/chapters/<sha1(itemUrl)>/<sha1(chapterUrl)>.<target>.json`, a small `index.json` beside them (chapter URL to complete targets), and `<dir>/titles.json`. `load` calls `touch`. `save` trims the oldest files until the total is under `maxBytes`, never the file it just wrote, and updates the index.

- [ ] **Step 1: Write the failing tests**

```kotlin
@Test fun `a saved chapter loads in a new store`()
@Test fun `targets are saved apart`()
@Test fun `a damaged chapter file loads as null and can be saved again`()
@Test fun `a damaged index is rebuilt from the chapter files`()
@Test fun `only complete chapters are listed`()            // the flow emits again after save and after delete
@Test fun `another source drops unedited blocks and keeps edited ones`() // validFor("zh") of a "ja" chapter: only edited stay, complete == false
@Test fun `the same source changes nothing`()              // validFor("ja-JP") of "ja" is equal: compare with primaryLang()
@Test fun `the oldest chapters go first and the saved one stays`() // maxBytes tiny: after the save only the new file is left
@Test fun `clear removes text but not title languages`()
@Test fun `memory versions write no files`()
@Test fun `observing a title emits again after set`()
```

- [ ] **Step 2:** Run `./gradlew :novelworld:shared:jvmTest --tests "*NovelTranslationStoreTest"`. Expected: compile failure.
- [ ] **Step 3:** Implement. All disk work is on `io` under one `Mutex`.
- [ ] **Step 4:** Run the same command. Expected: PASS.
- [ ] **Step 5:** Commit: `feat(novel): save chapter translations`

### Task 3: Translating one chapter

**Files:**
- Create: `.../translate/ChapterTranslationRun.kt`
- Test: `.../jvmTest/.../translate/ChapterTranslationRunTest.kt`

**Interfaces:**
- Consumes: `TranslationHandler`, `LanguagePacks`, `packTimeoutMessage`, `TranslatorUnavailable`, Tasks 1 and 2
- Produces:

```kotlin
sealed interface BlockState { data object Working : BlockState; data class Done(val text: String, val edited: Boolean) : BlockState; data object Failed : BlockState }
sealed interface RunStatus {
    data class DownloadingPack(val label: String, val fraction: Float?) : RunStatus
    data class WaitingForWifi(val label: String) : RunStatus
    data class Translating(val number: Int, val total: Int) : RunStatus
    data object Finished : RunStatus
    data class Incomplete(val failed: Int) : RunStatus
    data class Stopped(val message: String, val retryable: Boolean) : RunStatus
    data object SameLanguage : RunStatus
    data object UnknownLanguage : RunStatus
}
class ChapterTranslationRun(val itemUrl: String, val chapterUrl: String, val blocks: List<TranslatableBlock>, private val translator: TranslationHandler, private val packs: LanguagePacks, private val store: NovelTranslationStore, private val onWifi: suspend () -> Boolean?) {
    val status: StateFlow<RunStatus?>
    val source: StateFlow<String?>
    fun block(index: Int): StateFlow<BlockState?>            // null = not translated
    /** Loads saved text, then translates what is missing. Returns when done or stopped. Cancel the caller to stop. */
    suspend fun run(source: String?, target: String, position: () -> ReadPosition)
    suspend fun edit(index: Int, text: String)
    suspend fun retranslate(index: Int)
    /** Drops everything saved, edits included. */
    suspend fun reset()
    /** Failed blocks may run again. */
    fun clearFailures()
}
/** [first]: first visible block index. [limit]: blocks at or past this index aren't laid out yet. */
data class ReadPosition(val first: Int, val limit: Int)
/** Chosen again before each block, so the run follows the reader. */
internal fun nextBlock(pending: Collection<Int>, position: ReadPosition): Int?
```

- Rules: `nextBlock` takes the smallest index in `[first, limit)`, then the smallest below `first`, then the smallest at or past `limit`. Saving happens after each block, and `complete` is set when none is pending or failed. `onWifi` returning false while an ML Kit pack (no size) is missing gives `WaitingForWifi`; null means unknown and leaves the pack timeout to tell. A `TranslatorUnavailable` stops the run at once with its message.

- [ ] **Step 1: Write the failing tests** (`runTest`, a scripted fake `TranslationHandler` that records calls)

```kotlin
@Test fun `next block follows the reader`()  // pending 0..9, first 4, limit 8: 4,5,6,7,0,1,2,3,8,9
@Test fun `blocks finish one by one and are saved`()
@Test fun `a second run only translates what is missing`()
@Test fun `cancelling keeps finished blocks and leaves none working`()
@Test fun `one failure is marked and the rest carries on`()  // status Incomplete(1), that block Failed
@Test fun `three failures in a row stop the run`()           // fourth block never requested; Stopped(retryable = true)
@Test fun `a success between failures resets the count`()
@Test fun `an unavailable translator stops at once with its message`()
@Test fun `a translation that takes over 90 seconds is a failure`()  // virtual time
@Test fun `the detected language is used once per chapter`()
@Test fun `the target language is left alone`()              // detect "en-US", target "en": SameLanguage, no translate calls
@Test fun `an unknown language asks`()                       // detect null: UnknownLanguage
@Test fun `packs download before the first block, with progress when sized`()
@Test fun `no Wi-Fi waits and says so`()
@Test fun `a pack that never arrives stops after three minutes`() // packTimeoutMessage
@Test fun `a long block is sent in parts and joined`()
@Test fun `an edit is kept by retry and dropped by retranslate`()
@Test fun `a blank translation counts as a failure`()
```

- [ ] **Step 2:** Run `./gradlew :novelworld:shared:jvmTest --tests "*ChapterTranslationRunTest"`. Expected: compile failure.
- [ ] **Step 3:** Implement. One `Mutex` in the run guards translator calls from `run` and `retranslate`. Rethrow `CancellationException`, but treat `TimeoutCancellationException` from the 90 s limit as a failure.
- [ ] **Step 4:** Run the same command. Expected: PASS.
- [ ] **Step 5:** Commit: `feat(novel): translate a chapter block by block`

### Task 4: Reader controller

**Files:**
- Create: `.../translate/NovelTranslation.kt` (interface and state), `.../translate/NovelTranslationController.kt`, `.../translate/NovelTranslationModule.kt`
- Modify: `reader/ReadViewModel.kt`, `NovelModule.kt`, `NovelSettings.kt`, `novelworld/src/main/java/.../GenericNovel.kt`, `novelworld/src/main/AndroidManifest.xml` (`ACCESS_NETWORK_STATE`), `novelworld/desktop/.../main.kt`
- Test: `.../jvmTest/.../translate/NovelTranslationControllerTest.kt`, `ReadViewModelTest.kt`, `ReadViewModelFixture.kt`

**Interfaces:**
- Produces:

```kotlin
enum class NovelShow { Translation, Both, SideBySide }
val novelTranslationShow: DataStoreHandler<String>      // key "novel_translation_show", default "Translation"
val novelTranslateNext: DataStoreHandler<Boolean>       // key "novel_translate_next", default true

data class NovelLanguages(val source: String?, val target: String?, val globalTarget: String, val detected: String?, val remember: Boolean)
sealed interface NovelSetup {
    data class FirstRun(val source: String?, val detected: String?, val target: String, val packs: List<TranslatorPack>) : NovelSetup
    data object NoEngine : NovelSetup
}
interface NovelTranslation {
    val enabled: StateFlow<Boolean>
    val setup: StateFlow<NovelSetup?>
    val languages: StateFlow<NovelLanguages?>
    val status: StateFlow<RunStatus?>
    val nextReady: StateFlow<Boolean>
    val chapterTitle: StateFlow<String?>                // translated title, null = show the original
    fun block(index: Int): StateFlow<BlockState?>
    fun toggle(); fun start(source: String?, target: String); fun dismissSetup(); fun retry()
    fun setLanguages(source: String?, target: String, remember: Boolean); fun setRemember(remember: Boolean)
    fun edit(index: Int, text: String); fun retranslate(index: Int); fun retranslateChapter()
    fun onPosition(position: ReadPosition)
    suspend fun recentTargets(): List<String>; suspend fun packsNeeded(codes: List<String>): Set<String>
}
class NovelChapter(val url: String, val name: String, val blocks: List<ChapterBlock>)
class NovelTranslationController(...) : NovelTranslation {
    fun open(itemUrl: String, statedLanguage: String?, incognito: Boolean)
    /** The chapter on screen; null while it loads. [next] loads the following chapter and must not mark it read. */
    fun show(chapter: NovelChapter?, next: (suspend () -> NovelChapter?)?)
}
/** Null when this build can't translate, so the reader shows no button. */
fun interface NovelTranslationFactory { fun create(scope: CoroutineScope): NovelTranslationController? }
fun novelTranslationModule(dir: Scope.() -> String, available: Scope.() -> Boolean, engineReady: suspend Scope.() -> Boolean = { true }, onWifi: suspend Scope.() -> Boolean? = { null }): Module
```

- `ReadViewModel` gains the last constructor parameter `translationFactory: NovelTranslationFactory? = null` and `val translation: NovelTranslation?`. Its registration changes from `viewModelOf` to `viewModel { … }` with `getOrNull()` for that parameter. It calls `show` when `content` or the chapter changes. `next` uses `list[currentChapter - 1]` and the existing `load()`. Incognito comes from `favoritesRepository.isIncognito(serviceName)`.
- Android: dir `noBackupFilesDir`, available `TranslationModelHandler.isAvailable`, `onWifi` from `ConnectivityManager` (`TRANSPORT_WIFI`). Desktop: dir `userDataDir`, available `true`, engine `DesktopTranslationSettings.isEngineConfigured()`. iOS: module not included.
- The next chapter runs only after the open chapter's run returned `Finished` or `Incomplete`, in the same job, so the translator is never used twice at once. Any new open-chapter work cancels it first.

- [ ] **Step 1: Write the failing controller tests**

```kotlin
@Test fun `the first toggle of a title asks, the second doesn't`()
@Test fun `closing the setup sheet saves nothing`()
@Test fun `a title with remember off doesn't ask again`()
@Test fun `on is remembered per title and across chapters`()
@Test fun `no engine shows its setup and stays off`()
@Test fun `off keeps finished blocks and on continues`()
@Test fun `a late result never reaches the next chapter`()   // hold block 0 of chapter A, show(B), release: B's block 0 stays null; nothing saved under B's URL
@Test fun `picking languages while off doesn't turn it on`()
@Test fun `changing From translates again and keeps edits`()
@Test fun `the default target follows Settings until a title has its own`()
@Test fun `the next chapter is translated once this one is done`()  // nextReady true; store has it complete
@Test fun `the next chapter stops when the reader changes something`()
@Test fun `a next chapter that fails to load stays silent`()        // status unchanged, nextReady false
@Test fun `with the switch off the next chapter isn't loaded`()
@Test fun `same language turns off for this chapter only`()         // enabled false; the next chapter in Japanese runs; the title stays on
@Test fun `an incognito title leaves no files`()                    // directory listing is empty after a full run
@Test fun `the chapter title is translated`()
@Test fun `retry runs only failed blocks`()
@Test fun `the module's language packs are the ones bound for the app`() // get<LanguagePacks>() resolves from the Koin module under test
```

- [ ] **Step 2: Write the failing view-model tests** in `ReadViewModelTest`: `translation is null without a factory`; `the next chapter loaded for translation is not marked read` (favorites repository has no watched row for it); `leaving the reader cancels translation`; `the recap still gets the original text`.
- [ ] **Step 3:** Run `./gradlew :novelworld:shared:jvmTest --tests "*NovelTranslationControllerTest" --tests "*ReadViewModelTest"`. Expected: compile failure.
- [ ] **Step 4:** Implement and wire the three apps.
- [ ] **Step 5:** Run the same command, then `./gradlew :novelworld:assembleNoFirebaseDebug :novelworld:desktop:jvmTest`. Expected: PASS and BUILD SUCCESSFUL.
- [ ] **Step 6:** Commit: `feat(novel): reader translation controller`

### Task 5: 文A, chip, setup sheet and options

**Files:**
- Create in `.../reader/translate/`: `NovelTranslateBarItem.kt`, `NovelTranslateChip.kt`, `NovelSetupSheet.kt`, `NovelTranslateOptions.kt`
- Modify: `reader/AppBars.kt` (`FloatingBottomBar` gains `translate: (@Composable RowScope.() -> Unit)? = null` after Chapters; `ReaderTopBar` shows the translated title), `reader/ReaderCompose.kt`
- Test: `.../jvmTest/.../reader/translate/NovelTranslateUiTest.kt`, with a `FakeNovelTranslation`

**Interfaces:**
- Consumes: `NovelTranslation`, and plan 1's `Modifier.onHold`, `TranslateAnchor`, `TranslatePopover`, `LanguagePairRow`, `FromLanguageList`, `ToLanguageList`, `OptionSwitchRow`, `LemonButton`
- Produces: `internal fun novelChip(status: RunStatus?, target: String?, nextReady: Boolean): NovelChip?` and `NovelChip(text, fraction: Float?, action: ChipAction?, autoHide: Boolean)`, with `enum ChipAction { Retry, Cancel, Pick }`

Exact chip copy: "Downloading Japanese pack", "Japanese pack is waiting for Wi-Fi" (Cancel), "Translating 7 of 42", "Translated", "Translated · next chapter ready", "1 paragraph was not translated" / "2 paragraphs were not translated" (Retry), "This chapter is already in English", "Couldn't tell the language" (Pick). `Stopped` shows its own message, with Retry when retryable.

- [ ] **Step 1: Write the failing tests**

```kotlin
@Test fun `every status has its chip`()                      // the copy, action and autoHide above, plus null -> null
@Test fun `without translation the bar has three items`()
@Test fun `a tap toggles and a hold opens options`()
@Test fun `the setup sheet starts with the shown languages`()  // From "Auto-detect · Japanese found", To "English"; Start calls start(null, "en")
@Test fun `the setup sheet names packs, with sizes when known`()
@Test fun `no engine links to translation models`()
@Test fun `side by side is offered only at 840 dp`()          // widths 839 and 840
@Test fun `picking from the lists calls setLanguages with the remember switch`()
@Test fun `the finished chip leaves after three seconds and a failure stays`()
@Test fun `the chip sits above the bar and at the bottom edge without it`()
@Test fun `T toggles and Shift T opens options`()             // desktop; not with a modifier or while a text field has focus
```

- [ ] **Step 2:** Run `./gradlew :novelworld:shared:jvmTest --tests "*NovelTranslateUiTest"`. Expected: compile failure.
- [ ] **Step 3:** Implement. Sheets use `rememberModalBottomSheetState(skipPartiallyExpanded = true)`. The sheet adds "Chapter text is sent to your server" when the desktop engine is Ollama or Custom. `Pick` opens the options.
- [ ] **Step 4:** Run the same command and `--tests "*ReaderBarsTest"`. Expected: PASS.
- [ ] **Step 5:** Commit: `feat(novel): translate button, status chip, setup and options`

### Task 6: Showing translated text without moving the page

**Files:**
- Create: `reader/translate/TranslatedBlock.kt`, `reader/translate/ScrollAnchor.kt`
- Modify: `reader/html/ChapterBlocks.kt`, `reader/ReaderCompose.kt`, `reader/ReaderPage.kt`
- Test: `reader/translate/TranslatedReaderTest.kt`, `reader/ReaderChaptersTest.kt`

**Interfaces:**
- `ChapterBlocks` gains `translation: NovelTranslation? = null`, `show: NovelShow = NovelShow.Translation`, `anchor: ScrollAnchor? = null`, `onHold: ((index: Int) -> Unit)? = null`. With `translation == null` it draws exactly what it draws today.
- `ScrollAnchor(scroll: ScrollState)` remembers the first visible block and its top. When a layout pass moves that top, it shifts the scroll offset by the same amount before the frame is drawn. It also reports `ReadPosition` to `onPosition`.
- `ReaderPage.Plain` gains `val paragraphs: List<ChapterBlock.Paragraph>` (lazy, from `splitPlainText`). While translation is on, the Plain branch draws `ChapterBlocks(paragraphs, …)`. On the switch, the first visible character offset from the `Text` layout picks the paragraph to anchor to.
- Per block: collect only that block's `StateFlow`. `Done` draws `withTranslation(text)`; Both adds the original below at 0.875 × size in `onSurfaceVariant`; SideBySide draws a `Row` of two equal columns, original first, within 1,080 dp, highlighted on hover. `Working` draws the lemon sweep. `Failed` draws the original plus "Couldn't translate · Retry".
- Motion: an arriving block fades in and rises 8 dp over `tween(320)` in a `graphicsLayer`, with no height animation, so the anchor stays exact. A toggle staggers visible blocks 30 ms apart.

- [ ] **Step 1: Write the failing tests**

```kotlin
@Test fun `the first visible block stays put when blocks above it grow`()      // on-screen top differs by <= 1 px
@Test fun `it stays put on toggle, and when the display option changes`()
@Test fun `it stays put near the end of the chapter`()                         // growth beyond the old scroll range
@Test fun `a plain chapter keeps the same sentence at the top when turned on and off`()
@Test fun `translation replaces, both stacks, side by side needs 840 dp`()
@Test fun `a failed block shows its original and Retry`()
@Test fun `one finished block recomposes only itself`()                        // count compositions of its neighbours
@Test fun `blocks past the limit appear translated after Show more`()          // 1,500 blocks
@Test fun `getting shorter doesn't count as reaching the end`()                // chapterEndReached not called by a toggle; still called by scrolling
@Test fun `links in the original still open and a tap still toggles the bars`()
@Test fun `reduced motion shows text at once`()
```

- [ ] **Step 2:** Run `./gradlew :novelworld:shared:jvmTest --tests "*TranslatedReaderTest"`. Expected: compile failure.
- [ ] **Step 3:** Implement. The end-of-chapter check in `ReaderCompose.kt` also requires that no toggle or arriving block changed the layout since the user last scrolled.
- [ ] **Step 4:** Run `./gradlew :novelworld:shared:jvmTest --tests "*TranslatedReaderTest" --tests "*ReaderChaptersTest" --tests "*ChapterBlocksTest"`. Expected: PASS, with the last two unchanged.
- [ ] **Step 5:** Commit: `feat(novel): show translated chapters in place`

### Task 7: Paragraph sheet

**Files:**
- Create: `reader/translate/ParagraphSheet.kt`
- Modify: `reader/ReaderCompose.kt`, `reader/html/ChapterBlocks.kt`
- Test: `reader/translate/ParagraphSheetTest.kt`

**Interfaces:**
- `@Composable internal fun ParagraphSheet(original: String, translation: String, sourceName: String, targetName: String, onEdit: (String) -> Unit, onRetranslate: () -> Unit, onDismiss: () -> Unit)`: a bottom sheet on phones, a dialog on desktop. Opened by a long press, or a right-click on desktop, on a `Done` block only.

- [ ] **Step 1: Write the failing tests**

```kotlin
@Test fun `holding a translated block opens it and doesn't toggle the bars`()
@Test fun `holding an untranslated block does nothing`()
@Test fun `a right click opens it on desktop`()
@Test fun `copy takes the translation and the small button the original`()
@Test fun `saving an edit calls onEdit and a blank edit can't be saved`()
@Test fun `it closes when the chapter changes`()
```

- [ ] **Step 2:** Run `./gradlew :novelworld:shared:jvmTest --tests "*ParagraphSheetTest"`. Expected: compile failure.
- [ ] **Step 3:** Implement. Screen readers get the hold as a custom action, "Translation options".
- [ ] **Step 4:** Run the same command. Expected: PASS.
- [ ] **Step 5:** Commit: `feat(novel): see, edit and retranslate a paragraph`

### Task 8: Settings section and Details badge

**Files:**
- Create: `.../translate/NovelTranslationSettings.kt`
- Modify: `GenericSharedNovel.kt`, `translate/NovelTranslationModule.kt`
- Test: `.../jvmTest/.../translate/NovelTranslationSettingsTest.kt`, `NovelTranslationBadgeTest.kt`

**Interfaces:**
- `novelTranslationModule` binds `TranslationHubOptions(section = { NovelTranslationSettings() })`.
- `GenericSharedNovel` overrides `showsChapterTranslationStatus` (true when a `NovelTranslationStore` is bound and translation is available) and `observeChapterTranslationStates`: `Translated(target)` for chapters complete in the title's current target. The title is the chapters' `sourceUrl`. `supportsChapterTranslation` stays false.
- Section copy: header "Novel reader"; "Show" with Translation / Both / Side by side; "Translate the next chapter" with "Gets it ready while you read"; "Saved translations" with "14 chapters · 1.1 MB" and Clear, which confirms with "Clear saved translations?".

- [ ] **Step 1: Write the failing tests**

```kotlin
@Test fun `the section shows and changes both settings`()
@Test fun `clear asks first and then empties the store`()
@Test fun `nothing saved disables clear`()
@Test fun `the badge follows the title's current target`()   // complete in es, target en: none; change the target to es: Translated("es")
@Test fun `an incomplete chapter has no badge`()
@Test fun `novels never offer translate on details`()        // supportsChapterTranslation emits false
```

- [ ] **Step 2:** Run `./gradlew :novelworld:shared:jvmTest --tests "*NovelTranslationSettingsTest" --tests "*NovelTranslationBadgeTest"`. Expected: compile failure.
- [ ] **Step 3:** Implement. The badge flow combines the store, `NovelTitlePrefs.observe` and the global target.
- [ ] **Step 4:** Run the same command. Expected: PASS.
- [ ] **Step 5:** Commit: `feat(novel): translation settings and chapter badge`

### Task 9: Whole-branch check

- [ ] **Step 1:** Run `./gradlew :novelworld:shared:jvmTest :novelworld:desktop:jvmTest :novelworld:testNoFirebaseDebugUnitTest :kmpuiviews:feature:details:jvmTest :kmpuiviews:feature:settings:jvmTest`. Expected: PASS.
- [ ] **Step 2:** Run `./gradlew :novelworld:assembleNoFirebaseDebug :novelworld:assembleNoFirebaseRelease :novelworld:assembleFullRelease -x :novelworld:uploadCrashlyticsMappingFileFullRelease`. Expected: BUILD SUCCESSFUL. `full` debug can't be built, because the Firebase file has no `.debug` package. Without the `-x`, the build uploads a mapping file to Firebase.
- [ ] **Step 3:** Run `./gradlew -Potaku.includeIos=true :novelworld:ios:compileKotlinIosSimulatorArm64`. Expected: BUILD SUCCESSFUL.
- [ ] **Step 4:** If any module dependency changed, run `CI=true ./gradlew -Potaku.includeIos=true ciModuleGraph` and commit `ci/module-graph.json`.
- [ ] **Step 5:** Add NovelWorld chapter translation to `CHANGELOG.md` under `[Unreleased]`, Highlights, in the style of the entries there.
- [ ] **Step 6:** Ask the user before testing on a device or opening the desktop app. Then check on Android `full`: first run with a pack download, reading while it translates, toggle mid-chapter, next chapter ready, edit, airplane mode with a saved chapter, incognito. On desktop: side by side, `T`, right-click, no engine. On `noFirebase`: no 文A.
- [ ] **Step 7:** Ask the user before pushing and opening the pull request into `feature/novel-translation`.
