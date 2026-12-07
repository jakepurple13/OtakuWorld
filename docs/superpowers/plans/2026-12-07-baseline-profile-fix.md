# Baseline + Startup Profile Fix Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Make baseline/startup profile generation pass in CI for MangaWorld, AnimeWorld and NovelWorld by driving built-in example sources (gated to debug + profile build types) through deterministic UI Automator journeys.

**Architecture:** Two BuildConfig booleans (`SHOW_EXAMPLES`, `SKIP_ONBOARDING`) set per build type from the app convention plugin; each app's `MainActivity` hands them to `BaseMainActivity`, which registers a per-app-type Kotlin `ExampleService` and matching JS example, preselects the Kotlin example, and skips onboarding in profile builds. Journeys wait on Compose test tags exposed as resource ids. The workflow uses JDK 21, opens a PR with profiles, and runs macrobenchmarks only on demand.

**Tech Stack:** AGP + `androidx.baselineprofile` 1.5.0, Macrobenchmark/UI Automator, Compose, Media3, QuickJS JS extensions, GitHub Actions.

**Spec:** `docs/superpowers/specs/2026-12-07-baseline-profile-fix-design.md`

## Global Constraints

- Examples visible only in `debug` and baseline-profile build types (`nonMinified*`, `benchmark*`). Never in `release`. No runtime switch in release.
- Onboarding skipped only in `nonMinified*` / `benchmark*` build types; `debug` keeps normal onboarding.
- Sample video: self-generated with ffmpeg (no third-party media), not packaged in `release`.
- Target app id read from instrumentation arg `targetAppId`; no hardcoded package names.
- `baselineProfile { mergeIntoMain = true }` in all three app modules; profiles land in `<app>/src/main/generated/baselineProfiles/`.
- CI: JDK 21; profiles land via PR from branch `chore/baseline-profiles` to `develop` using `GITHUB_TOKEN`; macrobenchmarks only on `workflow_dispatch` with `androidx.benchmark.suppressErrors=EMULATOR`.
- `noFirebase` flavor for all local/CI runs.
- Lazy items touched get no behavior change other than tags (existing `animateItem()` stays).

## Review Focus

1. **Existing debug install with a real source selected** — examples register but must not replace the stored current source; only a null `currentService` gets the Kotlin example. Test in Task 4.
2. **Release APK** — `SHOW_EXAMPLES=false`, `SKIP_ONBOARDING=false`, no `example_video.mp4`. Verified in Task 4 and Task 5.
3. **`example.com` unreachable** — the JS example's fetch fails; app must not crash and the journey must still pass via the Kotlin example. Covered by Task 7 journeys targeting the Kotlin example by title.
4. **Novel sample text with characters the reader treats specially** (quotes, `<`, `&`, blank lines) — renders as paragraphs, not raw markup. Task 2 text includes a quote and an ampersand; Task 9 eyeballs it.
5. **Profile PR created by `GITHUB_TOKEN` does not trigger the required APK status checks** on `develop` — PR sits blocked. Task 8 documents the manual step (close/reopen or admin merge) in the workflow comment and in the PR body.

---

### Task 1: Build compiles in CI and journeys target the right app id

**Files:**
- Modify: `.github/workflows/baseline-profiles.yml` (both `Setup JDK 17` steps)
- Modify: `buildSrc/src/main/kotlin/plugins/BenchmarkPlugin.kt:24-38`
- Modify: `MangaWorldbaselineprofile/src/main/java/com/programmersbox/mangaworldbaselineprofile/{BaselineProfileGenerator,StartupBenchmarks}.kt`
- Modify: same two files in `AnimeWorldbaselineprofile/...animeworldbaselineprofile/` and `NovelWorldbaselineprofile/...novelworldbaselineprofile/`

**Interfaces:**
- Produces: in each benchmark module, `internal val targetAppId: String` (top-level, file `TargetApp.kt` in the same package) = `InstrumentationRegistry.getArguments().getString("targetAppId") ?: error("targetAppId instrumentation arg missing")`. Tasks 7 uses it.

- [ ] **Step 1:** In the workflow, rename both steps to `Setup JDK 21` and set `java-version: 21`. Delete the stale comment line `# noFirebase flavor: no google-services.json needed; CI sets no applicationIdSuffix.` and replace with `# noFirebase flavor: no google-services.json needed. App id = <base>.noFirebase; tests read it from targetAppId.`
- [ ] **Step 2:** In `BenchmarkPlugin`, set `jvmTarget` to `JvmTarget.JVM_21` and `source/targetCompatibility` to `JavaVersion.VERSION_21` (match `AndroidPluginBase.kt:85-86`).
- [ ] **Step 3:** Add `TargetApp.kt` to each of the three benchmark modules; replace every hardcoded `"com.programmersbox.<app>"` / `PACKAGE_NAME` with `targetAppId`.
- [ ] **Step 4:** Verify compile with JDK 21:
  Run: `./gradlew :MangaWorldbaselineprofile:assemble :AnimeWorldbaselineprofile:assemble :NovelWorldbaselineprofile:assemble`
  Expected: `BUILD SUCCESSFUL`.
- [ ] **Step 5:** Verify no hardcoded ids remain:
  Run: `grep -rn '"com.programmersbox\.' *baselineprofile/src`
  Expected: no output.
- [ ] **Step 6: Commit** — `fix(perf): build profile modules on JDK 21 and read target app id`

### Task 2: `ExampleService` serves content per app type

**Files:**
- Modify: `kmpmodels/src/commonMain/kotlin/com/programmersbox/kmpmodels/ExampleService.kt`
- Test: `kmpmodels/src/commonTest/kotlin/com/programmersbox/kmpmodels/ExampleServiceTest.kt`

**Interfaces:**
- Produces:
  - `class ExampleService(private val sourceType: String = "manga") : KmpApiService`
  - `companion object { const val EXAMPLE_VIDEO_URI = "asset:///example_video.mp4"; val EXAMPLE_NOVEL_TEXT: String; fun getSourceInformation(sourceType: String = "manga"): KmpSourceInformation }`
  - `recent()` item title stays `"Example"`; `serviceName` unchanged (`"ExampleService"`).

- [ ] **Step 1: Write failing tests** (keep existing tests; they cover the default `"manga"` path):

```kotlin
@Test fun `anime chapterInfo returns the bundled video`() = runTest {
    val anime = ExampleService("anime")
    val chapter = anime.itemInfo(anime.recent(1)[0]).chapters.first()
    val storage = anime.chapterInfo(chapter)
    assertEquals(1, storage.size)
    assertEquals(ExampleService.EXAMPLE_VIDEO_URI, storage[0].link)
    assertEquals("asset:///example_video.mp4", ExampleService.EXAMPLE_VIDEO_URI)
}

@Test fun `novel chapterInfo returns sample text`() = runTest {
    val novel = ExampleService("novel")
    val chapter = novel.itemInfo(novel.recent(1)[0]).chapters.first()
    val storage = novel.chapterInfo(chapter)
    assertEquals(1, storage.size)
    assertEquals(ExampleService.EXAMPLE_NOVEL_TEXT, storage[0].link)
    assertTrue(ExampleService.EXAMPLE_NOVEL_TEXT.contains("&"))
    assertTrue(ExampleService.EXAMPLE_NOVEL_TEXT.contains("\""))
}

@Test fun `getSourceInformation carries the source type`() = runTest {
    val info = ExampleService.getSourceInformation("novel")
    val chapter = info.apiService.itemInfo(info.apiService.recent(1)[0]).chapters.first()
    assertEquals(ExampleService.EXAMPLE_NOVEL_TEXT, info.apiService.chapterInfo(chapter).single().link)
}
```

- [ ] **Step 2:** Run `./gradlew :kmpmodels:jvmTest --tests "com.programmersbox.kmpmodels.ExampleServiceTest"` — expected FAIL (no constructor param / constants).
- [ ] **Step 3:** Implement. `chapterInfo` branches on `sourceType`: `"anime"` → one `KmpStorage(link = EXAMPLE_VIDEO_URI, filename = "Episode", quality = "Example")`; `"novel"` → one `KmpStorage(link = EXAMPLE_NOVEL_TEXT, filename = "Chapter")`; else → current 3 picsum pages. `EXAMPLE_NOVEL_TEXT` = 4–6 short original paragraphs separated by `\n\n`, including at least one `"` and one `&`.
- [ ] **Step 4:** Re-run the test command — expected PASS.
- [ ] **Step 5: Commit** — `feat(examples): example source serves video for anime and text for novels`

### Task 3: JS example per app type

**Files:**
- Delete: `sharedutils/jsextensionloader/src/androidMain/res/raw/example_extension.js`
- Create: `sharedutils/jsextensionloader/src/androidMain/res/raw/example_manga.js`, `example_anime.js`, `example_novel.js`
- Test: `sharedutils/jsextensionloader/src/jvmTest/kotlin/com/programmersbox/jsextensionloader/BundledExamplesTest.kt`
- Leave unchanged: `src/jvmMain/resources/js_extensions/example-extension.js` (desktop is a non-goal).

**Interfaces:**
- Produces: raw resource names `example_manga`, `example_anime`, `example_novel` → `DiscoveredExtensionSource.sourceId` equals those names (see `ExtensionDiscovery.android.kt` `scanBundledResources`). Task 4 filters on `"example_${sourceType}"`.
- Content returned by `getContentParse`: manga `urls` = `["https://picsum.photos/200/300"]`; anime `urls` = `["asset:///example_video.mp4"]`; novel `urls` = `[<same text as ExampleService.EXAMPLE_NOVEL_TEXT>]`. Each script's `// name:` header: `Example Manga`, `Example Anime`, `Example Novel`.

- [ ] **Step 1: Write failing test.** For each of the three files (read via `File("src/androidMain/res/raw/example_<type>.js")`), load with `JSExtensionLoader` and a fake host bridge whose `httpGet` returns `""` (mirror the setup in `JsExtensionTest.kt`), then assert:

```kotlin
assertEquals(listOf("asset:///example_video.mp4"), anime.getContent("https://example.com/chapter").urls)
assertEquals(listOf(ExampleService.EXAMPLE_NOVEL_TEXT), novel.getContent("https://example.com/chapter").urls)
assertEquals(listOf("https://picsum.photos/200/300"), manga.getContent("https://example.com/chapter").urls)
assertEquals("Example Anime", anime.manifest.name)
```

  If `kmpmodels` isn't on the jvmTest classpath, inline the novel string in the test as a constant and add a comment that it must match `ExampleService.EXAMPLE_NOVEL_TEXT`.
- [ ] **Step 2:** Run `./gradlew :sharedutils:jsextensionloader:jvmTest --tests "*BundledExamplesTest"` — expected FAIL (files missing).
- [ ] **Step 3:** Create the three scripts from `example_extension.js`, changing only header names and `getContentParse`. Novel text is a JS string literal with `\n\n` and escaped `"`.
- [ ] **Step 4:** Re-run — expected PASS. Then run `./gradlew :sharedutils:jsextensionloader:jvmTest` — all pass.
- [ ] **Step 5: Commit** — `feat(examples): bundled JS example per app type`

### Task 4: Gate flags and example wiring in `BaseMainActivity`

**Files:**
- Modify: `buildSrc/src/main/kotlin/plugins/AndroidApplicationPlugin.kt` (`projectSetup`)
- Modify: `UIViews/src/main/java/com/programmersbox/uiviews/BaseMainActivity.kt:56-100`
- Modify: `mangaworld/src/main/java/com/programmersbox/mangaworld/MainActivity.kt`, `animeworld/.../MainActivity.kt`, `novelworld/.../MainActivity.kt`
- Modify: `mangaworld/build.gradle.kts`, `animeworld/build.gradle.kts`, `novelworld/build.gradle.kts` (add `baselineProfile { mergeIntoMain = true }`)
- Modify: `.github/workflows/baseline-profiles.yml` commit/upload paths → `*/src/main/generated/baselineProfiles/`
- Test: `UIViews/src/test/java/com/programmersbox/uiviews/ExampleSourceSetupTest.kt`

**Interfaces:**
- Consumes: `ExampleService.getSourceInformation(sourceType)` (Task 2); raw ids `example_<type>` (Task 3); `genericInfo.sourceType`.
- Produces:
  - BuildConfig fields in all three apps: `SHOW_EXAMPLES: Boolean`, `SKIP_ONBOARDING: Boolean`.
  - `BaseMainActivity`: `protected open val showExamples: Boolean = false`, `protected open val skipOnboarding: Boolean = false`.
  - Pure helper in UIViews: `internal suspend fun setUpExampleSources(sourceType: String, sourceRepository: SourceRepository, currentService: DataStoreHandler<String?> /* match actual type of dataStoreHandling.currentService */, registerJs: suspend (sourceId: String) -> Unit)` — adds `ExampleService.getSourceInformation(sourceType)`, calls `registerJs("example_$sourceType")`, and sets `currentService` to the example's `serviceName` only if it is currently null.

- [ ] **Step 1: Write failing test** `ExampleSourceSetupTest` (use the in-memory fakes existing UIViews/kmpuiviews tests use for `SourceRepository` and a DataStore handler; check `SetupRepositoryTest.kt` for the pattern):
  - `null current service selects the example` → after call, current service == `"ExampleService"`, repository contains package `"com.example"`, `registerJs` received `"example_anime"` for `sourceType = "anime"`.
  - `stored source is kept` → current service preset to `"MangaDex"`; after call still `"MangaDex"`.
- [ ] **Step 2:** Run `./gradlew :UIViews:testNoFirebaseDebugUnitTest --tests "*ExampleSourceSetupTest"` — expected FAIL.
- [ ] **Step 3:** Implement `setUpExampleSources`. In `BaseMainActivity.onCreate`, replace the `if (BuildConfig.DEBUG) { ... }` block with `if (showExamples)` calling it; `registerJs` = scan bundled resources, take the one whose `sourceId` matches, `load` + `register`. Replace the onboarding check with: `if (skipOnboarding) dataStoreHandling.hasGoneThroughOnboarding.set(true) else if (...getOrNull() == false) navigationActions.toOnboarding()`. Remove the now-unused `BuildConfig` import if orphaned.
- [ ] **Step 4:** Run the test — expected PASS.
- [ ] **Step 5:** In `AndroidApplicationPlugin.projectSetup`, via `extensions.getByType<ApplicationAndroidComponentsExtension>().onVariants { variant -> ... }`, put:
  - `SHOW_EXAMPLES` = `buildType == "debug" || buildType.startsWith("nonMinified") || buildType.startsWith("benchmark")`
  - `SKIP_ONBOARDING` = `buildType.startsWith("nonMinified") || buildType.startsWith("benchmark")`
  using `BuildConfigField("boolean", value.toString(), null)`.
  Each app `MainActivity` overrides `showExamples = BuildConfig.SHOW_EXAMPLES`, `skipOnboarding = BuildConfig.SKIP_ONBOARDING`.
- [ ] **Step 6:** Add `baselineProfile { mergeIntoMain = true }` to the three app build files; update the workflow paths.
- [ ] **Step 7: Verify flags per variant:**
  Run: `./gradlew :mangaworld:generateNoFirebaseReleaseBuildConfig :mangaworld:generateNoFirebaseDebugBuildConfig :mangaworld:generateNoFirebaseNonMinifiedReleaseBuildConfig` then `grep -rh "SHOW_EXAMPLES\|SKIP_ONBOARDING" mangaworld/build/generated/source/buildConfig/`
  Expected: release `false/false`, debug `true/false`, nonMinifiedRelease `true/true`.
- [ ] **Step 8:** `./gradlew :mangaworld:assembleNoFirebaseDebug :animeworld:assembleNoFirebaseDebug :novelworld:assembleNoFirebaseDebug` — `BUILD SUCCESSFUL`.
- [ ] **Step 9: Commit** — `feat(perf): gate example sources to debug and profile builds`

### Task 5: Sample video asset for AnimeWorld

**Files:**
- Create: `animeworld/src/examples/assets/example_video.mp4`, `animeworld/src/examples/README.md`
- Modify: `animeworld/build.gradle.kts`

**Interfaces:**
- Consumes: `ExampleService.EXAMPLE_VIDEO_URI` = `asset:///example_video.mp4`.

- [ ] **Step 1:** Generate the clip (record this exact command in the README with a note that it's self-generated, no third-party media):
  `ffmpeg -f lavfi -i testsrc=size=640x360:rate=24 -f lavfi -i sine=frequency=440 -t 4 -c:v libx264 -pix_fmt yuv420p -profile:v baseline -c:a aac -b:a 64k -shortest -movflags +faststart animeworld/src/examples/assets/example_video.mp4`
  Expected: file < 300 KB (`ls -l`).
- [ ] **Step 2:** In `animeworld/build.gradle.kts`, `androidComponents { onVariants { v -> if (v.buildType == "debug" || v.buildType!!.startsWith("nonMinified") || v.buildType!!.startsWith("benchmark")) v.sources.assets?.addStaticSourceDirectory("src/examples/assets") } }`.
- [ ] **Step 3: Verify packaging:**
  Run: `./gradlew :animeworld:assembleNoFirebaseRelease :animeworld:assembleNoFirebaseNonMinifiedRelease` then `unzip -l` each APK under `animeworld/build/outputs/apk/` and grep `example_video.mp4`.
  Expected: present in nonMinifiedRelease, absent in release.
- [ ] **Step 4:** Install `noFirebaseDebug` on an emulator (`adb -s <serial> install`), open Example → episode → confirm the player plays the clip (Media3 `DefaultDataSource` handles `asset://`; `VideoViewModel.kt:397-400`). If it doesn't play, copy the asset to `cacheDir` in the anime chapter-click path and pass `file://`; note which in the commit.
- [ ] **Step 5: Commit** — `feat(examples): bundle a self-generated sample clip for AnimeWorld profile runs`

### Task 6: Test tags as resource ids

**Files:**
- Create: `kmpuiviews/src/commonMain/kotlin/com/programmersbox/kmpuiviews/presentation/ProfileTags.kt`
- Modify: `kmpuiviews/.../presentation/HomeNav.kt` (root), `kmpuiviews/.../recent/RecentScreen.kt:222`, `kmpuiviews/.../details/DetailsPortrait.kt:398` (and `DetailsLandscape.kt` equivalent), `mangaworld/shared/.../reader/ReaderCompose.kt:125`, `novelworld/shared/.../reader/ReaderCompose.kt` (root composable), `animeworld/shared/src/androidMain/.../videoplayer/VideoPlayerCompose.android.kt` (root)

**Interfaces:**
- Produces: `object ProfileTags { const val RecentList = "recent_list"; const val ItemCard = "item_card"; const val ChapterRow = "chapter_row"; const val Reader = "reader_root" }`.
  - `HomeNav` root modifier: `Modifier.semantics { testTagsAsResourceId = true }` (Android-only API — apply in an `androidMain` actual or in `UIViews` `HomeNav` wrapper, whichever already exists at the root).
  - `RecentList` on the list passed to `info.ItemListView` (via the `modifier`/wrapper — check `ItemListView` signature); `ItemCard` on each item card in all three apps' `ItemListView` implementations; `ChapterRow` on `ChapterItem`; `Reader` on the manga reader, novel reader and video player roots.

- [ ] **Step 1:** Add tags. Keep existing modifiers and `animateItem()` untouched; append `.testTag(...)`.
- [ ] **Step 2:** Verify: install mangaworld `noFirebaseDebug`, open Recent, run `adb -s <serial> shell uiautomator dump /sdcard/u.xml && adb -s <serial> shell cat /sdcard/u.xml | grep -o 'resource-id="[a-z_]*"' | sort -u`.
  Expected: `recent_list`, `item_card` present. Open details → `chapter_row`; open chapter → `reader_root`.
- [ ] **Step 3:** `./gradlew :kmpuiviews:jvmTest` passes (no regressions from tag changes).
- [ ] **Step 4: Commit** — `feat(perf): expose profile journey test tags as resource ids`

### Task 7: Journeys and benchmarks

**Files:**
- Create: `<App>baselineprofile/src/main/java/.../Journeys.kt` in each of the 3 modules
- Modify: each module's `BaselineProfileGenerator.kt`, `StartupBenchmarks.kt`

**Interfaces:**
- Consumes: `targetAppId` (Task 1), resource ids from Task 6.
- Produces (per module, `Journeys.kt`):
  - `fun MacrobenchmarkScope.waitForRecent()` — `device.wait(Until.hasObject(By.res("recent_list")), 30_000)`; fail with `error("Recent list never appeared")` if false.
  - `fun MacrobenchmarkScope.browseAndOpen()` — fling `recent_list` down/up; click the `item_card` whose descendant text is `"Example"`; wait for `chapter_row` (30 s); click first; wait for `reader_root` (60 s for anime — loading screen precedes player); `pressBack()` until `recent_list` visible (max 3).

- [ ] **Step 1:** `BaselineProfileGenerator`: two tests.
  - `startup()` → `rule.collect(packageName = targetAppId, includeInStartupProfile = true) { pressHome(); startActivityAndWait(); waitForRecent() }`
  - `browseAndOpen()` → `rule.collect(packageName = targetAppId) { pressHome(); startActivityAndWait(); waitForRecent(); browseAndOpen() }`
- [ ] **Step 2:** `StartupBenchmarks`: replace `Thread.sleep`/`By.scrollable` with `waitForRecent()` and fling on `By.res("recent_list")`. No other metric changes.
- [ ] **Step 3:** No `Thread.sleep` remains: `grep -rn "Thread.sleep" *baselineprofile/src` → no output.
- [ ] **Step 4:** Compile: `./gradlew :MangaWorldbaselineprofile:assemble :AnimeWorldbaselineprofile:assemble :NovelWorldbaselineprofile:assemble` → `BUILD SUCCESSFUL`.
- [ ] **Step 5: Commit** — `feat(perf): deterministic startup and browse journeys for all apps`

### Task 8: Workflow lands profiles by PR; macrobenchmarks on demand

**Files:**
- Modify: `.github/workflows/baseline-profiles.yml`

- [ ] **Step 1:** Add top-level `permissions: { contents: write, pull-requests: write }`.
- [ ] **Step 2:** Replace `Commit generated profiles` with a step that: if `git status --porcelain */src/main/generated/baselineProfiles` is empty, exit 0; else `git checkout -B chore/baseline-profiles`, add those paths, commit `chore(perf): regenerate baseline profiles` (no `[skip ci]` — required checks must run), `git push -f origin chore/baseline-profiles`, then `gh pr view chore/baseline-profiles --json state -q .state` and `gh pr create --base develop --head chore/baseline-profiles --title "chore(perf): regenerate baseline profiles" --body "<body>"` only if no open PR. `GH_TOKEN: ${{ secrets.GITHUB_TOKEN }}`. Body states: PRs opened by `GITHUB_TOKEN` don't trigger the required APK checks — close/reopen the PR or merge as admin.
- [ ] **Step 3:** Guard the step with `if: github.ref == 'refs/heads/develop'` (branch dispatch runs generate + upload artifact only). Add a comment above that step: repo setting "Allow GitHub Actions to create and approve pull requests" must be on.
- [ ] **Step 4:** `macrobenchmarks` job: `if: github.event_name == 'workflow_dispatch'`; add `-Pandroid.testInstrumentationRunnerArguments.androidx.benchmark.suppressErrors=EMULATOR` to the three commands.
- [ ] **Step 5:** Validate YAML: `python3 -c "import yaml,sys; yaml.safe_load(open('.github/workflows/baseline-profiles.yml'))"` → no error. If `actionlint` is installed, run it → no errors.
- [ ] **Step 6:** If any module deps changed, `CI=true ./gradlew ciModuleGraph` and commit `ci/module-graph.json` (expected: no change).
- [ ] **Step 7: Commit** — `ci(perf): land profiles via PR and run macrobenchmarks on demand`

### Task 9: End-to-end local generation

- [ ] **Step 1:** Boot an API 34 emulator (not a device with user data) and make sure it is the only device `adb devices` lists — `useConnectedDevices` runs on every attached device. Run for each app: `./gradlew :mangaworld:generateNoFirebaseReleaseBaselineProfile` (then `:animeworld:`, `:novelworld:`).
  Expected: `BUILD SUCCESSFUL` for all three.
- [ ] **Step 2:** Check `<app>/src/main/generated/baselineProfiles/baseline-prof.txt` and `startup-prof.txt` exist for each app and `grep -c "com/programmersbox/" <file>` > 0. For anime, `grep -c "androidx/media3" baseline-prof.txt` > 0 (player was exercised); for novel, a class from `novel/shared/reader` appears.
- [ ] **Step 3:** `./gradlew :kmpmodels:jvmTest :sharedutils:jsextensionloader:jvmTest :UIViews:testNoFirebaseDebugUnitTest` → all pass.
- [ ] **Step 4:** Commit the generated profiles: `chore(perf): initial baseline and startup profiles`.
- [ ] **Step 5:** After push, trigger the workflow on the branch: `gh workflow run baseline-profiles.yml --ref <branch>`; expect `Generate Baseline Profiles` green, the PR step skipped, and the `baseline-profiles` artifact uploaded.

## Implementation notes

Differences between this plan and what shipped:

- The real generator task is `:<app>:generateBaselineProfile` (for example
  `:mangaworld:generateBaselineProfile`), restricted to the `noFirebase` variant through
  `baselineProfile.variants`.
- The benchmark modules read the target app id from the instrumentation argument
  `androidx.benchmark.targetPackageName`.
- Journeys and benchmarks grant `POST_NOTIFICATIONS` up front so the permission dialog does not hide
  the Recent list.
- The AnimeWorld journey waits for the sample clip to end before leaving the player.
- The macrobenchmark task is `connectedNoFirebaseBenchmarkReleaseAndroidTest`.
