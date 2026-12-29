# iOS Foundation Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** MangaWorld, AnimeWorld and NovelWorld launch on iOS simulators with working JS/TS extensions, and CI publishes an unsigned IPA per app.

**Architecture:** The shared Compose UI is reused as is. Each app gets a thin `:<app>:ios` Gradle module producing a static framework, hosted by one Xcode project with three targets. Shared iOS startup and Koin bindings live in `kmpuiviews/shell/src/iosMain`. JS import logic is common code used by all three platforms.

**Tech Stack:** Kotlin 2.5.0, Compose Multiplatform 1.14.0-alpha01, Koin, Zipline QuickJs, Room, DataStore, Ktor Darwin, FileKit, Xcode 26, GitHub Actions.

**Spec:** `docs/superpowers/specs/2026-12-28-ios-foundation-design.md`

## Global Constraints

- iOS targets stay behind `-Potaku.includeIos=true`. A build without the flag must not change.
- Minimum iOS 17.0. iPhone and iPad.
- Bundle IDs: `com.programmersbox.mangaworld`, `com.programmersbox.animeworld`, `com.programmersbox.novelworld`. Debug adds `.debug`.
- IPAs are unsigned. No signing secrets in CI. IPA name: `<app>-ios-<version>.ipa`.
- No Firebase on iOS. Bind `noOpTelemetryModule`.
- No reachable `TODO()`, `error()` or silent no-op on iOS. Unbuilt features are hidden or say they aren't available on iOS yet.
- Example scripts ship in debug builds only.
- An iOS build failure never blocks an Android release.
- The simulator is the test bar. User-facing docs say sideloading is untested on a real device.
- Common code uses `import kotlinx.coroutines.IO` with `Dispatchers.IO`.
- Lazy list items use `Modifier.animateItem()`. View model tests follow `clearAndJoin()` before `resetMain`.
- Don't change dependency versions without asking the user.
- Create a dedicated simulator per form factor (`OtakuWorld iPhone`, `OtakuWorld iPad`). Don't use or erase the existing `CDM Test` ones.
- Before the first Gradle run, copy `local.properties` from the main checkout. It is git-ignored.

## Review Focus

1. A URL returns a 404 or an HTML page: import fails with a readable message and saves nothing. (Task 2)
2. A file name or URL holds `..`, slashes, `%2F` or a query string: the saved file stays inside `js_extensions/`. (Task 2)
3. One saved script is broken at startup: the others still load and the failure is shown. (Task 2)
4. A replacement has the same id but another file name: the old file is gone after restart. (Task 2)
5. The app launches in airplane mode or with no sources: Browse shows the empty state and doesn't crash or spin forever. (Task 8)

---

### Task 1: iOS compiles, and storage and QuickJs threading are correct

**Files:**
- Modify: `kmpuiviews/feature/releasenotes/src/commonMain/.../update/AppUpdateViewModel.kt` and `mangaworld/shared/src/commonMain/.../pageeditor/PageExport.kt` (missing `kotlinx.coroutines.IO` import)
- Modify: `datastore/src/iosMain/kotlin/com/programmersbox/datastore/Platform.ios.kt`
- Create: `datastore/src/iosMain/kotlin/com/programmersbox/datastore/IosPaths.kt`
- Modify: `datastore/src/iosMain/.../encrypted/EncryptionDataStoreHandler.ios.kt`
- Modify: `favoritesdatabase/src/iosMain/.../DatabaseBuilder.ios.kt`
- Modify: `sharedutils/jsextensionloader/src/iosMain/.../QuickJsDispatcher.ios.kt`
- Test: `datastore/src/iosTest/.../IosStorageTest.kt`, `favoritesdatabase/src/iosTest/.../DatabasePathTest.kt`, `sharedutils/jsextensionloader/src/iosTest/.../QuickJsDispatcherTest.kt`
- Modify: those modules' `build.gradle.kts` (`iosTest` with `kotlin("test")` and `coroutinesTest`)

**Interfaces — Produces:**
- `object IosPaths { fun applicationSupport(): String; fun documents(): String; fun caches(): String }`. It creates `Application Support` when missing, since iOS doesn't.
- `fun <T> createProtobuf(serializer: OkioSerializer<T>, fileName: String): DataStore<T>` in `iosMain`, where `fileName` is an absolute path, as on JVM.
- `getDataStore(serializer, producePath)` uses the path it is given.
- `EncryptedDataStoreFactory.create()` returns its own store at `encrypted.preferences_pb`, one instance per process, not `otakuDataStore`. The file keeps iOS default data protection.
- Databases live under `IosPaths.applicationSupport()`. If `favoritesdatabase` can't depend on `datastore`, keep a private path helper there.

- [ ] **Step 1:** Add both imports. Run `./gradlew -Potaku.includeIos=true :mangaworld:shared:compileKotlinIosSimulatorArm64 :novelworld:shared:compileKotlinIosSimulatorArm64 :animeworld:shared:compileKotlinIosSimulatorArm64 --continue`. Expected: `BUILD SUCCESSFUL`. Fix any further errors the same way, without changing behavior.
- [ ] **Step 2:** Write the failing tests.

```kotlin
@Test fun twoProtoStoresUseTheirOwnFiles()      // createProtobuf at a.pb and b.pb; write 1 and 2; read back 1 and 2; both files exist
@Test fun applicationSupportExists()            // NSFileManager reports a directory at IosPaths.applicationSupport()
@Test fun encryptedStoreIsNotTheMainStore()     // a key written to one is absent from the other
@Test fun databaseIsInApplicationSupport()      // build + open a database; file is under Application Support, none in Documents
@Test fun dispatcherStaysOnOneThread()          // 50 withContext(dispatcher) calls with delays: one distinct pthread id, not the test's thread
@Test fun quickJsSurvivesInterleavedUse()       // two loaded example scripts called 20 times concurrently, no "stack overflow"
```

- [ ] **Step 3:** Run `./gradlew -Potaku.includeIos=true :datastore:iosSimulatorArm64Test :favoritesdatabase:iosSimulatorArm64Test :sharedutils:jsextensionloader:iosSimulatorArm64Test --continue`. Expected: FAIL.
- [ ] **Step 4:** Implement. The dispatcher is `newSingleThreadContext(name)`, closed through `CloseableCoroutineDispatcher`.
- [ ] **Step 5:** Re-run Step 3 plus `:datastore:jvmTest :favoritesdatabase:jvmTest`. Expected: PASS.
- [ ] **Step 6:** Commit `fix(ios): compile all shared modules and give each store its own file`.

---

### Task 2: Shared import, load and remove for JS extensions

**Files:**
- Create: `sharedutils/jsextensionloader/src/commonMain/kotlin/com/programmersbox/jsextensionloader/JsExtensionImporter.kt`
- Modify: `ExtensionDiscovery` in `commonMain`, `androidMain`, `jvmMain`, `iosMain`
- Create: `sharedutils/jsextensionloader/src/iosMain/.../JsExtensionLoaderModule.kt`
- Modify: the Android and JVM `JsExtensionLoaderModule.kt` (bind the importer)
- Test: `sharedutils/jsextensionloader/src/jvmTest/.../JsExtensionImporterTest.kt`, `src/iosTest/.../ExampleScriptsIosTest.kt`

**Interfaces — Produces:**

```kotlin
// added to expect class ExtensionDiscovery
suspend fun saveLocal(source: DiscoveredExtensionSource)
suspend fun deleteLocal(fileName: String)          // also deletes the companion manifest

data class JsLoadFailure(val fileName: String, val message: String)

class PendingJsImport internal constructor(
    val manifest: ExtensionManifest,
    val replaces: ExtensionManifest?,              // installed extension with the same id
    internal val source: DiscoveredExtensionSource,
)

sealed interface JsImportResult {
    data class Ready(val pending: PendingJsImport) : JsImportResult
    data class Invalid(val message: String) : JsImportResult
}

class JsExtensionImporter(
    private val discovery: ExtensionDiscovery,
    private val loader: JSExtensionLoader,
    private val repository: JsExtensionRepository,
) {
    val failures: StateFlow<List<JsLoadFailure>>
    val importedIds: StateFlow<Set<String>>        // saved by the user, so removable
    suspend fun loadInstalled()
    suspend fun loadBundled(sourceId: String? = null)   // null = all
    suspend fun checkFile(fileName: String, scriptText: String, companionManifestJson: String?): JsImportResult
    suspend fun checkUrl(url: String): JsImportResult
    suspend fun install(pending: PendingJsImport)
    suspend fun remove(id: String): Boolean        // false when id isn't imported
}

internal fun safeExtensionFileName(raw: String): String?   // null when nothing usable is left
```

- Rules:
  - `check*` loads the script to validate it, then closes that instance. Nothing is saved or registered until `install`.
  - Only `.js` and `.ts` are accepted. A missing `name` or `version` gives `Invalid("The script needs a name and a version")`.
  - `safeExtensionFileName` drops the query and fragment, percent-decodes, takes the last path segment, and keeps only `[A-Za-z0-9._-]`. A name that is empty or starts with `.` gives null.
  - `install` deletes the old file when the replaced extension used another file name.
  - `checkUrl` returns `Invalid("The server answered <code>")` when the status isn't 2xx. `fetchRemote` must expose this as an exception, because Ktor doesn't throw by default.
  - `CancellationException` is always rethrown.
- iOS: `val jsExtensionLoaderModule: Module`, Darwin client, directory `IosPaths.documents() + "/js_extensions"` (created when missing), bundled folder `js_extensions`. An unreadable file becomes a failure, not a cast crash.

- [ ] **Step 1:** Write the failing JVM tests, with a temp directory and a Ktor `MockEngine`.

```kotlin
@Test fun installedScriptLoadsAfterRestart()                // install, new importer over same dir, loadInstalled -> registered, id in importedIds
@Test fun checkSavesAndRegistersNothing()                   // directory empty, repository empty
@Test fun missingFunctionsAreNamed()                        // Invalid message contains "getContentParse"
@Test fun missingNameOrVersionIsInvalid()
@Test fun httpErrorIsInvalidAndSavesNothing()               // 404 -> "The server answered 404"
@Test fun htmlPageIsInvalid()                               // 200 "<html>" -> Invalid
@Test fun unsafeNamesStayInsideTheFolder()                  // "../../a.js"->"a.js", "x%2F..%2Fb.js?t=1#z"->"b.js", "..", "/"->null
@Test fun oneBrokenScriptDoesNotStopTheRest()               // good.js, broken.js, good2.ts -> 2 registered, 1 failure named broken.js
@Test fun replacingUnderANewNameRemovesTheOldFile()         // same manifest id, old.js -> new.js; only new.js left; new version registered
@Test fun replacesReportsTheInstalledVersion()              // pending.replaces?.version == "1.0.0"
@Test fun removeDeletesFileAndUnloads()                     // js + manifest gone, repository empty, returns true
@Test fun bundledExtensionCannotBeRemoved()                 // returns false, still registered
@Test fun companionManifestWinsAndIsSaved()
```

- [ ] **Step 2:** Run `./gradlew :sharedutils:jsextensionloader:jvmTest`. Expected: FAIL to compile.
- [ ] **Step 3:** Implement the common code and all three `ExtensionDiscovery` actuals.
- [ ] **Step 4:** Write `ExampleScriptsIosTest`. For `example_manga`, `example_anime` and `example_novel` (read from `src/androidMain/res/raw`, path passed as an environment variable to the test task), load each through `JSExtensionLoader` with a stub `HostBridge` and assert that `getPopular`, `getLatest`, `search`, `getDetail` and `getContent` return non-empty results. Load `samples/sample-extension.ts` the same way.
- [ ] **Step 5:** Run `./gradlew -Potaku.includeIos=true :sharedutils:jsextensionloader:jvmTest :sharedutils:jsextensionloader:iosSimulatorArm64Test --continue`. Expected: PASS.
- [ ] **Step 6:** Commit `feat(js): import, load and remove user extensions`.

---

### Task 3: Import on the Extensions screen, on every platform

**Files:**
- Create: `kmpuiviews/feature/settings/src/commonMain/.../settings/extensions/ImportExtension.kt` (menu, URL dialog, replace dialog)
- Modify: `ExtensionListScreen.kt`, `ExtensionListViewModel.kt`, `InstalledPane.kt`, `ExtensionStates.kt`
- Modify: `kmpuiviews/shell/src/jvmMain/.../DesktopUi.kt` (bundled scripts, then `loadInstalled()`), `UIViews/.../BaseMainActivity.kt` (`loadInstalled()` outside `if (showExamples)`), `UIViews/.../ExampleSourceSetup.kt` callers (use `loadBundled("example_$sourceType")`)
- Modify: `kmpuiviews/src/commonMain/composeResources/values/strings.xml`
- Test: `kmpuiviews/feature/settings/src/jvmTest/.../extensions/ImportExtensionTest.kt`

**Interfaces — Consumes:** `JsExtensionImporter` (Task 2). **Produces**, on `ExtensionListViewModel`:

```kotlin
sealed interface ImportState {
    data object Idle : ImportState
    data object Checking : ImportState
    data class ConfirmReplace(val name: String, val from: String, val to: String) : ImportState
}
val importState: ImportState
val importFailures: List<JsLoadFailure>
fun importFiles(files: List<PlatformFile>)     // one script, plus an optional .manifest.json
fun importUrl(url: String)
fun confirmReplace()
fun cancelImport()
```

- Behavior:
  - A `+` icon button in the top bar opens a menu: `Import from file…`, `Import from URL…`.
  - Success banner through `InAppNotifier`: `Imported <name> <version>`. Failure banner: `Couldn't import <file name>` with the message.
  - Replace dialog: title `Replace <name>?`, body `Version <from> is installed. Replace it with <to>?`, buttons `Replace` and `Cancel`.
  - Picking anything other than exactly one script, plus at most one manifest, gives `Pick one .js or .ts file, and its .manifest.json if it has one`.
  - `uninstall` on a source whose package name is `js.<id>` calls `importer.remove(id)` and never reaches `SourceInfoRepository.uninstall`. The uninstall action is hidden when `id !in importedIds`.
  - `importFailures` show as rows at the top of the installed list, each with file name, reason and a `Remove` action.
  - With no sources at all, the installed pane's empty state has an `Import extension` button.

- [ ] **Step 1:** Write failing tests: success banner text; invalid script gives a failure banner and nothing registered; same id moves to `ConfirmReplace("Example","1.0.0","1.1.0")`; `cancelImport` keeps 1.0.0; `confirmReplace` registers 1.1.0; uninstalling `js.example` calls the importer only; bundled source shows no uninstall; two scripts picked gives the exact message; empty state button is present (Compose UI test).
- [ ] **Step 2:** Run `./gradlew :kmpuiviews:feature:settings:jvmTest`. Expected: FAIL.
- [ ] **Step 3:** Implement. Add the constructor parameters to every existing construction of the view model.
- [ ] **Step 4:** Run `./gradlew :kmpuiviews:feature:settings:jvmTest :kmpuiviews:shell:jvmTest :UIViews:testNoFirebaseDebugUnitTest :mangaworld:assembleNoFirebaseDebug :mangaworld:desktop:compileKotlinJvm --continue`. Expected: PASS.
- [ ] **Step 5:** Commit `feat(extensions): import JS and TS extensions from a file or URL`.

---

### Task 4: Shared iOS startup and a Koin graph that resolves

**Files:**
- Modify: `kmpuiviews/shell/src/iosMain/.../di/{AppModule,KmpModule,RepositoryModule,ViewModelModule}.ios.kt`
- Create: `kmpuiviews/shell/src/iosMain/kotlin/com/programmersbox/kmpuiviews/OtakuIosApp.kt`
- Create: `kmpuiviews/src/iosMain/.../repository/{IosBackgroundWorkHandler,IosWorkRepository,IosDownloadStateRepository,IosNotificationScreenRepository}.kt`, `kmpuiviews/src/iosMain/.../releasenotes/FileReleaseNotesStore.ios.kt`
- Modify: `sharedutils/kmpextensionloader/src/iosMain/.../SourceLoader.kt`
- Test: `kmpuiviews/shell/src/iosTest/.../IosKoinGraphTest.kt`

**Interfaces — Produces:**

```kotlin
data class IosAppSetup(
    val appName: String,                 // "MangaWorld"
    val isDebug: Boolean,
    val forLaterName: String,            // same text as the Android app's string
    val logo: DrawableResource,
    val appModule: Module,               // binds PlatformGenericInfo and app singletons
)
class OtakuIosApp(setup: IosAppSetup) {
    val koin: Koin
    fun viewController(): UIViewController
}
class IosAppLogo(val drawable: DrawableResource)     // counterpart of JvmAppLogo
```

- Construction order: `DataStoreSettings { "${IosPaths.applicationSupport()}/$it" }`, then `startKoin` with `kmpModule`, `noOpTelemetryModule(printToConsole = isDebug)` and `appModule`. Then on background scopes: `AiSettingsMigration.ensureRun()`, `deleteSavedRecommendations`, the "For later" list, `loadBundled("example_<sourceType>")` when `isDebug`, `loadInstalled()`. `JsExtensionSourceBridge` is resolved eagerly.
- The "For later" UUID must equal Android's `UUID.nameUUIDFromBytes(name)`, so a synced or restored list matches: MD5 of the UTF-8 name with version 3 and variant bits.
- `viewController()` hosts `HomeNav` with a window size class, and sends a new user to onboarding, as `DesktopUi` does. It applies the `showInsets` setting to the status bar.
- Add every binding that `AppModule.android.kt` or `AppModule.jvm.kt` provides to common consumers. Optional AI types (`NanoTools`, `LocalModels`, `ModelPickerActions`, `OllamaModels`) and `TranslationHandler` stay unbound where consumers use `getOrNull()`. Otherwise bind an unavailable implementation.
- Android's five screensaver view models are not bound. Nothing on iOS navigates to them.
- iOS `SourceLoader(importer, sourceRepository, ...)` has no JVM sources: `load()` and `blockingLoad()` reload the JS extensions.
- `NewSettingsHandling` uses `Settings.preferences_pb` in `Application Support`.

- [ ] **Step 1:** Write failing tests.

```kotlin
@Test fun everyCommonDefinitionResolves()        // start OtakuIosApp with a fake PlatformGenericInfo; resolve every single and factory without parameters; list all failures in one message
@Test fun everyViewModelResolves()               // each viewModel definition, with sample parameters for the parameterised ones
@Test fun forLaterIdMatchesAndroid()             // "For Later" -> 36-char value precomputed with Java's UUID.nameUUIDFromBytes
@Test fun userScriptIsASourceAfterStart()        // script in js_extensions -> SourceRepository holds package "js.<id>"
@Test fun releaseStartHasNoExampleSource()       // isDebug = false
```

- [ ] **Step 2:** Run `./gradlew -Potaku.includeIos=true :kmpuiviews:shell:iosSimulatorArm64Test`. Expected: FAIL, listing the missing bindings.
- [ ] **Step 3:** Implement until it passes. Then run `./gradlew :kmpuiviews:jvmTest :kmpuiviews:shell:jvmTest :sharedutils:kmpextensionloader:jvmTest --continue`. Expected: PASS.
- [ ] **Step 4:** Commit `feat(ios): shared startup and dependency graph`.

---

### Task 5: No reachable unfinished stub

**Files:**
- Create: `kmpuiviews/src/commonMain/kotlin/com/programmersbox/kmpuiviews/PlatformFeatures.kt`, with Android, JVM and iOS actuals
- Modify: every `iosMain` file listed by `git grep -n "TODO(\|error(\"No iOS" -- '*/iosMain/*'` (21 `TODO()` calls today, plus `customUriHandler`)
- Modify: the shared screens that show the features below
- Test: `kmpuiviews/src/jvmTest/.../PlatformFeaturesTest.kt`, `kmpuiviews/shell/src/iosTest/.../NoTodoInIosMainTest.kt`

**Interfaces — Produces:**

```kotlin
data class PlatformFeatures(
    val backup: Boolean, val biometrics: Boolean, val downloads: Boolean,
    val packageCatalogs: Boolean, val selfUpdate: Boolean, val chapterNotifications: Boolean,
)
expect val platformFeatures: PlatformFeatures     // Android and JVM: values matching today's behavior; iOS: all false
```

- iOS behavior per stub:

| Stub | Step 1 behavior |
|---|---|
| `CustomUriHandler`, `customUriHandler` | Open with `UIApplication.openURL` |
| `CustomImageChoice` | Kamel, the same code path as JVM |
| `sanitizePath` | Return a file URL or path Kamel can load |
| Novel `insetsController` | `mutableStateOf(defaultValue)`, remembered, as in manga |
| `SourceInfoRepository` | JS manifest version; `copyUrl` copies |
| `DateTimeFormatHandler` | Read the 12/24-hour setting from `NSDateFormatter` |
| `HeatMapWrapper` | Use the common heatmap library if it has an iOS target; otherwise hide the section |
| `Zipper`, `BiometricPrompting`, `PlatformRepository.hasBiometric`, `DownloadAndInstaller` | Entry points hidden. `hasBiometric` returns false. The rest return a failed result, never throw |
| `MangaDownloadManager`, `DownloadedMediaHandler`, `VideoLibrarySource` | Empty flows and null paths; download buttons, the Downloads page and Videos hidden |
| `PageImageSharer` | Share through `UIActivityViewController` |

- Hidden on iOS: backup and restore, biometric settings, download actions and pages, `Get extensions`, `Custom repos`, `Share Extensions`, `Check for Source Updates`, AI model pages, page translation, notification settings that need a background check.
- The update screen shows `Open release page` in place of download and install.
- Settings search must not list hidden pages, and `Supabase` sign-in stays hidden until step 2.

- [ ] **Step 1:** Write failing tests. `NoTodoInIosMainTest` scans `*/src/iosMain/**/*.kt` for `TODO(` calls and `error("No iOS`, and expects none. Compose tests pass `PlatformFeatures` as a parameter and assert that, all false, the settings list has no Backup, Security or Downloads row, the settings search returns none of them, and Details has no download action; with today's values, all are present.
- [ ] **Step 2:** Run `./gradlew -Potaku.includeIos=true :kmpuiviews:jvmTest :kmpuiviews:shell:iosSimulatorArm64Test --continue`. Expected: FAIL.
- [ ] **Step 3:** Implement. Screens take `features: PlatformFeatures = platformFeatures` so tests can vary it.
- [ ] **Step 4:** Run `./gradlew -Potaku.includeIos=true jvmTest testAndroidHostTest iosSimulatorArm64Test --continue`. Expected: PASS.
- [ ] **Step 5:** Commit `feat(ios): hide what isn't built and finish the reachable stubs`.

---

### Task 6: MangaWorld runs on the simulator

**Files:**
- Modify: `settings.gradle.kts` (include `:mangaworld:ios` only when `otaku.includeIos` is true)
- Create: `mangaworld/ios/build.gradle.kts`, `mangaworld/ios/src/iosMain/kotlin/com/programmersbox/manga/ios/{GenericMangaIos,MangaIosApp}.kt`
- Create: `iosApp/OtakuWorld.xcodeproj` (shared schemes), `iosApp/Shared/OtakuApp.swift`, `iosApp/MangaWorld/{Info.plist,Assets.xcassets}`, `iosApp/Config/{Base,Debug,Release}.xcconfig`
- Modify: `.gitignore` (Xcode user data and build output)
- Test: `mangaworld/ios/src/iosTest/.../MangaIosAppTest.kt`

**Interfaces:**
- Consumes: `OtakuIosApp`, `IosAppSetup` (Task 4).
- Produces: static framework `MangaWorldKit`; `fun createMangaApp(isDebug: Boolean): OtakuIosApp`; schemes named exactly as the apps; build settings `OTAKU_VERSION` and `OTAKU_BUILD` that feed `CFBundleShortVersionString` and `CFBundleVersion`.

- `GenericMangaIos` mirrors `GenericMangaDesktop` without webview, desktop settings or platform settings. `supportsBatchDownload` is false. The Koin module binds what desktop's `main.kt` binds for the shared reader, with `MangaNewSettingsHandling` at `Application Support/MangaSettings.preferences_pb`, and `mangaSharedModule()`. Page translation stays unavailable.
- Build phase order: Gradle `:mangaworld:ios:embedAndSignAppleFrameworkForXcode -Potaku.includeIos=true`, then, in Debug only, copy `sharedutils/jsextensionloader/src/androidMain/res/raw/example_manga.js` to `js_extensions/` in the bundle.
- `Info.plist` keys: `CADisableMinimumFrameDurationOnPhone` true, `UIFileSharingEnabled` and `LSSupportsOpeningDocumentsInPlace` true, `NSAllowsArbitraryLoads` true (sources may be plain HTTP, as Android allows), `NSCameraUsageDescription` (the QR scanner crashes without it), all iPad orientations.
- The icon is generated from `mangaworld/desktop/icons/icon.png` at 1024 px without transparency.

- [ ] **Step 1:** Write `MangaIosAppTest`: `createMangaApp(true)` resolves `KmpGenericInfo` as `GenericMangaIos` with `sourceType == "manga"`, and `ReadViewModel` resolves. Run `./gradlew -Potaku.includeIos=true :mangaworld:ios:iosSimulatorArm64Test`. Expected: FAIL.
- [ ] **Step 2:** Implement the module. Re-run. Expected: PASS.
- [ ] **Step 3:** Create the Xcode project. Run `xcodebuild -project iosApp/OtakuWorld.xcodeproj -scheme MangaWorld -configuration Debug -destination 'platform=iOS Simulator,name=OtakuWorld iPhone' build`. Expected: `BUILD SUCCEEDED`.
- [ ] **Step 4:** Install and launch with `xcrun simctl`. Screenshot onboarding, Browse with `Example Manga`, Details and the reader showing the page image. Relaunch and confirm a favorite is still there. The app log has no uncaught exception.
- [ ] **Step 5:** Run `./gradlew projects` without the flag. Expected: no `:mangaworld:ios`.
- [ ] **Step 6:** Commit `feat(mangaworld): iOS app`.

---

### Task 7: NovelWorld and AnimeWorld run on the simulator

**Files:**
- Create: `novelworld/ios/…` and `animeworld/ios/…`, mirroring Task 6; `iosApp/NovelWorld/…`, `iosApp/AnimeWorld/…`
- Modify: `settings.gradle.kts`, `iosApp/OtakuWorld.xcodeproj`
- Test: `novelworld/ios/src/iosTest/.../NovelIosAppTest.kt`, `animeworld/ios/src/iosTest/.../AnimeIosAppTest.kt`

**Interfaces — Produces:** frameworks `NovelWorldKit`, `AnimeWorldKit`; `createNovelApp(isDebug: Boolean)`, `createAnimeApp(isDebug: Boolean): OtakuIosApp`; classes `GenericNovelIos`, `GenericAnimeIos`.

- `GenericAnimeIos` overrides `chapterOnClick` to show an `InAppNotifier` banner, `Playback isn't available on iOS yet`, without resolving links. It adds no Videos entry, player settings or cast. `downloadChapter` is unreachable because downloads are hidden.

- [ ] **Step 1:** Write failing tests: each app resolves its `KmpGenericInfo` with `sourceType` `"novel"` or `"anime"`; the novel `ReadViewModel` resolves; `GenericAnimeIos.chapterOnClick` posts the exact banner text and doesn't navigate.
- [ ] **Step 2:** Implement. Run `./gradlew -Potaku.includeIos=true :novelworld:ios:iosSimulatorArm64Test :animeworld:ios:iosSimulatorArm64Test --continue`. Expected: PASS.
- [ ] **Step 3:** Build both schemes and repeat Task 6 Step 4 for each. NovelWorld shows chapter text. AnimeWorld shows the banner.
- [ ] **Step 4:** Install all three together. Each keeps its own data and icon.
- [ ] **Step 5:** Commit `feat: NovelWorld and AnimeWorld iOS apps`.

---

### Task 8: Simulator walk-through

**Files:** Create `docs/superpowers/plans/2026-12-28-ios-foundation-walkthrough.md` (results). Modify whatever the walk-through breaks.

- [ ] **Step 1:** List every screen reachable from the nav graph (`:navgraph`) for each app, minus the hidden ones. That list is the checklist.
- [ ] **Step 2:** On `OtakuWorld iPhone`, open every screen in all three apps in light and dark theme. Record pass or fail with a screenshot. On `OtakuWorld iPad`, do the same for the home tabs, Details, settings and the readers, in both orientations.
- [ ] **Step 3:** Using a **Release** simulator build: Browse and Extensions show the empty state with `Import extension`; import `example_manga.js` by its GitHub raw URL and a `.ts` file through the file picker; read a chapter; relaunch; the source is still there; replace it; remove it; relaunch; it is gone.
- [ ] **Step 4:** Launch with no network. Browse shows its error or empty state within 30 seconds, and the app stays usable.
- [ ] **Step 5:** Check back-swipe from the reader to Details, the keyboard covering search fields, text size at the largest setting, and rotation in the reader.
- [ ] **Step 6:** Fix each failure with a test where one is possible. Anything left goes in the results file with its reason, and to the user.
- [ ] **Step 7:** Commit `fix(ios): issues found in the simulator walk-through`.

---

### Task 9: CI builds IPAs and the store source file

**Files:**
- Create: `.github/workflows/ios_build.yaml` (reusable: inputs `app`, `version`)
- Create: `scripts/ios/package_ipa.sh`, `scripts/ios/altstore_source.py`, `scripts/ios/test_ios_scripts.py`
- Create: `.github/scripts/upload-ios-assets.sh`
- Modify: `.github/workflows/{nightly_release,push_check}.yaml`, `.github/workflows/main_release.yml`

**Interfaces — Produces:**
- `package_ipa.sh <mangaworld|animeworld|novelworld> <version> <out-dir>`: archives Release for `generic/platform=iOS` with `CODE_SIGNING_ALLOWED=NO`, writes `Payload/<App>.app` into the IPA, then checks bundle ID, version, minimum iOS 17.0, `arm64` (`lipo -archs`) and that no `example_*.js` is inside. It exits non-zero on any mismatch.
- `CFBundleShortVersionString` is the version up to the first `-`. `CFBundleVersion` is `OTAKU_VERSION_CODE`.
- `altstore_source.py --repo --tag --assets <dir> --previous <file> --out <file>`: three apps in the order MangaWorld, AnimeWorld, NovelWorld. Each has `name`, `bundleIdentifier`, `developerName`, `localizedDescription`, `iconURL`, `versions[0]` (`version`, `buildVersion`, `date`, `downloadURL`, `size`, `minOSVersion`) and `appPermissions`. Version, build, size and privacy keys are read from the IPA. An app without an IPA keeps its previous entry, or is left out if it has none.

- CI rules:
  - Runner `macos-latest`, `timeout-minutes: 60`, `continue-on-error: true`, caches for Gradle and `~/.konan`.
  - The version comes from the existing `desktopVersion` job.
  - Nightly and stable upload IPAs to the release. `push_check` keeps them as artifacts. `workflow_dispatch` works alone.
  - The iOS jobs are in the release job's `needs` but not in its `if`, as for desktop.
  - Only stable releases upload `altstore.json`, after the IPAs. The previous file comes from `releases/latest/download/altstore.json`, fetched **before** the new release is created.

- [ ] **Step 1:** Write failing Python tests with a fake IPA built in a temp folder: all three present; one missing with a previous entry; one missing without; size and version read from the IPA; URLs are `https://github.com/<repo>/releases/download/<tag>/<file>`; nightly version `34.1.0-alpha.20261230.0000` becomes `34.1.0`. Run `python3 scripts/ios/test_ios_scripts.py`. Expected: FAIL.
- [ ] **Step 2:** Implement the scripts. Re-run. Expected: PASS.
- [ ] **Step 3:** Run `scripts/ios/package_ipa.sh mangaworld 34.0.0 <scratch dir>` locally. Expected: exit 0 and an IPA. Then run it for the other two apps. If linking runs out of memory, raise the heap only for iOS builds.
- [ ] **Step 4:** Write the workflow changes. Run `actionlint` if it is installed; otherwise parse each file with a YAML parser.
- [ ] **Step 5:** Commit `ci: build unsigned iOS IPAs and an AltStore source`.

---

### Task 10: Pull requests check the iOS build

**Files:** Modify `buildSrc/src/main/kotlin/CiModuleGraph.kt`, `ci/module-graph.json`, `scripts/ci/affected_targets.py`, `scripts/ci/test_affected_targets.py`, `.github/workflows/build_check.yaml`. Create `.github/workflows/ios_check.yaml`.

**Interfaces — Produces:** platform `"ios"`; targets `mangaworld_ios`, `animeworld_ios`, `novelworld_ios`; output `ios_test_tasks`; constant `ALL = ("android", "desktop", "ios")` replacing `BOTH`.

- `ciModuleGraph` runs with `-Potaku.includeIos=true`, in CI's `--check` step too. Its output must be the same on Linux and macOS.
- `iosApp/**`, `scripts/ios/**` and `ios_*.yaml` affect all three iOS targets.
- `ios_check.yaml` runs on `macos-latest`: links each affected app's debug simulator framework, runs `ios_test_tasks`, and builds each affected scheme with `xcodebuild`.
- `unit_tests.yaml` keeps running no iOS tests.

- [ ] **Step 1:** Write failing tests: a `commonMain` change in `:kmpuiviews` affects all nine targets; an `iosMain` change in `mangaworld/shared` affects only `mangaworld_ios`; an `androidMain` change affects no iOS target; `iosApp/Shared/OtakuApp.swift` affects the three iOS targets only; `docs/x.md` affects nothing. Run `python3 scripts/ci/test_affected_targets.py`. Expected: FAIL.
- [ ] **Step 2:** Implement, and regenerate with `CI=true ./gradlew -Potaku.includeIos=true ciModuleGraph`.
- [ ] **Step 3:** Run the tests and `CI=true ./gradlew -Potaku.includeIos=true ciModuleGraph --check`. Expected: PASS.
- [ ] **Step 4:** Commit `ci: check iOS builds on pull requests`.

---

### Task 11: Docs

**Files:** Create `docs/setup/ios.md`. Modify `docs/extensions.md`, `docs/js_ts_extension.md`, `docs/CI.md`, `zensical.toml` (nav), `README.md`, `CLAUDE.md`, `CHANGELOG.md`, `Multiplatform Roadmap.md`.

- `docs/setup/ios.md` covers: install by AltStore or SideStore with the source link `https://github.com/jakepurple13/OtakuWorld/releases/latest/download/altstore.json`; sideload the IPA by hand; seven-day refresh and three-app limit on a free Apple ID; import an extension; what isn't on iOS yet. It opens with a note that installing on a real device is untested.
- `docs/extensions.md`: an iOS column, and how to import `.js`/`.ts` files on every platform.
- `CLAUDE.md`: the `:ios` modules, `iosApp/`, iOS build and test commands.

- [ ] **Step 1:** Write the pages. Every menu and button name matches the app.
- [ ] **Step 2:** Build the site with the command in `.github/workflows/docs.yml`. Expected: no broken links.
- [ ] **Step 3:** Commit `docs: iOS setup and extension import`.

---

### Task 12: Final check

- [ ] **Step 1:** Run `./gradlew -Potaku.includeIos=true jvmTest testAndroidHostTest iosSimulatorArm64Test --continue`, the Android `assembleNoFirebaseDebug` for all three apps, and the desktop compile for all three. Expected: PASS.
- [ ] **Step 2:** Re-run Task 8 Step 3 on the final commit.
- [ ] **Step 3:** With the user's OK, push and open a pull request to `develop`. Then run `ios_build.yaml` by hand on the branch and download each IPA. Check each with the packaging script's checks.
