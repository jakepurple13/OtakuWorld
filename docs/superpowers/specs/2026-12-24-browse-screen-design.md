# Browse screen: ghost grid empty state, Recent/Popular menu, no All screen

Status: approved 2026-12-24
Mockups: proposals https://claude.ai/artifact/MUrnN93YbChwKjkuNzcRUk, final screens https://claude.ai/artifact/CzyvXiSt7arERnsYNaZsvr

## Why

With no extensions installed, Recent shows an icon and one button, which looks poor. All is a
separate screen for what is only a second list of the same source.

## Goals

- A good-looking, useful empty state when no extensions are installed.
- One main screen that shows a source's recent or popular list.
- Remove the All screen without losing anything it does.

Not goals: changing Favorites, Global Search, the source chooser or the Extensions screen;
installing extensions from the empty state.

## Decided by the user

- Empty state: ghost grid (option A).
- List switch: menu under the title (option B).
- The All screen goes away. Favorites becomes the default middle button.
- The first tab is renamed from Recent to Browse, with a compass icon, because it holds both lists.
  The `Screen.RecentScreen` key and its route stay the same.

## Approaches

1. **One ViewModel, two feeds (chosen).** `RecentViewModel` holds a Recent and a Popular feed, each
   with its own items, page count, load job and grid state. Popular loads when first opened. Both
   lists keep their scroll position. Costs slightly more state.
2. One feed that reloads on each switch. Less code, but every switch refetches and loses the scroll
   position.
3. Keep `AllViewModel` beside `RecentViewModel` on one screen. Least new code, but duplicates
   favorites, network and source handling.

## Empty state

- Replaces `NoSourcesInstalled`: a non-scrolling grid of dashed cover slots, using the app's own grid
  columns, with a card on top. On wide windows the card is centered with a maximum width.
- "Get extensions" opens the Extensions screen. "Add a repo link" opens the existing
  `CustomReposSheet` in place.
- The title shows the tab name. Search, source and list controls are hidden.
- It shows only after the first source load has finished with nothing found. Until then the shimmer
  shows. Today the empty state can appear briefly at launch.
- The slots breathe slowly and stop under reduced motion. When a source arrives, the card leaves and
  covers land in the slots one after another.

## Recent / Popular menu

- The source name stays as the title, with the current list and an arrow below it. Tapping opens a
  menu with both lists.
- The app opens on Recent. The choice lasts while the app is open and carries across sources.
- `KmpApiService` gets a property for what `allList` returns, with a default so existing plugins
  still work:
  - Popular: Mihon and Aniyomi sources.
  - All: the default, including CloudStream, JS and older plugins.
  - Same as Recent: Mihon and Aniyomi sources with `supportsLatest == false`. The menu is hidden.
- `canScrollAll` controls paging for the second list, as it does on All.
- Load errors, retry, offline, pull to refresh and the desktop refresh button act on the visible list.

## Search

All has the only search for a single source. It moves to a search icon in the top bar, with the same
behavior, using `searchSourceList`.

## Removing All

- Delete `AllScreen`, `AllViewModel`, their nav entries (`kmpuiviews:shell` and `UIViews`), the rail
  and desktop sidebar items, `Screen.AllScreen`, and the `showAll` accessor used only for them.
- Saved desktop tabs that point to All are skipped on restore, as other unknown tabs are.
- `MiddleNavigationAction.All` is the protobuf zero value, so an unset choice and a saved All look the
  same on disk. Keep the number reserved for reading and treat it as Favorites. Remove it from the
  Layout setting and onboarding.
- In a "Multiple" pair, a saved All becomes Favorites, or Search if the other button is Favorites.
- Keep the telemetry values for the second list, so existing reports still work.
- Update `docs/index.md`, `docs/extensions.md`, `docs/performance.md`, the navgraph overrides and the
  changelog.

## Checks

- Unit tests: feed switching, separate paging and scroll, same-as-Recent hides the menu, source
  change, empty state only after loading, and the saved All migration, including Multiple pairs.
- UI tests: the menu, search, and both empty state buttons.
- Hand checks on phone, tablet and desktop, after asking first.

## Left to the builder

Exact names, file layout, animation specs from the app's motion scheme, and slot count.
