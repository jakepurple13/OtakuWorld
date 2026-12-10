# Manga Page Translation — Plan 1: Foundation Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

> The `kmpuiviews` split landed in `develop` (PR #2772) and this branch is rebased onto it.
> `mangaworld:shared` depends on `:kmpuiviews:shell`; the new module depends on core
> `:kmpuiviews` (+ `:kmpuiviews:designsystem` if it needs shared composables), never on shell or features. Paths below use the post-split layout:
> `TranslationHandler` stays in `:kmpuiviews` (core, `kmpuiviews/src/commonMain/.../domain/`), the
> desktop translator lives in `:kmpuiviews:feature:translation` (`kmpuiviews/feature/translation/src/jvmMain/.../translation/`).
> Re-check those two paths after the rebase; if they moved, update Task 1 only.

**Goal:** A reader on MangaWorld (Android `full`/`noCloudFirebase`, and desktop) taps 文A and the
current page, plus the next 2, are re-lettered in the target language, using LemonMTL's ONNX models
and the app's existing translator.

**Architecture:** New KMP module `:mangaworld:pagetranslate`. `commonMain` holds models, the stage
interfaces, the page pipeline, caching, title prefs and lettering (Compose `TextMeasurer` drawing
into an `ImageBitmap`). A `jvmAndroidMain` intermediate source set holds the ONNX stage
implementations ported from LemonMTL (ONNX Runtime's Java API `ai.onnxruntime` is identical on
Android and JVM). The reader shows a translated page by passing the rendered PNG's file URL to the
existing image loaders instead of the remote URL; reveal animations are a Compose overlay.

**Tech Stack:** Kotlin Multiplatform, Compose Multiplatform, ONNX Runtime 1.32.0
(`com.microsoft.onnxruntime:onnxruntime-android` / `com.microsoft.onnxruntime:onnxruntime`), Ktor,
kotlinx.serialization, Koin, Kamel.

**Spec:** `docs/superpowers/specs/2026-12-07-manga-page-translation-design.md`
**Mockup:** https://claude.ai/artifact/RPJzBpYnYTxcvUBs77d7Dv (flows "Turn it on while reading" and
"First-time setup", phone and desktop)
**Port source:** https://github.com/finnuen/LemonMTL (Apache-2.0), `app/src/main/java/lemon/mtl/`.
Keep LemonMTL's copyright header and add a `NOTICE` entry for every ported file.

## Plans in this series

1. **Foundation (this plan):** translator pair API, module, models, pipeline, cache, reader toggle
   with scan/outline/reveal animations, first-time setup, prefetch.
2. **Reader extras:** hold-文A options popover (From ⇄ To, SFX, lettering size, remember, retranslate,
   show original), re-letter from cached OCR, bubble sheet (only while on), hold-to-peek, edit,
   desktop side panel + hover link + compare slider + `⇧T`.
3. **Chapters & housekeeping:** Download + translate (phone worker, desktop queue + "next 5"),
   chapter badge, *Page translation* section in Translation models (model rows with licences, font
   packs), cache eviction, orphan sweep via `DownloadSidecarRoots`, MangaWorld sweep roots.

## Global Constraints

- Only extracted text goes to the translator. Page images never leave the device.
- With translation off, the reader behaves exactly as today (no new tap handling, no pipeline work).
- Android: 文A shows only when `TranslationModelHandler.isAvailable`; hidden on `noFirebase`.
  Desktop: 文A always shows; with no engine configured, setup links to the desktop Translation page.
- Translator: the existing `TranslationHandler`. No new engine or engine picker.
- From default: `KmpApiService.language` (Mihon `lang`); `null`/`""`/`"all"` ⇒ auto-detect on OCR text.
  To default: `NewSettingsHandling.translationTargetLanguage`.
- v1 source scripts: Japanese (CharSpot nano), Chinese, English and 46 Latin-script languages
  (PaddleOCR PP-OCRv6 small). No reader packs.
- Prefetch: the next **2** pages after the visible one.
- Lettering size default **90%** of the fitted size.
- Models are downloaded on request from `https://huggingface.co/finnuen/lemon-mtl-models/resolve/main/`,
  SHA-256 verified, never bundled, never hosted by us. Default files (bytes / sha256):
  - `animetext_yolo12n.onnx` 10502045 `1964b71a8ff4f12920ac4fba9abde57ed7b0ef5c41bd50a78df85b7dc19c2e14` (GPL-3.0)
  - `comic_text_bubble_detector_int8.onnx` 11120765 `5fe9e4f576e49d4e7e8b0e029d6d3cdc252abd4694113e1cae120e62c931ea79`
  - `charspot_nano.onnx` 6926056 `f4fc3f4d59f982f050dd4f57bde0e8d7335041a224c3813a5dfbc20c34b0e28c` (CC BY-NC-SA 4.0)
  - `charspot_nano_vocab.json` 48538 `9f1059427b54216c869dbf1244157f86bef74b1a0061c46a6001402c6f0c1dbf`
  - `paddle_v6_small_det.onnx` 9880512 `d73e0058b7a8086bbd57f3d10b8bcd4ff95363f67e06e2762b5e814fe9c9410e` (Apache-2.0)
  - `paddle_v6_small_rec.onnx` 21159378 `5435fd747c9e0efe15a96d0b378d5bd157e9492ed8fd80edf08f30d02fa24634`
  - `paddle_v6_dict_18708.json` 131073 `46f800890c516f8a4e9e9d690f1ef9dc8d36782333463363d80307d572acb8be`
  - `hayai_inpaint_nano_512.onnx` 9198267 `77780a305b84485df69eac2405fff715efd3ba36bef94ccec552dcda44197f4e`
- New module ⇒ `CI=true ./gradlew ciModuleGraph`, commit `ci/module-graph.json`.
- iOS opt-in: `iosMain` stubs only; gate iOS config behind `AppInfo.includeIos(project)`.
- Non-transitive R; every lazy item `Modifier.animateItem()`; ModalBottomSheet uses
  `rememberModalBottomSheetState(skipPartiallyExpanded = true)`.
- Model test fixtures are downloaded at test time (pinned sha256), never committed.
- VM tests: `setMain(newSingleThreadContext(...))`, `clearAndJoin()` before `resetMain`, no sleeps.

## Review Focus

1. Translator fails mid-page (offline, Ollama down, ML Kit pack missing) ⇒ original page stays
   shown, chip says "Couldn't translate · Retry", no partial lettering. Test in Task 8.
2. Page with no text (cover, splash art) ⇒ shown unchanged, chip "No text on this page", no error,
   nothing sent to the translator. Test in Task 8.
3. Source equals target (an English manga with To = English) ⇒ no translator calls, page unchanged.
   Test in Task 8.
4. Leaving the chapter or turning translation off while pages are in the pipeline ⇒ jobs
   cancelled, no result applied afterwards. Test in Task 10.
5. Model download interrupted or corrupt ⇒ no partial file is ever loaded; retry resumes cleanly.
   Test in Task 3.

---

### Task 1: Translator pair API

**Files:**
- Modify: `kmpuiviews/src/commonMain/kotlin/com/programmersbox/kmpuiviews/domain/TranslationHandler.kt`
- Modify: `sharedutils/src/{full,noCloudFirebase,noFirebase}/java/TranslatorUtils.kt` (`TranslateItems`)
- Modify: `UIViews/src/main/java/com/programmersbox/uiviews/di/KmpInteropModule.kt` (`TranslationItemHandler`)
- Modify: `kmpuiviews/feature/translation/src/jvmMain/.../translation/DesktopTranslationHandler.kt`
- Modify: `kmpuiviews/testing/src/jvmMain/kotlin/com/programmersbox/kmpuiviews/testing/Fakes.kt` (`FakeTranslationHandler`)
- Test: `kmpuiviews/feature/translation/src/jvmTest/.../translation/DesktopTranslationHandlerTest.kt`

**Interfaces:**
- Produces on `TranslationHandler`:
  - `suspend fun translate(text: String, source: String, target: String): String` — throws on failure (no notifier, no fallback to input).
  - `suspend fun detectLanguage(text: String): String?` — BCP-47 code or null.
- Produces on `TranslateItems`: `suspend fun translate(text: String, source: String, target: String): String`, `suspend fun detect(text: String): String?` (noFirebase: throws `UnsupportedOperationException` / returns null).

- [ ] **Step 1: Write failing tests** in `DesktopTranslationHandlerTest`:
  `pairTranslate_usesGivenLanguages_withoutDetection` (fake engine records `("ja","es")`, fake detector never called),
  `pairTranslate_propagatesEngineFailure` (engine throws `TranslationUnavailable` ⇒ `assertFailsWith<TranslationUnavailable>`; notifier gets nothing),
  `detectLanguage_returnsDetectorResult` (`"ja"`).
- [ ] **Step 2:** Run `./gradlew :kmpuiviews:feature:translation:jvmTest --tests "*DesktopTranslationHandlerTest*"` — FAIL (unresolved).
- [ ] **Step 3:** Add both methods to the interface (no defaults), implement on desktop (engine chosen as in `translate(text)`; missing engine ⇒ `TranslationUnavailable("Pick a translation engine in Settings → Translation")`), Android (`TranslateItems` with ML Kit `TranslatorOptions(source, target)` and `LanguageIdentification`; `"und"` ⇒ null), and fakes.
- [ ] **Step 4:** Re-run the test — PASS. Then `./gradlew :UIViews:compileNoFirebaseDebugKotlin :UIViews:compileFullDebugKotlin` — BUILD SUCCESSFUL.
- [ ] **Step 5: Commit** `feat(translation): explicit source/target translate and language detection`

### Task 2: Module, core types, stage interfaces

**Files:**
- Create: `mangaworld/pagetranslate/build.gradle.kts` (plugins as `mangaworld/shared`: `otaku-multiplatform`, compose MP, compose compiler, serialization; deps `projects.kmpuiviews`, `projects.kmpmodels`, Koin, Ktor, Kamel; `jvmAndroidMain` intermediate source set depending on `commonMain`, with `androidMain`/`jvmMain` depending on it; `androidMain` → `onnxruntime-android:1.32.0`, `jvmMain` → `onnxruntime:1.32.0`; add both to `gradle/libs.versions.toml`)
- Modify: `settings.gradle.kts` (`include(":mangaworld:pagetranslate")`)
- Create: `mangaworld/pagetranslate/src/commonMain/kotlin/com/programmersbox/manga/pagetranslate/model/PageModels.kt`
- Create: `.../pagetranslate/stage/Stages.kt`
- Test: `mangaworld/pagetranslate/src/jvmTest/.../model/PageModelsTest.kt`

**Interfaces (Produces):**
```kotlin
@Serializable data class Box(val left: Float, val top: Float, val right: Float, val bottom: Float)
@Serializable data class Bubble(val id: Int, val text: Box, val balloon: Box?, val isSfx: Boolean,
    val vertical: Boolean, val source: String = "", val translation: String = "")
@Serializable data class PageResult(val pageUrl: String, val width: Int, val height: Int,
    val sourceLang: String, val targetLang: String, val bubbles: List<Bubble>)
class PixelImage(val width: Int, val height: Int, val argb: IntArray)
enum class SourceScript { Japanese, PaddleBuiltIn }   // v1 only
fun scriptFor(lang: String): SourceScript              // "ja" -> Japanese, else PaddleBuiltIn

interface TextDetector { suspend fun detect(image: PixelImage): List<Bubble> }      // boxes + balloon + isSfx + vertical
interface TextReader   { suspend fun read(image: PixelImage, bubbles: List<Bubble>): List<Bubble> } // fills source
interface Cleaner      { suspend fun clean(image: PixelImage, bubbles: List<Bubble>): PixelImage }
interface Letterer     { suspend fun letter(clean: PixelImage, bubbles: List<Bubble>, sizeFraction: Float): PixelImage }
interface StageFactory { suspend fun detector(): TextDetector; suspend fun reader(script: SourceScript): TextReader
                         suspend fun cleaner(): Cleaner; fun letterer(): Letterer; fun close() }
```
- `PixelImage` ⇄ `ImageBitmap` via `expect fun PixelImage.toImageBitmap(): ImageBitmap`, `fun ImageBitmap.toPixelImage(): PixelImage` (common, `readPixels`), `expect fun PixelImage.encodePng(): ByteArray`.

- [ ] **Step 1:** Test `pageResult_roundTripsJson`, `scriptFor_mapsJapaneseOnly` (`"ja"`→Japanese; `"es"`,`"zh"`,`"en"`→PaddleBuiltIn), `pixelImage_pngRoundTrip` (2×2 known pixels encode→decode equal).
- [ ] **Step 2:** `./gradlew :mangaworld:pagetranslate:jvmTest` — FAIL.
- [ ] **Step 3:** Implement; iOS `actual`s throw `UnsupportedOperationException`.
- [ ] **Step 4:** Test PASS; `CI=true ./gradlew ciModuleGraph` updates `ci/module-graph.json`.
- [ ] **Step 5: Commit** `feat(pagetranslate): module, page models and stage contracts`

### Task 3: Model manifest and store

**Files:**
- Create: `.../pagetranslate/models/ModelManifest.kt`, `.../models/ModelStore.kt`
- Create: `expect fun pageTranslateModelsDir(): String` (android: `filesDir/pagetranslate/models`; jvm: under the app data dir used by other desktop stores)
- Test: `.../jvmTest/.../models/ModelStoreTest.kt` (Ktor `MockEngine`)

**Interfaces (Produces):**
```kotlin
data class ModelFile(val name: String, val bytes: Long, val sha256: String, val licence: String)
object ModelManifest { const val BASE = "https://huggingface.co/finnuen/lemon-mtl-models/resolve/main/"
  val detector: List<ModelFile>; val bubbles: List<ModelFile>; val japaneseReader: List<ModelFile>
  val paddleReader: List<ModelFile>; val cleaner: List<ModelFile>
  fun required(script: SourceScript): List<ModelFile> }
sealed interface ModelDownload { data class Progress(val file: String, val fraction: Float): ModelDownload
  data object Done: ModelDownload; data class Failed(val file: String, val message: String): ModelDownload }
class ModelStore(client: HttpClient, dir: String) {
  fun missing(script: SourceScript): List<ModelFile>
  fun ensure(script: SourceScript): Flow<ModelDownload>
  fun path(file: ModelFile): String }
```
Values: exactly the file list, sizes and hashes in Global Constraints. Download to `<name>.part`, verify SHA-256, then atomic rename; a mismatching or interrupted `.part` is deleted.

- [ ] **Step 1:** Tests `required_japanese_isDetectorBubblesCharspotCleaner` (5 files), `required_paddle_swapsReader` (6 files), `ensure_verifiesAndInstalls`, `ensure_badHash_failsAndLeavesNoFile`, `ensure_interrupted_noPartialLoaded_thenRetrySucceeds` (Review Focus 5), `missing_isEmptyAfterInstall`. Use small fake files with their computed hashes through a test manifest overload `ModelStore(client, dir, manifest = ...)`.
- [ ] **Step 2:** Run — FAIL. **Step 3:** Implement. **Step 4:** Run — PASS.
- [ ] **Step 5: Commit** `feat(pagetranslate): model manifest and verified downloads`

### Task 4: ONNX detection stages (port)

**Files:**
- Create in `jvmAndroidMain/.../onnx/`: `OnnxSessions.kt` (one `OrtEnvironment`, lazy `OrtSession` per file, thread count = `min(4, availableProcessors)`), `AnimeTextDetector.kt`, `BubbleDetector.kt`, `Polygons.kt`, `BoxMath.kt`, `StageMerge.kt` — ported from LemonMTL `ai/AnimeTextDetector.kt`, `ai/BubbleDetector.kt`, `ai/Polygons.kt`, `domain/BoxMath.kt`, `domain/StageMerge.kt`.
- Test: `jvmTest/.../onnx/DetectionModelTest.kt`

**Interfaces:** Produces `class OnnxTextDetector(sessions: OnnxSessions) : TextDetector` (YOLO12n text boxes merged with bubble boxes; `isSfx` from boxes with no balloon and LemonMTL's SFX class; `vertical` = box height > 1.3 × width).

Port rule: replace `android.graphics.Bitmap` with `PixelImage`, `RectF` with `Box`; tensor preprocessing reads `argb` directly. Drop the editor-only code paths (selection, history, layout model).

- [ ] **Step 1:** Model test (runs only with `-Potaku.modelTests=true`; downloads the two detector files to the Gradle build dir, verifying sha256): draws a white page with two black-outlined ellipses containing `今日こそ` / `決着をつける` in a CJK font via Skia, asserts `detect()` returns ≥2 bubbles whose `text` boxes lie inside the ellipses. Plus a plain unit test `boxMath_mergeOverlapping` copied from LemonMTL's `domain` tests.
- [ ] **Step 2:** Run both — FAIL. **Step 3:** Port. **Step 4:** Run `./gradlew :mangaworld:pagetranslate:jvmTest -Potaku.modelTests=true` — PASS.
- [ ] **Step 5: Commit** `feat(pagetranslate): port text and bubble detection`

### Task 5: OCR stages (port)

**Files:** `jvmAndroidMain/.../onnx/CharSpotReader.kt` (from `ai/CharSpotOcr.kt`), `PaddleReader.kt` (from `ai/PaddleOcr.kt` + needed parts of `ai/OcrEngine.kt`, `domain/OcrLines.kt`); Test `jvmTest/.../onnx/OcrModelTest.kt`.

**Interfaces:** Produces `class CharSpotReader(sessions) : TextReader`, `class PaddleReader(sessions) : TextReader`; `source` filled per bubble, whitespace-trimmed, vertical lines joined in reading order.

- [ ] **Step 1:** Model tests (same gating): rendered `今日こそ` in a vertical box ⇒ CharSpot returns it exactly; rendered `Hola, ¿qué tal?` ⇒ Paddle returns it (case-sensitive, allow trailing space trim). Unit test `ocrLines_joinsVerticalColumnsRightToLeft` ported from LemonMTL tests.
- [ ] **Steps 2–4:** FAIL → port → PASS.
- [ ] **Step 5: Commit** `feat(pagetranslate): port CharSpot and PaddleOCR readers`

### Task 6: Cleaner (port)

**Files:** `jvmAndroidMain/.../onnx/HayaiCleaner.kt` (from `ai/InpaintEngine.kt` nano-512 path, `ai/InpaintTiles.kt`, `domain/MaskTrim.kt`); `jvmAndroidMain/.../onnx/OnnxStageFactory.kt` implementing `StageFactory` (letterer from Task 7); Test `jvmTest/.../onnx/CleanerModelTest.kt`.

- [ ] **Step 1:** Model test: page with black text inside a white ellipse ⇒ after `clean`, ≥98% of pixels inside the text box are within 24 of white luminance; pixels outside all boxes unchanged.
- [ ] **Steps 2–4:** FAIL → port → PASS.
- [ ] **Step 5: Commit** `feat(pagetranslate): port Hayai inpainting and stage factory`

### Task 7: Letterer

**Files:** `commonMain/.../letter/ComposeLetterer.kt` (port of `render/TextFit.kt` + text drawing from `render/PageRenderer.kt` onto `CanvasDrawScope` over an `ImageBitmap`, using `TextMeasurer`), `expect fun platformFontResolver(): FontFamily.Resolver`; Test `jvmTest/.../letter/ComposeLettererTest.kt`.

**Interfaces:** `class ComposeLetterer(resolver: FontFamily.Resolver, density: Density) : Letterer`. Fit: target box = `balloon` shrunk by 12% if present else `text` box; start at the largest size whose layout fits, multiply by `sizeFraction`; centre-aligned; black fill with 2px white outline; SFX drawn in a bold display style rotated to match the source box aspect. Uppercase for Latin targets (manga lettering convention). RTL targets use `TextDirection.Rtl`.

- [ ] **Step 1:** Tests `letter_fitsInsideBalloon` (laid-out bounds ⊂ target box for `"Today we settle this."` in a 120×80 balloon), `letter_sizeFractionScales` (0.9 ⇒ font size ≈ 0.9 × fitted ±0.5sp), `letter_rtlForArabic`, `letter_leavesOutsidePixelsUntouched`.
- [ ] **Steps 2–4:** FAIL → implement → PASS.
- [ ] **Step 5: Commit** `feat(pagetranslate): Compose letterer`

### Task 8: Page pipeline

**Files:** `commonMain/.../PagePipeline.kt`; Test `jvmTest/.../PagePipelineTest.kt` (fake stages + `FakeTranslationHandler`).

**Interfaces:**
```kotlin
sealed interface PageStage { data object Finding: PageStage; data class Found(val bubbles: List<Bubble>): PageStage
  data object Lettering: PageStage
  data class Done(val result: PageResult, val renderedPath: String, val cleanedPath: String): PageStage
  data object NoText: PageStage; data object SameLanguage: PageStage
  data class Failed(val message: String): PageStage }
class PagePipeline(stages: StageFactory, translator: TranslationHandler, cache: PageCache) {
  fun run(pageUrl: String, image: PixelImage, source: String?, target: String,
          sizeFraction: Float = 0.9f): Flow<PageStage> }
```
Order: detect → (none ⇒ `NoText`) → read with `scriptFor(source ?: "ja")`, then if `source == null` `detectLanguage(all text joined)` (null ⇒ `Failed("Couldn't tell the page language")`; if detected script needs a different reader, re-read) → `source == target` ⇒ `SameLanguage` → translate each non-blank bubble with `translate(text, source, target)` (sequential, cancellable) → clean → letter → write PNGs + JSON via cache → `Done`. Any translator exception ⇒ `Failed(e.message)` and nothing cached. Cached `Done` for the same `(pageUrl, target)` is returned immediately.

- [ ] **Step 1:** Tests: `emitsFindingFoundLetteringDone_inOrder`, `noBubbles_emitsNoText_andNeverCallsTranslator` (RF 2), `sameLanguage_skipsTranslator` (RF 3), `translatorThrows_emitsFailed_andCachesNothing` (RF 1), `autoDetect_usesDetectedLanguage`, `cachedPage_returnsDoneWithoutStages`, `onlyBubbleText_reachesTranslator` (fake records inputs; assert equals OCR strings, no image data).
- [ ] **Steps 2–4:** FAIL → implement → PASS.
- [ ] **Step 5: Commit** `feat(pagetranslate): page pipeline`

### Task 9: Page cache and title prefs

**Files:** `commonMain/.../PageCache.kt`, `commonMain/.../TitlePrefs.kt`, `expect fun pageTranslateCacheDir(): String`; Tests `PageCacheTest.kt`, `TitlePrefsTest.kt`.

**Interfaces:**
```kotlin
class PageCache(dir: String) { fun get(pageUrl: String, target: String): PageStage.Done?
  fun put(result: PageResult, rendered: PixelImage, cleaned: PixelImage): PageStage.Done
  fun clearAll() }                       // key = sha1(pageUrl); files <key>/page.json, clean.png, <target>.png
@Serializable data class TitleTranslation(val enabled: Boolean, val source: String?, val target: String?)
class TitlePrefs(file: String) { fun get(itemUrl: String): TitleTranslation?
  fun set(itemUrl: String, value: TitleTranslation) }   // one JSON file, written atomically
```
- [ ] **Step 1:** Tests `put_thenGet_sameTarget`, `get_otherTarget_isNull`, `titlePrefs_persistAcrossInstances`, `titlePrefs_corruptFile_readsAsEmpty`.
- [ ] **Steps 2–4:** FAIL → implement → PASS. **Step 5: Commit** `feat(pagetranslate): page cache and per-title prefs`

### Task 10: Reader controller

**Files:** `commonMain/.../reader/PageTranslationController.kt`; Modify `mangaworld/shared/build.gradle.kts` (`implementation(projects.mangaworld.pagetranslate)`); Test `jvmTest/.../reader/PageTranslationControllerTest.kt`.

**Interfaces:**
```kotlin
class PageTranslationController(pipeline: PagePipeline, models: ModelStore, prefs: TitlePrefs,
    translator: TranslationHandler, settings: NewSettingsHandling, scope: CoroutineScope,
    loadImage: suspend (url: String) -> PixelImage) {
  val available: Boolean                                   // Android: TranslationModelHandler.isAvailable; desktop true
  val enabled: StateFlow<Boolean>
  val needsSetup: StateFlow<SetupNeed?>                    // Language, Models(missing), NoEngine
  fun pageState(url: String): StateFlow<PageStage?>
  fun displayUrl(url: String): String                      // file:// rendered path when Done, else url
  fun open(itemUrl: String, sourceLang: String?)           // sourceLang from KmpApiService.language
  fun toggle(); fun onPageVisible(urls: List<String>, index: Int); fun close() }
```
`onPageVisible` runs the visible page then the next **2**; earlier jobs for pages outside that window are cancelled. `toggle()` off cancels all jobs and `displayUrl` returns originals. `close()` cancels everything; late results are dropped.

- [ ] **Step 1:** Tests `toggleOn_runsVisibleAndNext2`, `movingOn_cancelsPagesOutsideWindow`, `toggleOff_cancelsAndRestoresOriginals` (RF 4), `close_dropsLateResults` (RF 4), `sourceAll_isAutoDetect`, `firstToggle_withMissingModels_emitsSetupNeed`, `enabledIsRememberedPerTitle`.
- [ ] **Steps 2–4:** FAIL → implement → PASS. **Step 5: Commit** `feat(pagetranslate): reader controller with prefetch`

### Task 11: Reader UI — toggle, animations, setup

**Files:**
- Modify: `mangaworld/shared/src/commonMain/.../reader/AppBars.kt` (`BottomBar`: 文A `IconButton`, filled lemon when on; hidden when `!controller.available`)
- Modify: `.../reader/Pages.kt` (`ZoomableImage` gets `painter = controller.displayUrl(url)` and an overlay)
- Modify: `.../reader/ReaderKeys.kt` (+ `ReaderKeys.jvm.kt`): `T` toggles
- Modify: `.../reader/ReaderCompose.kt` / `ReadViewModel.kt`: create controller per reader, `open(itemUrl, source.language)`, `close()` in `onCleared`
- Create: `.../reader/translate/TranslateOverlay.kt`, `.../reader/translate/TranslateSetupSheet.kt`, `.../reader/translate/TranslateChip.kt`
- Desktop toolbar: the reader toolbar entry used by `mangaworld:desktop` gets the same button with `T` hint.
- Test: `mangaworld/shared/src/jvmTest/.../reader/TranslateOverlayUiTest.kt`, `ReaderKeysTest.kt` (extend)

Motion (match the mockup): `Finding` ⇒ lemon gradient band sweeping top→bottom, 1.5 s, repeating (`rememberInfiniteTransition`, drawn with `drawWithContent`); `Found` ⇒ dashed outline + number badge per bubble, scale 0.9→1.06→1, staggered 120 ms; `Done` ⇒ underneath shows the rendered page, overlay draws the original image clipped to each bubble box and animates each clip to empty top→bottom (350 ms, stagger 120 ms), then the overlay leaves. Overlay maps image coords through the `ContentScale.Fit` rect; when zoom ≠ 1 skip the reveal and swap directly. Chip (top centre, `AnimatedVisibility`): "Finding text · page N", "Reading N bubbles", "Translated · pages N and N+1 ready", "No text on this page", "Couldn't translate · Retry". Bubble taps: none in this plan.

Setup sheet (`ModalBottomSheet`, skip partial): step 1 From (source or "Auto-detect") / To (global target, read-only here, "Change in Translation models"); step 2 model rows with size, licence and `LinearWavyProgressIndicator`; desktop `NoEngine` ⇒ single row with a button navigating to the desktop Translation page.

- [ ] **Step 1:** UI tests: `buttonHidden_whenUnavailable`, `tapWhenOff_doesNothingNew` (click on a page area with translation off ⇒ page turns, no controller calls), `finding_showsSweepAndChip`, `noText_showsChip`, `failed_showsRetry_andOriginalImage`; `ReaderKeysTest.t_togglesTranslation`.
- [ ] **Steps 2–4:** FAIL → implement → PASS (`./gradlew :mangaworld:shared:jvmTest`).
- [ ] **Step 5: Commit** `feat(reader): page translation toggle, motion and setup`

### Task 12: Wiring, platforms, verification

**Files:** `commonMain/.../di/PageTranslateModule.kt` (Koin: `ModelStore`, `PageCache`, `TitlePrefs`, `StageFactory` → `OnnxStageFactory`, `PagePipeline`, controller `factory`); include it from MangaWorld Android app module and `mangaworld:desktop`; `iosMain` stub module that binds an unavailable controller; `NOTICE` entries; `ci/module-graph.json`.

- [ ] **Step 1:** `./gradlew :mangaworld:assembleFullDebug :mangaworld:assembleNoFirebaseDebug :mangaworld:desktop:compileKotlinJvm` — BUILD SUCCESSFUL. `python3 scripts/ci/affected_targets.py --base origin/develop --explain` lists `:mangaworld:pagetranslate`.
- [ ] **Step 2:** `./gradlew :mangaworld:pagetranslate:jvmTest :mangaworld:shared:jvmTest :kmpuiviews:feature:translation:jvmTest -Potaku.modelTests=true` — all PASS.
- [ ] **Step 3: Device check (full flavor, one device via `adb -s`):** open a Japanese raw, tap 文A, finish setup, see sweep → outlines → reveal; next 2 pages arrive translated; airplane mode ⇒ Retry chip, original stays. noFirebase build: no 文A.
- [ ] **Step 4: Desktop check:** `./gradlew :mangaworld:desktop:run`, Ollama configured: `T` toggles, same motion; with no engine, setup shows the Translation page link. Leave window screenshots to the user.
- [ ] **Step 5: Commit** `feat(pagetranslate): wire into MangaWorld Android and desktop`
