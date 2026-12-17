# Details error: find the title on other sources

Approved mockup: `docs/mockups/details-error-search.html` (artifact `PwwJzyhdTgUSr7YtR9T9KS`).

## Problem

When a source fails to load an item's details, the Details screen shows a bare card ("Something
happened!", the exception message, Retry). If the source is down or the title was removed, Retry
leads nowhere. The user has to back out, open Global Search and type the title.

## What we build

One new setting picks between two error layouts. Both keep Retry.

| Setting | Layout | Search |
|---|---|---|
| Off (default) | **D**: error card with Retry and **Find elsewhere** | Find elsewhere opens Global Search with the title typed in |
| On | **C**: error card with Retry, then a **Found on other sources** section | Starts by itself on the first failure, inline |

### Setting

- Name: **Search other sources when Details fails**. Summary: "Look for the same title elsewhere as
  soon as a page won't load. Skips the source that failed."
- Proto field `bool detailsErrorAutoSearch = 56;` in `settings.proto`. Default `false`.
- Shown as a switch on the **Behavior** hub page (`BehaviorScreen`), under the page links. Listed in
  settings search with breadcrumb Behavior.
- Also a checkable item **Auto-search other sources** in the Details error screen's ⋮ menu. That
  menu button does nothing today.

### Error card (both layouts)

- Headline: "Couldn't load from {source display name}". Body: the exception message, or "Unknown
  error" if it has none.
- Per-error-type headlines from the mockup (timeout, 404, parse, missing) are not in scope.
- Retry works as today. It stays hidden on desktop, where the toolbar Refresh does the same job.

### Layout D (setting off)

- Buttons: Retry, then **Find elsewhere**, which calls `navigationActions.globalSearch(title)`.
- After **two failed retries** (three failed loads in total), Find elsewhere becomes the filled
  button and Retry becomes tonal. The button colors animate.
- Global Search behaves exactly as today. It searches every selected source, including the one
  that failed. A result there opens Details on top, so Back returns to Global Search, then the error.

### Layout C (setting on)

- The search starts **once**, when the screen first reaches Error. A failed Retry does not search
  again. A successful Retry hides the section along with the error.
- Sources: the global search sources (`searchLanguagesState(...).sourcesToSearch()`), **minus the
  failing source** (matched by `serviceName`). Query: the item's title.
- Section header "Found on other sources", a spinner while any source is pending, and **See all**,
  which opens Global Search with the title.
- A horizontal row of covers: one per source that found something, showing that source's first
  result (cover, title, source name). No Exact/Close match chips.
- Below it, one status row per source: **Searching…**, **1 result** / **N results**, or **No match**.
  A source that throws counts as No match, and the exception goes to `ExceptionDao` like other
  search errors.
- Tapping a cover **replaces** this Details entry with the picked item, so Back goes to what was
  under the broken page, not back to the error.
- Turning the setting on from the ⋮ menu while on the error starts the search. Turning it off
  cancels the search, clears the rows and shows layout D, so turning it on again searches again.

### Replacing a Details entry

- New `NavigationActions.replaceDetails(model: KmpItemModel, from: String = OpenedFrom.OTHER)`.
  Its interface default calls `details(model, from)` (a push), so fakes keep working.
- `Navigation3Actions` overrides it to drop the top entry and push the new Details key.
- `TabNavigation3Actions` (desktop tabs) overrides it to swap the current history entry in one
  change, so the tab rebuilds its back stack once.
- Risk: Nav3 may animate a same-depth swap as a pop, or not at all. Check on a device. If it looks
  wrong, fall back to a push. This was agreed.

## Motion

| Moment | Compose |
|---|---|
| Covers and status rows arriving | `LazyRow` / `Column` items with `Modifier.animateItem()` |
| Retry in progress | existing `details_retrying` label |
| Find elsewhere promoted | `ButtonDefaults` colors through `animateColorAsState` |
| Setting flipped on the error | `AnimatedContent` between the C and D bodies |
| Error to Success after Retry | the existing `AnimatedContent` on `DetailState` |

## Out of scope

- Per-exception friendly copy.
- Match-quality chips.
- Sharing search code with `GlobalSearchViewModel`. Features can't depend on each other, so the
  small search helper lives in core and `GlobalSearchViewModel` stays as it is.
- Backup and cloud sync of the new setting beyond what the proto already gets.
