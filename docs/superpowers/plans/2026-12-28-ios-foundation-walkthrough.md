# iOS walk-through results

Date: 2026-12-28. Devices: iPhone and iPad simulators on iOS 26.5.

Every screen that iOS can reach was opened in all three apps, in the light and the dark theme. A
row says pass only when the screen was opened and its picture looked at. A row can cover a screen
and the sheets that belong to it. The checklist comes from the navigation graph that `:navgraph`
writes for each app, minus the screens that are hidden on iOS.

- **iPhone:** 134 rows passed, none failed.
- **iPad:** 103 rows passed, none failed.
- **Seen on an earlier build:** some states were seen on a build from earlier that day and not again on
  the final one. Their rows say so.
- **After the full walk:** a last round of fixes changed the novel reader's taps, some labels and one
  back button. The novel reader, one statistic, Exceptions, the reader bar editor and the Release
  import were checked again after it. The other screens were not.
- **Compose version:** the walk ran on Compose Multiplatform 1.14.0-alpha01. The apps now use 1.13.0,
  and only the screens under "Repeated on Compose 1.13" were opened again.
- **Not checked:** listed at the end of each table and under "What is left".

The titles, covers and chapters came from small test scripts, and one real run used
`example_manga.js` from GitHub.

## Repeated on Compose 1.13

After develop was merged, these were opened again in the light theme, with the bundled example
extension. All three apps ran on the iPhone, and MangaWorld also ran on the iPad. All passed, with
one thing to watch: after one swipe back, AnimeWorld's Browse showed its loading indicator for a
moment. It didn't come back in two more tries, so the cause isn't known.

- Launch and Browse
- The source chooser, a bottom sheet, opened and closed by a tap outside it
- Details and its menu
- The manga and novel readers, with and without the bars. AnimeWorld shows its message about playback.
- Settings, Appearance, Behavior, Library, Sources & Extensions, and Extensions
- Favorites, empty
- The swipe from the edge: reader to Details, Details to Browse, and out of each settings page
- Onboarding: the first page was looked at, on the iPad only

The dark theme and every other screen were not repeated on 1.13.

## MangaWorld

| Screen | Theme | Device | Result | Note |
|---|---|---|---|---|
| Onboarding, every step | light, dark | iPhone | pass | The reader preview no longer shows Translate. |
| Browse | light, dark | iPhone | pass | Real covers load. The source picker has a label for VoiceOver now. |
| Source chooser | light, dark | iPhone | pass |  |
| Quick actions | light, dark | iPhone | pass |  |
| Daily overview | light, dark | iPhone | pass |  |
| Daily overview settings | light, dark | iPhone | pass |  |
| Details | light, dark | iPhone | pass | The smudge behind the favorite button is gone. |
| Details menu, Add to lists, share sheet | light, dark | iPhone | pass |  |
| Favorites, overview and library | light, dark | iPhone | pass |  |
| Global Search | light, dark | iPhone | pass |  |
| Search one source | light, dark | iPhone | pass |  |
| History | light, dark | iPhone | pass |  |
| Bookmarks | light, dark | iPhone | pass |  |
| Notes, and one note | light, dark | iPhone | pass |  |
| Dictionary, one entry, and the form | light, dark | iPhone | pass | The list and the form: final build. A saved entry: seen on an earlier build that day, not on the final one. |
| Lists, one list, and a new list | light, dark | iPhone | pass | Export wrote a folder instead of a file. Fixed here, then checked again. |
| Import lists | light, dark | iPhone | pass | Fixed here, then checked again. It crashed as soon as a file was picked. |
| Saved notifications, and Catch up | light, dark | iPhone | pass | A full list and Catch up: seen on an earlier build that day, not on the final one. |
| URL Opener | light, dark | iPhone | pass |  |
| Tips & Gestures | light, dark | iPhone | pass | The list: final build. The Try pages work: seen on an earlier build that day, not on the final one. |
| Settings, and settings search | light, dark | iPhone | pass |  |
| Library | light, dark | iPhone | pass |  |
| Discover | light, dark | iPhone | pass |  |
| Sources & Extensions | light, dark | iPhone | pass | View Source in Browser is hidden for script sources, which have no website. |
| Source Order | light, dark | iPhone | pass |  |
| Extensions, and importing one | light, dark | iPhone | pass |  |
| Appearance | light, dark | iPhone | pass |  |
| Theme & Colors | light, dark | iPhone | pass |  |
| Blur | light, dark | iPhone | pass |  |
| Behavior | light, dark | iPhone | pass |  |
| Layout | light, dark | iPhone | pass |  |
| Content & Reading | light, dark | iPhone | pass |  |
| Privacy & Security, and Incognito Sources | light, dark | iPhone | pass |  |
| Data Management | light, dark | iPhone | pass |  |
| Account, and one statistic | light, dark | iPhone | pass |  |
| About | light, dark | iPhone | pass | Libraries Used is hidden. See what is left. |
| App Info | light, dark | iPhone | pass |  |
| Update | light, dark | iPhone | pass |  |
| Release notes, and one release | light, dark | iPhone | pass |  |
| Diagnostics | light, dark | iPhone | pass |  |
| Exceptions | light, dark | iPhone | pass | A missing connection is named as such now. |
| Developer | light, dark | iPhone | pass | Debug Menu is hidden. It crashed. |
| Color Helper | light, dark | iPhone | pass |  |
| Manga reader, list | light, dark | iPhone | pass | The status bar hides with the bars now. |
| Manga reader, pager, flip and curl | light, dark | iPhone | pass | Seen on an earlier build that day, not on the final one. |
| Reader chapters, page grid, reader type and settings | light, dark | iPhone | pass | Seen on an earlier build that day, not on the final one. |
| Reader bar editor | light, dark | iPhone | pass | Translate is left out, because the reader can't translate here. |
| Browse | light, dark | iPad, portrait and landscape | pass | |
| Details | light, dark | iPad, portrait and landscape | pass | |
| Favorites | light, dark | iPad, portrait and landscape | pass | |
| Settings | light, dark | iPad, portrait and landscape | pass | |
| Library | light, dark | iPad, portrait | pass | |
| History | light, dark | iPad, portrait | pass | |
| Bookmarks | light, dark | iPad, portrait | pass | |
| Notes | light, dark | iPad, portrait | pass | |
| Dictionary | light, dark | iPad, portrait | pass | |
| Lists | light, dark | iPad, portrait and landscape | pass | |
| Saved notifications | light, dark | iPad, portrait and landscape | pass | |
| Discover | light, dark | iPad, portrait | pass | |
| URL Opener | light, dark | iPad, portrait | pass | |
| Tips & Gestures | light, dark | iPad, portrait | pass | |
| Sources & Extensions | light, dark | iPad, portrait | pass | |
| Source Order | light, dark | iPad, portrait | pass | |
| Extensions | light, dark | iPad, portrait and landscape | pass | |
| Appearance | light, dark | iPad, portrait | pass | |
| Theme & Colors | light, dark | iPad, portrait | pass | |
| Blur | light, dark | iPad, portrait | pass | |
| Behavior | light, dark | iPad, portrait | pass | |
| Layout | light, dark | iPad, portrait | pass | |
| Content & Reading | light, dark | iPad, portrait | pass | |
| Daily overview settings | light, dark | iPad, portrait | pass | |
| Privacy & Security | light, dark | iPad, portrait | pass | |
| Data Management | light, dark | iPad, portrait | pass | |
| Account | light, dark | iPad, portrait | pass | |
| About | light, dark | iPad, portrait | pass | |
| Update | light, dark | iPad, portrait | pass | |
| Release notes | light, dark | iPad, portrait | pass | |
| Diagnostics | light, dark | iPad, portrait | pass | |
| Developer | light, dark | iPad, portrait | pass | |
| Reader | light, dark | iPad, portrait and landscape | pass | |
| Exceptions | light, dark | iPad, portrait | pass | |
| Share sheet | light, dark | iPad, portrait and landscape | pass | Landscape: seen on an earlier build that day, not on the final one. |
| Global Search | light, dark | iPad, landscape | pass | |
| The other settings pages | | iPad, landscape | not checked | Their layout is the portrait one, wider. |
| Screens in the iPhone list that aren't named for iPad | | iPad | not checked | Outside what this step asked for on iPad. |

## NovelWorld

| Screen | Theme | Device | Result | Note |
|---|---|---|---|---|
| Onboarding, every step | light, dark | iPhone | pass |  |
| Browse | light, dark | iPhone | pass | Real covers load. The source picker has a label for VoiceOver now. |
| Source chooser | light, dark | iPhone | pass |  |
| Quick actions | light, dark | iPhone | pass |  |
| Daily overview | light, dark | iPhone | pass |  |
| Daily overview settings | light, dark | iPhone | pass |  |
| Details | light, dark | iPhone | pass | The smudge behind the favorite button is gone. |
| Details menu, Add to lists, share sheet | light, dark | iPhone | pass |  |
| Favorites, overview and library | light, dark | iPhone | pass |  |
| Global Search | light, dark | iPhone | pass |  |
| Search one source | light, dark | iPhone | pass |  |
| History | light, dark | iPhone | pass |  |
| Bookmarks | light, dark | iPhone | pass |  |
| Notes, and one note | light, dark | iPhone | pass |  |
| Dictionary, one entry, and the form | light, dark | iPhone | pass | The list and the form: final build. A saved entry: seen on an earlier build that day, not on the final one. |
| Lists, one list, and a new list | light, dark | iPhone | pass | Export wrote a folder instead of a file. Fixed here, then checked again. |
| Import lists | light, dark | iPhone | pass | Fixed here, then checked again. It crashed as soon as a file was picked. |
| Saved notifications, and Catch up | light, dark | iPhone | pass | A full list and Catch up: seen on an earlier build that day, not on the final one. |
| URL Opener | light, dark | iPhone | pass |  |
| Tips & Gestures | light, dark | iPhone | pass |  |
| Settings, and settings search | light, dark | iPhone | pass |  |
| Library | light, dark | iPhone | pass |  |
| Discover | light, dark | iPhone | pass |  |
| Sources & Extensions | light, dark | iPhone | pass | View Source in Browser is hidden for script sources, which have no website. |
| Source Order | light, dark | iPhone | pass |  |
| Extensions, and importing one | light, dark | iPhone | pass |  |
| Appearance | light, dark | iPhone | pass |  |
| Theme & Colors | light, dark | iPhone | pass |  |
| Blur | light, dark | iPhone | pass |  |
| Behavior | light, dark | iPhone | pass |  |
| Layout | light, dark | iPhone | pass |  |
| Content & Reading | light, dark | iPhone | pass |  |
| Privacy & Security, and Incognito Sources | light, dark | iPhone | pass |  |
| Data Management | light, dark | iPhone | pass |  |
| Account, and one statistic | light, dark | iPhone | pass |  |
| About | light, dark | iPhone | pass | Libraries Used is hidden. See what is left. |
| App Info | light, dark | iPhone | pass | Seen on an earlier build that day, not on the final one. |
| Update | light, dark | iPhone | pass |  |
| Release notes, and one release | light, dark | iPhone | pass |  |
| Diagnostics | light, dark | iPhone | pass |  |
| Exceptions | light, dark | iPhone | pass | Opened empty. The filled list and one error were checked in MangaWorld. |
| Developer | light, dark | iPhone | pass | Debug Menu is hidden. It crashed. |
| Color Helper | light, dark | iPhone | pass |  |
| Novel reader | light, dark | iPhone | pass | The text starts below the top bar, the status bar hides with the bars, a tap where a hidden bar was brings the bars back, and the settings button is gone because it opened nothing. |
| Browse | light, dark | iPad, portrait and landscape | pass | |
| Details | light, dark | iPad, portrait and landscape | pass | |
| Favorites | light, dark | iPad, portrait and landscape | pass | |
| Settings | light, dark | iPad, portrait and landscape | pass | |
| Library | light, dark | iPad, portrait | pass | |
| History | light, dark | iPad, portrait | pass | |
| Bookmarks | light, dark | iPad, portrait | pass | |
| Notes | light, dark | iPad, portrait | pass | |
| Dictionary | light, dark | iPad, portrait | pass | |
| Lists | light, dark | iPad, portrait and landscape | pass | |
| Saved notifications | light, dark | iPad, portrait and landscape | pass | |
| Discover | light, dark | iPad, portrait | pass | |
| URL Opener | light, dark | iPad, portrait | pass | |
| Tips & Gestures | light, dark | iPad, portrait | pass | |
| Sources & Extensions | light, dark | iPad, portrait | pass | |
| Source Order | light, dark | iPad, portrait | pass | |
| Extensions | light, dark | iPad, portrait and landscape | pass | |
| Appearance | light, dark | iPad, portrait | pass | |
| Theme & Colors | light, dark | iPad, portrait | pass | |
| Blur | light, dark | iPad, portrait | pass | |
| Behavior | light, dark | iPad, portrait | pass | |
| Layout | light, dark | iPad, portrait | pass | |
| Content & Reading | light, dark | iPad, portrait | pass | |
| Daily overview settings | light, dark | iPad, portrait | pass | |
| Privacy & Security | light, dark | iPad, portrait | pass | |
| Data Management | light, dark | iPad, portrait | pass | |
| Account | light, dark | iPad, portrait | pass | |
| About | light, dark | iPad, portrait | pass | |
| Update | light, dark | iPad, portrait | pass | |
| Release notes | light, dark | iPad, portrait | pass | |
| Diagnostics | light, dark | iPad, portrait | pass | |
| Developer | light, dark | iPad, portrait | pass | |
| Reader | light, dark | iPad, portrait and landscape | pass | |
| Global Search | light, dark | iPad, landscape | pass | |
| The other settings pages | | iPad, landscape | not checked | Their layout is the portrait one, wider. |
| Screens in the iPhone list that aren't named for iPad | | iPad | not checked | Outside what this step asked for on iPad. |

## AnimeWorld

| Screen | Theme | Device | Result | Note |
|---|---|---|---|---|
| Onboarding, every step | light, dark | iPhone | pass |  |
| Browse | light, dark | iPhone | pass | Real covers load. The source picker has a label for VoiceOver now. |
| Source chooser | light, dark | iPhone | pass |  |
| Quick actions | light, dark | iPhone | pass |  |
| Daily overview | light, dark | iPhone | pass |  |
| Daily overview settings | light, dark | iPhone | pass |  |
| Details | light, dark | iPhone | pass | The smudge behind the favorite button is gone. Tapping an episode says playback isn't available yet and stays on the page. |
| Details menu, Add to lists, share sheet | light, dark | iPhone | pass |  |
| Favorites, overview and library | light, dark | iPhone | pass |  |
| Global Search | light, dark | iPhone | pass |  |
| Search one source | light, dark | iPhone | pass |  |
| History | light, dark | iPhone | pass |  |
| Bookmarks | light, dark | iPhone | pass |  |
| Notes, and one note | light, dark | iPhone | pass |  |
| Dictionary, one entry, and the form | light, dark | iPhone | pass | The list and the form: final build. A saved entry: seen on an earlier build that day, not on the final one. |
| Lists, one list, and a new list | light, dark | iPhone | pass | Export wrote a folder instead of a file. Fixed here, then checked again. |
| Import lists | light, dark | iPhone | pass | Fixed here, then checked again. It crashed as soon as a file was picked. |
| Saved notifications, and Catch up | light, dark | iPhone | pass | A full list and Catch up: seen on an earlier build that day, not on the final one. |
| URL Opener | light, dark | iPhone | pass |  |
| Tips & Gestures | light, dark | iPhone | pass |  |
| Settings, and settings search | light, dark | iPhone | pass |  |
| Library | light, dark | iPhone | pass |  |
| Discover | light, dark | iPhone | pass |  |
| Sources & Extensions | light, dark | iPhone | pass | View Source in Browser is hidden for script sources, which have no website. |
| Source Order | light, dark | iPhone | pass |  |
| Extensions, and importing one | light, dark | iPhone | pass |  |
| Appearance | light, dark | iPhone | pass |  |
| Theme & Colors | light, dark | iPhone | pass |  |
| Blur | light, dark | iPhone | pass |  |
| Behavior | light, dark | iPhone | pass |  |
| Layout | light, dark | iPhone | pass |  |
| Content & Reading | light, dark | iPhone | pass |  |
| Privacy & Security, and Incognito Sources | light, dark | iPhone | pass |  |
| Data Management | light, dark | iPhone | pass |  |
| Account, and one statistic | light, dark | iPhone | pass |  |
| About | light, dark | iPhone | pass | Libraries Used is hidden. See what is left. |
| App Info | light, dark | iPhone | pass | Seen on an earlier build that day, not on the final one. |
| Update | light, dark | iPhone | pass |  |
| Release notes, and one release | light, dark | iPhone | pass |  |
| Diagnostics | light, dark | iPhone | pass |  |
| Exceptions | light, dark | iPhone | pass | Opened empty. The filled list and one error were checked in MangaWorld. |
| Developer | light, dark | iPhone | pass | Debug Menu is hidden. It crashed. |
| Color Helper | light, dark | iPhone | pass |  |
| Browse | light, dark | iPad, portrait and landscape | pass | |
| Details | light, dark | iPad, portrait and landscape | pass | |
| Favorites | light, dark | iPad, portrait and landscape | pass | |
| Settings | light, dark | iPad, portrait and landscape | pass | |
| Library | light, dark | iPad, portrait | pass | |
| History | light, dark | iPad, portrait | pass | |
| Bookmarks | light, dark | iPad, portrait | pass | |
| Notes | light, dark | iPad, portrait | pass | |
| Dictionary | light, dark | iPad, portrait | pass | |
| Lists | light, dark | iPad, portrait and landscape | pass | |
| Saved notifications | light, dark | iPad, portrait and landscape | pass | |
| Discover | light, dark | iPad, portrait | pass | |
| URL Opener | light, dark | iPad, portrait | pass | |
| Tips & Gestures | light, dark | iPad, portrait | pass | |
| Sources & Extensions | light, dark | iPad, portrait | pass | |
| Source Order | light, dark | iPad, portrait | pass | |
| Extensions | light, dark | iPad, portrait and landscape | pass | |
| Appearance | light, dark | iPad, portrait | pass | |
| Theme & Colors | light, dark | iPad, portrait | pass | |
| Blur | light, dark | iPad, portrait | pass | |
| Behavior | light, dark | iPad, portrait | pass | |
| Layout | light, dark | iPad, portrait | pass | |
| Content & Reading | light, dark | iPad, portrait | pass | |
| Daily overview settings | light, dark | iPad, portrait | pass | |
| Privacy & Security | light, dark | iPad, portrait | pass | |
| Data Management | light, dark | iPad, portrait | pass | |
| Account | light, dark | iPad, portrait | pass | |
| About | light, dark | iPad, portrait | pass | |
| Update | light, dark | iPad, portrait | pass | |
| Release notes | light, dark | iPad, portrait | pass | |
| Diagnostics | light, dark | iPad, portrait | pass | |
| Developer | light, dark | iPad, portrait | pass | |
| Global Search | light, dark | iPad, landscape | pass | |
| The other settings pages | | iPad, landscape | not checked | Their layout is the portrait one, wider. |
| Screens in the iPhone list that aren't named for iPad | | iPad | not checked | Outside what this step asked for on iPad. |

## The Release build

Done with MangaWorld on the iPhone simulator, with the final code.

| Step | Result |
|---|---|
| A new install shows the empty state in Browse, with a button that leads to Extensions | pass |
| Extensions is empty and offers Import extension | pass |
| Import `example_manga.js` by its GitHub link | pass |
| Import a `.ts` file with the file picker | pass |
| Read a chapter | pass |
| Close and reopen the app: the source is still there | pass |
| Import version 2.0.0 of the same source: it asks, then replaces it | pass |
| Remove it, close and reopen the app: it is gone | pass |

The button in Browse says "Add extensions" and opens the Extensions screen. "Import extension" is
the button there.

## Other checks

| Check | Result | Note |
|---|---|---|
| Launch with no network | pass | Tested with a source whose address can't be reached, so the Mac's own network stayed on. The error shows within 3 seconds and the app stays usable. |
| Launch with a server that never answers | pass after a fix | It kept loading for more than 35 seconds. It now gives up after 15 seconds of silence. Seen on an earlier build that day, not on the final one. |
| Swipe back from the reader to Details | pass | |
| The keyboard never covers a search field | pass | |
| Largest text size | pass | Titles in the grid are cut off sooner. Seen on an earlier build that day, not on the final one. |
| Turning the device in the reader | pass | iPad: final build. iPhone: seen on an earlier build that day, not on the final one. |
| The status bar follows the app's own theme | pass | |
| Share sheet on iPhone and iPad | pass | The sheet: final build. Sending a link, a picture, and saving to Files: seen on an earlier build that day, not on the final one. |
| Copying a link, opening a link | pass | |
| 24-hour clock | pass | Except in Exceptions, see below. |
| Reading a QR code from a picture | fails | On the iOS 26.5 simulator it no longer crashes, but it finds no code. Scanning stays hidden. Try it on a real device. |

## What is left

**Needs your decision**

- **Reader bar over the page (MangaWorld).** The bar's text is hard to read over a dark page in the
  light theme and over a light page in the dark theme, and the chapter heading shows through the top
  bar. The code is shared with Android, so it looks the same there. Options: a tinted bar, a soft
  shade behind the bar, or text that follows the page's brightness. I would pick the tinted bar.
- **NovelWorld doesn't mark the first chapter you open as read.** Every platform does this.
- **AnimeWorld says "Chapters" and "Last Read".** Every platform does this.

**Has to be done before a public release**

- **Libraries Used is hidden on iOS**, because the list isn't generated for iOS yet. Many licenses
  ask for that credit.

**Small things, the same on every platform**

- A chapter that can't be loaded opens an empty reader without a message.
- Times in Exceptions always use AM and PM.
- Errors from script sources don't say which source they came from.
- URL Opener starts on a random source.
- The page that opens when a link can't be opened is empty.
- Dictionary shows the date an entry was added as a long number.
- Account shows a daily average even with no chapters read.
- NovelWorld and AnimeWorld have a double gap in Settings, where the reader settings are missing.

**Small things on iOS**

- The Wallpaper color has no wallpaper to read, so it uses the default purple.
- The caption under a shared QR code points to Scan QR Code, which is hidden on iOS.
- Image Loader in the reader settings has only one choice.
- Settings search on iPhone closes with its Back arrow, not with a swipe from the edge.

**Not checked**

- A real iPhone or iPad. Everything here ran in simulators.
- The Save button in Exceptions. The page itself was checked.
- In the Release build: the 15-second limit, the error wording, and importing and exporting lists.
  Those were checked in Debug builds.
- iPad: the settings pages in landscape, and the screens each table names.
- "What's new after an update": only Android opens it.
- The import page for a single list: nothing opens it on any platform.
