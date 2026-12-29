# CI

How GitHub Actions builds and tests OtakuWorld, and how pull requests build only what they can
affect.

## Which workflow runs when

| Trigger                              | Workflow                                     | Builds                                               | Unit tests              |
|--------------------------------------|----------------------------------------------|------------------------------------------------------|-------------------------|
| PR to `develop` or `master`          | `build_check.yaml`                           | Only affected app targets (noFirebase, Linux desktop)  | Only affected test tasks |
| Manual run of `build_check.yaml`     | `build_check.yaml`                           | Apps whose checkbox is ticked                        | None                    |
| Push or merge to `develop`           | `push_check.yaml`                            | Only affected app targets, all flavors               | Only affected test tasks |
| PR, or push to `develop`             | `ios_ci.yaml`                                | Only affected iOS apps: simulator on PRs, IPAs on pushes | Only affected iOS test tasks |
| Nightly, `vX.Y.Z` tag                | `nightly_release.yaml`, `main_release.yml`   | Everything                                           | All but AnimeWorld TV's |

Nightlies and `vX.Y.Z` tags also build the iOS IPAs, after the release is out. See
[iOS IPAs](#ios-ipas).

PRs that only touch `**.md`, `docs/**` or `misc/**` don't start `build_check.yaml` or `ios_ci.yaml`.

`unit_tests.yaml` runs on Linux and leaves the iOS tests out, so nightlies and tags don't run them.

## What a push to `develop` builds

The same rules as for a PR, below, applied to everything since the last push whose run passed. That is
not always the push before it: a new push cancels the run before it, and a run can fail. What such a
run missed is built by the next one. When there is no passed run, or its commit is gone, everything is
built. A push that only changes docs builds nothing.

To build an app without a change, open **Actions › Android Push Workflow › Run workflow**.

## What a PR builds

A change on platform *P* in module *M* builds every *P* app whose runtime classpath contains *M*,
and runs every *P* test task whose classpath contains *M*. The platforms are Android, desktop and
iOS. Shared code counts as each platform that compiles it: all three for `commonMain`, Android and
desktop for `usesJvmMain`. iOS tests run only for modules that at least one iOS app depends on, so a
change in `mihonsupport`, `aniyomi` or `cloudstream` starts no macOS job.

The test tasks are `jvmTest` (desktop), `testAndroidHostTest` (Android) and
`:animeworldtv:testNoFirebaseDebugUnitTest` (Android, AnimeWorld TV's own tests). "All tests" on a PR means all three.

| Changed file                                       | Builds                                                   |
|----------------------------------------------------|----------------------------------------------------------|
| `mangaworld/src/main/…`                            | MangaWorld Android                                       |
| `mangaworld/desktop/src/jvmMain/…`                 | MangaWorld Desktop                                       |
| `mangaworld/shared/src/commonMain/…`               | MangaWorld Android, Desktop and iOS                      |
| `mangaworld/shared/src/iosMain/…`                  | MangaWorld iOS                                           |
| `animeworldtv/src/main/…`                          | AnimeWorld TV                                            |
| `animeworld/shared/src/androidMain/…`              | AnimeWorld Android and AnimeWorld TV                     |
| `iosApp/…`, `scripts/ios/…`                        | All three iOS apps, no Gradle tests                      |
| `.github/scripts/upload-ios-assets.sh`             | No apps; the iOS script tests only                       |
| `kmpuiviews/src/androidMain/…`                     | All four Android apps (TV too)                           |
| `kmpuiviews/src/httpMain/…`                        | All three Desktop apps (`httpMain` only feeds `jvmMain`) |
| `kmpuiviews/src/deviceMain/…`                      | All four Android and all three iOS apps                  |
| `kmpuiviews/src/commonMain/…`                      | All ten app targets                                      |
| `mihonsupport/src/jvmTest/…`                       | No apps; `:mihonsupport:jvmTest` only                    |
| `datastore/src/iosTest/…`                          | No apps; `:datastore:iosSimulatorArm64Test` only         |
| `buildSrc/**`, `gradle/**`, any `*.gradle.kts`     | Everything, all tests                                    |

## How it works

1. The `changes` job in `build_check.yaml` checks out the PR and runs
   `scripts/ci/test_affected_targets.py`, then `scripts/ci/affected_targets.py`.
2. The script diffs the PR against its base commit and maps each file to a module and a platform,
   using `ci/module-graph.json`.
3. It writes one `true`/`false` output per app, plus the test tasks to run, to `$GITHUB_OUTPUT`.
   The reasons go to the job summary.
4. Each build job has `if: needs.changes.outputs.<app> == 'true'`. Skipped jobs count as passing
   for required checks.
5. When build logic changed, the `module_graph` job runs the check below and fails if the committed
   graph is stale.

## iOS

iOS builds are slow: the first check took an hour and a half. So nothing waits for them.

- They have their own workflow, `ios_ci.yaml`, which picks what to build with the same script. The
  Android and desktop runs finish without it. `develop` doesn't require its checks, so a PR can be
  merged while they run or after they fail. Look at them anyway when a PR changes shared code.
- Nightlies and releases build iOS after they are published, and then add the IPAs.
- On `develop`, iOS uses one macOS runner at a time, because an account can run only a few macOS jobs at
  once and the desktop builds need them.

On a PR, all affected apps and tests share one macOS job, `check` (`ios_check.yaml`). It links each
app's debug simulator framework, runs the iOS tests, and builds each app and its UI tests with
`xcodebuild`. It doesn't run the UI tests or make an IPA. A PR that can't affect iOS starts no macOS
runner, and a new commit cancels the old run.

On a push to `develop`, `check` runs only the tests, and then each affected app's IPA is built. A run is
never cancelled by the next push, so it can save its cache. Pushes that come in the meantime are built
together afterwards. An IPA build that fails doesn't fail the run, so the next push doesn't repeat it.
The nightly does.

The `check` job has a 180 minute limit, and every step has its own shorter limit. It uses the Xcode
version in `XCODE_VERSION` and an iPhone simulator that has that Xcode's SDK version.

Most of the time of a first run goes into compiling the libraries (Compose, for example) for the
simulator. The Kotlin/Native cache keeps them. Pushes to `develop` save it, and every PR can read it. A
PR saves one only when there is none to read, and only that PR can use it. The runner has 7 GB of
memory, so the job gives Gradle a smaller heap than `gradle.properties` does.

## iOS IPAs

`ios_build.yaml` builds one app for devices with signing off, checks it, and uploads
`<app>-ios-<version>.ipa` as the artifact `ios-ipa-<app>`. `scripts/ios/package_ipa.sh` does the
build.

| Trigger           | Version                                 | Where the IPA goes                     |
|-------------------|-----------------------------------------|----------------------------------------|
| Push to `develop` | Next nightly version                    | Workflow artifact                      |
| Nightly           | Nightly version                         | The dated `nightly_YYYY_MM_DD` release |
| `vX.Y.Z` tag      | `X.Y.Z`                                 | The release, with `altstore.json`      |
| Manual run        | What you enter, or the next nightly one | Workflow artifact                      |

iOS takes only numbers in an app's version number, so it leaves out a nightly's `-alpha...` part.

The job has a 150 minute limit, and each step has a shorter one. This is on purpose: a job that hits
its limit counts as cancelled, which can cancel the whole run. A step that hits its limit only fails.
Keep the step limits adding up to less than the job limit.

A nightly or a release is published without the IPAs. Then `ios` builds them, and `iosRelease` adds
those that worked. Until then the release carries the `altstore.json` of the release before, so the
store link keeps working.

To build one by hand, open **Actions › iOS Build › Run workflow**, pick the app, and enter a version
such as `34.1.0`, or leave it empty. From the command line:

```bash
gh workflow run ios_build.yaml -f app=mangaworld -f version=34.1.0
```

`XCODE_VERSION` is set in both `ios_build.yaml` and `ios_check.yaml`. Change them together. The
runner image must have that Xcode and the simulator runtime of its SDK.

## Preview what CI will run

Run this from the repo root before you push:

```bash
git fetch origin develop
python3 scripts/ci/affected_targets.py --base origin/develop --explain
```

Example output for a change in `mangaworld/shared`:

```text
mangaworld/shared/src/commonMain/kotlin/Reader.kt: :mangaworld:shared (android, desktop, ios) -> mangaworld, mangaworld_desktop, mangaworld_ios
animeworld=false
animeworld_desktop=false
animeworld_ios=false
animeworldtv=false
mangaworld=true
mangaworld_desktop=true
mangaworld_ios=true
novelworld=false
novelworld_desktop=false
novelworld_ios=false
test_tasks=:mangaworld:desktop:jvmTest :mangaworld:shared:jvmTest :navgraph:jvmTest
run_tests=true
ios=true
ios_test_tasks=:mangaworld:ios:iosSimulatorArm64Test :mangaworld:shared:iosSimulatorArm64Test
ios_script_tests=false
full=false
```

Python 3.9 or newer, standard library only. Nothing to install.

### Arguments

| Argument         | Default                | What it does                                                                                                     |
|------------------|------------------------|------------------------------------------------------------------------------------------------------------------|
| `--base REF`     | none                   | Diff against this ref. Uses a merge-base diff (`REF...HEAD`), so only your branch's commits count.               |
| `--head REF`     | `HEAD`                 | The other end of the diff.                                                                                       |
| `--files PATH…`  | none                   | Skip git and classify these repo-relative paths. Handy for "what if I touch X?".                                 |
| `--graph FILE`   | `ci/module-graph.json` | Use a different graph file.                                                                                      |
| `--explain`      | off                    | Print one line per changed file saying why it picked what it picked. Goes to stderr, so it doesn't mix with the outputs. |

Pass either `--base` or `--files`.

### Outputs

| Key                                                        | Values                                              | Used by                      |
|------------------------------------------------------------|-----------------------------------------------------|------------------------------|
| `mangaworld`, `animeworld`, `animeworldtv`, `novelworld`   | `true` / `false`                                    | Android build jobs           |
| `mangaworld_desktop`, `animeworld_desktop`, `novelworld_desktop` | `true` / `false`                              | Desktop build jobs           |
| `mangaworld_ios`, `animeworld_ios`, `novelworld_ios`       | `true` / `false`                                    | `ios_ci.yaml`                |
| `ios`                                                      | `true` / `false`                                    | `ios_ci.yaml`: whether `check` runs |
| `ios_test_tasks`                                           | Space-separated Gradle tasks                        | `ios_ci.yaml`: `check` (`TEST_TASKS` input) |
| `ios_script_tests`                                         | `true` / `false`                                    | Whether `scripts/ios/test_ios_scripts.py` runs: in the `check` job of `ios_ci.yaml`, or in its Linux `scripts` job when `ios` is `false` |
| `test_tasks`                                               | Space-separated Gradle tasks, e.g. `:kmpuiviews:jvmTest` | `unit_tests` (`TASKS` input) |
| `run_tests`                                                | `true` / `false`                                    | Whether `unit_tests` runs    |
| `full`                                                     | `true` / `false`                                    | Whether `module_graph` runs  |

If the script can't work something out (a missing ref, a git error), it prints `full=true` and
builds everything instead of skipping anything.

### Examples

```bash
# What would touching UIViews build?
python3 scripts/ci/affected_targets.py --files UIViews/src/main/java/BaseMainActivity.kt --explain

# Compare two commits
python3 scripts/ci/affected_targets.py --base 474ea379d --head HEAD

# Run the script's own tests
python3 scripts/ci/test_affected_targets.py
```

## AnimeWorld TV

`animeworldtv_build.yaml` builds the `full` flavor only if the secret `ANIME_SERVICES_TWO` has a client for
`com.programmersbox.animeworldtv`. Without one it builds `noFirebase` only, and says so in its summary.

A nightly or a release waits for this job but doesn't need it: if it fails, the other apps are released without the TV
app.

The TV app's unit tests are Android ones (`:animeworldtv:testNoFirebaseDebugUnitTest`). PRs run them when they affect the
app. Pushes to `develop`, nightlies and releases don't: they use the default of `TASKS` in `unit_tests.yaml`, so that a
failing TV test doesn't hold up the release of the other apps. No other Android app's own unit tests run in CI.

## Rules

The script checks each changed file against these in order. The first match wins.

| Path                                                                                   | Result                                |
|----------------------------------------------------------------------------------------|---------------------------------------|
| `*.md`, `docs/*`, `misc/*`                                                             | Ignored                               |
| `buildSrc/*`, `gradle/*`, `gradlew*`, `gradle.properties`, any `*.gradle.kts` or `*.gradle` | Full build                       |
| `ci/*`, `scripts/ci/*`, `.github/workflows/build_check.yaml`                           | Full build                            |
| `.github/workflows/<app>_build.yaml`                                                   | That app only                         |
| `.github/workflows/unit_tests.yaml`                                                    | All unit tests except iOS             |
| `iosApp/*`, `scripts/ios/*`, `.github/workflows/ios_*.yaml`                            | All three iOS apps; `ios_check.yaml` and `ios_ci.yaml` also run all iOS tests |
| `.github/scripts/upload-ios-assets.sh`                                                 | iOS script tests only (`scripts` in `ios_ci.yaml`), no app |
| A module's `.gitignore`                                                                | Ignored                               |
| A file inside a module                                                                 | Classified by source set (below)      |
| Anything else (root files, `app/`)                                                     | Ignored: CI doesn't build them        |

Inside a module, the source set decides:

- **KMP modules**: the graph lists every source set with the platforms Kotlin compiles it for.
  In `kmpuiviews`, for example, `commonMain` is all three, `deviceMain` is Android and iOS,
  `skikoMain` is desktop and iOS, and `httpMain` is desktop. Folders that a build file adds to other
  source sets, such as `src/jvmAndroidShared`, are listed too. A source set the graph doesn't know
  counts as all three.
- **Android modules** (`UIViews`, `sharedutils`, the apps): `src/test*` is tests only,
  `src/androidTest*` is ignored (instrumented tests don't run in CI), everything else is Android.
- **Test source sets** (`commonTest`, `jvmTest`, `androidHostTest`, `iosTest`) run that module's
  tests and build no apps. An iOS test task is left out when its module has no test files for iOS.
- **ProGuard files** (`*.pro`) outside `src/` count as Android only in a module that has Android.
- **Other files outside `src/`** (Room schemas, for example) count as every platform the module has.

Any change to a `.kt` file also runs `:navgraph:jvmTest`, because its `RepoGraphTest` scans every
Kotlin file in the repo. A `.kt` change under any `src/iosMain` also runs `:kmpuiviews:shell:jvmTest`
on Linux, because its `NoTodoInIosMainTest` scans the whole repo too. The example scripts in `sharedutils/jsextensionloader/src/androidMain/res/raw`
also affect the iOS app that copies them and the iOS tests that read them.

A deleted file counts like a changed one, and a moved file counts at both its old and new path.

## The module graph

`ci/module-graph.json` is generated by the `ciModuleGraph` task
(`buildSrc/src/main/kotlin/CiModuleGraph.kt`). For each app it lists the modules on its runtime
classpath; for each module it lists source-set platforms, KSP processors, and the classpath of its
`jvmTest` / `testAndroidHostTest` / `iosSimulatorArm64Test` tasks (for `:animeworldtv`, of
`testNoFirebaseDebugUnitTest`).

Regenerate it whenever you add a module or change a module's dependencies, and commit the result:

```bash
CI=true ./gradlew -Potaku.includeIos=true ciModuleGraph
```

> [!NOTE]
> `CI=true` is required. CI leaves out `:showcase` and the showcase KSP processor, so a graph
> generated without it wouldn't match. `-Potaku.includeIos=true` adds the iOS apps and targets, which
> are off by default. The task refuses to run without either. It writes the same graph on Linux and
> macOS.

If you forget, the `module_graph` job fails with:

```text
ci/module-graph.json is out of date. Run CI=true ./gradlew -Potaku.includeIos=true ciModuleGraph and commit the result.
```

Check locally with `CI=true ./gradlew -Potaku.includeIos=true ciModuleGraph --check`.

## Common changes

### Add an app target

1. Add it to `ciTargets` in `CiModuleGraph.kt`.
2. Add a job and a `changes` output for it in `build_check.yaml`, and its workflow file to
   `WORKFLOW_TARGETS` in `affected_targets.py`. For an iOS app, add it to the
   *List the affected apps* step of `ios_ci.yaml` instead, and its scheme to `ios_check.yaml`.
3. Regenerate the graph.

### Add a module

Include it in `settings.gradle.kts`, add the dependency, then regenerate the graph. Nothing else.

### Add a repo-scanning test

A test that reads source files instead of depending on a module (like `RepoGraphTest`) won't be on
any classpath. Add it to `REPO_SCANNING_TESTS` in `affected_targets.py` with the paths it reads.

## Troubleshooting

| Problem                                  | What to do                                                                                                                                       |
|------------------------------------------|--------------------------------------------------------------------------------------------------------------------------------------------------|
| An app I expected to build was skipped   | Open the `changes` job summary and read the *Why* section, or run the script with `--explain`. If a dependency is missing, the graph is stale: regenerate it. |
| I want everything built on my PR         | Run `build_check.yaml` manually from the Actions tab with all boxes ticked, and `ios_ci.yaml` for iOS, or touch any `*.gradle.kts`.                                        |
| `module_graph` failed                    | `CI=true ./gradlew -Potaku.includeIos=true ciModuleGraph`, commit `ci/module-graph.json`.                                                                       |
| The `changes` job failed                 | Its first step runs the script's tests. Run `python3 scripts/ci/test_affected_targets.py` locally.                                              |
