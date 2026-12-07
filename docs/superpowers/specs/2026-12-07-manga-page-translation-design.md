# Manga page translation (LemonMTL pipeline) — design

Date: 2026-12-07
Status: draft, awaiting approval (open questions resolved 2026-12-07)
Mockup (approved look, flows and animation): https://claude.ai/artifact/RPJzBpYnYTxcvUBs77d7Dv

## Intent

Let a MangaWorld reader read a chapter in a language they can't read, by replacing the text on
each page with a translation lettered into the same bubbles. The trigger case is raws that have no
translation yet, but the feature is **any language to any language**: a Spanish speaker reading an
English manga is as much in scope as an English speaker reading a Japanese raw.

The page pipeline comes from [LemonMTL](https://github.com/finnuen/LemonMTL) (Apache-2.0, Android port
of Koharu): find text, read it (OCR), translate it, erase the original (inpaint), letter the
translation back. Translation itself uses the translator the app already has.

Targets: MangaWorld Android and MangaWorld desktop (`mangaworld:desktop`).

## Goals

- Translate the current page in the reader on demand, with the next pages prepared ahead so reading
  is not blocked.
- Choose the language pair (From → To) per title, defaulting sensibly.
- Read text in any script a reader pack exists for, downloaded on first use.
- Translate whole chapters in the background from Details.
- Let the reader check, peek at, edit and retranslate individual bubbles while translation is on.
- Same models and behaviour on phone and desktop.

## Non-goals

- A full LemonMTL-style project editor, project export (`.zip`, `.khr`, CSV) or CBZ export.
- A new translation engine or engine picker. The existing translator is the only translator.
- Vision-LLM OCR or translation.
- AnimeWorld / NovelWorld.
- iOS (KMP `iosMain` gets stubs that report the feature unavailable).
- Bundling any model in the APK or desktop installer.

## Anti-goals (would be a failure even if it works)

- Reader behaviour changes when translation is off. In particular, **taps on bubbles must do nothing
  new unless translation is on**; taps keep turning pages.
- Page images leave the device. Only extracted text goes to the translator.
- Reading stalls waiting on translation: the original page stays readable until the translated one
  is ready.
- A second place to configure translation that disagrees with the Translation models page.

## Constraints

- **Translator.** `TranslationHandler` (`kmpuiviews/commonMain/.../domain/TranslationHandler.kt`)
  today exposes `translate(text)` only, using the global target
  (`NewSettingsHandling.translationTargetLanguage`) and auto-detected source.
  - Android: `TranslationItemHandler` in `UIViews/.../di/KmpInteropModule.kt` over
    `TranslateItems` (`sharedutils`, ML Kit). `full` and `noCloudFirebase` flavors only; the
    `noFirebase` `TranslateItems` is a no-op and `TranslationModelHandler.isAvailable` is false.
  - Desktop: `DesktopTranslationHandler` over `TranslationEngine.translate(text, source, target)`
    (Ollama / Custom), configured on the desktop Translation page.
  - Per-title From/To needs an explicit-pair call. Add one to the common contract (e.g.
    `translate(text, source, target)`); both platforms already have the pieces underneath.
  - Target languages are whatever the translator supports: about 59 on ML Kit, effectively open
    on Ollama/Custom. The To list shows only those.
- **Where the feature appears.** Android: only when `TranslationModelHandler.isAvailable`; on
  `noFirebase` builds the 文A button is not shown. Desktop: the button always shows; if no engine is
  configured, the first-time setup step links to the desktop Translation page instead of the
  language step. (My calls; match the existing translator.)
- **Language ID for auto-detect** runs on the OCR text: ML Kit LangID on Android, the existing
  desktop `LanguageDetector` on JVM. (Builder's call on details.)
- **Model runtime.** ONNX Runtime on Android (AAR) and JVM (desktop). Any LemonMTL model only
  available as TFLite needs an ONNX copy so both platforms share models.
- **Models download on demand** and are verified by SHA-256, as LemonMTL does. Default set ≈ 37 MB:
  text finder (AnimeText YOLO12 N, 10 MB), bubble finder ("Comic text bubble detector", 11 MB),
  reader (Manga OCR CharSpot nano for Japanese, 7 MB; PaddleOCR PP-OCRv6 small for Chinese, English
  and 46 Latin-script languages), cleaner (Hayai Inpaint Nano, 9 MB). Koharu Layout RF-DETR 2XL
  (AGPL-3.0) is an optional larger detector in LemonMTL and is **not** in our default set. LemonMTL
  mirrors weights at `finnuen/lemon-mtl-models` (Hugging Face), index in `assets/models_remote.json`.
  Which models are ONNX vs TFLite is not documented upstream; check when porting.
- **Model licences** differ from the app: AnimeText GPL-3.0, CharSpot CC BY-NC-SA 4.0
  (non-commercial), optional layout model AGPL-3.0; LemonMTL says the rest are Apache-2.0 or MIT
  without naming each. They are never bundled; they are downloaded at the user's
  request with the licence named on the download row.
  - The app is free; donations and sponsorships unlock no features. On that basis the
    non-commercial CharSpot reader is usable (decided 2026-12-07).
  - GPL / AGPL / NC weights are downloaded **directly from upstream** (LemonMTL's
    `finnuen/lemon-mtl-models` mirror or the original repos). We never host them.
  - We host only our own ONNX conversions of Apache-licensed PaddleOCR readers (phase 2 packs).
- **Source scripts.** Built in with the default reader set: Japanese, Chinese, English and 46
  Latin-script languages. Other scripts are **reader packs** from PaddleOCR's PP-OCRv5 multilingual readers:
  Korean (~14 MB), Cyrillic, Arabic, Devanagari, Thai, Greek, Tamil, Telugu. Several exist only in
  Paddle format and must be converted to ONNX (Paddle2ONNX) and hosted by us.
- **Lettering.** Fonts per target script (Latin included; CJK, Arabic, Thai, Devanagari etc.
  downloaded on first use). Right-to-left targets (Arabic, Hebrew) need RTL layout in the bubble.
- **Performance.** LemonMTL reports ~5 s per page on a phone with the smallest models, plus
  translation. Hence prefetch and caching. Desktop can use a GPU execution provider when present.
- **Repo rules.** New module ⇒ run `CI=true ./gradlew ciModuleGraph` and commit
  `ci/module-graph.json`. iOS targets stay opt-in (`AppInfo.includeIos`). Non-transitive R.
  Every lazy item gets `Modifier.animateItem()`.

## Phasing and sequencing

- **v1:** full pipeline, all reader/desktop/chapter/settings flows, **any target language** the
  translator supports, and the built-in source scripts only (Japanese, Chinese, English, 46
  Latin-script languages). The From list shows only those.
- **Phase 2:** reader packs (Korean, Cyrillic, Arabic, Devanagari, Thai, Greek, Tamil, Telugu),
  starting with a test of the text finder on each script. A script whose text the finder misses
  does not ship as a pack until a detector that handles it is found.
- **Sequencing:** this is its own feature module. Implementation waits until the `kmpuiviews`
  module split (worktree `more-modules`: `:kmpuiviews:core`, `:kmpuiviews:designsystem`,
  `:kmpuiviews:feature:*`) has landed far enough that a new feature module can depend on
  `core`/`designsystem` and the translation feature instead of the monolithic `kmpuiviews`.
  The implementation plan is written against the post-split layout.

## Approaches considered

1. **LemonMTL pipeline + downloadable script reader packs (chosen).** Port the pipeline; add
   PP-OCRv5 multilingual readers as on-demand packs. Reaches near-any source language, reuses the
   existing translator, same models on phone and desktop. Cost: ONNX conversion + hosting for some
   packs; the text finder was trained on manga and may miss text in other scripts (verify early).
2. **Vision AI model reads and translates the page.** Any language with no packs, but replaces the
   existing translator, needs multi-GB models on phone, is slow, and gives poor bubble positions for
   lettering. Rejected.
3. **Platform OCR (ML Kit text recognition on Android, Tesseract on desktop).** Small downloads, but
   ML Kit reads only Latin, Chinese, Devanagari, Japanese, Korean, and results differ by platform.
   Rejected: not "any language".

## Decided behaviour

All of this is shown in the mockup.

### Reader, phone
- New 文A button in the reader floating bar.
- **Tap 文A (first time):** setup sheet — confirm the language (To = global target from Translation
  models; From = detected/source language), offer the source language pack from the translator if
  missing, then download the page models (≈37 MB, per-model progress rows).
- **Tap 文A (set up):** toggles translation for this title. On: a yellow scan sweep runs down the page,
  numbered outlines pop on found bubbles, then each bubble's original wipes out and the translation
  inks in, staggered. Sound effects are re-lettered too (option below).
- **Ahead:** the next 2 pages are translated in the background; a chip says when they are ready.
- **Press and hold 文A (only after translating):** options popover grows from the button:
  From ▾ ⇄ To ▾ (swap), *Translate sound effects*, *Lettering size* (default 90%), *Remember for this
  title*, *Retranslate page*, *Show original*.
  - Picking a new To re-letters from cached OCR: no rescan, the old translation wipes out and the
    new one inks in. The button label shows the target code (e.g. "ES").
  - The To list: search, recent languages first, download size for languages whose translator pack
    is missing.
  - The From list: auto-detect, "Ready" scripts, then "Reader pack needed" scripts with size.
- **Tap a bubble — only while translation is on:** sheet with original, translation, Edit,
  Retranslate, Copy. Taps outside bubbles still turn pages. With translation off, nothing new.
- **Press and hold the page (while on):** peek at the original; release returns.
- **Edit:** text re-fits the bubble (shrink from the lettering size until it fits); edits are kept
  for that chapter.

### Reader, desktop
- Toolbar *Translate* button, `T` toggles; hold it, click its ▾, or `⇧T` for the same options
  popover (anchored under the button).
- Side panel lists each bubble: number, original, translation. Hover links row ↔ bubble.
  Double-click a row to edit in place.
- *Compare*: a divider slider wipes between original and translation; hold Alt to peek original.

### Chapters
- Phone: chapter long-press menu in Details gains *Translate chapter*; the row shows a progress ring
  (pages done / total), then an "EN"-style badge with the target code. Opening a translated chapter
  starts in translated view.
- Desktop: right-click a chapter → *Translate this chapter* / *Translate next 5 chapters*; a queue
  panel shows per-chapter progress.
- Phone runs this as background work that survives leaving the screen; desktop as an in-app queue.
- **Translate chapter also downloads the chapter.** The menu item and the first-time prompt say so
  (e.g. "Downloads the chapter and translates it"). The translation is stored beside the download
  and is deleted with it, so the badge's source of truth is the download's translation data.
- Page-by-page translation while reading (not via *Translate chapter*) is a cache the app may
  clear when space runs low.
- **Orphan cleanup:** the existing download orphan sweep (the `.otaku.json` sidecar sweep driven by
  `DownloadSidecarRoots`) also removes translation data whose chapter download is gone. MangaWorld
  must register its download roots for the sweep if it does not already.

### Settings
- Both platforms: a *Page translation* section **inside the existing Translation models page**
  (not a separate page, so there is one place for translation): page model downloads, reader packs,
  lettering font packs, each row naming its licence. Target and translator stay where they are
  today. (My call; the mockup's separate desktop page becomes this section.)

### Defaults
- From: the source's language (`KmpApiService.language`, Mihon extension `lang`); when null or
  `"all"`, auto-detect from OCR text. Per-title override via the popover.
- To: global target language. Per-title override when *Remember for this title* is on.

## Left to the builder

(Decided with the user 2026-12-07: licensing/hosting, v1 scope, chapter persistence, see above.)


- Module name and split (suggested `:mangatranslate`, pipeline + lettering in `commonMain`, ONNX
  runner in `androidMain`/`jvmMain`, iOS stub), and how it plugs into `mangaworld:shared` reader.
- Exact shape of the explicit-pair translator API and how `TranslateItems` gains it.
- Cache format and location for per-page results (boxes, OCR text, translations, edits, rendered
  page), and eviction.
- Batching strategy for translator calls (per bubble vs one page request), within what each engine
  allows.
- How lettered pages are rendered in the reader (overlay vs replacing the bitmap), as long as the
  animations in the mockup are achievable.
- Webtoon / long-strip pages: tiling tall images for detection.
- Hosting and manifest for converted ONNX reader packs and font packs.
- Background work implementation per platform.
