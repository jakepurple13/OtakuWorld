# Changelog

## [Unreleased]

_Compare: https://github.com/jakepurple13/OtakuWorld/compare/v34.0.0...develop_

### Highlights

- **iPhone and iPad apps.** MangaWorld, AnimeWorld, and NovelWorld now run on iOS 17 or newer.
  They are sideloaded, and have only been tested in simulators, not on a real device
- **Import your own JavaScript or TypeScript extensions** from a file or a link, in every app
  except AnimeWorld TV
- **AnimeWorld is now on Android TV and Google TV.** Find, watch, and download episodes using only the
  remote. Or link your phone to set the TV up, play episodes on it, and type.
  [How to install it](https://jakepurple13.github.io/OtakuWorld/setup/animeworld-tv/)
  ([#2825](https://github.com/jakepurple13/OtakuWorld/pull/2825), [#2826](https://github.com/jakepurple13/OtakuWorld/pull/2826),
  [#2827](https://github.com/jakepurple13/OtakuWorld/pull/2827), [#2830](https://github.com/jakepurple13/OtakuWorld/pull/2830),
  [#2831](https://github.com/jakepurple13/OtakuWorld/pull/2831), [#2833](https://github.com/jakepurple13/OtakuWorld/pull/2833))
- **NovelWorld runs LNReader plugins**, on Android and Desktop. Add a repo link, install a plugin, and
  read its chapters with their formatting and images.
  [How to add them](https://jakepurple13.github.io/OtakuWorld/extensions/#lnreader-plugins)
  ([#2841](https://github.com/jakepurple13/OtakuWorld/pull/2841))
- **NovelWorld translates chapters while you read**, in the `full` Android build and on Desktop. The
  translation takes the original's place, or shows with it, stacked or side by side on wide screens.
  The next chapter is translated ahead, and you can edit or retranslate any translated paragraph.
  Translations are saved on your device, so a chapter opens translated the next time
  ([#2851](https://github.com/jakepurple13/OtakuWorld/pull/2851), [#2852](https://github.com/jakepurple13/OtakuWorld/pull/2852))
- **Browse replaces Recent and All.** One tab shows a source's recent and popular titles and
  searches it
  ([#2820](https://github.com/jakepurple13/OtakuWorld/pull/2820))
- **Pick your AI model on Android.** Download **Qwen3** or **Qwen3 Light** in the app, use **Gemini
  Nano** if your phone has it, or add your own model file. Gemma is gone, because it was too heavy
  for most phones
  ([#2818](https://github.com/jakepurple13/OtakuWorld/pull/2818))
- **AI Helper is removed**, along with its cloud AI providers and the custom scraper. All AI
  features now run on your device, or through **Ollama** on Desktop
  ([#2816](https://github.com/jakepurple13/OtakuWorld/pull/2816))
- **App updates on Android have their own screen**, with the release notes, a checklist, and much
  faster downloads
  ([#2807](https://github.com/jakepurple13/OtakuWorld/pull/2807))
- **MangaWorld, AnimeWorld, and NovelWorld run on Android XR headsets.** Experimental, and tested on
  the emulator only
  ([#2842](https://github.com/jakepurple13/OtakuWorld/pull/2842))

## Shared (all apps)

### All Platforms

#### New Features

- **iPhone and iPad apps:** MangaWorld, AnimeWorld, and NovelWorld for iOS 17 or newer. Install
  them with AltStore or SideStore, or sideload the IPA file yourself. See
  [iPhone & iPad](https://jakepurple13.github.io/OtakuWorld/setup/ios/) for the steps. Installing
  on a real device is untested. Only JavaScript and TypeScript extensions work there. AnimeWorld
  can't play episodes on iOS yet, and downloads, new chapter and episode notifications, backup,
  sync, app lock, AI, translation, casting, and QR scanning aren't there yet
- **Import extensions:** the **+** button on the Extensions screen adds a `.js` or `.ts` extension
  from a file or a link. Imported extensions stay after a restart and can be uninstalled
- **Browse:** the first tab is now called Browse. Tap the source name to switch between **Recent**
  and **Popular** (**All** for sources without a popular list). The search button searches the
  source you're on
  ([#2820](https://github.com/jakepurple13/OtakuWorld/pull/2820))
- **Without extensions**, Browse on Android shows a grid of empty covers with a button to get
  extensions, instead of only an icon and a button. MangaWorld and AnimeWorld also have a button to
  add a repo link
  ([#2820](https://github.com/jakepurple13/OtakuWorld/pull/2820))
- **Best match in Global search:** the title that fits your search best is now on a card at the top,
  with a button for each source that has it. A source where it's in your favorites comes first, with
  a heart. The results of each source are listed below
  ([#2821](https://github.com/jakepurple13/OtakuWorld/pull/2821))
- **See how every source did:** a bar in Global search shows how many sources have answered. Tap it
  to see which ones had results, had no matches, or failed. Failed sources have a **Retry** button
  ([#2821](https://github.com/jakepurple13/OtakuWorld/pull/2821))

#### Improvements

- The first extension you install is now selected by itself, and removing the current source
  switches to one that is still installed, preferring your device's language
  ([#2820](https://github.com/jakepurple13/OtakuWorld/pull/2820))
- **Favorites is the default middle button** in the bottom bar. If yours was set to All, it is now
  Favorites
  ([#2820](https://github.com/jakepurple13/OtakuWorld/pull/2820))
- Global search opens with your recent searches, and typing narrows them down. Going back while you
  type brings your last results back
  ([#2821](https://github.com/jakepurple13/OtakuWorld/pull/2821))
- Global search now tells you when nothing matched, when every source failed, when you're offline, and
  when no sources are installed. A search you start offline runs when the connection is back
  ([#2821](https://github.com/jakepurple13/OtakuWorld/pull/2821))
- A source that doesn't answer within 30 seconds counts as failed, so it can't hold up a search. This
  also goes for searching other sources from Details
  ([#2821](https://github.com/jakepurple13/OtakuWorld/pull/2821))

#### Bug Fixes

- Importing a list no longer crashes the app as soon as you pick a file
- Exporting a list to a new file on Desktop made a folder. It now makes a file

#### Removed

- The **All** screen. Its list and search are now in Browse. On Desktop, saved tabs that showed All
  don't reopen
  ([#2820](https://github.com/jakepurple13/OtakuWorld/pull/2820))
- The unreachable More info settings screen. Everything on it is already in About, Diagnostics,
  Developer, and Data
  ([#2807](https://github.com/jakepurple13/OtakuWorld/pull/2807))
- The AI Helper chat, its cloud AI providers, and the custom scraper. A saved provider API key is
  deleted on first start
  ([#2816](https://github.com/jakepurple13/OtakuWorld/pull/2816))
- **Saved AI recommendations are deleted**, along with their backup section and account statistic.
  Older backups still restore; that section is skipped
  ([#2816](https://github.com/jakepurple13/OtakuWorld/pull/2816))

### Android Only

#### New Features

- **Android XR headsets (Experimental, tested on the emulator only):** the apps open in a normal
  window, next to your other apps. The **Full Space** button gives them the whole room: the
  navigation floats beside the window, and Details shows the chapters or episodes on a panel of
  their own. The **Home Space** button above the window takes you back. The readers don't have a
  layout of their own there yet.
  [More about Android XR](https://jakepurple13.github.io/OtakuWorld/install/#android-xr-headsets-experimental)
  ([#2842](https://github.com/jakepurple13/OtakuWorld/pull/2842))
- **XR headset settings** in **Settings › Appearance**, only on a headset: start in Home Space or Full
  Space, and see your own room or a virtual place around the app. Each app has its own place
  ([#2842](https://github.com/jakepurple13/OtakuWorld/pull/2842))
- **AnimeWorld plays episodes on a big screen in Full Space** (Experimental, tested on the emulator
  only). The controls sit in a window below the screen and never cover the picture, and the other
  episodes are on a panel beside it. Choose a small, medium, or large screen. Your room gets darker
  while an episode plays; **Settings › Appearance › Dim the room while watching** turns that off.
  You can change between Home Space and Full Space while you watch
  ([#2854](https://github.com/jakepurple13/OtakuWorld/pull/2854))
- **Pick your AI model:** **Settings › Integrations › AI** now offers **Gemini Nano** (on phones
  that have it), **Qwen3** (977 MB), **Qwen3 Light** (343 MB), and **Your own model** (a
  `.litertlm` file). The app downloads the Qwen3 models, over Wi-Fi unless you allow mobile data.
  On the phone they take about 1.9 GB and 0.7 GB.
  See [Which model should I pick?](https://jakepurple13.github.io/OtakuWorld/tools/model-files/#which-model-should-i-pick).
  Qwen3 and Qwen3 Light don't write the update summary or the daily overview text for now,
  because they got facts wrong in our test
  ([#2818](https://github.com/jakepurple13/OtakuWorld/pull/2818))
- If a model closes the app, it is moved to slower mode or turned off, and doesn't start again by
  itself
  ([#2818](https://github.com/jakepurple13/OtakuWorld/pull/2818))
- After a model closed the app, Notifications says that AI is paused where the update summary would
  be, with a **Turn on again** button
  ([#2819](https://github.com/jakepurple13/OtakuWorld/pull/2819))
- **Update screen:** when a new version is out, the Settings card, the About row, or the update
  notification (which now has a **Download** action) opens a full Update screen. It shows the
  version jump and download size, a **Before installing** checklist (allow installs from the app,
  update alerts, free space) with a button for each, and the release notes since your version.
  The bottom card follows each step: download with progress and cancel, allow installs, waiting
  for confirmation, installing, and install again without re-downloading. **Remind me later**
  hides the prompt for 3 days and **Skip** hides that version until a newer one is out
  ([#2807](https://github.com/jakepurple13/OtakuWorld/pull/2807))
- **What's new after an update:** the first launch of a new version shows a short summary of
  what's new in it, with a link to all release notes
  ([#2807](https://github.com/jakepurple13/OtakuWorld/pull/2807))

#### Removed

- **Gemma model files are deleted** on the first start after updating, imported ones included.
  Gemma was too heavy for most phones. Another model file you imported is kept as **Your own
  model**, and leftover files show as **Unused model files**, with a **Remove** button
  ([#2818](https://github.com/jakepurple13/OtakuWorld/pull/2818))
- The **Prefer** buttons and the daily overview's **Summary engine** setting. The model you pick is
  used everywhere. Your pick isn't part of a backup, so choose a model again on a new phone
  ([#2816](https://github.com/jakepurple13/OtakuWorld/pull/2816),
  [#2818](https://github.com/jakepurple13/OtakuWorld/pull/2818))

#### Bug Fixes

- App update downloads no longer crawl: progress is reported once per percent instead of for
  every network chunk, so a 60 MB update downloads in seconds instead of minutes
  ([#2807](https://github.com/jakepurple13/OtakuWorld/pull/2807))
- The update summary at the top of Notifications is in view when it appears. On a list long enough to
  scroll, it was hidden above the first row
  ([#2819](https://github.com/jakepurple13/OtakuWorld/pull/2819))
- AI model files no longer count toward Android's own app backup. A large model could stop the
  backup of the whole app
  ([#2818](https://github.com/jakepurple13/OtakuWorld/pull/2818))
- Notifications no longer keeps checking for an AI model while the app is in the background
  ([#2819](https://github.com/jakepurple13/OtakuWorld/pull/2819))
- An extension no longer stays at "Downloading 0%" after its install was cancelled, was missing the
  permission to install apps, or waited behind one that failed. One that fails no longer stops the
  ones after it
  ([#2838](https://github.com/jakepurple13/OtakuWorld/pull/2838))
- When an extension needs the permission to install apps, an **Allow** button opens the setting, and
  the install goes on once it is allowed. If you left Android's install question, **Continue** opens
  it again. Without an answer within 3 minutes, the install is cancelled and the next one starts
  ([#2838](https://github.com/jakepurple13/OtakuWorld/pull/2838))

#### Improvements

- Rotating the phone or resizing the window no longer restarts the app. Half-typed searches, open
  dialogs, and your place in a list stay as they were
  ([#2842](https://github.com/jakepurple13/OtakuWorld/pull/2842))
- The sheets in Details stay open when you rotate, with the note, list name, or mood you were typing
  ([#2842](https://github.com/jakepurple13/OtakuWorld/pull/2842))
- The finished update-check notification counts sources instead of favorites: "3 updates from
  2 sources" counts the sources that had updates, and "No updates from 5 sources" counts every
  source checked
  ([#2814](https://github.com/jakepurple13/OtakuWorld/pull/2814))

### Desktop Only

#### Removed

- **Import model file** and the local model engine. AI features on desktop now use **Ollama** only:
  pick an installed model in **Settings › Integrations › AI**. A file you imported before shows as
  **Unused model files**, with a **Remove** button
  ([#2816](https://github.com/jakepurple13/OtakuWorld/pull/2816))

#### Improvements

- Settings › About › **Check for updates** checks in place and shows whether it's checking, up to
  date, or couldn't check
  ([#2807](https://github.com/jakepurple13/OtakuWorld/pull/2807))

#### Bug Fixes

- MangaWorld, AnimeWorld, and NovelWorld no longer crash when they start. Compose Multiplatform is
  back on 1.13, because the Desktop window library doesn't work with 1.14 yet
  ([#2832](https://github.com/jakepurple13/OtakuWorld/issues/2832))

---

## AnimeWorld

### All Platforms

#### Bug Fixes

- Subtitles whose link has no file extension now show, including ASS and SRT ones, in the player and
  when casting. Before, they were always read as WebVTT
- Newer CloudStream plugins load again. Before, plugins built with Compose failed with an error
  ([#2831](https://github.com/jakepurple13/OtakuWorld/pull/2831))
- Titles from those plugins open again

### Android

#### Improvements

- The cast remote uses two columns when you hold your phone sideways, so all its controls fit

#### Bug Fixes

- The old Aniyomi bridge no longer crashes AnimeWorld on your phone or TV when it is installed. The app
  runs Aniyomi extensions itself, so you can uninstall the bridge in **Extensions**
  ([#2831](https://github.com/jakepurple13/OtakuWorld/pull/2831))

### Desktop

#### New Features

- **Play on AnimeWorld TV from your computer:** link a TV in **Settings › TV**, or with the cast button in
  the player, by checking that both show the same number.
  [How to link it](https://jakepurple13.github.io/OtakuWorld/setup/animeworld-tv/#from-your-computer)
  - Streamed and downloaded episodes go on where you were, with their subtitles
  - While the TV plays, its name in the toolbar opens a remote
  - When a text field is open on the TV, you can type with your computer's keyboard

  ([#2840](https://github.com/jakepurple13/OtakuWorld/pull/2840))

### Android TV

#### New Features

- **AnimeWorld TV** is a new app for Android TV and Google TV with Android 9 or newer. It has its own
  file in the release.
  [How to install and use it](https://jakepurple13.github.io/OtakuWorld/setup/animeworld-tv/)
  ([#2825](https://github.com/jakepurple13/OtakuWorld/pull/2825), [#2826](https://github.com/jakepurple13/OtakuWorld/pull/2826),
  [#2827](https://github.com/jakepurple13/OtakuWorld/pull/2827), [#2830](https://github.com/jakepurple13/OtakuWorld/pull/2830),
  [#2831](https://github.com/jakepurple13/OtakuWorld/pull/2831), [#2833](https://github.com/jakepurple13/OtakuWorld/pull/2833))
- **A first setup in a few steps:** pick your look, add sources, set up the player, bring your data,
  and try the remote. Use only the remote, or let your phone send what it has. To go through it again,
  choose **Settings › About › Run setup again**
- **Find something to watch:**
  - **Home** shows what you were watching, new episodes of your favorites, recent titles, and your
    lists. OK on a **Continue watching** card plays it
  - **Search** looks through every source while you type, with the remote, a keyboard, or your voice
  - **Browse** shows a source's recent and popular titles
  - Hold OK on any title to add it to your favorites or to a list
- **The page of a show** has its episodes, **Play** or **Resume**, notes, and moods. Hold OK on an
  episode to mark it as watched, bookmark it, or download it. If a title fails to load, you can search
  other sources
- **Watch with the remote:**
  - Left and Right jump 10 seconds, OK pauses, and Down opens the list of episodes. **Skip +1:30**
    jumps over an opening
  - Change the subtitles and their style, speed, picture size, audio track, and server
  - Near the end of an episode, a 10 second countdown starts the next one. Press **Stay** to stop it,
    or turn off **Autoplay next episode**
  - Pick one of three player styles: Classic, Floating, or Cinematic
  - **Upscaling** makes low-resolution video look sharper, on TVs that can run it
- **Library** has your favorites with filters, sorting and search, your lists, your history, and your
  bookmarks and notes. Lists that are locked on your phone never appear
- **Updates** shows new episodes by day, checks for more when you ask, and says which sources failed
  and why. **Yesterday** shows what you watched the day before
- **Downloads** saves episodes on the TV or on a USB drive and plays them without internet. **Free up
  space** picks the episodes you've already watched
- **Link your phone with the TV:** in AnimeWorld on your phone, open **Settings › TV** and
  scan the code on the TV. It works while AnimeWorld is open on both and they're on the same network
  - **Set up the TV from your phone:** it can send your extensions and repo links, favorites, lists
    and history, where you stopped in each show, and your sync account. You choose what to send
  - **Play on the TV:** linked TVs that are open show up in the cast list. Your phone becomes the
    remote, and the TV goes on to the next episode by itself. Downloaded episodes play too
  - **Type with your phone:** when a text field is open on the TV, your phone offers its keyboard
- **Open on phone** shows a code for a title, a note, or an error. Scan it to carry on with it on your
  phone. This doesn't need a linked phone
- **Extensions:** install, update, trust, and uninstall Aniyomi extensions and CloudStream plugins, add
  repo links, change a source's preferences, and put your sources in order
- **Sync:** sign in with your phone or the remote, and your favorites, lists, and watched episodes are
  the same on the TV and your other devices
- **Back up and restore:** save a backup to the TV, a USB drive, or your linked phone
- **Make it yours:** theme colors, card size, AMOLED black, and color vision correction
- **Incognito** keeps sources and titles out of the history. Titles you make incognito later
  disappear from **Home** and **History** on the TV, and come back when you undo it
- **Screensaver** with a clock and covers, your statistics, or what you watched last
- **AI features** on TVs with 4 GB of memory: short summaries, mood suggestions, and searching your
  favorites by describing them. They run on the TV
- **App updates** download and install from **Settings › About › App update**

---

## NovelWorld

### All Platforms

#### New Features

- **LNReader plugins:** add a plugin repo in **Extensions › ⋮ › Custom repos**, then install, update,
  and remove its plugins like other extensions. Before the first plugin of a repo runs, NovelWorld asks
  if you trust that repo. Downloads, and sites that need a Cloudflare check or a login on their web
  page, don't work.
  [How to add them](https://jakepurple13.github.io/OtakuWorld/extensions/#lnreader-plugins)
  ([#2841](https://github.com/jakepurple13/OtakuWorld/pull/2841))
- **Formatted chapters:** chapters from LNReader plugins show their headings, bold and italic text,
  quotes, lists, links, and images. Text size and chapter recaps work with them too
  ([#2841](https://github.com/jakepurple13/OtakuWorld/pull/2841))
- **Plugin settings:** plugins with settings, such as a server address or a login, have a **Settings**
  button in **Extensions**
  ([#2841](https://github.com/jakepurple13/OtakuWorld/pull/2841))

#### Improvements

- When a chapter from an LNReader plugin can't be loaded, the reader says why and has a **Retry** button
  ([#2841](https://github.com/jakepurple13/OtakuWorld/pull/2841))

#### Bug Fixes

- The first lines of a chapter are no longer hidden behind the top bar

---

## [34.0.0] - 2026-12-18

_Compare: https://github.com/jakepurple13/OtakuWorld/compare/v33.0.0...v34.0.0_

### Highlights

- **On-device AI features.** TL;DR summaries in Details, novel chapter recaps, writing tools in
  Notes, list name and description suggestions, update summaries, describe-to-search in Favorites,
  mood tags, and explanations for update check errors. Everything runs on your device (Gemini Nano
  or Gemma on Android, a local model or Ollama on Desktop) and nothing is sent to a cloud service
  ([#2707](https://github.com/jakepurple13/OtakuWorld/pull/2707),
  [#2721](https://github.com/jakepurple13/OtakuWorld/pull/2721),
  [#2722](https://github.com/jakepurple13/OtakuWorld/pull/2722))
- **Browser-style tabs on Desktop.** Open titles, chapters, and screens in tabs, drag tabs out into
  their own windows, and restore your tabs on launch
  ([#2732](https://github.com/jakepurple13/OtakuWorld/pull/2732))
- **New onboarding.** A 9-step setup flow that walks through the look, layout, sources, sync,
  updates, and app-specific reader or player settings
  ([#2730](https://github.com/jakepurple13/OtakuWorld/pull/2730))
- **Bug and performance audit.** Over 100 fixes across every app, including a NovelWorld reader
  crash on every chapter open, a restore crash, and a crash when one extension fails to load
  ([#2708](https://github.com/jakepurple13/OtakuWorld/pull/2708))
- **Launch and quit animations on Desktop**, with three of each per app
  ([#2727](https://github.com/jakepurple13/OtakuWorld/pull/2727))
- **Manga page translation.** MangaWorld reads the text on each page on your device, translates
  it, and letters the translation back into the bubbles. Translate whole chapters from Details or
  Downloads, and add your own text readers for more scripts
  ([#2782](https://github.com/jakepurple13/OtakuWorld/pull/2782),
  [#2784](https://github.com/jakepurple13/OtakuWorld/pull/2784),
  [#2785](https://github.com/jakepurple13/OtakuWorld/pull/2785),
  [#2786](https://github.com/jakepurple13/OtakuWorld/pull/2786),
  [#2787](https://github.com/jakepurple13/OtakuWorld/pull/2787))
- **Video upscaling in AnimeWorld:** Off, FSR or Anime4K on Android and Desktop
  ([#2757](https://github.com/jakepurple13/OtakuWorld/pull/2757))
- **Redesigned settings:** Content & Reading, Theme & Colors, App lock, Layout, Blur,
  Notifications and Background work screens, plus real color vision correction
  ([#2752](https://github.com/jakepurple13/OtakuWorld/pull/2752),
  [#2760](https://github.com/jakepurple13/OtakuWorld/pull/2760),
  [#2761](https://github.com/jakepurple13/OtakuWorld/pull/2761),
  [#2764](https://github.com/jakepurple13/OtakuWorld/pull/2764),
  [#2789](https://github.com/jakepurple13/OtakuWorld/pull/2789))
- **Page number styles in the MangaWorld reader.** Pick from 8 page indicator styles
  ([#2700](https://github.com/jakepurple13/OtakuWorld/pull/2700))
- **Chapter open motion.** Opening a chapter or video reveals the reader or player from the row
  you tapped, and AnimeWorld streams open with a cover dive
  ([#2701](https://github.com/jakepurple13/OtakuWorld/pull/2701))
- **Crash fix for MangaWorld covers.** Fixes the "recycled bitmap" crashes from 33.0.0
  ([#2699](https://github.com/jakepurple13/OtakuWorld/pull/2699))

> **Upgrade note:** this release moves the local databases forward (favorites to v13, lists to
> v14, exceptions to v3). You can't go back to 33.0.0 or older without uninstalling.

> **MangaWorld `full` build:** it now ships for 64-bit phones only (arm64-v8a). On a 32-bit-only
> phone it no longer installs or updates. Use the `noFirebase` APK instead; it installs as a
> separate app ([#2788](https://github.com/jakepurple13/OtakuWorld/pull/2788)).

---

## Shared (all apps)

### All Platforms

#### New Features

- **Exceptions screen redesigned:** errors are grouped by day on a timeline, with a 24-hour graph
  and an AI summary of recent errors. Each error has a plain-language headline (like "MangaDex took
  too long to answer"), a fixed explanation for common errors and an on-device AI explanation for
  the rest. More info opens a detail page with the source, extension, how often it happened this
  week, the stack trace, Copy (a Markdown report), Share (Save… on Desktop) and a Source menu
  (Open website, Check for extension update, Browse source, Source settings). Deleting slides the
  error away with Undo. Desktop shows the timeline and the details side by side, with keyboard
  shortcuts and a right-click menu
  ([#2740](https://github.com/jakepurple13/OtakuWorld/pull/2740),
  [#2742](https://github.com/jakepurple13/OtakuWorld/pull/2742))
- **Background work screen redesigned** (formerly Worker Info): a Running now card with live
  progress and Stop, a timeline of the last 2 hours and next 22 hours, filter chips (All,
  Scheduled, Waiting, Done, Failed), and a card per job with recent runs, Copy details, Run now and
  Cancel. On Android it lists every background job, not just a few. Run now starts a one-time run
  and leaves the schedule alone. Two panes on wide windows
  ([#2752](https://github.com/jakepurple13/OtakuWorld/pull/2752))
- **Notification settings redesigned:** a top card with the main switch, the next check time,
  counts from the last check, Check now and View errors; a 24-hour dial with a − / + stepper for
  the check interval; Network, Charging and Battery tiles; and an Activity section with the last
  check and failed sources. Deleting saved notifications was removed from this screen
  ([#2760](https://github.com/jakepurple13/OtakuWorld/pull/2760),
  [#2763](https://github.com/jakepurple13/OtakuWorld/pull/2763))
- **Blur settings redesigned:** a live preview pinned at the top, a "Look" carousel (Native, Haze,
  Haze Glass, Liquid Glass) and settings for each style with Reset all. Haze gets a Material
  picker (Material 3, Haze, Cupertino, Fluent with Acrylic and Mica), Blur shape and Quality.
  Haze Glass gets corner, rim highlight and edge outline options. Favorites, History, Recent,
  Global search, the readers and the video player follow these settings
  ([#2761](https://github.com/jakepurple13/OtakuWorld/pull/2761),
  [#2766](https://github.com/jakepurple13/OtakuWorld/pull/2766))
- **Native blur:** a new blur style built on Compose's own blur, with Uniform or Progressive
  shape, radius, fade length and tint. Android 12 shows Uniform only; Desktop shows the tint only
  ([#2750](https://github.com/jakepurple13/OtakuWorld/pull/2750))
- **Settings screens overhaul** ([#2764](https://github.com/jakepurple13/OtakuWorld/pull/2764)):
  - Details and Player settings moved into **Content & Reading**, with a live swipe demo and a
    History card. Player settings are AnimeWorld only
  - Colors moved into **Theme & Colors**: a large light/dark preview, every theme color, palette
    style, cover-color samples and a color-blindness strip
  - **App lock** shows its status, which unlock methods are ready, and a "Try it" card
  - **Layout** has a live preview of grid columns, list-detail and the nav bar
  - Changing the theme peels the old screen away from the corner
- **Color vision correction** replaces the Color blindness filter. It corrects colors for
  Protanopia, Deuteranopia or Tritanopia across the whole app, not just covers, with a strength
  slider and a drag-to-compare split. Simulate mode is still there. Needs Android 12 or newer
  ([#2789](https://github.com/jakepurple13/OtakuWorld/pull/2789))
- **Moods on custom lists:** pin moods on a list by hand or with the on-device AI. The
  add-to-list sheet suggests up to 2 lists whose moods match the title, and list cards show the
  description and moods. Locked lists are never suggested. A new "Suggested lists" AI switch.
  Moods stay on the device ([#2777](https://github.com/jakepurple13/OtakuWorld/pull/2777))
- **Settings › Translation:** a new hub with the default Translate to language, how chapter
  translation picks languages (Hold to pick or Ask every time), and links to Translation models
  and (MangaWorld) Manga page translation
  ([#2786](https://github.com/jakepurple13/OtakuWorld/pull/2786))
- **When downloading** setting (MangaWorld and AnimeWorld, Settings › Behavior › Content &
  Reading): Keep unread, or mark chapters read / episodes watched when the download finishes.
  Each download gets a small `.otaku.json` file that links it to its chapter
  ([#2751](https://github.com/jakepurple13/OtakuWorld/pull/2751))
- **Screen transitions by type:** top-level tabs slide like pages (up and down on the nav rail
  and Desktop sidebar), Details dives in from the cover, Settings rows hand their label to the
  page title, wizards rise like a sheet, list items expand into their page, and utility screens
  slide up ([#2769](https://github.com/jakepurple13/OtakuWorld/pull/2769))
- **New onboarding:** 9 steps (Welcome, Look, Layout, Sources, an app-specific step, Sync &
  privacy, Updates, Tips, Done) with a progress bar, live previews, and a Skip button that asks
  before skipping. Each app adds its own step: MangaWorld reader settings, AnimeWorld player and
  subtitle settings, and NovelWorld text size
  ([#2730](https://github.com/jakepurple13/OtakuWorld/pull/2730))
- NovelWorld: new **Text size** setting, also in Settings › Content & Reading
  ([#2730](https://github.com/jakepurple13/OtakuWorld/pull/2730))
- **Details TL;DR:** a TL;DR chip under long descriptions opens a three-bullet summary. Descriptions
  in another language are translated first
  ([#2707](https://github.com/jakepurple13/OtakuWorld/pull/2707))
- **Notes writing tools:** Fix grammar (shows each changed word) and six rewrite styles. The note
  changes only when you tap Accept ([#2707](https://github.com/jakepurple13/OtakuWorld/pull/2707))
- **Custom list suggestions:** a "Write a description" chip and three suggested names. Nothing is
  saved until you tap Save ([#2707](https://github.com/jakepurple13/OtakuWorld/pull/2707))
- **AI settings page** (Settings › Integrations › AI): a master switch, the engine in use, engine
  status, a preferred engine on Android (Automatic, Nano, or Gemma), a "Try it" sample, and a
  switch for each AI feature ([#2721](https://github.com/jakepurple13/OtakuWorld/pull/2721))
- **Import model file** on the AI page: pick a `.litertlm` model file (such as Gemma 3 1B) to use
  as the on-device model. Desktop also accepts drag and drop. Replace or Remove from the ⋮ menu
  ([#2722](https://github.com/jakepurple13/OtakuWorld/pull/2722))
- **Update check errors explained:** common errors (timeouts, HTTP 429/403/404/5xx, offline) show
  a plain explanation. Other errors get a short AI explanation when you expand the row
  ([#2721](https://github.com/jakepurple13/OtakuWorld/pull/2721))
- **Notifications update summary:** a short AI summary of the latest update check, for example
  "Tensura has 3 new chapters". Shows when the check found 2 or more updates
  ([#2721](https://github.com/jakepurple13/OtakuWorld/pull/2721))
- **Describe to search** in Favorites: type a description like "that isekai where the guy is a
  slime" and tap the spark button. The AI turns it into keywords and searches your favorites and
  notes ([#2721](https://github.com/jakepurple13/OtakuWorld/pull/2721))
- **Mood tags:** tag favorites with 20 built-in moods ("cozy", "found family"…) or your own. Add
  them from the Mood row in Details, let the AI suggest up to 3, filter Favorites by mood, and see
  your top moods in Account statistics. Moods stay on the device and are not synced
  ([#2721](https://github.com/jakepurple13/OtakuWorld/pull/2721))
- Any `.litertlm` model file can now be used by the on-device engine, so Gemma 3 1B works as a
  fallback when Gemini Nano isn't available. See `docs/small-model.md`
  ([#2721](https://github.com/jakepurple13/OtakuWorld/pull/2721))
- **Usage & crash data** in Settings › Privacy & Security: two switches to turn off anonymous
  usage analytics and crash reports, with a list of what is and isn't sent. Only shown in builds
  that include Firebase. See [TELEMETRY.md](https://github.com/jakepurple13/OtakuWorld/blob/develop/TELEMETRY.md)
  ([#2725](https://github.com/jakepurple13/OtakuWorld/pull/2725),
  [#2726](https://github.com/jakepurple13/OtakuWorld/pull/2726),
  [#2728](https://github.com/jakepurple13/OtakuWorld/pull/2728),
  [#2729](https://github.com/jakepurple13/OtakuWorld/pull/2729))
- Debug builds: Settings › About › Developer › **Navigation map** shows every screen and every
  path to it ([#2704](https://github.com/jakepurple13/OtakuWorld/pull/2704))
- Details on Android and iOS: **Refresh** at the top of the ⋮ menu fetches the title from its
  source again, skipping the cache. A progress line runs along the top bar, and the chapter count,
  description and genres flash briefly if they changed. If the refresh fails, the details you
  already had stay and a banner says so ([#2734](https://github.com/jakepurple13/OtakuWorld/pull/2734))
- **Find the title on another source when Details fails.** The error card has **Find elsewhere**,
  which opens Global Search with the title. Turn on Settings › Behavior › **Search other sources
  when Details fails** (or use the error screen's ⋮ menu) to search every other installed source
  right on the error page the first time a title fails. Tapping a match replaces the broken page,
  so Back skips it. After two failed retries, Find elsewhere becomes the main button
  ([#2797](https://github.com/jakepurple13/OtakuWorld/pull/2797),
  [#2801](https://github.com/jakepurple13/OtakuWorld/pull/2801))
- **Release notes in the app:** Settings › About › **Release notes** lists every version from this
  changelog, starting with Unreleased, with the installed version marked. Open a version to see
  its highlights and every change, sorted into New, Improved, Fixed, Under the hood and Removed
  tabs. Each app shows shared changes plus its own. Tap a change to open its pull request. The
  notes are checked once a week in the background (listed on the Background work screen) and
  saved for offline use; pull down to check now. When an update is available, **What's new**
  opens that version's notes. Desktop shows the list and the notes side by side
  ([#2802](https://github.com/jakepurple13/OtakuWorld/pull/2802))
- Opening a chapter: the manga and novel readers reveal in a circle from the chapter row you
  tapped, in Details and in manga Downloads. Back and predictive back close the reader onto the
  same spot, and rotation keeps it. When there is no tap point (Daily overview, notifications,
  multi-select "Read", desktop), Details sinks back and the reader fades in
  ([#2701](https://github.com/jakepurple13/OtakuWorld/pull/2701))

#### Improvements

- Mood row: suggested moods fill in from shimmering placeholders, added moods pop in after the
  sheet closes, and removed moods shrink away. Your own moods are grouped under "Your moods" in the
  Add sheet ([#2724](https://github.com/jakepurple13/OtakuWorld/pull/2724))
- Crash logs and screen-view analytics no longer include titles, links, or error messages
  ([#2725](https://github.com/jakepurple13/OtakuWorld/pull/2725))
- When no AI engine is ready, or AI is off, every AI chip and card is hidden and screens look the
  same as before ([#2707](https://github.com/jakepurple13/OtakuWorld/pull/2707),
  [#2721](https://github.com/jakepurple13/OtakuWorld/pull/2721))
- Faster loading: catalogs load in parallel, Mihon pages load in parallel, and extension class
  loaders are cached ([#2708](https://github.com/jakepurple13/OtakuWorld/pull/2708))
- Custom repos sheet shows each repo's name, catalog and extension count, explains links that can't
  be read, and lets you refresh, browse, copy or remove a repo
  ([#2739](https://github.com/jakepurple13/OtakuWorld/pull/2739))
- The list detail floating toolbar morphs between Browse, Search and Select, the shuffle button
  turns into Remove, and the selected count rolls
  ([#2770](https://github.com/jakepurple13/OtakuWorld/pull/2770))

#### Bug Fixes

- Fixed a crash when searching bookmarks with `"`, `-`, or `AND`
  ([#2708](https://github.com/jakepurple13/OtakuWorld/pull/2708))
- Fixed back navigation sometimes leaving an empty screen
  ([#2708](https://github.com/jakepurple13/OtakuWorld/pull/2708))
- Fixed a crash when restoring a corrupt or unreadable backup, and the restore wizard dropping
  items you didn't select ([#2708](https://github.com/jakepurple13/OtakuWorld/pull/2708))
- One broken extension no longer crashes the app or stops other sources from loading. Cloudflare
  sources no longer block every other source
  ([#2708](https://github.com/jakepurple13/OtakuWorld/pull/2708))
- Recent and All: fixed items from the wrong source, duplicate pages, and no reload after coming
  back online ([#2708](https://github.com/jakepurple13/OtakuWorld/pull/2708))
- Global search no longer says "Search for something!" while a search is running
  ([#2708](https://github.com/jakepurple13/OtakuWorld/pull/2708))
- "Clear update queue" no longer turns update checks off
  ([#2708](https://github.com/jakepurple13/OtakuWorld/pull/2708))
- Removed favorites no longer send update notifications
  ([#2708](https://github.com/jakepurple13/OtakuWorld/pull/2708))
- Sync: edits now reach your other devices, deleted notes stay deleted, and deleted bookmarks and
  recents are hidden ([#2708](https://github.com/jakepurple13/OtakuWorld/pull/2708))
- Mihon and Aniyomi extensions stay trusted when you start the app offline
  ([#2708](https://github.com/jakepurple13/OtakuWorld/pull/2708))
- Fixed wrong dates on lists and exceptions, collapsing by-source groups, missing sources in
  source order, merged stats pie slices, and a laggy history slider
  ([#2708](https://github.com/jakepurple13/OtakuWorld/pull/2708))
- Fixed a corrupt backup when overwriting an existing file, and a corrupt AI model after an
  interrupted download ([#2708](https://github.com/jakepurple13/OtakuWorld/pull/2708))
- The TL;DR chip now shows on shorter descriptions, and appears once Gemini Nano finishes
  downloading without reopening the screen
  ([#2709](https://github.com/jakepurple13/OtakuWorld/pull/2709))
- Details no longer loads forever when a source fails. It shows the error, with a **Retry** button
  on Android and iOS ([#2734](https://github.com/jakepurple13/OtakuWorld/pull/2734))
- Onboarding: the progress bar and icon no longer jump up on the last page
  ([#2771](https://github.com/jakepurple13/OtakuWorld/pull/2771))
- Fixed a crash when turning glass blur on or off in Blur settings
  ([#2768](https://github.com/jakepurple13/OtakuWorld/pull/2768))
- Haze Glass bars no longer look light gray in dark mode
  ([#2762](https://github.com/jakepurple13/OtakuWorld/pull/2762))
- Titles opened from Saved Notifications no longer show "NA" when the source sends no title, so
  Find elsewhere searches the real title ([#2800](https://github.com/jakepurple13/OtakuWorld/pull/2800))
- Swiping back from a reader or the video player no longer cross-fades over Details. Readers close
  in a circle to the chapter again ([#2800](https://github.com/jakepurple13/OtakuWorld/pull/2800))
- Mihon repos linked straight to their index file load again, such as Keiyoushi's new
  `.../repo/index.json`. Its extensions show in Browse and are trusted again
  ([#2803](https://github.com/jakepurple13/OtakuWorld/pull/2803))
- The reader and player no longer replay their open or close animation when another screen, such
  as the dictionary, opens over them or closes ([#2701](https://github.com/jakepurple13/OtakuWorld/pull/2701))
- Tapping a chapter in Details no longer marks it as read. Chapters are marked read when the
  reader records them, as before 33.0.0. Daily overview no longer counts opening a chapter or
  episode as activity ([#2698](https://github.com/jakepurple13/OtakuWorld/pull/2698))

### Android Only

#### New Features

- **Storage access screen** for AnimeWorld's video library and MangaWorld's downloaded chapters:
  Allow access, Try again or Open Settings depending on the permission state, with an unlock
  animation into the list. Android 14 "selected only" access shows a banner with Allow all. The
  system prompt now opens only when you tap the button, and access is checked again when you
  come back from Settings ([#2758](https://github.com/jakepurple13/OtakuWorld/pull/2758))

#### Bug Fixes

- Home screen widget rows no longer all show the same title
  ([#2708](https://github.com/jakepurple13/OtakuWorld/pull/2708))
- Notifications you marked read or swiped away no longer come back after a restart. Other apps can
  no longer clear update records ([#2708](https://github.com/jakepurple13/OtakuWorld/pull/2708))
- Installing an extension in a release build shows real progress instead of "Unknown error"
  ([#2708](https://github.com/jakepurple13/OtakuWorld/pull/2708))
- Manual and scheduled update checks no longer run at the same time
  ([#2708](https://github.com/jakepurple13/OtakuWorld/pull/2708))
- Android 12 and older: the reader no longer stays blank after the chapter-open animation
  ([#2755](https://github.com/jakepurple13/OtakuWorld/pull/2755))

### Desktop Only

#### New Features

- **Built-in offline translator** ([#2790](https://github.com/jakepurple13/OtakuWorld/pull/2790),
  [#2791](https://github.com/jakepurple13/OtakuWorld/pull/2791)):
  - Firefox's translation engine is now the default desktop translation engine. It needs no setup:
    the translator and each language pair's models download the first time you translate, then
    work without internet
  - Pairs without a direct model go through English
  - The Translation settings page has a **Built-in** card listing downloaded pairs and their sizes,
    with Delete
  - MangaWorld page translation shows the download in the reader chip with MB progress
  - A working Ollama or Custom setup is kept
  - Runs on macOS (Apple silicon and Intel), Windows x64, and Linux x64
  - The Built-in card updates live when a pair or the translator is installed, the first-run
    sheet lists what will download, and translations started together share one download banner
    ([#2792](https://github.com/jakepurple13/OtakuWorld/pull/2792))
- **Browser-style tabs** ([#2732](https://github.com/jakepurple13/OtakuWorld/pull/2732)):
  - Each tab has its own back and forward history. Home is a pinned tab
  - Open in a new tab with ⌘/Ctrl-click, middle-click, or the right-click menu on covers and
    chapter rows
  - Browser shortcuts: ⌘T, ⌘W, ⌘⇧T, ⌃Tab, ⌘1–9, ⌘L, ⌘N. The shortcuts dialog lists them all
  - Native tab windows with hover previews. Drag a tab out into its own window, or between
    windows. Every window has its own Home tab, and the app quits when the last window closes
    ([#2765](https://github.com/jakepurple13/OtakuWorld/pull/2765))
  - Restore on launch: your tabs, Home only, or the new-tab page
  - Unused tabs sleep to save memory
  - A Notes side panel inside each title's tab
  - AnimeWorld: a mini player keeps playing when you leave a playing tab
  - Settings in **Desktop Settings › Tabs & browsing**
- **Launch and quit animations** for each app, with Off and Fade options and a live preview in
  **Desktop Settings › Motion › Launch & quit animations**. Click or press a key to skip. Reduced
  motion uses Fade ([#2727](https://github.com/jakepurple13/OtakuWorld/pull/2727)):
  - MangaWorld: Sushi unroll, Ink panels, Impact / Sushi roll-up, Screentone fade, The End panel
  - AnimeWorld: CRT power-on, Play button, Eyecatch / CRT power-off, Next episode, Iris out
  - NovelWorld: Book opening, Typewriter, Ink drop / Book closing, The End, Lamp out
- On-device AI on Desktop can use an imported local model first, then Ollama
  ([#2722](https://github.com/jakepurple13/OtakuWorld/pull/2722))
- Refresh button at the end of the tab toolbar's path, which now looks like an address bar. It
  reloads the current tab's page: Details fetches the title from its source again instead of the
  cache, and Recent, All, Global search, Prerelease, Extensions and Translation reload their
  data. Pages that update on their own show the button disabled. ⌘R / Ctrl+R and F5 refresh, and
  Esc stops a Details refresh. While a page reloads, a progress line runs along the toolbar and
  the tab shows a spinner ([#2734](https://github.com/jakepurple13/OtakuWorld/pull/2734))
- **Full tab history** ([#2741](https://github.com/jakepurple13/OtakuWorld/pull/2741)):
  - Back and forward step through every page the tab visited, and it comes back after a restart
  - Press and hold back or forward, or right-click them, to see the whole history and jump to any
    page. Hold, drag onto a page and release to jump in one move. The buttons work from the
    keyboard too
  - The same title, Settings, Search, Lists or Downloads can be open in several tabs. Clicking
    inside a tab always stays in that tab
  - **Go to open tab** in the right-click menu on covers switches to a tab already showing that
    title, in any window
  - ⌘L / Ctrl+L goes to the Search tab already open in the window
- **Download updates in the background** (Settings › Updates, off by default): checks on launch
  and every 6 hours, downloads new versions quietly, and shows the progress in the toolbar, then
  **Restart to update**. It never installs without a click
  ([#2753](https://github.com/jakepurple13/OtakuWorld/pull/2753))
- **Home sidebar** replaces the Home rail: Home pages and pages that open a tab are in separate
  sections, the list scrolls, and it collapses to icons. The Notifications count moves to the
  bell when collapsed. Hover a Home page to open it in a new tab
  ([#2741](https://github.com/jakepurple13/OtakuWorld/pull/2741))

#### Bug Fixes

- macOS: quitting no longer interrupts logout, restart, or shutdown
  ([#2727](https://github.com/jakepurple13/OtakuWorld/pull/2727))
- The app no longer closes right after launch when installed in a folder with a space in its
  name ([#2767](https://github.com/jakepurple13/OtakuWorld/pull/2767))
- The launch splash screen is gone; it could hang the app on macOS
  ([#2765](https://github.com/jakepurple13/OtakuWorld/pull/2765))
- Scheduled update checks now run on Desktop
  ([#2708](https://github.com/jakepurple13/OtakuWorld/pull/2708))
- Extension updates signed with a different key are rejected
  ([#2708](https://github.com/jakepurple13/OtakuWorld/pull/2708))

### Under the Hood

- New `:telemetry` module. Firebase Analytics and Crashlytics moved behind it, and the events in
  `TELEMETRY.md` are wired. `noFirebase` builds and Desktop send nothing
  ([#2725](https://github.com/jakepurple13/OtakuWorld/pull/2725),
  [#2726](https://github.com/jakepurple13/OtakuWorld/pull/2726),
  [#2728](https://github.com/jakepurple13/OtakuWorld/pull/2728),
  [#2729](https://github.com/jakepurple13/OtakuWorld/pull/2729))
- On-device AI setup centralized: a new AI feature is one entry in `AiFeature.kt`
  ([#2714](https://github.com/jakepurple13/OtakuWorld/pull/2714))
- New `:navgraph` module. `RepoGraphTest` fails when a screen has no way in
  ([#2704](https://github.com/jakepurple13/OtakuWorld/pull/2704))
- Faster builds: configuration cache, non-transitive R classes, iOS targets opt-in with
  `-Potaku.includeIos=true`, and PR checks build `noFirebase` only
  ([#2705](https://github.com/jakepurple13/OtakuWorld/pull/2705))
- PR checks build only the targets a change can reach, using `ci/module-graph.json` and
  `scripts/ci/affected_targets.py`. See `docs/CI.md`
  ([#2747](https://github.com/jakepurple13/OtakuWorld/pull/2747))
- `:kmpuiviews` split into core, `designsystem`, 10 `feature:*` modules, `shell` and `testing`.
  Nightly and release builds now require the full unit test suite to pass
  ([#2772](https://github.com/jakepurple13/OtakuWorld/pull/2772))
- Baseline and startup profiles for all three Android apps, generated from built-in example
  sources
  ([#2773](https://github.com/jakepurple13/OtakuWorld/pull/2773),
  [#2778](https://github.com/jakepurple13/OtakuWorld/pull/2778),
  [#2780](https://github.com/jakepurple13/OtakuWorld/pull/2780),
  [#2783](https://github.com/jakepurple13/OtakuWorld/pull/2783))
- Desktop moved to Nucleus 3 (now 3.0.5) and Compose Multiplatform 1.13
  ([#2765](https://github.com/jakepurple13/OtakuWorld/pull/2765),
  [#2781](https://github.com/jakepurple13/OtakuWorld/pull/2781))
- Kotlin 2.5, Compose Multiplatform 1.14.0-alpha01 (Material 3 1.14, adaptive 1.4,
  Navigation3 1.3) and other dependency updates ([#2798](https://github.com/jakepurple13/OtakuWorld/pull/2798))
- CI builds APKs, unit tests and baseline profiles on JDK 25. Desktop builds and the bundled
  Desktop runtime stay on JDK 21 ([#2799](https://github.com/jakepurple13/OtakuWorld/pull/2799))
- Haze updated to 2.2 ([#2761](https://github.com/jakepurple13/OtakuWorld/pull/2761)), then 2.3
  ([#2798](https://github.com/jakepurple13/OtakuWorld/pull/2798))
- README rewritten for users first, with new Android and Desktop screenshots
  ([#2743](https://github.com/jakepurple13/OtakuWorld/pull/2743),
  [#2749](https://github.com/jakepurple13/OtakuWorld/pull/2749))
- `versionCode` is now minutes since 2024-01-01 (`OTAKU_VERSION_CODE`)
  ([#2708](https://github.com/jakepurple13/OtakuWorld/pull/2708))
- New help site at https://jakepurple13.github.io/OtakuWorld/, built from `docs/` with Zensical
  and published by `.github/workflows/docs.yml`
  ([#2736](https://github.com/jakepurple13/OtakuWorld/pull/2736)). It has page-change, sidebar,
  theme-switch, search and scroll-to-section animations, and follows reduced motion
  ([#2737](https://github.com/jakepurple13/OtakuWorld/pull/2737),
  [#2738](https://github.com/jakepurple13/OtakuWorld/pull/2738))
- Release steps and checklist in `docs/RELEASING.md`
  ([#2706](https://github.com/jakepurple13/OtakuWorld/pull/2706))
- Flaky ViewModel tests fixed ([#2703](https://github.com/jakepurple13/OtakuWorld/pull/2703),
  [#2731](https://github.com/jakepurple13/OtakuWorld/pull/2731)), and Compose UI and subtitle test
  flakes on Desktop ([#2779](https://github.com/jakepurple13/OtakuWorld/pull/2779))

---

## MangaWorld

### All Platforms (shared manga code)

#### New Features

- Reader: a **page rail scrollbar** on wide windows (tablet landscape, unfolded foldables,
  Desktop). Hover to see "Page n / N", drag to scrub, click to jump
  ([#2723](https://github.com/jakepurple13/OtakuWorld/pull/2723))
- Reader: **keyboard shortcuts** for Desktop and hardware keyboards. ↓ → Space for the next page,
  ↑ ← for the previous page, `]` `[` for chapters, C chapter list, G page grid, B bookmark, M
  reader mode, H bars, F fullscreen. Press `?` on Desktop to see them all
  ([#2723](https://github.com/jakepurple13/OtakuWorld/pull/2723))
- Reader: 3 new **Page number** styles. **Progress ring** is a small ring in the corner that
  fills as you read and grows to show the page number when you turn a page. **Wavy line** is a
  top progress line that ripples while you turn pages and lies flat when you stop. **Dot window**
  shows about 7 dots that slide as you read; the current dot stretches into a pill with the page
  number ([#2735](https://github.com/jakepurple13/OtakuWorld/pull/2735))
- Reader: a **None** page number style hides every page indicator, top progress line included.
  The floating bar's Pages item still follows its own switch
  ([#2776](https://github.com/jakepurple13/OtakuWorld/pull/2776))
- **Page translation** in the reader. Tap 文A: each page's text is found and read on your device,
  translated, and lettered back into its bubbles. Only the text leaves the device, and only if
  your translator is online. Android uses ML Kit; Desktop uses the built-in translator, Ollama or
  Custom
  ([#2782](https://github.com/jakepurple13/OtakuWorld/pull/2782),
  [#2784](https://github.com/jakepurple13/OtakuWorld/pull/2784),
  [#2785](https://github.com/jakepurple13/OtakuWorld/pull/2785),
  [#2786](https://github.com/jakepurple13/OtakuWorld/pull/2786),
  [#2787](https://github.com/jakepurple13/OtakuWorld/pull/2787)):
  - A progress chip (Finding, Translating, Lettering, Done) and a badge on each bubble
  - From ⇄ To options (hold 文A, or Shift+T): sound effects, lettering size, remember for this
    title, show original, and retranslate page
  - Tap a bubble to edit, retranslate or copy it. Peek at the original with a two-finger hold
    (Alt on Desktop). Desktop also has Compare (a divider slider) and a Bubbles side panel
  - **Translate chapters** from Details and from Downloads. Chapters download first if needed,
    and the translation is stored with the download. Rows show a progress ring and a language
    badge. On Android a queue runs in the background with a notification and Cancel
  - Opening a translated chapter turns translation on; moving to an untranslated one turns it off
  - **Settings › Manga page translation:** model downloads, a translated-pages cache with Clear,
    and **Your readers**: add your own text readers from a Hugging Face link or from files, for
    scripts the built-in readers don't cover
- **Customizable reader bar:** a new **Reader bar** settings screen where you drag buttons onto
  the reader's floating bar. Up to 6 items plus Gap and Divider, an optional ⋯ More menu, and
  separate layouts for Phone, Tablet and Desktop. Top-bar actions such as Bookmark and Translate
  can move to the bar. Styles: Bar, Toolbar and Split, with presets. Replaces the old
  floating-button bar mode. Included in backups, not in cloud sync
  ([#2794](https://github.com/jakepurple13/OtakuWorld/pull/2794),
  [#2795](https://github.com/jakepurple13/OtakuWorld/pull/2795))
- **Page editor:** press and hold a page (right-click, the pencil, or `E` on Desktop) to crop,
  draw, add text or arrows, or blur part of it, then save as PNG, JPEG or WebP, or share it
  ([#2754](https://github.com/jakepurple13/OtakuWorld/pull/2754))
- **Downloaded Chapters:** read chapters fade with an eye strip, covers show an unread count, and
  All / Unread / Read chips filter the list. Swipe right to mark read or unread. Select several
  chapters to mark them or delete them; deleted rows dissolve away. Desktop has a right-click
  menu
  ([#2774](https://github.com/jakepurple13/OtakuWorld/pull/2774),
  [#2775](https://github.com/jakepurple13/OtakuWorld/pull/2775))
- Reader: new **Page number** setting with 8 styles: Classic (default), Rolling pill, Scrubber,
  Edge rail, Story segments, Printed folio, Morphing pill, and Line only. Pick a style from live
  preview cards in Reader Settings or the in-reader settings sheet. Backups include the setting
  ([#2700](https://github.com/jakepurple13/OtakuWorld/pull/2700))
- Reader: new **Page number in floating bar** switch (on by default) to show or hide the Pages
  item in the floating bar ([#2700](https://github.com/jakepurple13/OtakuWorld/pull/2700))

#### Improvements

- Reader page number styles got a polish pass
  ([#2735](https://github.com/jakepurple13/OtakuWorld/pull/2735)):
  - **Story segments**: the page count sits in a roomier pill at the end of the segment row and
    stays visible. Empty segments are readable on dark pages, and chapters over 30 pages group
    pages so segments stay wide enough to see. Story segments now work for chapters of any length.
  - **Classic**: the page chip follows the end of the progress line.
  - **Rolling pill**: roomier, fills with your progress, and numbers no longer shift the pill's
    width.
  - **Scrubber**: a tick for each page in chapters of 40 pages or fewer, and the drag bubble shows
    a thumbnail of the page you'll land on.
  - **Edge rail**: roomier page flag, and pages you've read are tinted.
  - **Printed folio**: a soft shadow replaces the box, with a thin rule above the number.
  - **Morphing pill**: a small progress bar under the page count.
  - **Line only**: the line swells briefly on each page turn and has marks at 25, 50 and 75%.
- Reader: the Progress ring and Dot window are announced as "Page N of M" by screen readers and
  have full-size touch targets ([#2735](https://github.com/jakepurple13/OtakuWorld/pull/2735))
- Reader: the top progress line springs to each new page. Story segments splits it per page
  ([#2700](https://github.com/jakepurple13/OtakuWorld/pull/2700))

#### Bug Fixes

- Reader: Flip and Curl show the right page number, and jumping to a page lands on that page
  ([#2708](https://github.com/jakepurple13/OtakuWorld/pull/2708))
- Reader: scrolling up now loads the previous chapter. Pages no longer repeat or mix between
  chapters, and old chapters unload during long reading
  ([#2708](https://github.com/jakepurple13/OtakuWorld/pull/2708))
- Reader: page grid thumbnails load on sources that need a Referer
  ([#2708](https://github.com/jakepurple13/OtakuWorld/pull/2708))
- Only working image loaders are listed. A saved Glide or Panpf choice falls back to Kamel
  ([#2708](https://github.com/jakepurple13/OtakuWorld/pull/2708))
- Downloads: a partly downloaded chapter no longer counts as downloaded, Next and Previous work in
  downloaded chapters, and long chapters no longer crash the download
  ([#2708](https://github.com/jakepurple13/OtakuWorld/pull/2708))
- Desktop: a cancelled chapter can be downloaded again, and deleting from Downloads removes the
  files ([#2708](https://github.com/jakepurple13/OtakuWorld/pull/2708))
- Android 9/10: deleting a download now removes it
  ([#2708](https://github.com/jakepurple13/OtakuWorld/pull/2708))
- Details shows the downloaded icon for chapters it missed before, by matching each download to
  its chapter link ([#2774](https://github.com/jakepurple13/OtakuWorld/pull/2774))
- Reading a downloaded chapter no longer asks to add the title to Favorites
  ([#2774](https://github.com/jakepurple13/OtakuWorld/pull/2774))

### Android

#### Improvements

- The `full` APK ships for arm64-v8a only, so it is 22 MB smaller (54 MB). `noFirebase` still
  includes 32-bit ([#2788](https://github.com/jakepurple13/OtakuWorld/pull/2788))

#### Bug Fixes

- Fixed crashes (`Canvas: trying to use a recycled bitmap`) on the Details banner, cover handoff,
  and cover fade-in. Glide no longer clears images that are still on screen
  ([#2699](https://github.com/jakepurple13/OtakuWorld/pull/2699))

---

## AnimeWorld

### All Platforms

#### New Features

- **Picture size in the video player:** Fit, Fill, Stretch (and 1:1 on Desktop), zoom from 50%
  to 300% with pinch or Ctrl/⌘ + scroll, remembered per show
  ([#2746](https://github.com/jakepurple13/OtakuWorld/pull/2746))
- **Upscaling:** Off, FSR (AMD FSR 1) or Anime4K, with a before/after preview in settings and a
  sparkle button in the player. Greyed out on devices that can't run it. On Desktop, `U` cycles
  modes and right-clicking the video opens a menu
  ([#2757](https://github.com/jakepurple13/OtakuWorld/pull/2757))
- Episodes are marked watched once 90% has played, streamed or downloaded
  ([#2751](https://github.com/jakepurple13/OtakuWorld/pull/2751))
- Streams: after the episode loads, the loading screen plays a "cover dive". The poster grows to
  fill the screen, blurs and dims, then fades onto the player. Errors and cancels close the
  loading screen without it ([#2701](https://github.com/jakepurple13/OtakuWorld/pull/2701))
- Library videos: the player reveals from the video row you tapped. On phones the forced
  landscape rotation hides the reveal; it shows on tablets and desktop
  ([#2701](https://github.com/jakepurple13/OtakuWorld/pull/2701))

#### Bug Fixes

- The player no longer ignores every tap and key after the episode loading animation
  ([#2759](https://github.com/jakepurple13/OtakuWorld/pull/2759))
- The Cinematic player style's top bar is centered, and settings call it "Cinematic" to match the
  picker ([#2733](https://github.com/jakepurple13/OtakuWorld/pull/2733))

### Android

#### Bug Fixes

- Fixed release builds crashing on startup (`NoSuchMethodError` in `JSONObject`)
  ([#2710](https://github.com/jakepurple13/OtakuWorld/pull/2710))
- The player pauses when you press Home, turn off the screen, or another app starts playing audio
  ([#2708](https://github.com/jakepurple13/OtakuWorld/pull/2708))
- Streams load once and keep playing through rotation. Brightness resets when you leave the
  player, and streams resume where you left off
  ([#2708](https://github.com/jakepurple13/OtakuWorld/pull/2708))
- Cast and download buttons keep working after an error
  ([#2708](https://github.com/jakepurple13/OtakuWorld/pull/2708))
- Player controls no longer hide at random, and taps while paused no longer hide them
  ([#2733](https://github.com/jakepurple13/OtakuWorld/pull/2733))
- **Raise from bottom** in subtitle settings now moves ASS and SRT subtitles
  ([#2744](https://github.com/jakepurple13/OtakuWorld/pull/2744))
- A finished episode leaves the player instead of playing again from the start
  ([#2756](https://github.com/jakepurple13/OtakuWorld/pull/2756))

### Desktop

#### New Features

- **Generated subtitles for any video, with one-step setup**
  ([#2745](https://github.com/jakepurple13/OtakuWorld/pull/2745)):
  - "Generate subtitles…" works on every video in the library, not just downloads. If a video's
    folder is read-only, the subtitles are kept in AnimeWorld's own folder
  - A setup checklist installs what's missing (ffmpeg, whisper.cpp, the speech model) with
    **Install everything**, using Homebrew on Macs that have it
  - An install guide for macOS, Windows, and Linux when the app can't install something itself
  - **Settings › Subtitles** shows whether generation is ready and has an ffmpeg location row.
    Export can download ffmpeg too
- New **Set up** and **Tools** pages on the help site

#### Bug Fixes

- Local video library works with long folder paths
  ([#2708](https://github.com/jakepurple13/OtakuWorld/pull/2708))
- Cancelling an export or quitting no longer leaves ffmpeg, whisper, or `.part` files behind
  ([#2708](https://github.com/jakepurple13/OtakuWorld/pull/2708))
- The video player no longer shows only the top-left corner of the picture after a stream
  switches quality ([#2746](https://github.com/jakepurple13/OtakuWorld/pull/2746))
- Subtitle generation no longer fails when the downloaded whisper-cli was deleted; it downloads
  it again ([#2748](https://github.com/jakepurple13/OtakuWorld/pull/2748))

---

## NovelWorld

### All Platforms (shared novel code)

#### New Features

- Reader: **Previously, in ch. N** recap bar above each chapter. It's written on your device when
  you expand it, and can be turned off with the "Chapter recap" switch in the new reader settings
  sheet ([#2707](https://github.com/jakepurple13/OtakuWorld/pull/2707))

#### Bug Fixes

- Fixed the reader crashing on every chapter open
  ([#2708](https://github.com/jakepurple13/OtakuWorld/pull/2708))
- The chapter text always matches the chapter title after switching chapters quickly
  ([#2708](https://github.com/jakepurple13/OtakuWorld/pull/2708))

### Android

#### Improvements

- Release builds are now minified (R8), so the app is smaller
  ([#2708](https://github.com/jakepurple13/OtakuWorld/pull/2708))

---

## [33.0.0] - 2026-11-11

_Compare: https://github.com/jakepurple13/OtakuWorld/compare/v32.1.2...v33.0.0_

### Highlights

- **Native Mihon extension support in MangaWorld (Android).** Mihon/Tachiyomi extensions now load
  directly, without a bridge app. Includes a repo client with `index_v2` support, a trust gate, and
  per-source settings ([#2592](https://github.com/jakepurple13/OtakuWorld/pull/2592))
- **AnimeWorld and NovelWorld on Desktop.** Both apps now have a Desktop build alongside
  MangaWorld, with packaged installers for Windows, macOS, and Linux
  ([#2505](https://github.com/jakepurple13/OtakuWorld/pull/2505),
  [#2507](https://github.com/jakepurple13/OtakuWorld/pull/2507))
- **JavaScript/TypeScript extensions.** A new sandboxed extension format that runs on Android and
  Desktop ([#2509](https://github.com/jakepurple13/OtakuWorld/pull/2509),
  [#2511](https://github.com/jakepurple13/OtakuWorld/pull/2511))
- **Redesigned Extensions screen** with catalog shelves, extension details, and install progress
  ([#2601](https://github.com/jakepurple13/OtakuWorld/pull/2601))
- **New backup and restore wizard** that lets you pick exactly what to back up or restore, down to
  individual lists ([#2503](https://github.com/jakepurple13/OtakuWorld/pull/2503),
  [#2525](https://github.com/jakepurple13/OtakuWorld/pull/2525))
- **Dictionary and Glossary** for saving terms while you read
  ([#2492](https://github.com/jakepurple13/OtakuWorld/pull/2492))
- **Notifications timeline and Catch-up deck**
  ([#2588](https://github.com/jakepurple13/OtakuWorld/pull/2588))
- **Native Aniyomi and CloudStream extensions in AnimeWorld (Android).** Aniyomi extension APKs
  and CloudStream `.cs3` plugins load directly, without a bridge app
  ([#2611](https://github.com/jakepurple13/OtakuWorld/pull/2611),
  [#2612](https://github.com/jakepurple13/OtakuWorld/pull/2612))
- **Subtitle styling and offline subtitles in AnimeWorld.** A subtitle settings screen and an
  in-player quick sheet, plus HLS episode downloads that keep their subtitles
  ([#2613](https://github.com/jakepurple13/OtakuWorld/pull/2613))
- **Redesigned AnimeWorld Downloads screen** with live progress, failed downloads you can retry,
  and readable episode titles ([#2614](https://github.com/jakepurple13/OtakuWorld/pull/2614))
- **Cloud sync keeps each app's data separate.** Requires running a one-time SQL migration on
  existing Supabase projects; see `docs/supabase/SETUP.md`
  ([#2616](https://github.com/jakepurple13/OtakuWorld/pull/2616))

---

## Shared (all apps)

### All Platforms

#### New Features

- Update sources: choose which sources the update checker skips, under Settings > Sources &
  Extensions or from the filter button on Update check errors. The app's installed extensions are
  split into Checking and Skipped, with search and Skip all / Check all. One switch covers every
  language of an extension, like the source chooser. Skipped sources keep their
  favorites ([#2677](https://github.com/jakepurple13/OtakuWorld/pull/2677),
  [#2679](https://github.com/jakepurple13/OtakuWorld/pull/2679),
  [#2681](https://github.com/jakepurple13/OtakuWorld/pull/2681))
- Backup and restore now include Recently Viewed and Skipped Update Sources. The "History" entry
  is renamed "Search History", since it holds search queries
  ([#2683](https://github.com/jakepurple13/OtakuWorld/pull/2683))
- In-app banners: messages that used to appear as snackbars and toasts now show as a floating
  banner stack above the screen. The QR code sheet keeps its own messages. Banners can carry Undo
  or Retry actions, swipe away to dismiss, and fan out when you tap the stack while two or more
  are showing, with a Clear all button. Progress banners turn into their result in place. On
  Desktop and wide windows the stack sits at the top right; on narrow windows it sits at the top
  center ([#2676](https://github.com/jakepurple13/OtakuWorld/pull/2676))
- Quick actions: a bolt button in the top bar on Recent and Settings opens a card with
  Check for updates, Scan QR code, and Background tasks. Checking for updates runs in place with
  progress in a banner. On Desktop, press Cmd/Ctrl+K or use the Actions menu. Desktop update
  checks now report progress and can't run twice at once
  ([#2674](https://github.com/jakepurple13/OtakuWorld/pull/2674))
- Quick actions now include Update check errors. On that screen, the Share and Retry failed bar
  is no longer see-through and slides in when a check finishes with errors, the app's navigation
  bar is hidden, and the top bar stays pinned while you scroll
  ([#2675](https://github.com/jakepurple13/OtakuWorld/pull/2675))
- More quick actions: the card is now split into Tools and Go to groups, and Go to adds Global
  search, Lists, and Saved notifications, with counts for lists and saved items. On Desktop, the
  card has a filter field you can type into and move through with the arrow keys, Shift+Cmd/Ctrl+F
  opens Global search, and Cmd/Ctrl+/ (or the keyboard button in the title bar) opens a list of
  keyboard shortcuts. AnimeWorld's list also includes the video player keys
  ([#2688](https://github.com/jakepurple13/OtakuWorld/pull/2688))
- Daily overview: a recap of yesterday, opened from a new Daily overview row in quick actions. It
  shows a short summary, counts of chapters or episodes, titles, and updates, a by-hour graph, what
  you read, and what updated overnight. Every number comes from your own data; the AI model only
  writes the summary text. The summary engine is Automatic by default: on Android it tries Gemini
  Nano, then the AI Helper's downloaded Gemma model, and on Desktop it uses the AI Helper's Ollama
  model while Ollama is running. The AI Helper's cloud provider is used only if you pick it. When
  no model is available, the summary is a plain sentence built from the counts. A settings page
  turns the feature on or off, picks the engine, and (Android) sets up a morning notification at a
  time you choose, with Open overview and Continue actions and an option to skip quiet days. Reads
  now record their time, so the graph and list fill in from the day after you update
  ([#2692](https://github.com/jakepurple13/OtakuWorld/pull/2692))
- AnimeWorld player styles: Classic (full-width bars), Floating (rounded pills and a control dock),
  and Theater (bars that fade in from the edges). Pick one in Play Settings or onboarding, with a
  live preview of the player while you choose. Classic is the default. The bars use your blur kind
  when Video player blur is on, and the Floating dock has a playback speed button
  ([#2665](https://github.com/jakepurple13/OtakuWorld/pull/2665))
- Extensions screen redesigned with catalog shelves, an installed pane, per-catalog pages, and an
  extension detail sheet with install progress. Failed catalogs now show an error with a retry
  button ([#2601](https://github.com/jakepurple13/OtakuWorld/pull/2601))
- JavaScript/TypeScript extension loader: on-device TypeScript stripping, sandboxed QuickJs
  runtime, local/remote/bundled discovery, and hot load/unload. JS extensions show up as regular
  sources ([#2509](https://github.com/jakepurple13/OtakuWorld/pull/2509))
- Extension update mode setting: automatic, notify, or disabled
  ([#2509](https://github.com/jakepurple13/OtakuWorld/pull/2509))
- Backup and restore wizard: step-by-step screens, choose which items to include, per-item results,
  and a peek at a backup's contents before you restore
  ([#2503](https://github.com/jakepurple13/OtakuWorld/pull/2503))
- Backup and restore: choose individual custom lists. A failure in one row no longer fails the
  whole backup ([#2525](https://github.com/jakepurple13/OtakuWorld/pull/2525))
- Backup and restore now shows how long the operation took
  ([f86413762](https://github.com/jakepurple13/OtakuWorld/commit/f86413762))
- Encrypted settings are now included in backups
  ([52fb4ca73](https://github.com/jakepurple13/OtakuWorld/commit/52fb4ca73))
- Dictionary and Glossary: create, edit, search, and sort entries in a list-detail layout. Open it
  from Library settings or settings search
  ([#2492](https://github.com/jakepurple13/OtakuWorld/pull/2492))
- Dictionary entries are included in backup and restore
  ([6103ad532](https://github.com/jakepurple13/OtakuWorld/commit/6103ad532))
- Notifications screen redesigned as a timeline with multi-select. Adds a Catch-up deck with swipe
  gestures and a Skip/Delete toggle. Swipe directions match the buttons
  ([#2588](https://github.com/jakepurple13/OtakuWorld/pull/2588))
- Custom list detail screen overhauled: sort, grid/list view, filters, multi-select, move items
  between lists, and random pick
  ([#2594](https://github.com/jakepurple13/OtakuWorld/pull/2594))
- Info action when a single item is selected in a custom list
  ([4cf4d57c6](https://github.com/jakepurple13/OtakuWorld/commit/4cf4d57c6))
- Pick a cover image for a custom list
  ([#2570](https://github.com/jakepurple13/OtakuWorld/pull/2570))
- Add to List: pick several lists at once. Lists that already have the title are disabled, and a
  new list can be created and checked right in the sheet
  ([#2625](https://github.com/jakepurple13/OtakuWorld/pull/2625))
- Cloud sync: choose which tables back up to the cloud, per device
  ([#2490](https://github.com/jakepurple13/OtakuWorld/pull/2490))
- Sign-out now shows a sheet where you choose what happens to local data (favorites, chapters
  watched, and more) ([#2491](https://github.com/jakepurple13/OtakuWorld/pull/2491))
- Activity timer (time spent reading/watching) now syncs to the cloud and is included in backups
  ([#2513](https://github.com/jakepurple13/OtakuWorld/pull/2513))
- Account info: account statistics detail screen with animated charts, daily average, and top
  heat-map stats. Shows your signed-in user info
  ([#2506](https://github.com/jakepurple13/OtakuWorld/pull/2506),
  [#2486](https://github.com/jakepurple13/OtakuWorld/pull/2486),
  [e07e984ab](https://github.com/jakepurple13/OtakuWorld/commit/e07e984ab),
  [3fe19cb52](https://github.com/jakepurple13/OtakuWorld/commit/3fe19cb52))
- About screen shows the app icon, build time, Git SHA, and other build details. App info moved to
  its own screen ([#2517](https://github.com/jakepurple13/OtakuWorld/pull/2517),
  [757662764](https://github.com/jakepurple13/OtakuWorld/commit/757662764),
  [6137aa303](https://github.com/jakepurple13/OtakuWorld/commit/6137aa303))
- New "Ugly" and "MyEyes" color schemes
  ([#2556](https://github.com/jakepurple13/OtakuWorld/pull/2556))
- New "Glass" blur style using HazeGlass
  ([4797f8eb3](https://github.com/jakepurple13/OtakuWorld/commit/4797f8eb3))
- "Check for updates" option in the item options sheet
  ([08ff7d137](https://github.com/jakepurple13/OtakuWorld/commit/08ff7d137))
- AI chat: manage local LLM models from a new model management screen
  ([#2512](https://github.com/jakepurple13/OtakuWorld/pull/2512))
- New Options Sheet UI to allow for better accessibility
  ([#2620](https://github.com/jakepurple13/OtakuWorld/pull/2620))
- Refreshed onboarding: a Sources page that explains extensions and sets preferred languages, more
  appearance options, chapter swipe actions, a biometric lock shortcut, and a Tips & Gestures page
  where you can try hidden gestures. The tips also live under Settings › Discover, and each app
  adds its own (MangaWorld reader, AnimeWorld player, NovelWorld reader)
  ([#2627](https://github.com/jakepurple13/OtakuWorld/pull/2627))
- Details screen chapter multi-select: long-press a chapter to start selecting, then mark as read
  or unread, bookmark, download or delete downloads, select all, or invert the selection from a
  floating toolbar. Read and Share appear when one chapter is selected. Marking and bookmarking can
  be undone from the snackbar ([#2641](https://github.com/jakepurple13/OtakuWorld/pull/2641))
- Details screen transition: opening an item from a cover or list row flies its cover and title
  into the Details header, and back on return
  ([#2643](https://github.com/jakepurple13/OtakuWorld/pull/2643))
- Global search: tap a source to open its own results screen and keep scrolling to load more pages.
  Pages are marked with dividers, a failed page can be retried, and returning from Details keeps
  your place. This replaces the source results bottom sheet
  ([#2646](https://github.com/jakepurple13/OtakuWorld/pull/2646))
- Redesigned History screen: items are grouped by day with sticky headers, and you can search by
  title or filter by source. Swipe or multi-select to remove items, with Undo. Items from sources
  you don't have installed are marked, and each row has an info button for the options sheet
  ([#2648](https://github.com/jakepurple13/OtakuWorld/pull/2648))

#### Improvements

- Motion pass: screens now move with a short slide and crossfade, and predictive back shrinks the
  page you're leaving. List rows animate when they're added, removed or reordered. Loading,
  results and empty states crossfade instead of cutting. Covers spring back on release. Timings
  follow the expressiveness setting. Tapping a note on the Notes screen grows the card into a
  full-screen editor that saves when you leave. Haptics added for pull-to-refresh, slide-to-confirm,
  favoriting and long-pressing a favorites group. Settings groups cascade in when Settings opens,
  onboarding pages drift as you swipe, and player spinners and the cast play/pause button animate
- Extension screens updated to Material 3 Expressive components, with layout and visibility
  animations ([c532d1784](https://github.com/jakepurple13/OtakuWorld/commit/c532d1784),
  [809bf9625](https://github.com/jakepurple13/OtakuWorld/commit/809bf9625))
- Remote extensions now show their language and NSFW flag
  ([#2601](https://github.com/jakepurple13/OtakuWorld/pull/2601))
- Catch-up moved to its own screen. Notifications use a Material 3 Scaffold with an animated top
  app bar ([515ce57f8](https://github.com/jakepurple13/OtakuWorld/commit/515ce57f8),
  [b5e7c276d](https://github.com/jakepurple13/OtakuWorld/commit/b5e7c276d))
- Recent screen: the offline indicator moved to the top app bar
  ([#2525](https://github.com/jakepurple13/OtakuWorld/pull/2525))
- Bookmarks display reworked ([#2570](https://github.com/jakepurple13/OtakuWorld/pull/2570))
- Custom list item covers use a new layout with higher resolution
  ([#2570](https://github.com/jakepurple13/OtakuWorld/pull/2570))
- Details header animates size changes
  ([b31f12b7f](https://github.com/jakepurple13/OtakuWorld/commit/b31f12b7f))
- Details screen opens faster: the cover shows right away from the screen you came from, its
  colors are worked out in the background, and the colors stay when you rotate
  ([#2643](https://github.com/jakepurple13/OtakuWorld/pull/2643))
- Choosing a language in the source chooser: a multi-language extension opens in one tap in your
  current or preferred language. A language pill on the row opens a searchable grid of every
  language, with your preferred languages first
  ([#2645](https://github.com/jakepurple13/OtakuWorld/pull/2645))
- AI chat input moved to the bottom bar and handles the keyboard correctly
  ([#2522](https://github.com/jakepurple13/OtakuWorld/pull/2522))
- Sensitive settings now use encrypted DataStore (Google Tink)
  ([#2532](https://github.com/jakepurple13/OtakuWorld/pull/2532))
- Pre-release screen shows only the files for your platform: APKs on Android, and this app's
  installers on Desktop
  ([#2650](https://github.com/jakepurple13/OtakuWorld/pull/2650))
- Manga reader, novel reader and anime player now take their colors from the cover when opened
  from an item's details page ([#2657](https://github.com/jakepurple13/OtakuWorld/pull/2657))
- Redesigned Scan QR code sheet: a larger camera view, a flashlight toggle, a result panel with
  clearer actions, and an image drop zone on Desktop when there is no camera. The Supabase scanner
  masks the anon key and shows sync settings in readable units
  ([#2659](https://github.com/jakepurple13/OtakuWorld/pull/2659))
- Sharing by QR code now shows a share card with the cover, title, source and scan instructions,
  which is also what Share and Save export. The card can take its colors from the cover, and a
  Copy link action was added. Supabase config sharing shows the sync settings on the card and
  keeps the anon key out of the shared image
  ([#2660](https://github.com/jakepurple13/OtakuWorld/pull/2660))
- Redesigned Favorites screen with Overview and Library tabs. Overview shows your stats, recently
  added titles, titles saved from more than one source and titles not checking for updates, each
  with a See all into Library. Library has a list or grid view, A–Z / chapters / added sorting
  with section headers, an A–Z jump rail, and removable filter chips. Sources moved into a
  searchable filter sheet
  ([#2663](https://github.com/jakepurple13/OtakuWorld/pull/2663))
- Favorites search now covers titles, descriptions and your notes, matches words by their start,
  ignores accents, ranks title matches first and highlights what matched
  ([#2663](https://github.com/jakepurple13/OtakuWorld/pull/2663))

#### Bug Fixes

- Sources marked incognito no longer add to History or mark chapters and episodes as read
  ([#2690](https://github.com/jakepurple13/OtakuWorld/pull/2690))
- Rows restored with Undo in History and Notifications now reappear in view, instead of staying
  scrolled off the top ([#2676](https://github.com/jakepurple13/OtakuWorld/pull/2676))
- Fixed removing items from a custom list
  ([#2598](https://github.com/jakepurple13/OtakuWorld/pull/2598))
- Fixed custom list items being soft-deleted by the parent list's id instead of their own
  ([#2489](https://github.com/jakepurple13/OtakuWorld/pull/2489))
- Signing in now updates immediately; an app restart is no longer needed
  ([#2528](https://github.com/jakepurple13/OtakuWorld/pull/2528))
- Fixed the logout loading dialog being hidden behind the auth state transition
  ([#2491](https://github.com/jakepurple13/OtakuWorld/pull/2491))
- Backup/restore wizards now honor the selected items. Fixed a silent list-filter skip and a
  Desktop zip race ([4fda999d4](https://github.com/jakepurple13/OtakuWorld/commit/4fda999d4),
  [#2525](https://github.com/jakepurple13/OtakuWorld/pull/2525))
- JS extensions: fixed crashes on large responses and on concurrent access to the QuickJs runtime
  ([#2511](https://github.com/jakepurple13/OtakuWorld/pull/2511))
- Fixed bottom toolbar and snackbar padding on the Notifications and Catch-up screens
  ([62ab8482a](https://github.com/jakepurple13/OtakuWorld/commit/62ab8482a),
  [#2588](https://github.com/jakepurple13/OtakuWorld/pull/2588))
- Fixed update status transition and disabled state in the options sheet
  ([6e4048f4d](https://github.com/jakepurple13/OtakuWorld/commit/6e4048f4d),
  [266d1fc8c](https://github.com/jakepurple13/OtakuWorld/commit/266d1fc8c))
- The options sheet now slides up the first time it opens instead of appearing instantly
  ([#2626](https://github.com/jakepurple13/OtakuWorld/pull/2626))
- Fixed Settings deep links ([#2507](https://github.com/jakepurple13/OtakuWorld/pull/2507))
- Cloud sync: MangaWorld, AnimeWorld, and NovelWorld signed into the same account no longer share
  favorites, history, lists, and other synced data. Each app now keeps its own data and its own
  cloud backups. Existing projects must run `docs/supabase/migration_add_app_column.sql` after
  updating every app; until then sync shows a "schema is out of date" error. Each app re-uploads
  its local data on its first sync after the migration. Cloud backups made before this change no
  longer appear in restore ([#2616](https://github.com/jakepurple13/OtakuWorld/pull/2616))
- Recent screen: swiping the source icon now follows the source chooser's order, including
  language order within an extension, opens on the chosen source, and no longer snaps back on
  short swipes ([#2647](https://github.com/jakepurple13/OtakuWorld/pull/2647))
- Cloud sync: fixed a crash on Wi-Fi when the app was reopened or rotated while signed in
  ([#2655](https://github.com/jakepurple13/OtakuWorld/pull/2655))
- Supabase config: scanning a config QR code no longer fills the poll interval and retry delays
  with milliseconds, which saved them far too large
  ([#2660](https://github.com/jakepurple13/OtakuWorld/pull/2660))
- Scan QR code: the scan-from-image button is always available, including after a code is read
  and when camera permission is denied, and the sheet now slides up when opened
  ([#2661](https://github.com/jakepurple13/OtakuWorld/pull/2661))
- Cloud sync: unfavoriting while signed in now takes effect right away. Before, the item stayed
  marked as a favorite on its details page but was missing from the favorites list until the next
  sync removed it ([#2689](https://github.com/jakepurple13/OtakuWorld/pull/2689))

#### Removed

- AI recommendation providers, settings, and screens
  ([#2509](https://github.com/jakepurple13/OtakuWorld/pull/2509))
- Custom server sync ([0e723f117](https://github.com/jakepurple13/OtakuWorld/commit/0e723f117))
- In-app WebView screen ([d3843280b](https://github.com/jakepurple13/OtakuWorld/commit/d3843280b))
- Details screen: the Mark As drawer, the Batch Download sheet, and the chapter long-press options
  sheet, replaced by chapter multi-select
  ([#2641](https://github.com/jakepurple13/OtakuWorld/pull/2641))

### Android Only

#### New Features

- Translation models sheet redesigned. It shows how much storage each language uses, lets you
  download languages for offline use, and deletes one language or several at once, always with a
  confirm. A new "Translate into" setting picks the language every translation uses; it is English
  by default
  ([#2678](https://github.com/jakepurple13/OtakuWorld/pull/2678))
- Screensaver (Daydream) with adaptive layout, date and battery card, and sensor-based rotation.
  Includes cover carousel, history feed, stats, and custom-list screensavers, and a link to the
  system screensaver settings ([#2577](https://github.com/jakepurple13/OtakuWorld/pull/2577),
  [#2579](https://github.com/jakepurple13/OtakuWorld/pull/2579),
  [18cf9bd07](https://github.com/jakepurple13/OtakuWorld/commit/18cf9bd07))
- Home screen widget showing the notification count, with in-app pinning
  ([#2556](https://github.com/jakepurple13/OtakuWorld/pull/2556))
- Sign in with Android Credential Manager, which can also save your password
  ([#2517](https://github.com/jakepurple13/OtakuWorld/pull/2517))
- Richer update notifications. Each title lists its new chapters or episodes ("3 new chapters"),
  with a Download action in MangaWorld. The update check shows progress per source (segmented on
  Android 16), and the finished notification says what was found and what failed. Tapping it opens
  a new Update check errors screen for the last check, with Retry failed and Share
  ([#2672](https://github.com/jakepurple13/OtakuWorld/pull/2672))
- Extension installs now use the native Android PackageInstaller instead of Ackpine. Installs run
  one at a time and show pending-confirmation, permission-required, and cancelled states. Sources
  reload right after a successful install
  ([#2524](https://github.com/jakepurple13/OtakuWorld/pull/2524))
- Notify on Boot now also restores saved update notifications after the app is updated, since
  Android clears an app's notifications when it updates
  ([#2680](https://github.com/jakepurple13/OtakuWorld/pull/2680))

#### Bug Fixes

- Extension install: fixed retry deleting the downloaded file, a session leak when commit fails,
  installs hanging when the confirmation dialog can't be shown, and duplicate status updates
  ([#2524](https://github.com/jakepurple13/OtakuWorld/pull/2524))
- Fixed a crash when a package icon can't be found
  ([#2524](https://github.com/jakepurple13/OtakuWorld/pull/2524))
- Screensaver: fixed orientation handling and scaffold padding
  ([#2579](https://github.com/jakepurple13/OtakuWorld/pull/2579),
  [ce9b4ca80](https://github.com/jakepurple13/OtakuWorld/commit/ce9b4ca80))
- Fixed bundled JS extensions not building or packaging on Android
  ([#2511](https://github.com/jakepurple13/OtakuWorld/pull/2511))
- Notify on boot now only re-posts notifications that were still in the tray, not every saved
  notification ([#2644](https://github.com/jakepurple13/OtakuWorld/pull/2644))
- Fixed the QR code share button not copying the QR code image to the clipboard
  ([#2656](https://github.com/jakepurple13/OtakuWorld/pull/2656))
- Cover images are now cached in memory, so going back to Recent or another cover grid no longer
  reloads every cover ([#2662](https://github.com/jakepurple13/OtakuWorld/pull/2662))
- Update notifications: the group summary now goes away once every title is cleared, swiping a
  title away no longer marks a different title as seen, and the summary's update count is no
  longer one short ([#2673](https://github.com/jakepurple13/OtakuWorld/pull/2673))
- Fixed a crash when a cover was an animated GIF. Covers now load as still images, so animated
  covers show their first frame ([#2676](https://github.com/jakepurple13/OtakuWorld/pull/2676))

### Desktop Only

#### New Features

- Local translation on Desktop: a new Translation settings page with two engines, Ollama and
  Custom (any OpenAI-compatible server). Pick the language to translate into, check the server
  connection, manage Ollama models, and try a translation before using it on descriptions
  ([#2678](https://github.com/jakepurple13/OtakuWorld/pull/2678))
- AnimeWorld Desktop player: click the video to show or hide the bars, double-click for
  fullscreen, and the mouse cursor hides with the bars. Keyboard shortcuts for play/pause, seeking,
  skipping the opening, volume, mute, captions, speed, and jumping by percent (press `?` in the
  player for the list), with on-screen feedback for each. Play Settings and onboarding now have a
  Player section with the style picker, subtitles, and the blur switch
  ([#2665](https://github.com/jakepurple13/OtakuWorld/pull/2665))
- Desktop apps use a native title bar: the system's own window buttons, drag, snap, maximize, and
  resize, colored to match the app theme
  ([#2668](https://github.com/jakepurple13/OtakuWorld/pull/2668))
- Biometric authentication using KSafe
  ([70dfd0a3d](https://github.com/jakepurple13/OtakuWorld/commit/70dfd0a3d))
- Desktop apps show their real app icon
  ([#2507](https://github.com/jakepurple13/OtakuWorld/pull/2507))
- Desktop apps check for updates on launch and show an update dialog with download, skip this
  version, later, and restart-to-install options
  ([#2650](https://github.com/jakepurple13/OtakuWorld/pull/2650))
- New "Updates" group in Desktop Settings: Check now, Check automatically toggle, update track
  (Nightly or Stable), and a Download from GitHub fallback. Nightly builds get nightly and stable
  updates; stable builds get stable updates only
  ([#2650](https://github.com/jakepurple13/OtakuWorld/pull/2650))
- New desktop package formats: ZIP for macOS, an NSIS installer for Windows (replaces MSI), and
  AppImage for Linux. Desktop builds are unsigned for now
  ([#2650](https://github.com/jakepurple13/OtakuWorld/pull/2650))

#### Improvements

- Encrypted credential storage via DataStore and Tink. Improved encryption key handling
  ([#2525](https://github.com/jakepurple13/OtakuWorld/pull/2525),
  [25db5ddca](https://github.com/jakepurple13/OtakuWorld/commit/25db5ddca),
  [52fb4ca73](https://github.com/jakepurple13/OtakuWorld/commit/52fb4ca73))
- MangaWorld Mihon extension conversion and load failures are now saved to Settings > Exceptions
  with their full stack trace ([#2658](https://github.com/jakepurple13/OtakuWorld/pull/2658))
- Desktop splash screen appears the moment the app launches and its loading bar stays smooth
  while the app starts, instead of pausing
  ([#2669](https://github.com/jakepurple13/OtakuWorld/pull/2669))

#### Bug Fixes

- Fixed packaged desktop apps failing to launch: the `jdk.unsupported` module is now included in
  the runtime image ([#2531](https://github.com/jakepurple13/OtakuWorld/pull/2531))
- Fixed packaged desktop apps failing to start with a missing Skiko native library
  ([#2650](https://github.com/jakepurple13/OtakuWorld/pull/2650))
- Fixed Mihon (MangaWorld) and Aniyomi/CloudStream (AnimeWorld) extensions showing "Failed to
  convert" in packaged desktop apps: the `jdk.zipfs` module is now included in the runtime image
  ([#2664](https://github.com/jakepurple13/OtakuWorld/pull/2664))
- Fixed MangaWorld, AnimeWorld, and NovelWorld on macOS all sharing one bundle ID
  (`com.programmersbox.desktop`); each now has its own (`com.programmersbox.<app>world`)
  ([#2670](https://github.com/jakepurple13/OtakuWorld/pull/2670))

### Under the Hood

- Favorites and notes use SQLite FTS5 full-text indexes (favorites database v8, notes database
  v3). Android now uses the bundled SQLite driver, since the platform SQLite has no FTS5
  ([#2663](https://github.com/jakepurple13/OtakuWorld/pull/2663))
- Kotlin 2.4.20, Gradle 9.7.1, KSP 2.3.11, SDK 37.2, Java 21
  ([#2573](https://github.com/jakepurple13/OtakuWorld/pull/2573),
  [e850dba7e](https://github.com/jakepurple13/OtakuWorld/commit/e850dba7e),
  [#2525](https://github.com/jakepurple13/OtakuWorld/pull/2525))
- MaterialKolor 5.0.1 to 6.0.0-beta01
  ([#2591](https://github.com/jakepurple13/OtakuWorld/pull/2591))
- Haze to 2.0.1 ([45eb3173e](https://github.com/jakepurple13/OtakuWorld/commit/45eb3173e))
- Room 3.0.0 stable, supabase-kt 3.7.0, OkHttp 5.4.0, and other dependency updates
  ([#2509](https://github.com/jakepurple13/OtakuWorld/pull/2509),
  [#2517](https://github.com/jakepurple13/OtakuWorld/pull/2517),
  [#2522](https://github.com/jakepurple13/OtakuWorld/pull/2522),
  [377b49c0a](https://github.com/jakepurple13/OtakuWorld/commit/377b49c0a))
- Nucleus framework migrated to `dev.nucleusframework` 2.1.10
  ([8e1cbea83](https://github.com/jakepurple13/OtakuWorld/commit/8e1cbea83))
- Navigation migrated to Koin Navigation3 and a `Navigator` interface
  ([#2509](https://github.com/jakepurple13/OtakuWorld/pull/2509),
  [#2512](https://github.com/jakepurple13/OtakuWorld/pull/2512))
- Deep link handling centralized in a `DeepLinks` utility
  ([ed3fd7370](https://github.com/jakepurple13/OtakuWorld/commit/ed3fd7370))
- `KmpFirebaseConnection` removed
  ([#2506](https://github.com/jakepurple13/OtakuWorld/pull/2506))
- UI utilities and repositories moved to `sharedcomponents`. Koog integration split into
  platform-specific modules ([#2512](https://github.com/jakepurple13/OtakuWorld/pull/2512))
- New `kmpmodels:extensioninterfaces` module with the shared extension contract
  ([#2509](https://github.com/jakepurple13/OtakuWorld/pull/2509))
- iOS platform stubs added; the database migrated to Room Multiplatform
  ([#2535](https://github.com/jakepurple13/OtakuWorld/pull/2535))
- Large unit test suite for DAOs, repositories, and ViewModels. Unit tests now run in CI
  ([#2489](https://github.com/jakepurple13/OtakuWorld/pull/2489),
  [#2535](https://github.com/jakepurple13/OtakuWorld/pull/2535))
- Component showcase: a Compose Desktop dev tool for browsing `@ShowcaseComponent` composables
  ([#2540](https://github.com/jakepurple13/OtakuWorld/pull/2540))
- Baseline profiles and macrobenchmarks for all three apps
  ([#2486](https://github.com/jakepurple13/OtakuWorld/pull/2486))
- Custom `applicationIdSuffix` for Debug and Beta builds
  ([bfba05227](https://github.com/jakepurple13/OtakuWorld/commit/bfba05227))
- Desktop app initialization unified with a `desktopSetup` utility
  ([9504c589b](https://github.com/jakepurple13/OtakuWorld/commit/9504c589b))
- CI: desktop build workflows for all apps, desktop builds in nightly releases, and
  `actions/checkout` v7 ([#2507](https://github.com/jakepurple13/OtakuWorld/pull/2507),
  [#2512](https://github.com/jakepurple13/OtakuWorld/pull/2512),
  [#2560](https://github.com/jakepurple13/OtakuWorld/pull/2560))
- Version bumped to 33.0.0 ([#2486](https://github.com/jakepurple13/OtakuWorld/pull/2486))
- Source contract additions in `kmpmodels`: `KmpStorage` gains `subtitles`, `server`, `mimeType`,
  and `extras`; `KmpApiService` gains `canCast` and `resolve()`; external catalogs gain
  `install`/`uninstall` hooks ([#2611](https://github.com/jakepurple13/OtakuWorld/pull/2611))
- Build guard: an app can't depend on both `:mihonsupport` and `:source_utilities:aniyomi`,
  because they share `eu.kanade.tachiyomi.network.*`
  ([#2611](https://github.com/jakepurple13/OtakuWorld/pull/2611))

---

## MangaWorld

### Android

#### New Features

- Native Mihon extension support. Installed Mihon/Tachiyomi extensions load directly, without the
  bridge app ([#2592](https://github.com/jakepurple13/OtakuWorld/pull/2592)):
  - Fetch Mihon extension repos, including `index_v2` repos
  - Extension trust gate with persisted trusted extensions
  - Settings screen for configurable Mihon sources
  - Cloudflare and WebView interceptors for protected sources
  - Legacy Tachiyomi bridges are skipped when native support is present
- Global search: choose which languages Mihon extensions search in
  ([#2607](https://github.com/jakepurple13/OtakuWorld/pull/2607))
- Mihon sources show their display names instead of internal ids across the app
  ([#2592](https://github.com/jakepurple13/OtakuWorld/pull/2592),
  [#2596](https://github.com/jakepurple13/OtakuWorld/pull/2596))

#### Improvements

- Beta builds use R8 minification and resource shrinking
  ([#2522](https://github.com/jakepurple13/OtakuWorld/pull/2522),
  [#2571](https://github.com/jakepurple13/OtakuWorld/pull/2571))
- Smaller release APK, from 73.2 MB to 32.6 MB: code and native libraries are compressed, and
  unused desktop-only libraries are no longer bundled
  ([#2624](https://github.com/jakepurple13/OtakuWorld/pull/2624))
- OkHttp Brotli support for extensions, plus ProGuard rules for extension loading
  ([9caabf48f](https://github.com/jakepurple13/OtakuWorld/commit/9caabf48f))

#### Bug Fixes

- Fixed MangaDex crash: Brotli removed from the default client, `okhttp-zstd` shipped instead
  ([#2592](https://github.com/jakepurple13/OtakuWorld/pull/2592))
- Fixed global search crash with Mihon extensions (ProtoBuf now registered in Injekt)
  ([#2595](https://github.com/jakepurple13/OtakuWorld/pull/2595))
- Mihon: fixed crashes from partially initialized manga/chapter data, main-thread catalog loading,
  `libquickjs` collisions, and extensions failing under R8
  ([#2592](https://github.com/jakepurple13/OtakuWorld/pull/2592))
- Mihon: one bad extension no longer breaks the rest. The list reloads after an extension is
  uninstalled ([#2592](https://github.com/jakepurple13/OtakuWorld/pull/2592))
- Mihon: repo URLs must use https, and https-to-http redirects are blocked
  ([#2592](https://github.com/jakepurple13/OtakuWorld/pull/2592))
- Mihon: the source chooser saves the source key, not the display name
  ([#2592](https://github.com/jakepurple13/OtakuWorld/pull/2592))
- Activity time from the legacy reader is migrated and synced
  ([#2513](https://github.com/jakepurple13/OtakuWorld/pull/2513))

### Desktop

#### New Features

- MangaWorld Desktop: install and use Mihon extensions from Mihon repos (non-Cloudflare sources;
  source settings not yet available on desktop)

#### Improvements

- Distinct package name and per-platform app icons for Windows, macOS, and Linux installers
  ([#2507](https://github.com/jakepurple13/OtakuWorld/pull/2507))

#### Bug Fixes

- See [Shared > Desktop Only](#desktop-only) for the packaged-app launch fix

### All Platforms (shared manga code)

#### New Features

- Reader: bookmark chapters ([01b23d302](https://github.com/jakepurple13/OtakuWorld/commit/01b23d302))
- Reader: "Add to Dictionary" quick-add button in the top bar
  ([#2492](https://github.com/jakepurple13/OtakuWorld/pull/2492))

#### Improvements

- Downloads screen uses the Material 3 Expressive API and sorts chapters better
  ([b4fbd59b2](https://github.com/jakepurple13/OtakuWorld/commit/b4fbd59b2))
- Reader pages animate size changes
  ([cf06671d7](https://github.com/jakepurple13/OtakuWorld/commit/cf06671d7))
- Reader motion ([#2691](https://github.com/jakepurple13/OtakuWorld/pull/2691)):
  - Loading pages show a panel-shaped shimmer with a wavy progress ring, then settle in.
  - Failed pages shake once, and the retry icon spins while the page reloads.
  - The chapter-end card draws a check and shows how far through the series the next chapter is.
  - Changing chapters drops a banner with the chapter name and page count, replacing the
    "Marked as read" toast. In the pager modes the new chapter also slides in.
  - Adding a bookmark pops the icon with a small burst.
  - A thin progress line and a page label show while the bars are hidden.
  - Switching between List and Pager keeps the current page in place while it morphs.

#### Bug Fixes

- Reader: the current chapter stays in sync while reading
  ([#2570](https://github.com/jakepurple13/OtakuWorld/pull/2570))
- Reader: tapping retry on a failed page now reloads it. Before, it did nothing. ([#2691](https://github.com/jakepurple13/OtakuWorld/pull/2691))

---

## AnimeWorld

### Android

#### New Features

- **Episode loading screen**
  ([#2684](https://github.com/jakepurple13/OtakuWorld/pull/2684)):
  - Tapping an episode shows a full-screen loading screen (cover, progress checklist, Cancel)
    while sources are found and the stream resolves, and holds it until the player is on screen
  - Picking from several sources happens in a sheet
  - Errors offer Retry / Try another source
  - Downloads show a spinner on the episode row while the stream resolves
  - The player shows a buffering percentage before the first frame
- **Native Aniyomi extension support** (`:source_utilities:aniyomi`)
  ([#2611](https://github.com/jakepurple13/OtakuWorld/pull/2611)):
  - Aniyomi anime extension APKs load directly, without a bridge app, the same way MangaWorld
    loads Mihon extensions
  - Repo client for legacy `index.min.json` and `index_v2`, a signing-key trust gate, and a loader
    for extension lib versions 14, 16, and 17
  - Episodes, hosters, and videos map from the extension, including lazy hosters and the
    extension's local proxy server
  - Per-extension settings open from the gear on the extension
  - Aniyomi sources show up on the Extensions screen, in the installed list, global search, and
    the language sheet
- **Native CloudStream plugin support** (`:source_utilities:cloudstream`, GPL-3.0; AnimeWorld
  only) ([#2612](https://github.com/jakepurple13/OtakuWorld/pull/2612)):
  - CloudStream `.cs3` plugins download from a repo, are checked against their SHA-256, and load
    from app-private storage
  - Trust is per repo; plugins from an untrusted repo are stored but never loaded until you trust
    the repo
  - A plugin that fails to load becomes a placeholder instead of crashing the app
  - Plugin settings open from the extension
- Subtitles for extension streams ([#2611](https://github.com/jakepurple13/OtakuWorld/pull/2611)):
  - Sidecar subtitle tracks load with the video, and a default track is picked (your device
    language as a whole word, then English, preferring full dialogue over signs/songs tracks)
  - CC menu in the player's top bar to switch tracks or turn subtitles off
- The quality picker groups streams by server and resolves lazy links before playing, with
  progress and a message if a link can't be resolved
  ([#2611](https://github.com/jakepurple13/OtakuWorld/pull/2611))
- **Subtitle settings** (Settings › Player › Subtitles)
  ([#2613](https://github.com/jakepurple13/OtakuWorld/pull/2613)):
  - Size, font, text color, edge style, background opacity, and how far subtitles sit above the
    bottom, with a live preview
  - Use embedded styles, turn subtitles on automatically, preferred languages, and skip
    signs/songs tracks
  - Uses your dynamic theme colors
- **In-player subtitle sheet**: tap CC to switch tracks, change the size, toggle the background
  box, or jump to the full settings. A side panel in landscape and a bottom sheet in portrait
  ([#2613](https://github.com/jakepurple13/OtakuWorld/pull/2613))
- **Episode downloads for Aniyomi and CloudStream sources**
  ([#2613](https://github.com/jakepurple13/OtakuWorld/pull/2613)):
  - HLS streams download, including AES-128 encrypted streams and fMP4 segments. Streams the
    downloader can't handle fail with a clear message
  - Subtitle tracks download next to the episode, and offline playback picks them up
  - Downloads run in the background with a progress notification and a Cancel button
  - Partial files are never left behind as finished episodes
  - Deleting a downloaded episode also deletes its subtitle files
- **Redesigned Downloads screen** ([#2614](https://github.com/jakepurple13/OtakuWorld/pull/2614)):
  - Each row shows the show, then "Episode N · Name", then a CC tag with subtitle languages and
    the file size. The raw file path is no longer shown
  - Downloading section with live progress and Cancel
  - Failed downloads stay listed, even after restarting the app, with the reason, Retry, and
    Remove
  - Your downloads are separate from other videos on the phone, which sit in a collapsible
    "Other videos on this phone" section
- **Rebuilt casting to Chromecast and Google TV**:
  - Cast button in the player's top bar: pick a TV and the episode continues there from the
    current position, with the selected subtitle track (an embedded track switches to the
    closest matching subtitle file)
  - While connected, playing an episode from the details page or the Downloads screen sends it
    straight to the TV, starting at your saved position
  - Aniyomi and CloudStream episodes can be cast. Streams that need headers, and downloaded
    episodes, are served to the TV from the phone over Wi-Fi
  - Subtitles on the TV use your subtitle style settings
  - New remote screen with seek, play/pause, subtitle tracks, and volume, plus a mini player
    bar and a media notification while casting. The phone's volume keys control the TV
  - MKV episodes and `.ts` downloads show "This episode can't be cast"; other failures show a
    message
  - The old cast controls and local file server library were removed
  ([#2631](https://github.com/jakepurple13/OtakuWorld/pull/2631))
- Watch progress on the Downloads screen: a border traces each thumbnail clockwise as you watch
  ([#2629](https://github.com/jakepurple13/OtakuWorld/pull/2629))
- **+1:30 button** in the player's controls to skip ahead a minute and a half, e.g. past an
  opening ([#2629](https://github.com/jakepurple13/OtakuWorld/pull/2629))
- **Blurred player controls**: the video player's top and bottom bars use your selected blur
  kind. Turn it off with Settings › Player › Blur Player Controls
  ([#2630](https://github.com/jakepurple13/OtakuWorld/pull/2630))
- **Free up space screen** replaces the delete sheet on the Downloads screen. A storage meter
  shows downloads against other videos, and videos are grouped (watched to the end, other videos,
  everything else) and sorted by size, with the space you'll free shown before you delete
  ([#2666](https://github.com/jakepurple13/OtakuWorld/pull/2666))
- Swiping a video right on the Downloads screen no longer plays it; tap to play. Swipe left still
  deletes ([#2666](https://github.com/jakepurple13/OtakuWorld/pull/2666))

#### Improvements

- Video library, video player, and quality-choice screens moved to shared code. ExoPlayer stays
  the Android player ([#2505](https://github.com/jakepurple13/OtakuWorld/pull/2505))
- The player sends every header a stream needs and uses the stream's MIME type when the source
  gives one ([#2611](https://github.com/jakepurple13/OtakuWorld/pull/2611))
- Installed badges on the Extensions screen match by catalog, so a source installed from one
  catalog no longer shows as installed in another
  ([#2613](https://github.com/jakepurple13/OtakuWorld/pull/2613))
- Downloading asks for All files access first (Android 11+) or storage permission (Android 9–10)
  instead of failing ([#2613](https://github.com/jakepurple13/OtakuWorld/pull/2613))
- Newly downloaded episodes appear at the top of the video library
  ([#2613](https://github.com/jakepurple13/OtakuWorld/pull/2613))
- The video library loads off the main thread
  ([#2614](https://github.com/jakepurple13/OtakuWorld/pull/2614))
- The screen stays on while the video player is open ([#2629](https://github.com/jakepurple13/OtakuWorld/pull/2629))
- Brightness and volume swipes are finer: a full-height swipe covers the whole range, and the
  on-screen bars show the real level ([#2629](https://github.com/jakepurple13/OtakuWorld/pull/2629))

#### Bug Fixes

- Deleting videos other apps saved (camera, messaging apps) no longer fails silently on Android
  10+; Android asks once for all of them ([#2666](https://github.com/jakepurple13/OtakuWorld/pull/2666))
- Fixed a possible crash in the video library from `Handler()` Looper use
  ([#2505](https://github.com/jakepurple13/OtakuWorld/pull/2505))
- Fixed a player crash on close, a rotation loop when the player forces landscape, and the
  volume/brightness baseline being lost on rotation
  ([#2611](https://github.com/jakepurple13/OtakuWorld/pull/2611))
- Subtitles are no longer pushed off-screen in zoom mode
  ([#2611](https://github.com/jakepurple13/OtakuWorld/pull/2611))
- Fixed a crash when tapping Download on an episode (the old download dialog needed an AppCompat
  theme) ([#2613](https://github.com/jakepurple13/OtakuWorld/pull/2613))
- Deleting a download on Android 9–10 now removes the video, not just its subtitles
  ([#2613](https://github.com/jakepurple13/OtakuWorld/pull/2613))
- Thumbnails on the Downloads screen load again ([#2629](https://github.com/jakepurple13/OtakuWorld/pull/2629))
- Saved watch progress now shows on the Downloads screen and refreshes after you leave the player
  ([#2629](https://github.com/jakepurple13/OtakuWorld/pull/2629))
- The player no longer zooms in a moment after a video starts; the whole frame stays visible
  ([#2629](https://github.com/jakepurple13/OtakuWorld/pull/2629))
- Brightness and volume swipes no longer jump straight from 0 to 100 ([#2629](https://github.com/jakepurple13/OtakuWorld/pull/2629))
- Download thumbnails no longer crowd out the title (width and height were swapped)
  ([#2614](https://github.com/jakepurple13/OtakuWorld/pull/2614))
- Activity time from the legacy player is migrated and synced
  ([#2513](https://github.com/jakepurple13/OtakuWorld/pull/2513))

### Desktop

#### New Features

- **Episode loading screen**
  ([#2684](https://github.com/jakepurple13/OtakuWorld/pull/2684)): the same full-screen loading
  screen, source sheet, and Retry / Try another source as Android; the player shows a buffering
  percentage before the first frame
- **New: AnimeWorld Desktop app** (`:animeworld:desktop`)
  ([#2505](https://github.com/jakepurple13/OtakuWorld/pull/2505)):
  - Browse, details, favorites, and the other shared screens
  - Desktop download manager
- AnimeWorld Desktop: install and use Aniyomi extensions from Aniyomi repos (non-Cloudflare
  sources; source settings not yet available on desktop)
- AnimeWorld Desktop: install and use CloudStream plugins from CloudStream repos, next to Aniyomi
  extensions (repos must be trusted first; plugins that need Android resources or a WebView, and
  plugin settings, are not available on desktop)
- AnimeWorld Desktop: in-app video player with libVLC bundled in the app (no VLC install needed).
  Seek, skip buttons, keyboard shortcuts, volume, fullscreen, and a video choice when an episode
  has several streams
- AnimeWorld Desktop: subtitles with external and embedded tracks, and an in-player settings dialog
  for style (shares the Android subtitle style options)
- AnimeWorld Desktop: episode downloads for progressive, HLS, and DASH streams, saved as one
  playable file with subtitles kept, with progress, cancel, and retry in the downloads screen
- Packaged installers for Windows, macOS, and Linux with app icons
  ([#2507](https://github.com/jakepurple13/OtakuWorld/pull/2507))
- AnimeWorld Desktop: Downloads can show every video on the computer. A card asks once, then
  lists videos from Movies, Videos, Downloads, and Desktop grouped by folder, with folder filter
  chips. Settings › Library folders adds, removes, and rescans folders
  ([#2666](https://github.com/jakepurple13/OtakuWorld/pull/2666))
- AnimeWorld Desktop: the Free up space screen, in two panes on wide windows. Videos outside the
  AnimeWorld downloads folder move to the Trash instead of being deleted
  ([#2666](https://github.com/jakepurple13/OtakuWorld/pull/2666))
- AnimeWorld Desktop: video thumbnails and lengths on the Downloads and Free up space screens, read
  with the bundled libVLC and cached. A spinner shows on each thumbnail and a note at the top of
  Downloads explains the wait while they load. "Watched to the end" now works on desktop
  ([#2667](https://github.com/jakepurple13/OtakuWorld/pull/2667))
- **Generate subtitles on Desktop (AnimeWorld).** Downloaded episodes can get subtitles made on
  your computer with whisper.cpp, from the Downloads menu. Pick From and To languages, track
  progress under the episode, and choose or add your own speech model in Settings › Subtitles.
  On Windows, whisper.cpp downloads automatically the first time
  ([#2671](https://github.com/jakepurple13/OtakuWorld/pull/2671))

---

## NovelWorld

### Android

No user-facing app-specific changes. Shared logic moved into the new `:novelworld:shared`
module ([#2505](https://github.com/jakepurple13/OtakuWorld/pull/2505))

### Desktop

#### New Features

- **New: NovelWorld Desktop app** (`:novelworld:desktop`), including the novel reader
  ([#2505](https://github.com/jakepurple13/OtakuWorld/pull/2505))
- Packaged installers for Windows, macOS, and Linux with app icons
  ([#2507](https://github.com/jakepurple13/OtakuWorld/pull/2507))
