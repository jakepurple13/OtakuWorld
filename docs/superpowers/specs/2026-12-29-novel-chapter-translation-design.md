# NovelWorld chapter translation

Date: 2026-12-29 · Status: approved 2026-12-29

Mockup: `docs/mockups/novel-translation.html` (https://claude.ai/artifact/NM7CVacBEMoBy5KCQjK9NJ).
It shows every screen, state and animation. Where this document and the mockup differ, this document wins.

Items marked **(call)** were chosen by Claude, not by the user.

## Why

MangaWorld can translate the pages you read. The user wants the same for NovelWorld: open a chapter in a
language you don't read, tap 文A, and read it.

## Goals

1. Translate the open chapter in the reader with one tap, and go back with one tap.
2. Feel like MangaWorld: the same 文A button, tap and hold, lemon colour, language picker and setup sheet.
3. Keep the reader's place. Text being read never jumps when a translation arrives or is turned on or off.
4. Have the next chapter ready before the reader gets there.

## Non-goals and anti-goals

- No translating from the Details page. The user ruled it out. Details only shows a badge.
- No new translator, engine picker or model. The app's existing translator is used.
- No translation on `noFirebase` Android or iOS. 文A is hidden there.
- No change to what MangaWorld does. Its translation must behave exactly as before.
- No customizable bar for the novel reader.

## User decisions

1. The translation replaces the original by default. "Both languages" is an option.
2. 文A sits in the reader's bottom bar.
3. No Translate action on Details.
4. Build approach A (below).

## Approaches considered

- **A. Novel translator that shares the generic parts (chosen).** New paragraph code in `novelworld:shared`.
  The parts of MangaWorld's translation that aren't about images move to the `kmpuiviews` modules. Cost:
  MangaWorld files are edited, mostly moves, so its translation needs a retest.
- **B. Novel translator with nothing shared.** Safest for MangaWorld, but leaves two copies of the picker, pack
  download and language memory.
- **C. One engine for both apps.** Rewrites working MangaWorld code, for little shared behaviour.

## Reader behaviour

### Turning it on

- **Bar.** A fourth item, 文A "Translate", after Chapters. Filled lemon while translation is on.
- **Tap, first time for a title** (no saved entry at all, as in MangaWorld): the setup sheet opens. A title whose
  "Remember" was turned off still has an entry, so the sheet doesn't come back.
  - From, prefilled with Auto-detect and the language found, e.g. "Auto-detect · Japanese found".
  - To, prefilled with the default from Settings › Translation.
  - The language packs still to download, with sizes when known.
  - Start. Closing the sheet saves nothing.
- **Tap after that:** translation turns on at once.
- **On or off is remembered per title**, as in MangaWorld (call). It stays on across chapters.
- **Desktop without a set-up engine:** the sheet says "No translator set up", with a button to Translation models.
- **Desktop shortcut:** `T` toggles, `Shift+T` opens the options.

### Translating

- Unit: one text block (`Paragraph`, `Heading`, `Quote`, `ListItem`). A plain-text chapter is split on line breaks
  into paragraphs. Images, dividers and `Preformatted` blocks are left as they are (call).
- Blocks without letters, such as "***" or "…", are kept without a translator call (call).
- Order: from the first visible block to the end, then the blocks above it.
- Blocks run one at a time. Each finished block shows at once, so reading can start right away.
- Auto-detect runs once per chapter, on a sample of its text of up to about 1,000 characters (call).
- A block longer than about 2,000 characters is split at sentence ends and joined again (call).
- Tapping 文A off stops the work. Finished blocks are kept, so turning it on again continues.
- Changing chapter cancels the old chapter's work and keeps what was finished.
- The chapter title in the top bar is translated too. The chapter drawer keeps original names (call).

### Showing it

- **Translation** (default): the translation takes the original's place.
- **Both languages:** the original stays under each translation, smaller and dimmer.
- **Side by side:** original left, translation right, one row per block. Offered only when the reader is at least
  840 dp wide. Below that width it falls back to Both. Hovering a row highlights the pair.
- **Formatting (call).** Block type, list markers and indents stay. A block that is entirely bold or italic keeps that
  style. Styling and links on part of a block are dropped in the translation. The original keeps them.
- **Scroll position.** The first visible block keeps its place on screen whenever blocks above it change height, on
  toggle, on arrival, and when the display option changes.
- **End of chapter.** The existing "reached the end" detection must not fire because a layout got shorter while
  translation was changing it. It counts only once the layout has settled, as today.

### Status chip

A chip just above the bottom bar, or at the bottom edge while the bars are hidden. It sits there, not at the top
as in MangaWorld, so it doesn't cover the first lines (call).

| State | Chip |
|---|---|
| Pack downloading | "Downloading Japanese pack", with a bar when the size is known |
| Translating | "Translating 7 of 42", with a bar |
| Finished | "Translated", or "Translated · next chapter ready". Hides after 3 s |
| Some blocks failed | "2 paragraphs were not translated", Retry |
| Pack didn't download | MangaWorld's message, including the Wi-Fi note, with Retry |
| Already in the target language | "This chapter is already in English". 文A turns off for this chapter only |
| Language not recognised | "Couldn't tell the language", with "Pick" opening the options |

ML Kit waits for Wi-Fi without saying so. If no Wi-Fi is connected when a pack is needed, the chip says "Japanese
pack is waiting for Wi-Fi" with Cancel. If that can't be known on a platform, the existing 3-minute timeout message
is enough (call).

### Failures

- One failed block keeps its original text with "Couldn't translate · Retry" under it. The rest carries on.
- Three failures in a row, or a translator that is unavailable, stop the run with one chip and one Retry (call).
- A failure never replaces text with an error and never shows the original as if it were translated.

### Hold 文A: options

A popover that grows from the button, opening upward from the bottom bar:

- From ⇄ To, with the same lists as MangaWorld: search, recent, "pack needed".
- Show: Translation / Both, plus Side by side when wide enough.
- Translate the next chapter (switch).
- Remember for this title (switch).
- Retranslate chapter: "Edits in it are lost".

Changes apply at once. Picking languages never turns translation on. Show and next-chapter are the app-wide settings,
the same ones the Settings page shows (call).

### Hold a paragraph

Only while translation is on, on a translated block. Hold on phone, or right-click on desktop. It opens a sheet
(a dialog on desktop) with the original and the translation, and three actions:

- **Copy:** the translation. The original has its own copy button (call).
- **Edit:** change the translation. Edits are saved with the chapter.
- **Retranslate:** that block only. Drops its edit.

A tap still shows or hides the bars, and links still open.

### Next chapter

With the switch on (default), once the open chapter has finished, the next chapter is loaded and translated in the
background. One chapter ahead only. It waits while the open chapter has work, stops when the reader closes, and fails
silently: the chapter is then translated when opened. It never marks a chapter as read.

### Chapter recap

The existing AI recap keeps using the original text. It is not translated (call).

## Saved translations

- Finished blocks are saved on the device, so a chapter opens translated without waiting or network.
- One file per chapter and target language, in the app's data folder, not in backups or sync (call). On Android
  that takes either a no-backup folder or an exclusion in both `backup_rules.xml` and `data_extraction_rules.xml`,
  phone-to-phone transfer included. `allowBackup` is on, and going over the 25 MB limit stops the whole app's backup.
- Each block is stored with a hash of its original text. If the source changes a paragraph, only that one is
  translated again.
- **When From changes**, or auto-detect finds another language than last time, unedited blocks are out of date and are
  translated again. Edited blocks are kept. Auto-detect finding the same language as an explicit pick changes
  nothing (call).
- What is saved: title link, chapter link, source, target, block translations, edits, and whether it is complete.
- Limit: 100 MB, oldest used chapters removed first (call). The open chapter is never removed.
- Changing the translator engine doesn't discard saved text. Retranslate chapter does.
- Incognito sources: translations, the title's languages, and its on/off state are kept in memory only, matching how
  reading isn't recorded there. The setup sheet returns the next time such a title is opened (call).

## Settings and Details

- **Settings › Translation** gains a "Novel reader" section, for NovelWorld only: Show, Translate the next chapter, and
  Saved translations with count, size and Clear, which asks first. MangaWorld's and AnimeWorld's pages don't change.
  `TranslationHubOptions` holds only a flag and links today, so it needs a way for an app to add a section.
- **Details** chapter rows show the existing lemon language badge when a complete translation is saved in the title's
  current target language. The badge means "opens translated" (call).
  - Today one flag, `canTranslate`, turns on the badge, the selection bar's Translate, and the desktop right-click
    entries. "Show the badge" has to be separated from "can translate", so NovelWorld gets only the badge.

## What moves out of MangaWorld

Moves keep names and behaviour. MangaWorld uses the moved versions.

| Part | From | To |
|---|---|---|
| `LanguagePacks`, `TranslatorPack`, `TranslatorPackUnavailable`, `NoLanguagePacks`, `packLanguageName`, timeout message | `mangaworld:pagetranslate` | core `kmpuiviews` |
| `MlKitLanguagePacks` | `mangaworld` | `UIViews` |
| `BergamotLanguagePacks` | `mangaworld:desktop` | `kmpuiviews:feature:translation` (`jvmMain`) |
| Per-title languages and recent targets (`TitlePrefs`) | `mangaworld:pagetranslate` | core `kmpuiviews`, without the lettering style |
| 文A icon button, hold gesture, popover frame, From/To row and lists, setup sheet parts | `mangaworld:shared` | `kmpuiviews:designsystem` |

- MangaWorld's From list comes from its page readers. NovelWorld's comes from the translator's languages. The shared
  list takes its rows from the caller.
- `TitlePrefs` uses internal platform file helpers (`CacheFileOps`), and the timeout message is internal. Both need to
  move or be made visible.
- `TitleTranslation` contains the manga-only `LetterStyle`, so this part is a small redesign, not a plain move.
  MangaWorld's saved `titles.json` must still load, lettering style included. The style may stay in a manga-side
  file or field, as long as existing users lose nothing.
- Already shared and reused as is: `TranslationHandler`, `TranslateLemon`, the chapter badge, `TranslationHubOptions`.

## New in `novelworld:shared`

- A chapter translator: blocks in, one state per block out, with the order, retry and cancel rules above. No UI.
- A saved-translations store.
- A reader controller owned by `ReadViewModel`, which stays the one place that knows the current chapter.
- Reader UI: bar item, chip, options, paragraph sheet and the three display modes.

Availability per platform: Android uses `TranslationModelHandler.isAvailable`, desktop is always shown, and iOS uses
`platformFeatures.translation`, which is false.

## Constraints

- Chapters can have thousands of blocks, laid out 1,000 at a time in a scrolling `Column`. One block changing must not
  recompose the rest, and blocks beyond the shown limit are translated only once shown or once the rest is done.
- `ReaderPage` compares by identity on purpose. Translation state must not force new `ReaderPage` objects per block.
- ML Kit handles one language pair at a time, behind a lock that is per `TranslationHandler`, and Koin makes a new
  handler for each use. The open and the next chapter share one handler, and next-chapter work must not hold up the
  open chapter.
- With Ollama or a custom server, chapter text leaves the device. The setup sheet says so, as in MangaWorld.
- Feature modules never depend on each other. R classes are non-transitive.
- Motion follows the mockup's table, and reduced motion turns it off.

## Testing

- Chapter translator with a fake `TranslationHandler`: order, resume, cancel, one failure, three in a row, same
  language, unknown language, next chapter.
- Store: reload, changed paragraph, changed source language, edits, trimming, damaged file, incognito.
- Details: NovelWorld shows the badge and no Translate action. MangaWorld shows both, as before.
- Formatting rules, block splitting, and plain-text splitting.
- Compose tests: scroll position on toggle and on arrival, hold against tap, links still open, end-of-chapter
  detection while translating.
- MangaWorld's existing translation tests pass after the moves, plus one that loads an old `titles.json`.
- By hand, after asking the user first: Android `full` on a phone, NovelWorld desktop, and a short MangaWorld check.

## Left to the builder

- Exact class names, file layout and where the two new settings are stored.
- Whether the moves are one pull request before the novel work, which is preferred, or part of it.
- Wording not quoted here.
