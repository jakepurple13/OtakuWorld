# Your own readers Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Let users add their own PP-OCR text readers (an `.onnx` model plus dictionary, from a link or from files) so page translation can read scripts the built-in readers can't, and block languages no reader covers.

**Architecture:** `:mangaworld:pagetranslate` gains a `UserReaderStore` (metadata + files under `models/readers/`), a `ReaderLookup` that maps a language to a `SourceScript` (built-in, user reader, or none), a generalised `PaddleReader` for user models, reader checks, and link/file installers. `SourceScript` becomes a sealed type with a `User` case. The pipeline, controller and chapter translator emit a new "no reader" result for uncovered languages. `:mangaworld:shared` adds the Your readers section, add/manage flows (phone sheet + pages, desktop dialog), the From list grouping and the "No reader" UI.

**Tech Stack:** Kotlin Multiplatform (Android + JVM), Compose Multiplatform, ONNX Runtime (jvmAndroid), Ktor client, kotlinx.serialization, FileKit, Koin.

**Spec:** `docs/superpowers/specs/2026-12-11-user-readers-design.md` (mockup https://claude.ai/artifact/4YR6MmRn8cMDadFWQ5wCHc)

## Global Constraints

- No shipped or curated reader list, no default repo, no font packs.
- A reader = PP-OCR CTC recognition `.onnx` (one image input, rank-3 output `[batch, steps, classes]`) + dictionary `.txt` (one char per line) or `.json` (array of strings). Classes = blank + dictionary + space (`PaddleReader.decode`); a dictionary already ending in a `" "` entry means classes = dictionary + 1.
- A language is **covered** when it is in `builtInReaderLanguages` or a user reader owns it. Uncovered languages never fall back to the Paddle built-in reader.
- One reader per language: the newest reader (latest `addedAt`) listing a language owns it. Japanese is always the built-in CharSpot reader; user readers can own any other language, including built-in ones.
- Auto-detect's first read uses built-in readers only; the re-read and later pages use `ReaderLookup.scriptFor`.
- Copy (exact): "No reader for {Language}", "Add a reader", "Your readers", "Built in", "Need another script? Add a reader in Settings", "No text found on this page. The text finder may not see this script; your reader only runs on text the finder finds.", "Not used for {Language}", "Save anyway", "Use anyway", "Use new file", "Check for update", "Replace files", "In use".
- Check rows (exact titles): "Model opens", "Dictionary matches the model", "Reads sample text".
- Files: only `.onnx`, `.txt`, `.json`; max 300 MB per file (`MAX_READER_FILE_BYTES = 300L shl 20`). Network only on user action.
- Imported files are copied into `<models>/readers/<id>/`; originals untouched. Old files stay until new files pass checks 1–2 (and the user confirms if check 3 failed).
- Page cache records the reader (`readerId@sha12`); a cached page read by another reader revision is read again. Chapter-store translations are kept.
- Every lazy item uses `Modifier.animateItem()`. Non-transitive R. If module deps change: `CI=true ./gradlew ciModuleGraph` and commit `ci/module-graph.json`. iOS stays stubbed.
- Commits end with `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`.

## Review Focus

- Hugging Face link variants (`/tree/main/sub/`, `/blob/main/x.onnx`, `/resolve/main/x.onnx?download=true`, trailing slash, `www.` host) must parse to the right repo/rev/path — Task 4 `HfLinkTest`.
- Dictionary `.txt` with CRLF, a UTF-8 BOM, or a trailing empty line must count the same as the clean file — Task 2 `ReaderDictionaryTest`.
- A download cancelled or failing mid-way leaves no reader, no metadata row and no files in `readers/` — Task 4 `UserReaderInstallerTest.cancelledDownloadLeavesNothing`.
- Deleting a reader while a title in its language is open or queued gives "No reader for X", not a crash or a Paddle fallback — Task 3 `PagePipelineNoReaderTest.deletedReaderMidChapter`.
- Two readers for one language: deleting the newer hands the language back to the older — Task 1 `UserReaderStoreTest.deleteNewestFallsBackToOlder`.

---

### Task 1: Reader store and language guess

**Files:**
- Create: `mangaworld/pagetranslate/src/commonMain/kotlin/com/programmersbox/manga/pagetranslate/readers/UserReader.kt`
- Create: `mangaworld/pagetranslate/src/commonMain/kotlin/com/programmersbox/manga/pagetranslate/readers/UserReaderStore.kt`
- Create: `mangaworld/pagetranslate/src/commonMain/kotlin/com/programmersbox/manga/pagetranslate/readers/LanguageGuess.kt`
- Modify: `mangaworld/pagetranslate/src/commonMain/kotlin/com/programmersbox/manga/pagetranslate/di/PageTranslateModule.kt` (bind store)
- Test: `mangaworld/pagetranslate/src/jvmTest/kotlin/com/programmersbox/manga/pagetranslate/readers/UserReaderStoreTest.kt`, `LanguageGuessTest.kt`

**Interfaces:**
- Produces:
  - `@Serializable data class UserReader(val id: String, val name: String, val languages: List<String>, val model: String, val dictionary: String, val modelBytes: Long, val dictionaryBytes: Long, val modelSha256: String, val source: ReaderSource, val addedAt: Long, val updatedAt: Long)` — `model`/`dictionary` are paths relative to the models dir (`readers/<id>/<file>`); `val revision: String get() = "$id@${modelSha256.take(12)}"`.
  - `@Serializable sealed interface ReaderSource { @Serializable data class Link(val modelUrl: String, val dictionaryUrl: String, val etag: String? = null, val lastModified: String? = null, val modelBytes: Long? = null) : ReaderSource; @Serializable data object Files : ReaderSource }`
  - `class UserReaderStore(private val modelsDir: String, private val clock: () -> Long = { Clock.System.now().toEpochMilliseconds() })` with `val readers: StateFlow<List<UserReader>>`, `fun owner(lang: String): UserReader?`, `fun ownedLanguages(reader: UserReader): List<String>`, `fun save(reader: UserReader)`, `fun rename(id: String, name: String)`, `fun setLanguages(id: String, languages: List<String>)`, `fun delete(id: String)` (removes metadata and `readers/<id>/`), `fun readerDir(id: String): String`, `fun newId(): String`. Metadata file: `<modelsDir>/readers.json`.
  - `fun guessLanguages(vararg names: String): List<String>` — keyword table over lowercased file and folder names, tokens split on `_ - . /`.

- [ ] **Step 1: Write failing tests**

```kotlin
@Test fun ownerIsNewestReaderListingTheLanguage()   // a(ko, t=1), b(ko, t=2) -> owner("ko") == b
@Test fun deleteNewestFallsBackToOlder()            // delete(b.id) -> owner("ko") == a; readers/b dir gone
@Test fun ownedLanguagesExcludesLanguagesTakenByNewer() // a(ko,ru), b(ko) -> ownedLanguages(a) == listOf("ru")
@Test fun jaNeverOwnedByUserReader()                 // reader listing ja -> owner("ja") == null
@Test fun survivesReload()                          // save, new store on same dir -> same readers
@Test fun corruptMetadataReadsAsEmpty()             // readers.json = "{" -> readers.value == emptyList()

@Test fun guessesFromPaddleFileNames() {
    assertEquals(listOf("ko"), guessLanguages("korean_PP-OCRv5_mobile_rec.onnx"))
    assertEquals(listOf("ru", "uk", "bg"), guessLanguages("cyrillic_PP-OCRv5_mobile_rec.onnx"))
    assertEquals(listOf("ar"), guessLanguages("arabic_PP-OCRv5_mobile_rec.onnx"))
    assertEquals(listOf("hi", "mr", "ne"), guessLanguages("devanagari_PP-OCRv5_mobile_rec.onnx"))
    assertEquals(listOf("th"), guessLanguages("th_PP-OCRv5_mobile_rec.onnx"))
    assertEquals(listOf("el"), guessLanguages("el_PP-OCRv5_mobile_rec.onnx"))
    assertEquals(listOf("ta"), guessLanguages("ta_PP-OCRv5_mobile_rec.onnx"))
    assertEquals(listOf("te"), guessLanguages("te_PP-OCRv5_mobile_rec.onnx"))
    assertEquals(listOf("ko"), guessLanguages("model.onnx", "someone/ppocr-onnx/korean"))
    assertEquals(emptyList(), guessLanguages("inference.onnx"))
}
```

- [ ] **Step 2: Run** `./gradlew :mangaworld:pagetranslate:jvmTest --tests "*UserReaderStoreTest" --tests "*LanguageGuessTest"` — Expected: FAIL (unresolved).
- [ ] **Step 3: Implement** the store (JSON via kotlinx.serialization, writes through existing `ModelFileOps` + `moveAtomically`; `readers` is a `MutableStateFlow` updated on each write) and `guessLanguages` (table: korean/ko→ko; cyrillic/eslav/ru→ru,uk,bg; arabic/ar→ar; devanagari/hi→hi,mr,ne; thai/th→th; greek/el→el; tamil/ta→ta; telugu/te→te; latin→`builtInReaderLanguages` minus ja/zh; chinese/ch/zh→zh). Bind `single { UserReaderStore("${dir()}/models") }`.
- [ ] **Step 4: Run** same command — Expected: PASS.
- [ ] **Step 5: Commit** `feat(pagetranslate): user reader store and language guess`

---

### Task 2: Reader lookup, sealed SourceScript, user reader stage

**Files:**
- Modify: `mangaworld/pagetranslate/src/commonMain/kotlin/com/programmersbox/manga/pagetranslate/model/PageModels.kt:59-62` (`SourceScript`, remove top-level `scriptFor`)
- Create: `mangaworld/pagetranslate/src/commonMain/kotlin/com/programmersbox/manga/pagetranslate/readers/ReaderLookup.kt`
- Create: `mangaworld/pagetranslate/src/commonMain/kotlin/com/programmersbox/manga/pagetranslate/readers/ReaderDictionary.kt`
- Modify: `models/ModelManifest.kt` (`required`), `models/ModelStore.kt` (`missing`, `path`), `jvmAndroidMain/.../onnx/OnnxStageFactory.kt`, `jvmAndroidMain/.../onnx/PaddleReader.kt`, every `scriptFor(` / `scriptsFor(` caller (PagePipeline, PageTranslationController, ChapterTranslator), DI.
- Test: `jvmTest/.../readers/ReaderLookupTest.kt`, `ReaderDictionaryTest.kt`; update existing tests that build `SourceScript`.

**Interfaces:**
- Consumes: `UserReaderStore.owner`, `UserReader.revision`.
- Produces:
  - `sealed interface SourceScript { data object Japanese; data object PaddleBuiltIn; data class User(val reader: UserReader) }` (all `: SourceScript`).
  - `class ReaderLookup(private val store: UserReaderStore)` with `fun scriptFor(lang: String): SourceScript?` (null = uncovered; `ja`→Japanese; user owner→User; in `builtInReaderLanguages`→PaddleBuiltIn), `fun builtInScriptFor(lang: String): SourceScript` (today's rule), `fun scriptsFor(source: String?): List<SourceScript>?` (null source → `[Japanese, PaddleBuiltIn]`; uncovered → null), `fun covered(): List<String>` (built-in ∪ user-owned, deduped), `fun readerLabel(script: SourceScript): String?` (`User` → reader name).
  - `fun parseReaderDictionary(name: String, text: String): List<String>` — `.json` array, or `.txt` lines with BOM stripped, CRLF handled, one trailing empty line dropped.
  - `ModelManifestSpec.required(script)`: `User` → `required(PaddleBuiltIn)` + the reader's two files as `ModelFile(name = reader.model, bytes = reader.modelBytes, sha256 = reader.modelSha256, licence = "")` and the dictionary likewise (sha "" = not verified).
  - `PaddleReader(sessions, model: ModelFile, dictionary: () -> List<String>)` constructor; the existing built-in path passes the manifest's rec file + JSON dict. `decode` handles a dictionary already ending in `" "`.
  - `OnnxStageFactory.reader(SourceScript.User)` → `PaddleReader(sessions, model, { parseReaderDictionary(dict, sessions.text(dict)) })`.

- [ ] **Step 1: Write failing tests**

```kotlin
@Test fun uncoveredLanguageIsNull()          // no readers -> scriptFor("ko") == null
@Test fun userReaderOwnsItsLanguage()        // reader(ko) -> scriptFor("ko") is SourceScript.User
@Test fun userReaderBeatsBuiltInForLatin()   // reader(en) -> scriptFor("en") is User; builtInScriptFor("en") == PaddleBuiltIn
@Test fun japaneseStaysBuiltIn()             // reader(ja) -> scriptFor("ja") == Japanese
@Test fun scriptsForUncoveredIsNull()        // scriptsFor("ko") == null; scriptsFor(null) == listOf(Japanese, PaddleBuiltIn)
@Test fun coveredIncludesUserLanguages()     // reader(ko) -> "ko" in covered()

@Test fun txtDictionaryIgnoresBomCrlfAndTrailingLine() {
    val clean = parseReaderDictionary("d.txt", "가\n나\n다")
    assertEquals(clean, parseReaderDictionary("d.txt", "﻿가\r\n나\r\n다\r\n"))
    assertEquals(3, clean.size)
}
@Test fun jsonDictionary() = assertEquals(listOf("a", "b"), parseReaderDictionary("d.json", """["a","b"]"""))
@Test fun requiredForUserIncludesBuiltInPaddleAndReaderFiles() // names contain paddle_v6_small_det.onnx and readers/<id>/model.onnx
```

- [ ] **Step 2: Run** `./gradlew :mangaworld:pagetranslate:jvmTest --tests "*ReaderLookupTest" --tests "*ReaderDictionaryTest"` — Expected: FAIL.
- [ ] **Step 3: Implement.** Pipeline line 56 uses `lookup.builtInScriptFor` for `firstScript`; line 115 re-read uses `lookup.scriptFor(sourceLang)` (null handled in Task 3; until then treat null as "no re-read"). Controller/ChapterTranslator `scriptsFor` → `lookup.scriptsFor(...) ?: emptyList()` for now (Task 3 changes it). Bind `single { ReaderLookup(get()) }`, inject into `PagePipeline`, controller factory, `ChapterTranslator`.
- [ ] **Step 4: Run** `./gradlew :mangaworld:pagetranslate:jvmTest` — Expected: all PASS (existing tests updated to the sealed type).
- [ ] **Step 5: Commit** `feat(pagetranslate): reader lookup and user reader stage`

---

### Task 3: Block uncovered languages; cache records the reader

**Files:**
- Modify: `PageStage.kt` (add `data class NoReader(val language: String) : PageStage`), `PagePipeline.kt`, `model/PageModels.kt` (`PageResult.reader: String? = null`), `cache/PageCache.kt`/`PageStores` (staleness), `reader/PageTranslationController.kt` (`SetupNeed.NoReader(val language: String)`, terminal-stage checks at :663 and :822), `chapter/ChapterTranslator.kt` (`readiness`, terminal check at :137)
- Test: `jvmTest/.../PagePipelineNoReaderTest.kt`, extend `PageTranslationControllerTest`, `ChapterTranslatorTest`

**Interfaces:**
- Consumes: `ReaderLookup.scriptFor/scriptsFor/builtInScriptFor`.
- Produces:
  - `PageStage.NoReader(language)` — emitted before any model runs when the requested/remembered source is uncovered, and after detection when the detected language is uncovered. Terminal like `NoText`.
  - `PageResult.reader` = `UserReader.revision` for `User`, `"builtin:ja"` / `"builtin:paddle"` otherwise. `PagePipeline.run` treats a cached page whose `reader` differs from the current reader for its `sourceLang` as not cached (re-read; old files without `reader` count as built-in).
  - `SetupNeed.NoReader(language)` from `PageTranslationController.setupNeed` when `l.source` is set and uncovered.
  - `ChapterTranslator.readiness(source: String?): ChapterReadiness` with `sealed interface ChapterReadiness { data object Ready; data class Missing(val files: List<ModelFile>); data class NoReader(val language: String) }`; `missingFor` stays as a wrapper returning `emptyList()` for `NoReader`. A queued chapter whose source became uncovered ends as failed with `"No reader for ${packLanguageName(lang)}"` (non-retryable).

- [ ] **Step 1: Write failing tests**

```kotlin
@Test fun requestedUncoveredSourceEmitsNoReaderAndRunsNothing() // source "ko", no readers -> stages == [NoReader("ko")], fake detector never called
@Test fun detectedUncoveredEmitsNoReader()                      // auto, translator.detectLanguage -> "ru" -> last stage NoReader("ru")
@Test fun detectedLanguageUsesUserReaderForReRead()             // reader(ru) -> fake factory.reader(User) called once after detection
@Test fun deletedReaderMidChapter()                             // reader(ko) used for page 1, store.delete, page 2 -> NoReader("ko")
@Test fun cachedPageFromOtherReaderRevisionIsReadAgain()        // cache result reader="ko1@aaaa", current "ko1@bbbb" -> detector called
@Test fun controllerSetupNeedNoReader()                         // controller with source "ko" -> SetupNeed.NoReader("ko")
@Test fun chapterReadinessNoReader()                            // readiness("ko") == ChapterReadiness.NoReader("ko")
```

- [ ] **Step 2: Run** `./gradlew :mangaworld:pagetranslate:jvmTest --tests "*NoReader*" --tests "*PageTranslationControllerTest" --tests "*ChapterTranslatorTest"` — Expected: FAIL.
- [ ] **Step 3: Implement** per Interfaces. `PageResult.reader` is serialized with a default so old cache files load.
- [ ] **Step 4: Run** `./gradlew :mangaworld:pagetranslate:jvmTest` — Expected: PASS.
- [ ] **Step 5: Commit** `feat(pagetranslate): block languages with no reader`

---

### Task 4: Installing readers — links, files, checks, updates

**Files:**
- Create (commonMain `readers/`): `HfLink.kt`, `ReaderDownloads.kt`, `UserReaderInstaller.kt`, `ReaderCheck.kt` (interface + result types)
- Create (jvmAndroidMain `onnx/`): `OnnxReaderCheck.kt`
- Modify: DI (commonMain + jvmAndroid)
- Test: `jvmTest/.../readers/HfLinkTest.kt`, `UserReaderInstallerTest.kt`, `jvmTest/.../onnx/OnnxReaderCheckTest.kt`

**Interfaces:**
- Consumes: `UserReaderStore`, `parseReaderDictionary`, `guessLanguages`, `ModelFileOps` (`openSink`, `sha256Hex`, `moveAtomically`, `deleteFile`, `makeDirs`, `fileLength`), the page-translate `HttpClient`, `Letterer`.
- Produces:
  - `data class HfLink(val repo: String, val revision: String, val path: String, val isFolder: Boolean)`; `fun parseHfLink(url: String): HfLink?` (null for non-HF links); `fun HfLink.resolveUrl(file: String): String` = `https://huggingface.co/$repo/resolve/$revision/$file`; folder listing URL `https://huggingface.co/api/models/$repo/tree/$revision/$path`.
  - `sealed interface LinkLookup { data class Folder(val models: List<RemoteFile>, val dictionaries: List<RemoteFile>, val suggestedDictionary: RemoteFile?); data class SingleModel(val model: RemoteFile); data class Failed(val message: String) }`, `data class RemoteFile(val name: String, val url: String, val bytes: Long?)`.
  - `class UserReaderInstaller(store, client, check: ReaderCheck, modelsDir)` with:
    - `suspend fun lookUp(url: String): LinkLookup` — folders list `.onnx` and `.txt`/`.json`; `suggestedDictionary` = same folder and name stem match first, else the only dictionary; files over `MAX_READER_FILE_BYTES` are listed but flagged by `bytes`.
    - `fun download(model: RemoteFile, dictionary: RemoteFile): Flow<InstallProgress>` → stages files in `readers/<newId>.tmp/`.
    - `fun import(model: PlatformFile, dictionary: PlatformFile): Flow<InstallProgress>` → copies into the same staging dir.
    - `suspend fun check(staged: StagedReader): List<CheckResult>`.
    - `suspend fun commit(staged: StagedReader, name: String, languages: List<String>, replacing: String? = null): UserReader` — moves staging dir to `readers/<id>/` (or swaps into `replacing`'s dir), saves metadata, keeps `addedAt` on replace.
    - `fun discard(staged: StagedReader)`.
    - `suspend fun checkForUpdate(reader: UserReader): RemoteFile?` — HEAD on `modelUrl`; changed when ETag, Last-Modified or Content-Length differ from the saved ones.
  - `sealed interface InstallProgress { data class Bytes(val file: String, val done: Long, val total: Long?); data class Staged(val reader: StagedReader); data class Failed(val message: String) }`; `data class StagedReader(val dir: String, val model: String, val dictionary: String, val source: ReaderSource, val guessedLanguages: List<String>)`.
  - `interface ReaderCheck { suspend fun run(modelPath: String, dictionary: List<String>): List<CheckResult> }`; `data class CheckResult(val title: String, val passed: Boolean, val detail: String)`. Titles exactly "Model opens", "Dictionary matches the model", "Reads sample text"; a failed check stops the later ones (they're omitted).
  - `OnnxReaderCheck(letterer: Letterer)`: (1) session opens, one input, output rank 3; (2) classes == dict + 2, or dict + 1 when dict ends with `" "`, detail on failure `"Dictionary has %,d characters; the model expects %,d. Pick the dictionary that came with this model."`; (3) letter 8–12 dictionary characters (seeded, letters only) on a white strip, read with `PaddleReader`, pass when edit distance ≤ 25% of the sample length; detail shows sample → read.

- [ ] **Step 1: Write failing tests**

```kotlin
@Test fun parsesHfVariants() {
    assertEquals(HfLink("someone/ppocr-onnx", "main", "korean", true), parseHfLink("https://huggingface.co/someone/ppocr-onnx/tree/main/korean/"))
    assertEquals(HfLink("someone/ppocr-onnx", "main", "korean/rec.onnx", false), parseHfLink("https://huggingface.co/someone/ppocr-onnx/blob/main/korean/rec.onnx"))
    assertEquals(HfLink("someone/ppocr-onnx", "main", "rec.onnx", false), parseHfLink("https://www.huggingface.co/someone/ppocr-onnx/resolve/main/rec.onnx?download=true"))
    assertEquals(HfLink("someone/ppocr-onnx", "main", "", true), parseHfLink("https://huggingface.co/someone/ppocr-onnx"))
    assertNull(parseHfLink("https://example.com/rec.onnx"))
}
@Test fun folderLookupSuggestsSiblingDictionary()     // MockEngine tree JSON with korean_rec.onnx + ppocrv5_korean_dict.txt -> suggestedDictionary.name == "ppocrv5_korean_dict.txt"
@Test fun directOnnxLinkIsSingleModel()               // "https://example.com/x/rec.onnx" -> SingleModel
@Test fun rejectsOtherExtensions()                    // lookUp("https://example.com/a.bin") -> Failed
@Test fun cancelledDownloadLeavesNothing()            // cancel collector mid-body -> readers/ has no dirs, store.readers empty
@Test fun oversizeFileFails()                         // Content-Length 301 MB -> InstallProgress.Failed, nothing staged
@Test fun commitReplacingKeepsAddedAtAndSwapsFiles()  // replace -> same id, addedAt kept, new sha
@Test fun updateDetectedByEtag()                      // saved etag "a", HEAD etag "b" -> checkForUpdate != null; same -> null

// OnnxReaderCheckTest — downloads a real PP-OCRv5 korean reader + dict at test time,
// pinned by sha256 (no committed binaries); skipped with Assume when offline, like the existing model tests.
@Test fun matchingPairPassesAllThree()
@Test fun wrongDictionaryFailsCheckTwoAndSkipsThree() // korean model + 3-line dict -> results.size == 2, results[1].passed == false
@Test fun notAnOnnxFailsCheckOne()                    // text file renamed .onnx -> results.size == 1, passed == false
```

- [ ] **Step 2: Run** `./gradlew :mangaworld:pagetranslate:jvmTest --tests "*HfLinkTest" --tests "*UserReaderInstallerTest" --tests "*OnnxReaderCheckTest"` — Expected: FAIL.
- [ ] **Step 3: Implement.** Downloads reuse `ModelStore`'s streaming pattern (64 KiB buffer, `.part` file, delete on failure/cancel via `try/finally`). Look up the real model/dict pair for the test from the snowfluke/ppu-paddle-ocr-models or monkt/paddleocr-onnx repo and pin both sha256 values in the test.
- [ ] **Step 4: Run** same command — Expected: PASS (OnnxReaderCheckTest may skip offline).
- [ ] **Step 5: Commit** `feat(pagetranslate): add readers from links and files, with checks`

---

### Task 5: Settings — Your readers section and add flow (phone)

**Files:**
- Create: `mangaworld/shared/src/commonMain/kotlin/com/programmersbox/manga/shared/translate/readers/UserReadersViewModel.kt`, `YourReadersSection.kt`, `AddReaderFlow.kt`
- Modify: `mangaworld/shared/src/commonMain/kotlin/com/programmersbox/manga/shared/translate/PageTranslationSettings.kt` (section under page models; `usedFor("paddleReader")` → "Used for Chinese, English and 46 Latin-script languages"), DI in the same file (`pageTranslationSettings`)
- Test: `mangaworld/shared/src/jvmTest/kotlin/com/programmersbox/manga/shared/translate/readers/UserReadersViewModelTest.kt`

**Interfaces:**
- Consumes: `UserReaderStore`, `UserReaderInstaller`, `CheckResult`, `StagedReader`, `PageTranslationSettingsViewModel`'s existing "In use" signal.
- Produces:
  - `class UserReadersViewModel(store, installer, inUse: () -> Boolean)` with `val state: StateFlow<UserReadersState>`; actions `startLink()`, `startFiles()`, `lookUp(url)`, `pick(model, dictionary)`, `download()`, `import(model: PlatformFile, dictionary: PlatformFile)`, `saveAnyway()`, `setName`, `toggleLanguage`, `save()`, `cancel()`, `back()`, `rename(id, name)`, `setLanguages(id, list)`, `checkForUpdate(id)`, `useUpdate()`, `replaceFiles(id, model, dictionary)`, `delete(id)`, `undoDelete()`.
  - `data class UserReadersState(val readers: List<ReaderRow>, val flow: AddStep?, val banner: UpdateBanner?, val undo: UserReader?)`; `sealed interface AddStep { Choose; Link(url, lookup: LinkLookup?, loading); Files(model: String?, dictionary: String?); Progress(file, done, total); Checks(results: List<CheckResult>, running: Boolean); Languages(name, languages: List<String>, guessedFrom: String) }`; `data class ReaderRow(val reader: UserReader, val notUsedFor: List<String>, val inUse: Boolean)`.
  - Composables `YourReadersSection(state, vm)` and `AddReaderFlow(state, vm)`: sheet = `ModalBottomSheet(rememberModalBottomSheetState(skipPartiallyExpanded = true))` with "From a link"/"From files"; steps full-screen in an `OtakuScaffold` (take content padding from the scaffold), `AnimatedContent` slide+fade reversed on Back; check rows pop with a spring; new row `Modifier.animateItem()`; row menu `DropdownMenu` (Rename, Languages, Check for update — link readers only, Replace files, Delete); update banner `AnimatedVisibility(expandVertically)`; delete shows a Undo snackbar/toast; "Add language" picker over `TranslationLanguages`. Save is disabled while languages are empty. Check 3 failure shows "Save anyway"; on update "Use anyway"; all pass on update shows "Use new file".

- [ ] **Step 1: Write failing tests**

```kotlin
@Test fun linkFlowReachesLanguagesWithGuess()    // fake installer: lookUp -> Folder, download -> Staged(guessed ko), checks all pass -> flow is Languages(languages = ["ko"])
@Test fun wrongDictionaryStaysOnChecks()          // check 2 fails -> flow is Checks, save() does nothing, store empty
@Test fun sampleFailOffersSaveAnyway()            // only check 3 fails -> saveAnyway() moves to Languages
@Test fun saveDisabledWithoutLanguages()          // Languages(languages = []) -> save() no-op
@Test fun cancelDiscardsStaged()                  // cancel() -> installer.discard called
@Test fun deleteInUseIsRefused()                  // inUse = true -> delete no-op, row.inUse true
@Test fun deleteThenUndoRestores()
@Test fun updateKeepsOldUntilConfirmed()          // checkForUpdate -> banner; useUpdate -> checks -> commit(replacing = id) only after confirm
@Test fun notUsedForListsLanguagesTakenByNewer()
```

- [ ] **Step 2: Run** `./gradlew :mangaworld:shared:jvmTest --tests "*UserReadersViewModelTest"` — Expected: FAIL.
- [ ] **Step 3: Implement** per Interfaces; follow the VM test teardown rules already used in `mangaworld/shared` tests (clear and join before `resetMain`).
- [ ] **Step 4: Run** same command, then `./gradlew :mangaworld:assembleNoFirebaseDebug` — Expected: PASS, build OK.
- [ ] **Step 5: Commit** `feat(mangaworld): Your readers settings and add flow`

---

### Task 6: Desktop add-reader dialog

**Files:**
- Create: `mangaworld/shared/src/commonMain/kotlin/com/programmersbox/manga/shared/translate/readers/AddReaderDialog.kt`
- Modify: `PageTranslationSettings.kt` (table layout → dialog instead of sheet + pages)
- Test: `mangaworld/shared/src/jvmTest/kotlin/com/programmersbox/manga/shared/translate/readers/AddReaderDialogTest.kt` (Compose UI test)

**Interfaces:**
- Consumes: `UserReadersViewModel`, `UserReadersState`, `AddStep`.
- Produces: `@Composable fun AddReaderDialog(state: UserReadersState, vm: UserReadersViewModel, onDismiss: () -> Unit)` — first step shows a Link field, "or", and a drop zone accepting `.onnx` + `.txt`/`.json` via `Modifier.dragAndDropTarget` (plus Browse… with the FileKit picker); later steps reuse the step content composables from Task 5 inside the dialog. Scale + fade entrance.

- [ ] **Step 1: Write failing test**

```kotlin
@Test fun droppingBothFilesStartsImport()   // simulate drop of rec.onnx + dict.txt -> vm.import called with both
@Test fun droppingOnlyModelAsksForDictionary() // drop rec.onnx -> text "Pick the .txt dictionary that came with the model" shown
```

- [ ] **Step 2: Run** `./gradlew :mangaworld:shared:jvmTest --tests "*AddReaderDialogTest"` — Expected: FAIL.
- [ ] **Step 3: Implement.**
- [ ] **Step 4: Run** same command and `./gradlew :mangaworld:desktop:compileKotlinJvm` — Expected: PASS.
- [ ] **Step 5: Commit** `feat(mangaworld): desktop add reader dialog`

---

### Task 7: Reader and chapter UI — From list groups, "No reader"

**Files:**
- Modify: `mangaworld/shared/src/commonMain/kotlin/com/programmersbox/manga/shared/reader/translate/TranslateOptions.kt:188,343-375` (`FromList`), `TranslateChip.kt:115`, `BubblePanel.kt:172`, `translate/ChapterTranslatePrompt.kt`, `translate/ChapterTranslateRequests.kt` (use `readiness`), terminal-stage `when`s (`TranslateOptions.kt:303`)
- Test: extend `mangaworld/shared/src/jvmTest/.../reader/translate/TranslateOptionsTest.kt` (or create), `.../translate/ChapterTranslateRequestsTest.kt`

**Interfaces:**
- Consumes: `ReaderLookup.covered/scriptFor/readerLabel`, `PageStage.NoReader`, `SetupNeed.NoReader`, `ChapterReadiness.NoReader`, `MangaPageTranslationRoute`.
- Produces:
  - `FromList(languages, readers: List<FromRow>, …)` with `data class FromRow(val code: String, val readerName: String?)`; sections: Auto-detect, "Your readers" (rows whose `readerName != null`, subtitle = reader name, plus "· source language" when it is the title's source), "Built in" (covered built-in languages not owned by a user reader), then "Need another script? Add a reader in Settings" which navigates to `MangaPageTranslationRoute`. Sticky headers; `Modifier.animateItem()` on every item.
  - `targetReadable` (`TranslateOptions.kt:188`) uses `lookup.covered()`.
  - `PageStage.NoReader` → chip/panel message "No reader for {Language}" with an "Add a reader" action → `MangaPageTranslationRoute`; `SetupNeed.NoReader` shows the same in the setup sheet.
  - `PageStage.NoText` copy for user-reader pages: "No text found on this page. The text finder may not see this script; your reader only runs on text the finder finds." (when the current script is `User`; otherwise keep "No text on this page").
  - Chapter prompt: `ChapterReadiness.NoReader` → body "No reader for {Language}" with "Add a reader" button; Translate disabled; nothing queued.

- [ ] **Step 1: Write failing tests**

```kotlin
@Test fun fromListGroupsUserReadersFirst()      // rows: ko(Korean reader), ja(null), en(null) -> section order Auto, Your readers[ko], Built in[en, ja]
@Test fun userOwnedBuiltInLanguageMovesToYourReaders() // en owned by a user reader -> en only under Your readers
@Test fun promptBlocksUncoveredLanguage()       // requests with source ko, no reader -> prompt state NoReader("ko"), queue untouched
```

- [ ] **Step 2: Run** `./gradlew :mangaworld:shared:jvmTest --tests "*TranslateOptionsTest" --tests "*ChapterTranslateRequestsTest"` — Expected: FAIL.
- [ ] **Step 3: Implement.**
- [ ] **Step 4: Run** `./gradlew :mangaworld:shared:jvmTest :mangaworld:pagetranslate:jvmTest :mangaworld:assembleNoFirebaseDebug :mangaworld:desktop:compileKotlinJvm` — Expected: PASS.
- [ ] **Step 5: Commit** `feat(mangaworld): user readers in the From list and no-reader states`
