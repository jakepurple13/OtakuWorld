# Release Notes Viewer Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** A Release notes screen in all three apps (Android + Desktop) that shows every entry of `CHANGELOG.md` from `develop`, filtered to Shared + the current app, with rows that open their pull requests, a weekly background fetch shown on the Background work screen, and pull to refresh.

**Architecture:** Core `:kmpuiviews` gets a `releasenotes` package: a markdown parser, a file-backed saved copy, and a repository that fetches with Ktor and exposes a `StateFlow`. Android (WorkManager) and Desktop (`DesktopTaskScheduler`) each get a weekly job that calls `repository.refresh()`. A new `:kmpuiviews:feature:releasenotes` module holds the list and detail screens and their view models; shell wires nav keys, DI and the More info entry.

**Tech Stack:** Kotlin Multiplatform, Compose Multiplatform (Material 3), Koin, Navigation3 (`ListDetailSceneStrategy`), Ktor client (+ `ktor-client-mock` in tests), kotlinx.serialization, WorkManager, `DesktopTaskScheduler`.

**Spec:** `docs/superpowers/specs/2026-12-17-release-notes-viewer-design.md` (mockup `docs/mockups/changelog-viewer.html`, artifact `Gts5VoSySxfdApvcTMB9br`)

## Global Constraints

- Source URL: `https://raw.githubusercontent.com/jakepurple13/OtakuWorld/develop/CHANGELOG.md`.
- PR URL: `https://github.com/jakepurple13/OtakuWorld/pull/<number>`.
- Only content from `CHANGELOG.md`. No "upcoming"/open-PR section, no search, no platform filter chips, no first-launch sheet.
- Each app shows Shared + its own app's entries. Highlights and `>` notes show unfiltered in every app and are never counted.
- Kind counts (cards and tabs) count New/Improved/Fixed/Under the hood/Removed only. Kind `Other` (plain paragraphs) shows in the All tab and counts toward the All/total number only.
- "Installed": pre-release builds (`BuildKonfig.IS_PRERELEASE`) mark Unreleased; other builds mark the release whose heading equals the version part of the app version (strip any `-suffix`).
- Weekly job: every 7 days, network required, `allowRunNow = true`. Title `Check release notes`, description `Downloads the latest release notes from GitHub.`, new `WorkerIcon.ReleaseNotes` drawn as `Icons.Default.Description`.
- Nav keys: `Screen.ReleaseNotesScreen` (route `"release_notes"`), `Screen.ReleaseNotesDetail(version: String)` (route `"release_notes_detail"`).
- New user-facing strings go in core `kmpuiviews/src/commonMain/composeResources/values/strings.xml` (`Res`):
  - `release_notes` "Release notes"; `release_notes_summary` "What changed in each version"
  - `release_notes_checking` "Checking…"; `release_notes_never_checked` "Not checked yet"; `release_notes_checked_just_now` "Checked just now"; `release_notes_checked_minutes` "Checked %1$d min ago"; `release_notes_checked_hours` "Checked %1$d h ago"; `release_notes_checked_days` "Checked %1$d days ago"
  - `release_notes_footer` "Checked once a week. Pull down to check now."
  - `release_notes_unreleased` "Unreleased"; `release_notes_unreleased_subtitle` "Merged to develop, not in a release yet"; `release_notes_on_develop` "On develop"; `release_notes_installed` "Installed"
  - `release_notes_changes` "%1$d changes"; `release_notes_tab_all` "All"; `release_notes_new` "New"; `release_notes_improved` "Improved"; `release_notes_fixed` "Fixed"; `release_notes_under_the_hood` "Under the hood"; `release_notes_removed` "Removed"
  - `release_notes_highlights` "Highlights"; `release_notes_all_apps` "All apps"; `release_notes_android` "Android"; `release_notes_desktop` "Desktop"
  - `release_notes_pick_pr` "This change has %1$d pull requests"; `release_notes_pr` "Pull request #%1$d"
  - `release_notes_refresh_failed` "Couldn't check for new release notes"; `release_notes_load_failed` "Couldn't load release notes"; `release_notes_retry` "Retry"; `release_notes_refresh` "Refresh"
  - `whats_new` "What's new"
- Every lazy item and sticky header uses `Modifier.animateItem()`.
- Features never depend on each other or on shell. After adding the module: `CI=true ./gradlew ciModuleGraph` and commit `ci/module-graph.json`.
- Use the `noFirebase` variant for every Android build. Device or Desktop hand checks only after the user says OK.

## Review Focus

- GitHub answers 404/500 or an HTML error page, or the body parses to zero versions: the saved copy must not be overwritten and the screen keeps showing it (Task 2 test `badBodyKeepsSavedCopy`).
- The weekly job and a pull to refresh run at the same time: only one request goes out and both callers get the same result (Task 2 test `concurrentRefreshSendsOneRequest`).
- The saved file is corrupt or from an older format: treat it as nothing saved, don't crash (Task 2 test `corruptSavedFileReadsAsNull`).
- The app name doesn't match a changelog section exactly (e.g. a renamed flavor): show Shared only, don't crash or show every app (Task 4 test `unknownAppShowsSharedOnly`). `fromAppName` uses a contains match, so a future AnimeWorldTV maps to AnimeWorld.
- App version has a suffix (`33.1.0-noFirebase`) or isn't in the file: suffix is ignored; no card is marked when nothing matches (Task 4 tests `installedIgnoresSuffix`, `installedNoneWhenMissing`).

---

### Task 1: Changelog parser and models (core)

**Files:**
- Create: `kmpuiviews/src/commonMain/kotlin/com/programmersbox/kmpuiviews/releasenotes/ChangelogModels.kt`
- Create: `kmpuiviews/src/commonMain/kotlin/com/programmersbox/kmpuiviews/releasenotes/ChangelogParser.kt`
- Create: `kmpuiviews/src/jvmTest/resources/releasenotes/CHANGELOG.fixture.md` (copy of the current repo-root `CHANGELOG.md`, byte for byte)
- Test: `kmpuiviews/src/jvmTest/kotlin/com/programmersbox/kmpuiviews/releasenotes/ChangelogParserTest.kt`

**Interfaces:**
- Produces (package `com.programmersbox.kmpuiviews.releasenotes`, all `@Serializable` not needed):
  - `enum class ChangelogApp { Shared, MangaWorld, AnimeWorld, NovelWorld; companion object { fun fromAppName(name: String): ChangelogApp? } }` — matches by `name.contains("Manga"/"Anime"/"Novel", ignoreCase = true)`; anything else → `null`.
  - `enum class ChangelogPlatform { All, Android, Desktop }`
  - `enum class ChangeKind { New, Improved, Fixed, UnderTheHood, Removed, Other }`
  - `data class ChangelogText(val text: String, val nested: List<String>, val prs: List<Int>)` — `text`/`nested` keep only `**bold**` and `` `code` `` markup.
  - `data class ChangelogEntry(val body: ChangelogText, val app: ChangelogApp, val platform: ChangelogPlatform, val kind: ChangeKind)`
  - `data class ChangelogVersion(val name: String, val date: LocalDate?, val highlights: List<ChangelogText>, val notes: List<String>, val entries: List<ChangelogEntry>) { val isUnreleased: Boolean get() = name == "Unreleased" }` (`kotlinx.datetime.LocalDate`)
  - `object ChangelogParser { fun parse(markdown: String): List<ChangelogVersion> }`

- [ ] **Step 1: Copy the fixture** — `cp CHANGELOG.md kmpuiviews/src/jvmTest/resources/releasenotes/CHANGELOG.fixture.md`.

- [ ] **Step 2: Write the failing tests** (load the fixture with `javaClass.getResource("/releasenotes/CHANGELOG.fixture.md")!!.readText()`)

```kotlin
@Test fun versionsInFileOrder() {
    assertEquals(listOf("Unreleased", "33.1.0", "33.0.0"), versions.map { it.name })
    assertNull(versions[0].date)
    assertEquals(LocalDate(2026, 11, 12), versions[1].date)
}
@Test fun countsMatchFile() {
    assertEquals(listOf(8, 3, 11), versions.map { it.highlights.size })
    assertEquals(listOf(124, 9, 201), versions.map { v -> v.entries.count { it.kind != ChangeKind.Other } })
    assertEquals(listOf(0, 0, 1), versions.map { v -> v.entries.count { it.kind == ChangeKind.Other } })
}
@Test fun firstEntryFields() {
    val e = versions[0].entries.first()
    assertEquals(ChangelogApp.Shared, e.app); assertEquals(ChangelogPlatform.All, e.platform); assertEquals(ChangeKind.New, e.kind)
    assertTrue(e.body.text.startsWith("**Exceptions screen redesigned:** errors are grouped by day"))
    assertTrue(e.body.text.endsWith("keyboard shortcuts and a right-click menu"))   // trailing PR group removed
    assertEquals(listOf(2740, 2742), e.body.prs)
}
@Test fun nestedBulletsCollectedWithPrs() {
    val e = versions[0].entries.first { it.body.text.startsWith("**Settings screens overhaul**") }
    assertEquals(5, e.body.nested.size)
    assertTrue(e.body.nested[0].startsWith("Details and Player settings moved into **Content & Reading**"))
    assertTrue(2764 in e.body.prs)
}
@Test fun notesJoinedAcrossLines() {
    assertEquals(2, versions[0].notes.size)
    assertTrue(versions[0].notes[0].startsWith("**Upgrade note:** this release moves the local databases forward"))
    assertFalse(versions[0].notes[1].contains("](")) // links stripped to text, PR group removed
}
@Test fun platformAndKindHeadings() {
    val v = versions[0]
    assertTrue(v.entries.any { it.platform == ChangelogPlatform.Android && it.app == ChangelogApp.Shared })
    assertTrue(v.entries.any { it.platform == ChangelogPlatform.Desktop })
    assertTrue(v.entries.any { it.kind == ChangeKind.UnderTheHood && it.platform == ChangelogPlatform.All })
    assertTrue(versions[2].entries.any { it.kind == ChangeKind.Removed })
}
@Test fun paragraphBecomesOtherEntry() {
    val e = versions[2].entries.single { it.kind == ChangeKind.Other }
    assertEquals(ChangelogApp.NovelWorld, e.app); assertEquals(ChangelogPlatform.Android, e.platform)
    assertEquals("No user-facing app-specific changes. Shared logic moved into the new `:novelworld:shared` module", e.body.text)
    assertEquals(listOf(2505), e.body.prs)
}
@Test fun inlineLinksBecomeText() {
    val v = ChangelogParser.parse("## [1.0.0] - 2026-01-01\n\n## Shared (all apps)\n\n### All Platforms\n\n#### Bug Fixes\n\n- See [the docs](https://x.y/z) now\n  ([#1](https://github.com/a/b/pull/1))\n")
    assertEquals("See the docs now", v.single().entries.single().body.text)
}
@Test fun emptyAndGarbageInput() {
    assertEquals(emptyList(), ChangelogParser.parse(""))
    assertEquals(emptyList(), ChangelogParser.parse("<!DOCTYPE html><html>404: Not Found</html>"))
}
@Test fun fromAppName() {
    assertEquals(ChangelogApp.MangaWorld, ChangelogApp.fromAppName("MangaWorld"))
    assertEquals(ChangelogApp.AnimeWorld, ChangelogApp.fromAppName("AnimeWorld Debug"))
    assertNull(ChangelogApp.fromAppName("OtakuManager"))
}
```

- [ ] **Step 3: Run to verify they fail** — `./gradlew :kmpuiviews:jvmTest --tests "com.programmersbox.kmpuiviews.releasenotes.ChangelogParserTest"` → compile failure (types missing).

- [ ] **Step 4: Implement `ChangelogParser.parse`** following the spec's "Parsing rules" section line by line. Additions the spec implies: a plain text line (not `#`, `-`, `>`, `_`, or blank) inside an app section starts an `Other` entry that continues over following non-blank lines; the `_Compare: …_` line is skipped; PR numbers come from every `[#NNNN](…)` in the entry and its nested bullets, in order, de-duplicated; the trailing `([#…](…), …)` group is removed from text, nested bullets and notes; remaining `[text](url)` becomes `text`; whitespace from joined lines collapses to single spaces.

- [ ] **Step 5: Run to verify they pass** — same command → all PASS.

- [ ] **Step 6: Commit** — `git add kmpuiviews/src/commonMain/kotlin/com/programmersbox/kmpuiviews/releasenotes kmpuiviews/src/jvmTest/resources/releasenotes kmpuiviews/src/jvmTest/kotlin/com/programmersbox/kmpuiviews/releasenotes && git commit -m "feat(release-notes): parse CHANGELOG.md into versions and entries"`

---

### Task 2: Saved copy and repository (core) + DI

**Files:**
- Create: `kmpuiviews/src/commonMain/kotlin/com/programmersbox/kmpuiviews/releasenotes/ReleaseNotesRepository.kt`
- Create: `kmpuiviews/src/commonMain/kotlin/com/programmersbox/kmpuiviews/releasenotes/ReleaseNotesStore.kt`
- Create: `kmpuiviews/src/usesJvmMain/kotlin/com/programmersbox/kmpuiviews/releasenotes/FileReleaseNotesStore.kt`
- Modify: `kmpuiviews/shell/src/commonMain/kotlin/com/programmersbox/kmpuiviews/di/RepositoryModule.kt` (register repository)
- Modify: `kmpuiviews/shell/src/androidMain/kotlin/com/programmersbox/kmpuiviews/di/RepositoryModule.android.kt`, `kmpuiviews/shell/src/jvmMain/kotlin/com/programmersbox/kmpuiviews/di/RepositoryModule.jvm.kt` (register store + `ReleaseNotesBuildInfo`); iOS (if the shell has an iOS repository module): an in-memory store and build info from `BuildKonfig`.
- Test: `kmpuiviews/src/jvmTest/kotlin/com/programmersbox/kmpuiviews/releasenotes/ReleaseNotesRepositoryTest.kt`

**Interfaces:**
- Consumes: `ChangelogParser.parse`, `ChangelogVersion` (Task 1).
- Produces:
  - `@Serializable data class SavedReleaseNotes(val markdown: String, val fetchedAtMillis: Long)`
  - `interface ReleaseNotesStore { suspend fun read(): SavedReleaseNotes?; suspend fun write(saved: SavedReleaseNotes) }`
  - `class FileReleaseNotesStore(private val file: java.io.File) : ReleaseNotesStore` — JSON file; unreadable/corrupt → `null`; writes via temp file + rename. Android file: `File(context.filesDir, "release-notes.json")`; Desktop: `File(appDirs.getUserDataDir(), "release-notes.json")`.
  - `data class ReleaseNotesState(val versions: List<ChangelogVersion>? = null, val fetchedAtMillis: Long? = null, val isRefreshing: Boolean = false)` — `versions == null` means nothing saved yet.
  - `class ReleaseNotesRepository(private val store: ReleaseNotesStore, private val client: HttpClient = HttpClient(), private val clock: Clock = Clock.System)` with `val state: StateFlow<ReleaseNotesState>`, `suspend fun loadSaved()` (reads store once; no-op after first success), `suspend fun refresh(): Boolean` (true = new copy saved).
  - `data class ReleaseNotesBuildInfo(val appName: String, val version: String, val isPrerelease: Boolean)` (core, same package). Android: `AppConfig.appName`, `context.appVersion`, `BuildKonfig.IS_PRERELEASE`. Desktop: `AppConfig.appName`, `BuildKonfig.VERSION_NAME_KMP`, `BuildKonfig.IS_PRERELEASE`.
  - Koin: `single { ReleaseNotesRepository(get()) }` in common `RepositoryModule.kt`; store and build info in the platform modules.

- [ ] **Step 1: Write the failing tests** (`MockEngine` from `commonLibs.ktorMock`, already a core jvmTest dep; a fake in-memory `ReleaseNotesStore` in the test file; a fixed `Clock`)

```kotlin
@Test fun refreshSavesAndPublishes()        // 200 with fixture → returns true; store holds markdown + clock time; state.versions.size == 3; isRefreshing false after
@Test fun requestsDevelopRawUrl()           // MockEngine records request.url.toString() == "https://raw.githubusercontent.com/jakepurple13/OtakuWorld/develop/CHANGELOG.md"
@Test fun badBodyKeepsSavedCopy()           // store preloaded; engine answers 404, then 200 "<html>…</html>" → both return false; store unchanged; state still shows the saved versions
@Test fun networkErrorReturnsFalse()        // engine throws IOException → false, no crash, isRefreshing false after
@Test fun concurrentRefreshSendsOneRequest()// two refresh() calls launched together → engine sees 1 request; both return true
@Test fun loadSavedPublishesWithoutNetwork()// store preloaded, engine fails the test if called → state.versions from saved markdown, fetchedAtMillis from saved
@Test fun corruptSavedFileReadsAsNull()     // FileReleaseNotesStore on a temp file containing "{not json" → read() == null
@Test fun fileStoreRoundTrips()             // write then read on a temp file → equal SavedReleaseNotes
```

- [ ] **Step 2: Run to verify they fail** — `./gradlew :kmpuiviews:jvmTest --tests "com.programmersbox.kmpuiviews.releasenotes.ReleaseNotesRepositoryTest"` → compile failure.

- [ ] **Step 3: Implement** the store, repository and build info. `refresh()` holds a `Mutex`; a caller that arrives while a refresh is running awaits that refresh's result (shared `Deferred`) instead of sending a second request. Success = 2xx and `ChangelogParser.parse(body).isNotEmpty()`. Use a 30 s request timeout.

- [ ] **Step 4: Register in Koin** as listed in Interfaces.

- [ ] **Step 5: Run to verify they pass** — same test command → PASS; then `./gradlew :kmpuiviews:shell:compileKotlinJvm :kmpuiviews:shell:compileAndroidMain` → BUILD SUCCESSFUL. (If `compileAndroidMain` isn't the task name in this AGP/KMP setup, use `./gradlew :mangaworld:compileNoFirebaseDebugKotlin`.)

- [ ] **Step 6: Commit** — `git commit -m "feat(release-notes): fetch, save and publish release notes"`

---

### Task 3: Weekly job on Android and Desktop

**Files:**
- Modify: `kmpuiviews/src/commonMain/kotlin/com/programmersbox/kmpuiviews/workers/WorkerModels.kt` (add `WorkerIcon.ReleaseNotes`)
- Modify: `kmpuiviews/feature/settings/src/commonMain/kotlin/com/programmersbox/kmpuiviews/presentation/settings/workerinfo/WorkerIcons.kt` (`WorkerIcon.ReleaseNotes -> Icons.Default.Description`)
- Create: `kmpuiviews/src/androidMain/kotlin/com/programmersbox/kmpuiviews/workers/ReleaseNotesWorker.kt`
- Modify: `kmpuiviews/src/androidMain/kotlin/com/programmersbox/kmpuiviews/repository/BackgroundWorkHandlerImpl.kt` (`setupPeriodicCheckers`)
- Modify: `kmpuiviews/src/androidMain/kotlin/com/programmersbox/kmpuiviews/workers/KmpWorkerDisplays.kt`
- Modify: `kmpuiviews/shell/src/androidMain/kotlin/com/programmersbox/kmpuiviews/di/WorkerModule.kt` (`workerOf(::ReleaseNotesWorker)`)
- Modify: `kmpuiviews/src/jvmMain/kotlin/com/programmersbox/kmpuiviews/repository/BackgroundWorkHandlerImpl.kt` (TaskId, task class, registry, enqueue, `runNow`)
- Modify: `kmpuiviews/shell/src/jvmMain/kotlin/com/programmersbox/kmpuiviews/di/AppModule.jvm.kt` (`desktopWorkerDisplay`)
- Test: `kmpuiviews/src/jvmTest/kotlin/com/programmersbox/kmpuiviews/repository/ReleaseNotesTaskTest.kt`

**Interfaces:**
- Consumes: `ReleaseNotesRepository.refresh(): Boolean` (Task 2).
- Produces:
  - Android `class ReleaseNotesWorker(context: Context, params: WorkerParameters, private val repository: ReleaseNotesRepository) : CoroutineWorker` — `refresh()` true → `Result.success()`; false → `Result.retry()` while `runAttemptCount < 3`, else `Result.failure()`. Sets crash key `last_worker` = `"ReleaseNotesWorker"` like `AppCheckWorker`.
  - Android periodic: unique name `"releaseNotes"`, `ExistingPeriodicWorkPolicy.KEEP`, 7 days, `NetworkType.CONNECTED`, initial delay 10 s.
  - Desktop `BackgroundWorkHandlerImpl.ReleaseNotesId = TaskId("releaseNotes")`; `class ReleaseNotesTask : DesktopTask, KoinComponent` returning success/failure from `refresh()` inside `history.recordDesktopRun(...)` like `SyncCheckWorker`; registered in the `TaskRegistry` in `setupSyncCheckers`; enqueued in `setupPeriodicCheckers` as `TaskRequest.periodic(ReleaseNotesId, 7.days)` with `NetworkType.CONNECTED` and `ExistingTaskPolicy.KEEP`.
  - Desktop `runNow(ReleaseNotesId.value)` returns true and runs the same work in-process (recorded in `WorkRunHistory`); the current `SyncId` path stays as is.

- [ ] **Step 1: Write the failing tests** (Koin test module with a fake repository whose `refresh()` result the test sets; in-memory or temp `WorkRunHistory` as existing desktop worker tests do — see `kmpuiviews/src/jvmTest/kotlin/com/programmersbox/kmpuiviews/repository/DesktopWorkerModelsTest.kt`)

```kotlin
@Test fun taskSucceedsWhenRefreshSaves()   // refresh → true ⇒ TaskResult is success; history has one finished run for "releaseNotes"
@Test fun taskFailsWhenRefreshFails()      // refresh → false ⇒ TaskResult is failure; history run marked failed
@Test fun releaseNotesShowsInWorkerModels()// desktopWorkerModels(...) with a registry holding the ReleaseNotes display and a scheduled "releaseNotes" task ⇒ a model titled "Check release notes", allowRunNow true
```

- [ ] **Step 2: Run to verify they fail** — `./gradlew :kmpuiviews:jvmTest --tests "com.programmersbox.kmpuiviews.repository.ReleaseNotesTaskTest"` → compile failure.

- [ ] **Step 3: Implement** both platforms as listed in Interfaces.

- [ ] **Step 4: Run to verify** — the test command → PASS; `./gradlew :kmpuiviews:feature:settings:jvmTest --tests "*WorkerComponentsTest*"` → PASS (icon `when` is exhaustive); `./gradlew :mangaworld:assembleNoFirebaseDebug` → BUILD SUCCESSFUL.

- [ ] **Step 5: Commit** — `git commit -m "feat(release-notes): weekly release notes check on Android and Desktop"`

---

### Task 4: Feature module and view models

**Files:**
- Modify: `settings.gradle.kts` (`include(":kmpuiviews:feature:releasenotes")`)
- Create: `kmpuiviews/feature/releasenotes/build.gradle.kts` (copy `kmpuiviews/feature/dailyoverview/build.gradle.kts`, namespace/package `com.programmersbox.kmpuiviews.feature.releasenotes`, keep only `api(projects.kmpuiviews.designsystem)` and `commonLibs.androidx.navigation3.runtime` in commonMain; no androidMain/jvmMain extras) and `gradle.properties` if dailyoverview has one
- Create: `kmpuiviews/feature/releasenotes/src/commonMain/kotlin/com/programmersbox/kmpuiviews/presentation/releasenotes/ReleaseNotesLogic.kt`
- Create: `kmpuiviews/feature/releasenotes/src/commonMain/kotlin/com/programmersbox/kmpuiviews/presentation/releasenotes/ReleaseNotesViewModel.kt`
- Create: `kmpuiviews/feature/releasenotes/src/commonMain/kotlin/com/programmersbox/kmpuiviews/presentation/releasenotes/ReleaseNotesDetailViewModel.kt`
- Modify: `kmpuiviews/shell/build.gradle.kts` (`api(projects.kmpuiviews.feature.releasenotes)`)
- Modify: `kmpuiviews/shell/src/commonMain/kotlin/com/programmersbox/kmpuiviews/di/ViewModelModule.kt` (`viewModelOf(::ReleaseNotesViewModel)`, `viewModel { (version: String) -> ReleaseNotesDetailViewModel(version, get(), get()) }`)
- Test: `kmpuiviews/feature/releasenotes/src/jvmTest/kotlin/com/programmersbox/kmpuiviews/presentation/releasenotes/ReleaseNotesLogicTest.kt`, `.../ReleaseNotesViewModelTest.kt`

**Interfaces:**
- Consumes: Task 1 models, `ReleaseNotesRepository`/`ReleaseNotesState`/`ReleaseNotesBuildInfo` (Task 2).
- Produces (package `com.programmersbox.kmpuiviews.presentation.releasenotes`):
  - `fun List<ChangelogEntry>.forApp(app: ChangelogApp?): List<ChangelogEntry>` — Shared + `app`; `app == null` → Shared only.
  - `fun installedVersionName(versions: List<ChangelogVersion>, appVersion: String, isPrerelease: Boolean): String?` — prerelease → `"Unreleased"` if present; else the version equal to `appVersion.substringBefore('-')`; else `null`.
  - `fun kindCounts(entries: List<ChangelogEntry>): Map<ChangeKind, Int>` — excludes `Other` and zero counts, in `ChangeKind` order.
  - `data class VersionCard(val name: String, val date: LocalDate?, val isUnreleased: Boolean, val isInstalled: Boolean, val total: Int, val counts: Map<ChangeKind, Int>)`
  - `sealed interface CheckedLabel { data object Checking; data object Never; data object JustNow; data class Minutes(val n: Int); data class Hours(val n: Int); data class Days(val n: Int) }` and `fun checkedLabel(fetchedAtMillis: Long?, nowMillis: Long, isRefreshing: Boolean): CheckedLabel` (<1 min JustNow, <60 min Minutes, <24 h Hours, else Days).
  - `data class ReleaseNotesListState(val cards: List<VersionCard> = emptyList(), val checked: CheckedLabel = CheckedLabel.Never, val isRefreshing: Boolean = false, val isFirstLoad: Boolean = true, val loadFailed: Boolean = false)`
  - `class ReleaseNotesViewModel(repository: ReleaseNotesRepository, buildInfo: ReleaseNotesBuildInfo) : ViewModel` — `val state: StateFlow<ReleaseNotesListState>`, `fun refresh()`, `val messages: Flow<ReleaseNotesMessage>` (`RefreshFailed`). On init: `loadSaved()`; if still nothing saved, `refresh()`; failure with nothing saved → `loadFailed = true` (no snackbar); failure with a saved copy → emit `RefreshFailed`.
  - `data class DetailTab(val kind: ChangeKind?, val count: Int)` (`kind == null` = All); `data class VersionDetail(val version: ChangelogVersion, val entries: List<ChangelogEntry>, val tabs: List<DetailTab>, val isInstalled: Boolean, val counts: Map<ChangeKind, Int>)`
  - `class ReleaseNotesDetailViewModel(version: String, repository: ReleaseNotesRepository, buildInfo: ReleaseNotesBuildInfo) : ViewModel` — `val detail: StateFlow<VersionDetail?>`; tabs = All (count = all filtered entries incl. Other) then each kind with count > 0.

- [ ] **Step 1: Write the failing tests** (build `ChangelogVersion`s inline; VM tests follow the project's VM test setup: `Dispatchers.setMain(newSingleThreadContext(...))`, `clearAndJoin()` before `resetMain`)

```kotlin
@Test fun forAppKeepsSharedAndOwnApp()      // Shared+Manga+Anime entries, app=MangaWorld ⇒ Shared+Manga only
@Test fun unknownAppShowsSharedOnly()       // app=null ⇒ Shared only
@Test fun installedIgnoresSuffix()          // ("33.1.0-noFirebase", prerelease=false) ⇒ "33.1.0"
@Test fun installedPrereleaseIsUnreleased() // ("33.1.0", prerelease=true) ⇒ "Unreleased"
@Test fun installedNoneWhenMissing()        // ("40.0.0", false) ⇒ null
@Test fun kindCountsSkipOtherAndZero()      // New×2, Other×1 ⇒ {New=2}
@Test fun checkedLabelBuckets()             // null⇒Never; refreshing⇒Checking; 30s⇒JustNow; 5min⇒Minutes(5); 3h⇒Hours(3); 2d⇒Days(2)
@Test fun detailTabsHideEmptyKinds()        // entries New×1, Fixed×2, Other×1 ⇒ tabs [All 4, New 1, Fixed 2]
@Test fun firstOpenFetchesWhenNothingSaved()// fake store empty, engine 200 ⇒ cards appear, loadFailed false
@Test fun firstOpenFailureShowsLoadFailed() // empty store, engine fails ⇒ loadFailed true, no RefreshFailed message
@Test fun refreshFailureWithSavedEmitsMessage() // saved copy, engine fails on refresh() ⇒ cards unchanged, RefreshFailed emitted
@Test fun cardsMarkInstalled()              // buildInfo version 33.1.0 ⇒ only that card isInstalled
```

- [ ] **Step 2: Run to verify they fail** — `./gradlew :kmpuiviews:feature:releasenotes:jvmTest` → compile failure.

- [ ] **Step 3: Implement** the module, logic and view models as in Interfaces; register in Koin.

- [ ] **Step 4: Run to verify they pass** — `./gradlew :kmpuiviews:feature:releasenotes:jvmTest` → PASS.

- [ ] **Step 5: Regenerate the module graph** — `CI=true ./gradlew ciModuleGraph` → `ci/module-graph.json` gains `:kmpuiviews:feature:releasenotes`.

- [ ] **Step 6: Commit** — `git add settings.gradle.kts kmpuiviews/feature/releasenotes kmpuiviews/shell ci/module-graph.json && git commit -m "feat(release-notes): release notes feature module and view models"`

---

### Task 5: List and detail screens

**Files:**
- Create: `kmpuiviews/feature/releasenotes/src/commonMain/kotlin/com/programmersbox/kmpuiviews/presentation/releasenotes/ReleaseNotesScreen.kt`
- Create: `kmpuiviews/feature/releasenotes/src/commonMain/kotlin/com/programmersbox/kmpuiviews/presentation/releasenotes/ReleaseNotesDetailScreen.kt`
- Create: `kmpuiviews/feature/releasenotes/src/commonMain/kotlin/com/programmersbox/kmpuiviews/presentation/releasenotes/ChangelogRow.kt` (row, PR sheet, inline formatting)
- Modify: `kmpuiviews/src/commonMain/composeResources/values/strings.xml` (strings from Global Constraints)
- Test: `kmpuiviews/feature/releasenotes/src/jvmTest/kotlin/com/programmersbox/kmpuiviews/presentation/releasenotes/ChangelogRowTest.kt`

**Interfaces:**
- Consumes: Task 4 view models and state types.
- Produces:
  - `@Composable fun ReleaseNotesScreen(onVersionClick: (String) -> Unit, viewModel: ReleaseNotesViewModel = koinViewModel())`
  - `@Composable fun ReleaseNotesDetailScreen(version: String, viewModel: ReleaseNotesDetailViewModel = koinViewModel { parametersOf(version) })`
  - `fun changelogAnnotatedString(text: String, codeStyle: SpanStyle): AnnotatedString` — `**x**` → bold, `` `x` `` → `codeStyle`, markers removed.
  - `fun prUrl(number: Int): String` = `"https://github.com/jakepurple13/OtakuWorld/pull/$number"`

Screen behaviour (from spec "Screens"): list = top bar (title, `CheckedLabel` line, refresh button), `PullToRefreshBox`, cards in a `LazyColumn` with `animateItem()`, footer, loading state on first load, empty state with Retry when `loadFailed`, snackbar on `RefreshFailed`. Detail = top bar (name, date or "On develop", "· Installed"), `PrimaryScrollableTabRow` from `VersionDetail.tabs`, All tab header (kind-mix bar animating in, notes as warning cards, Highlights card whose rows use the same PR click rules as entries, without tags), entries grouped under "All apps" then the app name. Row: kind tag (none for Other), platform tag unless All, formatted text, nested bullets, PR chips; one PR → `LocalUriHandler.openUri(prUrl(n))` with open-in-new icon; several → `ModalBottomSheet` listing `Pull request #n` rows; none → not clickable.

- [ ] **Step 1: Write the failing tests** (Compose UI tests with `runComposeUiTest`, as in `WorkerComponentsTest`; a recording `UriHandler` via `CompositionLocalProvider(LocalUriHandler provides …)`)

```kotlin
@Test fun boldAndCodeAreStyled()        // changelogAnnotatedString("**A:** use `x`") ⇒ text "A: use x"; bold span on 0..2; code span on "x"
@Test fun onePrRowOpensPr()             // click row with prs=[2740] ⇒ handler got "https://github.com/jakepurple13/OtakuWorld/pull/2740"
@Test fun manyPrRowOpensSheet()         // click row with prs=[2740,2742] ⇒ "This change has 2 pull requests" shown; click "Pull request #2742" ⇒ handler got …/pull/2742
@Test fun noPrRowIsNotClickable()       // row with prs=[] has no click action (assertHasNoClickAction)
@Test fun otherEntryHasNoKindTag()      // Other row shows no "New"/"Fixed"/… tag text
```

- [ ] **Step 2: Run to verify they fail** — `./gradlew :kmpuiviews:feature:releasenotes:jvmTest --tests "*ChangelogRowTest*"` → compile failure.

- [ ] **Step 3: Implement** the three files and strings.

- [ ] **Step 4: Run to verify they pass** — `./gradlew :kmpuiviews:feature:releasenotes:jvmTest` → PASS.

- [ ] **Step 5: Commit** — `git commit -m "feat(release-notes): release notes list and detail screens"`

---

### Task 6: Navigation, More info entry and "What's new" links

**Files:**
- Modify: `kmpuiviews/src/commonMain/kotlin/com/programmersbox/kmpuiviews/presentation/Screen.kt` (two keys)
- Modify: `kmpuiviews/src/commonMain/kotlin/com/programmersbox/kmpuiviews/presentation/navactions/NavigationActions.kt`, `.../Navigation3Actions.kt`
- Modify: every other `NavigationActions` implementer the compiler reports (at least `kmpuiviews/feature/quickactions/src/commonTest/.../QuickActionsViewModelTest.kt` `RecordingNav`)
- Modify: `kmpuiviews/shell/src/commonMain/kotlin/com/programmersbox/kmpuiviews/presentation/navigation/Nav3Graph.kt`
- Create: `kmpuiviews/src/commonMain/kotlin/com/programmersbox/kmpuiviews/releasenotes/WhatsNew.kt`
- Modify: `kmpuiviews/feature/settings/src/commonMain/kotlin/com/programmersbox/kmpuiviews/presentation/settings/moreinfo/MoreInfoScreen.kt` (+ `MoreInfoViewModel.kt` if it owns the update state)
- Test: `kmpuiviews/src/jvmTest/kotlin/com/programmersbox/kmpuiviews/releasenotes/WhatsNewTest.kt`

**Interfaces:**
- Consumes: Task 5 screens, Task 2 repository.
- Produces:
  - `@Serializable data object ReleaseNotesScreen : Screen("release_notes")`, `@Serializable data class ReleaseNotesDetail(val version: String) : Screen("release_notes_detail")`
  - `NavigationActions.releaseNotes()` and `NavigationActions.releaseNotesDetail(version: String)`; `Navigation3Actions` pushes the keys.
  - Nav3Graph: `detailEntry<Screen.ReleaseNotesScreen> { ReleaseNotesScreen(onVersionClick = LocalNavActions.current::releaseNotesDetail) }`, `twoPaneEntry<Screen.ReleaseNotesDetail> { ReleaseNotesDetailScreen(it.version) }`.
  - `fun whatsNewTarget(versions: List<ChangelogVersion>?, offeredVersion: String?): String?` — the offered version's name if `versions` contains it (ignoring a leading `v` and any `-suffix`), else `null` (caller opens the list).
  - More info: a `Release notes` row with summary `What changed in each version`, directly under the current-version row (`MoreInfoScreen.kt`, current-version item near line 182) → `releaseNotes()`. The Update available row and the update dialog get a `What's new` action → `whatsNewTarget(...)?.let(::releaseNotesDetail) ?: releaseNotes()`. More info reads `ReleaseNotesRepository.state` via Koin (it may call `loadSaved()`; it must not trigger a network fetch).

- [ ] **Step 1: Write the failing tests**

```kotlin
@Test fun whatsNewFindsOfferedVersion()   // versions [Unreleased, 33.1.0], offered "33.1.0" ⇒ "33.1.0"
@Test fun whatsNewStripsPrefixAndSuffix() // offered "v33.1.0-beta" ⇒ "33.1.0"
@Test fun whatsNewNullWhenMissing()       // offered "34.0.0" ⇒ null; versions null ⇒ null; offered null ⇒ null
```

- [ ] **Step 2: Run to verify they fail** — `./gradlew :kmpuiviews:jvmTest --tests "com.programmersbox.kmpuiviews.releasenotes.WhatsNewTest"` → compile failure.

- [ ] **Step 3: Implement** keys, actions, graph entries, `whatsNewTarget`, and the More info row and links.

- [ ] **Step 4: Run to verify** — the test command → PASS; `./gradlew :kmpuiviews:feature:quickactions:jvmTest :kmpuiviews:feature:settings:jvmTest :kmpuiviews:shell:jvmTest` → PASS; `./gradlew :navgraph:test` → PASS (the new screens have a way in).

- [ ] **Step 5: Commit** — `git commit -m "feat(release-notes): open release notes from More info and update prompts"`

---

### Task 7: Whole-app verification

- [ ] **Step 1: Builds** — `./gradlew :mangaworld:assembleNoFirebaseDebug :animeworld:assembleNoFirebaseDebug :novelworld:assembleNoFirebaseDebug :mangaworld:desktop:compileKotlinJvm` → BUILD SUCCESSFUL.
- [ ] **Step 2: Tests** — `./gradlew :kmpuiviews:jvmTest :kmpuiviews:feature:releasenotes:jvmTest :kmpuiviews:feature:settings:jvmTest :kmpuiviews:shell:jvmTest :navgraph:test` → PASS.
- [ ] **Step 3: Module graph check** — `python3 scripts/ci/affected_targets.py --base origin/develop --explain` runs without a graph error.
- [ ] **Step 4: Ask the user** before any emulator or Desktop hand check. If approved: Settings › More info › Release notes loads on emulator `emulator-5554` (`.noFirebase.debug`), pull to refresh, open Unreleased, tap a one-PR row and a multi-PR row, check Background work lists "Check release notes" and Run now succeeds.
