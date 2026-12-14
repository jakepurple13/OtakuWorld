# Translation settings hub, language picking, and Translate from Downloads

Date: 2026-12-11 · Status: draft for approval · Builds on: manga page translation plans 1–3
(spec `2026-12-07-manga-page-translation-design.md`, plan 3 PR #2785).

Mockups the user approved:
- Downloads bar options: https://claude.ai/artifact/5qzmk1chZKQQYgkHGg1viv. Option **D · Icon only** was
  picked, and the "Row states" and "Desktop" tabs apply as drawn.
- Whole flow: https://claude.ai/artifact/DvhtAy4UdN5atumVscnPTY (Settings → Translation hub → sub-pages;
  Details and Downloads with tap and hold).

## Why

Plan 3 lets you translate whole chapters, but only from a title's Details page, and always into the app-wide
target language. You could only change that language in the reader. Two gaps follow:

- **Downloads.** The user wants to translate chapters already on the device from the Downloads screen, where
  those chapters live, without opening each title.
- **Choosing languages.** The user wants to choose the languages for a chapter run, not have it silently use
  English. Translation settings are also scattered today:
  - The Android Translation models sheet sits under Integrations.
  - The global "Translate to" picker lives inside that sheet.
  - Plan 3's page-translation section is tacked onto the bottom of it.

## Goals

1. **A Translation settings hub** reachable from the main Settings list. It holds:
   - the chapter-translation language behaviour;
   - the default target language;
   - links to the Translation models page and the Manga page translation page.
2. **A setting for how chapter translation picks languages.** The setting has two modes:
   - **Ask every time:** every Translate opens a sheet with From and To.
   - **Hold to pick:** a tap translates right away from auto-detect to the default target. Holding 文A opens
     the sheet.
3. **From/To pickers in the chapter-translation sheet**, in both Details and Downloads.
4. **Translate from the Downloads screen.** Covers the selection-bar action, row and header states, the
   desktop right-click menu, and Delete cancelling a running translation.

## Non-goals and anti-goals

- **No per-title remembered language** from the sheet. The user ruled it out as more than they want. A To
  picked in the sheet applies to that run only, and the default stays.
- **The reader is unchanged.** Its 文A, its From⇄To popover, and its "Remember for this title" are out of
  scope.
- **Old downloads stay skipped.** Downloads made before the chapter info file (`.otaku.json`) existed have no
  chapter link or source. They show a small "no source info" tag and are skipped. There is no language picker
  for them.
- No reader packs or font packs: plan 4. No slim ORT: plan 5. No Bergamot: plan 6.
- AnimeWorld and NovelWorld gain the hub page but no chapter-translation controls.

## Decisions (made by the user)

### Settings

1. **Settings list.** A new **Translation** row sits in the main Settings list, after Integrations.
   - Its subtitle shows the current default and mode, e.g. "Translate to English · Hold to pick".
   - "View Translation Models" is removed from Integrations.
2. **Hub page "Translation"**, with these sections:
   - **Chapter translation** (MangaWorld only):
     - "Choosing languages": a segmented control, *Ask every time* | *Hold to pick*.
     - The helper line under it changes with the choice (copy as in the mockup).
   - **Translate to**: the default destination. This is the existing app-wide setting
     `settings.translationTargetLanguage`, moved here from the Translation models sheet. It stays the default
     for chapters and for the reader's 文A, and English stays the out-of-the-box default.
   - **More**:
     - **Translation models**: today's page or sheet content, unchanged except the "Translate to" picker
       moves up to the hub. On desktop this is the existing Ollama / Custom engine page.
     - **Manga page translation** (MangaWorld only): plan 3's page-model rows and translated-pages cache card,
       now on a page of their own.

### Chapter translation flow

3. **Hold to pick, source.** In *Hold to pick*, the From side is always **auto-detect**.
4. **Default mode** is *Hold to pick*. This is an assumption: it matches the user's first choice.
5. **The sheet** reuses plan 3's first-time prompt and adds From/To pickers:
   - From and To open in-sheet lists.
   - From is prefilled with Auto-detect and To with the default.
   - Translate and Cancel act as before.
   - The caption under the pair reads "To is your default (Settings › Translation)". When To differs from the
     default, it reads "Just this time · your default stays <lang>".
6. **When the sheet opens:**

   | Action | Ask every time | Hold to pick |
   |---|---|---|
   | Tap 文A | Opens the sheet | Starts at once, with a toast "Translating N chapters · Auto-detect → English" |
   | Hold 文A (long-press timeout, with the ring fill from the mockup) | Opens the sheet | Opens the sheet |
   | Very first use, or something missing (models, engine) | Opens the sheet | Opens the sheet |

   On the very first use or when something is missing, the sheet behaves exactly as plan 3's first-time prompt,
   with its explanation line and model download rows, now with the pickers too.
7. **Picked languages:** the From and To picked in the sheet apply only to that run. Nothing is remembered per
   title.

### Downloads screen

8. **Selection bar.** A round lemon 文A button sits between Unread and Delete, the same as Details' selection
   bar since commit `c99f7445f`.
   - It becomes a round ✕ when every selected chapter is translating.
   - Long-press shows the sheet. The tooltip / content description reads "Translate N chapters" or
     "Cancel translation".
9. **Sheet line in Downloads.** "Translates the downloaded pages." No download happens.
10. **Mixed selection.** With chapters from several manga selected, From reads "Auto-detect" and is applied
    per chapter. To applies to all.
11. **Skips.**
    - Chapters already translated into the chosen To, and chapters already queued or running, are skipped
      silently, as in Details.
    - Chapters without source info are skipped. The toast says what was skipped, e.g.
      "Translating 2 chapters · skipped 1".
12. **Row states**, the same visuals as Details: ring plus page count while translating, "Queued",
    "Waiting for Wi-Fi", "Translation failed", and the lemon target badge (EN, …).
    - **Manga header:** "· N in EN" when done, or a small ring and "N translating".
    - **Old downloads:** a "no source info" tag.
13. **Delete** from Downloads (bar, swipe, and desktop menu) cancels that chapter's queued or running
    translation. This closes the plan 3 gap.
14. **Desktop right-click** on a downloaded chapter adds "Translate chapter" (or "Cancel translation" while
    running). The item is hidden for chapters with no source info.

## Approaches considered

- **A. Reuse plan 3's queue, requests and sheet (chosen).**
  - Downloads rows map to chapter URLs through the existing info file.
  - The sheet gains pickers, and `ChapterTranslateRequests` takes an explicit pair.
  - One queue, one badge source, no duplicated logic.
- **B. A separate Downloads-only queue keyed by folder.** Rejected: it duplicates the runner, notifications
  and badge logic, and the two queues could translate the same chapter twice.
- **C. Prompt every time with no setting.** Rejected by the user in favour of the setting with two modes.

## Constraints

- **Queue key.** The plan 3 queue keys on chapter URL. Downloads rows key on chapter folder, so the mapping
  comes from the chapter info file. No info file means no Translate.
- **Pair is per run.** A run's pair must travel with the queue entry: source auto or code, target, style. Then
  the Android runner (a separate worker) and the desktop queue translate with the pair the user picked, not the
  global default read later.
- **Android background.** The foreground service starts at tap time, per commit `134fff5da`. That must hold
  for runs started from Downloads too.
- **Module rules.**
  - The hub UI and setting live in kmpuiviews (core setting in `:datastore`, hub screen in
    `:kmpuiviews:feature:settings`). The manga-only parts plug in through the existing
    `TranslationSettingsSection` extension point, or an equivalent app-provided entry.
  - Features never depend on each other.
- **Navigation.** Navigation 3. `Screen.Settings.Translation` already exists: today it is desktop's
  engine/models page. It becomes the hub on both platforms, with new keys for the sub-pages.
- **Lazy lists.** Every lazy item uses `Modifier.animateItem()`.
- **Bottom sheet.** The sheet uses `rememberModalBottomSheetState(skipPartiallyExpanded = true)` on phone and an
  `AlertDialog` on desktop, as in plan 3.

## Answers to the builder check (controller calls, marked as such)

- **Auto-detect** (call). A run whose From is auto-detect has a null source in its pair. The pipeline already
  detects the script per page: plan 1's Paddle-first detection.
  - For a null source, the "missing models" check asks for the models every script needs: text finder,
    bubble finder, cleaner and both readers.
  - So the first auto-detect run may list more model downloads than a run with Japanese picked. The sheet shows
    them as Download rows, as in plan 3.
- **The mode only governs chapter translation** (Details and Downloads). The reader's 文A tap and hold behave
  as they do today.
- **Mixed-title selection from Downloads** (call). One sheet for the whole selection, whose title is
  "Translate N chapters". The requests controller then groups the chapters by title and enqueues once per
  title, each with the same picked pair. One toast reports the totals: "Translating 4 chapters · skipped 1".
- **Queue entries from Downloads** (call).
  - Built from the chapter info file: chapterUrl, chapterName, itemUrl, source.
  - The manga title is the download's folder name. That is the same title the download path was built from,
    so `storedTargets` and the badge lookup match Details. The plan must verify this with a test.
  - Translation reads the pages from the chapter folder on disk. It needs no network and no source lookup.
- **Per-run pair in the persisted queue** (call).
  - The Android queue is a JSON file in `noBackupFilesDir`, not Room, so no DB migration is needed.
  - New entries carry source, target and style. An old entry with no pair falls back to today's behaviour:
    the title's pair, or the global target, read when it runs.
- **Delete** (call).
  - Every Downloads delete path first cancels that chapter's queued or running translation: bar, swipe,
    desktop menu, and whole-manga or batch delete.
  - Deleting the folder removes its `.translated/` store with it. The desktop cancel is synchronous. On
    Android the cancel goes through the queue first, and the delete follows.
- **Entry point.** Downloads goes through the same requests controller as Details, so the tap-time foreground
  service (`134fff5da`) applies unchanged. There is no new permission. The notification permission is
  already handled by the downloads flow.
- **Navigation** (call).
  - `Screen.Settings.Translation` becomes the hub on both platforms.
  - New keys cover Translation models (Android: the former sheet as a page; desktop: the engine page) and
    Manga page translation. The Manga page translation key is registered by MangaWorld, as an app-contributed
    entry.
  - The hub shows the Manga page translation link and the Chapter translation section only when an app
    provides them, through the existing `TranslationSettingsSection` extension point extended for this.
  - The nav map (`RepoGraphTest`) and the settings search names gain the new keys.
- **Mockup files** for the builder:
  - `/private/tmp/claude-501/-Users-jacobrein-StudioProjects-OtakuWorld/78ddbcf1-c79b-4b1f-9330-5f2d19fd6baf/scratchpad/dltranslate/index.html`
    (Downloads, option D and the Row states tab).
  - `/private/tmp/claude-501/-Users-jacobrein-StudioProjects-OtakuWorld/78ddbcf1-c79b-4b1f-9330-5f2d19fd6baf/scratchpad/trflow/index.html`
    (the whole flow).
  - Copy there wins. Visuals reuse Details' existing components.

## Left to the builder

- **Sub-page structure.** The exact NavKeys and the way the Android Translation models sheet becomes a page.
  It may stay a sheet opened from the hub if that is materially simpler; say so in the plan.
- **Storage.** Where the language-mode setting is stored, following existing settings patterns.
- **Data shape.** How the per-run pair is added to the FIFO entry and the desktop queue entry, keeping old
  persisted entries readable.
- **Copy.** Strings beyond those quoted above.
- **Desktop layout.** Whether the desktop hub is one page with the engine section inline, or the hub plus an
  engine sub-page. Match the phone hub's information.
