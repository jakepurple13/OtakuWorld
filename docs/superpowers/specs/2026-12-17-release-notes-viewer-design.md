# Release notes viewer — design

Date: 2026-12-17
Mockup: `docs/mockups/changelog-viewer.html` (artifact `Gts5VoSySxfdApvcTMB9br`, version 3 approved)

## Intent

Let people read what changed in the apps from inside the apps. Today the only way is reading
`CHANGELOG.md` on GitHub. The viewer shows everything in that file, including the Unreleased
section on `develop`, so testers on nightly or pre-release builds can see what's new before a
release, and anyone can jump from a change to the pull request behind it.

## Goals

- A Release notes screen in MangaWorld, AnimeWorld and NovelWorld, on Android and Desktop.
- Content is exactly what's in `CHANGELOG.md` on `develop`: the Unreleased section and every
  released version. Nothing else.
- Every entry is shown, not just Highlights.
- Each entry that has a pull request opens it on GitHub when tapped.
- Each app shows the "Shared (all apps)" entries plus its own entries only.
- The file is fetched once a week in the background, and on pull to refresh. The last fetched
  copy is saved, so the screen works offline.
- The weekly check shows on the Background work screen on Android and Desktop, like the other
  jobs (recent runs, next run, Run now, Cancel).

## Non-goals

- No "upcoming" or "coming next" section from open pull requests, issues or a roadmap. The user
  saw it in mockup version 2 and dropped it.
- No "What's new" sheet or story on first launch after an update (mockup options A and C were
  not picked).
- No search, no platform filter chips.
- No notification when the changelog changes.
- No general markdown renderer.

## Anti-goals

- Don't show entries the file doesn't contain, or reword them.
- Don't hide content behind Highlights only.
- Don't break or slow the screen when offline or when GitHub is unreachable: the saved copy is
  always shown.

## Approaches

1. **Read `CHANGELOG.md` directly (chosen).** The app downloads the raw file from `develop` and
   parses it into versions, apps, platforms and kinds. Parser tests run on a checked-in copy of
   the real file. No CI change. Cost: if the file's heading layout changes, the parser changes
   with it; the tests catch that.
2. **CI generates `changelog.json`.** Simpler app side, but adds a CI step and a second copy of
   the content to keep in sync on every push to `develop`.
3. **GitHub Releases text.** Dropped: no Unreleased section, and not the file the user asked for.

The user picked 1 and asked whether per-app filtering makes parsing harder. It doesn't: each
version is already split by `## Shared (all apps)`, `## MangaWorld`, `## AnimeWorld` and
`## NovelWorld` headings.

## What the user decided

### Screens (mockup option D)

**List screen, "Release notes".**
- Top app bar: title, a second line saying when it last checked ("Checked 2 days ago",
  "Checked just now", "Checking…"), and a refresh button.
- Pull to refresh runs the same fetch as the weekly job.
- One card per version, in file order: Unreleased first, then releases newest first.
  - Unreleased card: subtitle "Merged to develop, not in a release yet".
  - Release cards: version and date.
  - "Installed" pill: on a pre-release or nightly build (`IS_PRERELEASE` build flag), it goes on
    the Unreleased card, since `develop` still reports the last release's version. On other
    builds it goes on the release card matching the running app's version. (User decision.)
  - Each card shows the total and per-kind counts (new, improved, fixed, under the hood,
    removed), counting only entries this app shows.
- Footer: "Checked once a week. Pull down to check now."
- Cards stagger in with `Modifier.animateItem()`.

**Detail screen, one version.**
- Top bar: version name, date (or "On develop"), "· Installed" when it applies, back.
- Tabs: All, New, Improved, Fixed, Under the hood, Removed, each with its count. A tab with no
  entries is hidden. The indicator slides between tabs.
- The All tab starts with:
  1. A bar showing the mix of kinds, segments growing in on open.
  2. The version's notes (the `>` quote blocks, e.g. the upgrade note), as warning cards.
  3. The version's Highlights, in a highlighted card. Highlights rows link to PRs too.
- Then entries grouped under "All apps" (Shared) and the current app's name.
- Each entry row: kind tag, platform tag when it isn't "All platforms" (Android or Desktop),
  the text with **bold** and `code` drawn, nested bullets as an indented list, and PR numbers as
  small chips.
  - One PR: tapping the row opens the PR. Row ends in an open-in-browser icon.
  - Several PRs: tapping opens a small bottom sheet listing each PR to pick from. Row ends in a
    chevron.
  - No PR: row isn't tappable, no trailing icon.
- PR URL: `https://github.com/jakepurple13/OtakuWorld/pull/<number>`.

**Wide windows and Desktop:** list and detail side by side.

### Where it lives

- Settings › About › **Release notes**, a new row in the first group of `AboutScreen.kt`, after
  "Update available" when it shows. *(Moved from More info on 2026-12-17: More info is no longer
  reachable from Settings.)*
- The "Update available" row and the update dialog on that screen get a "What's new" link.
  *(Builder-check call)* It opens the detail of the version being offered
  (`appUpdate.updateRealVersion`). If that version isn't in the saved copy, it opens the list.
- Nav keys: `Screen.ReleaseNotesScreen` (list) and `Screen.ReleaseNotesDetail(version)`.

### Data

- Source: `https://raw.githubusercontent.com/jakepurple13/OtakuWorld/develop/CHANGELOG.md`
  (not `master`, where `update.json` is read: Unreleased lives on `develop`).
- Fetch: weekly background job, network required, plus pull to refresh and the refresh button.
- Saved copy: the last successful fetch is kept on disk with its fetch time. The screen reads
  the saved copy. A failed fetch keeps the old copy and shows a snackbar.
- First open with nothing saved: fetch right away, with a loading state; if that fails, an
  empty state with Retry.

### Background work screen

- Android: a `PeriodicWorkRequest` every 7 days with a network constraint, added to
  `setupPeriodicCheckers()` in the Android `BackgroundWorkHandlerImpl`, and a `workerDisplay(...)`
  entry in `KmpWorkerDisplays.kt` with `allowRunNow = true`.
- Desktop: a `TaskRequest.periodic` every 7 days with a network constraint, a new `TaskId`, a
  `DesktopTask` registered in the `TaskRegistry` in `setupSyncCheckers`, and a
  `desktopWorkerDisplay(...)` in `AppModule.jvm.kt` with `allowRunNow = true`. Runs record into
  `WorkRunHistory` like `SyncCheckWorker`.
- Title "Check release notes", description "Downloads the latest release notes from GitHub.",
  icon: a new `WorkerIcon` value (document-style icon).

## Parsing rules (from the current file)

- `## [<version>]` or `## [<version>] - <yyyy-mm-dd>` starts a version. `[Unreleased]` has no
  date.
- The `_Compare: …_` line under a version is ignored.
- `### Highlights` directly under a version: its `- ` items are the version's Highlights.
- `> ` lines under a version are notes; a note starts at a `> **` line and continues over the
  following `> ` lines.
- `## <App>` starts an app section: `Shared (all apps)` → Shared, `MangaWorld`, `AnimeWorld`,
  `NovelWorld`.
- `### …` under an app sets the platform: starts with `Android` → Android, starts with `Desktop`
  → Desktop, anything else (`All Platforms`, `All Platforms (shared manga code)`) → All.
  `### Under the Hood` → kind Under the hood, platform All.
- `#### New Features` → New, `#### Improvements` → Improved, `#### Bug Fixes` → Fixed,
  `#### Removed` → Removed.
- `- ` at column 0 starts an entry. Lines indented 2 spaces continue it. `  - ` starts a nested
  bullet; lines indented 4 spaces continue the nested bullet.
- PR numbers are every `[#NNNN](…)` in the entry and its nested bullets, in order, without
  duplicates. The trailing `([#…](…), [#…](…))` group is removed from the shown text. Other
  `[text](url)` links show as their text.
- *(Builder-check call)* A plain paragraph line inside an app or platform section (not a `- `
  item), such as "No user-facing app-specific changes…" under 33.0.0 › NovelWorld › Android, is
  kept as an entry with kind Other. It shows in the All tab only, with no kind tag, links to its
  PRs like any entry, and isn't counted in the kind counts. The 124 / 9 / 201 counts below are
  `- ` entries only.
- *(Builder-check call)* Highlights and notes belong to the whole version: every app shows them
  unfiltered, and they don't count toward the per-app kind counts.
- Shown text keeps `**bold**` and `` `code` `` and draws them; nothing else from markdown.
- Current file: Unreleased has 8 highlights and 124 entries; 33.1.0 has 3 and 9; 33.0.0 has 11
  and 201. The parser tests should match these counts on the checked-in copy.

## Constraints

- KMP: parser, repository, models and the screens are common code. Workers are per platform.
- New screens go in a new `:kmpuiviews:feature:releasenotes` module (CLAUDE.md: new area →
  feature module). Fetch, parser, saved copy and models go in core `:kmpuiviews`, since the
  workers in core need them. Nav keys in core `Screen.kt`; nav entries and DI wiring in shell.
- After adding the module, regenerate `ci/module-graph.json` with
  `CI=true ./gradlew ciModuleGraph`.
- Lazy items use `Modifier.animateItem()`.
- Ktor is already used for `update.json`; use it for the fetch.

## Left to the builder

- Saved copy format and location (parsed JSON or the raw markdown re-parsed on read), using
  what core already uses for app files on each platform.
- How the current app is identified for filtering. `AppConfig.appName` comes from
  `R.string.app_name` on Android, which may not match "MangaWorld" exactly in every flavor; use
  something reliable.
- How "Installed" matches on release builds: compare the version part of `appVersion()` with
  the version heading, ignoring suffixes like `-noFirebase`. Pre-release builds always mark
  Unreleased (see Screens).
- The exact list-detail scene setup, tab and sheet components, and animation specs, following
  the mockup and existing screens.
- Whether the Desktop job also needs a run at launch when the saved copy is over 7 days old.
  Only add it if the Desktop scheduler doesn't already catch up missed runs.
