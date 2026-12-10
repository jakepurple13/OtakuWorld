# List moods — Design

Date: 2026-12-08
Mockup (approved, v4): https://claude.ai/artifact/2M2c47KGKSsX9Vg8Nf4m9r (copy: `2026-12-08-list-moods-mockup.html`)
Builds on: mood tags (`docs/superpowers/specs/2026-11-17-mood-tags-design.md`)

## Intent

Custom lists get moods, the same kind titles already have ("cozy", "found family", or your own).
The main reason is the add-to-list sheet: when you add a title, the sheet suggests the lists whose
moods match the title's moods. Moods also tell you at a glance what a list is for, on the list's own
page and on the Lists screen.

## Goals

- A list has **pinned moods** (picked by hand or by the AI) and **moods from its titles** (worked out
  from the moods of the titles in it).
- The add-to-list sheet suggests up to 2 lists that share moods with the title being added.
- The Lists screen card shows the description and moods instead of title names.

## Non-goals

- No syncing list moods. No Supabase table, column or SQL step.
- No mood filter on the Lists screen (Q3 B in the mockup).
- No new AI engine; the existing on-device engine is used (Nano, then Gemma; Ollama on desktop).
- No changes to how titles get moods (Details Mood row stays as is).

## Anti-goals

- The sheet never checks a list for you. A list is added only when you tap it.
- Matching never runs the AI when the title already has saved moods.
- AI picks for a title that is not saved don't create mood rows; they're used for matching only.

## Decisions (from the user)

### Where moods come from (mockup Q1 C)

- **Pinned moods**: the list's own moods. Filled chips. Added by hand (＋ sheet), by the AI chip,
  or by tapping a mood from titles.
- **Moods from titles**: the 3 most common moods among the list's titles that have mood rows,
  leaving out moods already pinned. Dashed chips with a count ("wholesome 9"). Tap one to pin it.
  They update as titles come and go.
- Matching uses both.

### List detail screen

A Mood row in `ListHeroHeader` (`OtakuListDetailParts.kt`), under the description:
pinned chips first, then moods from titles (dashed, with count), then the ✦ AI chip and ＋ Add.
Pinning a mood from titles: the chip fills and glides into the pinned group.

### Add-to-list sheet (mockup Q2 A+B, row style R2)

- A **Suggested** box (gradient outline, ✦ label "Suggested for this title") sits at the top of
  `ListChoiceScreen`, above "＋ New list" and an "All lists" label.
- While matching works, the box shows 2 shimmer rows (`aiShimmer()`).
- When results land, the suggested lists move out of the full list and up into the box; the rows
  below close the gap (`Modifier.animateItem()`; one `LazyColumn` with the suggested rows as items
  keyed by list uuid). Moving rows lift with a shadow that fades as they land.
- **Row style R2 (soft pills)**: under each list name, one row of small filled pills with no
  outline. Moods shared with the title come first, then the rest; at most 2 pills, then "+n".
  Shared moods use `tertiaryContainer`; others use `surfaceContainerHighest` with
  `onSurfaceVariant` text. This applies to every row in the sheet, not only the suggested ones.
- No suggestion (nothing matches, or no moods and no AI): the box is not shown and the sheet looks
  like today, apart from the pills.

### Lists screen card (mockup L1, titles removed)

In `OtakuListView.kt`, the card's supporting content changes from the first 3 titles to:

- the description, up to 2 lines, ellipsized;
- mood pills (R2 style, no shared highlight): pinned first, then from titles; one row, at most 3,
  then "+n".

Missing description or moods: that line is left out. A list with neither shows only the updated-at
overline and name. Biometric lists show neither (they hide titles today). Cover, overline, name and
count stay as they are.

### Locked lists (biometric)

A list with `useBiometric` shows no description or moods on its card, shows no pills in the sheet,
and is never suggested. The matcher leaves locked lists out of its input, so their moods (pinned or
from titles) never reach the sheet.

### Storage

- **Device-local**, like title moods. Lists still sync; their moods don't.
- `docs/sync.md` gets a line next to "Recommendations don't sync": moods on titles and lists stay on
  each device.

### Titles with no saved moods

When the title has no mood row (not a favorite, or an untagged favorite), the AI picks moods for it
when the sheet opens, using the same prompt as Details' "Suggest moods". The picks are used for
matching only and are **not saved**. They're cached in memory by URL for the app session, so opening
the sheet again for the same title doesn't run the AI again. Once a title has saved moods, the AI is
never used for matching.

## Approaches considered

Where list moods come from:

1. **From titles only** — no tagging step, works without AI. Empty for new lists and lists of
   untagged titles, so nothing to match against. Rejected.
2. **Tagged like a title** — works for empty lists, but it's one more thing to tag and goes stale as
   the list drifts. Rejected on its own.
3. **Both, pinned + from titles** — chosen. Something to match from day one, and it keeps up as the
   list changes. AI is optional.

How the sheet suggests:

1. **Suggested box** (A) — clear, easy to ignore.
2. **Rows rise with a badge** (B) — smallest change, but rows move under your finger.
3. **Snackbar after favoriting** (C) — rejected; only 1 suggestion, can feel pushy.

Chosen: A and B combined. The box gives the suggestions a fixed place; B's motion shows where they
came from.

Where the list moods table lives (builder's call, recommended below):

1. **New table in `ItemDatabase`** next to `mood_tags` — all mood data in one database, which isn't
   synced. Recommended.
2. **New table in `ListDatabase`** — next to the lists, but that database is the synced one and a
   local-only table there invites someone to sync it later.

## Data

- `ItemDatabase` v12 → v13: table `list_moods` (`list_uuid TEXT PK`, `moods TEXT NOT NULL` as a JSON
  array of names, `updated_at INTEGER NOT NULL`), same shape and rules as `mood_tags` (empty list
  deletes the row, names compare case-insensitively, custom names cleaned by `Moods.cleanCustom`).
- Deleting a list deletes its `list_moods` row. A list deleted on another device leaves an orphan
  row; rows for uuids not in `ListDatabase` are ignored on read (and may be swept).
- **Custom moods used by a list count as "your own moods"**, so `MoodRepository.customMoods` (today:
  moods used by a favorite) also includes customs pinned on any list. Otherwise a list's custom mood
  would vanish from the picker.
- Moods from titles read the mood rows of the list's item URLs from `mood_tags`, favorite or not
  (`allMoodRows`), since list items needn't be favorites.

## Matching

A pure function, unit-tested:

- Input: the title's moods (saved, or AI picks), every list's pinned and from-titles moods, the
  list uuids that already hold every URL being added, and `currentListUuid`.
- Skip locked lists, lists that already hold the title, and the current list.
- Score = number of the title's moods found in the list's moods (pinned or from titles). Needs at
  least 1.
- Order: score, then a pinned-mood match before a from-titles-only match, then most recently updated
  list (`CustomListItem.time`).
- Take 2.

Several URLs at once (multi-select): the title moods are the moods held by at least half of the
URLs that have saved moods. No AI for several URLs.

## AI

- **Matching an untagged title**: reuse `AiFeature.MoodTags` with `MoodInput(title, description,
  choices)`. Add a `MoodRepository` call that returns the picks without saving them.
  `ListChoiceScreen` needs the title and description for this, so it takes them alongside `urls`
  (all 3 call sites have them: `DetailsUtils.kt` from `KmpInfoModel`, `OptionsSheet.kt` from the item
  model, `OtakuListDetailScreen.kt` from `CustomListInfo`).
- **✦ on a list**: new `AiFeature.ListMoods` picks up to 3 moods from the built-ins plus your own,
  given the list name, description, and up to 10 of its titles. Results are pinned.
- **Toggle**: both use the existing `AiToggle.MoodTags` switch ("Mood suggestions"). No new row on
  the AI settings page.
- AI off or no engine: the ✦ chip is hidden, and untagged titles get no suggestion. Pinning by hand,
  moods from titles, pills, and matching from saved moods all still work.

## Motion (from the mockup)

| Moment                 | Compose                                                         | Spec                        |
|------------------------|-----------------------------------------------------------------|-----------------------------|
| Sheet open             | `ModalBottomSheet`, `rememberModalBottomSheetState(true)`       | stock                       |
| Box loading            | `aiShimmer()` rows                                               | —                           |
| Rows rise into box     | `Modifier.animateItem()` on every item, keyed by uuid           | defaultSpatial              |
| Lift shadow            | `animateDpAsState` on shadow elevation while moving             | defaultEffects              |
| Shared pill tint       | `animateColorAsState`                                           | defaultEffects, short delay |
| Check + count          | stock Checkbox, `AnimatedContent` slide-vertical on the count   | fastSpatial                 |
| ✦ list suggest         | shimmer chips resolve in place (reuse `DetailsMoods` Glide)     | as Details                  |
| Pin a mood from titles | `animateBounds` in `LookaheadScope`, `animateColorAsState`      | defaultSpatial              |

## Constraints

- Features don't depend on each other. The mood picker sheet and mood chips in
  `feature/details/.../DetailsMoods.kt` move to `:kmpuiviews:designsystem` (or the parts needed),
  so `feature:settings` (list detail, Lists screen) can use them.
- The pill composable and the matcher live where both `designsystem` (`ListChoiceScreen`) and
  `feature:settings` can reach them: pill in `designsystem`, matcher and list-mood repository in core.
- KMP: everything in `commonMain`; desktop gets it too.
- Every lazy item and header uses `Modifier.animateItem()`.
- Bumping `ItemDatabase` to v13: a device that runs this build can't go back to a v12 build. Warn
  before device tests.

## Left to the builder

- Exact names (`ListMoodRepository` or extending `MoodRepository`, DAO method names).
- Whether `ListChoiceScreen` gets a ViewModel or keeps reading repositories directly.
- Pill sizes and spacing, within the mockup's look.
- Telemetry: reuse `MoodTagAdded` for list pins if it fits; anything new is optional.
- Tests: matcher, migration 12 → 13, repository (pin, unpin, from-titles counts, custom moods),
  the "no AI when saved moods exist" rule, and "locked lists are never suggested and show no pills".

## Addendum (2026-12-10): "Suggested lists" AI switch

The user asked for a separate AI switch for suggestions in the add-to-list sheet.

- New `AiToggle.SuggestedLists`, default on, with its own row on the AI settings page next to "Mood
  suggestions": title "Suggested lists", description "Picks moods for titles without any so the
  add-to-list sheet can suggest a list."
- It gates only the AI step in the sheet (picking moods for a title with no saved moods). With it off,
  titles with saved moods still get suggestions (that matching uses no AI); untagged titles get none.
- The sheet's AI pick runs as a new `AiFeature.SuggestedListMoods` (same prompt as `MoodTags`) whose
  toggle is `SuggestedLists`. `AiToggle.MoodTags` no longer affects the sheet; it still gates
  "Suggest moods" on titles and the ✦ chip on lists (`AiFeature.ListMoods`).
