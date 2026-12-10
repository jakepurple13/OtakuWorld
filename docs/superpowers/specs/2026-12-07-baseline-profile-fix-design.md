# Baseline + startup profile fix — design

Date: 2026-12-07

## Intent

Baseline/startup profile generation and the macrobenchmarks break constantly. The
`Baseline Profiles & Macrobenchmarks` workflow has not succeeded in its last 100 runs, so no
profile has ever been committed (`<app>/src/*/generated/baselineProfiles/` does not exist). The
apps start with no extensions, so the profile journeys have nothing to scroll, open or play.

Fix it by (1) making the build pass, (2) giving each app built-in example sources (Kotlin and
JS) with content its reader/player can actually open — a sample video for AnimeWorld, sample
chapter text for NovelWorld, images for MangaWorld — and (3) rewriting the journeys so they
drive those examples deterministically.

## Goals

- `baseline-profiles.yml` goes green on `develop` pushes and opens a PR with profiles for all
  three apps.
- Profiles cover: cold startup, Recent list scroll, Details screen, opening a chapter/episode
  (manga reader, anime player, novel reader), and back.
- Startup profiles (`includeInStartupProfile = true`) generated alongside baseline profiles, for
  dex layout optimization.
- Macrobenchmarks run against the same examples (on demand only).
- Journeys do not depend on the network for anything they assert on.

## Non-goals

- Changing how real extensions load.
- Desktop (JVM) profiles.
- Benchmark regression gating / thresholds in CI.
- Reworking the macrobenchmark metrics beyond what is needed to run.

## Anti-goals

- Example sources visible in a normal `release` build. They show only in `debug` and in the
  baseline-profile plugin's build types (`nonMinifiedRelease`, `benchmarkRelease`).
- A runtime switch (intent extra, setting, adb flag) in the shipped release APK.
- Committing third-party video/media binaries.

## Constraints

- AGP baseline profile plugin `androidx.baselineprofile` 1.5.0; producer modules
  `MangaWorldbaselineprofile`, `AnimeWorldbaselineprofile`, `NovelWorldbaselineprofile` via
  `otaku-benchmark` (`buildSrc/.../BenchmarkPlugin.kt`), `useConnectedDevices = true`.
- CI: GitHub-hosted ubuntu emulator, API 34, x86_64, swiftshader GPU, `noFirebase` flavor.
- Build requires JDK 21 (`AndroidPluginBase.kt` sets `VERSION_21`). The workflow installs JDK 17,
  which is today's failure: `:UIViews:compileNoFirebaseReleaseJavaWithJavac` → `error: invalid
  source release: 21`.
- `BaseMainActivity.kt:72` registers `ExampleService` and bundled JS only under
  `BuildConfig.DEBUG`.
- Readers consume `KmpStorage.link`: manga = image URL, anime = video URI, novel = chapter text
  (`ReadViewModel.kt:96`).
- `SetupRepository` picks a random non-catalog source when none is stored — non-deterministic.
- First launch shows onboarding (`hasGoneThroughOnboarding`), blocking Recent.
- `KmpGenericInfo.sourceType` is `"manga" | "anime" | "novel"` per app.
- JS example (`example_extension.js`) performs a real `httpGet` to `https://example.com/` before
  every parse.

## Approaches (gating)

1. **Build-type flag — chosen.** A `SHOW_EXAMPLES` BuildConfig boolean, true for `debug`,
   `nonMinifiedRelease`, `benchmarkRelease`; false for `release`. `BaseMainActivity` checks it
   instead of `BuildConfig.DEBUG`. Release ships no switch. Profile is recorded on a build that
   differs from release only by this constant — same code paths.
2. Launch flag from the test (intent extra honored by every build). Rejected: puts a hidden
   switch in the shipped release.

User picked 1.

## Design

### 1. CI build fix
- `baseline-profiles.yml`: JDK 17 → 21 in both jobs.
- **Landing profiles (user decision):** `develop` is protected (PR + code-owner approval), so the
  direct `git push` is replaced by opening/updating a "regenerate baseline profiles" PR from a
  fixed branch (e.g. `chore/baseline-profiles`) against `develop`. Workflow gets
  `permissions: contents: write, pull-requests: write`; no new secret. The user approves each PR.
  Skip opening a PR when profiles are unchanged.
- **Macrobenchmarks (user decision):** the `macrobenchmarks` job runs only on
  `workflow_dispatch` (`if: github.event_name == 'workflow_dispatch'`); `develop` pushes only
  generate profiles. When run, pass
  `androidx.benchmark.suppressErrors=EMULATOR` since CI is an emulator; numbers are informational.
- Bump `BenchmarkPlugin` JVM target / compile options to match the app (21) if needed for it to
  compile; keep `minSdk 28`.
- Fix target package names. `noFirebase` always adds `.noFirebase` to the app id
  (`AndroidApplicationPlugin.kt:52`), but generators and benchmarks hardcode
  `com.programmersbox.mangaworld` etc. (the workflow comment "CI sets no applicationIdSuffix" is
  wrong). Read the target package from instrumentation args (`InstrumentationRegistry
  .getArguments().getString("targetAppId")`, which the baselineprofile plugin passes) instead of
  hardcoding, so both flavors work.
- *Builder call:* set `baselineProfile { mergeIntoMain = true }` in the three app modules so the
  profile generated from `noFirebase` lands in `src/main/generated/baselineProfiles/` and the
  `full` flavor ships it too (CI can't generate `full`: needs `google-services.json`; code paths
  are near-identical). Update the workflow's commit/upload paths and §6 accordingly.

### 2. `SHOW_EXAMPLES` flag
- Defined for app modules (mangaworld, animeworld, novelworld) — in the convention plugin so all
  three get it: true for `debug` + the two baseline-profile build types, false otherwise. Use
  `androidComponents.onVariants` since the plugin creates those build types itself.
- `BaseMainActivity` lives in `UIViews` (library), so it cannot read the app's `BuildConfig`
  directly. The app supplies the value (e.g. via `GenericInfo` or a Koin-provided boolean).
  Builder picks the mechanism.

### 3. Example content per app type
Kotlin `ExampleService` (`kmpmodels`) and the JS example both return content for the current
app's `sourceType`:

| sourceType | `chapterInfo` / `getContentParse` `link` |
|---|---|
| manga | 3 image URLs (current picsum behavior) |
| anime | `asset:///example_video.mp4` (local clip) |
| novel | a few paragraphs of original sample text (inline string; HTML-safe) |

- Kotlin: `ExampleService` takes the type (constructor param or factory); `getSourceInformation`
  passes it from `genericInfo.sourceType`.
- JS: three bundled scripts in `jsextensionloader` `res/raw` (`example_manga`, `example_anime`,
  `example_novel`). `BaseMainActivity` registers only the one matching `sourceType`. The existing
  `example_extension.js` and the jvm `js_extensions/example-extension.js` are replaced/updated so
  the JVM fixture tests keep passing.
- JS network: the example scripts still go through `hostBridge.httpGet`. If `example.com` fails,
  the JS source errors but the Kotlin example is unaffected; journeys only drive the Kotlin
  example (see §5).
- Sample video: generated with ffmpeg (testsrc pattern + tone, ~3–5 s, small, H.264/AAC mp4) —
  no third-party media. Placed in AnimeWorld's `debug`, `nonMinifiedRelease` and
  `benchmarkRelease` asset source sets only; not in `release`. Commit the generation command in a
  comment/README next to it.
- Player must accept `asset:///`. AnimeWorld's player uses a data source factory; builder must
  verify asset URIs play (Media3 `DefaultDataSource` handles `asset://`). If the factory is
  HTTP-only, fall back to copying the asset to cache and returning a `file://` URI.

### 4. Deterministic startup state for profile runs
When `SHOW_EXAMPLES` is true and no source is stored, select the Kotlin example source instead
of a random one. In the baseline-profile build types only (not `debug`), treat onboarding as
done so the journey lands on Recent. Debug keeps normal onboarding.

### 5. Journeys
- Root composable sets `Modifier.semantics { testTagsAsResourceId = true }`; add `testTag`s:
  Recent list, list item, Details chapter list, chapter row, reader/player root.
- Replace `Thread.sleep` with `device.wait(Until.hasObject(By.res(...)), timeout)`.
- `BaselineProfileGenerator` per app:
  - `startup` — `collect(includeInStartupProfile = true)`: cold start → Recent shows items.
  - `browseAndOpen` — scroll Recent, open item → Details, open first chapter → reader/player
    (anime: wait for player surface after the loading screen), back to Recent.
- `StartupBenchmarks`: same waits; uses the same tags.

### 6. Verification
- Run `generateNoFirebaseReleaseBaselineProfile` for each app locally on an API 34 emulator.
- Generated `baseline-prof.txt` and `startup-prof.txt` exist under
  `<app>/src/main/generated/baselineProfiles/` and contain app classes (e.g.
  `com/programmersbox/`).
- Release APK (`assembleNoFirebaseRelease`) has `SHOW_EXAMPLES=false` and no
  `example_video.mp4` asset.
- Unit tests touching `ExampleService` and JS fixtures pass.
- CI run on a branch via `workflow_dispatch` goes green.

## Left to the builder

- How `SHOW_EXAMPLES` reaches `UIViews` (GenericInfo property vs Koin value).
- Exact testTag names and which composables get them.
- Sample novel text wording (original, short).
- Whether macrobenchmark scroll test also opens Details.
- Whether to split the CI job's three emulator steps differently (keep as-is unless it helps).

## Implementation notes

Differences between this design and what shipped:

- The real generator task is `:<app>:generateBaselineProfile` (for example
  `:mangaworld:generateBaselineProfile`), restricted to the `noFirebase` variant through
  `baselineProfile.variants`.
- The benchmark modules read the target app id from the instrumentation argument
  `androidx.benchmark.targetPackageName`.
- Journeys grant `POST_NOTIFICATIONS` up front so the permission dialog does not hide the Recent list.
- The AnimeWorld journey waits for the sample clip to end before leaving the player; the player closes
  itself on end and saves position 0.
- The macrobenchmark task is `connectedNoFirebaseBenchmarkReleaseAndroidTest` (the shorter
  `connectedNoFirebaseReleaseAndroidTest` is ambiguous).
