# iOS apps, step 1: foundation

Date: 2026-12-28. Status: approved, with the simulator as the test bar.

## Intent

Get MangaWorld, AnimeWorld and NovelWorld working on iOS, with as much parity with Android as iOS
allows. People install the apps by sideloading an IPA themselves or through a sideloading store
(AltStore, SideStore). Most existing extensions need a JVM, so for now JS/TS extensions are the
sources used on iOS.

This document covers step 1 of five. Each later step gets its own design and plan.

| Step | Contents |
|---|---|
| **1. Foundation (this document)** | All three apps launch, JS/TS sources load and import, CI builds IPAs and a store source file |
| 2. Shared features | Backup and restore, biometrics, notifications, background checks, account sync, sharing |
| 3. Reading | Manga and novel readers polished for iOS, manga downloads |
| 4. AnimeWorld playback | AVPlayer-based player, episode downloads, AirPlay |
| 5. Extras | On-device AI, page translation, widgets, Google Cast |

**AI direction for step 5 (decided by the user):** use Apple's built-in AI first and fall back when
it is unavailable. Our proposal for that step: Apple's Foundation Models, then the downloadable
model the app already supports, then the existing template text.

**Firebase:** none on iOS now; it will be added later. Step 1 binds the existing no-op telemetry and
keeps the app entry point free of anything that would block adding Firebase at launch.

## Goals

1. Each app installs and launches on iPhone and iPad simulators and shows the shared home screen,
   navigation, settings and theme.
2. The example JS source for each app works: browse, search, open Details, open a chapter. In
   MangaWorld the page image shows. In NovelWorld the text shows. It is bundled in debug builds and
   imported by URL in release builds.
3. A user can import a `.js` or `.ts` extension from a file or a URL, use it, see it after a
   restart, and remove it.
4. CI produces one unsigned IPA per app, attached to nightly and stable GitHub releases.
5. Stable releases carry a source file that AltStore and SideStore can subscribe to.
6. Favorites, history, lists and settings persist across restarts.
7. A pull request that breaks the iOS build fails its checks.

## Non-goals for step 1

- Anything listed under steps 2 to 5.
- Mihon, Aniyomi, CloudStream, JAR and APK sources. They can't run on iOS.
- App Store or TestFlight distribution, and any signing secrets in CI.
- Changing the JS extension contract. It stays as described in `docs/js_ts_extension.md`.

## Anti-goals

- **No reachable crash from an unfinished stub.** `iosMain` has 21 `TODO()` calls. A feature not
  built yet is hidden, or says it isn't available on iOS yet. It never throws and never silently
  does nothing.
- No slowdown for people who don't build iOS. Targets stay behind `-Potaku.includeIos=true`.
- iOS build failures must not block an Android release, the same rule desktop follows.

## Current state

Checked on 2026-12-28 at `74e6627df`, with `compileKotlinIosSimulatorArm64`:

- Core, design system and every feature module except `releasenotes` compile.
  `AppUpdateViewModel.kt:78` lacks the `kotlinx.coroutines.IO` import. `:kmpuiviews:shell` and the
  three app `shared` modules depend on it, so **they are not compiled yet and may hold more errors**.
- `HomeNav`, the Nav3 graph and most screens are in `commonMain`.
- The iOS Koin modules in `kmpuiviews/shell/src/iosMain` hold only a few bindings. Android and JVM
  bind many more, so most screens would fail to resolve dependencies.
- `getDataStore` in `datastore/src/iosMain` ignores the path it is given and always uses
  `Documents/Settings`. Two proto stores would open the same file, which DataStore rejects.
- iOS databases are in `Documents`.
- `singleThreadQuickJsDispatcher` returns `Dispatchers.Default` on iOS. QuickJs must stay on one
  thread, so this must be a real single thread, closed with the extension.
- `ExtensionDiscovery.scanLocalDirectory()` has no production caller on **any** platform. Desktop
  loads only its bundled script. Android loads one bundled example per app in debug builds and no JS
  at all in release builds (`BaseMainActivity.kt:77`). Yet `docs/extensions.md` lists user `.js`/`.ts` files as supported on both.
- There is no Xcode project, no iOS entry point and no iOS CI.

## Approaches considered

| Approach | Trade-off |
|---|---|
| **A. Three apps, built up together (chosen by the user)** | Shared work reaches every app at once and IPAs exist early. The first builds are thin. |
| B. Three apps, finished one at a time | One polished app sooner. Problems in the other two surface late. |
| C. One combined app | Fits a free Apple ID's three-app limit. Needs a large rework, since settings, databases and setup assume one app per type. |

SwiftUI screens were ruled out because they would work against parity.

## Design

### App structure

- One Gradle module per app, `:mangaworld:ios`, `:animeworld:ios` and `:novelworld:ios`, mirroring
  the `:desktop` modules. Each holds the app's `PlatformGenericInfo` implementation, its Koin
  module and a function returning the root view controller. They are included in the build only when
  `otaku.includeIos` is true.
- One Xcode project in `iosApp/`, with a target and scheme per app and a small shared Swift layer
  that starts the app and hosts the Compose view.
- Shared startup lives in `kmpuiviews/shell/src/iosMain`, the counterpart of `KmpOtakuApp` and
  `desktopSetup`: set the data paths, start Koin, run setup and migrations, create the "For later"
  list, load extensions, show `HomeNav`.
- Bundle IDs match Android: `com.programmersbox.mangaworld`, `.animeworld`, `.novelworld`.
- Minimum iOS 17. iPhone and iPad. Icons come from the existing app artwork.
- Debug builds get a different bundle ID suffix, so they can sit beside a release build.

### Storage

- Databases and settings go in `Application Support`. No iOS build has shipped, so there is
  nothing to migrate.
- Each settings store uses its own file name.
- `Documents` holds only files meant for the user. It is visible in the Files app and contains
  `js_extensions/`.

### JS/TS extensions

- The iOS loader is registered in Koin with the Darwin HTTP client, as on Android and JVM.
- At startup the app loads the user's scripts. Debug builds load the app's example first. Release
  IPAs don't contain it, the same as Android, so the Browse and Extensions screens need an empty
  state that leads to Import.
- The iOS examples are the per-app Android ones (`example_manga.js`, `example_anime.js`,
  `example_novel.js`). The desktop example returns no content, so it can't prove reading.
- One script that fails to load
  must not stop the others. The failure shows with the script's name and reason.
- **Import on the Extensions screen**, from a file or a URL:

  ```
  Extensions                            [ + ]
  ------------------------------------------
                       Import from file...
                       Import from URL...
  ```

  1. Read the script, and its companion `.manifest.json` if one was picked too.
  2. Validate it with the existing loader before saving. A bad script is not saved, and the
     validator's message is shown.
  3. If an extension with the same id exists, ask before replacing it, showing both versions.
  4. Save to `js_extensions/`, load it, confirm with a banner.
- An imported extension can be removed from the same screen. A bundled example can't.
- The import code is shared, and **is enabled on Android and desktop too**, because the docs
  already promise it there. On Android this needs a startup path outside the examples-only block.

### Features not on iOS yet

- AnimeWorld lists sources, shows and episodes. Tapping an episode says playback isn't available
  on iOS yet. Step 4 replaces that.
- Download buttons, backup, biometric lock, cast, on-device AI, page translation, APK extension
  catalogs and widgets are hidden on iOS until their step.
- App updates: the update screen links to the release page in place of downloading and installing.

### CI and distribution

- A reusable workflow builds a device release of one app on a macOS runner with signing off, and
  packages it as `<app>-ios-<version>.ipa` with the standard `Payload/` layout.
- It runs for nightly releases, stable tags, pushes to `develop` (as a workflow artifact) and
  manual runs.
- Pull requests that affect an iOS app compile and link it for the simulator and run its iOS tests.
  They don't build an IPA. `affected_targets.py` and `ci/module-graph.json` learn an `ios` platform.
- App version comes from `AppInfo.otakuVersionName`, using the desktop script's rule for nightlies.
  The build number uses the same always-growing scheme as `OTAKU_VERSION_CODE`. iOS version strings
  take only numbers, so the nightly suffix appears in the file name and the About screen.
- Stable releases also attach `altstore.json`, listing the three apps with that release's download
  links, sizes, icons and permissions. Users add
  `https://github.com/jakepurple13/OtakuWorld/releases/latest/download/altstore.json`. Nightlies
  aren't in it. The file is uploaded last, so it never points at a missing IPA. If an app's
  iOS build fails, its entry from the previous release is carried forward, so the link keeps working.

### Docs

- A help page covers installing by sideloading and through a store, the seven-day refresh with a
  free Apple ID, its three-app limit, importing extensions, and what iOS doesn't support.
- Correct the platform table in `docs/extensions.md`. Update `docs/CI.md`, `CLAUDE.md` and
  `CHANGELOG.md`.

## Verification

- iOS simulator tests: the Koin graph of each app resolves; each settings store writes its own
  file; the QuickJs dispatcher stays on one thread; example scripts load and answer all five calls;
  import accepts a good script and rejects a bad one.
- Shared tests for import, replace, remove and a failing script among good ones. Existing Android
  and desktop tests still pass.
- Simulator walk-through of every reachable screen in all three apps, on iPhone and iPad.
- CI's IPA is checked for layout, bundle ID, version and arm64.
- **No real-device check.** The user has no iPhone, so the simulator is the bar for step 1. The IPA
  gets structural checks only. Release notes and the help page say sideloading is untested on a
  real device, until someone confirms it.
- The import check on the simulator uses the example script's GitHub raw URL and a local file. It
  also runs on a release-configuration simulator build, which has no bundled example.

## Risks

- The unchecked modules may hold more compile errors. The plan starts there.
- Device-only problems (signing, entitlements, arm64 device behavior) can go unnoticed.
- A library may compile for iOS but fail at runtime. The walk-through is there to find these.
- Compose Multiplatform is on an alpha version. An iOS-only bug may need a version change that
  affects every platform. Raise it before changing versions.
- Release linking for iOS is slow and uses a lot of memory. CI may need higher Gradle memory limits.
- PR #2834 (AnimeWorld TV) also changes CI and AnimeWorld shared code. Expect conflicts.

## Left to the builder

Names and layout inside the new modules, how the Xcode project calls Gradle, how unavailable
features are hidden, how the import code is split, and test structure.
