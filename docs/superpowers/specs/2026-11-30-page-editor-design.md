# MangaWorld page editor

Approved mockup: `2026-11-30-page-editor-mockup.html` (published at
https://claude.ai/artifact/ETMWBoXQdhS2UBGFvZdNV7, version 2).

## Goal

From the MangaWorld reader (Android and desktop), pick a page, mark it up or crop it, then save it
to a folder the user picks or share it.

## Entry

- **Android:** press and hold a page. A tap keeps toggling the reader bars. Holding opens a bottom
  sheet with a page thumbnail, "Page N of M", the title and chapter, and three actions:
  **Edit & save**, **Share page**, **Save original**.
- **Desktop:** right-click a page opens a menu: **Edit page…** (`E`), **Save page as…**,
  **Copy image**. A pencil button in the reader top bar and the `E` key open the editor on the
  current page directly.
- Which page: Pager, Flip and Curl use the current page. List uses the page under the pointer for
  long-press/right-click, and the most visible page for the pencil and `E`. The most visible page
  is read from `LazyListState.layoutInfo` only at the moment of the click. **Performance is the
  top priority: nothing may track pages during scrolling for this feature.**

## Editor

- Full-screen over the reader. It opens growing from the pressed point (center for pencil/`E`)
  and closes the same way.
- Top bar: Close, title "Page N" with "K edits · W×H" (or "No edits"), Undo, Redo, Share, Save.
- Tools: **Crop, Pen, Marker, Eraser, Text, Arrow, Blur**. Pen is selected on open.
  - Crop: aspect presets Free, Page, 1:1, 4:5, 16:9; four corner handles plus drag-to-move;
    rule-of-thirds grid; live size readout in source pixels; Reset and Apply. Switching tool or
    pressing Save/Share applies the draft crop.
  - Pen / Marker / Arrow / Text: 7 colors (`#111111`, `#FFFFFF`, `#FF4D4F`, `#FFB020`,
    `#2ECC71`, `#3B82F6`, `#B56CFF`; default `#FF4D4F`), size 2–20 (default 6). Marker is 38%
    alpha and 4× width. Text places the typed text (default "NO WAY") where tapped.
  - Eraser erases marks only, never the page (4× width).
  - Blur pixelates a dragged rectangle (block size 14 source px).
  - Undo/redo cover every step, crop included.
- Layout: compact width puts tools along the bottom with an options strip above; wider windows
  put tools in a left rail and options in a right panel.
- Desktop editor keys: `C P M X T A B` pick tools, `⌘Z`/`Ctrl+Z` undo, `⇧⌘Z` redo, `⌘S` save,
  `Enter` applies crop, `Esc` closes.
- Closing with edits asks "Discard edits?" (Keep editing / Discard). Edits are never kept after
  close: no drafts.

## Save

- Save opens a short sheet (dialog on wide windows): preview, size, format PNG / JPEG / WebP with
  a size estimate, then **Choose location…**.
- That opens the system save dialog through FileKit `rememberFileSaverLauncher`, the same way the
  backup flow does (`BackupWizardScreen.kt`): SAF picker on Android, native dialog on desktop. The
  user picks the folder every time.
- Suggested name: title, chapter and page, e.g. `Hollow-Lantern_c112_p14`, plus `_edit` when
  edited; extension from the format.
- After writing, the editor closes and a banner says "Saved <file name>".
- **Save original** skips the editor and goes straight to the format sheet.

## Share

- Android: system share sheet with the encoded PNG.
- Desktop: **Copy image** to the clipboard (banner "Copied page N").
