# Global search redesign

Status: screens approved 2026-12-25; this document awaits approval. Checked by a reviewer against the code.
Approved previews: `docs/mockups/global-search-screens.html` (https://claude.ai/artifact/PrHDDBK1x9ijLmQDh6ffEG).
Earlier proposals: `docs/mockups/global-search.html`.
The previews are the reference for layout. Where the text and the previews disagree, this text wins.

## Why

The user asked for a better global search UI. Today's screen has these problems:

- The same series repeats in every source row, so finding a known title means scanning rows.
- A failed source and a source with no matches both disappear. `searchSourceList` turns errors into empty lists.
- A search with no matches still shows "Search for something!".
- Nothing says how many sources have answered.
- Recent searches are hidden until the search bar is opened. Clearing the field leaves the old results on screen.

## Goals

- A search for a known title ends in one tap.
- Every source's outcome is visible: results, no matches, failed, or still searching. Failed sources can be retried.
- Every state has its own screen.

## Non-goals

- No changes to the per-source "see all" screen, Details, the languages sheet, or the source plugin contract.
- No fuzzy title matching.
- No search while typing. A search runs on submit only.
- No new settings.
- No change to how connectivity is checked.

## What would make this a failure

- Two different series joined on one card.
- Content moving under the user's finger while sources are still answering.
- Losing something that works today: opening with a title already searched, the desktop search shortcut, page refresh, long press options, incognito and biometric opening, shared cover flight, blur, or floating navigation padding.

## Approaches considered

| Approach | Trade-off |
|---|---|
| A. Live source rows | Smallest change, but the same series still repeats |
| B. One entry per series | Shortest list, but every result depends on name matching |
| C. Source tabs and a cover grid | Most covers, but a long tab row with many sources |
| **D. Best match card above A's rows (picked)** | The card uses about a third of the first screen, but a wrong name match affects one card only |

## Behavior

### Screen states

Checked in this order:

1. **No sources installed:** once `SourceRepository.hasLoaded` is true and there are no sources, "No sources installed" with a "Get extensions" button that opens the Extensions screen, as Browse does. Until loading finishes, a submitted search waits and shows placeholders. *(Our call; not in the previews.)*
2. **Start or typing:** shown when the field is empty, or its text was edited since the last search. Works offline too. Recent searches fill the body, filtered by the typed text with the match highlighted. Typed text adds a "Search for …" row on top. Each recent search has a remove button. The language chip sits below. With no recent searches and an empty field: "Search every source at once".
3. **Offline:** a search was submitted while offline and has no results. "You're offline. Your search runs when the connection is back." It runs once on reconnect. A "Try now" button searches at once, whatever the connectivity check says: on desktop that check polls only every 10 minutes and can be wrong. If results are already loaded when the connection drops, they stay on screen. *(The button is our call; not in the previews.)*
4. **No source responded:** every source failed. "Retry all" retries every one.
5. **No matches:** every source finished and none had results. It names what was searched, how many sources answered, and offers "Retry" when some failed and "Change languages" when the language chip would be shown.
6. **Results:** everything else, including while loading.

Leaving the typing state without searching restores the previous results: Back while editing puts the searched text back in the field. A second Back leaves the screen.

Closing the languages sheet searches again only if the set of sources to search changed, and always with the last submitted text, never with unsubmitted text.

### Results, top to bottom

1. **Status bar.** Text "Searching, 4 of 10 sources", then "31 results from 8 sources". Under it, one segment per source in search order: results, no matches, failed, or searching. With more than 20 sources, one continuous bar with proportional parts replaces the segments. Colour is never the only signal: the text and the list below carry the same facts. Tapping opens the list of sources with their outcome and a retry for failures. The language chip sits at the end of the bar, under today's rule for showing it.
2. **Best match card**, if there is one. Until the first source returns results, a placeholder takes its place.
3. **Source rows**, in the order sources answered. Header with name, language badge, result count and chevron to "see all". Covers with the title below. The title shown on the card is left out of the rows, but still counted in the header. A row left with no covers is not shown.
4. **Placeholders** for up to three sources still searching, with their real names.
5. **Failed sources**, one note each with Retry. More than three collapse into one note with "Retry all".
6. **One line** naming the sources with no matches, once all have finished. Past eight names it ends in "and N more".

### Best match

- Two results are the same title when their names are equal after lowercasing, replacing punctuation and symbols with spaces, and collapsing spaces. Letters of every script are kept, so Japanese and Korean titles work. So are numeric symbols such as Ⅱ and ½, which tell one series from another. A name with nothing left after this never matches anything.
- The query is normalized the same way. Candidates rank by: equal to the query; starts with the query; contains the query as whole words and is on two or more sources. Anything else is not a candidate.
- Ties go to the title on the most sources, then to the one that arrived first.
- With no candidate there is no card.
- The card may change only while sources are answering. It freezes when the last source has answered; a retry may change it again, unless the user touched the list. When the user touches or scrolls the results, also after the search has finished, the current card is kept until the next search. If there is no card, that is kept too, but only until the next search or retry: tapping Retry is itself a touch, and the retried source may be the one with the exact title. New sources are then added at the end of its buttons only, so the first button, the cover and what a tap opens never change under the finger. A favorite source that answers late gets its heart in place, and so does a copy that becomes a favorite after the search has finished: it does not move to the front.
- Source buttons: a source where this title is a favorite comes first with a heart, then the order of answering. Three are shown, then "N more", which expands in place. A tap opens that source's Details. Tapping the cover does the same as the first button. Long press on the cover opens the options sheet. The cover art is the first button's.
- If one source returns the same title twice, its first result is used on the card, and only that result is left out of the row.

### Favorites heart

Shown when the result's URL is in favorites. It updates live.

### Retry

Retry searches only the chosen sources. Their segments return to searching, and a source that now has results joins the end of the rows. It keeps a card if the user touched the list; otherwise the card may change, or appear, until the retry has finished. A new search cancels pending retries.

### Wide windows

Same order, one column. Covers and the card's cover are larger. The start screen's list is limited to 640 dp and centered.

### Motion

| What moves | API |
|---|---|
| Rows, notes, placeholders, recent searches, covers | `Modifier.animateItem()` |
| Best match changes | `AnimatedContent` keyed by title |
| Source buttons join | `Modifier.animateBounds()` in a `FlowRow` |
| Segment colour | `animateColorAsState` |
| Source list opens | `AnimatedVisibility` with `expandVertically` |
| Cover to Details | existing shared elements |

A title can be on the card and, through a duplicate, in a row. Shared element keys must be unique on screen. Every source button flies the card's cover, but only the source that cover came from hands its image to Details; for the others Details loads its own cover.

## How it fits the code

- **Searching:** use `searchSources()` in `kmpuiviews/.../domain/SearchSources.kt`, which Details already uses and which reports failures. This replaces `searchSourceList` in `GlobalSearchViewModel`. 
- **Two fixes in `searchSources()`,** which Details gains too. A source with no answer after 30 seconds counts as failed, so one hung source cannot keep the search open. A timeout thrown inside an extension also counts as failed; today it is mistaken for a cancelled search and the source never reports back.
- **Failure logging:** ordinary source errors do not reach `ExceptionDao` or the `SourceError` event today, because `searchSourceList` hides them. Now each source's first failure in a search goes to both. Retries that fail again are not logged, so the Exceptions screen does not fill up.
- **View model:** it holds one ordered list of sources with an outcome each. The status text, card, rows and notes are derived from it.
- **Matching:** title normalizing and card choice are pure functions in the global search feature module, tested without UI.
- **Search field:** the expanding search bar's popup content is dropped for a plain field in the app bar. The desktop shortcut (`LocalSearchFocusRequest`) focuses the field directly.
- **`SearchCoverCard`** is shared with the "see all" screen, which must not change. The new row cover is separate.
- **Text** goes in the shared compose resources, with plurals where counts appear.
- **Platforms:** all apps on Android, and desktop. Code stays in `commonMain`.

## Testing

- Unit tests for normalizing and card choice: equal, prefix, whole word, one-source rejection, ties, non-Latin titles, empty names, holding the card.
- View model tests: outcomes per source, failure versus empty, retry of one and all, new search cancels old, offline then reconnect, Try now, no sources, sources still loading, a source timing out, a language change, clearing and editing the field, initial title from navigation.
- UI tests for each state.
- Hands-on checks on a phone and desktop, after asking the user.

## Left to the builder

File layout, state types, exact dimensions within the approved look, the wording of accessibility labels, and splitting into tasks.
