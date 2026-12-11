# Your own readers (manga page translation, plan 4) — design

Date: 2026-12-11. Status: approved in conversation (mockup), awaiting doc approval.
Parent spec: `docs/superpowers/specs/2026-12-07-manga-page-translation-design.md` (its "Phase 2: reader
packs" section is replaced by this doc).
Mockup (approved): https://claude.ai/artifact/4YR6MmRn8cMDadFWQ5wCHc

## Intent

Page translation reads only the built-in scripts today: Japanese (CharSpot) and the Paddle built-in
reader (Chinese, English, 46 Latin-script languages). Raws in Korean, Cyrillic, Arabic, Devanagari,
Thai and other scripts can't be read.

The user does **not** want to maintain a list of reader models. Users bring their own: any PP-OCR
text reader (an `.onnx` recognition model plus its dictionary), added from a link or from files.
If someone finds a better reader, they update or replace theirs. What readers exist is left to the
user.

## Goals

- Add a reader from a link (Hugging Face folder or file link, or any direct link) or from files on
  the device / disk. Android and desktop.
- Check a reader before saving it, so a wrong dictionary or wrong model type is caught at add time,
  not as gibberish in the reader.
- The user says which languages a reader reads (guessed from the file name, editable).
- Titles in those languages use that reader automatically; the reader's From list shows them.
- Manage readers: rename, edit languages, check for update (link readers), replace files, delete.

## Non-goals

- No curated or shipped list of readers, no default source repo, no browsing a repo.
- No font packs. Lettering uses the system font (`FontFamily.Default`), which covers these scripts
  on Android and desktop.
- No new text finder. The existing finder runs unchanged; it may miss some scripts.
- Auto-detect does not use user readers (it can't know the script before reading).
- Right-to-left lettering for Arabic/Hebrew *targets* is out of scope (that is about the To side).
- Hosting our own converted models: not needed now.

## Anti-goals

- A reader that silently produces gibberish. The checks exist to stop this.
- Downloading or replacing anything without the user asking.
- Losing a working reader because an update failed its checks: the old files stay until the new
  ones pass.

## Decisions (user)

- Sources: **A. from a link** and **B. from files**. No list, no default repo (2026-12-11).
- Mockup flows approved as shown: add from link, add from files (with the wrong-dictionary case),
  use in reader, update/replace/delete, desktop dialog (2026-12-11).

## Approaches considered

1. **Curated community repo, pinned by hash** (the old "C" with a default repo): easy discovery, but
   it is a list someone maintains. Rejected by the user.
2. **We convert and host our own packs** (parent spec): stable, but hosting work and still a list.
   Rejected.
3. **User brings any reader, from a link or files, checked on add** (chosen). No list; flexible;
   the cost is that the user has to find readers, and the app must validate harder.

## Design

### What a reader is

- A PP-OCR CTC recognition model in ONNX (PP-OCRv5-style: one image input, output
  `[batch, steps, classes]`).
- A dictionary: `.txt` (one character per line, PaddleOCR's format) or `.json` (array of strings,
  the built-in format). Classes = blank + dictionary + space, matching `PaddleReader.decode`.
- Metadata saved by the app: id, name, languages (BCP-47 primary subtags), source (link URL or
  "files"), file names, sizes, sha256 of each file at add time, added/updated time, and for link
  readers the response validators used for update checks (ETag / Last-Modified / size).
- Line detection uses the existing built-in Paddle text-line detector (`paddle_v6_small_det.onnx`);
  a user reader replaces only the recognizer. So a user reader needs the Paddle built-in group
  downloaded (the first-time prompt handles it like today).

### Adding from a link

1. Paste a link. Hugging Face folder links (`/tree/<rev>/<path>`) are listed with the HF API; file
   links (`/blob/` or `/resolve/`) and other direct links download that one file.
2. Folder: list `.onnx` files and dictionaries (`.txt`, `.json`) with sizes. Pre-pick a dictionary
   that sits next to the model or shares its name stem. The user picks one model and one
   dictionary.
3. Link to a single `.onnx`: ask for the dictionary next (another link, or a file).
4. Download both through the existing download path (`ModelStore`-style streaming with byte
   progress, cancel, partial files cleaned up) into a per-reader folder under the models dir.
5. Checks, then languages, then save.

### Adding from files

Pick the `.onnx`, then the dictionary (FileKit picker on both platforms; desktop dialog also accepts
drag-and-drop of both). Files are **copied** into the app's models dir (originals untouched), with
progress. Then checks, languages, save.

### Checks (in order, each shown as a row that ticks or fails)

1. **Model opens:** ONNX session loads; one image input; output rank 3. Fail -> "This isn't a text
   reader the app can use."
2. **Dictionary matches the model:** output class count == dictionary size + 2 (blank + space), or
   dictionary size + 1 when the dictionary already ends with a space entry. Fail names both counts
   and offers "Pick another dictionary".
3. **Reads sample text:** render a short line from the dictionary's characters with the system font
   (the letterer's renderer), run the reader on it, and pass when the read text matches closely
   (builder picks the threshold; e.g. edit distance ≤ 25%). Fail -> keep the reader only if the
   user taps "Save anyway" (my call: some readers are fine on real pages and weak on synthetic
   lines).

### Languages

- Guessed from the file name and folder (e.g. `korean`, `ko`, `cyrillic`, `arabic`, `devanagari`,
  `th`, `greek`, `ta`, `te`, `latin`) via a small keyword table; Cyrillic guesses Russian,
  Ukrainian, Bulgarian. No guess -> empty, user must add one before Save.
- Editable chips with an "Add language" picker (full language list, see Calls below).
- If a language is already covered by another user reader, the newest added wins and the older
  reader's chip shows "Not used for X" (my call). Built-in readers never get overridden for
  Japanese; for other built-in languages (e.g. a better Latin reader) the user reader wins.

### Using a reader

- `SourceScript` gains a user-reader case keyed by reader id. `scriptFor(lang)` checks user readers
  first, then built-in.
- The title's source language (`KmpApiService.language` / Mihon `lang`) picks the reader; `ko` uses
  the Korean reader with no extra step.
- From list (hold 文A): Auto-detect (built-in readers), **Your readers** (language + reader name),
  **Built in**, then a line "Need another script? Add a reader in Settings" linking to Manga page
  translation.
- Chapter translation (Details/Downloads) uses the same lookup, so user readers work there too.
- When the text finder finds no text on a page, the page shows: "No text found on this page. The
  text finder may not see this script; your reader only runs on text the finder finds."

### Managing

Row menu on each reader: Rename, Languages, Check for update (link readers), Replace files (both),
Delete.

- Check for update: HEAD/conditional GET on the saved link(s); if changed, a banner offers Update;
  the new files download to a temp folder, run the checks, and replace the old ones only on pass.
- Delete: same "In use" guard as built-in models while a chapter translation is running; Undo toast.
- Readers live in the models dir, so the existing storage meter counts them.

### Where it shows

- Settings > Translation > Manga page translation: a **Your readers** section under the page models,
  with the empty state and Add reader button from the mockup. Phone: bottom sheet with "From a link"
  / "From files", then full-screen steps. Desktop: one dialog with link field + drop zone.
- Also fix the existing Paddle row copy ("Used for Chinese, Korean and Latin scripts" is wrong: the
  built-in reader has no Korean).

### Motion (from the mockup)

Steps: `AnimatedContent` slide + fade, reversed on Back. Check ticks: spring pop. New row:
`Modifier.animateItem()`. Menu: `DropdownMenu`. Update banner: `AnimatedVisibility(expandVertically)`.
Sheets: `ModalBottomSheet` with `skipPartiallyExpanded = true`.

## Constraints

- Code in `:mangaworld:pagetranslate` (pipeline, reader store, checks) and `:mangaworld:shared`
  (settings UI, reader From list). Android + desktop; iOS stays opt-in / stubbed.
- Every lazy item uses `Modifier.animateItem()`. Non-transitive R. Module graph regenerated if
  dependencies change.
- Network only on user action. Links are user-supplied: treat file names and listing text as data;
  cap download size (builder picks, e.g. 300 MB per file) and require `.onnx` / `.txt` / `.json`.
- Licences: the app shows the source link; it does not assert a licence for user readers.

### Languages with no reader (user decision 2026-12-11: block)

- A language is **covered** when it is in `builtInReaderLanguages` or a user reader lists it.
  `scriptFor` returns an "unsupported" result for anything else instead of falling back to the
  Paddle built-in reader (today's fallback reads Korean/Cyrillic/Arabic as gibberish).
- Reader: turning translation on for an uncovered source shows a new page state "No reader for
  Korean" with **Add a reader** (opens Manga page translation). No models run.
- Auto-detect: if the detected language is uncovered, the page shows the same state, naming the
  detected language.
- Chapter translate (Details / Downloads / desktop menu): the chapter prompt shows "No reader for
  Korean" with the same link and does not queue; a run already queued whose reader was deleted
  fails that chapter with the same message.
- The From list already lists only covered languages plus the "Add a reader in Settings" line.

## Calls made after the builder check (mine; correct if wrong)

- **Auto-detect:** the first read (to detect the language) uses built-in readers only. The second
  read and later pages use the normal lookup, so a user reader for the detected language is used.
  Two lookups: `builtInScriptFor(lang)` for the detect pass, `scriptFor(lang)` (user readers first)
  everywhere else.
- **From list rows are languages, not readers.** One reader per language: the newest reader that
  lists a language owns it; older readers show "Not used for X" on their chip. A language owned by
  a user reader shows only under **Your readers**, not under Built in. No per-title reader memory.
- **Add language list** = the full `TranslationLanguages` list (not `builtInReaderLanguages`), not
  filtered by the translator engine. Whether the engine can translate *from* it is the existing
  translator's concern (same as today's From choice).
- **Update with a weak sample read:** checks 1 and 2 must pass; if only check 3 fails, the update
  offers "Use anyway" (same as Save anyway on add). The old files stay until the user confirms.
- **Cache after a reader change:** page-cache entries record the reader id + revision (sha of the
  model file). A changed or deleted reader means pages not yet cached, or cached by an older
  revision, are read again on next view. Translations stored with downloaded chapters are kept as
  they are; the existing Retranslate actions refresh them.

## Left to the builder

- Hugging Face listing API shape and how to parse the folder link (`/api/models/{repo}/tree/{rev}/{path}`).
- Storage format for reader metadata (a JSON file in the models dir is fine).
- Exact sample-text generation and pass threshold for check 3.
- Whether `PaddleReader` is generalised to take a dictionary list + model file, or a sibling class.
- Input height/normalisation differences between PP-OCRv5 readers and the built-in v6 reader
  (read from the model's input shape where possible).
