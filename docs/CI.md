# CI

How GitHub Actions builds and tests OtakuWorld, and how pull requests build only what they can
affect.

## Which workflow runs when

| Trigger                              | Workflow                                     | Builds                                               | Unit tests              |
|--------------------------------------|----------------------------------------------|------------------------------------------------------|-------------------------|
| PR to `develop` or `master`          | `build_check.yaml`                           | Only affected app targets (noFirebase, Linux desktop) | Only affected test tasks |
| Manual run of `build_check.yaml`     | `build_check.yaml`                           | Apps whose checkbox is ticked                        | None                    |
| Push or merge to `develop`           | `push_check.yaml`                            | Everything but AnimeWorld TV, all flavors            | All but AnimeWorld TV's |
| Nightly, `vX.Y.Z` tag                | `nightly_release.yaml`, `main_release.yml`   | Everything                                           | All but AnimeWorld TV's |

PRs that only touch `**.md`, `docs/**` or `misc/**` don't start `build_check.yaml` at all.

## What a PR builds

A change on platform *P* in module *M* builds every *P* app whose runtime classpath contains *M*,
and runs every *P* test task whose classpath contains *M*. Code shared by both platforms
(`commonMain`, `usesJvmMain`) counts as both.

The test tasks are `jvmTest` (desktop), `testAndroidHostTest` (Android) and
`:animeworldtv:testNoFirebaseDebugUnitTest` (Android, AnimeWorld TV's own tests). "All tests" on a PR means all three.

| Changed file                                       | Builds                                                   |
|----------------------------------------------------|----------------------------------------------------------|
| `mangaworld/src/main/…`                            | MangaWorld Android                                       |
| `mangaworld/desktop/src/jvmMain/…`                 | MangaWorld Desktop                                       |
| `mangaworld/shared/src/commonMain/…`               | MangaWorld Android and Desktop                           |
| `animeworldtv/src/main/…`                          | AnimeWorld TV                                            |
| `animeworld/shared/src/androidMain/…`              | AnimeWorld Android and AnimeWorld TV                     |
| `kmpuiviews/src/androidMain/…`                     | All four Android apps                                    |
| `kmpuiviews/src/httpMain/…`                        | All three Desktop apps (`httpMain` only feeds `jvmMain`) |
| `kmpuiviews/src/commonMain/…`                      | All seven apps                                           |
| `mihonsupport/src/jvmTest/…`                       | No apps; `:mihonsupport:jvmTest` only                    |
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
5. When build logic changed, the `module_graph` job runs `./gradlew ciModuleGraph --check` and
   fails if the committed graph is stale.

## Preview what CI will run

Run this from the repo root before you push:

```bash
git fetch origin develop
python3 scripts/ci/affected_targets.py --base origin/develop --explain
```

Example output for a change in `mangaworld/shared`:

```text
mangaworld/shared/src/commonMain/kotlin/Reader.kt: :mangaworld:shared (android, desktop) -> mangaworld, mangaworld_desktop
animeworld=false
animeworld_desktop=false
animeworldtv=false
mangaworld=true
mangaworld_desktop=true
novelworld=false
novelworld_desktop=false
test_tasks=:mangaworld:desktop:jvmTest :mangaworld:shared:jvmTest :navgraph:jvmTest
run_tests=true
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
| `.github/workflows/unit_tests.yaml`                                                    | All unit tests                        |
| A file inside a module                                                                 | Classified by source set (below)      |
| Anything else (root files, `app/`)                                                     | Ignored: CI doesn't build them        |

Inside a module, the source set decides:

- **KMP modules**: the graph lists every source set with the platforms Kotlin compiles it for.
  `commonMain` is both, `androidMain` and `deviceMain` are Android, `jvmMain`, `httpMain` and
  `skikoMain` are desktop. A source set the graph doesn't know counts as both.
- **Android modules** (`UIViews`, `sharedutils`, the apps): `src/test*` is tests only,
  `src/androidTest*` is ignored (instrumented tests don't run in CI), everything else is Android.
- **Test source sets** (`commonTest`, `jvmTest`, `androidHostTest`) run that module's tests and
  build no apps.
- **Files outside `src/`** (ProGuard rules, Room schemas) count as every platform the module has.

Any change to a `.kt` file also runs `:navgraph:jvmTest`, because its `RepoGraphTest` scans every
Kotlin file in the repo.

## The module graph

`ci/module-graph.json` is generated by the `ciModuleGraph` task
(`buildSrc/src/main/kotlin/CiModuleGraph.kt`). For each app it lists the modules on its runtime
classpath; for each module it lists source-set platforms, KSP processors, and the classpath of its
`jvmTest` / `testAndroidHostTest` tasks (for `:animeworldtv`, of `testNoFirebaseDebugUnitTest`).

Regenerate it whenever you add a module or change a module's dependencies, and commit the result:

```bash
CI=true ./gradlew ciModuleGraph
```

> [!NOTE]
> `CI=true` is required. CI leaves out `:showcase` and the showcase KSP processor, so a graph
> generated without it wouldn't match. The task refuses to run without it.

If you forget, the `module_graph` job fails with:

```text
ci/module-graph.json is out of date. Run ./gradlew ciModuleGraph and commit the result.
```

Check locally with `CI=true ./gradlew ciModuleGraph --check`.

## Common changes

### Add an app target

1. Add it to `ciTargets` in `CiModuleGraph.kt`.
2. Add a job and a `changes` output for it in `build_check.yaml`, and its workflow file to
   `WORKFLOW_TARGETS` in `affected_targets.py`.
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
| I want everything built on my PR         | Run `build_check.yaml` manually from the Actions tab with all boxes ticked, or touch any `*.gradle.kts`.                                        |
| `module_graph` failed                    | `CI=true ./gradlew ciModuleGraph`, commit `ci/module-graph.json`.                                                                                |
| The `changes` job failed                 | Its first step runs the script's tests. Run `python3 scripts/ci/test_affected_targets.py` locally.                                              |
