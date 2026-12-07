# kmpuiviews Module Split Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Split the 101k-line `:kmpuiviews` module into core, a design system, 10 feature modules, a thin shell and a test-fixtures module. This cuts the ~45 s full rebuild that every one-line edit pays today and makes PR test runs fine-grained.

**Architecture:** `:kmpuiviews` stays in place and *becomes core*. Code moves out of it, upward, into new modules nested under `kmpuiviews/`. Keeping core at the old path keeps the Android namespace, `R`, `BuildKonfig`, the manifest, the Compose `Res` package (`otakuworld.kmpuiviews.generated.resources`) and the showcase id unchanged, so code that stays in core needs no edits for them. Files move with `git mv` and keep their package names, so most moved code needs no import edits. App modules depend on the new `:kmpuiviews:shell`, which `api`-exposes everything below it.

**Tech Stack:** Kotlin Multiplatform 2.4 (K2), Compose Multiplatform, Gradle convention plugins in `buildSrc`, Koin, KSP (showcase processor).

**Spec:** Design approved in conversation on 2026-12-07; graph at https://claude.ai/artifact/DDsZFcgn2UZWdGKp7xJLa8. Baseline measurements: memory `project_kmpuiviews_module_split.md`.

## Target graph

```
apps (mangaworld|animeworld|novelworld :shared/:desktop, UIViews, showcase)
  └─ :kmpuiviews:shell            api → every module below
       ├─ :kmpuiviews:feature:<x> api → :kmpuiviews:designsystem, :kmpuiviews
       ├─ :kmpuiviews:designsystem api → :kmpuiviews
       └─ :kmpuiviews  (core)      unchanged external deps
:kmpuiviews:testing (test fixtures) → :kmpuiviews ; every kmpuiviews module's jvmTest/commonTest → :kmpuiviews:testing
```

| Module | Directory | Packages (under `com.programmersbox.kmpuiviews`, `presentation.` where they live today) |
|---|---|---|
| `:kmpuiviews` (core) | `kmpuiviews/` | domain, repository, utils, workers, receivers, navactions, notifier, theme, motion, telemetry, downloads, updates, widget, root expect/actual files (`Platform*.kt`, `GenericInfo*.kt`, `BuildType.kt`, `OtakuWorldCatalog.kt`) |
| `:kmpuiviews:testing` | `kmpuiviews/testing/` | `testing` (moved from jvmTest/commonTest) |
| `:kmpuiviews:shell` | `kmpuiviews/shell/` | tabs (`presentation.tabs` and `tabs`), navigation, di, debug, history, recent, all, bookmarks, about, urlopener, webview, root files `DesktopUi.kt`, `KmpOtakuApp.kt`, `HomeNav.kt` |
| `:kmpuiviews:feature:settings` | `kmpuiviews/feature/settings/` | presentation.settings |
| `:kmpuiviews:feature:details` | `kmpuiviews/feature/details/` | presentation.details, presentation.notes |
| `:kmpuiviews:feature:onboarding` | `kmpuiviews/feature/onboarding/` | presentation.onboarding |
| `:kmpuiviews:feature:dailyoverview` | `kmpuiviews/feature/dailyoverview/` | presentation.dailyoverview, presentation.aitext |
| `:kmpuiviews:feature:favorite` | `kmpuiviews/feature/favorite/` | presentation.favorite |
| `:kmpuiviews:feature:notifications` | `kmpuiviews/feature/notifications/` | presentation.notifications, presentation.updatecheck |
| `:kmpuiviews:feature:translation` | `kmpuiviews/feature/translation/` | presentation.translation, presentation.dictionary |
| `:kmpuiviews:feature:quickactions` | `kmpuiviews/feature/quickactions/` | presentation.quickactions, presentation.shortcuts |
| `:kmpuiviews:feature:globalsearch` | `kmpuiviews/feature/globalsearch/` | presentation.globalsearch |
| `:kmpuiviews:feature:screensaver` | `kmpuiviews/feature/screensaver/` | presentation.screensaver |
| `:kmpuiviews:designsystem` | `kmpuiviews/designsystem/` | presentation.components (incl. `components.settings`, created in Task 12), presentation.tips |

## Global Constraints

- Core keeps: `namespace = "com.programmersbox.kmpuiviews"`, `androidResources { enable = true }`, all of `src/commonMain/composeResources`, `src/androidMain/res`, `compose.resources { publicResClass = true }`, the `buildkonfig` block, `ksp { arg("showcaseModuleId", "kmpuiviews") }`.
- No new module may contain a `composeResources` folder or `androidMain/res`. New modules read strings through core's `Res` (same imports as today).
- New Android namespaces: `com.programmersbox.kmpuiviews.<dir with dots>`, e.g. `com.programmersbox.kmpuiviews.feature.settings`, `com.programmersbox.kmpuiviews.shell`.
- New showcase ids: the project path without the leading colon and with `:` replaced by `-`, e.g. `kmpuiviews-feature-settings`. Only modules that contain `@ShowcaseComponent` need the ksp processor (today: components, dailyoverview, quickactions, settings, utils).
- Feature modules never depend on other feature modules or on shell. An import that would need that is a *cut* (see Cut rules).
- No per-platform modules: every module is KMP and keeps the `androidMain`/`jvmMain`/`iosMain`/intermediate source sets its files came from. An `expect` and all its `actual`s live in one module.
- iOS stays opt-in (`-Potaku.includeIos=true`); new modules get it through `otaku-multiplatform`.
- Keep package names. Use `git mv` so history follows. Don't reformat or "improve" moved code.
- Manifest entries that move out of core use fully qualified class names (core's relative `.receivers.X` names resolve against core's namespace only).
- Branch: `worktree-more-modules`. Commit per task; don't push until the user asks.

## Cut rules (apply in every task)

A cut is an import from a lower module (core, designsystem, an already-extracted feature) into code that is moving up, or between two features.

1. Find them: `python3 scripts/dev/package_imports.py kmpuiviews <target pkgs> --skip-dir kmpuiviews/shell` (script created in Task 1). The output must be `TOTAL 0` before the move compiles.
2. Fix by moving the *declaration* down into the lower module, into an existing package of that module that fits (`utils`, `domain`, `motion`, `navactions`, `presentation.components`…), and updating its importers. Prefer moving a whole small file. Extract the declaration into its own file when the rest of the file must stay.
3. Screens reached across features: navigate by the `NavKey` (they already live in core's `Screen.kt` / navactions) instead of importing the screen.
4. `Cannot access '…': it is internal in '…'` after a move: make that declaration public. Don't add `@PublishedApi` or friend-path tricks.
5. `Unresolved reference` for a same-package symbol with no import (common in the root package): rule 2 applies to that symbol.
6. Missing library on compile: copy the exact dependency line from `kmpuiviews/build.gradle.kts` (same source set, same `api`/`implementation`) into the new module. Don't remove anything from core's build file in this plan.

## Verification command (V)

```bash
./gradlew :mangaworld:assembleNoFirebaseDebug :animeworld:assembleNoFirebaseDebug :novelworld:assembleNoFirebaseDebug \
  :mangaworld:desktop:compileKotlinJvm :animeworld:desktop:compileKotlinJvm :novelworld:desktop:compileKotlinJvm \
  :showcase:compileKotlin jvmTest :navgraph:jvmTest
```
Expected: `BUILD SUCCESSFUL`, and the number of tests reported for kmpuiviews modules (sum of `build/test-results/jvmTest/*.xml` `tests=` across `kmpuiviews/**`) equals the baseline from Task 1 Step 1. Tests move, they never disappear.

Baseline kmpuiviews jvm tests: 1882

## Review Focus

- **Koin graph at runtime.** A definition whose module moved but isn't registered any more compiles fine and crashes on screen open. Task 2 adds a Koin `verify()` test over the shell's full module list. Every later task re-runs it through V.
- **Showcase discovery.** A module with `@ShowcaseComponent` but no ksp processor silently drops components from the showcase app. Each owning task checks `build/generated/ksp/jvm/jvmMain` in the new module has a registry file (local build, `CI` unset).
- **Android manifest components.** Receivers, the widget, workers' foreground service and `ScreensaverService` must still merge into the app manifest. Task 11 and Task 14 check `mangaworld/build/intermediates/merged_manifest/noFirebaseDebug/**/AndroidManifest.xml` contains each class name.
- **Nav graph scanner.** `:navgraph:jvmTest` (`RepoGraphTest`) scans sources by path. It's in V, so a move that hides a NavKey fails there.
- **iOS metadata.** Intermediate source sets (`deviceMain`, `skikoMain`, `httpMain`, `usesJvmMain`) must be recreated in any module that receives files from them. Task 14 compiles iOS once.

---

### Task 1: Plumbing — convention plugin, import scanner, test fixtures, empty shell

**Files:**
- Create: `buildSrc/src/main/kotlin/plugins/KmpUiModulePlugin.kt`
- Modify: `buildSrc/build.gradle.kts` (register `otaku-kmpui-module`)
- Create: `scripts/dev/package_imports.py`
- Create: `kmpuiviews/testing/build.gradle.kts`, `kmpuiviews/shell/build.gradle.kts`
- Move: `kmpuiviews/src/jvmTest/kotlin/com/programmersbox/kmpuiviews/testing/*` → `kmpuiviews/testing/src/jvmMain/kotlin/com/programmersbox/kmpuiviews/testing/`; `kmpuiviews/src/commonTest/kotlin/com/programmersbox/kmpuiviews/testing/FakeTelemetry.kt` → `kmpuiviews/testing/src/commonMain/kotlin/com/programmersbox/kmpuiviews/testing/`
- Modify: `settings.gradle.kts`, `kmpuiviews/build.gradle.kts` (test deps), and the 8 dependents: `UIViews/build.gradle.kts:62` (`api`), `showcase/build.gradle.kts:34`, `{mangaworld,animeworld,novelworld}/{shared,desktop}/build.gradle.kts` — `projects.kmpuiviews` → `projects.kmpuiviews.shell`

**Interfaces:**
- Produces: plugin id `otaku-kmpui-module`. Applied *last* in a module's `plugins {}` after `otaku-multiplatform`, `ksp`, `kotlinx-serialization`, `composeMultiplatform`, `compose.compiler`. It adds to `commonMain`: `api(project(":kmpuiviews"))`, `implementation` of `commonLibs` aliases `compose-material3`, `material-icons-extended`, `runtime`, `ui`, `foundation`, `components-resources`, `lifecycle-viewmodel-compose`, `koin-bom` (platform) + bundle `koinKmp`. Also adds `project(":kmpuiviews:testing")` (skipped in `:kmpuiviews:testing` itself) to `commonTest` + `kotlin-test`, `coroutinesTest`, `turbine`. Core (`:kmpuiviews`) does not apply this plugin. It adds `kspJvm(project(":showcase:processor"))` when `System.getenv("CI") == null`, only if the module sets the Gradle property `otaku.showcase=true` in its `gradle.properties`. Read catalogs with `extensions.getByType<VersionCatalogsExtension>().named("commonLibs")`, as `PluginHelp.kt` does.
- Produces: `scripts/dev/package_imports.py <root> <comma pkgs> [--skip-dir <dir>]...` prints `<count> <import> <- <importing pkg/file>` lines, then `TOTAL <n>`. It counts imports of `com.programmersbox.kmpuiviews[.presentation].<pkg>.*` from `.kt` files in non-test source sets whose own package segment is not in `<pkgs>`. Port it from `/private/tmp/claude-501/-Users-jacobrein-StudioProjects-OtakuWorld/4243972a-726d-495e-9128-3297efb9ed68/scratchpad/into.py`, adding `--skip-dir`.
- Produces: `:kmpuiviews:testing` (deps: `api(project(":kmpuiviews"))` plus the jvmTest libs from core's `jvmTest` block, as `api` in its `jvmMain`) and `:kmpuiviews:shell` (no sources yet; `commonMain { api(project(":kmpuiviews")) }`).

- [ ] **Step 1: Record the baseline test count.** Run `./gradlew :kmpuiviews:jvmTest --rerun`, then sum the `tests="N"` attributes in `kmpuiviews/build/test-results/jvmTest/*.xml`. Write the number into this plan at the V section as `Baseline kmpuiviews jvm tests: N`.
- [ ] **Step 2: Write the plugin, register it, write the script.** `FakeTelemetry`'s one `settings` import and any other `testing → presentation.*` import are cuts (Cut rules 2). Run `python3 scripts/dev/package_imports.py kmpuiviews/src testing` after the move. Expected: no import of `presentation.settings` from `testing`.
- [ ] **Step 3: Create both modules, move the fixtures, add `testImplementation`-equivalent deps.** In core `commonTest`: `implementation(projects.kmpuiviews.testing)`. Switch the 8 dependents to `projects.kmpuiviews.shell`.
- [ ] **Step 4: Run V.** Expected: PASS, test count = baseline.
- [ ] **Step 5: Commit** `build: add kmpuiviews module plumbing (convention plugin, testing fixtures, shell)`.

### Task 2: Extract the shell

**Files:**
- Move (all source sets, main and tests): packages `presentation.tabs`, `tabs`, `presentation.navigation`, `di`, `presentation.debug`, `presentation.history`, `presentation.recent`, `presentation.all`, `presentation.bookmarks`, `presentation.about`, `presentation.urlopener`, `presentation.webview`, plus root files `DesktopUi.kt`, `KmpOtakuApp.kt`, `HomeNav.kt` → `kmpuiviews/shell/src/<sourceSet>/kotlin/...`
- Modify: `kmpuiviews/shell/build.gradle.kts`
- Test: `kmpuiviews/shell/src/jvmTest/kotlin/com/programmersbox/kmpuiviews/di/KoinGraphTest.kt`

**Interfaces:**
- Consumes: Task 1 plugin and script.
- Produces: shell module; later tasks add `api(project(":kmpuiviews:feature:<x>"))` to its `commonMain`.

Known cuts (from the scan on 2026-12-07; the script is authoritative):
- `presentation.tabs.tabTarget` (9 importers: components, dailyoverview, details, favorite, globalsearch…) → core `utils`
- `presentation.tabs.LocalSearchFocusRequest` → core `utils`
- `presentation.navigation.navStaggerIn`, `LocalNavStaggerPlayed` → core `motion`
- `presentation.debug.navmap.NavGraphSource` (used by settings `AboutScreen`, `DeveloperScreen`) → core `domain` (interface only; its implementation stays in shell and is bound in Koin)
- `di.kmpModule` used by `repository/BackgroundWorkHandlerImpl.kt` → read what it needs from that module and inject the dependency instead of referencing `kmpModule`
- `tabs.tabShortcutCaps` used by `shortcuts/ShortcutsDialog.kt` → core `utils`

- [ ] **Step 1: Write `KoinGraphTest`.** Test `kmp_modules_verify`: for the module list `DesktopUi.kt` passes to Koin (excluding app-supplied modules), call `module.verify(extraTypes = …)` from `org.koin.test.verify`. `extraTypes` holds only what apps supply (`GenericInfo`/`KmpGenericInfo` and whatever the first run reports as app-provided). Put it in core `jvmTest` first (`kmpuiviews/src/jvmTest/kotlin/com/programmersbox/kmpuiviews/di/KoinGraphTest.kt`).
- [ ] **Step 2: Run it before moving anything.** `./gradlew :kmpuiviews:jvmTest --tests "*KoinGraphTest"`. Expected: PASS. If it fails on today's code, add each reported missing type that an app legitimately supplies to `extraTypes`. For anything else, list it in the task report and stop for the user. Don't fix the app's DI in this plan.
- [ ] **Step 3: Scan.** `python3 scripts/dev/package_imports.py kmpuiviews tabs,navigation,di,debug,history,recent,all,bookmarks,about,urlopener,webview --skip-dir kmpuiviews/shell`. Apply the cut rules until `TOTAL 0`. Root files are not covered by the script; the compiler finds those (Cut rules 5).
- [ ] **Step 4: Move.** Shell deps: copy what the compiler asks for (Cut rules 6). Shell keeps core's `deviceMain`/`httpMain`/`usesJvmMain`/`skikoMain` declarations only for source sets that received files. Move `KoinGraphTest` along with `di`.
- [ ] **Step 5: Run V.** Expected: PASS, test count = baseline + 1.
- [ ] **Step 6: Commit** `refactor(kmpuiviews): move app shell (tabs, nav graph, DI) into :kmpuiviews:shell`.

### Tasks 3–12: Extract features

All feature tasks use the same steps. Each row of the table below is one task, executed in this order (fewest cuts first; settings last because others import it most):

| Task | Module | Packages | Known cuts (2026-12-07 scan) | Special |
|---|---|---|---|---|
| 3 | translation | translation, dictionary | none into it. Out of it (fixed in Task 12, nothing to do now): `SmallChip`, `SectionLabel`, `formatModelSize`, `groupShape`, `ConfirmActions` from `settings.translationmodels` | jvmMain has Ollama/Custom (1.65k): copy `desktopLibs.litertlm.jvm`, `language.detector` if needed. `settings.translationmodels` stays in settings |
| 4 | screensaver | screensaver | none | Android-only content (1.36k androidMain). Move `ScreensaverService` manifest entry to `feature/screensaver/src/androidMain/AndroidManifest.xml` with its FQN |
| 5 | onboarding | onboarding | `OnboardingAppConfig`, `OnboardingScope` used by `utils/ComposeSettingsDsl.kt` → core `utils` | |
| 6 | favorite | favorite | `groupFavorites`, `moods` used by `settings/MoodStatisticsProvider.kt` → core `domain` | |
| 7 | details | details, notes | `ChapterSwipeBackground` (used by settings) → core `presentation.components`; `moodLabel`, `customMoodOutline` (used by favorite, now a module) → core `presentation.components`; favorite's 2 other `details` imports → NavKey or core | |
| 8 | dailyoverview | dailyoverview, aitext | `aiHelperSettingsRoute` (settings) → core `navactions`; `DailyOverviewSharedKey`, `dailyOverviewBoundsTransform` (quickactions) → core `motion` | `otaku.showcase=true` |
| 9 | notifications | notifications, updatecheck | `NotificationScreenInterface` (repository, workers) → core `domain`; `UpdateCheckReportSharer` (settings) → core `domain` | |
| 10 | globalsearch | globalsearch | `SearchLanguages`, `SearchLanguageGroup`, `SearchLanguagesSheet` (settings) → types to core `domain`, sheet to core `presentation.components` | |
| 11 | quickactions | quickactions, shortcuts | `QuickActionsBolt` (settings) → core `presentation.components`; shell imports are fine (shell depends on features) | `otaku.showcase=true`; manifest check (Review Focus) |
| 12 | settings | settings | ~38 imports on 2026-12-07, plus whatever features extracted in Tasks 3–11 still import from settings (onboarding: `MoreSettingsViewModel`, `ExpressivenessSetting`, `ColorBlindTypeSettings`; translation: the 5 `translationmodels` composables; `ScreensaverTypeSettings` used by core `GenericInfo.android.kt`). Known: `workerinfo.*` models (`WorkerProgress`, `WorkerDisplay`, `WorkSnapshot`, `RunEvent`, `WorkRunTransitions`, `workerKeyOf`, `toWorkerInfoModel`, `WorkerInfoModel`, `WorkerDisplayRegistry`, `WorkerState`, `WorkerIcon`) → core `workers` (the `WorkerInfoScreen` stays); `SettingsScaffold` + `settings/utils` pref rows + `general` rows used by other modules → core `presentation.components.settings`; small shared composables (`translationmodels` bits, `general` rows) → core `presentation.components.settings`; setting types (`ScreensaverTypeSettings`) → core `domain`; a ViewModel another feature uses (`MoreSettingsViewModel`) → the importer reads the core repository/datastore the VM wraps; `ExtensionShareHandler` (di) is fine (shell) | `otaku.showcase=true`. Largest move (26k lines) |

**Files (per task):**
- Create: `kmpuiviews/feature/<x>/build.gradle.kts` (and `gradle.properties` with `otaku.showcase=true` where the table says)
- Move: the packages listed, every source set, main and tests → `kmpuiviews/feature/<x>/src/<sourceSet>/kotlin/...`
- Modify: `settings.gradle.kts` (`include(":kmpuiviews:feature:<x>")`), `kmpuiviews/shell/build.gradle.kts` (`api(projects.kmpuiviews.feature.<x>)`)

**Interfaces:**
- Consumes: `otaku-kmpui-module` (Task 1), shell (Task 2).
- Produces: `:kmpuiviews:feature:<x>`; its Koin module is still declared in shell's `di` and keeps working because shell `api`-depends on the feature.

- [ ] **Step 1: Scan.** `python3 scripts/dev/package_imports.py kmpuiviews <packages> --skip-dir kmpuiviews/shell`. Apply the cut rules until `TOTAL 0`. Also scan the reverse: the moving packages must not import any package of an *already-extracted* feature. Fix those with the same rules.
- [ ] **Step 2: Move with `git mv`, write the build file, include the module, add it to shell.**
- [ ] **Step 3: Compile the module alone.** `./gradlew :kmpuiviews:feature:<x>:compileKotlinJvm :kmpuiviews:feature:<x>:compileAndroidMain`. Fix with the cut rules until PASS.
- [ ] **Step 4: If the module sets `otaku.showcase=true`:** check `kmpuiviews/feature/<x>/build/generated/ksp/jvm/jvmMain` contains a generated registry file.
- [ ] **Step 5: Run V.** Expected: PASS, test count = baseline + 1.
- [ ] **Step 6: Commit** `refactor(kmpuiviews): extract :kmpuiviews:feature:<x>`.

### Task 13: Extract the design system

**Files:**
- Create: `kmpuiviews/designsystem/build.gradle.kts`, `kmpuiviews/designsystem/gradle.properties` (`otaku.showcase=true`)
- Move: `presentation.components` (incl. `components.settings`), `presentation.tips` → `kmpuiviews/designsystem/src/...`
- Modify: every `kmpuiviews/feature/*/build.gradle.kts` and shell: `api(projects.kmpuiviews.designsystem)`; `settings.gradle.kts`

- [ ] **Step 1: Scan.** `python3 scripts/dev/package_imports.py kmpuiviews/src components,tips`. Only core can still import them. Apply cut rules until `TOTAL 0`; on 2026-12-07 these were `utils → components` (1) and `repository → components`, plus `components → settings, tabs` (3, already resolved by Tasks 2 and 12).
- [ ] **Step 2: Move, build file, wire the dependents.**
- [ ] **Step 3: Check the showcase registry is generated for designsystem.** Same check as feature Step 4.
- [ ] **Step 4: Run V.** Expected: PASS, test count = baseline + 1.
- [ ] **Step 5: Commit** `refactor(kmpuiviews): extract :kmpuiviews:designsystem`.

### Task 14: CI graph, docs, iOS, re-measure

**Files:**
- Modify: `ci/module-graph.json` (regenerated), `CLAUDE.md` (module table + where new code goes), `docs/CI.md` only if it names `:kmpuiviews` test tasks

- [ ] **Step 1: Regenerate the CI graph.** `CI=true ./gradlew ciModuleGraph`, then `CI=true ./gradlew ciModuleGraph --check`. Expected: second command PASS.
- [ ] **Step 2: Check scoped CI picks per-feature tests.** Create a throwaway commit that touches one file in `kmpuiviews/feature/favorite/`, then run `python3 scripts/ci/affected_targets.py --base HEAD~1 --explain`. Expected: test tasks include `:kmpuiviews:feature:favorite:jvmTest` and `:kmpuiviews:shell:jvmTest`, and don't include `:kmpuiviews:feature:settings:jvmTest`. Drop the throwaway commit with `git reset --hard HEAD~1`, after checking `git status` shows nothing else uncommitted.
- [ ] **Step 3: iOS metadata.** `./gradlew -Potaku.includeIos=true compileKotlinIosSimulatorArm64 --continue`, limited to the kmpuiviews modules (`:kmpuiviews:…`). Expected: PASS. If it fails, build the same command on `develop` in a separate worktree. A failure that exists there too gets reported, not fixed.
- [ ] **Step 4: Manifest check.** After `:mangaworld:assembleNoFirebaseDebug`, grep the merged manifest for `BootReceived`, `DeleteNotificationReceiver`, `DownloadNewChaptersReceiver`, `SwipeAwayReceiver`, `PackageInstallReceiver`, `NotificationWidgetReceiver`, `ScreensaverService`, `SystemForegroundService`. Expected: all 8 present.
- [ ] **Step 5: CLAUDE.md.** In the module table, replace the `kmpuiviews` row with rows for core, designsystem, `feature:*`, shell and testing (one line each). Add a short "Where new code goes" list under it: new screen → a `feature:*` module (new module if it's a new area over ~1k lines); shared composable → `designsystem`; models, repositories, workers, expect/actual → core (`:kmpuiviews`); nav graph, DI wiring, tabs → shell; test fakes → `:kmpuiviews:testing`. Note that features never depend on each other or on shell, and that apps depend on `:kmpuiviews:shell`.
- [ ] **Step 6: Re-measure.** Run the baseline probe from memory `project_kmpuiviews_module_split.md`, adapted to the new path `kmpuiviews/feature/settings/src/commonMain/kotlin/com/programmersbox/kmpuiviews/presentation/settings/SettingScreen.kt`. Measure with `-Pkotlin.build.report.output=file`: the private-line edit, the public-function edit, and `:kmpuiviews:feature:settings:jvmTest --rerun`. Record before/after in the task report (baseline: `compileKotlinJvm` 18–25 s + `compileAndroidMain` ~22 s, 100,460 lines analyzed; `jvmTest` 40.6 s). Revert the probe edits.
- [ ] **Step 7: Run V.** Expected: PASS.
- [ ] **Step 8: Commit** `docs: document kmpuiviews module layout; regenerate CI module graph`.
