# Manga Page Translation — Plan 3: Chapters and Housekeeping Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

> Branch `worktree-translate-chapters`, cut from `worktree-reader-extras` (PR #2784, plan 2), which
> sits on plan 1 (PR #2782, merged into develop). Nothing in this plan changes the reader's page
> flow from plans 1–2 except where a task says so (Task 3: where a page's cache lives; Task 5: a
> translated download opens from disk and starts translated).

**Goal:** Translate whole chapters in the background from Details. Phone: the chapter long-press
actions gain *Translate chapter*; the row shows a progress ring (pages done / total), then an
"EN"-style badge. Desktop: right-click a chapter → *Translate this chapter* / *Translate next 5
chapters*, with a queue panel. Translate chapter downloads the chapter first and stores the
translation beside the download, so it is deleted with it and the orphan sweep cleans up after
it. Page-by-page translation stays a cache with a size cap. A *Page translation* section inside
the existing Translation models page (both platforms) lists the page models (size, licence,
download, delete) and the translated-pages cache (size, *Clear translated pages*).

**Architecture:** Pipeline-level pieces stay in `:mangaworld:pagetranslate` (`commonMain`):
`ChapterStore` (`<chapter folder>/.translated/`), `PageStores` (routes each page between its
chapter store and the app cache), cache eviction (`PageCache.trim`), and `ChapterTranslator`
(one chapter, page by page, through the existing `PagePipeline`). Platform work lives in
`:mangaworld:shared`: a `ChapterTranslateQueue` with an Android WorkManager implementation
(download work, then a foreground `TranslateChapterWorker`, chained in the chapter's existing
unique download queue) and a desktop in-app implementation. Details stays generic: core
`kmpuiviews` gains `ChapterTranslationUiState` and three `KmpGenericInfo` hooks; the Details row,
the selection toolbar and the desktop right-click menu (`TabActions`) render them. The settings
section is an app-provided `TranslationSettingsSection` (core extension point) rendered by the
phone sheet (`:kmpuiviews:feature:settings`) and the desktop page (`:kmpuiviews:feature:translation`).

**Tech Stack:** Kotlin Multiplatform, Compose Multiplatform, WorkManager, Koin, kotlinx.serialization.

**Spec:** `docs/superpowers/specs/2026-12-07-manga-page-translation-design.md` — "Chapters",
"Settings", "Phasing", Goals, Constraints, Anti-goals, "Left to the builder" (cache format and
eviction, background work per platform).
**Mockup (user-approved 2026-12-10, wins over this plan on look and copy):**
https://claude.ai/artifact/NdFGakW1WQ9cdRQDc8Seq3 (local copy:
/private/tmp/claude-501/-Users-jacobrein-StudioProjects-OtakuWorld/78ddbcf1-c79b-4b1f-9330-5f2d19fd6baf/scratchpad/chapters/index.html).
Approved with it: first-time prompt is a bottom sheet on phone, a dialog on desktop; desktop
"Translate next 5" takes the 5-chapter window and skips chapters already translated (no refill);
desktop pill end states "1 failed" / "Translated 4", finished rows stay until "Clear finished";
model Delete has no confirm (only Clear translated pages confirms); model Delete is disabled
("In use") while a chapter runs. Phone entry = Details selection toolbar (long press enters
selection), not a long-press menu.
**Plans 1–2:** `docs/superpowers/plans/2026-12-07-manga-page-translation-1-foundation.md`,
`docs/superpowers/plans/2026-12-10-manga-page-translation-2-reader-extras.md`.

## Plans in this series

1. Foundation (done, PR #2782). 2. Reader extras (PR #2784).
3. **Chapters and housekeeping (this plan).**
4. Reader packs. 5. Slim ORT. 6. Bergamot (desktop offline translator).

Out of scope here: reader packs and lettering font packs (plan 4 adds their rows to the section
this plan creates; no placeholder rows now), slim ORT, Bergamot, long-strip pages, a badge on the
Downloads screen, restoring the desktop queue after a restart.

## What the code does today (read before Task 1)

- `PageCache(dir)` keeps one translated page per `sha1(pageUrl)` directory under
  `<cacheDir>/pagetranslate/pages` (`page.json`, `clean.png`, `<target>.<revision>.png`). Nothing
  ever trims it. `clearAll()` exists and is unused. `PagePipeline` takes one `PageCache`.
- The reader's downloaded pages are `file://<folder>/<NNN>.png` (`sanitizePath`: `file://` +
  spaces as `%20`), listed by `ReadViewModel.downloadedChapterFlow`, which skips dot-names. Pages
  opened from Details are always the source's network URLs, downloaded or not
  (`GenericManga.chapterOnClick`, `GenericMangaDesktop.chapterOnClick`).
- Downloads: Android `MangaDownloadManager` enqueues `DownloadChapterWorker` as unique work
  `DOWNLOAD_QUEUE + chapterUrl` (`APPEND_OR_REPLACE`), constraints from `mediaCheckerSettings`
  (network type, charging, battery not low); no foreground service. Desktop runs 3 worker
  coroutines over a `Channel`. Both write `NNN.png`, a `.downloading` marker while running, then
  `.otaku.json`. `deleteChapter` and the desktop `DownloadedMediaHandler.delete` call
  `deleteRecursively()` on the chapter folder; the Android `DownloadedMediaHandler.delete` deletes
  the folder once only dot-names remain. So anything in a dot-directory inside the chapter folder
  is deleted with the chapter on every path.
- `DownloadSidecars.sweep` (`kmpuiviews/src/usesJvmMain`) deletes a `.otaku.json` whose folder has
  no non-dot entries, then the folder only when every remaining entry is a dot **file**. It knows
  the marker `.incomplete`, not manga's `.downloading`. MangaWorld already registers
  `DownloadSidecarRoots` on both platforms (`GenericManga.kt` appModule, desktop `main.kt`); the
  sweep runs from `OrphanSidecarWorker` (Android) and `DesktopUi` (desktop).
- Details: long press on a chapter row toggles **selection mode** (`ChapterItem.onLongClick`); the
  floating `ChapterSelectionToolbarHost` holds the actions (Read, Share, mark read, bookmark,
  Download/Delete). There is no long-press dropdown. Desktop right-click on a row is the tab menu
  from `Modifier.tabTarget` (`DesktopTabActions.Menu`: Open, new tab, new window, "More…").
- `KmpGenericInfo.observeChapterDownloadStates` feeds `DetailsViewModel.downloadStates`; the row's
  trailing slot shows a wavy ring / `DownloadDone` icon. `KmpGenericInfo.DialogSetups()` is
  rendered app-wide on both platforms (`HomeNav`, `DesktopAppEffects`).
- Translation models page: phone = `TranslationScreen` (a sheet, `:kmpuiviews:feature:settings`,
  `translationmodels/`), shown only when `state.available`; desktop =
  `DesktopTranslationScreen` (`:kmpuiviews:feature:translation`, `jvmMain`).
- `ModelStore` can `missing(script)` and `ensure(script)`; it cannot delete. `OnnxSessions` keeps
  one session per file for the app's lifetime and cannot drop one.

## Controller calls (decisions the spec leaves open)

The user should see 1–8 first.

1. **Mobile data (Wi-Fi-only packs).** The download half of Translate chapter follows the existing
   download network setting (`mediaCheckerSettings`). The translate half needs no network on
   Android except for a missing ML Kit pack. When the pipeline reaches a pack download
   (`PageStage.DownloadingPack`) and the active network is metered, the chapter does **not** wait
   out the 3-minute pack timeout: it stops at once, keeps its finished pages, and re-queues itself
   with `NetworkType.UNMETERED`; the row shows "Waiting for Wi-Fi". On Wi-Fi the pack downloads as
   in the reader. The reader's per-session pack-failure memory is not shared with background
   work (separate lifetimes). — honours "packs on Wi-Fi only" without failing chapters on the bus.
2. **Battery.** Translate work requires battery-not-low (always) and charging only when the
   user's download setting already requires it. It runs as a foreground worker (`dataSync`, the
   type the merged `SystemForegroundService` already declares, as `EpisodeDownloadWorker` does)
   with a progress notification "Translating · Chapter 22 · 7 / 22" and a Cancel action. —
   ~5 s/page means a long chapter passes WorkManager's 10-minute non-foreground limit.
3. **One chapter translates at a time**, app-wide, both platforms (FIFO; downloads keep their 3).
   The reader is not paused by it; both use the shared `OnnxSessions` (ORT `run` is thread-safe).
   — two concurrent chapters double memory for no finish-time gain on a phone.
4. **The badge is the chapter's stored target and never changes by itself.** A later change of
   the global or title target leaves "EN" on the row. Reading a translated chapter with another
   target re-letters its pages from the stored reading into the **page cache** (no detect, read or
   clean); the chapter store keeps its "EN" pages. Translate chapter again with the new target
   re-letters the stored readings in the store (no re-download, no re-read) and the badge becomes
   the new code. — the store never holds mixed targets, so the badge is always true.
5. **Cache cap: 300 MB on both platforms**, not user-set in v1. Least-recently-used page
   directories go first (a cache hit touches `page.json`), trimmed down to 240 MB (80 %). Trim
   runs when a reader closes, once at app start, and whenever free space on the cache volume is
   under 1 GB (then down to 150 MB). Pages touched in the last 5 minutes are never trimmed (an
   open reader in another window). Chapter stores are never trimmed. — ~1–3 MB a page, so 300 MB
   ≈ 5–10 chapters of page-by-page reading; Android also clears `cacheDir` itself under pressure.
6. **Opening a translated chapter starts translated.** When the visible page belongs to a complete
   chapter store, translation turns on for this reader session (not saved for the title) if setup
   needs nothing; otherwise the chapter opens as today and 文A works as before. Turning it off is
   the normal toggle. — spec; not saving keeps "with translation off, reader as before" for other chapters.
7. **A translated download opens from disk, also from Details.** For a chapter with a complete
   chapter store, `ReadViewModel` loads its downloaded `file://` pages instead of the source's
   URLs. Untranslated chapters, downloaded or not, load exactly as today. — the store is keyed by
   the downloaded files; streamed URLs can change (signed CDN links) and would miss.
8. **Phone entry point is the selection toolbar.** Long press already enters selection mode, so
   *Translate chapter* is a toolbar action (lemon 文A icon + "Translate"), for 1 or more selected
   chapters ("Translate 3 chapters" in its content description). Its supporting copy, "Downloads
   the chapter and translates it", is in the first-time prompt (call 9) and the tooltip. While
   every selected chapter is queued or translating, the action becomes *Cancel translation*.
9. **First-time prompt** (both platforms, via `DialogSetups`): the first Translate chapter shows a
   dialog "Translate chapters — Downloads the chapter and translates it. Japanese → English
   (from this title's settings)" with [Cancel] [Translate]. It shows again whenever something is
   missing: no target (button opens Translation models), page models missing (model rows with
   progress, as the reader's setup sheet), desktop engine not set up (links to the Translation
   page). After the first confirm, a ready setup enqueues without a dialog. Stored as
   `chapterPromptSeen` in `<rootDir>/pagetranslate/prefs.json`.
10. **Pair and style for a chapter** = the reader's for that title at enqueue time: title source
    when remembered (else the source's language, else auto-detect), title target else global
    target, the title's `LetterStyle`. Fixed for the job (a later change doesn't touch queued jobs).
11. **Store layout:** `<chapter folder>/.translated/` with `chapter.json`, `.nomedia`, and one
    page directory per downloaded page named by its file name without extension (`000/`), in the
    `PageCache` format. Keyed by file name, not URL hash, so moving the desktop downloads folder
    keeps it. A new download into a folder deletes its `.translated/` first (the pages may differ).
    `.nomedia` keeps MediaStore from listing lettered PNGs as pages.
12. **Page failures:** a retryable failure stops the chapter (finished pages kept, row shows
    Failed with the message; Translate chapter again resumes from the store). A non-retryable
    one (long strip, unknown language) is skipped and listed in `chapter.json.skipped`; the chapter
    still completes. `NoText` / `SameLanguage` pages count as done.
13. **Desktop "next 5"** = this chapter and the 4 after it in reading order (towards newer
    chapters), skipping chapters already translated to the job's target. The queue lives in
    memory; quitting drops what hasn't run (finished stores stay; a re-queued chapter resumes).
14. **Desktop queue panel** = a lemon "Translating 2 of 5" pill in the tab toolbar (shown while the
    queue has items or a failure), opening a 320 dp popover anchored under it: one row per chapter
    (title · chapter, bar + "7 / 22", state line, × to cancel or remove), "Clear finished" at the
    bottom. — the mockup draws it beside Details; a toolbar pill works from every tab.
15. **Same target again:** Translate chapter on a chapter already complete for the job's target
    does nothing but an in-app banner "Chapter 22 is already in English".
16. **Model delete** in the section closes that model's ORT session first and is disabled (with
    "In use") while a chapter is translating. A page in a reader that needs it then fails
    retryably. — Windows can't delete a mapped file; Linux/Android would keep a stale session.
17. **Clear translated pages** uses the page's existing inline confirm pattern ("Clear 142 MB?"),
    clears only the app cache, and says "Translated chapters stay with their downloads".

## Global Constraints

- With translation off, the reader behaves exactly as before; nothing in this plan adds a tap,
  key, chip or UI to the reader. Untranslated chapters open exactly as before (Controller call 7).
- Only extracted text goes to the translator; page images never leave the device.
- One translator, one place to configure it: the section shows models and cache only; target and
  translator stay where they are.
- Chapter jobs go through `PagePipeline` (same stages, timeouts, pack step, kept-original rules,
  `LetterStyle`); no second pipeline. Every render still gets a new file name.
- Chapter translation data lives only in `<chapter folder>/.translated/`; it is never written to
  the app cache, and the app cache never holds a page for the target its chapter store holds.
- Lettering stays system font, `FontWeight.Normal`. Reader chips stay once per chapter. Rings in
  the reader are untouched (faint solid amber); the Details ring and badge use lemon `#FFD93B`
  with `#1D1800` ink (mockup).
- Non-transitive R; every lazy item `Modifier.animateItem()`; any ModalBottomSheet uses
  `rememberModalBottomSheetState(skipPartiallyExpanded = true)`.
- Tests: `runTest` + `StandardTestDispatcher(testScheduler)` as `io`, no sleeps, no raised
  timeouts; VM tests `clearAndJoin()` before `resetMain`; UI tests reuse `FakeTranslation` and
  `:kmpuiviews:testing` fakes (extend, don't fork).
- iOS: new `expect`s get stubs; `ChapterTranslateQueue` is not bound on iOS, so nothing shows.
- No new module dependency is expected. If one is added, run `CI=true ./gradlew ciModuleGraph`
  and commit `ci/module-graph.json`.
- Commit messages end with `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`. Never stage
  `google-services.json`. Don't push.
- No device or desktop app runs without the user's OK first (Task 10).

## Review Focus

1. Page URL keys: the job and the reader must name a page identically (`sanitizePath` form), and
   the store keys by file name. Test in Task 1 and Task 3.
2. Routing: store for its own target, app cache otherwise; a store write drops the app-cache
   entry; trim never touches a store. Test in Task 1.
3. Deleting a download deletes its translation on every path; the sweep removes `.translated/`
   whose pages are gone and never touches a chapter still downloading. Test in Task 4.
4. Metered network + missing pack ⇒ "Waiting for Wi-Fi" at once, never a 3-minute hang. Test in Task 2.
5. Untranslated chapters still open from the network from Details (Controller call 7). Test in Task 5.
6. Desktop right-click menu: tab entries unchanged when the app adds none. Test in Task 7.

---

### Task 1: Chapter store, page routing, cache eviction

**Files:**
- Modify: `mangaworld/pagetranslate/src/commonMain/kotlin/com/programmersbox/manga/pagetranslate/cache/PageCache.kt`, `.../cache/CacheFileOps.kt` (+ `jvmAndroidMain/.../CacheFileOps.jvmAndroid.kt`, `iosMain/.../CacheFileOps.ios.kt`)
- Create: `.../cache/ChapterStore.kt`, `.../cache/PageStores.kt`
- Modify: `.../PagePipeline.kt` (takes `PageStores`), `.../di/PageTranslateModule.kt`
- Test: `jvmTest/.../cache/PageCacheTest.kt`, `jvmTest/.../cache/ChapterStoreTest.kt` (new), `jvmTest/.../cache/PageStoresTest.kt` (new), `PagePipelineTest.kt`, `reader/BubbleEditTest.kt`

**Interfaces (Produces):**
```kotlin
// PageCache
class PageCache(private val dir: String, private val keyOf: (String) -> String = ::sha1Hex,
                private val now: () -> Long = { currentTimeMillis() })
fun remove(pageUrl: String)
fun sizeBytes(): Long
/** Deletes least-recently-used page dirs until the total is <= [targetBytes]; skips dirs used after [protectAfter]. */
fun trim(targetBytes: Long, protectAfter: Long)
// get() hit touches page.json's mtime (setLastModified)

@Serializable data class ChapterTranslationInfo(
    val version: Int = 1, val chapterUrl: String, val itemUrl: String,
    val source: String?, val target: String, val pages: Int,
    val complete: Boolean = false, val skipped: List<Int> = emptyList())
class ChapterStore(val folder: String) {
    val cache: PageCache                     // "<folder>/.translated", keyOf = page file name without extension
    fun info(): ChapterTranslationInfo?
    fun begin(info: ChapterTranslationInfo)  // writes chapter.json (complete = false) and .nomedia
    fun finish(skipped: List<Int>)           // complete = true
    companion object {
        const val DIR = ".translated"
        /** The store for a downloaded page URL (`file://<folder>/<name>`), when `<folder>/.translated/chapter.json` exists. */
        fun forPage(pageUrl: String): ChapterStore?
    }
}
class PageStores(val cache: PageCache) {
    fun get(pageUrl: String, target: String): PageStage.Done?     // store when info.target == target, else cache
    fun reading(pageUrl: String): Pair<PageResult, PixelImage>?  // cache, else store
    fun put(result: PageResult, rendered: PixelImage, cleaned: PixelImage?): PageStage.Done
    // put: store when forPage(url)?.info()?.target == result.targetLang (then cache.remove(url)), else cache
    fun isTranslatedChapterPage(pageUrl: String): Boolean        // store exists and info.complete
}
internal expect fun currentTimeMillis(): Long; internal expect fun touch(path: String)
internal expect fun totalBytes(dir: String): Long; internal expect fun usableSpace(path: String): Long
internal expect fun lastModified(path: String): Long; internal expect fun listDirNames(dir: String): List<String>
```
- `PagePipeline(stages, translator, stores: PageStores, packs, dispatcher)`: every `cache.get /
  reading / put` call goes through `stores`. `PageTranslateModule` binds `PageStores(get())`.
- `forPage` decodes the URL like `PageImageLoader` (`file://`, `%20`); non-file URLs ⇒ null.

- [ ] **Step 1: Write failing tests**
  - `PageCacheTest.keyOf_namesTheDirectory` (`keyOf = { "000" }` ⇒ `<dir>/000/page.json`).
  - `PageCacheTest.get_touchesPageJson` (fake clock via `now`, mtime advances).
  - `PageCacheTest.trim_dropsLeastRecentlyUsedFirst_untilUnderTarget`, `trim_keepsDirsUsedAfterProtectAfter`, `sizeBytes_sumsEveryFile`.
  - `ChapterStoreTest.forPage_findsStoreForDownloadedPage_spacesEncoded` (`file:///tmp/My%20Manga/Ch%201/000.png`), `forPage_nullForHttp_andForFolderWithoutChapterJson`, `begin_writesNomedia_andIncompleteInfo`, `finish_marksComplete`, `oldInfoWithoutSkipped_readsEmpty`.
  - `PageStoresTest.put_storeTarget_goesToStore_andDropsCacheEntry`, `put_otherTarget_goesToCache_storeUntouched`, `get_prefersStoreForItsTarget`, `reading_prefersCache_thenStore`, `nonFilePage_alwaysCache`, `isTranslatedChapterPage_onlyWhenComplete`.
  - `PagePipelineTest.chapterStorePage_cachedHitServedFromStore_noStagesRun` and
    `chapterStorePage_otherTarget_reletterWritesToCache_storeKeepsItsTarget`.
  - `BubbleEditTest.editOnStorePage_savedInStore` (existing edit tests keep passing with `PageStores`).
- [ ] **Step 2:** `./gradlew :mangaworld:pagetranslate:jvmTest` — FAIL (unresolved `PageStores`).
- [ ] **Step 3:** Implement; update existing tests' `PagePipeline(...)` construction to `PageStores(PageCache(dir))`.
- [ ] **Step 4:** `./gradlew :mangaworld:pagetranslate:jvmTest` — PASS.
- [ ] **Step 5: Commit** `feat(pagetranslate): chapter store beside downloads, page routing, LRU cache trim` + trailer `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`

### Task 2: ChapterTranslator — one chapter through the pipeline

**Files:**
- Create: `mangaworld/pagetranslate/src/commonMain/.../chapter/ChapterTranslator.kt`
- Modify: `.../di/PageTranslateModule.kt` (bind `ChapterTranslator`, `PageTranslatePrefs`), `.../cache/TitlePrefs.kt` (new `PageTranslatePrefs` file `prefs.json`: `chapterPromptSeen`)
- Test: `jvmTest/.../chapter/ChapterTranslatorTest.kt` (new)

**Interfaces (Produces):**
```kotlin
data class ChapterRequest(
    val folder: String, val pages: List<String>,   // reader page URLs, reading order
    val chapterUrl: String, val itemUrl: String, val sourceLang: String?)  // sourceLang = KmpApiService.language
data class ChapterPair(val source: String?, val target: String, val style: LetterStyle)
sealed interface ChapterProgress {
    data class Pages(val done: Int, val total: Int) : ChapterProgress
    data class WaitingForWifi(val pack: String) : ChapterProgress
    data class Done(val target: String, val skipped: List<Int>) : ChapterProgress
    data class Failed(val message: String, val page: Int?) : ChapterProgress
}
class ChapterTranslator(
    pipeline: PagePipeline, stores: PageStores, models: ModelStore, prefs: TitlePrefs,
    settings: NewSettingsHandling, loadImage: suspend (String) -> PixelImage)
/** Controller call 10; null when no target is set anywhere. */
suspend fun pairFor(itemUrl: String, sourceLang: String?): ChapterPair?
/** What stops a chapter before it starts: no target, missing models (for the pair's script). */
suspend fun setupNeed(itemUrl: String, sourceLang: String?): SetupNeed?
fun translate(request: ChapterRequest, pair: ChapterPair,
              canDownloadPacks: suspend () -> Boolean): Flow<ChapterProgress>
```
- `translate`: `ChapterStore(folder).begin(...)` when its info is missing or its target differs
  (a target change keeps the page dirs: `PagePipeline.run` letters them from the stored reading).
  Then for each page in order: `loadImage(url)` → `pipeline.run(url, image, pair.source,
  pair.target, pair.style, chapterLang)`; `chapterLang` = the first page's detected language
  (as the controller's `chapterLangs`). Done / NoText / SameLanguage ⇒ `Pages(done + 1)`;
  `Failed(retryable = false)` ⇒ skipped, counted; `Failed(retryable = true)` ⇒ emit `Failed` and
  stop. On `DownloadingPack(code)`: `!canDownloadPacks()` ⇒ cancel that page's flow, emit
  `WaitingForWifi(code)`, stop (Controller call 1). After the last page: `finish(skipped)`, `Done`.
- A page whose store already has a Done for the pair is a cache hit (resume is free).

- [ ] **Step 1: Write failing tests** (fake `StageFactory`, translator, packs as in `PagePipelineTest`; temp dirs)
  - `translatesEveryPage_inOrder_progressCounts_thenStoreComplete` (3 pages ⇒ Pages 1..3, Done; `chapter.json.complete`).
  - `resume_skipsPagesAlreadyInStore` (second run: detector calls 0 for finished pages).
  - `retryableFailure_stops_keepsFinishedPages_storeIncomplete`.
  - `nonRetryableFailure_skipsPage_chapterCompletes_withSkipped`.
  - `missingPack_metered_waitsForWifi_withoutTimeout` (fake packs missing "ja", `canDownloadPacks = { false }`; virtual time advances 0; emits `WaitingForWifi("ja")`).
  - `missingPack_unmetered_downloadsAndContinues`.
  - `autoDetect_firstPageLanguage_usedForLaterPages` (reader for script requested on page 2 = detected one).
  - `newTarget_reLettersFromStoredReading_noDetectOrRead_storeTargetUpdated`.
  - `pairFor_usesRememberedTitlePair_elseSourceLang_elseGlobalTarget`; `pairFor_noTarget_null`.
  - `setupNeed_missingModels_listsThem`.
- [ ] **Step 2:** `./gradlew :mangaworld:pagetranslate:jvmTest` — FAIL. **Step 3:** Implement.
- [ ] **Step 4:** `./gradlew :mangaworld:pagetranslate:jvmTest` — PASS.
- [ ] **Step 5: Commit** `feat(pagetranslate): translate a downloaded chapter page by page into its store` + trailer

### Task 3: Reader — trim on close, auto-on for translated chapters

**Files:**
- Modify: `.../reader/PageTranslationController.kt`, `.../di/PageTranslateModule.kt` (factory passes `stores::isTranslatedChapterPage` and a trim call), `.../cache/PageCache.kt` (`trimIfNeeded`)
- Modify: `mangaworld/src/main/java/com/programmersbox/mangaworld/GenericManga.kt` and `mangaworld/desktop/src/jvmMain/.../main.kt` (trim once at app start, `Dispatchers.IO`)
- Test: `jvmTest/.../reader/PageTranslationControllerTest.kt`, `PageCacheTest.kt`

**Interfaces (Produces):**
```kotlin
// PageCache
fun trimIfNeeded(capBytes: Long = CAP_BYTES, freeSpace: () -> Long = { usableSpace(dir) })
companion object { const val CAP_BYTES = 300L shl 20; const val LOW_SPACE = 1L shl 30; val PROTECT = 5.minutes }
// PageTranslationController internal constructor gains:
private val isTranslatedChapterPage: suspend (url: String) -> Boolean,
private val trimCache: suspend () -> Unit,
```
- `trimIfNeeded`: over cap ⇒ trim to 80 %; free space < `LOW_SPACE` ⇒ trim to 50 % of cap;
  `protectAfter = now - PROTECT` (Controller call 5).
- `close()` launches `trimCache()` on `io` in a scope that outlives the reader (`GlobalScope`-free:
  the factory's app-lifetime `CoroutineScope(SupervisorJob() + Dispatchers.IO)` single).
- Auto-on (Controller call 6): in `onPageVisible`, when not enabled, not toggled off by the user in
  this session (`userTurnedOff` flag set by `toggle()` off), and `isTranslatedChapterPage(urls[index])`:
  resolve langs; if `setupNeed(l) == null` ⇒ `enable(l)` **without** `persist`. Once per chapter key.

- [ ] **Step 1: Write failing tests**
  - `translatedChapterPage_turnsOnForTheSession_notSaved` (prefs `enabled` stays false/absent).
  - `translatedChapterPage_afterUserToggledOff_staysOff`.
  - `translatedChapterPage_setupNeeded_staysOff` (models missing).
  - `ordinaryPage_neverTurnsOn` (regression: translation off ⇒ no `runPage`, no state).
  - `close_trimsCache` (fake `trimCache` called once).
  - `PageCacheTest.trimIfNeeded_underCap_noop`, `_overCap_to80Percent`, `_lowSpace_toHalfCap`.
- [ ] **Step 2:** `./gradlew :mangaworld:pagetranslate:jvmTest` — FAIL. **Step 3:** Implement.
- [ ] **Step 4:** `./gradlew :mangaworld:pagetranslate:jvmTest :mangaworld:shared:jvmTest` — PASS.
- [ ] **Step 5: Commit** `feat(pagetranslate): translated chapters open translated; trim the page cache` + trailer

### Task 4: Downloads — fresh store on re-download, orphan sweep

**Files:**
- Modify: `kmpuiviews/src/usesJvmMain/kotlin/com/programmersbox/kmpuiviews/downloads/DownloadSidecars.kt`
- Modify: `mangaworld/shared/src/commonMain/.../downloads/DownloadCore.kt` (`startChapterFolder(destDir)`), `androidMain/.../DownloadChapterWorker.kt`, `jvmMain/.../MangaDownloadManager.jvm.kt`
- Test: `kmpuiviews/src/jvmTest/.../downloads/DownloadSidecarsTest.kt`, `mangaworld/shared/src/jvmTest/.../downloads/DownloadCoreTest.kt`

**Interfaces (Produces):**
```kotlin
// DownloadSidecars
/** Markers of a chapter still downloading: its folder is never swept. */
val IN_PROGRESS = setOf(".incomplete", ".downloading")
// sweepDir: a chapter folder (depth == 2: root/title/chapter) whose entries are all dot-names, holds no IN_PROGRESS
// marker, and holds a dot-directory (a companion of its pages, e.g. manga's ".translated")
// ⇒ deleteRecursively, counted. The existing sidecar rule is unchanged.
// DownloadCore (mangaworld:shared)
internal fun startChapterFolder(destDir: File)   // mkdirs, delete "<destDir>/.translated", create INCOMPLETE_MARKER
```
- Both download paths call `startChapterFolder` where they now `mkdirs()` + create the marker.
- `kmpuiviews` names no manga folder: the rule is "dot-directories are companions of the pages".
- MangaWorld roots are already registered (`GenericManga.kt`, desktop `main.kt`); no change.

- [ ] **Step 1: Write failing tests**
  - `DownloadSidecarsTest.sweep_pagesGone_removesCompanionDirAndFolder` (`.otaku.json` + `.translated/000/page.json`, no pages ⇒ folder gone).
  - `sweep_pagesGone_noSidecar_companionOnly_removed` (old download without sidecar).
  - `sweep_pagesPresent_keepsCompanion`.
  - `sweep_downloadingMarker_keepsFolder` (`.downloading` + `.translated`, no pages ⇒ kept).
  - `sweep_titleFolderNeverRemovedByCompanionRule` (a title folder holding only a dot-directory is kept: the rule is chapter level only).
  - `DownloadCoreTest.startChapterFolder_deletesOldTranslation_writesMarker`.
- [ ] **Step 2:** `./gradlew :kmpuiviews:jvmTest :mangaworld:shared:jvmTest` — FAIL. **Step 3:** Implement.
- [ ] **Step 4:** Same command — PASS. `./gradlew :mangaworld:assembleNoFirebaseDebug` — BUILD SUCCESSFUL.
- [ ] **Step 5: Commit** `feat(downloads): sweep translation data of deleted chapters; re-download starts clean` + trailer

### Task 5: Translated downloads open from disk

**Files:**
- Create: `mangaworld/shared/src/commonMain/.../translate/ChapterTranslations.kt`
- Modify: `.../reader/ReadViewModel.kt` (one page-source helper used by initial, append and prepend loads)
- Test: `mangaworld/shared/src/jvmTest/.../reader/ChapterPageSourceTest.kt` (new)

**Interfaces (Produces):**
```kotlin
/** The downloaded folder of [chapter] when it has a complete chapter store, else null. Blocking IO. */
fun translatedFolder(manager: MangaDownloadManager, chapter: KmpChapterModel, mangaTitle: String): String?
internal sealed interface ChapterPageSource { data class Disk(val folder: String) : ChapterPageSource; data object Network : ChapterPageSource }
internal fun chapterPageSource(translatedFolder: String?): ChapterPageSource
```
- Streamed mode only: before `chapterFlow(list[i])`, `translatedFolder(...)` on `Dispatchers.IO`;
  `Disk` ⇒ `downloadedChapterFlow(folder)` and `PageItem.Page(..., downloaded = true)`. Downloaded
  mode (`downloadedPaths`) is unchanged. The chapter list, history and bookmarks still use the
  chapter model (only the page URLs differ).

- [ ] **Step 1: Write failing tests**
  - `chapterPageSource_completeStore_disk`, `_noFolder_network`.
  - `translatedFolder_incompleteStore_null`, `_downloadedWithoutStore_null` (temp folders + fake manager path map; `MangaDownloadManager` is an `expect class`, so `translatedFolder` takes a `pathOf: (KmpChapterModel, String) -> String?` overload for the test).
- [ ] **Step 2:** `./gradlew :mangaworld:shared:jvmTest` — FAIL. **Step 3:** Implement.
- [ ] **Step 4:** `./gradlew :mangaworld:shared:jvmTest :mangaworld:assembleNoFirebaseDebug` — PASS.
- [ ] **Step 5: Commit** `feat(reader): open translated downloads from disk` + trailer

### Task 6: Details — state, ring, badge, Translate action (common)

**Files:**
- Modify: `kmpuiviews/src/commonMain/kotlin/com/programmersbox/kmpuiviews/GenericInfo.kt`
- Modify: `kmpuiviews/feature/details/src/commonMain/.../details/DetailsViewModel.kt`, `DetailsScreen.kt` (`ChapterItem`), `DetailsPortrait.kt`, `DetailsLandscape.kt`, `ChapterSelection.kt`
- Modify: `kmpuiviews/testing/src/jvmMain/.../testing/Fakes.kt` (fake generic info records `translate:` / `cancelTranslate:` calls)
- Test: `kmpuiviews/feature/details/src/jvmTest/.../details/ChapterSelectionStateTest.kt`, `ChapterTranslationRowTest.kt` (new, UI)

**Interfaces (Produces):**
```kotlin
@Stable sealed interface ChapterTranslationUiState {
    data object None : ChapterTranslationUiState
    data object Queued : ChapterTranslationUiState            // includes the download half
    data object WaitingForWifi : ChapterTranslationUiState
    data class Translating(val done: Int, val total: Int) : ChapterTranslationUiState
    data class Translated(val target: String) : ChapterTranslationUiState   // badge = target.uppercase(), primary subtag
    data class Failed(val message: String) : ChapterTranslationUiState
}
// KmpGenericInfo
val supportsChapterTranslation: Flow<Boolean> get() = flowOf(false)
fun observeChapterTranslationStates(chapters: List<KmpChapterModel>, mangaTitle: String):
    Flow<Map<String, ChapterTranslationUiState>> = flowOf(emptyMap())
/** [chapters] in the order to run. Shows the first-time prompt when needed (Controller call 9). */
fun translateChapters(chapters: List<KmpChapterModel>, infoModel: KmpInfoModel) = Unit
fun cancelChapterTranslation(chapter: KmpChapterModel) = Unit
// ChapterSelectionUiState gains: translateMode: SelectionTranslateMode (Hidden | Translate | Cancel)
// ChapterSelectionActions gains: onTranslate, onCancelTranslate
internal const val CHAPTER_TRANSLATE_RING_TAG = "chapterTranslateRing"; internal const val CHAPTER_TRANSLATE_BADGE_TAG = "chapterTranslateBadge"
```
- `DetailsViewModel.translationStates` mirrors `downloadStates`; `canTranslate` from `supportsChapterTranslation`.
- Row trailing slot: a translation state other than `None` replaces the download indicator:
  Queued = indeterminate lemon ring; Translating = 22 dp lemon progress ring on
  `surfaceVariant` track + "7 / 22" (`labelSmall`); WaitingForWifi = Wi-Fi-off icon + "Wi-Fi";
  Translated = lemon pill (`#FFD93B`, ink `#1D1800`, `labelSmall` bold, pop-in `scaleIn` 400 ms,
  snapped under reduced motion) with the code; Failed = error icon, content description = message.
  `AnimatedContent` between states.
- Toolbar (`SelectionTranslateMode`): Hidden when `!canTranslate`; Cancel when every selected
  chapter is Queued/WaitingForWifi/Translating; else Translate. Clears the selection after acting.

- [ ] **Step 1: Write failing tests**
  - `ChapterSelectionStateTest.translateMode_hiddenWhenUnsupported`, `_cancelWhenAllRunning`, `_translateOtherwise`.
  - `ChapterTranslationRowTest.translating_showsRingAndCount`, `translated_showsBadgeWithCode` ("EN" for "en-US"), `none_showsDownloadIndicatorAsBefore`, `waitingForWifi_label`.
  - `ChapterTranslationRowTest.toolbarTranslate_callsGenericInfo_inListOrder_andClearsSelection`.
- [ ] **Step 2:** `./gradlew :kmpuiviews:feature:details:jvmTest` — FAIL. **Step 3:** Implement.
- [ ] **Step 4:** `./gradlew :kmpuiviews:jvmTest :kmpuiviews:feature:details:jvmTest :mangaworld:shared:jvmTest` — PASS.
- [ ] **Step 5: Commit** `feat(details): chapter translation ring, badge and Translate action` + trailer

### Task 7: Desktop right-click entries and toolbar extras (shell)

**Files:**
- Modify: `kmpuiviews/src/commonMain/.../utils/TabActions.kt`, `kmpuiviews/shell/src/jvmMain/.../tabs/DesktopTabActions.kt`, `.../tabs/TabToolbar.kt`
- Create: `kmpuiviews/src/commonMain/.../utils/ToolbarExtra.kt`
- Modify: `kmpuiviews/feature/details/src/commonMain/.../details/DetailsScreen.kt` (`ChapterItem` passes entries)
- Test: `kmpuiviews/shell/src/jvmTest/.../tabs/DesktopTabActionsTest.kt`

**Interfaces (Produces):**
```kotlin
data class TabMenuEntry(val label: String, val onClick: () -> Unit)
// TabActions.target gains: extra: List<TabMenuEntry>; tabTarget(onOpen, onMore = null, item = null, extra = emptyList())
/** App-provided content at the end of the desktop tab toolbar (before the update chip). */
fun interface ToolbarExtra { @Composable fun Content(modifier: Modifier) }
```
- Menu: after the open entries, a divider and the `extra` entries (none ⇒ no divider; menu as today).
- `ChapterItem` passes, when `canTranslate`: "Translate this chapter" ⇒ `translateChapters(listOf(c))`;
  "Translate next 5 chapters" ⇒ `translateChapters(nextFive(c))` (Controller call 13; pure
  `nextChaptersInReadingOrder(all, from, count = 5)` in `ChapterSelection.kt`).
- `TabToolbar` renders `koinInject<List<ToolbarExtra>>()` (Koin `getAll`) before `UpdateChip`.

- [ ] **Step 1: Write failing tests**
  - `DesktopTabActionsTest.rightClick_withoutExtras_menuUnchanged` (same items, no divider).
  - `rightClick_extras_shownAfterDivider_clickRunsAndCloses`.
  - `ChapterSelectionStateTest.nextChaptersInReadingOrder_thisAndFourNewer_stopsAtEnd`.
  - `TabToolbar` UI: `toolbarExtras_rendered` (one fake extra with a tag).
- [ ] **Step 2:** `./gradlew :kmpuiviews:shell:jvmTest :kmpuiviews:feature:details:jvmTest` — FAIL. **Step 3:** Implement.
- [ ] **Step 4:** Same + `:mangaworld:desktop:compileKotlinJvm` — PASS.
- [ ] **Step 5: Commit** `feat(desktop): app entries in the right-click tab menu and toolbar extras` + trailer

### Task 8: ChapterTranslateQueue — Android worker, desktop queue, panel

**Files:**
- Create: `mangaworld/shared/src/commonMain/.../translate/ChapterTranslateQueue.kt` (interface, states, `chapterTranslateState` mapper, `ChapterPagesLister`)
- Create: `mangaworld/shared/src/androidMain/.../translate/TranslateChapterWorker.kt`, `.../translate/WorkManagerChapterTranslateQueue.kt`
- Modify: `mangaworld/shared/src/androidMain/.../downloads/MangaDownloadManager.android.kt` (extract `downloadRequest(chapter, …): OneTimeWorkRequest?`; `enqueueChain(chapter, then: OneTimeWorkRequest)`)
- Create: `mangaworld/shared/src/jvmMain/.../translate/DesktopChapterTranslateQueue.kt`, `.../translate/TranslateQueuePanel.kt` (`ToolbarExtra`)
- Modify: `mangaworld/src/main/AndroidManifest.xml` (`FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_DATA_SYNC`), `mangaworld/src/main/java/.../GenericManga.kt` (Koin: queue, `workerOf(::TranslateChapterWorker)`, `workerDisplay`), `mangaworld/desktop/src/jvmMain/.../main.kt` (Koin: queue, `ToolbarExtra`)
- Test: `mangaworld/shared/src/jvmTest/.../translate/ChapterTranslateStateTest.kt`, `DesktopChapterTranslateQueueTest.kt`, `TranslateQueuePanelTest.kt` (new)

**Interfaces (Produces):**
```kotlin
interface ChapterTranslateQueue {
    fun enqueue(chapters: List<KmpChapterModel>, mangaTitle: String, itemUrl: String, pair: ChapterPair)
    fun cancel(chapterUrl: String)
    fun clearFinished()
    fun observe(): Flow<List<ChapterTranslateProgress>>
}
data class ChapterTranslateProgress(val chapterUrl: String, val chapterName: String, val mangaTitle: String, val state: ChapterTranslationUiState)
/** Pure: WorkManager / queue facts to a row state. */
fun chapterTranslateState(phase: QueuePhase, done: Int, total: Int, waitingPack: String?, error: String?, target: String?): ChapterTranslationUiState
enum class QueuePhase { Queued, Downloading, Translating, WaitingForWifi, Succeeded, Failed, Cancelled }
/** The reader's page URLs for a downloaded folder (same order and `sanitizePath` form as ReadViewModel.downloadedChapterFlow). */
fun chapterPageUrls(folder: String): List<String>
```
- Android: `enqueue` ⇒ per chapter, unique work `DOWNLOAD_QUEUE + url` (`APPEND_OR_REPLACE`):
  not downloaded ⇒ `download.then(translate)`; downloaded ⇒ `translate` alone. Translate work:
  tags `TRANSLATE_TAG`, `translate-url:<url>`; input: chapter url/name, manga title, item url,
  pair (source, target, style JSON); constraints: battery not low, charging per
  `mediaCheckerSettings.requiresCharging`, network none (re-enqueued `UNMETERED` after
  `WaitingForWifi`, Controller call 1). Worker: `setForeground(dataSync)`, takes an app-wide
  `Mutex` (Controller call 3), resolves the folder via `DownloadSidecars.chapterFolders`, runs
  `ChapterTranslator.translate(…, canDownloadPacks = { !connectivity.isActiveNetworkMetered })`,
  `setProgress(done, total)`, posts finished/failed notifications like `DownloadChapterWorker`.
- Desktop: one coroutine over a `Channel`; per chapter: not downloaded ⇒
  `MangaDownloadManager.downloadChapter` then await its `observeDownloads()` state (Completed ⇒
  go on; Failed/Cancelled ⇒ Failed row); then `ChapterTranslator.translate(…, canDownloadPacks = { true })`.
  Constructor takes lambdas (`download`, `folderOf`, `translate`) so tests use fakes.
- Panel (Controller call 14): `ToolbarExtra` showing a lemon pill "Translating 2 of 5" while the
  list is non-empty; popover rows `LazyColumn` (`key = chapterUrl`, `Modifier.animateItem()`).

- [ ] **Step 1: Write failing tests**
  - `ChapterTranslateStateTest`: every `QueuePhase` ⇒ expected `ChapterTranslationUiState` (Downloading ⇒ Queued; Succeeded + target ⇒ Translated; WaitingForWifi ⇒ WaitingForWifi).
  - `DesktopChapterTranslateQueueTest.downloadsThenTranslates_inOrder_oneAtATime`, `alreadyDownloaded_skipsDownload`, `downloadFails_rowFails_nextRuns`, `cancel_running_stopsAndRemoves`, `clearFinished_keepsRunning`.
  - `TranslateQueuePanelTest.pillCounts_rowsShowProgress_cancelCalls`.
  - `chapterPageUrls_matchesReaderOrderAndEncoding` (`10.png` after `9.png`, dot-files skipped, space ⇒ `%20`).
- [ ] **Step 2:** `./gradlew :mangaworld:shared:jvmTest` — FAIL. **Step 3:** Implement.
- [ ] **Step 4:** `./gradlew :mangaworld:shared:jvmTest :mangaworld:assembleNoFirebaseDebug :mangaworld:desktop:compileKotlinJvm` — PASS.
- [ ] **Step 5: Commit** `feat(mangaworld): background chapter translation queue (WorkManager, desktop) and queue panel` + trailer

### Task 9: Wire GenericSharedManga — states, prompt, badge source

**Files:**
- Modify: `mangaworld/shared/src/commonMain/.../GenericSharedManga.kt`
- Create: `mangaworld/shared/src/commonMain/.../translate/ChapterTranslateDialog.kt` (rendered from `DialogSetups()`; model rows reuse `TranslateSetupSheet`'s `ModelsStep` pieces, made `internal`)
- Modify: `mangaworld/desktop/src/jvmMain/.../GenericMangaDesktop.kt`, `mangaworld/src/main/java/.../GenericManga.kt` (`DialogSetups` calls super)
- Test: `mangaworld/shared/src/jvmTest/.../translate/ChapterTranslationStatesTest.kt`, `ChapterTranslateDialogTest.kt` (new)

**Interfaces (Produces):**
```kotlin
// GenericSharedManga
override val supportsChapterTranslation: Flow<Boolean>   // queue bound && pageTranslate available (+ desktop engine: checked in the dialog)
override fun observeChapterTranslationStates(...)        // queue rows by url, else Translated(info.target) for downloaded folders with a complete store
override fun translateChapters(chapters, infoModel)       // Controller calls 9, 10, 15
override fun cancelChapterTranslation(chapter)
/** Pure: queue row (if any) beats the stored state. */
internal fun mergeTranslationStates(chapters: List<String>, queue: Map<String, ChapterTranslationUiState>, stored: Map<String, String>): Map<String, ChapterTranslationUiState>
```
- Stored targets are read (blocking, `Dispatchers.IO`) only for chapters in
  `downloadedChapterPaths`, again on each disk tick and each queue change (same cadence as
  `observeChapterDownloadStates`).
- `translateChapters`: drops chapters complete for the pair's target (banner, call 15); if
  `ChapterTranslator.setupNeed` (or desktop engine) is not null or `chapterPromptSeen` is false ⇒
  set a pending request shown by `ChapterTranslateDialog`; else enqueue at once.
- `PageTranslateModule` exposes `PageTranslateAvailability(available)` so the app reads the same
  flag as the reader (Android `TranslationModelHandler.isAvailable`; noFirebase ⇒ hidden).

- [ ] **Step 1: Write failing tests**
  - `mergeTranslationStates_queueBeatsStored`, `_storedTranslatedShownForDownloaded`, `_notDownloaded_none`.
  - `ChapterTranslateDialogTest.firstTime_saysItDownloads_andShowsPair`, `missingModels_showsRows_translateDisabledUntilDone`, `noTarget_offersTranslationModels`, `confirm_enqueues_andMarksSeen`.
- [ ] **Step 2:** `./gradlew :mangaworld:shared:jvmTest` — FAIL. **Step 3:** Implement.
- [ ] **Step 4:** `./gradlew :mangaworld:shared:jvmTest :mangaworld:assembleNoFirebaseDebug :mangaworld:desktop:compileKotlinJvm` — PASS.
- [ ] **Step 5: Commit** `feat(mangaworld): Translate chapter from Details with first-time prompt and stored badge` + trailer

### Task 10: Page translation settings section

**Files:**
- Create: `kmpuiviews/src/commonMain/.../translation/TranslationSettingsSection.kt` (extension point)
- Modify: `kmpuiviews/feature/settings/src/commonMain/.../translationmodels/TranslationScreen.kt` (`MainList` items after the existing rows), `kmpuiviews/feature/translation/src/jvmMain/.../ui/DesktopTranslationScreen.kt` (item after "try")
- Modify: `mangaworld/pagetranslate/src/commonMain/.../models/ModelStore.kt` (`installed`, `delete`), `.../models/ModelManifest.kt` (row labels), `jvmAndroidMain/.../onnx/OnnxSessions.kt` (`evict(file)`), `.../stage/Stages.kt` (`StageFactory.release(files)` default no-op)
- Create: `mangaworld/shared/src/commonMain/.../translate/PageTranslationSettings.kt` (section + VM), Koin binding in both app modules
- Test: `mangaworld/pagetranslate/src/jvmTest/.../models/ModelStoreTest.kt`, `onnx/OnnxSessionsTest.kt`; `mangaworld/shared/src/jvmTest/.../translate/PageTranslationSettingsTest.kt` (VM + UI)

**Interfaces (Produces):**
```kotlin
/** App-provided sections at the end of the Translation models page, both platforms. */
fun interface TranslationSettingsSection { @Composable fun Content(modifier: Modifier) }
// ModelStore
data class ModelGroup(val id: String, val label: String, val files: List<ModelFile>)  // detector "Text finder", bubbles "Bubble finder",
//   japaneseReader "Japanese reader", paddleReader "Chinese and Latin reader", cleaner "Cleaner"
fun groups(): List<ModelGroup>
fun installed(group: ModelGroup): Boolean
fun download(group: ModelGroup): Flow<ModelDownload>
fun delete(group: ModelGroup)          // after StageFactory.release(group.files)
class PageTranslationSettingsViewModel(models: ModelStore, stages: StageFactory, cache: PageCache, queue: ChapterTranslateQueue?) : ViewModel()
data class PageTranslationSettingsState(val groups: List<GroupRow>, val cacheBytes: Long, val confirmingClear: Boolean, val chapterRunning: Boolean)
data class GroupRow(val group: ModelGroup, val bytes: Long, val licences: List<String>, val installed: Boolean, val progress: Float?)
```
- Section layout: `SectionLabel("Page translation")`; grouped rows (`groupShape`): each model
  group shows label, size (MB), licence(s), and Download (with progress) or Delete; Delete disabled
  with "In use" while `chapterRunning` (Controller call 16). Then "Translated pages · 142 MB" with
  supporting "Pages you translated while reading. Translated chapters stay with their downloads."
  and *Clear translated pages* (inline confirm, Controller call 17). No reader-pack or font rows.
- Phone: the section renders only inside the available branch (noFirebase shows the existing
  unavailable state only). Lazy items use `Modifier.animateItem()`.

- [ ] **Step 1: Write failing tests**
  - `ModelStoreTest.groups_coverManifest`, `delete_removesFiles_installedFalse`, `download_group_onlyItsFiles`.
  - `OnnxSessionsTest.evict_closesAndDropsSession_nextCallReopens` (fake environment as existing tests).
  - `PageTranslationSettingsTest.rows_showSizeAndLicence`, `delete_releasesStagesThenDeletes`, `delete_disabledWhileChapterRunning`, `clear_needsConfirm_thenEmptiesCacheOnly` (a chapter store in a temp folder survives), `cacheSize_shown`.
  - `TranslationScreen`/`DesktopTranslationScreen` UI: `extraSections_rendered` (fake section tag), in `:kmpuiviews:feature:settings` / `:kmpuiviews:feature:translation` jvmTest.
- [ ] **Step 2:** `./gradlew :mangaworld:pagetranslate:jvmTest :mangaworld:shared:jvmTest :kmpuiviews:feature:settings:jvmTest :kmpuiviews:feature:translation:jvmTest` — FAIL. **Step 3:** Implement.
- [ ] **Step 4:** Same — PASS, plus `:mangaworld:assembleNoFirebaseDebug :mangaworld:desktop:compileKotlinJvm`.
- [ ] **Step 5: Commit** `feat(settings): Page translation section with model rows and translated-pages cache` + trailer

### Task 11: Verification and hand checks

- [ ] **Step 1:** `./gradlew :mangaworld:pagetranslate:jvmTest :mangaworld:shared:jvmTest :kmpuiviews:jvmTest :kmpuiviews:feature:details:jvmTest :kmpuiviews:feature:settings:jvmTest :kmpuiviews:feature:translation:jvmTest :kmpuiviews:shell:jvmTest` — PASS.
- [ ] **Step 2:** `./gradlew :mangaworld:assembleNoFirebaseDebug :mangaworld:desktop:compileKotlinJvm` — BUILD SUCCESSFUL.
  `./gradlew :mangaworld:assembleFullDebug` too (the translator exists only there); don't stage
  `google-services.json`. If any module dependency changed: `CI=true ./gradlew ciModuleGraph`, commit `ci/module-graph.json`.
- [ ] **Step 3: Device check — ask the user first.** Samsung SM-A156U1 (`R5CX12GDWPZ`) unless the
  user picks another; full flavor, `assembleFullDebug` then `adb -s <serial> install` (Gradle
  install hits every device). Use a test title the agent saves for this, never the user's rows.
  Long-press a chapter ⇒ Translate ⇒ first-time prompt ⇒ download ring, then lemon ring
  "n / N", leave the app (notification keeps counting), return ⇒ "EN" badge. Open it ⇒ starts
  translated from disk; another chapter opens untranslated as before. Mobile data with a missing
  pack ⇒ "Waiting for Wi-Fi", resumes on Wi-Fi. Delete the download ⇒ `.translated/` gone
  (`adb shell ls`). Settings ⇒ Page translation rows, cache size, Clear. Downloads screen shows no
  lettered pages as extra pages (MediaStore + `.nomedia`).
- [ ] **Step 4: Desktop check — ask the user first** (needs a translation engine configured).
  `./gradlew :mangaworld:desktop:run`: right-click a chapter ⇒ both entries; "next 5" queues 5;
  toolbar pill + popover progress, cancel; badge on rows; open ⇒ translated; Settings ⇒ section;
  delete a model while idle; Clear translated pages. Window-only screenshots or leave them to the user.
- [ ] **Step 5: Commit** any fixes from Steps 1–4 (`fix(...): …` + trailer). No push.
