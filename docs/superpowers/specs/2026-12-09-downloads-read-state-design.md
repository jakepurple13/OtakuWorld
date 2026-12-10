# Read state on Downloaded Chapters (MangaWorld)

Date: 2026-12-09
Approved preview: https://claude.ai/artifact/XzK6AoNiEVBX64fe5WR2n7 (proposals: https://claude.ai/artifact/XoMueWDYL1whiHdzCv1GdZ)

## Why

The user reads downloaded manga from the Downloaded Chapters screen and can't tell which chapters
they have already read. Finishing a downloaded chapter already writes `ChapterWatched` through the
`.otaku.json` sidecar (`ReadViewModel.markDownloadedRead` → `DownloadReadMarker.onFinishedReading`),
but the screen never shows it.

## Goals

- Show read/unread per downloaded chapter, and unread count per manga, on the Downloaded Chapters
  screen (Android + desktop, shared `DownloadScreen.kt`).
- Filter the list: All / Unread / Read.
- Toggle read state by hand: swipe right on Android and desktop, plus a right-click menu on desktop.
- Read state is the same `ChapterWatched` row Details uses, so both screens always agree.

## Non-goals

- No change to when reading marks a chapter: only finishing it counts (end transition or moving to
  the next chapter), exactly as today. Opening or backing out early leaves it unread.
- No per-page progress, no "continue reading" button.
- No read state for downloads without a sidecar (made before PR #2751). No backfill.
- No persisted filter setting.

## Approaches considered

Four looks were mocked: A unread dot, B check + progress bar, C read shelf (read rows move to a
section), D faded pages. **User picked D**, plus filter chips and swipe-right toggle. Continue
button was offered and not picked.

## Design

### Look (style D)

- Each chapter row gets a leading first-page thumbnail (34×46 dp, rounded 5 dp), loaded like the
  manga row's existing thumbnail (`KamelImage` + `asyncPainterResource(sanitizePath(page.data))`,
  smallest page name in the chapter).
- Read chapter: thumbnail goes greyscale + darker (`ColorFilter.colorMatrix`, saturation 1→0,
  brightness ~0.6, `animateFloatAsState` 500 ms), an eye strip (16 dp, black 66 %, eye icon) slides
  up from the thumbnail bottom (`AnimatedVisibility(slideInVertically { it } + fadeIn)`, 200 ms
  delay), title color animates to onSurfaceVariant.
- Manga row: cover gets a corner badge with the unread count (primary container, bouncy scale spring,
  digits roll like the existing selection-bar odometer in `DownloadMotion.kt`); badge scales to 0 at 0
  unread. Subtitle becomes `Chapters Count N · M unread`.
- Returning from the reader after finishing: the finished chapter's row pulses once with a tertiary
  outline (~1.1 s).
- Old downloads (no sidecar in any chapter of that manga folder, or per chapter): no thumbnail
  greying, no badge, no unread count, plus one line "Downloaded before read tracking" above their
  chapters.

### Filter chips

- `FilterChip` row under the top bar: All (default) / Unread / Read, single choice, kept in
  `rememberSaveable` for the screen only.
- Unread: hides read chapters, and hides a manga entirely when it has none left. Read: the reverse.
  Untracked (no sidecar) chapters show only under All.
- Empty result shows a short message ("All caught up…" / "No read chapters yet.").
- Motion: manga rows already lazy items → `Modifier.animateItem()`; chapter rows inside are a
  `Column`, so wrap each in `AnimatedVisibility(expandVertically + fadeIn / shrinkVertically + fadeOut)`.
- Chips stay usable while selecting.

### Toggling by hand

- `SwipeToDismissBox` already has end-to-start = delete. Enable start-to-end: tertiary container
  background, eye / eye-off icon scaling 0.75→1 at threshold (mirrors the delete side), label
  "Mark read" / "Mark unread". `confirmValueChange` returns false (row springs back), then toggles.
- Disabled while selecting (same as delete). On an untracked chapter it doesn't toggle; a snackbar
  says it can't be tracked.
- Snackbar "Chapter N marked read/unread" with Undo.
- Desktop: right-click on a chapter row opens a context menu with "Mark as read" / "Mark as unread"
  and "Delete" (delete opens the existing confirm dialog). Android shows content only. Implement as
  an `expect`/`actual` composable in `mangaworld:shared` (pattern: `RowContextMenu` in
  `feature:settings`, desktop uses `ContextMenuArea`).
- Manual mark-read uses `stampReadTime = false` like Details' `markAs`; mark-unread uses
  `FavoritesRepository.removeWatched`. Incognito sources: `addWatched` already no-ops.

### Data

- `DownloadViewModel` reads each chapter folder's sidecar (`MangaDownloadManager.readSidecar`) once
  per folder list change, off Main, giving `chapterFolder → DownloadSidecar?`.
- Per distinct `itemUrl`, observe `FavoritesRepository.getChapters(itemUrl)` and combine into a
  read-URL set; a chapter is read when its sidecar `chapterUrl` is in it. Exposed as UI state the
  screen consumes (read set + sidecar map, or a per-folder `ReadState { Read, Unread, Untracked }`).
- Because it observes the DB, finishing a chapter in the reader updates the screen on return with
  no extra wiring.
- Toggle actions live on `DownloadViewModel` (`setRead(chapterFolder, read)`), using the sidecar to
  build `ChapterWatched(chapterUrl, chapterName, itemUrl)`.

## Constraints

- Shared code in `mangaworld/shared/commonMain`; desktop-only menu via `jvmMain` actual.
- Every lazy item uses `Modifier.animateItem()`.
- Must not break PR #2774 multi-select delete, dissolve, or odometer.
- Thumbnail decode per chapter row: only first page, only while expanded.

## Left to the builder

- Exact shape of the UI state type and where the combine lives.
- Whether the untracked note is per manga or per chapter group when a folder mixes both.
- Test coverage: ViewModel tests for read mapping, filter, toggle + undo (fakes in
  `kmpuiviews:testing`).
