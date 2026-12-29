# Native LNReader Plugin Support Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** NovelWorld on Android and desktop installs and runs LNReader plugins from a repo link, and shows their HTML chapters as formatted text.

**Architecture:** A new module `:source_utilities:lnreader` runs each plugin in its own Zipline QuickJS context. A bundled script supplies `Promise`, `fetch`, `URL`, timers and LNReader's `require` table; Kotlin does the requests that script queues. A catalog bound as `KmpExternalCustomApiServicesCatalog` plugs it into the existing extensions screens, and `novelworld:shared` gains an HTML block renderer and a plugin settings screen.

**Tech Stack:** Kotlin Multiplatform, Zipline 1.28.0 (QuickJS), OkHttp, kotlinx.serialization, Koin, Ksoup 0.2.6, Compose Multiplatform; npm and esbuild only to regenerate the bundled script.

**Spec:** `docs/superpowers/specs/2026-12-28-native-lnreader-support-design.md`

## Global Constraints

- Android and desktop only. iOS must still compile and offers no LNReader sources.
- No behavior change in MangaWorld or AnimeWorld, or for existing NovelWorld sources. CloudStream does not start reporting versions.
- No bundled, preselected or recommended repo, in the app or the docs.
- An untrusted plugin's code never runs. App start runs no plugin JavaScript.
- Repo and plugin links are `https` only, with no redirect down to `http`. Plugin requests may be `http` or `https`, to any host.
- 128 MB heap and 30 seconds per evaluation, using `JsEvalDeadline` and `singleThreadQuickJsDispatcher` from `:sharedutils:jsextensionloader`.
- `serviceName` is `lnreader:<id>`; `canDownload = false`.
- Not supported: `fetchViaWebview`, `fetchProto`, `BigInt`, filters UI, `customCSS`, `customJS`. The first two exist and reject with a clear message.
- Third-party plugins are never committed. Tests download them from commit `fc1190c49c6420e734e5101d02462dfe6d464278` of `LNReader/lnreader-plugins` and check SHA-256.
- Every lazy item uses `Modifier.animateItem()`.
- Ask the user before any test on a phone, emulator or desktop window. Report the remaining time after each task.

## Review Focus

- A chapter or novel path with `#`, `?`, `%`, spaces or non-Latin letters: the exact path comes back after a restart (Task 4).
- The user leaves a screen during a slow load: requests stop and the plugin's next call works (Task 2).
- A plugin loops forever or never settles its promise: the user gets an error, and other plugins still work (Task 2).
- A site page in a charset other than UTF-8, such as `gbk`: text is readable, not garbled (Task 2).
- A very long chapter (500 KB of HTML) or deeply nested tags: the reader opens without freezing or crashing (Task 6).

## File Structure

```
source_utilities/lnreader/
  build.gradle.kts, VENDORED.md, consumer-rules.pro (only if R8 needs it)
  runtime-js/{package.json, package-lock.json, build.mjs, src/*.js}
  src/commonMain/kotlin/com/programmersbox/lnreader/
    LnUrl.kt  LnLanguages.kt  LnPluginSetting.kt  LnSettingsAccess.kt
    repo/{LnRepoModels.kt, LnRepoClient.kt}
  src/jvmAndroidShared/kotlin/com/programmersbox/lnreader/
    runtime/{LnRuntimeScript.kt, LnPluginRuntime.kt, LnFetcher.kt, LnStorage.kt, LnModels.kt}
    LnPluginStore.kt  LnChapterCache.kt  LnReaderApiService.kt
    UntrustedLnReaderApiService.kt  LnReaderCatalog.kt
  src/{androidMain,jvmMain}/kotlin/com/programmersbox/lnreader/LnReaderModule.kt
  src/{androidMain,jvmMain}/resources/lnreader/runtime.js   (one generated file, shared srcDir)
novelworld/shared/src/commonMain/kotlin/com/programmersbox/novel/shared/
  reader/html/{ChapterBlock.kt, ChapterHtmlParser.kt, ChapterBlocks.kt}
  settings/{PluginSettingsScreen.kt, PluginSettingsViewModel.kt}
```

Shared-source tests go in `src/jvmAndroidSharedTest`, as in `:source_utilities:cloudstream`. Unless a step
says otherwise, run `./gradlew :source_utilities:lnreader:jvmTest --tests "<class>"`. "Fails" for a new test
means it does not compile or its assertion fails.

---

### Task 1: Module and a real plugin running (go/no-go)

**Files:**
- Create: `source_utilities/lnreader/build.gradle.kts` (model: `source_utilities/cloudstream/build.gradle.kts`, without its vendored `api` dependencies), `VENDORED.md`, `runtime-js/*`, `lnreader/runtime.js`, `runtime/LnRuntimeScript.kt`, `runtime/LnPluginRuntime.kt`, `runtime/LnFetcher.kt`, `runtime/LnStorage.kt`, `runtime/LnModels.kt`
- Modify: `settings.gradle.kts`, `ci/module-graph.json`
- Test: `src/jvmTest/.../LnPluginFixture.kt`, `src/jvmTest/.../RealPluginTest.kt`

**Interfaces:**
- Produces:

```kotlin
data class LnRequest(val url: String, val method: String, val headers: Map<String, String>, val body: ByteArray?)
data class LnResponse(val status: Int, val statusText: String, val url: String, val headers: List<Pair<String, String>>, val body: ByteArray)
fun interface LnFetcher { suspend fun fetch(request: LnRequest): LnResponse }

interface LnStorage {                       // raw JSON text per key, scoped to one plugin
    fun get(key: String): String?
    fun set(key: String, value: String)
    fun remove(key: String)
    fun keys(): List<String>
}

@Serializable data class LnNovelItem(val name: String = "", val path: String, val cover: String? = null, val url: String? = null)
@Serializable data class LnChapter(val name: String = "", val path: String, val releaseTime: String? = null, val chapterNumber: Double? = null, val page: String? = null, val url: String? = null)
@Serializable data class LnNovel(val name: String = "", val path: String, val cover: String? = null, val summary: String? = null, val author: String? = null, val artist: String? = null, val status: String? = null, val genres: String? = null, val chapters: List<LnChapter> = emptyList(), val totalPages: Int? = null, val url: String? = null)
@Serializable data class LnPluginInfo(val id: String, val name: String, val site: String, val version: String, val settings: Map<String, JsonElement>, val imageHeaders: Map<String, String>, val hasLatest: Boolean, val hasParsePage: Boolean)

class LnPluginException(message: String, val code: String? = null) : Exception(message)

class LnPluginRuntime(pluginId: String, code: String, fetcher: LnFetcher, storage: LnStorage, callTimeout: Duration = 60.seconds) {
    suspend fun info(): LnPluginInfo
    suspend fun popularNovels(page: Int, latest: Boolean): List<LnNovelItem>
    suspend fun searchNovels(term: String, page: Int): List<LnNovelItem>
    suspend fun parseNovel(path: String): LnNovel
    suspend fun parsePage(path: String, page: String): List<LnChapter>
    suspend fun parseChapter(path: String): String
    suspend fun close()
}
```

  `url` on items, novels and chapters is `resolveUrl(path, isNovel)` when the plugin defines it, else null.

- [ ] **Step 1: Add the module.** Include it in `settings.gradle.kts`, run `CI=true ./gradlew ciModuleGraph`, then `./gradlew :source_utilities:lnreader:compileKotlinJvm`. Expected: BUILD SUCCESSFUL.
- [ ] **Step 2: Write `LnPluginFixture`** on the pattern of `CloudstreamFixture` (cache in the Gradle user home, skip when offline, fail on a wrong hash). Files and hashes: the table at the end of this plan.
- [ ] **Step 3: Write the failing test** in `RealPluginTest`, with a fake `LnFetcher` returning small hand-written pages that match the selectors in each plugin:

```kotlin
@Test fun `cheerio plugin lists, searches and reads`() = runTest {
    val rt = runtime(LnPluginFixture.freeWebNovel, pages)
    assertTrue(rt.popularNovels(1, latest = false).any { it.name == "Test Novel" })
    assertEquals("Test Novel", rt.parseNovel(novelPath).name)
    assertTrue("<p>First line</p>" in rt.parseChapter(chapterPath))
}
@Test fun `htmlparser2 plugin reads a novel`() = runTest {
    assertEquals("Test Novel", runtime(LnPluginFixture.royalRoad, pages).parseNovel("fiction/1/test").name)
}
```

- [ ] **Step 4: Run it.** Expected: fails.
- [ ] **Step 5: Build the bundled script.** `build.mjs` uses esbuild (`format: iife`, `target: es2019`, minified) and writes `runtime.js`. Pin exact versions: `cheerio` 1.0.0-rc.12 as LNReader does, plus `htmlparser2`, `dayjs`, `urlencode`, `@noble/ciphers`. List each version and license in `VENDORED.md`. The script must:
  - replace `globalThis.Promise` with an ES6-compatible version (`then`, `catch`, `finally`, `all`, `allSettled`, `race`, `any`, `resolve`, `reject`) whose callbacks go to our own queue;
  - define `fetch`, `Headers`, `Response`, `FormData`, `URL`, `URLSearchParams`, `AbortController`, `setTimeout`, `clearTimeout`, `TextDecoder`, `TextEncoder`, `atob`, `btoa`, `Buffer` and `console`;
  - build `require` with every name in the spec's facts list. `PluginError`, its helpers, `NovelStatus`, `FilterTypes`, `isUrlAbsolute` and `Storage` follow LNReader's `src/plugins` (MIT, note it in `VENDORED.md`);
  - load a plugin the way LNReader's `initPlugin` does: `Function('require','module', 'const exports = module.exports = {}; <code>; return exports.default')`.
- [ ] **Step 6: Implement `LnPluginRuntime`.** Zipline can only evaluate text, so the script exposes `__ln.start(callId, method, argsJson)`, `__ln.takeEvents()` (JSON of new requests, timers, storage writes, logs, aborts and settled calls) and `__ln.settle(eventId, resultJson)`. Each of the last two runs the queue until empty. Kotlin loop per call: take events, launch each request on `Dispatchers.IO` and each timer as a delay, settle them as they finish, stop when the call settles. Load all stored values when the context is made; writes come back as events. Rejected promises become `LnPluginException` with the JS error's `message` and `code`.
- [ ] **Step 7: Run the tests.** Expected: PASS. **If a real plugin cannot be made to work, stop and report to the user. Do not start Task 2.**
- [ ] **Step 8: Commit** `feat(lnreader): run LNReader plugins on QuickJS`.

### Task 2: Runtime hardening and the OkHttp fetcher

**Files:**
- Create: `runtime/OkHttpLnFetcher.kt`
- Modify: `runtime-js/src/*`, `runtime/LnPluginRuntime.kt`
- Test: `jvmAndroidSharedTest/.../LnRuntimeGlobalsTest.kt`, `LnRuntimeLifecycleTest.kt`, `OkHttpLnFetcherTest.kt`

**Interfaces:**
- Consumes: Task 1.
- Produces: `class OkHttpLnFetcher(client: OkHttpClient, userAgent: String) : LnFetcher`, which gives each instance its own in-memory cookie jar.

- [ ] **Step 1: Write failing tests**, using tiny inline plugins:
  - Globals: `URL` resolves `../b?x=1` against `https://a.com/c/d` to `https://a.com/b?x=1`; `URLSearchParams` and `FormData` bodies encode as form and multipart with the right `Content-Type`; `Buffer.from("aGk=","base64").toString()` is `hi`; `response.clone()` can be read twice; `fetchText(url, init, "gbk")` of the GBK bytes for `中文` returns `中文`; `@libs/aes` decrypts a known AES-GCM vector.
  - Order: `then` callbacks run before `setTimeout(0)`; two `fetch` calls in `Promise.all` are both in flight at once (a fetcher that waits for the second request to arrive must finish).
  - Storage: `storage.set("k", 1, Date.now() - 1)` then `storage.get("k")` is `undefined`; stored text has LNReader's `{created, value, expires}` shape.
  - Errors: `checkResponse` on status 403 gives an `LnPluginException` whose message is `Cloudflare is blocking requests. Try again later.`; `fetchViaWebview` and `fetchProto` reject with a message that contains `not supported`.
  - Lifecycle: cancelling a call cancels its fetch and the next call works; `while(true){}` fails within the evaluation limit (inject 1 second) and the runtime can be used again; a promise that never settles fails after `callTimeout`; two calls at once on one runtime both finish.
  - Fetcher (MockWebServer): LNReader's default headers are sent and a plugin's header with different case wins; a cookie set by one response is sent on the next request but not by another instance; `file:` URLs are refused.
- [ ] **Step 2: Run them.** Expected: failures.
- [ ] **Step 3: Implement** until they pass. After an interrupted evaluation, drop the context and make a new one on the next call. Decode charsets in Kotlin, not in JS.
- [ ] **Step 4: Run** `./gradlew :source_utilities:lnreader:jvmTest`. Expected: PASS.
- [ ] **Step 5: Commit** `feat(lnreader): complete the plugin runtime and network layer`.

### Task 3: Repo client, plugin store and trusted repos

**Files:**
- Create: `repo/LnRepoModels.kt`, `repo/LnRepoClient.kt`, `LnPluginSetting.kt`, `LnPluginStore.kt`
- Modify: `datastore/src/commonMain/proto/settings.proto` (`repeated string trustedLnReaderRepos`, next free number after `detailsErrorAutoSearch = 56`; check the end of the message), `datastore/.../SettingsHandling.kt` next to `trustedCloudstreamRepos`
- Test: `commonTest/.../repo/LnRepoClientTest.kt`, `commonTest/.../LnPluginSettingTest.kt`, `jvmAndroidSharedTest/.../LnPluginStoreTest.kt`

**Interfaces:**
- Produces:

```kotlin
@Serializable data class LnPluginEntry(val id: String, val name: String, val site: String, val lang: String, val version: String, val url: String, val iconUrl: String = "")
fun lnRepoKey(url: String): String
class LnRepoClient(httpClient: HttpClient) {
    suspend fun fetch(urls: List<String>): List<KmpRemoteSources>
    suspend fun check(url: String): RepoCheck
    fun pluginFor(downloadLink: String): Pair<String, LnPluginEntry>?   // repo key to entry
}
fun lnPackageName(repoKey: String, id: String): String                  // "lnreader.<first 8 hex of sha256(repoKey)>.<id>"

sealed interface LnPluginSetting { val key: String; val label: String }  // Text(value), Switch(value), Select(value, options), CheckboxGroup(value, options)
data class LnOption(val label: String, val value: String)
fun parsePluginSettings(settings: Map<String, JsonElement>): List<LnPluginSetting>

@Serializable data class InstalledLnPlugin(val repoKey: String, val entry: LnPluginEntry, val info: LnPluginInfo? = null, val loadError: String? = null)
class LnPluginStore(root: File, client: OkHttpClient) {
    fun installed(): List<InstalledLnPlugin>
    suspend fun install(repoKey: String, entry: LnPluginEntry, verify: (suspend (code: String) -> LnPluginInfo)?): InstalledLnPlugin
    suspend fun saveCheck(plugin: InstalledLnPlugin, result: Result<LnPluginInfo>): InstalledLnPlugin
    fun code(plugin: InstalledLnPlugin): String
    fun storage(plugin: InstalledLnPlugin): LnStorage
    suspend fun uninstall(plugin: InstalledLnPlugin)
}
val trustedLnReaderRepos: Flow<List<String>>; suspend fun addTrustedLnReaderRepo(key: String)   // NewSettingsHandling
```

- [ ] **Step 1: Write failing tests.**
  - `lnRepoKey`: `https://raw.githubusercontent.com/LNReader/lnreader-plugins/plugins/v3.0.0/.dist/plugins.min.json` and the same link with `v4.0.0` both give `github.com/lnreader/lnreader-plugins`, as do `github.com/<owner>/<repo>/raw/...` links; `https://example.com/p.json` stays whole; `https://raw.githubusercontent.com.evil.com/LNReader/lnreader-plugins/x.json` stays whole; so does a link with `user@` before the host.
  - `check`: the array form is `Found("LNReader/lnreader-plugins", ...)`; an object or an array without `site` is `NotThisFormat`; `http://` is `Failed`; a 404 is `Failed`.
  - `fetch`: one failing repo does not affect another; entries with a non-https `url` or an id outside `[A-Za-z0-9._-]+` or starting with `.` are dropped; `lang` in the result is a code from `LnLanguages` (create that file here with the 17 names in the index, ignoring U+200E; `Multi` is `all`; unknown is null, sent as `""`).
  - `parsePluginSettings`: all four types; a missing `type` is `Text`; a `Switch` whose value is `""` is `false`; an unknown type is skipped.
  - Store: install then `installed()` survives a new instance; `verify` failing on an update keeps the old code and version and throws; on a first install it records `loadError`; `verify = null` never runs code; two repos with the same id do not share `storage`; an update within one repo keeps it; uninstall deletes code and storage; a corrupt `installed.json` is set aside and gives an empty list.
- [ ] **Step 2: Run them.** Expected: failures.
- [ ] **Step 3: Implement**, following `CloudstreamRepoClient` and `PluginStore`. Hash in `commonMain` with Okio (`encodeUtf8().sha256().hex()`). Files live in `root/<first 16 hex of sha256(repoKey)>/<id>/{index.js,storage.json}`.
- [ ] **Step 4: Run** the module's `jvmTest` and `./gradlew :datastore:compileKotlinJvm`. Expected: PASS.
- [ ] **Step 5: Commit** `feat(lnreader): read repos and store plugins`.

### Task 4: API service, URLs and chapter pages

**Files:**
- Create: `LnUrl.kt`, `LnChapterCache.kt`, `LnReaderApiService.kt`
- Test: `commonTest/.../LnUrlTest.kt`, `jvmAndroidSharedTest/.../LnReaderApiServiceTest.kt`, `LnChapterCacheTest.kt`

**Interfaces:**
- Consumes: Tasks 1 to 3.
- Produces:

```kotlin
object LnUrl {
    fun build(site: String, path: String, resolved: String?): String
    fun pathOf(url: String, site: String): String
}
/** The plugin calls the service needs; LnPluginRuntime sits behind it. */
interface LnPluginCalls { /* the six suspend functions of LnPluginRuntime from popularNovels to parseChapter */ }
class LnChapterCache(dir: File) { suspend fun load(novelPath: String): Map<String, List<LnChapter>>; suspend fun save(novelPath: String, page: String, chapters: List<LnChapter>); suspend fun clear(novelPath: String) }
open class LnReaderApiService(val plugin: InstalledLnPlugin, calls: LnPluginCalls, cache: LnChapterCache) : KmpApiService
class ConfigurableLnReaderApiService(...) : LnReaderApiService(...), KmpConfigurableApiService
```

- [ ] **Step 1: Write failing tests.**
  - `LnUrl`: `build("https://site.com/", "novel/foo", null)` is `https://site.com/novel/foo#lnr=novel%2Ffoo`; an existing fragment in `resolved` is replaced; `pathOf(build(...))` returns the exact path for `a#b`, `a?x=1&y=2`, `100%`, `a b`, `小说/1`, `/lead`, and an absolute URL; a URL without `#lnr=` falls back to the part after `site`.
  - Service, with fake `LnPluginCalls`: `recent` asks for latest, `allList` does not; `secondList` is `Popular` when `info.hasLatest`, else `SameAsRecent`; items carry `imageHeaders` in `extras`; an empty name falls back to the path; chapters come out newest first; genres split on commas and trim; `chapterInfo` gives one storage with `mimeType == "text/html"`, the image headers, and the HTML in `link`; `getChapterInfoFlow` passes a failure to the collector instead of an empty list; `sourceByUrl` works from the URL alone; an `Error` from plugin code becomes an `Exception`; cancellation is rethrown.
  - Pages, `totalPages = 5`: `parseNovel` with no chapters fetches pages 1 to 5, at most 4 at once; the same with `totalPages = 1` fetches page 1; when `parseNovel` already gave page 1, only 2 to 5 are fetched; one failing page fails the call but keeps the finished pages; a second load refetches only pages 1 and 5; when `totalPages` grows to 6 it also fetches 6; when refetched page 1 differs from the saved one, or page 5 lost or changed a known chapter, all pages are fetched again; page 5 only gaining chapters does not trigger that.
- [ ] **Step 2: Run them.** Expected: failures.
- [ ] **Step 3: Implement.** Save each page as soon as it arrives, so a load cut off after 15 seconds continues next time.
- [ ] **Step 4: Run** the module's `jvmTest`. Expected: PASS.
- [ ] **Step 5: Commit** `feat(lnreader): map plugins to novel sources`.

### Task 5: Catalog, trust, updates and app wiring

**Files:**
- Create: `UntrustedLnReaderApiService.kt`, `LnReaderCatalog.kt`, `LnSettingsAccess.kt`, both `LnReaderModule.kt`
- Modify: `kmpmodels/.../ApiService.kt` (`KmpSourceInformation` gains `val version: String? = null` as its last parameter); the android, jvm and ios `SourceInfoRepository` (`versionName` returns `version` when set); `novelworld/build.gradle.kts`, `novelworld/shared/build.gradle.kts`, `novelworld/desktop/build.gradle.kts`; `GenericNovel.kt` and desktop `main.kt` (`includes(lnReaderModule)`); `ci/module-graph.json`
- Test: `jvmAndroidSharedTest/.../LnReaderCatalogTest.kt`; `kmpuiviews/src/jvmTest/.../repository/SourceInfoRepositoryTest.kt`; `novelworld/desktop/src/jvmTest/.../LnReaderWiringTest.kt` (model: `CloudstreamDesktopWiringTest`)

**Interfaces:**
- Consumes: Tasks 1 to 4.
- Produces: `val lnReaderModule: Module`, `class LnReaderCatalog : KmpExternalCustomApiServicesCatalog, LnSettingsAccess` with `name = "LNReader"`, and in `commonMain`:

```kotlin
interface LnSettingsAccess {
    /** Null when the source is not an installed, trusted plugin. */
    fun settings(serviceName: String): List<LnPluginSetting>?      // current values, not defaults
    suspend fun save(serviceName: String, key: String, value: JsonElement)
}
```

- [ ] **Step 1: Write failing tests.**
  - Catalog: installing from an untrusted repo gives a placeholder (`canTrust = true`, `serviceName` `lnreader-untrusted:<id>`) and no code runs; after `trust()` and `initialize()` the plugin is checked and becomes a source; a failed check gives a placeholder reading `Failed to load: <message>`; `initialize()` with checked plugins creates no runtime (count them through an injected factory); installing the same id from another repo throws `Uninstall <name> from <repo key> first`; `install` returns false for a link that is not ours; an update closes the old runtime; `KmpSourceInformation.version` equals the entry's version; `packageName` equals `lnPackageName(...)`.
  - Settings: `save` writes `{created, value}` through `LnStorage` and the plugin's next call sees the new value; only plugins with settings are `KmpConfigurableApiService`.
  - `SourceInfoRepository.versionName` returns `1.2.3` for a source with that version, and today's result when it is null.
  - Wiring: `NativeCatalogs` in desktop NovelWorld contains `LNReader`.
- [ ] **Step 2: Run them**, plus `./gradlew :kmpuiviews:jvmTest --tests "*SourceInfoRepositoryTest"` and `:novelworld:desktop:jvmTest`. Expected: failures.
- [ ] **Step 3: Implement.** Android stores in `filesDir/lnreader`; desktop in `AppDirs.getUserDataDir()/lnreader-plugins`. Make a runtime on a source's first call.
- [ ] **Step 4: Run** the tests again, then `./gradlew :novelworld:assembleNoFirebaseDebug :mangaworld:assembleNoFirebaseDebug :animeworld:assembleNoFirebaseDebug :kmpuiviews:feature:settings:jvmTest` and `CI=true ./gradlew ciModuleGraph`. Expected: PASS and BUILD SUCCESSFUL.
- [ ] **Step 5: Commit** `feat(novelworld): install LNReader plugins from a repo`.

### Task 6: HTML to blocks

**Files:**
- Create: `reader/html/ChapterBlock.kt`, `reader/html/ChapterHtmlParser.kt`
- Modify: `novelworld/shared/build.gradle.kts`, `gradle/common.versions.toml` (`ksoup`, `com.fleeksoft.ksoup:ksoup:0.2.6`)
- Test: `novelworld/shared/src/jvmTest/.../reader/html/ChapterHtmlParserTest.kt`

**Interfaces:**
- Produces:

```kotlin
sealed interface ChapterBlock {
    data class Paragraph(val text: AnnotatedString) : ChapterBlock
    data class Heading(val level: Int, val text: AnnotatedString) : ChapterBlock
    data class Quote(val text: AnnotatedString) : ChapterBlock
    data class ListItem(val marker: String, val depth: Int, val text: AnnotatedString) : ChapterBlock
    data class Preformatted(val text: String) : ChapterBlock
    data class Image(val url: String, val description: String?) : ChapterBlock
    data object Divider : ChapterBlock
}
fun parseChapterHtml(html: String, baseUrl: String): List<ChapterBlock>
fun List<ChapterBlock>.plainText(): String      // blocks joined by a blank line, images left out
```

- [ ] **Step 1: Write failing tests:** `<p>a <b>b</b> <i>c</i></p>` keeps the spaces and both styles; `a<br><br>b` outside any `<p>` gives two paragraphs and a single `<br>` a line break; `&nbsp;`-only paragraphs are dropped; h1 to h6, nested lists with `•` and `1.`, quote, `<pre>`, `<hr>`; an image inside a paragraph splits it in order; `data-src` is used when `src` is missing or a `data:` placeholder; relative image and link URLs resolve against `baseUrl`; only `http` and `https` links are kept as links; `script`, `style`, `[hidden]` and inline `display:none` are dropped; a table row is one line with cells joined by ` | `; `plainText()` has no tags; `<div>` nested 5,000 deep does not crash; 500 KB of paragraphs parses in under 2 seconds.
- [ ] **Step 2: Run** `./gradlew :novelworld:shared:jvmTest --tests "*ChapterHtmlParserTest"`. Expected: failures.
- [ ] **Step 3: Implement** with an explicit stack instead of recursion. Keep links as `LinkAnnotation.Url`.
- [ ] **Step 4: Run it again.** Expected: PASS.
- [ ] **Step 5: Commit** `feat(novelworld): parse chapter HTML into blocks`.

### Task 7: Screen previews for approval (stops for the user)

- [ ] **Step 1: Publish one interactive HTML page**, phone and desktop widths, light and dark, showing: a formatted chapter with every block type and the text size slider working; the loading, empty and error-with-Retry states; the plugin settings screen with all four setting types.
- [ ] **Step 2: Wait for the user's approval.** Write no Compose code for Tasks 8 and 9 before it. Record the link and any changes at the end of this plan.

### Task 8: Reader

**Files:**
- Create: `reader/html/ChapterBlocks.kt`
- Modify: `reader/ReadViewModel.kt`, `reader/ReaderCompose.kt` (the `Text` marked `//FIXME: Fix this`)
- Test: `novelworld/shared/src/jvmTest/.../reader/ReadViewModelTest.kt`, `reader/html/ChapterBlocksTest.kt`

**Interfaces:**
- Consumes: Task 6, the approved preview.
- Produces:

```kotlin
sealed interface ChapterContent {
    data class Plain(val text: String) : ChapterContent
    data class Html(val blocks: List<ChapterBlock>) : ChapterContent
}
var content: ChapterContent by mutableStateOf(ChapterContent.Plain(""))   // replaces pageList
var loadError: String? by mutableStateOf(null)
@Composable fun ChapterBlocks(blocks: List<ChapterBlock>, textSize: Float, headers: Map<String, String>, onTap: () -> Unit, modifier: Modifier = Modifier)
```

- [ ] **Step 1: Write failing tests.** View model: a storage without `mimeType` that contains `<b>x</b>` stays `Plain("<b>x</b>")`; `text/html` becomes `Html`; a failing flow sets `loadError` and `refresh()` clears it; changing chapter drops the old chapter's headers and error; recap input for an HTML chapter has no `<`; a downloaded chapter loads as before. UI: each block type shows; an `Html` chapter with no blocks shows the empty message; a tap on text calls `onTap`, a tap on a link does not and opens the link.
- [ ] **Step 2: Run** `./gradlew :novelworld:shared:jvmTest`. Expected: failures.
- [ ] **Step 3: Implement.** Parse on `Dispatchers.Default`. Images use `ImageLoaderChoice` with `ContentScale.FillWidth` and the `BrokenImage` icon. Keep the current scroll column, chapter animation, recap bar and end-of-chapter tracking. Body stays `textSize` with 1.5 times line height; headings scale from it.
- [ ] **Step 4: Run it again.** Expected: PASS.
- [ ] **Step 5: Commit** `feat(novelworld): show formatted chapters`.

### Task 9: Plugin settings screen

**Files:**
- Create: `settings/PluginSettingsScreen.kt`, `settings/PluginSettingsViewModel.kt`
- Modify: `NovelModule.kt` (`navigation<Screen.SourcePreferences> { PluginSettingsScreen(it.serviceName) }` and the view model), desktop `main.kt` nav key and tab entries if restoring a tab needs them
- Test: `novelworld/shared/src/jvmTest/.../settings/PluginSettingsViewModelTest.kt`, `PluginSettingsScreenTest.kt`

**Interfaces:**
- Consumes: `LnSettingsAccess`, `LnPluginSetting` (Tasks 3 and 5), the approved preview.
- Produces: `@Composable fun PluginSettingsScreen(serviceName: String)`.

- [ ] **Step 1: Write failing tests:** each setting type shows its label and current value; a switch, select or checkbox change saves at once with a JSON boolean, string or string array; text saves when editing ends or the screen closes, not on every key; an unknown source shows `No settings for this source`; a text setting whose key or label contains `password` is masked.
- [ ] **Step 2: Run** `./gradlew :novelworld:shared:jvmTest --tests "*PluginSettings*"`. Expected: failures.
- [ ] **Step 3: Implement** with the existing settings components (`CategoryGroup` and the rows used in `NovelSettings.kt`).
- [ ] **Step 4: Run it again.** Expected: PASS.
- [ ] **Step 5: Commit** `feat(novelworld): add plugin settings`.

### Task 10: Full scan, release build, docs and hand checks

**Files:**
- Create: `source_utilities/lnreader/src/jvmTest/.../LnPluginScanTest.kt` (model: `CloudstreamPluginScanTest`; runs only when asked for by a Gradle property)
- Modify: `docs/extensions.md` (a row in the type table and the limits), `docs/setup/novelworld.md`, `README.md`, `CHANGELOG.md`, `CLAUDE.md` module table; `consumer-rules.pro` if needed

- [ ] **Step 1: Run the scan** over all 393 plugins at the pinned commit: each must load and return `info()`. Group failures by reason. Fix gaps in our script; any failure left must fall under the spec's non-goals or be reported to the user.
- [ ] **Step 2: Build with R8:** `./gradlew :novelworld:assembleNoFirebaseRelease`. Expected: BUILD SUCCESSFUL, and the APK contains `lnreader/runtime.js`.
- [ ] **Step 3: Check iOS compiles:** `./gradlew :novelworld:shared:compileKotlinIosSimulatorArm64 -Potaku.includeIos=true`. Expected: BUILD SUCCESSFUL.
- [ ] **Step 4: Write the docs.** Name the format, not a repo link, matching the current text in `docs/extensions.md`.
- [ ] **Step 5: Run** `./gradlew test` and `python3 scripts/ci/affected_targets.py --base origin/develop --explain`. Expected: PASS; the new module maps to NovelWorld.
- [ ] **Step 6: Commit** `docs: explain LNReader plugins`.
- [ ] **Step 7: Ask the user, then hand-check** the release build on a phone, and desktop: add the repo, install and trust a plugin, search, read a chapter with an image, change a plugin setting, favorite, restart, reopen from Favorites, turn the network off and see Retry.

## Pinned test plugins

Base: `https://raw.githubusercontent.com/LNReader/lnreader-plugins/fc1190c49c6420e734e5101d02462dfe6d464278/.js/src/plugins/`

| Name | File | SHA-256 |
|---|---|---|
| `royalRoad` | `english/royalroad.js` | `eb9b79422003a84229462d77349aa839455c7970dd0ff5162654e029f4fbf117` |
| `freeWebNovel` | `english/FreeWebNovel[readnovelfull].js` | `8ede8365b67c6d448a16172907c2fd610313ae195ae3e1d4fa0fb2ee2b78322b` |
| `lightNovelCave` | `english/LightNovelCave[webnovelworld].js` | `05ba585aca07290d6af0f4cdeaded29ce540be5d4a37de62982fdd9759b196d4` |
| `komga` | `multi/komga.js` | `058e8151483fe6843b895656ccc91fbf1bec06ffecf0cdeab4067aedb6c8d2e9` |

## Approved screens (Task 7)

Approved by the user on 2026-12-28: https://claude.ai/artifact/PXZbQbKfCQPspFvpJgUAmK

Additions to Tasks 8 and 9 from the preview:

- **Task 8:** on wide windows, formatted (`Html`) chapters sit in a centred column of at most 720 dp.
  Plain chapters keep the full width. Loading, empty and error states swap with a fade and a small
  rise; images fade in and the text below glides down.
- **Task 9:** tapping Trust on an LNReader plugin asks first: title `Trust <owner/repo>?`, text
  "This allows every plugin from this repo, now and later, to run its code in NovelWorld. Only trust
  repos you know.", buttons Cancel and Trust. Other catalogs and apps keep the one-tap button.
- **Task 9:** select and checkbox settings open a dialog; the row shows the current choice. Password
  fields have an eye button.
