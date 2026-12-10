# Read State on Downloaded Chapters Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Show read/unread per downloaded chapter (faded page thumbnails, unread badge), add All/Unread/Read filter chips, swipe-right read toggle, and a desktop right-click menu on MangaWorld's Downloaded Chapters screen.

**Architecture:** Pure read-state + filter logic in a new `DownloadReadState.kt` (unit tested, like `DownloadSelection.kt`). `DownloadViewModel` reads each chapter folder's `.otaku.json` sidecar and combines `FavoritesRepository.getChapters(itemUrl)` flows into a `chapterFolder → ChapterReadState` map, so reader-side marking shows up live. `DownloadScreen.kt` renders it.

**Tech Stack:** Kotlin Multiplatform, Compose Multiplatform (Material 3 expressive), Koin, Room (`ChapterWatched`), Kamel.

**Spec:** `docs/superpowers/specs/2026-12-09-downloads-read-state-design.md`

## Global Constraints

- All code in `mangaworld/shared` (`commonMain`, `jvmMain`/`androidMain`/`iosMain` actuals only for the context menu).
- Only finishing a chapter marks it read; do not touch `ReadViewModel` marking.
- Manual mark-read: `addWatched(cw, stampReadTime = false)`; mark-unread: `removeWatched(cw)`.
- Every lazy item keeps `Modifier.animateItem()`.
- Don't break PR #2774: selection, `dissolve`, `OdometerNumber`, swipe-left delete.
- Untracked (no sidecar) chapters: no read look, shown only under All, cannot be toggled.
- Copy (exact): subtitle `Chapters Count N · M unread`; untracked note `Downloaded before read tracking`; swipe labels `Mark read` / `Mark unread`; context menu `Mark as read` / `Mark as unread` / `Delete`; snackbar `Chapter name marked read` / `… marked unread` with action `Undo`; untracked snackbar `This download has no read tracking. Re-download to track it.`; empty filter text `All caught up. Every downloaded chapter is read.` (Unread) / `No read chapters yet.` (Read).
- Run tests: `./gradlew :mangaworld:shared:jvmTest`.

## Review Focus

1. Manga folder mixing tracked and untracked chapters → tracked ones show state and count; untracked ones show only under All; note shows only if any are untracked. (Task 1 test `mixed folder counts only tracked`.)
2. Two chapter folders whose sidecars share a `chapterUrl` (re-download) → both show the same state. (Task 1 test `duplicate chapter url shares state`.)
3. Incognito source toggled by hand → `addWatched` silently no-ops; UI must not claim it was marked. (Task 4: `setRead` returns `false`, snackbar shows untracked text.)
4. Unread filter while selecting, then a chapter becomes read → it leaves the list and its selection is dropped (existing `keepOnly` runs on filtered map). (Task 3 step.)
5. Folder deleted while its sidecar read is in flight → no crash; state just drops it. (Task 2: sidecar reads `runCatching`.)

---

### Task 1: Read-state and filter logic

**Files:**
- Create: `mangaworld/shared/src/commonMain/kotlin/com/programmersbox/manga/shared/downloads/DownloadReadState.kt`
- Test: `mangaworld/shared/src/jvmTest/kotlin/com/programmersbox/manga/shared/downloads/DownloadReadStateTest.kt`

**Interfaces:**
- Produces:
  - `internal enum class ChapterReadState { Read, Unread, Untracked }`
  - `internal enum class DownloadFilter { All, Unread, Read }`
  - `internal fun readStates(sidecars: Map<String, DownloadSidecar?>, readUrls: Set<String>): Map<String, ChapterReadState>` — key = chapter folder; null sidecar → `Untracked`.
  - `internal fun DownloadFilter.keeps(state: ChapterReadState?): Boolean` — All keeps everything (incl. null); Unread keeps `Unread`; Read keeps `Read`.
  - `internal fun Map<String, Map<String, List<DownloadedChapters>>>.filteredBy(filter: DownloadFilter, states: Map<String, ChapterReadState>): Map<String, Map<String, List<DownloadedChapters>>>` — drops chapters not kept, then manga with none left; order kept.
  - `internal fun unreadCount(chapterFolders: Collection<String>, states: Map<String, ChapterReadState>): Int`
  - `internal fun hasUntracked(chapterFolders: Collection<String>, states: Map<String, ChapterReadState>): Boolean` — true for folders mapped to `Untracked`.

- [ ] **Step 1: Write failing tests** (sidecar helper: `DownloadSidecar(chapterUrl = url, chapterName = url, itemUrl = "item", source = "src")`)

```kotlin
@Test fun `sidecar url in read set is Read`() =
    assertEquals(mapOf("a/1" to Read, "a/2" to Unread, "a/3" to Untracked),
        readStates(mapOf("a/1" to sc("u1"), "a/2" to sc("u2"), "a/3" to null), setOf("u1")))
@Test fun `duplicate chapter url shares state`() =
    assertEquals(mapOf("a/1" to Read, "a/1b" to Read), readStates(mapOf("a/1" to sc("u1"), "a/1b" to sc("u1")), setOf("u1")))
@Test fun `filter keeps`() {
    assertTrue(DownloadFilter.All.keeps(Untracked)); assertTrue(DownloadFilter.All.keeps(null))
    assertFalse(DownloadFilter.Unread.keeps(Untracked)); assertFalse(DownloadFilter.Read.keeps(Unread))
}
@Test fun `unread filter drops fully read manga`() // downloaded = {"a": a/1 Read, a/2 Unread; "b": b/1 Read} → {"a": {a/2}}
@Test fun `all filter returns input unchanged`()
@Test fun `mixed folder counts only tracked`() // a/1 Unread, a/2 Untracked, a/3 Read → unreadCount 1, hasUntracked true
```

- [ ] **Step 2:** `./gradlew :mangaworld:shared:jvmTest --tests "*DownloadReadStateTest"` → FAIL (unresolved references).
- [ ] **Step 3:** Implement the functions above in `DownloadReadState.kt`.
- [ ] **Step 4:** Same command → PASS.
- [ ] **Step 5:** Commit `feat(downloads): read-state and filter logic`.

### Task 2: ViewModel read state

**Files:**
- Modify: `mangaworld/shared/src/commonMain/kotlin/com/programmersbox/manga/shared/downloads/DownloadViewModel.kt`

**Interfaces:**
- Consumes: Task 1 `readStates`; `MangaDownloadManager.readSidecar(chapterFolder: String): DownloadSidecar?`; `FavoritesRepository.getChapters(url)` (Flow<List<ChapterWatched>>).
- Produces:
  - constructor gains `private val favoritesRepository: FavoritesRepository` (Koin `viewModelOf(::DownloadViewModel)` in `MangaModule.kt:36` resolves it; no module change expected — confirm it compiles).
  - `val sidecars: StateFlow<Map<String, DownloadSidecar?>>` — from `fileList`, one `readSidecar` per chapter folder key (folder = `pages.first().chapterFolder`, the full path the reader uses), on `Dispatchers.IO`, each wrapped in `runCatching { … }.getOrNull()`; cache by folder so a refresh only reads new folders.
  - `val readStates: StateFlow<Map<String, ChapterReadState>>` — `sidecars.flatMapLatest` → distinct non-null `itemUrl`s → `combine(getChapters(itemUrl)…)` → url set → `readStates(...)`. Empty itemUrls → `flowOf(emptySet())`. `stateIn(WhileSubscribed(5_000), emptyMap())`.

  Key note: `fileList` inner keys are `chapterFolder` from `DownloadedChapters.chapterFolder`; use the same string as the state map key so the screen can look up by `chapterFolder` (the key already used by `DownloadSelection`).

- [ ] **Step 1:** Add constructor param, `sidecars`, `readStates` as above.
- [ ] **Step 2:** `./gradlew :mangaworld:shared:compileKotlinJvm :mangaworld:shared:jvmTest` → BUILD SUCCESSFUL, tests pass.
- [ ] **Step 3:** Commit `feat(downloads): observe read state for downloaded chapters`.

(No VM unit test: `DownloadedMediaHandler` and `MangaDownloadManager` are `expect` classes with no fakes; logic is covered by Task 1, wiring by the device check in Task 6.)

### Task 3: Faded-pages look, badge, filter chips

**Files:**
- Modify: `mangaworld/shared/src/commonMain/kotlin/com/programmersbox/manga/shared/downloads/DownloadScreen.kt` (`DownloadViewer` list ~:376-437, `ChapterItem` :542-728)

**Interfaces:**
- Consumes: `viewModel.readStates`, Task 1 `DownloadFilter`, `filteredBy`, `unreadCount`, `hasUntracked`, existing `OdometerNumber(value, style, color, modifier)`.
- Produces: `ChapterItem` gains `readStates: Map<String, ChapterReadState>` and `onSetRead: (chapterFolder: String, read: Boolean) -> Unit` params (the latter used in Task 4/5).

- [ ] **Step 1: Filter chips.** `var filter by rememberSaveable { mutableStateOf(DownloadFilter.All) }` in `DownloadViewer`. Add `item(key = "filter-chips")` (with `Modifier.animateItem()`) above downloaded manga when `fileList` non-empty: a `Row` of three `FilterChip`s (labels `All`, `Unread`, `Read`, check leading icon when selected). Use `fileList.filteredBy(filter, readStates)` only to decide which manga keys are listed; pass each listed manga's **unfiltered** entry from `fileList` to `ChapterItem` (plus `filter`), so chapter rows can animate out in Step 2. Selection pruning: run existing `keepOnly` against the filtered map so hidden chapters drop out of the selection. If filtered map is empty but `fileList` isn't, show an item with the empty filter text (Global Constraints copy).
- [ ] **Step 2: Chapter rows filter motion.** In `ChapterItem`, iterate the full `file.value` and wrap each chapter's `SwipeToDismissBox` in `AnimatedVisibility(visible = filter.keeps(readStates[chapterFolder]), enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut())` — pass `filter` in so rows animate out instead of vanishing. (Manga-level removal is handled by `filteredBy` + `animateItem`.)
- [ ] **Step 3: Chapter thumbnail + read look.** `leadingContent` (when not selecting; keep the checkbox when selecting, thumbnail after it) = 34×46 dp `KamelImage` of `chapter.minByOrNull { it.name }`, `RoundedCornerShape(5.dp)`. `val readness by animateFloatAsState(if (state == Read) 1f else 0f, tween(500))` → `colorFilter = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(1 - readness) }` combined with brightness scale `1 - 0.4f * readness`. Eye strip: `AnimatedVisibility(state == Read, enter = slideInVertically(tween(300, delayMillis = 200)) { it } + fadeIn(), exit = slideOutVertically { it } + fadeOut())`, 16 dp tall, `Color.Black.copy(alpha = .66f)`, `Icons.Default.Visibility` 12 dp white, aligned bottom. Title color `animateColorAsState(if read onSurfaceVariant else Unspecified)`.
- [ ] **Step 4: Manga row.** Subtitle `Chapters Count N · M unread` when the folder has any tracked chapter, else today's `Chapters Count N`. Cover thumbnail wrapped in a `Box`; badge at `TopEnd` offset (6.dp, (-4).dp): `primaryContainer` pill, `OdometerNumber(unread, labelSmall)`, scale `animateFloatAsState(if (unread > 0) 1f else 0f, spring(dampingRatio = Spring.DampingRatioMediumBouncy))`. When `hasUntracked`, show `Downloaded before read tracking` (`labelSmall`, onSurfaceVariant) above the chapters when expanded.
- [ ] **Step 5: Return pulse.** Remember previous state per chapter; when it flips `Unread → Read` while composed, run a one-shot `Animatable(0f→1f→0f)` over 1100 ms drawing a 2 dp `tertiary` border on the row (`Modifier.border` with animated alpha). Skip on first composition.
- [ ] **Step 6:** `./gradlew :mangaworld:shared:compileKotlinJvm :mangaworld:assembleNoFirebaseDebug` → BUILD SUCCESSFUL.
- [ ] **Step 7:** Commit `feat(downloads): show read state, unread badge and filter chips`.

### Task 4: Manual toggle in the ViewModel

**Files:**
- Modify: `mangaworld/shared/src/commonMain/kotlin/com/programmersbox/manga/shared/downloads/DownloadViewModel.kt`
- Modify: `mangaworld/shared/src/commonMain/kotlin/com/programmersbox/manga/shared/downloads/DownloadReadState.kt`
- Test: `DownloadReadStateTest.kt`

**Interfaces:**
- Produces:
  - `internal fun DownloadSidecar.toChapterWatched(): ChapterWatched` = `ChapterWatched(url = chapterUrl, name = chapterName, favoriteUrl = itemUrl)` (in `DownloadReadState.kt`).
  - `suspend fun DownloadViewModel.setRead(chapterFolder: String, read: Boolean): Boolean` — returns `false` (no write) when the folder has no sidecar or `favoritesRepository.isIncognito(sidecar.source)`; else `addWatched(cw, stampReadTime = false)` or `removeWatched(cw)` and returns `true`. The screen launches it in its own scope so it can show the snackbar from the result; Undo calls it again with `!read`.

- [ ] **Step 1:** Test `toChapterWatched maps fields` (url/name/favoriteUrl). Run → FAIL.
- [ ] **Step 2:** Implement mapper + `setRead`. Run tests → PASS.
- [ ] **Step 3:** Commit `feat(downloads): toggle chapter read state`.

### Task 5: Swipe right + snackbar + desktop context menu

**Files:**
- Modify: `DownloadScreen.kt` (`SwipeToDismissBox` :637-724, `OtakuScaffold` `snackbarHost`)
- Create: `mangaworld/shared/src/commonMain/kotlin/com/programmersbox/manga/shared/downloads/DownloadChapterMenu.kt`
- Create: `mangaworld/shared/src/jvmMain/kotlin/com/programmersbox/manga/shared/downloads/DownloadChapterMenu.jvm.kt`
- Create: `mangaworld/shared/src/androidMain/kotlin/com/programmersbox/manga/shared/downloads/DownloadChapterMenu.android.kt`
- Create: `mangaworld/shared/src/iosMain/kotlin/com/programmersbox/manga/shared/downloads/DownloadChapterMenu.ios.kt`

**Interfaces:**
- Consumes: Task 4 `setRead`; Task 3 `onSetRead` param.
- Produces: `@Composable internal expect fun DownloadChapterMenu(read: Boolean?, onToggleRead: () -> Unit, onDelete: () -> Unit, content: @Composable () -> Unit)` — `read == null` (untracked) omits the read item. JVM actual: `ContextMenuArea` with `ContextMenuItem("Mark as unread"/"Mark as read", onToggleRead)` and `ContextMenuItem("Delete", onDelete)` (pattern: `RowContextMenu.jvm.kt`). Android/iOS: `content()`.

- [ ] **Step 1: Snackbar.** `val snackbarHostState = remember { SnackbarHostState() }`, pass `snackbarHost = { SnackbarHost(snackbarHostState) }` to `OtakuScaffold`. Helper in `DownloadViewer`: `onSetRead(folder, read)` launches `viewModel.setRead`; if `true` show `"${chapterName} marked read|unread"` with `actionLabel = "Undo"` → on `ActionPerformed` call `setRead(folder, !read)`; if `false` show the untracked text, no action.
- [ ] **Step 2: Swipe right.** `enableDismissFromStartToEnd = !selecting`. `confirmValueChange`: `StartToEnd` → `onSetRead(chapterFolder, state != Read)`; still return `false`. Background: `StartToEnd` → `tertiaryContainer` color, `Alignment.CenterStart`, `Row` of `Icons.Default.Visibility`/`VisibilityOff` (same 0.75→1 scale as delete) + `Mark read`/`Mark unread` text. Untracked: still swipeable; result `false` shows the untracked snackbar.
- [ ] **Step 3: Context menu.** Wrap the chapter `ListItem` in `DownloadChapterMenu(read = state?.takeIf { it != Untracked }?.let { it == Read }, onToggleRead = { onSetRead(folder, state != Read) }, onDelete = { showPopup = true })`. Disabled (just content) while selecting.
- [ ] **Step 4:** `./gradlew :mangaworld:shared:compileKotlinJvm :mangaworld:assembleNoFirebaseDebug :mangaworld:shared:jvmTest` → all succeed. If iOS targets are enabled locally, also `:mangaworld:shared:compileKotlinIosSimulatorArm64`.
- [ ] **Step 5:** Commit `feat(downloads): swipe and right-click to toggle read`.

### Task 6: Device and desktop check

- [ ] **Step 1:** Install `noFirebaseDebug` on one device (`./gradlew :mangaworld:assembleNoFirebaseDebug`, then `adb -s <serial> install -r …`). Use only chapters the agent downloads for this test.
- [ ] **Step 2:** Download 3 chapters of one title. Verify: all unread, badge 3. Open one, back out early → still unread. Open one, finish it → greyed + eye strip + pulse, badge 2. Swipe right on it → unread, Undo → read. Unread chip → the read one animates out. Swipe left still deletes with the dialog. Long-press selection still works and swipes are off.
- [ ] **Step 3:** Open that title in Details → same chapters marked read.
- [ ] **Step 4:** Desktop `./gradlew :mangaworld:desktop:run`: right-click chapter → menu toggles read; Delete opens the confirm dialog. (If desktop can't be driven, leave to the user and say so.)
- [ ] **Step 5:** Clean up the test downloads.
