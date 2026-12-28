# Native LNReader Plugin Support in NovelWorld: Design

Date: 2026-12-28
Branch: `worktree-novel-extensions`
Status: approved 2026-12-28

"(Designer's call)" marks choices the user has not made themselves.

## Intent

NovelWorld runs [LNReader](https://github.com/lnreader/lnreader) plugins natively, the way MangaWorld
runs Mihon extensions and AnimeWorld runs Aniyomi and CloudStream ones. The user adds a repo link,
installs plugins on the existing extensions screen, then browses, searches and reads. No bridge app.

**Success test (designer's call):** on an Android phone and on desktop, add the official repo, install a
plugin, search, open a novel, and read a chapter with its formatting and images. Restart the app and
open the same novel from Favorites.

## Decisions agreed with the user

- Chapters show as formatted text in the current reader: paragraphs, headings, bold, italics, images.
  Text size, recap and animations keep working. Unusual layouts and tables are simplified.
- Plugins run on the QuickJS engine the app already has (Zipline). JavaScript we bundle fills the gaps.
- The work is for NovelWorld on Android and desktop.

## Approaches considered

**Reader**

| Option | Trade-off |
|---|---|
| **Formatted text in the current reader (picked)** | Keeps every reader feature; complex layouts get simplified |
| Web page reader, as LNReader has | Closest to the site; reader features need rebuilding and desktop needs an embedded browser |
| Plain text | Least work; loses images and emphasis |

**Engine**

| Option | Trade-off |
|---|---|
| **Zipline QuickJS plus our own JavaScript layer (picked)** | No new native library; plugins that use native `async` syntax fail |
| A second engine such as `quickjs-kt` | Real async and Kotlin callbacks; adds a native library and a dependency |
| Hidden WebView | Ruled out: desktop has none |

## Goals

1. Add, check and remove LNReader repo links on the existing repo sheet.
2. Install, update, uninstall and trust plugins on the existing extensions screen.
3. Browse, search, novel details, chapter list and chapter text work.
4. Plugin settings screen on Android and desktop: `Text`, `Switch`, `Select`, `CheckboxGroup`.
5. Formatted chapters in the reader.

## Non-goals

- Chapter downloads. `GenericSharedNovel.downloadChapter` is empty today and stays so. The API service
  reports `canDownload = false`.
- `fetchViaWebview` (3 of 393 official plugins) and solving Cloudflare or captcha checks. The
  `require` name exists and fails with a clear message.
- Reading a site's web storage. `localStorage` and `sessionStorage` are always empty, as they are in
  LNReader before a web login.
- `fetchProto` (1 plugin) and `BigInt` (1 plugin).
- Search filter UI and `getFilterSuggestions`. Plugins get their default filter values.
- A plugin's `customCSS` and `customJS` (2 plugins use `customCSS`, none `customJS`).
- iOS. Shared code must still compile there, with no sources.
- Importing an LNReader library or backup.

## Anti-goals

- A broken or hostile plugin must not crash or hang the app. It becomes a placeholder or an error.
- No behavior change in MangaWorld or AnimeWorld, or for existing NovelWorld sources.
- No bundled or preselected repo. The app ships without sources; the docs explain how to add one.

## Facts the design rests on

Checked on 2026-12-28.

- The official index is
  `https://raw.githubusercontent.com/LNReader/lnreader-plugins/plugins/v3.0.0/.dist/plugins.min.json`:
  a JSON array of 393 entries with `id`, `name`, `site`, `lang`, `version`, `url`, `iconUrl` and
  sometimes `customCSS`. Ids are unique and match `[A-Za-z0-9._-]+`. `lang` is a native language name
  such as `English` or `Русский`, not a code, and Arabic has a leading U+200E.
- `url` is one JS file. It is CommonJS compiled to ES5: no official plugin contains `async` functions.
- Plugins `require` these: `@libs/fetch`, `cheerio`, `@libs/novelStatus`, `@libs/storage`,
  `@libs/filterInputs`, `dayjs`, `htmlparser2`, `@libs/pluginError`, `@libs/isAbsoluteUrl`, `@libs/aes`.
  LNReader's host also offers `urlencode`, `@libs/defaultCover` and `@libs/utils`.
- Plugins also use the globals `URL`, `URLSearchParams`, `FormData`, `Headers`, `setTimeout`,
  `AbortController`, `TextDecoder`, `atob` and `Buffer`, and the response methods `clone`, `blob` and
  `arrayBuffer`.
- In Zipline 1.28.0 a native promise callback never runs after `evaluate`. All the globals above are
  missing, as are `fetch`, `console`, `Intl` and `BigInt`. The public API has no way to bind a Kotlin function.
- LNReader and its plugins repo are both MIT licensed.
- No real plugin has been run on this engine yet. **The plan's first step must do that**, with one
  `cheerio` plugin, before anything else is built. If it fails, stop and come back to the user.

## Architecture

```
:source_utilities:lnreader   (otaku-multiplatform, namespace com.programmersbox.lnreader)
  commonMain            repo client and models, plugin settings model
  jvmAndroidShared      plugin runtime, fetcher, store, catalog, API service, mapper
  androidMain, jvmMain  lnreaderModule (folders, HTTP client)
  runtime-js/           sources and lockfile of the bundled JS, with its build script
  VENDORED.md           library versions and licenses
```

It follows `:source_utilities:cloudstream`, the closest match, because both install plain files.
`lnreaderModule` binds the catalog as `KmpExternalCustomApiServicesCatalog`, so `NativeCatalogs`,
the extensions screen, global search and onboarding pick it up.

### JS runtime

- One generated script holds the libraries, the missing globals and LNReader's `require` table. It is
  built with npm and committed, so Gradle and CI need no Node.
- It replaces the global `Promise` with a JavaScript version whose callbacks run from our own queue.
- `fetch` and `setTimeout` add an entry to a pending list. Kotlin loop: evaluate, read the pending
  list, do the requests on `Dispatchers.IO` (several at once), hand results back, run the queue, and
  repeat until the call's promise settles.
- Bodies cross as text when possible and base64 when the plugin asks for bytes or another charset.
- One QuickJS context and one thread per plugin, as in `JSExtensionLoader`, with the same 128 MB
  memory cap and 30 second limit per evaluation. Contexts are made on first use, not at app start.
- A whole call also has a time limit, and cancelling the coroutine cancels its requests.
- `console` goes to the app log.

### Network

- OkHttp, with LNReader's default request headers and a cookie jar per plugin.
- `http` and `https` only. Plugins may reach any host, because self-hosted ones (Komga) need it.
- A Cloudflare, captcha or network failure becomes a readable error in Browse lists, Details, global
  search and the reader. Search inside Browse hides source errors for every source in all three apps,
  and that stays as it is.

### Repo, install and trust

- Repo and plugin links must be `https`, with no redirect down to `http`.
- An array whose entries have `id`, `site`, `version` and `url` is an LNReader repo. Anything else is
  `RepoCheck.NotThisFormat`. The name shown comes from the link's owner and repo.
- Trust works as in CloudStream: installing only downloads the file. If its repo is not trusted yet,
  the plugin shows as a placeholder with a Trust button, and its code never runs before that. Trusted
  repos are stored in a new `trustedLnReaderRepos` setting.
- **What counts as one repo (designer's call, affects security).** For GitHub links, trust and plugin
  storage are keyed by owner and repo name, not the full link. The official link contains a version
  (`plugins/v3.0.0`), so a full-link key would ask for trust again and lose settings at each release.
  The cost: one approval covers every branch and tag of that repo. Other links are keyed in full.
- The same plugin id from a different repo is a different plugin for storage, because settings can hold
  logins (Komga). It never sees the first repo's data, and it is not offered as an update: the user
  must uninstall the first one.
- A trusted plugin is run once after download to check that it loads (after Trust, if trust came
  later). Its settings and default filters are saved in `installed.json`, so app start runs no
  JavaScript. A first install that fails shows as a "Failed to load" placeholder. An update that fails
  keeps the old version.
- Ids are checked before they are used in a file name. Uninstall also deletes the plugin's storage.
- **Updates (designer's call).** The extensions screen gets installed versions from the package manager
  or APK stores, so it never sees one for a plain-file plugin. `KmpSourceInformation` gains an optional
  `version`, null by default, which the update check prefers. Only this catalog sets it. CloudStream
  has the same gap and stays as it is here.

### Mapping

| App | Plugin |
|---|---|
| `serviceName` | `lnreader:<id>` |
| `language` | code looked up from the language name; `Multi` is `all`; unknown is null |
| `recent(page)` | `popularNovels(page, { showLatestNovels: true, filters: defaults })` |
| `allList(page)` | the same with `false`, shown as Popular |
| `search` | `searchNovels(text, page)` |
| `itemInfo` | `parseNovel(path)`, plus the `parsePage` pages it did not include (see below) |
| `chapterInfo` | `parseChapter(path)`, one `KmpStorage` with the HTML in `link` and `mimeType = "text/html"` |

- If the plugin never mentions `showLatestNovels`, `secondList` is `SameAsRecent`.
- Plugins list chapters oldest first. The app wants newest first, so the list is reversed.
- **Chapter pages.** Some plugins return no chapters from `parseNovel` even when `totalPages` is 1, so
  page 1 is fetched whenever `parseNovel` gave none, as LNReader does.
- If any chapter page fails, the whole load fails. A short list would look like removed chapters.
- **Long novels (designer's call).** The background update check allows 15 seconds per title, and a
  3,000 chapter novel can need 30 page requests. Fetched pages are saved on disk. A later load refetches
  the first and last known pages and any new ones. If a page that should be unchanged differs, all pages
  are loaded again. A first load that takes longer than 15 seconds in the background
  still keeps the pages it finished, so the next check continues from there.
- `imageRequestInit.headers` go into the item's extras, where the cover image reads its headers.
- **URLs.** Plugins address novels and chapters by `path`, but the app saves only a URL. The URL is the
  page's web address (`resolveUrl`, or `site` + `path`) with the encoded path in the fragment:
  `https://site.com/novel/foo#lnr=novel%2Ffoo`. It opens in a browser, and the exact path can be read
  back after a restart. This applies to favorites, history and `sourceByUrl`.

### Plugin settings

The service implements `KmpConfigurableApiService` when the plugin has settings, which shows the
existing Settings buttons. `Screen.SourcePreferences` opens a Compose screen in `novelworld:shared`
for both platforms. Values are saved where the plugin's `storage` reads them, and the plugin's
context restarts after a change.

### Reader

- `ReadViewModel` keeps the `mimeType` with the text. Only `text/html` is parsed; everything else shows
  exactly as today, so existing sources and downloaded files do not change.
- HTML is parsed off the main thread with `ksoup` (multiplatform, already in the version catalog)
  into a list of blocks: paragraph, heading, image, quote, list item, divider, preformatted.
- Inline: bold, italic, underline, strikethrough, superscript, subscript, line breaks and links.
- Table rows become lines of text. Scripts, styles and hidden elements are dropped.
- Site colors and fonts are ignored so the reader theme stays readable.
- Images use the app's image loader with the plugin's headers, fit the page width, and show the
  existing broken-image icon on failure.
- Text size scales body and headings together. A tap still toggles the bars, except on a link, which
  opens the browser.
- Recap and any other AI feature get plain text taken from the blocks, never HTML.
- If no text or image is left after parsing, the reader says the chapter is empty.
- The reader has no error state today, because `getChapterInfoFlow` turns failures into an empty list.
  The LNReader service overrides that flow to pass the error on, and the reader shows the message with
  a Retry button.

## Changes outside the new module

- `novelworld:shared`: reader and settings screen. `novelworld` and `novelworld:desktop`: include
  `lnreaderModule` and the settings route.
- `datastore`: `trustedLnReaderRepos` proto field and its accessors.
- `kmpmodels` and `kmpuiviews`: the optional `version` on `KmpSourceInformation` and its use in the
  update check.
- `settings.gradle.kts` and `ci/module-graph.json`; R8 rules if the release build needs them.
- `docs/extensions.md` and `CHANGELOG.md`.

## Testing

- Unit: repo parsing, language names, URL round trip, store, trust, mapping, HTML to blocks, plain text
  for recap, and that non-HTML chapters are unchanged.
- Runtime: promise order, timers, parallel fetches, errors, cancellation, runaway scripts, each global.
- Real plugins, downloaded at test time from a pinned commit and run against saved or mock pages.
- A manual scan that loads all official plugins and lists those that fail, with reasons.
- Android release build with R8. Hands-on phone and desktop checks happen only after the user agrees.

## Left to the builder

Exact time limits, how many requests run at once, saving compiled bytecode for faster starts, block
spacing, the Promise implementation, and file and class names.
