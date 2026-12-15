# Custom reader bar (MangaWorld)

Date: 2026-12-15
Mockup: `docs/mockups/custom-reader-bar.html` (v3, approved),
published at https://claude.ai/artifact/HnKznoiD3garzbjbFZpBnD

## Intent

The manga reader's floating bar (`FloatingBottomBar` in `mangaworld/shared/.../reader/AppBars.kt`)
always shows Previous, Next, Chapters, Pages and Translate, in that order and in one style. The
user wants readers to choose which buttons show, where they sit, and how the bar looks, by
dragging buttons onto the bar in a settings screen.

## Decisions (from the mockup review)

- Up to **6 buttons** on the bar. Gap and Divider don't count. A 7th is refused.
- A **More menu** (⋯ at the end of the bar) holds extra buttons. It is an on/off switch per
  layout. Off: no ⋯, and anything in it goes back to Available.
- Every top-bar action can go on the floating bar. An action on the floating bar **or in its More
  menu leaves the top bar**, so nothing shows twice.
- **Separate layouts** for Phone, Tablet and Desktop. The editor only offers the layouts the
  device uses: the Android app has Phone and Tablet, the desktop app has Desktop only.
- This editor **replaces** the floating-action-button mode (`FloatingFloatingActionButton` and
  the "Use a Floating Bottom Bar in Reader" switch).
- **Gap** (empty space; in Split style it splits the bar into two islands, one Gap per layout)
  and **Divider** (a thin vertical line, any number).
- Presets ("Start from"): **Default** (Previous, Next, Chapters, Pages, Translate), Minimal,
  Divided, Translator, Split, Right hand, Left hand. Reset applies Default.
- Layouts are included in **backup and restore**, not in cloud sync.

## Non-goals

- AnimeWorld and NovelWorld readers.
- Customizing the top bar itself (it only loses actions that moved to the floating bar).
- Per-title layouts.
- A higher cap on tablet or desktop.

## Data

New messages in `datastore/mangasettings/src/commonMain/proto/manga_settings.proto`:

```proto
enum ReaderBarItem {
  Previous = 0; Next = 1; Chapters = 2; Pages = 3; Translate = 4;
  Bookmark = 5; PageGrid = 6; Settings = 7; EditPage = 8; Compare = 9;
  Bubbles = 10; Reload = 11; Dictionary = 12; Exit = 13; Gap = 14; Divider = 15;
}
enum ReaderBarStyle { Bar = 0; Toolbar = 1; Split = 2; }
enum ReaderBarShape { PillShape = 0; Soft = 1; Square = 2; } // PillShape: Wire forbids sharing PageIndicatorStyle.Pill
enum ReaderBarAlign { Center = 0; Start = 1; End = 2; }

message ReaderBarLayout {
  repeated ReaderBarItem items = 1;
  repeated ReaderBarItem more = 2;
  // Inverted so the proto3 default (false) keeps the More menu on.
  bool moreMenuOff = 3;
  ReaderBarStyle style = 4;
  bool hideLabels = 5;
  ReaderBarShape shape = 6;
  bool compact = 7;
  ReaderBarAlign align = 8;
}
```

`MangaSettings` gains `ReaderBarLayout phoneBar = 15; tabletBar = 16; desktopBar = 17;`.
Message fields have presence (Wire makes them nullable), so **unset means "use the default"**.
No migration step runs:

- Default for an unset layout = Default preset, minus Pages when the existing
  `hidePageNumberInBar` is true, and minus Translate on Desktop (desktop keeps 文A in the top bar).
- `useFloatingReaderBottomBar` (9) is removed and reserved. Users who had the FAB mode get the
  default bar.
- `hidePageNumberInBar` (14) stays, read only for the default above. The "Show in bar" switch in
  `PageNumberSettings` and onboarding now adds or removes Pages in the current device's layout.

Backup needs no new code: `MangaNewSettingsBackupProcessor` encodes the whole `MangaSettings`.
Manga settings have no cloud sync, so nothing to exclude.

`MangaNewSettingsHandling` gets `rememberReaderBarLayout(device)` and
`updateReaderBarLayout(device, transform)`, returning the resolved layout (default filled in).

## Layout rules (pure Kotlin, unit tested)

A `ReaderBarEditor` object of pure functions over `ReaderBarLayout`:

- `insert(item, zone, index)`, `move(from, to)`, `remove(index, zone)`.
- Cap: refuse a 7th counted item on the bar (returns the layout unchanged plus a `Full` result).
- Gap: at most one per layout. Gap and Divider never go in More.
- `setMoreMenu(false)` clears `more`.
- `available(layout, platform)` = all items minus those in use, minus items the platform lacks
  (EditPage is desktop only, from `ReaderPlatformActions.showEditPageButton`), plus Divider always.
- `topBarActions(layout)` = top-bar actions not in `items` or (when on) `more`.
- Tap-to-add from Available: to the bar if it has room, else More if on, else `Full`.

## Which layout the reader uses

New `ReaderPlatformActions.barDevices: List<ReaderBarDevice>`: Android `[Phone, Tablet]`,
desktop `[Desktop]`. On Android the reader picks by `LocalWindowSizeClass`: a Compact width or a
Compact height is Phone (so a phone in landscape keeps the Phone layout); anything else is
Tablet, so a foldable switches when opened. Desktop is always
Desktop, at any window size. The editor's device picker lists `barDevices` and starts on the
one in use; with one entry it shows a label instead of the picker.

## Reader

One `ReaderBar(layout, state, actions)` composable in `AppBars.kt` replaces `FloatingBottomBar`'s
fixed items and `FloatingFloatingActionButton`. It is used by the reader, the editor preview, the
Reader Settings preview and the onboarding preview.

- **Bar** style: today's `FloatingNavigationBar` with `NavigationBarItem`s, full width.
- **Toolbar** style: `HorizontalFloatingToolbar`, wrapped to its content, placed by `align`.
- **Split** style: two surfaces at the Gap, each blurred with `setBlurKind`.
- Labels on/off, shape (`extraLarge` / `large` / `small` corners), height 80 dp or 64 dp.
- Divider: 1 dp line, 40% of the bar's height. Gap: weight 1 in Bar and Split, 20 dp in Toolbar.
- ⋯ opens a `DropdownMenu` of the More items.
- Items keep today's behaviour: Translate keeps hold-for-options and `TranslateAnchor`; Chapters
  and Pages keep their live text; Previous and Next keep their enabled rules.
- An item that doesn't apply right now hides on the live bar: Translate with no translator
  (Android), Compare and Bubbles while translation is off, Bookmark on a downloaded chapter.
- `ReaderTopBar` takes the set of actions to show and drops the ones `topBarActions` excludes.
  Keyboard shortcuts keep working whatever is on the bar.

## Editor screen

A new **Reader bar** screen (NavKey in `mangaworld/shared`, registered in `MangaModule`), opened
from a row in Reader Settings and in the in-reader settings sheet. Both rows replace the old
floating-bar switch. Order, top to bottom, as in the mockup:

1. Device picker (or label).
2. Preview bar over a dimmed page: the real `ReaderBar`, and the drop target. Count "n / 6".
3. More menu switch, and its drop area (folds away when off).
4. Available: chips in a `FlowRow`.
5. Look: Style, Labels, Shape, Height, Position (Position only for Toolbar and Split).
6. Start from: preset chips. Reset in the app bar.

Changes save as they happen.

### Drag and drop

Custom, shared code for Android and desktop (no platform drag-and-drop):

- A `BarDragState` at the screen root holds the dragged item, its source and the pointer.
  Zones report their bounds and their items' bounds with `onGloballyPositioned`.
- Touch: long-press to pick up, so the screen still scrolls. Mouse: drag starts after a few dp.
- A ghost chip follows the pointer in an overlay, lifted (scale 1.08, shadow).
- The slot opens where the pointer is: insertion index from item centres (x on the bar,
  row-then-x in chip areas). The bar refuses a 7th item with a shake and a red count.
- Dropping outside every zone removes the item (back to Available).
- Accessibility and keyboard: each chip and bar item gets semantics custom actions
  (Add to bar, Move to More, Move left, Move right, Remove), and Enter on an Available chip adds it.

### Motion (shown in the mockup)

| Motion | Compose |
|---|---|
| Lift | `animateFloatAsState` scale + shadow on the ghost |
| Reflow | `Modifier.animateBounds(lookaheadScope)` on bar items and chips (`motionScheme.fastSpatialSpec()`) |
| Drop settle | `Animatable<Offset>` spring to the slot, then cross-fade into the real item |
| Bar full | keyframes on `translationX`; `animateColorAsState` on the count |
| More switch | `AnimatedVisibility(expandVertically + fadeIn)`; ⋯ enters via `animateBounds` |
| Style switch | `animateContentSize()` + `animateDpAsState(corner)` + `AnimatedVisibility(labels)` |
| Chapter swap, bar hide/show | unchanged |

## Removed

- `FloatingFloatingActionButton` and the helpers only it uses (`PreviousIconButton`,
  `GoBackIconButton`, `NextIconButton`) in `AppBars.kt`.
- Not touched: `BottomBar` and its `GoBackButton` / `PreviousButton` / `NextButton` are already
  unused (only a commented-out call in `ReaderSettings.kt`). Left as they are unless you want them gone.
- `rememberUseFloatingReaderBottomBar` and its three UI switches (Reader Settings, the in-reader
  sheet, onboarding). `ReaderSetupStepTest` loses its floating-bar cases.

## Testing

- Unit (`jvmTest`): every `ReaderBarEditor` rule above; default resolution (unset, with and
  without `hidePageNumberInBar`, desktop); `topBarActions`; device choice per size class.
- Datastore: round-trip a layout; an old `MangaSettings` with field 9 set decodes cleanly.
- Compose UI (`jvmTest`): editor drag from Available to the bar, reorder, drop outside, 7th
  refused, More switch off; the reader shows the configured items and the top bar drops them.
- Hand checks on Android phone, an unfolded or tablet emulator, and desktop.

## Resolved

1. Desktop default keeps 文A in the top bar (today's desktop); the desktop Default resolves to
   Previous, Next, Chapters, Pages. The Default preset and Reset on desktop give the same, so
   Reset always returns to what a new user sees.
