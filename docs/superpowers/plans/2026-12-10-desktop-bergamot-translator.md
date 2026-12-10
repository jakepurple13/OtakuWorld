# Desktop Bergamot Offline Translator Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Ship Mozilla's Bergamot (`translator-cli` + Firefox models) as the default, built-in offline translation engine for the MangaWorld and AnimeWorld desktop apps on macOS arm64/x64, Linux x64 and Windows x64.

**Architecture:** A CI workflow builds `translator-cli` per OS and publishes it as a `bergamot-cli-<version>` pre-release. The app pins each build's URL, sha256 and size. On first use it downloads the program and the Firefox model files for each direction it needs, pivoting through English. One process runs per call. The November 2026 code is restored from git history (`7928f22e1^`) into `:kmpuiviews:feature:translation` `jvmMain`, with the model store simplified so that one direction is one unit. Page translation shows the downloads in its setup sheet and as the language-pack step in the four-step chip.

**Tech Stack:** Kotlin/JVM, Compose Multiplatform, Koin, Ktor (model downloads), `java.net.http` (CLI download), DataStore preferences, GitHub Actions + `gh` CLI, CMake (MSVC / clang-cl / MinGW-w64 on Windows).

**Spec:** `docs/superpowers/specs/2026-12-10-desktop-bergamot-translator-design.md`

**Execution notes**
- This plan runs subagent-driven. Each task's implementer sees only that task, this header, and the Interfaces blocks.
- **Branch:** create it in a new worktree, so the agent working in `lemon-mtl` is not disturbed. Never switch branches in the `lemon-mtl` worktree.
  ```bash
  git -C /Users/jacobrein/StudioProjects/OtakuWorld/.claude/worktrees/lemon-mtl worktree add /Users/jacobrein/StudioProjects/OtakuWorld/.claude/worktrees/bergamot -b worktree-bergamot worktree-lemon-mtl
  cp /Users/jacobrein/StudioProjects/OtakuWorld/.claude/worktrees/lemon-mtl/local.properties /Users/jacobrein/StudioProjects/OtakuWorld/.claude/worktrees/bergamot/
  ```
  All paths below are relative to `/Users/jacobrein/StudioProjects/OtakuWorld/.claude/worktrees/bergamot`.
- **Pushing:** the user approved these:
  - pushing `worktree-bergamot` and `bergamot-cli-*` tags
  - CI creating the pre-releases
  - deleting the test pre-releases and test tags afterwards
  
  Do not open a PR. The PR goes up after the page-translation PR.
- **Task 1 is a hard gate.** If its stop condition triggers, stop the whole plan and report to the user. Do not start Task 2.
- **Task 8 needs follow-up 3.** Follow-up 3 adds the language-pack step to `worktree-lemon-mtl`. Before Task 8, rebase `worktree-bergamot` onto the `worktree-lemon-mtl` commit that contains it.
- Old code is read with `git show 7928f22e1^:<old path>`. Old paths are under `kmpuiviews/src/jvmMain/kotlin/com/programmersbox/kmpuiviews/translation/` and `kmpuiviews/src/jvmTest/...`. New paths are under `kmpuiviews/feature/translation/src/jvm{Main,Test}/kotlin/com/programmersbox/kmpuiviews/translation/`. The package `com.programmersbox.kmpuiviews.translation.bergamot` stays the same.
- Module test command: `./gradlew :kmpuiviews:feature:translation:jvmTest`. JUnit 4 + `kotlin.test`. DataStore-backed tests call `createTestDataStoreHandling()` from `:kmpuiviews:testing`.

## Global Constraints

Copied verbatim from the spec's Constraints and Anti-goals:

- **Source:**
  - `mozilla/translations` at a pinned commit, `inference/` (Bergamot v0.6.0 or later).
  - The CLI is `inference/src/app/translator_cli.cpp`. It reads stdin as one request and writes the translation to stdout.
  - Patches from the spike must stay or be re-checked: zlib `fdopen`, sentencepiece `constexpr`, marian `-Wno-error`, arm64 defines at the root, `CMAKE_POLICY_VERSION_MINIMUM=3.5` as an env var, and `-DUSE_DOXYGEN=OFF`.
- **Builds:**
  - Built in our CI (`.github/workflows/bergamot-cli.yml`, restored).
  - Published as a pre-release tagged `bergamot-cli-<version>`, created with `--prerelease --latest=false`.
  - The app pins a URL, sha256 and size per platform. The pre-release filters (`isToolRelease`, `selectStable`, `selectNightly`) must still ignore these tags.
- **Models:**
  - Index: Firefox Remote Settings `translations-models` (`https://firefox-settings-attachments.cdn.mozilla.net/` + `attachment.location`). Use the highest `version` per pair, and check each file against `attachment.hash`.
  - Each direction has a model, a lex, and either one shared vocab or a src/trg vocab pair.
- **Pairs:** any → any goes through English when there is no direct model, for example ja → es is ja → en, then en → es.
- **Text handling:** keep the `spaceBetweenSentences()` fix for glued sentences after `。`, along with its unit tests.
- **Cancellation:** kill the process on timeout, on cancellation and on any failure.
- **Licences:**
  - The engine is MPL-2.0, with MIT parts; credit it on the licences screen.
  - Check the Firefox models' licence before shipping, and credit it too. If the licence doesn't allow this use, stop and tell the user.
- **Module:** `:kmpuiviews:feature:translation`, `jvmMain`. It is shared by the MangaWorld and AnimeWorld desktop apps. Page translation's `engineReady` check comes from `DesktopTranslationSettings.isEngineConfigured()`, which must count Bergamot.
- **Anti-goals (failure even if it "works"):**
  - Windows ships without the built-in engine, or with a "not available" message.
  - The app downloads models before the user asks to translate.
  - A user's working Ollama or Custom setup is silently switched to Bergamot.
  - The translator program is used without its sha256 checked against a pinned value.
- **Migration rule (Goals):**
  - The stored engine stays as it is when it is Ollama with a model set, or Custom with a server model set.
  - Otherwise Bergamot becomes the engine.
  - The old stored value "Bergamot", which reads as Ollama today, reads as Bergamot again.

## Review Focus

1. **A user with Ollama picked but no engine value ever stored.** Today the default is Ollama, so `translationEngine` may be absent while `translationOllamaModel` is set. That user must stay on Ollama after the default changes to Bergamot. Test: Task 5, `absent engine with an ollama model stays Ollama`.
2. **The pinned sha256 changes while an older program is installed.** The app must download the new build and never run the old one. Test: Task 3, `a new pinned sha replaces the installed program`.
3. **First use while offline.** With no cached index, page translation shows a retryable Failed with a reason, not a hang and not a non-retryable error. With a cached index, the step works off the cache. Test: Task 4, `offline with no cache throws a retryable reason`; Task 8, `pack step failure is retryable Failed`.
4. **A source language with no Firefox model** (for example `tl` → `en`). The user gets a clear, non-retryable message that names the pair and suggests Ollama or Custom. Test: Task 6, `no route is a non-retryable unavailable`.
5. **Windows user folders with spaces or non-ASCII characters** (`C:\Users\Jürgen Müller\...`). Marian must open the model files through the YAML config. Test: Task 1's CI smoke test runs from a folder named `models dir ü`; Task 3, `config escapes backslashes and quotes`.

---

### Task 1: Windows build gate (restore the CLI workflow, prove windows-x64)

**Files:**
- Create: `.github/workflows/bergamot-cli.yml` (restore from `git show 7928f22e1^:.github/workflows/bergamot-cli.yml`)
- Create: `scripts/ci/bergamot_smoke.py`

**Interfaces:**
- Consumes: nothing.
- Produces:
  - a workflow that, on a pushed `bergamot-cli-*` tag, builds `translator-cli-<key>[.exe]` for keys `macos-arm64`, `macos-x64`, `linux-x64` and `windows-x64`
  - a smoke test of each binary against ja→en
  - a pre-release with the binaries plus `SHA256SUMS`
  - the toolchain that worked on Windows, recorded in the workflow header comment

- [ ] **Step 1: Restore the workflow as it was.** Write the old file back unchanged, then update the header comment: Windows status is "in progress".

- [ ] **Step 2: Write `scripts/ci/bergamot_smoke.py`.** Usage: `python3 -I scripts/ci/bergamot_smoke.py <path-to-translator-cli>`. Standard library only. Behaviour:
  - Fetch `https://firefox.settings.services.mozilla.com/v1/buckets/main/collections/translations-models/records`.
  - Keep `fromLang == "ja" && toLang == "en"` records whose `filter_expression` contains neither `env.appinfo.OS == 'Android'` nor `env.channel ==`, with major version ≤ 2. Take the highest version, compared numerically part by part.
  - Download each attachment from `https://firefox-settings-attachments.cdn.mozilla.net/` + `attachment.location` into a new temp folder named `models dir ü`. Fail if any sha256 differs from `attachment.hash`.
  - Write a config with the same keys and values as the old `bergamotConfigYaml` (`git show 7928f22e1^:kmpuiviews/src/jvmMain/kotlin/com/programmersbox/kmpuiviews/translation/bergamot/BergamotRuntime.kt`). Write paths with `\` escaped and in double quotes. Use the same file twice when there is one `vocab`.
  - Run `[cli, "--model-config-paths", cfg, "--cpu-threads", "2"]` with stdin `彼は静かに剣を抜いた。` encoded as UTF-8, and a 120 s timeout.
  - Exit non-zero unless the exit code is 0 and `"sword" in stdout.lower()`. Print the output and the elapsed ms.
  - On Windows, also run `dumpbin /dependents <cli>` and fail if any DLL name matches `(?i)^(vcruntime|msvcp|vcomp|libstdc\+\+|libgcc|libwinpthread|libgomp)`. Users' PCs may lack those DLLs; UCRT `api-ms-win-crt-*` is fine.

- [ ] **Step 3: Run the smoke script locally against a fresh macOS arm64 build** to prove the script works. Build as the spike notes describe: `-j16`, about 35 s after the ~3 min configure. Use a scratch dir under the session scratchpad.
  Expected: `He pulled out his sword quietly.` and exit 0.

- [ ] **Step 4: Wire the smoke test into the workflow.**
  - Add a `Smoke test` step after `Package` in the build job: `python3 -I scripts/ci/bergamot_smoke.py out/translator-cli-${{ matrix.key }}${{ runner.os == 'Windows' && '.exe' || '' }}`.
  - The script lives in this repo, so add an `actions/checkout@v7` of this repo with `path: otaku` before it, and call `otaku/scripts/ci/...`.
  - On the Windows leg, add `ilammy/msvc-dev-cmd@v1` (arch `x64`) before Configure, so that `dumpbin` exists and MSVC is on PATH.
  - Set `-DCMAKE_MSVC_RUNTIME_LIBRARY=MultiThreaded -DCMAKE_POLICY_DEFAULT_CMP0091=NEW` on the Windows leg, for a static CRT.

- [ ] **Step 5: Commit and push the branch.**
  ```bash
  git add .github/workflows/bergamot-cli.yml scripts/ci/bergamot_smoke.py
  git commit -m "ci(bergamot): restore translator-cli workflow with ja-en smoke test"
  git push -u origin worktree-bergamot
  ```

- [ ] **Step 6: Trigger CI with a test tag.** Test tags are `bergamot-cli-test1`, `bergamot-cli-test2`, and so on. They match the workflow's `^bergamot-cli-[0-9A-Za-z.]+$`. Use a new tag for every attempt.
  ```bash
  git tag bergamot-cli-test1 && git push origin bergamot-cli-test1
  RUN=$(gh run list --workflow bergamot-cli.yml --branch bergamot-cli-test1 --limit 1 --json databaseId -q '.[0].databaseId')
  gh run watch "$RUN" --exit-status
  ```
  If `RUN` is empty, wait for the run to register (`gh run list --workflow bergamot-cli.yml --limit 3`), then retry. On failure, run `gh run view "$RUN" --log-failed | tail -300`.

- [ ] **Step 7: Make windows-x64 compile, link and pass the smoke test.** Try the toolchains in this order. Allow up to 6 CI attempts per toolchain, each with a fixing commit, a push, and a new test tag.
  1. **MSVC** (current leg, Visual Studio generator).
  2. **clang-cl:** add `-G Ninja -DCMAKE_C_COMPILER=clang-cl -DCMAKE_CXX_COMPILER=clang-cl` after `ilammy/msvc-dev-cmd`.
  3. **MinGW-w64:**
     - set up with `msys2/setup-msys2@v2` (`msystem: UCRT64`, install `mingw-w64-ucrt-x86_64-toolchain mingw-w64-ucrt-x86_64-cmake mingw-w64-ucrt-x86_64-ninja`)
     - run with `shell: msys2 {0}`
     - add `-G Ninja -DCMAKE_EXE_LINKER_FLAGS=-static`
  
  Source fixes go in the `Patch sources` step as `sed` lines, each with a comment naming the error it fixes, like the existing ones. The non-Windows legs must stay green.

- [ ] **Step 8: Verify the artifacts of the passing run.**
  ```bash
  gh release view bergamot-cli-testN --json isPrerelease,isLatest,assets -q '{pre: .isPrerelease, assets: [.assets[].name]}'
  gh release download bergamot-cli-testN -p SHA256SUMS -D <scratchpad>/testN
  ```
  Expected:
  - `pre: true`
  - assets include `translator-cli-windows-x64.exe` and `SHA256SUMS`
  - the run log's Windows `Smoke test` step printed an English sentence containing "sword"
  - `gh release list --exclude-drafts --limit 5` does not show `bergamot-cli-testN` as Latest

- [ ] **Step 9: GATE.** If no toolchain produced a windows-x64 binary that passed Step 8 after its attempts:
  - **STOP the plan.** Do not start Task 2.
  - Report to the user, for each toolchain: the last failing step, the shortest decisive error line, and the run URL.
  - Delete the test pre-releases as in Task 2 Step 6.
  
  If it passed:
  - record the toolchain in the workflow header comment: "Windows: <toolchain>, static CRT; smoke-tested ja→en on windows-latest"
  - commit `ci(bergamot): windows-x64 builds with <toolchain>`
  - push

---

### Task 2: Smaller Linux build, final pre-release, tool-release filter

**Files:**
- Modify: `.github/workflows/bergamot-cli.yml` (linux-x64 matrix entry)
- Modify: `kmpuiviews/src/commonMain/kotlin/com/programmersbox/kmpuiviews/repository/PrereleaseRepository.kt` (restore `tagName` + `isToolRelease` + `filterNot`; see `git show 7928f22e1 -- '*PrereleaseRepository.kt'`)
- Test: `kmpuiviews/src/jvmTest/kotlin/com/programmersbox/kmpuiviews/updates/ReleaseSelectionTest.kt`
- Test: `kmpuiviews/src/jvmTest/kotlin/com/programmersbox/kmpuiviews/repository/GitHubPrereleaseTest.kt` (create)

**Interfaces:**
- Consumes: the Task 1 workflow.
- Produces:
  - the pre-release `bergamot-cli-0.2.0`, with 4 binaries and `SHA256SUMS`
  - `GitHubPrerelease.isToolRelease: Boolean`
  - `PrereleaseRepository.getReleases()` drops tool releases
  - the final URLs, sha256 values and byte sizes, written in the commit message of Step 7 for Task 3 to pin

- [ ] **Step 1: Write the failing tests.**
  - `GitHubPrereleaseTest`, test `bergamot-cli tags are tool releases`: `assertTrue(release(tag = "bergamot-cli-0.2.0").isToolRelease)` and `assertFalse(release(tag = "nightly_2026_12_10").isToolRelease)`.
  - `ReleaseSelectionTest`, test `bergamot-cli pre-releases are never picked`: a list holding `bergamot-cli-0.2.0` (prerelease, newest) plus a `v32.1.2` and a `nightly_…` asserts that `selectStable` returns `v32.1.2` and `selectNightly` returns the nightly.

- [ ] **Step 2: Run the tests.** Run `./gradlew :kmpuiviews:jvmTest --tests "*GitHubPrereleaseTest" --tests "*ReleaseSelectionTest"`.
  Expected: `GitHubPrereleaseTest` fails to compile (`isToolRelease` is missing). `ReleaseSelectionTest` may already pass; keep it as a guard.

- [ ] **Step 3: Restore `tagName` (`@SerialName("tag_name")`, default `""`), `isToolRelease`, and `.filterNot { it.isToolRelease }`.** Use the removed lines exactly.

- [ ] **Step 4: Run the same command.** Expected: PASS.

- [ ] **Step 5: Shrink Linux.**
  - Change the linux-x64 entry to `extra: '-DUSE_RUY=ON -DUSE_RUY_SGEMM=ON'`.
  - Drop the `Install BLAS (Linux)` step.
  - Keep `static: 'ON'`.
  - Push and tag the next `bergamot-cli-testN`.
  - Watch the run as in Task 1 Step 6.
  
  - Before tagging, commit and push the workflow change: `git add .github/workflows/bergamot-cli.yml`, then `git commit -m "ci(bergamot): try ruy sgemm on linux"`, then `git push`.
  
  Keep ruy only if the linux smoke test passes and the binary is smaller than 38 MB. Otherwise restore OpenBLAS, note "ruy SGEMM tried: <result>" in the header comment, and commit and push that.

- [ ] **Step 6: Clean up all test pre-releases and tags.**
  ```bash
  for t in $(gh release list --limit 100 --json tagName -q '.[].tagName | select(startswith("bergamot-cli-test"))'); do gh release delete "$t" --yes --cleanup-tag; done
  git tag -l 'bergamot-cli-test*' | xargs -r git tag -d
  git ls-remote --tags origin 'bergamot-cli-test*'
  ```
  Expected: the last command prints nothing. Leave `bergamot-cli-0.1.*`, if present, alone; they are not this plan's test releases. Mention them in the final report.

- [ ] **Step 7: Publish the final release and commit.**
  ```bash
  git add kmpuiviews/src
  git commit -m "fix(updates): drop bergamot-cli tool releases from the pre-release list"
  git push
  git tag bergamot-cli-0.2.0 && git push origin bergamot-cli-0.2.0
  RUN=$(gh run list --workflow bergamot-cli.yml --branch bergamot-cli-0.2.0 --limit 1 --json databaseId -q '.[0].databaseId')
  gh run watch "$RUN" --exit-status
  gh release view bergamot-cli-0.2.0 --json isPrerelease,assets -q '.isPrerelease, (.assets[] | "\(.name) \(.size)")'
  gh release download bergamot-cli-0.2.0 -p SHA256SUMS -D <scratchpad>/final && cat <scratchpad>/final/SHA256SUMS
  ```
  Expected:
  - `true`
  - 4 `translator-cli-*` assets and `SHA256SUMS`
  - every leg's smoke test green
  
  Then run `git commit --allow-empty`. The message lists, per key, the URL, the sha256 and the size in bytes, and ends with the attribution line. Push it.

---

### Task 3: Bergamot runtime (pinned program, install, one process per call)

**Files:**
- Create: `kmpuiviews/feature/translation/src/jvmMain/kotlin/com/programmersbox/kmpuiviews/translation/bergamot/BergamotRuntime.kt` (base: old `bergamot/BergamotRuntime.kt`)
- Test: `kmpuiviews/feature/translation/src/jvmTest/kotlin/com/programmersbox/kmpuiviews/translation/bergamot/BergamotRuntimeTest.kt` (base: old test)
- Test: `.../bergamot/BergamotCliRuntimeSmokeTest.kt` (base: old test, env-gated)

**Interfaces:**
- Consumes: the Task 2 commit's URLs, sha256 values and sizes.
- Produces:
  ```kotlin
  interface BergamotRuntime {
      val isSupported: Boolean                       // a pinned build exists for this OS, or BERGAMOT_CLI is set
      val programBytes: Long?                        // pinned download size; null when unsupported
      suspend fun isInstalled(): Boolean             // installed binary's recorded sha == pinned sha (or override set)
      suspend fun install(onBytes: (done: Long, total: Long) -> Unit)  // no-op if installed
      suspend fun uninstall()                        // deletes binary, sha marker and configs/
      suspend fun translate(text: String, model: BergamotModelFiles): String
  }
  data class BergamotModelFiles(val model: File, val lex: File?, val srcVocab: File, val trgVocab: File)
  data class BergamotCliAsset(val url: String, val sha256: String, val bytes: Long)
  val pinnedBergamotCliAssets: Map<String, BergamotCliAsset>   // keys: macos-arm64, macos-x64, linux-x64, windows-x64
  fun bergamotPlatformKey(osName: String = ..., arch: String = ...): String?
  fun spaceBetweenSentences(text: String): String
  internal fun bergamotConfigYaml(model: BergamotModelFiles): String
  class BergamotCliRuntime(installRoot: File, cliOverride: File? = env BERGAMOT_CLI, platformKey: String? = bergamotPlatformKey(),
      asset: BergamotCliAsset? = platformKey?.let(pinnedBergamotCliAssets::get), threads: Int = cores.coerceIn(1, 4),
      timeoutSeconds: Long = BERGAMOT_CALL_TIMEOUT_SECONDS) : BergamotRuntime
  const val BERGAMOT_CALL_TIMEOUT_SECONDS = 30L
  ```
  These change from the old code:
  - `unavailableReason()` and `sizeLabel` are gone. Callers format sizes themselves.
  - `install` reports bytes.
  - `isInstalled`, `uninstall` and `programBytes` are new.
  - The `<installRoot>/translator-cli[.exe].sha256` marker holds the sha256 of the installed binary.

- [ ] **Step 1: Write the failing tests.** Port the old `BergamotRuntimeTest` cases with these changes:
  - `platform keys`: unchanged.
  - `pinned builds cover every platform`: `assertEquals(setOf("macos-arm64", "macos-x64", "linux-x64", "windows-x64"), pinnedBergamotCliAssets.keys)`. Every URL starts with `https://github.com/jakepurple13/OtakuWorld/releases/download/bergamot-cli-0.2.0/`. Every sha256 is 64 lowercase hex chars.
  - `config lists the model files and Firefox options`: unchanged.
  - `config escapes backslashes and quotes`: model at `File("C:\\Users\\Jürgen Müller\\m\"x.bin")` gives a `models:` line with `\\` and `\"` escaped.
  - Both `spaceBetweenSentences` cases: unchanged.
  - New, using a local `HttpServer` (`com.sun.net.httpserver`) that serves fixed bytes, with `asset = BergamotCliAsset(url, sha, size)`:
    - `install verifies sha and records it`: after install, `isInstalled()` is true and the marker equals the sha.
    - `sha mismatch installs nothing`: `assertFailsWith<IOException>`. Afterwards no binary and no `.part` file exist, and `isInstalled()` is false.
    - `a new pinned sha replaces the installed program`: install with asset A. Build a new runtime on the same root with asset B. `isInstalled()` is false. After `install`, the binary bytes are B's.
    - `uninstall removes binary, marker and configs`.
    - `translate kills the process on timeout`: `cliOverride` is a shell script that sleeps 30 s (skip on Windows with `Assume`), `timeoutSeconds = 1`. Expect an `IOException("Translation timed out")` within 5 s.
    - `translate kills the process on cancellation`: same script. Cancel the calling job after 200 ms. The process is gone (`ProcessHandle` children of this JVM do not include it) within 2 s.

- [ ] **Step 2: Run the tests.** Run `./gradlew :kmpuiviews:feature:translation:jvmTest --tests "*BergamotRuntimeTest"`. Expected: compile failure, because `bergamot` is missing.

- [ ] **Step 3: Implement `BergamotRuntime.kt`** from the old file, with the changes in the Interfaces block. Notes:
  - Pin the four assets from Task 2's commit message.
  - The binary counts as installed only when the marker matches `asset.sha256`. With `cliOverride` set, it counts as installed when the override is executable.
  - `install`:
    - deletes a binary whose marker doesn't match
    - downloads to `.part` and checks the sha256
    - renames the file into place, then writes the marker last
  - Drop `bergamotUnsupportedReason`. Unsupported platforms are only `windows-arm64`, `linux-arm64` and unknown; Task 6 owns that message.

- [ ] **Step 4: Run the same command.** Expected: PASS.

- [ ] **Step 5: Port the env-gated smoke test.**
  - Gate: `Assume.assumeTrue(System.getenv("BERGAMOT_INSTALL_SMOKE") == "1")`.
  - It installs the pinned build for this Mac into a temp root and translates `彼は静かに剣を抜いた。` with the ja-en files from the folder in env `BERGAMOT_MODEL_DIR` (`model*.bin`, `lex*.bin`, `vocab*.spm`).
  - Run `BERGAMOT_INSTALL_SMOKE=1 BERGAMOT_MODEL_DIR=<dir from Task 1 Step 3> ./gradlew :kmpuiviews:feature:translation:jvmTest --tests "*BergamotCliRuntimeSmokeTest"`.
  - Expected: PASS, and the output contains "sword".

- [ ] **Step 6: Commit.** Message: `feat(desktop-translation): bergamot runtime with pinned 4-platform builds`.

---

### Task 4: Model index and direction store with English pivot

**Files:**
- Create: `.../translation/LanguagePair.kt` (restore old `LanguagePair.kt` verbatim: `LanguagePair`, `planChain`)
- Create: `.../translation/bergamot/BergamotIndex.kt` (restore old file; it already has `installBergamotTimeouts`, `BergamotFile`, `BergamotPair`, the desktop-release filter and `SUPPORTED_MAJOR = 2`)
- Create: `.../translation/bergamot/BergamotModelStore.kt` (rewrite, simplified from the old file)
- Test: `.../bergamot/BergamotIndexTest.kt`, `.../bergamot/BergamotModelStoreTest.kt`, `.../bergamot/BergamotFakes.kt` (port old `FakeServer`, `FakeFile`, `fakePair`, `recordsJson`, `sha256Hex`)
- Test resource: `kmpuiviews/feature/translation/src/jvmTest/resources/bergamot/records.json` (restore old file)

**Interfaces:**
- Consumes: `BergamotModelFiles` (Task 3).
- Produces:
  ```kotlin
  class BergamotModelStore(index: BergamotIndex, dir: File, client: HttpClient) {
      val installed: StateFlow<List<BergamotPair>>          // read from disk lazily on first access
      val installedBytes: StateFlow<Long>
      /** Directions for source→target, installed first, else index (fetched once, then cached). Null = no route. */
      suspend fun route(source: String, target: String): List<BergamotPair>?
      /** Directions of route() not on disk. Empty when all present. Null = no route. */
      suspend fun missing(source: String, target: String): List<BergamotPair>?
      /** Fetch every file, check sha256, manifest last. Per-direction mutex: concurrent calls fetch once. */
      suspend fun install(pair: BergamotPair, onBytes: (Long) -> Unit)
      suspend fun delete(pairKey: String)                    // cancels/awaits an in-flight install of it first
      fun filesFor(source: String, target: String): List<BergamotModelFiles>?   // installed only
      suspend fun targets(): List<String>                    // every code reachable as a target via planChain over index ∪ installed
  }
  class BergamotIndexUnavailable(message: String) : IOException(message)   // offline, no cache
  ```
  Layout under `dir`:
  - `<dir>/index.json` is the cached index.
  - `<dir>/<from>-<to>/` holds that direction's files, named `<type>-<sha16>.{bin|spm}`, plus `pair.json`, which is written last.
  - Compared with the old store, these are gone: rows, `downloaded.json`, `setTarget` and the progress/failure maps. One direction is one unit.

- [ ] **Step 1: Write the failing tests.**
  - Port the 4 `planChain` cases and 3 index cases from the old `BergamotIndexTest` unchanged.
  - Store tests, using `FakeServer`:
    - `route prefers direct`: with ja-en, ja-es and en-es in the index, `route("ja","es")!!.map { it.key } == listOf("ja-es")`.
    - `route pivots via en`: with only ja-en and en-es, the route is `listOf("ja-en","en-es")`.
    - `missing lists only absent directions`: after `install(ja-en)`, `missing("ja","es")` gives `["en-es"]`.
    - `install checks sha and leaves no part files`: with a corrupted body, `assertFailsWith<IOException>`, no `pair.json`, and no `*.part` under `dir`.
    - `install survives a new store`: a new store on the same `dir` has `installed` with the key.
    - `concurrent installs of one direction fetch once`: two `async { install(p) }` give each file URL exactly once in `server.requests`.
    - `delete during install cancels it and leaves nothing`: gate the model file, start the install, `delete("ja-en")`. The `ja-en` dir does not exist, and `installed` is empty.
    - `offline with no cache throws a retryable reason`: the index fails and there is no cache, so `route` throws `BergamotIndexUnavailable` with the message `"Couldn't load the offline model list. Check your connection and retry."`.
    - `offline with cache uses it`.
    - `filesFor uses shared vocab twice`: with a pair that has one `vocab`, `srcVocab == trgVocab`.
    - `installedBytes sums files once`.

- [ ] **Step 2: Run the tests.** Run `./gradlew :kmpuiviews:feature:translation:jvmTest --tests "*Bergamot*"`. Expected: compile failure.

- [ ] **Step 3: Restore `LanguagePair.kt` and `BergamotIndex.kt`.** Implement `BergamotModelStore`, reusing the old `installPair`, `fetch`, `fileFor`, `modelFiles` and `readDisk` logic. Index pairs load on the first `route`/`targets` call, not in the constructor (anti-goal: no network before the user asks).

- [ ] **Step 4: Run the same command.** Expected: PASS.

- [ ] **Step 5: Commit.** Message: `feat(desktop-translation): bergamot model index and direction store with english pivot`.

---

### Task 5: Engine kind, default and migration

**Files:**
- Modify: `.../translation/TranslationEngine.kt` (`enum class EngineKind { Bergamot, Ollama, Custom }`)
- Modify: `.../translation/DesktopTranslationSettings.kt`
- Modify: `.../translation/DesktopTranslationHandler.kt` (`selectedEngine()` uses `settings.engineKind()`)
- Modify: `.../translation/ui/DesktopTranslationViewModel.kt` (`engineFlow` = `settings.engineKindFlow()`; the default state is `EngineKind.Bergamot`)
- Test: `.../DesktopTranslationSettingsTest.kt`, `.../DesktopTranslationHandlerTest.kt`

**Interfaces:**
- Consumes: nothing from earlier tasks.
- Produces:
  ```kotlin
  class DesktopTranslationSettings(bergamotSupported: () -> Boolean = { bergamotPlatformKey() in pinnedBergamotCliAssets }) {
      val engine: DataStoreHandler<String>            // key "translationEngine", default EngineKind.Bergamot.name
      val engineDefaultMigrated: DataStoreHandler<Boolean>   // key "translationEngineBergamotDefault", default false
      /** Runs the one-time migration (Mutex; no-op after), then parses; unknown values read as Bergamot. */
      suspend fun engineKind(): EngineKind
      fun engineKindFlow(): Flow<EngineKind>          // migration first, then engine.asFlow() parsed, distinctUntilChanged
      suspend fun isEngineConfigured(): Boolean       // Bergamot -> bergamotSupported(); Ollama/Custom unchanged
  }
  ```
  Migration, run once:
  - Read the raw stored engine with a `DataStoreHandlerNullable(stringPreferencesKey("translationEngine"))`. Call it `stored`.
  - `keep = (stored ?: "Ollama") == "Ollama" && ollamaModel.isNotBlank() || stored == "Custom" && customServerModel.isNotBlank()`.
  - Write `engine = if (keep) (stored ?: "Ollama") else "Bergamot"`.
  - Then set `engineDefaultMigrated = true`.

- [ ] **Step 1: Write the failing tests** in `DesktopTranslationSettingsTest`. Replace `unknown stored engine reads as Ollama` with these:
  - `fresh install is Bergamot`: nothing stored, so `engineKind() == Bergamot` and `isEngineConfigured()` is true.
  - `absent engine with an ollama model stays Ollama`: only `ollamaModel = "qwen2.5:7b"` stored gives `Ollama`, and `engine.get() == "Ollama"` is written.
  - `ollama without a model becomes Bergamot`.
  - `custom with a server model stays Custom`.
  - `custom without a server model becomes Bergamot`.
  - `stored Bergamot reads as Bergamot`.
  - `migration runs once`: after the migration, `engine.set("Ollama")` with no model, then `engineKind() == Ollama`. The user's later choice is not reverted.
  - `unsupported platform is not configured`: `DesktopTranslationSettings(bergamotSupported = { false })` with Bergamot gives `isEngineConfigured()` false.
  - Keep the 3 existing Ollama/Custom tests. Each one sets `engineDefaultMigrated` to true first.
  
  In `DesktopTranslationHandlerTest`, add `bergamot engine is selected by default`: a fake engine of kind `Bergamot` is called when nothing is stored.

- [ ] **Step 2: Run the tests.** Run `./gradlew :kmpuiviews:feature:translation:jvmTest --tests "*DesktopTranslationSettingsTest" --tests "*DesktopTranslationHandlerTest"`. Expected: FAIL.

- [ ] **Step 3: Implement the change.** Replace every `runCatching { EngineKind.valueOf(...) }.getOrDefault(EngineKind.Ollama)` in the handler, the settings and the VM with `engineKind()` / `engineKindFlow()`. Update the KDoc that says unknown values read as Ollama. Add a `when` branch for `EngineKind.Bergamot` in the VM's `storageBytes`/`storageLabel`; return `null` / `""` for now, and Task 7 fills them in.

- [ ] **Step 4: Run the whole module.** Run `./gradlew :kmpuiviews:feature:translation:jvmTest`. Expected: PASS, including `DesktopTranslationViewModelTest`. Fix its expectations only where they assumed an Ollama default.

- [ ] **Step 5: Commit.** Message: `feat(desktop-translation): bergamot is the default engine, keep working ollama/custom setups`.

---

### Task 6: Bergamot engine, download planner and DI

**Files:**
- Create: `.../translation/bergamot/BergamotDownloads.kt`
- Create: `.../translation/bergamot/BergamotEngine.kt`
- Modify: `kmpuiviews/shell/src/jvmMain/kotlin/com/programmersbox/kmpuiviews/di/AppModule.jvm.kt` (bindings next to the Ollama/Custom ones)
- Test: `.../bergamot/BergamotEngineTest.kt`, `.../bergamot/BergamotDownloadsTest.kt` (port the old `FakeRuntime`; extend it with `installed` and an `install` counter)

**Interfaces:**
- Consumes: `BergamotRuntime` (Task 3), `BergamotModelStore` and `BergamotIndexUnavailable` (Task 4), `EngineKind.Bergamot` (Task 5).
- Produces:
  ```kotlin
  sealed interface BergamotDownload {
      val bytes: Long
      val label: String                                   // "Translator program", "Japanese → English model"
      data class Program(override val bytes: Long) : BergamotDownload
      data class Direction(val pair: BergamotPair) : BergamotDownload
  }
  /** Thrown when no Firefox model connects source→target; never fixed by retrying. */
  class BergamotNoRoute(source: String, target: String) : TranslationUnavailable(
      "No offline model for <Source> → <Target>. Pick Ollama or Custom in Settings → Translation.")
  class BergamotDownloads(runtime: BergamotRuntime, store: BergamotModelStore) {
      /** Program first (if not installed), then missing directions in route order. Throws BergamotNoRoute / BergamotIndexUnavailable. */
      suspend fun missing(source: String, target: String): List<BergamotDownload>
      suspend fun download(item: BergamotDownload, onBytes: (done: Long, total: Long) -> Unit)
  }
  class BergamotEngine(downloads: BergamotDownloads, store: BergamotModelStore, runtime: BergamotRuntime, notifier: InAppNotifier) : TranslationEngine
  ```
  - `TranslationUnavailable` becomes `open class`.
  - `BergamotEngine.translate` first downloads whatever `missing` returns: the user asked to translate, so this is first use. That covers descriptions and AnimeWorld. While it downloads, it shows `notifier.progress("Downloading offline translator", "<label> · <done> of <total> MB")`, then dismisses it. Next it folds `runtime.translate` over `store.filesFor(...)`. Without a supported runtime it throws `TranslationUnavailable("The offline translator doesn't run on this computer. Pick Ollama or Custom in Settings → Translation.")`.
  - `targets()` returns `store.targets()`, or `emptyList()` when the index is unavailable.
  - Koin (`AppModule.jvm.kt`):
    - `single { BergamotModelStore(BergamotIndex(client, File(dir,"index.json")), dir = File(userData, "translation/bergamot"), client = HttpClient { installBergamotTimeouts() }) }`
    - `single<BergamotRuntime> { BergamotCliRuntime(File(userData, "translation/bergamot-runtime")) }`
    - `singleOf(::BergamotDownloads)`
    - `single<TranslationEngine>(named("bergamot")) { BergamotEngine(get(), get(), get(), get()) }`
    - no index refresh at startup

- [ ] **Step 1: Write the failing tests.**
  - `missing lists program then directions`: runtime not installed, ja→es by pivot. Labels are `["Translator program", "Japanese → English model", "English → Spanish model"]`, and bytes equal the pinned size and the pair sizes.
  - `nothing missing when all installed`: the list is empty.
  - `no route is a non-retryable unavailable`: `tl`→`en` with no model throws `BergamotNoRoute`, and its message contains "Pick Ollama or Custom".
  - `engine downloads on first use then translates through the chain`: the FakeRuntime output for ja→es is `"[[text|model-ja-en]|model-en-es]"`. The program is installed once, and a progress banner opens then closes.
  - `engine does not download when ready`: the second call makes no HTTP requests.
  - `unsupported runtime is unavailable`.

- [ ] **Step 2: Run the tests.** Run `./gradlew :kmpuiviews:feature:translation:jvmTest --tests "*BergamotEngineTest" --tests "*BergamotDownloadsTest"`. Expected: FAIL.

- [ ] **Step 3: Implement both classes and the Koin bindings.** Use `languageName(code)` (`TranslationLanguages.byCode(code)?.englishName ?: code`) for labels. MB is `bytes / 1_000_000` with one decimal.

- [ ] **Step 4: Run the module tests, then check the desktop apps compile and resolve Koin.**
  - `./gradlew :kmpuiviews:feature:translation:jvmTest :kmpuiviews:shell:jvmTest :mangaworld:desktop:compileKotlinJvm :animeworld:desktop:compileKotlinJvm`
  - Expected: PASS. If `:kmpuiviews:shell` has a Koin `verify()`/`checkModules` test, it must pass with the new singles.

- [ ] **Step 5: Commit.** Message: `feat(desktop-translation): bergamot engine downloads on first use`.

---

### Task 7: Settings page: Bergamot card and model management

**Files:**
- Modify: `.../translation/ui/DesktopTranslationViewModel.kt`
- Modify: `.../translation/ui/DesktopTranslationScreen.kt` (`engineInfo`: Bergamot first)
- Modify: `.../translation/ui/EnginePanels.kt` (add `BergamotPanel`; the old removed one is the base for the layout only)
- Modify: `kmpuiviews/shell/src/jvmMain/kotlin/com/programmersbox/kmpuiviews/di/ViewModelModule.jvm.kt` (`store = get(), runtime = get()`)
- Test: `.../ui/DesktopTranslationViewModelTest.kt`

**Interfaces:**
- Consumes: `BergamotModelStore.installed`/`installedBytes`/`delete` (Task 4); `BergamotRuntime.isSupported`/`isInstalled`/`uninstall`/`programBytes` (Task 3).
- Produces (UI state only):
  ```kotlin
  data class BergamotDirectionUi(val key: String, val from: String, val to: String, val bytes: Long)
  // added to DesktopTranslationState:
  val bergamotSupported: Boolean, val programInstalled: Boolean, val programBytes: Long?, val directions: List<BergamotDirectionUi>
  fun bergamotDeleteId(key: String) = "bergamot:$key"; const val BERGAMOT_PROGRAM_ID = "bergamot:program"
  ```
  - Bergamot `storageBytes` is (program bytes if installed) + `installedBytes`. `storageLabel` is "Offline translator and models".
  - `confirmDelete()` routes `bergamot:program` to `runtime.uninstall()` and `bergamot:<key>` to `store.delete(key)`.
  - Engine card:
    - title "Built-in"
    - description "Firefox's offline translator. Downloads once per language pair, then works without internet."
    - tags `["~55 MB per pair", "Fast", "Offline"]`
  - Panel:
    - a program row ("Translator program", size, Delete when installed, otherwise "Downloads on first use")
    - one row per installed direction ("Japanese → English", size, Delete), using `ConfirmableRow`
    - when there are none: the note "Nothing downloaded yet. Models download the first time you translate."
    - when unsupported: the note "The offline translator doesn't run on this computer. Pick Ollama or Custom."

- [ ] **Step 1: Write the failing VM tests.** Use a fake store and runtime built from Task 4's `FakeServer` and Task 6's `FakeRuntime`.
  - `bergamot state lists installed directions with sizes`
  - `deleting a direction removes it`
  - `deleting the program uninstalls it`
  - `storage counts program and models`
  - `opening the page downloads nothing`: no HTTP requests after init (anti-goal).

- [ ] **Step 2: Run the tests.** Run `./gradlew :kmpuiviews:feature:translation:jvmTest --tests "*DesktopTranslationViewModelTest"`. Expected: FAIL.

- [ ] **Step 3: Implement the VM state and actions, the card, and the panel.** Match the visual style of the Ollama and Custom cards and panels. Every lazy item gets `Modifier.animateItem()` (project rule).

- [ ] **Step 4: Run the tests and compile the desktop app.** Run `./gradlew :kmpuiviews:feature:translation:jvmTest :mangaworld:desktop:compileKotlinJvm`. Expected: PASS.

- [ ] **Step 5: Commit.** Message: `feat(desktop-translation): built-in engine card with downloaded pairs and delete`.

---

### Task 8: Page translation: program and model downloads as the pack step

**Prerequisite:** follow-up 3 has landed on `worktree-lemon-mtl`, and `worktree-bergamot` is rebased onto it.

**Files:**
- Modify (reconcile): the follow-up 3 pack interface and `PageStage.DownloadingPack` in `mangaworld/pagetranslate/src/commonMain/...`
- Modify: `mangaworld/shared/src/commonMain/kotlin/com/programmersbox/manga/shared/reader/translate/TranslateChip.kt` (MB label + determinate segment)
- Modify: `mangaworld/shared/src/commonMain/kotlin/com/programmersbox/manga/shared/reader/translate/TranslateSetupSheet.kt` (list translator downloads with sizes)
- Create: `mangaworld/desktop/src/jvmMain/kotlin/com/programmersbox/desktop/BergamotTranslatorPacks.kt`
- Modify: `mangaworld/desktop/src/jvmMain/kotlin/com/programmersbox/desktop/main.kt` (pass the packs into `pageTranslateModule`)
- Test: `mangaworld/pagetranslate/src/jvmTest/.../reader/PageTranslationControllerTest.kt`, `mangaworld/shared/src/jvmTest/.../translate/TranslateChipTest.kt`, `mangaworld/desktop/src/jvmTest/.../BergamotTranslatorPacksTest.kt`

**Interfaces:**
- Consumes:
  - `BergamotDownloads.missing`/`download`, `BergamotDownload.label`/`bytes`, `BergamotNoRoute`, `BergamotIndexUnavailable` (Task 6/4)
  - `DesktopTranslationSettings.engineKind()` (Task 5)
- **Assumed from follow-up 3.** Reconcile this before writing code. Read the actual code (`grep -rn "DownloadingPack\|interface .*Pack" mangaworld/pagetranslate/src`) and adapt it to the target shape below with the smallest change. Keep follow-up 3's Android ML Kit behaviour and tests passing.
  ```kotlin
  // assumed (follow-up 3): commonMain, desktop default = nothing needed
  interface TranslatorPacks {
      suspend fun missing(source: String, target: String): List<String> = emptyList()   // language codes
      suspend fun download(code: String)
  }
  data class DownloadingPack(val language: String) : PageStage
  // + PACK_DOWNLOAD_TIMEOUT = 3.minutes, TRANSLATE_CALL_TIMEOUT = 30.seconds in pipeline/controller
  ```
- Produces (target shape after this task):
  ```kotlin
  data class TranslatorPack(val id: String, val label: String, val bytes: Long?)   // label e.g. "Japanese pack", "Translator program"
  interface TranslatorPacks {
      suspend fun missing(source: String, target: String): List<TranslatorPack> = emptyList()
      suspend fun download(pack: TranslatorPack, onBytes: (done: Long, total: Long?) -> Unit)
  }
  class TranslatorPackUnavailable(message: String, val retryable: Boolean) : Exception(message)
  data class DownloadingPack(val label: String, val doneBytes: Long? = null, val totalBytes: Long? = null) : PageStage
  ```
  - The ML Kit adapter maps `code` to `TranslatorPack(code, "<Language> pack", null)`.
  - The pack timeout applies to **stalls**: 3 minutes without an `onBytes` call. With no byte reports (ML Kit) that is the whole download, as before. Bergamot's 55–110 MB downloads on a slow line therefore don't fail while they are progressing.
  - `BergamotTranslatorPacks(downloads, settings)` returns `emptyList()` unless `settings.engineKind() == Bergamot`.
  - `BergamotNoRoute` maps to `TranslatorPackUnavailable(msg, retryable = false)`. `BergamotIndexUnavailable` and `IOException` map to `retryable = true`. The controller turns them into `PageStage.Failed(message, retryable)`.

- [ ] **Step 1: Write the failing tests.**
  - Controller, `pack bytes flow into DownloadingPack`: a fake pack reports 0, 27 MB, 55 MB. The stages include `DownloadingPack("Japanese → English model", 27_000_000, 55_000_000)`, then `Translating(done = 0, …)`.
  - Controller, `each missing pack is its own step in order`: program, then ja-en, then en-es.
  - Controller, `a progressing pack does not time out`: virtual time, 10 minutes of byte reports every 60 s, then success. No Failed.
  - Controller, `a stalled pack times out`: no bytes for 3 minutes gives the follow-up 3 pack message, `retryable = true`.
  - Controller, `pack step failure is retryable Failed`: an `IOException` from download gives Failed with `retryable = true`.
  - Controller, `no route is non-retryable Failed`: `TranslatorPackUnavailable(msg, false)` gives Failed with that message and `retryable = false`.
  - Chip, `DownloadingPack with bytes shows MB`: `chipMessage(DownloadingPack("Translator program", 3_850_000, 7_700_000), 1, emptyList())` has text `"Downloading Translator program · 3.9 of 7.7 MB"`. Its progress step is the Translate step, with fill 0.5.
  - Chip, `DownloadingPack without bytes is indeterminate`: text `"Downloading Japanese pack"` (keep follow-up 3's wording).
  - `BergamotTranslatorPacksTest`:
    - `empty when engine is not Bergamot`
    - `lists program and directions with bytes`
    - `no route maps to non-retryable`

- [ ] **Step 2: Run the tests.** Run `./gradlew :mangaworld:pagetranslate:jvmTest :mangaworld:shared:jvmTest :mangaworld:desktop:jvmTest`. Expected: FAIL.

- [ ] **Step 3: Implement the change.**
  - Reconcile the interface.
  - Update the stall timeout.
  - In the chip, MB uses the sheet's existing `fileSize(bytes)` helper if it formats as `"7.7 MB"`; otherwise use one decimal MB.
  - In the setup sheet, `SetupNeed.FirstRun` lists `TranslatorPack` rows with sizes under the page models. The controller fills them from `missing(source, target)` when it builds `FirstRun`, through a new field `packs: List<TranslatorPack>` with default `emptyList()`. The sheet's total MB includes them.
  - Downloads still happen in the chip step on the first page, not in the sheet.
  - Desktop `main.kt` passes `BergamotTranslatorPacks(get(), get())` where follow-up 3 accepts a packs provider.

- [ ] **Step 4: Run the tests plus the compile and assemble checks.**
  - `./gradlew :mangaworld:pagetranslate:jvmTest :mangaworld:shared:jvmTest :mangaworld:desktop:jvmTest :mangaworld:desktop:compileKotlinJvm :mangaworld:assembleNoFirebaseDebug`
  - Expected: PASS.
  - If any module dependency changed, run `CI=true ./gradlew ciModuleGraph` and include `ci/module-graph.json`.

- [ ] **Step 5: Commit.** Message: `feat(pagetranslate): offline translator downloads as the pack step with MB progress`.

---

### Task 9: Licences screen credits (with model licence gate)

**Files:**
- Create: `kmpuiviews/src/jvmMain/kotlin/com/programmersbox/kmpuiviews/about/DesktopCredits.kt`
- Modify: `kmpuiviews/src/jvmMain/kotlin/com/programmersbox/kmpuiviews/Platform.jvm.kt:166-169` (`AboutLibraryBuilder.buildLibs()` returns `Libs` built from `desktopCredits`; it returns `null` today, so desktop lists only the screen's hard-coded Backdrop entry)
- Test: `kmpuiviews/src/jvmTest/kotlin/com/programmersbox/kmpuiviews/about/DesktopCreditsTest.kt`

**Interfaces:**
- Consumes: nothing.
- Produces: `val desktopCredits: List<com.mikepenz.aboutlibraries.entity.Library>`. `AboutLibrariesScreen` (`kmpuiviews/shell/.../about/AboutLIbrariesScreen.kt`) already appends its Backdrop entry to `buildLibs()` output, so the screen needs no change.

- [ ] **Step 1: Check the model licence (gate).**
  - Read `https://raw.githubusercontent.com/mozilla/firefox-translations-models/main/LICENSE` and that repo's README licence section.
  - Read the licence statement in `mozilla/translations` for the trained models.
  - Use is allowed if the licence permits downloading the models from Mozilla's CDN and running them in a free, closed-distribution desktop app, with attribution. We do not rehost them.
  - **If it does not allow this, or is unclear, STOP and report to the user** with the licence text and the clause in question. Do not commit credits.
  - Record the licence name and URL for Step 3.

- [ ] **Step 2: Write the failing test** `desktop credits name bergamot and the firefox models`:
  - `desktopCredits.map { it.uniqueId }` contains `"mozilla:bergamot-translator"` and `"mozilla:firefox-translations-models"`.
  - The first entry's licences include `"Mozilla Public License 2.0"` and `"MIT License"`.
  - The second entry's licence equals the Step 1 result.
  
  Run `./gradlew :kmpuiviews:jvmTest --tests "*DesktopCreditsTest"`. Expected: FAIL.

- [ ] **Step 3: Implement `desktopCredits` and `buildLibs()`.** Website and SCM point to `https://github.com/mozilla/translations`, plus the models' repo URL. Run the same command. Expected: PASS.

- [ ] **Step 4: Compile both desktop apps.** Run `./gradlew :mangaworld:desktop:compileKotlinJvm :animeworld:desktop:compileKotlinJvm`. Expected: PASS.

- [ ] **Step 5: Commit.** Message: `docs(about): credit bergamot translator and firefox translation models on desktop`. Push the branch (`git push`). Do not open a PR.

---

**Final check (after Task 9):**
- Run `./gradlew :kmpuiviews:feature:translation:jvmTest :kmpuiviews:jvmTest :mangaworld:pagetranslate:jvmTest :mangaworld:shared:jvmTest`. It must be green.
- `gh release list --limit 20` shows exactly one new `bergamot-cli-0.2.0` pre-release and no `bergamot-cli-test*`.
- Hands-on desktop checks (first translate on a raw page, the settings card, delete) need the user's OK first.
