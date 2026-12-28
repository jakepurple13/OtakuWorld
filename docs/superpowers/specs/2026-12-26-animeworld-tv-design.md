# AnimeWorld TV

Status: approved 2026-12-26.
Mockup (the visual reference): https://claude.ai/artifact/L1T4bzNuDz6nzCEjuPAVCG, set to **Side menu** and **Spotlight**.

Lines marked *(my call)* were decided by the author of this document, not by the user.

## What and why

The user wants AnimeWorld TV working again, in Compose, with all of AnimeWorld's features adapted for a
TV and a remote. The old `animeworldtv` module is commented out in `settings.gradle.kts`. It is mostly
Leanback, uses the removed Glide/`anime_sources` setup, and its last real work was years ago.

Done means: someone installs one APK on an Android TV or Google TV device, brings their setup over from the
phone without typing, finds an episode, and watches it, using only the remote.

## Goals

- Every AnimeWorld feature is on the TV, changed for the remote, or listed below as left out.
- The phone app can link to the TV app while the TV app is open: first setup, play on TV, remote control, typing.
- Up next and Continue watching are in the first version.
- Smooth on slow TV chips.

## Non-goals

- Opening the TV app from the phone while it is closed. Google Cast Connect does this only for Play Store
  installs (or TVs whose serial number is registered), and AnimeWorld is sideloaded from GitHub.
- AniList, MyAnimeList and Kitsu tracking. The mockup shows it, but it isn't on `develop` yet. The TV gets it in a
  follow-up once it is *(my call)*.
- PIN lock (later version). Until then, locked lists don't appear on the TV, and Settings has no lock options.
- Casting from the TV to other devices.
- Android TV's own home screen rows (Watch Next). Possible later.
- Manga and novel TV apps, tvOS, and Fire TV-specific work.
- Rebuilding phone or desktop screens.

## Must not happen

- A focus trap, or a screen that opens with nothing focused.
- Text entry as the only way to do a first-run step.
- Another person on the same Wi-Fi controlling the TV or reading what the phone sends.
- Changes to how phone casting to Chromecast works today.

## Approaches considered

**App structure**
1. *Repair the Leanback screens.* They aren't Compose, and they call APIs that no longer exist. Rejected.
2. *One APK for phone and TV.* One download, but the phone app would carry TV UI and libraries, and every shared
   screen would need two forms. Rejected.
3. **Keep the existing `animeworldtv` module and replace its screens with Compose over the shared code.** The user's
   choice: no new module. The TV has its own screens and reuses repositories, databases, extension loading, workers,
   settings and view models. More screens to write, but the phone app stays mostly untouched.

**Phone to TV**
1. *Cast Connect.* Rejected, see Non-goals.
2. *Own link plus a way to launch the closed app* (overlay permission or the unofficial Android TV remote
   protocol). Fragile. Dropped by the user.
3. **Link only while the TV app is open; the TV hosts a Ktor server.** The user's choice.

**Layout**, picked by the user from the mockup: side menu over top tabs, Spotlight over Shelves.

## Structure

- No new Gradle module is created. The existing `:animeworldtv` is turned back on: Android application, `otaku-application` plugin, `com.programmersbox.animeworldtv`,
  same two flavors (`noFirebase`, `full`), minSdk 28 like the other apps. Package and app ID stay as they were.
- It depends on `:kmpuiviews:shell`, `:animeworld:shared`, `:source_utilities:aniyomi`,
  `:source_utilities:cloudstream`, `:favoritesdatabase`, `:favoritesdatabase:supabase-integration`,
  `:sharedutils`, `:UIViews` (for `OtakuApp` and `GenericInfo`).
- `GenericAnimeTv` is its `GenericInfo`, registered in Koin like `GenericAnime`. Shared anime parts of
  `GenericAnime` that both need move to `:animeworld:shared`; the rest is not refactored.
- UI uses `androidx.tv:tv-material` (already in the catalog, 1.1.0) and standard lazy layouts. Phone Material 3
  composables are not used on TV screens, because they have no TV focus styling.
- Navigation3 with Koin's `navigation<Key>` DSL. The TV reuses the existing `NavKey`s from `Screen` where the
  destination is the same thing, and registers its own entries. The phone screens for those keys are registered by
  `buildKmpGraph()`, which `kmpModule` always includes, so plan 1 first splits the graph out of `AppModule`. The other
  apps keep loading it and must not change.
- View models are reused as they are. Where one has phone-only parts, the shared part is extracted, not copied.
  The known case is `VideoViewModel`, which mixes playback, resume and subtitles with battery and pinch zoom.
- The link protocol (messages and their serialization) lives in `:animeworld:shared` commonMain, so the phone and
  TV can't drift apart. The server lives in `:animeworldtv`, the client in `:animeworld:shared` androidMain.
- In `animeworldtv`, the module folder, manifest, banner, icon and app ID stay. Leanback activities, fragments, layouts
  and dependencies are removed as their Compose screens replace them. The unfinished files in its `compose` package are
  reused where they still fit.

## Look and focus

- Dark only *(my call)*. Default colors are crimson from the TV banner on near-black; the app's existing theme
  choices also apply. No blur: minSdk 28 TVs can't do it, and newer ones are slow at it. Backgrounds are gradients
  made from cover colors.
- Safe area: 48 dp left and right, 28 dp top and bottom.
- Focus: cards grow to 1.08 with a white outline; buttons and rows invert to near-white.
- Every screen sets a first focus. Rows remember their last focused item. Going back restores focus to the item
  that opened the screen. Lazy items use `Modifier.animateItem()`.
- Left from the content opens the side menu over the page. Back on a top-level screen goes to Home; Back on Home
  opens the side menu; Back again leaves the app.
- Hold OK on a cover or episode opens its menu in a panel on the right. All choices use that same panel.
- Motion follows the mockup's Motion section, including the Compose APIs named there.
- Sources give a portrait cover, episode names and dates only. No screen may assume episode thumbnails or
  landscape art.

## Screens

The mockup shows each one. Behavior that the pictures don't show:

| Area | Notes |
|---|---|
| Home | Rows: Continue watching, New episodes in your favorites, Recent on the current source, then one row per custom list that isn't locked. Empty rows are hidden. The spotlight follows focus after 150 ms. With no source installed, Home shows a button to add one. |
| Browse | One source, Recent or Popular, loads more when scrolling. Source picker in the panel. |
| Search | Global search with best match and per-source rows (same view model as phone). On-screen letters, voice through the system speech recognizer when present, hardware keyboard, and typing from the phone. |
| Details | Actions left, episode list right. Ranges of 24 for long shows. Favorite, lists, notes, moods, other sources, translate, open on phone. |
| Play | `EpisodeLoader` as is: panel only for two or more streams, then the full-screen loading step, then the player. |
| Player | See below. |
| Library | Favorites, Lists, History, Bookmarks and notes. |
| Updates | Timeline, Check now, errors, daily overview. |
| Downloads | Queue and saved episodes, free space, internal storage or a USB drive. See Downloads below. |
| Settings | Two panes. Same settings as phone minus those listed under Left out. |
| Extensions | Catalog, installed, repos, source preferences. Android asks to confirm each Aniyomi extension (an APK). CloudStream plugins install without a prompt. |
| Account | Sync sign-in, from the phone or typed. |
| App update | Existing update flow with a TV screen and the TV APK's file name. |
| Screensaver | Existing cover carousel, clock and stats, as a TV Daydream. |

**Changed for TV:** swipes become Hold OK; the TV shows QR codes and the phone scans; upscaling is off by default and
offered only when `UpscalingSupport` allows it; on-device AI only where a model runs, otherwise the existing
template text; quick actions are folded into Updates and Settings.

**Left out:** cast sender, brightness and volume drags, pinch zoom, battery alert, floating bar, widget, blur settings,
QR scanner, biometrics, web view (links open on the phone by QR), navigation-map debug screen.

## Player

- Media3 with a Compose surface. Styles Classic, Floating and Cinematic, as on phone. Sized for TV.
- Bars hidden: left/right jump 10 s and repeated presses add up; OK pauses; up shows the bars; down opens the
  episode panel; Back leaves. Bars shown: they hide after 5 s; Back hides them.
- Subtitles, audio track, picture size, speed, upscaling and server in the right panel, applied live.
- Marks watched at 90%, as on phone.

**Up next.** When the remaining time is 30 s or less, a card counts down 10 s and then plays the next episode.
"Stay" cancels for this episode. If the show's list has no next episode, nothing appears. A setting
"Autoplay next episode" (on) turns it off. The next stream uses the same source label as the current one if it is
offered; otherwise the server panel opens. *(Times and matching are my call.)*
Next and previous follow the show's episode order from oldest to newest, whatever the list's display order is.

**Continue watching.** A new table in `HistoryDatabase` stores, per show: item URL, source, title, cover, episode
URL and name, position, duration and time. One row per show, the latest episode. The player writes it while playing,
on pause and on exit. At 90% the row moves to the next episode at position 0, or is removed if there is none.
Removing a title from the row deletes its entry. The phone app writes the table too, because the player code is shared,
but the phone gets no new screen. Syncing this table through Supabase is not in this version; the phone link sends it
during setup. *(All my call.)*

## Downloads

Saved in the app's own folder, on internal storage or on a USB drive, so no storage permission is needed and the
existing file-based download code is reused. The cost: uninstalling the app deletes the episodes, and the Downloads
screen says so. *(My call.)*

## Phone link

**Server.** Ktor server (CIO engine) with WebSockets, new dependencies on the existing Ktor version. It runs only while
the TV app is in the foreground, on the local network address, on a free port. It announces itself with Android NSD
as `_animeworld._tcp`, with the TV's name and a random device ID.

**Pairing.** The TV shows a QR code with its address, port, device ID, and a one-time code valid for 5 minutes. The phone
scans it with the existing scanner, which learns this new code type. The phone gets a long random token, stored on both
sides. Every other request needs the token. The TV's settings list paired phones and can remove them. Unpaired
devices can do nothing except pair with a valid code.

**Encryption.** Traffic includes sync logins, so plain HTTP is not enough. The QR code also carries a random secret; the
message bodies are encrypted with a key derived from it (AES-GCM), and the token is never sent in the clear.
*(My call.)* The exception is video: a file downloaded on the phone streams from `CastMediaServer` over plain HTTP
behind a random address, as it does for Chromecast today.

**What it carries**

1. *Setup.* The phone sends the chosen parts of a normal backup (existing `Zipper` format), the installed extension list
   with repos, the Supabase project details and sign-in (see Supabase sync), and Continue watching. The TV restores the backup and
   installs CloudStream plugins itself, and shows the Aniyomi extensions to install, one confirmation each. Extensions that no repo offers are listed as missing.
2. *Play on TV.* Same content as today's `CastRequest`: titles, cover, stream URL, headers, subtitles, position, plus
   item URL, episode URL and source, so resume, history and Up next work. The TV plays the original URL itself.
   Files downloaded on the phone are streamed from the phone's existing `CastMediaServer`.
   If the TV has no extension for that source, the video still plays, but there is no Up next.
3. *Remote control.* Play, pause, seek, subtitle track, stop. The TV pushes state once a second and on change.
4. *Typing.* When a text field is focused on the TV, the phone can show a field that fills it.

**On the phone.** Paired TVs that are open are listed in the cast picker above the Chromecast devices. The existing
remote screen and mini bar control either kind. This needs a common interface over `CastController` and the new client;
Chromecast behavior doesn't change. Phones without the TV app see no difference except a "Link a TV" row.

**Failure cases.** TV app closed or Wi-Fi lost during playback: the TV keeps playing if it can, the phone shows
"Disconnected from TV" and reconnects when the TV is found again. Address changed: found again by device ID.
Different app versions: the first message has a protocol version; a mismatch says which app to update.
Setup interrupted: already restored parts stay, and it can be run again without duplicates.

## Supabase sync

In the first version, required by the user. The TV uses the existing `:favoritesdatabase:supabase-integration` module:
same sync engine, realtime, workers and backup.

- The TV shares data with the phone. Rows are separated by `SupabaseAppId`, which is made from
  `AppConfig.appName.lowercase()`. The TV must use `animeworld`, whatever its display name is. Otherwise the TV would
  sync to its own empty set of data.
- Setup from the phone sends the project URL, anon key and sync settings (the existing QR data, which holds no login).
  The phone also asks for the account password and sends it with the email over the encrypted link. The TV signs in
  with it as its own session and doesn't store the password *(my call)*.
  The phone's session token is never copied, because two devices refreshing one token sign each other out.
- Setup on the TV: the same fields typed by remote, or filled from the phone through Typing.
- Sign-in: email and password, or creating an account. Sign-in methods that need a browser or Credential Manager are
  not on the TV *(my call)*.
- Settings, Account and sync: status, last sync, Sync now, sync settings, sign out, and the schema-out-of-date message
  with a QR code to the migration page.
- Only what syncs today is synced. No new Supabase tables or migrations (the user's decision), so Continue watching
  stays on each device. Sync has to work on Ethernet as well as Wi-Fi.
- If both a phone backup and sync are chosen during setup, the backup is restored first, then the first sync runs.

## Build, CI and release

- `:animeworldtv` returns to `settings.gradle.kts` and `ci/module-graph.json`.
- `animeworldtv_build.yaml` is fixed and re-enabled in the release workflow: arm64-v8a and armeabi-v7a, since many TVs
  are 32-bit. The full flavor needs its Firebase file; if the secret is missing, only noFirebase ships.
- Changelog, README, and a help-site page about installing on a TV and linking a phone.

## Testing

- Unit tests: protocol round trip, pairing expiry and rejection, token checks, encryption, next/previous episode,
  Up next timing, Continue watching rules and its migration, TV app view-model logic.
- Compose UI tests for focus: first focus, row memory, focus after Back, no trap, for each screen type.
- By hand on an Android TV emulator and one real TV, only after asking the user first. Phone link: a real phone and TV.

## Order of work

One design, five plans. Each ends with something that runs.

1. **Watch something:** existing module building again, theme, side menu, focus, Browse, Details, loading, player.
2. **Home:** Home with Spotlight, Continue watching, Up next, Search.
3. **Library:** Favorites, lists, history, notes, updates, daily overview, downloads.
4. **Phone link:** server, pairing, first run, setup transfer, play on TV, remote, typing.
5. **The rest:** settings, extensions, account, app update, screensaver, CI, release, docs.

Until plan 5, extensions are installed through a plain list screen built in plan 1.

## Left to the builder

File layout, animation tuning, exact string wording, panel widths, error wording, endpoint names.
