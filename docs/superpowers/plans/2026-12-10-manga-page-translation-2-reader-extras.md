# Manga Page Translation — Plan 2: Reader Extras Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

> Branch `worktree-reader-extras`, cut from `worktree-lemon-mtl` (PR #2782: plan 1 plus follow-ups 1–8
> and the final fix wave). Several plan-2 items from plan 1's list already shipped there and are
> **not** redone here: the From ⇄ To popover (hold 文A, ▾, `⇧T`), re-letter from cached OCR
> (`PagePipeline.reletter`), the bubble sheet (Edit / Retranslate / Copy, edits kept per chapter),
> faint solid rings, four-step chip, chips once per chapter. See
> `.superpowers/sdd/2026-12-07-manga-page-translation-1-foundation/followup-{1..8}-report.md`.

**Goal:** Finish the reader's translation controls. The options popover gains *Translate sound
effects*, *Lettering size*, a working *Remember for this title*, *Retranslate page* and *Show
original*. On the phone, a two-finger hold on a translated page peeks at the original. On desktop, a side panel
lists the page's bubbles (hover links row ↔ bubble, double-click edits in place), *Compare* wipes
between original and translation, and holding Alt peeks. Text outside balloons that isn't worth
lettering (the "WFRO" signature) is left as the page's own art.

**Architecture:** Pipeline and controller changes stay in `:mangaworld:pagetranslate`
(`commonMain`); one small change in `jvmAndroidMain` (`StageMerge`). A new `LetterStyle` (size +
SFX) is stored on each cached `PageResult` and per title in `TitlePrefs`; a style change re-letters
Done pages from their cached reading the same way a target change does today (`stale` pages). The
original page is shown by drawing it **over** the lettered page in `TranslatedPage` (a Kamel painter
for the page URL with the reader's headers, like `renderedPainter`), so peek, *Show original* and
*Compare* never swap the reader's image loader. Desktop UI (panel, compare, Alt) lives in the
shared reader, gated by `ReaderPlatformActions.translateInToolbar` (true on desktop only).

**Tech Stack:** Kotlin Multiplatform, Compose Multiplatform, Kamel, kotlinx.serialization, Koin.

**Spec:** `docs/superpowers/specs/2026-12-07-manga-page-translation-design.md` — "Reader, phone",
"Reader, desktop", Defaults, Goals, Constraints, Anti-goals.
**Mockup:** https://claude.ai/artifact/RPJzBpYnYTxcvUBs77d7Dv (options popover, peek, desktop panel
and compare). Match its look; anything the mockup doesn't show is marked "Controller call" below.
**Plan 1:** `docs/superpowers/plans/2026-12-07-manga-page-translation-1-foundation.md`.

## Plans in this series

1. **Foundation (done, PR #2782).**
2. **Reader extras (this plan).**
3. **Chapters & housekeeping:** Download + translate, chapter badge, *Page translation* settings
   section, cache eviction, orphan sweep.
4. Reader packs. 5. Slim ORT. 6. Bergamot (desktop offline translator).

Out of scope here: chapter translation, settings section, cache cleanup, reader packs, long-strip
pages, the WebView desktop reader (`useWebViewForReader`; it has no translation at all).

## What the code does today (read before Task 2)

- `StageMerge.bubbles` sets `isSfx = false` for every bubble ("SFX detection needs LemonMTL's layout
  model"). Nothing reads `isSfx`. A text box with no balloon around it gets `balloon = null`.
- `PagePipeline` sends every non-blank bubble to the translator, `Cleaner.clean` erases every
  bubble's text box, and `ComposeLetterer` letters every bubble into its balloon (or, with no
  balloon, its text box). So a signature or watermark outside a balloon is read, translated
  (usually returned unchanged), erased and re-lettered in the system font. That is the "WFRO" bug.
- No reader exposes a confidence: Paddle's greedy CTC decode and CharSpot keep only the text; the
  detectors drop their scores after thresholding.
- `PagePipeline.run` takes `sizeFraction` (default 0.9) but the controller never passes one, and
  `editBubble` / `retranslateBubble` always letter at 0.9.
- The Remember switch only changes how the next From/To pick is saved; flipping it saves nothing.
- The reader's long press (`zoomableWithScroll(onLongPress)`) opens the page actions sheet
  (`PageMenuStyle.Sheet`); right click opens the context menu. A bubble tap target ignores presses
  that reach the long-press timeout, so a hold on a bubble reaches the reader's long press.
- The reader `Scaffold`'s `onPreviewKeyEvent` handles every KeyDown first (so a text field inside
  the Scaffold would toggle translation on `T`), and an Initial-pass `pointerInput` sends focus back
  to the reader on every press.

## Controller calls (decisions the spec leaves open)

1. **"Sound effect" = text outside every balloon** (`balloon == null`). There is no SFX model in
   v1 (the layout model is deferred). Narration captions the bubble model misses count too; the
   popover says "Translate sound effects" with "Text outside speech bubbles" under it. —
   it is the only signal the pipeline has.
2. **Kept-original rule for text outside balloons** (applies whatever the SFX switch says; never to
   text inside a balloon; a bubble the reader edited is never kept unless SFX is off): keep the
   original art when (a) it has fewer than 2 letters of the page's script (1 for Japanese/Chinese),
   or (b) on a Japanese/Chinese page it has no Han/kana character (Latin signatures, credits,
   URLs, watermarks), or on a Latin-script page no Latin letter, or (c) its translation equals its
   source once both are reduced to lowercase letters and digits (the translator passed it through,
   so it isn't words in the source language). — uses only signals the pipeline already has, unit
   testable with fakes; OCR confidence was rejected for now because neither reader exposes it and
   adding it means changing both ported readers and their model tests.
3. **Kept bubbles** are not cleaned, not lettered, get no ring, badge, tap target or panel row.
   Bubble numbers stay `index + 1`, so numbers can skip. — keeps the sheet's "Bubble N", the rings
   and the panel in step without renumbering.
4. **Lettering size** is a slider of 50, 60, 70, 80, 90, 100 % (default 90 %), applied when the
   slider is released. Over 100 % is not offered: 100 % is already the largest size that fits. —
   `fitted × size` can't overflow below 100 %.
5. **SFX and lettering size are saved per title always**, in `TitleTranslation.style`. *Remember
   for this title* governs From/To only (spec Defaults). — a series with small balloons keeps its
   size without the user having to remember languages.
6. **Remember switch acts when flipped:** on saves the current From/To for the title; off clears
   the title's From/To (back to source language + global target) but keeps the current pair for
   this reader session, so nothing on screen changes. Stored as `TitleTranslation.remember`
   (default true). — today's switch silently does nothing when flipped.
7. **Retranslate page** acts on the visible page, with no confirm dialog; its supporting text says
   "Reads this page again. Your edits on this page are lost." It reads the page fresh (`fresh =
   true`), which skips both cache paths and writes a new revision, so the image loader never
   serves the old file. — the spec asks only for copy; the bubble sheet's Retranslate has no
   dialog either.
8. **Show original** is a reader-session switch (not saved). It turns off when translation turns
   off or another title opens. Prefetch keeps running underneath. — a saved "show original" would
   look like translation silently failing next time.
9. **Peek on the phone is a two-finger press and hold** (user's pick, 2026-12-10 13:16, option B).
   Long press keeps opening the page actions sheet exactly as today, on every page, translation on
   or off. Two fingers held still (each within touch slop of its start) for the platform long-press
   timeout on a translated (Done) page ⇒ peek at the original until both fingers lift or the gesture
   is cancelled. Moving past slop before the timeout means a pinch: no peek, zoom as today. A pinch
   after the peek started still zooms; the peek holds until release. With translation off, or on a
   page that isn't Done, two fingers do exactly what they do today. Right click (desktop) is
   unchanged. *Show original* in the popover covers longer looks.
10. **Peek and Show original fade** the original in/out over 150 ms (`FastOutSlowInEasing`), snapped
    under `rememberReducedMotion()`. Rings, badges and bubble taps are hidden while the original
    shows.
11. **Original is drawn from the page URL** (Kamel `asyncPainterResource(url)` with the reader's
    headers), not from a new cached copy. While that painter loads, the lettered page stays. —
    Kamel's memory cache usually has it (the page was shown or prefetched); a cached original PNG
    would cost an encode and 1–3 MB per page.
12. **Desktop panel** opens by default whenever translation is on; a top-bar toggle hides it for
    the session. Width 320 dp, at the end of the reader. It lists the visible page (the reader's
    `currentPage`). No new key. — Spec names no toggle or key; `T`/`⇧T` stay the only translate keys.
13. **Panel edit:** double-click a row ⇒ field in the row, focused. Enter saves (same rule and same
    `editBubble` call as the sheet), Shift+Enter is a new line, Esc or clicking elsewhere cancels.
    Reader shortcuts are off while the field is open. — cancel on click-away avoids saving by
    accident.
14. **Compare** is a desktop top-bar toggle (shown while translation is on). Original on the left
    of the divider, translation on the right, one divider fraction shared by every visible page
    (default 0.5; it slides in from the right edge over 300 ms when Compare turns on). The divider
    handle takes drags; elsewhere the page pans/zooms as before. *Show original* and Alt peek win
    over Compare. — no direction or scope in the spec.
15. **Alt peek** is held Alt (either side) on desktop, for every visible page; it ends on Alt up or
    when the window loses focus (Alt+Tab never leaves it stuck).

## Global Constraints

- With translation off, the reader behaves exactly as today: long press opens the page sheet, Alt
  does nothing, no panel, no Compare button, no new tap or hover handling.
- Only extracted text goes to the translator; page images never leave the device. A lettering-size
  change never calls the translator; an SFX change only translates bubbles that have no translation
  for the target yet.
- Style changes and Retranslate page go through the existing controller queue (`runLock`, window,
  `stale`) — no second job system.
- Every render gets a new file name (`PageCache.put` revision); never reuse a rendered path.
- Lettering stays system font, `FontWeight.Normal`, black fill, 2 px white outline, uppercase.
- Rings stay Amber `0xFFE0A800`, faint solid (0.45) on Done pages; hover/selected = full.
- Desktop keys: `T` toggles, `⇧T` popover (both exist). Alt hold peeks (new). No other new keys.
- Non-transitive R; every lazy item `Modifier.animateItem()`; ModalBottomSheet uses
  `rememberModalBottomSheetState(skipPartiallyExpanded = true)`.
- VM/controller tests: `runTest` with `StandardTestDispatcher(testScheduler)` as `io`, no sleeps;
  UI tests in `mangaworld/shared/src/jvmTest` use `FakeTranslation` (extend it, don't fork it).
- No module dependency changes ⇒ no `ciModuleGraph` regen. If one is added, run
  `CI=true ./gradlew ciModuleGraph` and commit `ci/module-graph.json`.
- Commit messages end with `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`. Never stage
  `google-services.json`. Don't push.
- No devices or desktop app runs without the user's OK first (Task 9).

## Review Focus

1. Translation off ⇒ long press still opens the page sheet; Alt, panel and Compare do nothing.
   Test in Task 6 and Task 7.
2. Lettering size change ⇒ no translator call, no image load, no detect/read; SFX change ⇒ image
   loaded and cleaned again, still no detect/read. Test in Task 1 and Task 2.
3. The kept-original rule never touches text inside a balloon, and never hides an edited bubble
   unless SFX is off. Test in Task 2.
4. Retranslate page drops that page's edits only, and the new render has a new file name. Test in
   Task 3.
5. Peek always ends: release, pointer cancel, Alt up, window focus loss. Test in Task 6 and Task 7.
6. Typing in the panel's edit field never triggers a reader shortcut (`T`, `Space`, `Esc`). Test
   in Task 8.

---

### Task 1: Lettering style in the pipeline (size)

**Files:**
- Modify: `mangaworld/pagetranslate/src/commonMain/kotlin/com/programmersbox/manga/pagetranslate/model/PageModels.kt`
- Modify: `.../pagetranslate/PagePipeline.kt`
- Test: `mangaworld/pagetranslate/src/jvmTest/.../PagePipelineTest.kt`, `.../reader/BubbleEditTest.kt`

**Interfaces (Produces):**
```kotlin
@Serializable data class LetterStyle(val size: Float = DEFAULT_SIZE, val sfx: Boolean = true) {
    companion object { const val DEFAULT_SIZE = 0.9f
        val SIZES = listOf(0.5f, 0.6f, 0.7f, 0.8f, 0.9f, 1.0f) } }
// PageResult gains: val style: LetterStyle = LetterStyle()   (the style this render used)
// PagePipeline
fun run(pageUrl: String, image: PixelImage, source: String?, target: String,
        style: LetterStyle = LetterStyle(), chapterLang: String? = null, fresh: Boolean = false): Flow<PageStage>
suspend fun reletter(pageUrl: String, source: String?, target: String, style: LetterStyle,
                     image: suspend () -> PixelImage): Flow<PageStage>?
```
- `run`'s `sizeFraction` parameter is replaced by `style`. A `cache.get` hit counts only when
  `result.style == style`; otherwise the reading path (`letterFromReading`) runs.
- `letterFromReading` clears `translation` only when the cached target differs from the new one;
  for the same target, bubbles keep their translation and `translateAndLetter` sends only bubbles
  with a blank translation (and no edit) to the translator.
- `reletter`'s cache shortcut (`result.targetLang == targetLang`) also needs `result.style == style`.
  `image` is unused in this task (Task 2 calls it).
- `editBubble` / `retranslateBubble` letter at the cached `result.style.size` (drop their
  `sizeFraction` parameters). Old `page.json` files without `style` read as 0.9 / SFX on.

- [ ] **Step 1: Write failing tests**
  - `PagePipelineTest.styleChange_sameTarget_lettersAgain_withoutTranslatorOrStages`: Done for en at
    0.9; `run(..., style = LetterStyle(0.6f))` ⇒ stages are Translating…, Lettering, Done; translator
    calls 0; detector/reader/cleaner calls 0; `Done.result.style.size == 0.6f`; letterer got 0.6f.
  - `PagePipelineTest.cachedHit_requiresSameStyle`: same style ⇒ single cached Done emitted, letterer 0 calls.
  - `PagePipelineTest.reletter_sizeOnly_neverCallsImage`: `image` lambda counter stays 0.
  - `PagePipelineTest.targetChange_stillTranslatesEveryUneditedBubble` (regression for the
    "keep translation for same target" branch).
  - `BubbleEditTest.edit_lettersAtThePagesOwnSize`: page cached at 0.7 ⇒ edit's letterer call gets 0.7.
- [ ] **Step 2:** `./gradlew :mangaworld:pagetranslate:jvmTest` — FAIL (unresolved `LetterStyle`).
- [ ] **Step 3:** Implement. Update `PageTranslationController`'s public constructor lambdas to pass
  `LetterStyle()` for now (Task 3 wires the real style).
- [ ] **Step 4:** `./gradlew :mangaworld:pagetranslate:jvmTest` — PASS (all existing tests too).
- [ ] **Step 5: Commit** `feat(pagetranslate): lettering style on cached pages, re-letter for size without translating` + trailer `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`

### Task 2: Text outside balloons — SFX switch and kept-original rule

**Files:**
- Modify: `.../pagetranslate/model/PageModels.kt` (`Bubble.keepOriginal`)
- Create: `.../pagetranslate/FreeText.kt` (pure rules)
- Modify: `.../pagetranslate/PagePipeline.kt`, `.../letter/ComposeLetterer.kt`
- Modify: `mangaworld/pagetranslate/src/jvmAndroidMain/.../onnx/StageMerge.kt` (`isSfx = balloon == null`, comment updated)
- Test: `jvmTest/.../FreeTextTest.kt` (new), `PagePipelineTest.kt`, `letter/ComposeLettererTest.kt`, `onnx/BoxMathTest.kt` or a new `StageMergeTest.kt`

**Interfaces (Produces):**
```kotlin
// Bubble gains: val keepOriginal: Boolean = false   // left as the page's own art: not cleaned, lettered, ringed or tappable
val Bubble.outsideBalloon: Boolean get() = isSfx || balloon == null   // old caches have isSfx = false
internal fun keepBeforeTranslating(bubble: Bubble, sourceLang: String, style: LetterStyle): Boolean
internal fun keepAfterTranslating(bubble: Bubble, translation: String): Boolean
```
Rules (Controller calls 1–3), all `false` for `!outsideBalloon`:
- `keepBeforeTranslating`: `!style.sfx` ⇒ true. Else, if `edit != null` ⇒ false. Else count the
  source characters in the page's script — CJK (U+3040–U+30FF, U+3400–U+4DBF, U+4E00–U+9FFF,
  U+FF66–U+FF9F) for `ja`/`zh`, Latin (`A–Z`, `a–z`, U+00C0–U+024F except U+00D7, U+00F7) otherwise;
  true when the count is < 1 (CJK) or < 2 (Latin).
- `keepAfterTranslating`: `edit == null` and `translation` reduced to lowercase letters/digits
  equals `source` reduced the same way, non-empty.
- Pipeline: after the (final) read, set `keepOriginal` from `keepBeforeTranslating` **before**
  emitting `Found` (so rings skip them from the start). Kept bubbles count as done in `Translating`
  and are never sent to the translator. After each translation, apply `keepAfterTranslating`. The
  cleaner gets `bubbles.filterNot { it.keepOriginal }`; `ComposeLetterer.layoutFor` returns null for
  `keepOriginal`. If no bubble is left to letter, the page is `NoText`.
- Reading path (`letterFromReading`, used by `run`'s reading branch and `reletter`): recompute both
  rules (edits and `style.sfx` may have changed). If the kept index set differs from the cached
  result's, call `image()` and clean the original again with the new set; otherwise reuse
  `clean.png`. `run`'s reading branch passes `{ image }`.
- `retranslateBubble` / `editBubble` on a kept bubble return null (no tap target reaches them anyway).

- [ ] **Step 1: Write failing tests**
  - `FreeTextTest`: table of (balloon?, text, lang, sfx, edit) ⇒ expected keep:
    `("WFRO", ja, no balloon) → true`; `("WFRO", ja, in balloon) → false`; `("ドン", ja) → false`;
    `("ド", ja) → false`; `("!", es) → true`; `("Z", es) → true`; `("BOOM", es) → false` before /
    `keepAfterTranslating(…, "boom!") → true`; `("ZAS", es)` + translation `"WHAM"` → false;
    sfx off + edited → true; sfx on + edited `"WFRO"` on ja → false; `isSfx = true` with a balloon → treated as outside.
  - `PagePipelineTest.signatureOnJapanesePage_isKept_notTranslatedCleanedOrLettered`: bubbles
    [balloon "今日こそ", no-balloon "WFRO"]; translator inputs == ["今日こそ"]; cleaner got 1 bubble;
    letterer got bubble 1 with `keepOriginal`; `Found.bubbles[1].keepOriginal == true`.
  - `PagePipelineTest.passthroughOutsideBalloon_isKept_afterTranslating`: es page, no-balloon "WFRO",
    fake translator echoes ⇒ kept; balloon bubble with echoed "OK" ⇒ lettered.
  - `PagePipelineTest.sfxOff_keepsAllTextOutsideBalloons_andSkipsTheirTranslation`.
  - `PagePipelineTest.reletter_sfxTurnedOn_loadsImage_cleansAgain_translatesOnlyTheNewOnes`:
    `image` called once; cleaner called once with both bubbles; detector/reader 0 calls; translator
    gets only the formerly kept text.
  - `PagePipelineTest.reletter_keptSetUnchanged_reusesCleanPng` (`image` 0 calls, cleaner 0 calls).
  - `PagePipelineTest.onlyKeptBubbles_isNoText`.
  - `ComposeLettererTest.letter_keptBubble_drawsNothing_andLeavesItsPixels`.
  - `StageMergeTest.boxOutsideEveryBalloon_isSfx_insideIsNot`.
- [ ] **Step 2:** `./gradlew :mangaworld:pagetranslate:jvmTest` — FAIL.
- [ ] **Step 3:** Implement.
- [ ] **Step 4:** `./gradlew :mangaworld:pagetranslate:jvmTest` — PASS. Optional, with the user's
  OK only if they can share the page: add the "WFRO" page as a pinned-sha256 download in a gated
  model test (`-Potaku.modelTests=true`) asserting the signature bubble is kept. Never commit the image.
- [ ] **Step 5: Commit** `fix(pagetranslate): leave signatures and untranslatable text outside balloons as art; SFX switch` + trailer

### Task 3: Controller — style, Remember, Show original, Retranslate page

**Files:**
- Modify: `.../pagetranslate/reader/ReaderTranslation.kt`, `.../reader/PageTranslationController.kt`, `.../cache/TitlePrefs.kt`
- Modify: `mangaworld/shared/src/jvmTest/.../reader/translate/FakeTranslation.kt` (new members, recorded in `calls`)
- Test: `jvmTest/.../reader/PageTranslationControllerTest.kt`, `reader/BubbleEditTest.kt`, `cache/TitlePrefsTest.kt`

**Interfaces (Produces) on `ReaderTranslation`:**
```kotlin
val style: StateFlow<LetterStyle?>            // null until a title is open
fun setStyle(style: LetterStyle)              // saved for the title; re-letters Done pages
fun setRemember(remember: Boolean)            // Controller call 6
val showOriginal: StateFlow<Boolean>
fun setShowOriginal(show: Boolean)            // ignored while translation is off
fun retranslatePage(url: String)              // the visible page only; fresh read, edits dropped
```
- `TitleTranslation` gains `style: LetterStyle = LetterStyle()` and `remember: Boolean = true`.
  `open()` loads both; `PageLanguages.remember` comes from the saved `remember`.
- Internal constructor: `runPage` gains `style`; `reletterPage` becomes
  `(url, source, target, style) -> Flow<PageStage>?`; the public constructor passes
  `{ loadImage(url) }` as `reletter`'s `image`.
- `stale` generalises from "other target" to "other target **or** other style"
  (`Done.result.targetLang != target || Done.result.style != style`). `setStyle` reuses
  `changeLangs`' same-source branch: Done pages stay on screen as stale, the window re-letters,
  others when they become visible.
- `retranslatePage(url)`: ignored unless enabled and `url == window.first()` and its state is
  terminal. Cancels its job, clears `stale[url]` and its `BubbleWork`, sets state null, adds it to
  `fresh`, runs the window.
- `setShowOriginal(true)` only while enabled; `toggle()` off, `open()` and `close()` set it false.
- `setRemember(true)`: title source/target = current pair (`AUTO_DETECT` for auto), `choice = null`.
  `setRemember(false)`: title source/target = null, `choice` = current pair. Both write `remember`.

- [ ] **Step 1: Write failing tests**
  - `setStyle_size_reLettersWindowFromCache_noRunPage` (fake runner: `reletter` called for p0..p2 with
    size 0.6; `run` 0 calls; p3 Done stays until visible, then re-letters).
  - `setStyle_isSavedForTheTitle_andLoadedOnOpen` (new controller, same prefs ⇒ `style.value.size == 0.6f`).
  - `setStyle_whileOff_savesButRunsNothing`.
  - `remember_off_clearsTheTitlesPair_keepsTheSessionPair`; `remember_on_savesTheCurrentPair`;
    `remember_isLoadedOnOpen`.
  - `showOriginal_ignoredWhileOff_andResetByToggleOffAndOpen`.
  - `retranslatePage_runsTheVisiblePageFresh`, `retranslatePage_ignoredForNonVisibleOrRunningPage`.
  - `BubbleEditTest.retranslatePage_dropsThisPagesEdits_keepsOthers_newFileName` (real pipeline:
    edit p0 and p1, retranslate p0 ⇒ p0 has no edit and a rendered path different from before; p1's edit kept).
  - `TitlePrefsTest.oldFileWithoutStyleOrRemember_readsDefaults`.
- [ ] **Step 2:** `./gradlew :mangaworld:pagetranslate:jvmTest :mangaworld:shared:jvmTest` — FAIL.
- [ ] **Step 3:** Implement (FakeTranslation: `style`, `showOriginal` as `MutableStateFlow`s; setters
  record `"style:<size>:<sfx>"`, `"remember:<b>"`, `"showOriginal:<b>"`, `"retranslatePage:<url>"`).
- [ ] **Step 4:** Same command — PASS.
- [ ] **Step 5: Commit** `feat(pagetranslate): per-title lettering style, Remember switch, show original, retranslate page` + trailer

### Task 4: Page layer — original over the page, kept bubbles

**Files:**
- Modify: `mangaworld/shared/src/commonMain/.../reader/translate/TranslateOverlay.kt`, `.../reader/Pages.kt`
- Test: `mangaworld/shared/src/jvmTest/.../reader/translate/TranslateOverlayUiTest.kt`, `TranslateRingTest.kt`

**Interfaces (Produces):**
```kotlin
// PageTranslationHost gains:
val original: (url: String) -> Boolean = { false }   // show original, peek (Task 6) or Alt (Task 7)
val compare: () -> Float? = { null }                 // Task 7
val onCompare: (Float) -> Unit = {}                  // Task 7
// TranslatedPage gains:
original: () -> Boolean = { false },
originalPainter: @Composable (String) -> Painter? = { null },
internal const val TRANSLATE_ORIGINAL_TAG = "translateOriginal"
```
- `ZoomableImage` passes `original = { host.original(painter) || host.translation.showOriginal.value }`
  (collected) and `originalPainter = { u -> (asyncPainterResource(u) { requestBuilder { headers… } } as? Resource.Success)?.value }`.
- On a Done page with `original()` true: a `Canvas` tagged `TRANSLATE_ORIGINAL_TAG` draws the
  original painter over everything in the `fitRect`, alpha animated 0⇄1 over 150 ms
  (`FastOutSlowInEasing`, snap when `rememberReducedMotion()`); rings and badges are not drawn and
  `BubbleTargets` is not composed, so taps reach the reader. Painter null ⇒ nothing drawn.
- `ringState` returns null for a bubble with `keepOriginal`; `BubbleTargets` skips it.

- [ ] **Step 1: Write failing tests**
  - `TranslateOverlayUiTest.original_onDonePage_drawsOriginal_hidesRings_andTapsReachTheReader`
    (fake `originalPainter` = `ColorPainter(Red)`; tag shown; no `translateRing:*`; tap on a bubble ⇒
    reader's tap callback, no `onBubbleTap`).
  - `original_whileNotDone_drawsNothing`; `original_painterLoading_keepsTheLetteredPage`.
  - `original_off_againShowsRingsAndTargets`.
  - `TranslateRingTest.keptBubble_hasNoRing_orTarget` (Done with bubble 1 `keepOriginal`).
- [ ] **Step 2:** `./gradlew :mangaworld:shared:jvmTest` — FAIL.
- [ ] **Step 3:** Implement.
- [ ] **Step 4:** `./gradlew :mangaworld:shared:jvmTest` — PASS.
- [ ] **Step 5: Commit** `feat(reader): original page layer over translated pages; no rings for kept text` + trailer

### Task 5: Options popover — SFX, size, Remember, Retranslate page, Show original

**Files:**
- Modify: `.../reader/translate/TranslateOptions.kt`
- Test: `.../reader/translate/TranslateOptionsUiTest.kt`

Order under the existing From ⇄ To row and lists (spec order), separated by the existing divider:
1. *Translate sound effects* — `Switch`, supporting "Text outside speech bubbles"; `setStyle(style.copy(sfx = it))`.
2. *Lettering size* — label + "90%" value; `Slider` over `LetterStyle.SIZES` (`steps = 4`,
   `valueRange = 0.5f..1f`), local state while dragging, `setStyle` in `onValueChangeFinished` only
   when the value changed.
3. *Remember for this title* — existing switch, now `setRemember(it)` (the existing `rememberTitle`
   local still feeds `setLanguages`).
4. *Retranslate page* — `TextButton`-style row with supporting text "Reads this page again. Your
   edits on this page are lost."; `retranslatePage(visibleUrl)`; disabled while translation is off.
5. *Show original* — `Switch` bound to `showOriginal`; disabled while translation is off.

`TranslateOptionsContent` needs the visible page URL: add parameter `visibleUrl: () -> String?`
(ReaderCompose passes `chapterPageUrls.getOrNull(currentPage)`). Card content gets
`verticalScroll` + `heightIn(max = 560.dp)` so the open To list never pushes rows off screen.
Tags: `TRANSLATE_SFX_TAG`, `TRANSLATE_SIZE_TAG`, `TRANSLATE_RETRANSLATE_PAGE_TAG`, `TRANSLATE_SHOW_ORIGINAL_TAG`.

- [ ] **Step 1: Write failing tests** (`FakeTranslation`):
  `sfxSwitch_setsStyle`, `sizeSlider_setsStyleOnlyOnRelease` (drag via `performTouchInput { swipe }`
  ⇒ exactly one `style:0.6:true`), `sizeLabel_showsPercent`, `rememberSwitch_callsSetRemember`,
  `retranslatePage_callsWithVisibleUrl_andSaysEditsAreLost`, `retranslateAndShowOriginal_disabledWhileOff`,
  `showOriginalSwitch_followsState`.
- [ ] **Step 2:** `./gradlew :mangaworld:shared:jvmTest` — FAIL. **Step 3:** Implement.
- [ ] **Step 4:** `./gradlew :mangaworld:shared:jvmTest` — PASS.
- [ ] **Step 5: Commit** `feat(reader): translation options for sound effects, lettering size, remember, retranslate page, show original` + trailer

### Task 6: Phone — two-finger hold to peek

**Files:**
- Modify: `.../reader/ReaderCompose.kt` (peek watcher on the page `Modifier` chain, host `original`)
- Create: `.../reader/translate/TranslatePeek.kt`
- Test: `.../reader/translate/TranslatePeekTest.kt` (new)

**Interfaces (Produces):**
```kotlin
/**
 * Two pointers held within touch slop for the long-press timeout ⇒ onPeek(position of the first
 * pointer); then onEnd when every pointer is up or the gesture is cancelled. Moving past slop before
 * the timeout cancels without peeking. Initial pass, consumes nothing (zoom, taps, long press untouched).
 */
internal fun Modifier.twoFingerPeek(enabled: () -> Boolean, onPeek: (Offset) -> Unit, onEnd: () -> Unit): Modifier
```
- `ReaderCompose`: `var peekUrl by remember { mutableStateOf<String?>(null) }`. Add `twoFingerPeek`
  on the same `Modifier` chain as `onSecondaryPress`, with `enabled = { translation on }`;
  `onPeek` resolves the page with `readerPageAt(pos.y)` and sets `peekUrl` only if that page's stage
  is `Done`. `onEnd` clears it. Host `original = { url -> url == peekUrl || altPeek }` (Task 7 adds
  `altPeek`). Translation turning off clears `peekUrl`.
- `zoomableWithScroll(onLongPress)` is **not** changed: long press always opens the page sheet.
- Tap zones, double-tap zoom, pinch zoom and bubble taps are untouched.

- [ ] **Step 1: Write failing tests**
  - `twoFingerPeek_holdStill_peeksAfterTimeout` (two pointers down, advance past the long-press
    timeout ⇒ one `onPeek`), `_released_endsPeek`, `_cancel_endsPeek`.
  - `twoFingerPeek_movePastSlopBeforeTimeout_neverPeeks` (pinch).
  - `twoFingerPeek_oneFinger_neverPeeks` and `_disabled_neverPeeks`.
  - `twoFingerPeek_consumesNothing` (a child `clickable` still gets its click; a long press still
    reaches a child `combinedClickable(onLongClick)`).
  - `peek_showsOriginalOnlyForTheHeldPage` (two `TranslatedPage`s under one host; tag on one only).
- [ ] **Step 2:** `./gradlew :mangaworld:shared:jvmTest` — FAIL. **Step 3:** Implement.
- [ ] **Step 4:** `./gradlew :mangaworld:shared:jvmTest :mangaworld:assembleNoFirebaseDebug` — PASS.
- [ ] **Step 5: Commit** `feat(reader): two-finger hold on a translated page peeks at the original` + trailer

### Task 7: Desktop — Alt peek and Compare

**Files:**
- Modify: `.../reader/ReaderKeys.kt` (+ `jvmMain/.../ReaderKeys.jvm.kt` shortcut list), `.../reader/ReaderCompose.kt`, `.../reader/AppBars.kt` (`ReaderTopBar`), `.../reader/translate/TranslateOverlay.kt`
- Test: `jvmTest/.../reader/ReaderKeysTest.kt`, `.../reader/translate/TranslateCompareTest.kt` (new)

**Interfaces (Produces):**
```kotlin
/** true on Alt down, false on Alt up, null for any other key event. */
internal fun KeyEvent.altPeek(): Boolean?
internal fun altPeek(key: Key, type: KeyEventType): Boolean?   // pure, for tests
// ReaderTopBar gains: compareOn: Boolean? = null (null hides), onCompareClick: () -> Unit = {}
internal const val TRANSLATE_COMPARE_HANDLE_TAG = "translateCompareHandle"
```
- `onPreviewKeyEvent`: when `platformActions.translateInToolbar && translation on`, `altPeek()`
  sets `altPeek` before the existing KeyDown handling (Alt still passes through: return false).
  `LocalWindowInfo.current.isWindowFocused == false` ⇒ `altPeek = false`. `readerKeyAction` unchanged.
- Compare: `var compare by remember { mutableStateOf<Float?>(null) }`; top-bar button
  (`Icons.Default.Compare`, "Compare original") shown when desktop and translation is on;
  translation off ⇒ `compare = null`. Turning on animates 1f → 0.5f over 300 ms.
- In `TranslatedPage` (Done, `original()` false, `compare()` non-null): the original painter is
  drawn clipped to `fit.left .. fit.left + fit.width × f`; a 2 dp white divider with a 1 dp black
  outline and a 24 dp round handle (tag) at the fit's vertical centre; `draggable` on the handle
  only (consumes its drag) calls `onCompare((x - fit.left) / fit.width)` clamped 0..1.
- Shortcut list adds `ShortcutEntry(listOf("Alt (hold)"), "Peek at the original")`.

- [ ] **Step 1: Write failing tests**
  - `ReaderKeysTest.altDown_peeks_altUp_ends_otherKeysNull` (AltLeft, AltRight, T ⇒ null).
  - `ReaderKeysTest.altWithT_isStillNotATranslateKey` (`readerKeyAction(T, appModifier = true)` == null).
  - `TranslateCompareTest.compare_drawsOriginalLeftOfDivider` (pixel check via `captureToImage`:
    left-quarter pixel = original colour, right-quarter = lettered colour at f = 0.5).
  - `compare_dragHandle_movesDivider` (drag +25 % width ⇒ `onCompare` ≈ 0.75 ±0.02).
  - `compare_dragOutsideHandle_doesNotMoveDivider`.
  - `compare_originalWins` (original() true ⇒ whole page original).
  - `compare_null_whenTranslationOff` (host hidden: no handle tag).
- [ ] **Step 2:** `./gradlew :mangaworld:shared:jvmTest` — FAIL. **Step 3:** Implement.
- [ ] **Step 4:** `./gradlew :mangaworld:shared:jvmTest :mangaworld:desktop:compileKotlinJvm` — PASS.
- [ ] **Step 5: Commit** `feat(reader): desktop Alt peek and compare slider` + trailer

### Task 8: Desktop — bubble side panel

**Files:**
- Create: `.../reader/translate/BubblePanel.kt`
- Modify: `.../reader/translate/BubbleSheet.kt` (extract the save rule), `.../reader/translate/TranslateOverlay.kt` (bubble hover), `.../reader/ReaderCompose.kt` (layout, hover state, key gate), `.../reader/ReaderKeys.kt`, `.../reader/AppBars.kt`
- Test: `.../reader/translate/BubblePanelUiTest.kt` (new), `BubbleSheetUiTest.kt` (still passes)

**Interfaces (Produces):**
```kotlin
/** The sheet's and the panel's save rule: null text restores; unchanged text calls nothing. */
internal fun saveBubbleEdit(translation: ReaderTranslation, ref: BubbleRef, bubble: Bubble, draft: String)
@Composable internal fun BubblePanel(
    translation: ReaderTranslation, url: String?, hovered: BubbleRef?, onHover: (BubbleRef?) -> Unit,
    onEditingChange: (Boolean) -> Unit, modifier: Modifier = Modifier)
/** The reader's key handling, off while [enabled] is false (a panel field is open). */
internal fun Modifier.readerKeys(enabled: () -> Boolean, onKey: (KeyEvent) -> Boolean): Modifier
// PageTranslationHost gains: val hovered: () -> BubbleRef? = { null }, val onBubbleHover: (BubbleRef?) -> Unit = {}
// ReaderTopBar gains: bubblePanelOpen: Boolean? = null (null hides), onBubblePanelClick: () -> Unit = {}
internal const val BUBBLE_PANEL_TAG = "bubblePanel"; internal const val BUBBLE_ROW_TAG = "bubbleRow:"
```
- Layout: the Scaffold content becomes `Row { reader (weight 1f); AnimatedVisibility(panelShown,
  slideInHorizontally { it } + fadeIn) { BubblePanel(Modifier.width(320.dp).fillMaxHeight()) } }`.
  `panelShown = platformActions.translateInToolbar && enabled && panelOpen` (`rememberSaveable`, default true).
- Rows (`LazyColumn`, `key = index`, `Modifier.animateItem()`): bubbles of the Done page without
  `keepOriginal` and not blank (the same test as `BubbleTargets`' `hasTarget`). Each: 18 dp Lemon number badge (`index + 1`), original (`bodySmall`,
  `onSurfaceVariant`, max 3 lines), lettering (`bodyMedium`), " · edited" when `edit != null`,
  spinner while `bubbleWork(url).index == index`. Not Done: one line — "Translating this page…"
  (in progress), "No text on this page" (NoText / all kept), the Failed message, nothing when null.
- Hover both ways: row `hoverable` ⇒ `onHover(BubbleRef(url, i))`, exit ⇒ null. `BubbleTargets`
  gets `hoverable` too ⇒ `host.onBubbleHover`. `ZoomableImage`'s selected ring = sheet bubble ?:
  hovered (full-strength ring, existing `selectedBubble` path). A hovered row has
  `surfaceContainerHighest` background; a hover that came from the page scrolls its row into view
  (`animateScrollToItem`). Hover from the panel doesn't scroll.
- Inline edit (Controller call 13): `combinedClickable(onDoubleClick)` opens an
  `OutlinedTextField` in the row, pre-filled with `lettering`, focused. Enter ⇒
  `saveBubbleEdit(...)`, Shift+Enter ⇒ newline, Esc / focus lost ⇒ cancel. `onEditingChange`
  drives the reader's `readerKeys(enabled = { !panelEditing })`.
- The sheet's Save uses `saveBubbleEdit` (behaviour unchanged).

- [ ] **Step 1: Write failing tests**
  - `rows_listLetteredBubbles_skipKept_numberedByIndex` (bubbles 0, 2 shown as "1", "3").
  - `notDone_showsStageLine` (Translating / NoText / Failed).
  - `hoverRow_reportsBubble_andExitClears` (`performMouseInput { enter(); exit() }`).
  - `hoveredFromPage_highlightsRow_andScrollsToIt` (20 bubbles, hovered = 19 ⇒ row 19 displayed).
  - `pageBubbleHover_reportsToHost` (in `TranslateOverlayUiTest`).
  - `doubleClick_editsInPlace_enterSaves_viaEditBubble` (`calls` has `edit:p0:1:NEW TEXT`).
  - `edit_escCancels_andCallsNothing`; `edit_emptyEnter_restores` (`edit:p0:1:null`);
    `edit_unchangedEnter_callsNothing`.
  - `readerKeys_disabledWhileEditing` (`Modifier.readerKeys` host: typing `t` into the field ⇒
    onKey not called; with the field closed ⇒ called).
- [ ] **Step 2:** `./gradlew :mangaworld:shared:jvmTest` — FAIL. **Step 3:** Implement.
- [ ] **Step 4:** `./gradlew :mangaworld:shared:jvmTest :mangaworld:desktop:compileKotlinJvm` — PASS.
- [ ] **Step 5: Commit** `feat(reader): desktop bubble panel with hover link and in-place edit` + trailer

### Task 9: Verification and hand checks

- [ ] **Step 1:** `./gradlew :mangaworld:pagetranslate:jvmTest :mangaworld:shared:jvmTest` — PASS.
  Optional, slow: add `-Potaku.modelTests=true` (model tests still pass with the new rules).
- [ ] **Step 2:** `./gradlew :mangaworld:assembleNoFirebaseDebug :mangaworld:desktop:compileKotlinJvm` — BUILD SUCCESSFUL.
  `./gradlew :mangaworld:assembleFullDebug` too (translator only exists there); don't stage `google-services.json`.
- [ ] **Step 3: Device check — ask the user first.** Full flavor, one device (`assembleFullDebug`,
  then `adb -s <serial> install`; Gradle install hits every device). Japanese raw: popover shows the
  five new rows; size 60 % re-letters with no rescan; SFX off leaves outside text as art; a
  signature/credit at the page bottom stays as art; Remember off ⇒ reopen uses source + global
  target; Retranslate page drops an edit; Show original; two-finger hold on a translated page ⇒ original, release; one-finger long press still opens the page sheet
  ⇒ translation; with translation off, hold ⇒ page sheet; tap zones, double-tap zoom and bubble
  tap ⇒ sheet unchanged. Turn animator scale up only with the user's OK.
- [ ] **Step 4: Desktop check — ask the user first** (needs a translation engine configured; last
  time none was). `./gradlew :mangaworld:desktop:run`: panel lists bubbles, hover links both ways,
  double-click edit saves on Enter, `T` typed in the field doesn't toggle, Compare drags, Alt peeks
  and Alt+Tab doesn't leave it stuck. Window-only screenshots or leave them to the user.
- [ ] **Step 5: Commit** any fixes from Steps 1–4 (`fix(reader): …` + trailer). No push.
