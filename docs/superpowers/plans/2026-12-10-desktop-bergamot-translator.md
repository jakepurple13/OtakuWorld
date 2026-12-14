# Desktop Bergamot Offline Translator (JNI) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Ship Mozilla's Bergamot as the default, built-in offline translation engine for the MangaWorld and AnimeWorld desktop apps on macOS arm64/x64, Linux x64 and Windows x64. It is a JNI library loaded in-process, plus Firefox's models.

**Architecture:**
- A C++ JNI shim (`native/bergamot-jni/`) is built with Bergamot in one CMake build, per OS, in CI. It is published as a `bergamot-jni-<version>` pre-release.
- The app pins each library's URL, sha256 and size. On first use it downloads the library and the Firefox model files for each direction it needs, pivoting through English. It loads the library once with `System.load`.
- Kotlin calls go through one serialized runtime that keeps at most 2 models loaded.
- The November 2026 index, model-store and settings code is restored from git history (`7928f22e1^`) into `:kmpuiviews:feature:translation` `jvmMain`. Its process runner is replaced by the JNI runtime.
- Page translation's existing language-pack step learns labels and byte progress, so the library and models download as chip steps with an MB count.

**Tech Stack:** C++17 + JNI (`jni.h` via CMake `find_package(JNI)`), CMake (MSVC / clang-cl / MinGW-w64 on Windows), Kotlin/JVM 21, Compose Multiplatform, Koin, Ktor (downloads), DataStore preferences, GitHub Actions + `gh` CLI.

**Spec:** `docs/superpowers/specs/2026-12-10-desktop-bergamot-translator-design.md` (revised 2026-12-14, commit `a3ca75966`)

**Execution notes**
- This plan runs subagent-driven. Each task's implementer sees only that task, this header, and the Interfaces blocks.
- **Worktree and branch:** `/Users/jacobrein/StudioProjects/OtakuWorld/.claude/worktrees/lemon-mtl`, branch `worktree-bergamot` (from `origin/develop`; spec commit `a3ca75966` on it). All paths are relative to it. Run simple git commands; the worktree refuses compound git bash.
- **Pushing (user approved):**
  - pushing `worktree-bergamot` and `bergamot-jni-*` tags
  - CI creating the pre-releases
  - deleting the test pre-releases and test tags afterwards
  
  The controller opens the PR after the final review, with the user's go-ahead.
- **Task 1 is a hard gate.** If its stop condition triggers, stop the whole plan and report to the user. Do not start Task 2.
- Old code is read with `git show 7928f22e1^:<old path>`. Old Kotlin paths are under `kmpuiviews/src/jvmMain/kotlin/com/programmersbox/kmpuiviews/translation/` and `kmpuiviews/src/jvmTest/...`. New paths are under `kmpuiviews/feature/translation/src/jvm{Main,Test}/kotlin/com/programmersbox/kmpuiviews/translation/`. Package `com.programmersbox.kmpuiviews.translation.bergamot` stays the same. The old workflow is `.github/workflows/bergamot-cli.yml`; spike notes are `docs/superpowers/notes/2026-11-06-bergamot-runtime.md`.
- Module test command: `./gradlew :kmpuiviews:feature:translation:jvmTest`. JUnit 4 + `kotlin.test`. DataStore-backed tests call `createTestDataStoreHandling()` from `:kmpuiviews:testing`.
- Coroutine tests: no sleeps, no raised timeouts. VM tests call `clearAndJoin()` before `resetMain`.
- Every lazy item uses `Modifier.animateItem()`.
- Commits end with `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`.

## Global Constraints

From the spec's Constraints and Anti-goals:

- **Source:** `mozilla/translations` at a pinned commit, `inference/` (Bergamot v0.6.0 or later). Use its C++ API (`TranslationModel`, `BlockingService` or the current equivalent); `inference/src/app/translator_cli.cpp` shows how to drive it.
- **Spike patches stay or are re-checked:** zlib `fdopen`, sentencepiece `constexpr`, marian `-Wno-error`, arm64 defines at the root, `CMAKE_POLICY_VERSION_MINIMUM=3.5` as an env var, `-DUSE_DOXYGEN=OFF`.
- **JNI shim:**
  - One C++ file plus its CMake target, built in the same CMake job as Bergamot.
  - One shared library per platform: `libbergamot_jni.dylib`, `libbergamot_jni.so`, `bergamot_jni.dll`.
  - All dependencies linked statically: the download is a single file.
  - Surface: load a model, translate a string, free a model.
  - Every entry point catches C++ exceptions and throws a Java exception.
  - Kotlin loads it with `System.load` from the app data directory.
- **Builds:** `.github/workflows/bergamot-jni.yml`. CI smoke test on every platform loads the library from a JVM and translates ja → en. Pre-release tag `bergamot-jni-<version>`, created with `--prerelease --latest=false`. The app pins URL, sha256 and size per platform. `isToolRelease`, `selectStable`, `selectNightly` ignore these tags.
- **Loading:** once per app run. A new pinned sha256 downloads the new library, used from the next launch.
- **Models:** Firefox Remote Settings `translations-models` (`https://firefox-settings-attachments.cdn.mozilla.net/` + `attachment.location`). Highest `version` per pair; each file checked against `attachment.hash`. A direction is a model, a lex, and one shared vocab or a src/trg pair. At most 2 directions loaded; free the least recently used.
- **Pairs:** any → any through English when there is no direct model (ja → es is ja → en, then en → es).
- **Text:** keep `spaceBetweenSentences()` and its unit tests.
- **Calls:** one translate call per bubble. Native calls run on a background dispatcher, never Main. Cancellation is checked before each call; a cancelled call's result is dropped.
- **Licences:** credit the engine (MPL-2.0, with MIT parts) and the Firefox models. If the models' licence doesn't allow this use, stop and tell the user.
- **Module:** `:kmpuiviews:feature:translation`, `jvmMain`, shared by both desktop apps. `DesktopTranslationSettings.isEngineConfigured()` must count Bergamot.
- **Migration rule:** the stored engine stays when it is Ollama with a model set, or Custom with a server model set. Otherwise Bergamot. The old stored value "Bergamot" reads as Bergamot.
- **Anti-goals:** Windows without the engine or with "not available"; models downloaded before the user asks to translate; a working Ollama/Custom setup silently switched; the library loaded without its sha256 checked; a bad model file, bad input or C++ exception crashing the app.

## Review Focus

1. **The library can't load on this computer** (old glibc, missing CPU feature, antivirus lock): `System.load` throws `UnsatisfiedLinkError`. The user gets a clear `TranslationUnavailable` that names the reason and suggests Ollama or Custom. The app does not crash, and later calls don't retry the load. Test: Task 3, `load failure is unavailable and not retried`.
2. **A user with Ollama picked but no engine value ever stored.** They must stay on Ollama after the default changes. Test: Task 5, `absent engine with an ollama model stays Ollama`.
3. **The pinned sha256 changes while an older library is loaded or locked** (Windows can't overwrite a loaded DLL). The new file is downloaded under a new name and used next launch; the old file is swept at startup. Test: Task 3, `a new pinned sha installs beside the loaded library`.
4. **First use while offline.** With no cached index, page translation shows a retryable Failed with a reason, not a hang. Test: Task 4, `offline with no cache throws a retryable reason`; Task 8, `pack failure maps to its message and retryable flag`.
5. **Windows user folders with spaces or non-ASCII characters** (`C:\Users\Jürgen Müller\...`). Marian must open the model files. Test: Task 1's CI smoke runs from a folder named `models dir ü`; Task 3, `config escapes backslashes and quotes`.

---

### Task 1: JNI shim, workflow and the Windows gate

**Files:**
- Create: `native/bergamot-jni/bergamot_jni.cpp`
- Create: `native/bergamot-jni/CMakeLists.txt`
- Create: `.github/workflows/bergamot-jni.yml` (base: `git show 7928f22e1^:.github/workflows/bergamot-cli.yml`)
- Create: `scripts/ci/bergamot_smoke.py`
- Create: `scripts/ci/bergamot-smoke/com/programmersbox/kmpuiviews/translation/bergamot/BergamotNative.java`

**Interfaces:**
- Consumes: nothing.
- Produces:
  - JNI symbols for class `com.programmersbox.kmpuiviews.translation.bergamot.BergamotNative`, all **static**:
    ```
    static native long   loadModel(String yamlConfig)     // throws IllegalStateException("<what failed>")
    static native String translate(long handle, String text)  // throws IllegalStateException
    static native void   freeModel(long handle)           // 0 or unknown handle: no-op
    ```
    Kotlin declares them in an `object BergamotNative` as `@JvmStatic external fun`. The Java file has the same package, class and signatures, plus a `main`.
  - A workflow that, on a pushed `bergamot-jni-*` tag, builds `libbergamot_jni-<key>.<ext>` for keys `macos-arm64`, `macos-x64`, `linux-x64`, `windows-x64`, smoke-tests each, and publishes a pre-release with the 4 files plus `SHA256SUMS`.
  - The Windows toolchain that worked, in the workflow header comment.

- [ ] **Step 1: Write the shim.**
  - `CMakeLists.txt` is the top-level project. It takes `-DBERGAMOT_SOURCE_DIR=<checkout>/inference`, `add_subdirectory`s it, adds `add_library(bergamot_jni SHARED bergamot_jni.cpp)`, links Bergamot's library target, and uses `find_package(JNI REQUIRED)` for headers only (no `libjvm` link).
  - Static everything: `BUILD_SHARED_LIBS=OFF`, `CMAKE_POSITION_INDEPENDENT_CODE=ON`. Linux adds `-static-libstdc++ -static-libgcc`. Windows uses `CMAKE_MSVC_RUNTIME_LIBRARY=MultiThreaded` with `CMAKE_POLICY_DEFAULT_CMP0091=NEW`.
  - Export only the three JNI symbols (`-fvisibility=hidden` plus `JNIEXPORT`).
  - `loadModel` parses the YAML string into Bergamot's options (as `translator_cli.cpp` does from a file) and returns a heap pointer to the model as `jlong`. One process-wide service, created on first load.
  - `translate` returns the target text of one response. HTML off, one request.
  - Every function wraps its body in `try { } catch (const std::exception& e) { throw IllegalStateException(e.what()) } catch (...) { throw IllegalStateException("Unknown native error") }`, and returns after throwing.
  - JNI's `GetStringUTFChars` gives modified UTF-8, which breaks emoji. Read `text` and `yamlConfig` with `GetStringChars` (UTF-16) and convert to standard UTF-8; return results by converting UTF-8 to UTF-16 and calling `NewString`.

- [ ] **Step 2: Write the smoke test.**
  - `scripts/ci/bergamot_smoke.py <path-to-library>`, standard library only, run with `python3 -I`:
    - Fetch `https://firefox.settings.services.mozilla.com/v1/buckets/main/collections/translations-models/records`.
    - Keep `fromLang == "ja" && toLang == "en"` records whose `filter_expression` contains neither `env.appinfo.OS == 'Android'` nor `env.channel ==`, with major version ≤ 2. Take the highest version, compared numerically part by part.
    - Download each attachment into a new temp folder named `models dir ü`. Fail if any sha256 differs from `attachment.hash`.
    - Write a YAML config with the same keys and values as the old `bergamotConfigYaml` (`git show 7928f22e1^:kmpuiviews/src/jvmMain/kotlin/com/programmersbox/kmpuiviews/translation/bergamot/BergamotRuntime.kt`). Paths in double quotes with `\` and `"` escaped. One `vocab` is listed twice.
    - Run `java <BergamotNative.java> <library> <config>` (single-file source launch) with a 120 s timeout.
    - Exit non-zero unless the exit code is 0 and `"sword" in stdout.lower()`. Print the output and elapsed ms.
    - On Windows, also run `dumpbin /dependents <dll>` and fail if any DLL name matches `(?i)^(vcruntime|msvcp|vcomp|libstdc\+\+|libgcc|libwinpthread|libgomp)`. UCRT `api-ms-win-crt-*` is fine.
  - `BergamotNative.java` `main`: `System.load(args[0])`, read `args[1]` as UTF-8, `loadModel`, `translate("彼は静かに剣を抜いた。")`, print, `freeModel`. Then call `translate(handle, ...)` with a bad handle `0`, and `loadModel("models: [\"/nope\"]")`; each must throw `IllegalStateException` (print `bad-input-ok`; fail otherwise). This proves errors don't crash the JVM.

- [ ] **Step 3: Build and smoke locally on macOS arm64.** Configure the shim against a checkout of `mozilla/translations` at the pinned commit in the session scratchpad, applying the spike patches (spike notes give `-j16`; ~3 min configure). Run `python3 -I scripts/ci/bergamot_smoke.py <scratch>/build/libbergamot_jni.dylib`.
  Expected: an English sentence containing "sword", `bad-input-ok`, exit 0. Record the pinned commit in the workflow.

- [ ] **Step 4: Write the workflow.** Start from the old `bergamot-cli.yml`:
  - Rename to `Bergamot JNI`; trigger on `bergamot-jni-*` tags and `workflow_dispatch`; tag regex `^bergamot-jni-[0-9A-Za-z.]+$`.
  - Keep `CMAKE_POLICY_VERSION_MINIMUM: '3.5'`, the pinned checkout, and the `Patch sources` step.
  - Check out this repo with `path: otaku`; configure `otaku/native/bergamot-jni` with `-DBERGAMOT_SOURCE_DIR=<checkout>/inference`.
  - Every leg runs `actions/setup-java` (Temurin 21) before the smoke step.
  - Linux runs on `ubuntu-22.04` (oldest glibc available) for the widest compatibility.
  - Windows leg: `ilammy/msvc-dev-cmd@v1` (arch `x64`) before Configure, so `dumpbin` and MSVC are on PATH.
  - `Package` copies the library to `out/libbergamot_jni-<key>.<dylib|so|dll>`; `Smoke test` runs `python3 -I otaku/scripts/ci/bergamot_smoke.py <that file>`.
  - The release job uses `gh release create <tag> --prerelease --latest=false` with all files and `SHA256SUMS`. It publishes only when all 4 legs pass.
  - Header comment: what this builds, where the app pins it (`pinnedBergamotLibraries` in `BergamotRuntime.kt`), Windows status "in progress".

- [ ] **Step 5: Commit and push.**
  ```bash
  git add native/bergamot-jni scripts/ci/bergamot_smoke.py scripts/ci/bergamot-smoke .github/workflows/bergamot-jni.yml
  git commit -m "ci(bergamot): JNI library workflow with ja-en JVM smoke test"
  git push -u origin worktree-bergamot
  ```

- [ ] **Step 6: Trigger CI with a test tag.** Test tags are `bergamot-jni-test1`, `bergamot-jni-test2`, and so on; a new one per attempt.
  ```bash
  git tag bergamot-jni-test1
  git push origin bergamot-jni-test1
  gh run list --workflow bergamot-jni.yml --limit 3
  gh run watch <run id> --exit-status
  ```
  On failure: `gh run view <run id> --log-failed | tail -300`.

- [ ] **Step 7: Make windows-x64 compile, link and pass the smoke test.** Up to 6 CI attempts per toolchain, each a fixing commit, a push and a new test tag:
  1. **MSVC** (Visual Studio generator).
  2. **clang-cl:** `-G Ninja -DCMAKE_C_COMPILER=clang-cl -DCMAKE_CXX_COMPILER=clang-cl` after `ilammy/msvc-dev-cmd`.
  3. **MinGW-w64:** `msys2/setup-msys2@v2` (`msystem: UCRT64`, install `mingw-w64-ucrt-x86_64-toolchain mingw-w64-ucrt-x86_64-cmake mingw-w64-ucrt-x86_64-ninja`), `shell: msys2 {0}`, `-G Ninja -DCMAKE_SHARED_LINKER_FLAGS=-static`.
  
  Source fixes go in `Patch sources` as `sed` lines, each with a comment naming the error it fixes. The other legs must stay green.

- [ ] **Step 8: Verify the passing run.**
  ```bash
  gh release view bergamot-jni-testN --json isPrerelease,assets -q '{pre: .isPrerelease, assets: [.assets[].name]}'
  gh release list --exclude-drafts --limit 5
  ```
  Expected: `pre: true`; assets include `libbergamot_jni-windows-x64.dll` and `SHA256SUMS`; the Windows `Smoke test` log shows "sword" and `bad-input-ok`; `bergamot-jni-testN` is not Latest.

- [ ] **Step 9: GATE.** If no toolchain produced a windows-x64 library that passed Step 8:
  - **STOP the plan.** Do not start Task 2.
  - Report to the user, per toolchain: the last failing step, the shortest decisive error line, and the run URL.
  - Delete the test pre-releases as in Task 2 Step 6.
  
  If it passed: set the header comment to "Windows: <toolchain>, static CRT; smoke-tested ja→en from a JVM on windows-latest", commit `ci(bergamot): windows-x64 builds with <toolchain>`, push.

---

### Task 2: Smaller Linux build, final pre-release, tool-release filter

**Files:**
- Modify: `.github/workflows/bergamot-jni.yml` (linux-x64 matrix entry)
- Modify: `kmpuiviews/src/commonMain/kotlin/com/programmersbox/kmpuiviews/repository/PrereleaseRepository.kt` (restore `tagName` + `isToolRelease` + `filterNot`; see `git show 7928f22e1 -- '*PrereleaseRepository.kt'`)
- Test: `kmpuiviews/src/jvmTest/kotlin/com/programmersbox/kmpuiviews/updates/ReleaseSelectionTest.kt`
- Test: `kmpuiviews/src/jvmTest/kotlin/com/programmersbox/kmpuiviews/repository/GitHubPrereleaseTest.kt` (create)

**Interfaces:**
- Consumes: the Task 1 workflow.
- Produces:
  - pre-release `bergamot-jni-0.1.0` with 4 libraries and `SHA256SUMS`
  - `GitHubPrerelease.isToolRelease: Boolean` = `tagName.startsWith("bergamot-")`
  - `PrereleaseRepository.getReleases()` drops tool releases
  - the final URLs, sha256 values and byte sizes in the Step 7 commit message, for Task 3 to pin

- [ ] **Step 1: Write the failing tests.**
  - `GitHubPrereleaseTest`, `bergamot tags are tool releases`: `assertTrue(release(tag = "bergamot-jni-0.1.0").isToolRelease)`, `assertTrue(release(tag = "bergamot-cli-0.1.1").isToolRelease)`, `assertFalse(release(tag = "nightly_2026_12_10").isToolRelease)`.
  - `ReleaseSelectionTest`, `bergamot pre-releases are never picked`: a list with `bergamot-jni-0.1.0` (prerelease, newest), a `v32.1.2` and a `nightly_…`; `selectStable` returns `v32.1.2`, `selectNightly` the nightly.

- [ ] **Step 2: Run** `./gradlew :kmpuiviews:jvmTest --tests "*GitHubPrereleaseTest" --tests "*ReleaseSelectionTest"`. Expected: `GitHubPrereleaseTest` fails to compile. `ReleaseSelectionTest` may already pass; keep it as a guard.

- [ ] **Step 3: Restore `tagName` (`@SerialName("tag_name")`, default `""`), `isToolRelease` with the `bergamot-` prefix, and `.filterNot { it.isToolRelease }`.**

- [ ] **Step 4: Run the same command.** Expected: PASS.

- [ ] **Step 5: Shrink Linux.** Change the linux-x64 entry to ruy SGEMM (`-DUSE_RUY=ON -DUSE_RUY_SGEMM=ON`, drop the BLAS install step). Commit (`ci(bergamot): try ruy sgemm on linux`), push, tag the next test tag, watch. Keep ruy only if the linux smoke passes and the library is smaller than 38 MB. Otherwise restore OpenBLAS, note "ruy SGEMM tried: <result>" in the header comment, commit and push.

- [ ] **Step 6: Delete all test pre-releases and tags.**
  ```bash
  gh release list --limit 100 --json tagName -q '.[].tagName | select(startswith("bergamot-jni-test"))'
  gh release delete <each tag> --yes --cleanup-tag
  git tag -l 'bergamot-jni-test*'
  git tag -d <each tag>
  git ls-remote --tags origin 'bergamot-jni-test*'
  ```
  Expected: the last command prints nothing.

- [ ] **Step 7: Publish the final release.**
  ```bash
  git add kmpuiviews/src
  git commit -m "fix(updates): drop bergamot tool releases from the pre-release list"
  git push
  git tag bergamot-jni-0.1.0
  git push origin bergamot-jni-0.1.0
  ```
  Watch the run. Then `gh release view bergamot-jni-0.1.0 --json isPrerelease,assets` and download `SHA256SUMS` into the scratchpad.
  Expected: `isPrerelease: true`, 4 `libbergamot_jni-*` assets and `SHA256SUMS`, every smoke green.
  Then `git commit --allow-empty` with a message listing, per key, the URL, sha256 and size in bytes, ending with the attribution line. Push.

---

### Task 3: JNI runtime (pinned library, install, load once, model cache)

**Files:**
- Create: `kmpuiviews/feature/translation/src/jvmMain/kotlin/com/programmersbox/kmpuiviews/translation/bergamot/BergamotNative.kt`
- Create: `.../translation/bergamot/BergamotRuntime.kt` (config + `spaceBetweenSentences` + platform key from the old file; process code dropped)
- Test: `.../bergamot/BergamotRuntimeTest.kt` (port old cases + new)
- Test: `.../bergamot/BergamotJniSmokeTest.kt` (env-gated)

**Interfaces:**
- Consumes: Task 1's JNI symbols; Task 2's commit message for the pins.
- Produces:
  ```kotlin
  /** Seam over the JNI calls, so tests run without the library. */
  interface BergamotNativeApi {
      fun load(library: File)                       // System.load; throws UnsatisfiedLinkError
      fun loadModel(yamlConfig: String): Long
      fun translate(handle: Long, text: String): String
      fun freeModel(handle: Long)
  }
  object BergamotNative { @JvmStatic external fun loadModel(yamlConfig: String): Long; @JvmStatic external fun translate(handle: Long, text: String): String; @JvmStatic external fun freeModel(handle: Long) }
  object JniBergamotNative : BergamotNativeApi       // delegates to System.load + BergamotNative

  interface BergamotRuntime {
      val isSupported: Boolean                       // a pinned library exists for this OS, or BERGAMOT_JNI_LIB is set
      val libraryBytes: Long?                        // pinned download size; null when unsupported
      suspend fun isInstalled(): Boolean             // marker sha == pinned sha (or override set)
      suspend fun install(onBytes: (done: Long, total: Long) -> Unit)  // no-op if installed
      suspend fun uninstall()
      suspend fun translate(text: String, model: BergamotModelFiles): String
      suspend fun release(directionKey: String)      // frees that direction's loaded model, if loaded
  }
  data class BergamotModelFiles(val key: String, val model: File, val lex: File?, val srcVocab: File, val trgVocab: File)
  data class BergamotLibraryAsset(val url: String, val sha256: String, val bytes: Long)
  val pinnedBergamotLibraries: Map<String, BergamotLibraryAsset>   // macos-arm64, macos-x64, linux-x64, windows-x64
  fun bergamotPlatformKey(osName: String = System.getProperty("os.name"), arch: String = System.getProperty("os.arch")): String?
  fun spaceBetweenSentences(text: String): String
  internal fun bergamotConfigYaml(model: BergamotModelFiles): String
  class BergamotJniRuntime(
      installRoot: File,
      libraryOverride: File? = System.getenv("BERGAMOT_JNI_LIB")?.let(::File),
      platformKey: String? = bergamotPlatformKey(),
      asset: BergamotLibraryAsset? = platformKey?.let(pinnedBergamotLibraries::get),
      native: BergamotNativeApi = JniBergamotNative,
      io: CoroutineDispatcher = Dispatchers.IO,
      maxLoadedModels: Int = 2,
  ) : BergamotRuntime
  ```
- **Behaviour the tests pin:**
  - The library file is `<installRoot>/bergamot_jni-<sha16>.<ext>`; the marker `<installRoot>/library.sha256` holds the installed sha. A new sha means a new file name, so a loaded or locked old file is never overwritten.
  - Construction sweeps `bergamot_jni-*` files whose name doesn't match the marker, and `*.part` files, ignoring delete failures.
  - The library loads on the first `translate`, once per runtime. A load failure is remembered: every later call throws the same `TranslationUnavailable("The offline translator couldn't start on this computer (<reason>). Pick Ollama or Custom in Settings → Translation.")` without calling `load` again.
  - If a different library was already loaded this run, keep using it (same API); the new one is used next launch.
  - A `Mutex` serializes every native call. `ensureActive()` before each call; the call runs on `io`.
  - Loaded models: LRU keyed by `BergamotModelFiles.key`, at most `maxLoadedModels`; eviction, `release`, and `uninstall` call `freeModel`.
  - `IllegalStateException` from native becomes `IOException("Offline translation failed: <message>")`.
  - `translate` returns `spaceBetweenSentences(native output)`.
  - `uninstall` frees all models, deletes the marker, and tries to delete the library file (a locked file goes at the next sweep).

- [ ] **Step 1: Write the failing tests.** Port from the old `BergamotRuntimeTest`: `platform keys`, `config lists the model files and Firefox options`, both `spaceBetweenSentences` cases. Add, with a fake `BergamotNativeApi` that records calls and a local `com.sun.net.httpserver.HttpServer` serving fixed bytes:
  - `pinned libraries cover every platform`: keys are exactly the 4; every URL starts with `https://github.com/jakepurple13/OtakuWorld/releases/download/bergamot-jni-0.1.0/`; every sha256 is 64 lowercase hex chars.
  - `config escapes backslashes and quotes`: model at `File("C:\\Users\\Jürgen Müller\\m\"x.bin")` gives a `models:` line with `\\` and `\"` escaped.
  - `install verifies sha and records it`.
  - `sha mismatch installs nothing`: `assertFailsWith<IOException>`; no library, no `.part`, `isInstalled()` false.
  - `a new pinned sha installs beside the loaded library`: install A, translate once (A loaded). A new runtime on the same root with asset B: `isInstalled()` false; after `install`, the `bergamot_jni-<shaB16>` file exists and A's file is untouched. A third runtime's construction deletes A's file.
  - `library loads once`: two translates call `load` once.
  - `load failure is unavailable and not retried`: fake `load` throws `UnsatisfiedLinkError("no glibc")`; two translates both throw `TranslationUnavailable` containing `no glibc`; `load` was called once.
  - `native error becomes IOException`: fake `translate` throws `IllegalStateException("bad model")` → `IOException` with message `Offline translation failed: bad model`.
  - `at most two models stay loaded`: translate with keys a, b, c → `freeModel(handleOf(a))` called once; b, c not freed.
  - `release frees a loaded model`.
  - `cancelled before the call skips native`: cancel the job, then call → `CancellationException`, fake `translate` not called.
  - `calls are serialized`: two concurrent translates on a multi-thread `io`; the fake asserts it is never entered twice at once.
  - `uninstall frees models and removes marker and library`.

- [ ] **Step 2: Run** `./gradlew :kmpuiviews:feature:translation:jvmTest --tests "*BergamotRuntimeTest"`. Expected: compile failure.

- [ ] **Step 3: Implement `BergamotNative.kt` and `BergamotRuntime.kt`** per the Interfaces and Behaviour above. Downloads stream to `.part`, check sha256, rename into place, then write the marker last. Pin the 4 assets from Task 2's commit message.

- [ ] **Step 4: Run the same command.** Expected: PASS.

- [ ] **Step 5: Env-gated real smoke test.** `BergamotJniSmokeTest` runs only with `BERGAMOT_INSTALL_SMOKE=1`. It installs the pinned library for this Mac into a temp root and translates `彼は静かに剣を抜いた。` with ja-en files from env `BERGAMOT_MODEL_DIR` (`model*.bin`, `lex*.bin`, `vocab*.spm`). It also loads a model from a missing file and asserts an `IOException`, not a crash.
  Run `BERGAMOT_INSTALL_SMOKE=1 BERGAMOT_MODEL_DIR=<dir from Task 1 Step 3> ./gradlew :kmpuiviews:feature:translation:jvmTest --tests "*BergamotJniSmokeTest"`. Expected: PASS, output contains "sword".

- [ ] **Step 6: Commit** `feat(desktop-translation): bergamot JNI runtime with pinned 4-platform libraries`.

---

### Task 4: Model index and direction store with English pivot

**Files:**
- Create: `.../translation/LanguagePair.kt` (restore old file verbatim: `LanguagePair`, `planChain`)
- Create: `.../translation/bergamot/BergamotIndex.kt` (restore old file: `installBergamotTimeouts`, `BergamotFile`, `BergamotPair`, desktop-release filter, `SUPPORTED_MAJOR = 2`)
- Create: `.../translation/bergamot/BergamotModelStore.kt` (rewrite, simplified from the old file)
- Test: `.../bergamot/BergamotIndexTest.kt`, `.../bergamot/BergamotModelStoreTest.kt`, `.../bergamot/BergamotFakes.kt` (port old `FakeServer`, `FakeFile`, `fakePair`, `recordsJson`, `sha256Hex`)
- Test resource: `kmpuiviews/feature/translation/src/jvmTest/resources/bergamot/records.json` (restore old file)

**Interfaces:**
- Consumes: `BergamotModelFiles`, `BergamotRuntime.release` (Task 3).
- Produces:
  ```kotlin
  class BergamotModelStore(index: BergamotIndex, dir: File, client: HttpClient, release: suspend (directionKey: String) -> Unit = {}) {
      val installed: StateFlow<List<BergamotPair>>          // read from disk lazily on first access
      val installedBytes: StateFlow<Long>
      /** Directions for source→target, installed first, else index (fetched once, then cached). Null = no route. */
      suspend fun route(source: String, target: String): List<BergamotPair>?
      /** Directions of route() not on disk. Empty when all present. Null = no route. */
      suspend fun missing(source: String, target: String): List<BergamotPair>?
      /** Fetch every file, check sha256, manifest last. Per-direction mutex: concurrent calls fetch once. */
      suspend fun install(pair: BergamotPair, onBytes: (Long) -> Unit)
      /** Cancels/awaits an in-flight install of it, calls release(key), then deletes. */
      suspend fun delete(pairKey: String)
      fun filesFor(source: String, target: String): List<BergamotModelFiles>?   // installed only; key = pair key
      suspend fun targets(): List<String>                    // codes reachable as a target via planChain over index ∪ installed
  }
  class BergamotIndexUnavailable(message: String) : IOException(message)   // offline, no cache
  ```
  Layout under `dir`: `index.json` is the cached index; `<from>-<to>/` holds a direction's files as `<type>-<sha16>.{bin|spm}` plus `pair.json`, written last. One direction is one unit (no rows, `downloaded.json`, `setTarget` or progress maps from the old store).

- [ ] **Step 1: Write the failing tests.**
  - Port the 4 `planChain` cases and 3 index cases from the old `BergamotIndexTest` unchanged.
  - Store, with `FakeServer`:
    - `route prefers direct`: with ja-en, ja-es, en-es in the index, `route("ja","es")!!.map { it.key } == listOf("ja-es")`.
    - `route pivots via en`: only ja-en and en-es → `listOf("ja-en","en-es")`.
    - `missing lists only absent directions`: after `install(ja-en)`, `missing("ja","es")` is `["en-es"]`.
    - `install checks sha and leaves no part files`: corrupted body → `assertFailsWith<IOException>`, no `pair.json`, no `*.part`.
    - `install survives a new store`.
    - `concurrent installs of one direction fetch once`: each file URL once in `server.requests`.
    - `delete during install cancels it and leaves nothing`: gate the model file, start install, `delete("ja-en")` → dir gone, `installed` empty.
    - `delete releases the loaded model`: `release` called with `"ja-en"`.
    - `offline with no cache throws a retryable reason`: `route` throws `BergamotIndexUnavailable` with message `"Couldn't load the offline model list. Check your connection and retry."`.
    - `offline with cache uses it`.
    - `filesFor uses shared vocab twice`: one `vocab` → `srcVocab == trgVocab`, and `key == "ja-en"`.
    - `installedBytes sums files once`.
    - `constructing the store makes no request`: `server.requests` empty after construction and after reading `installed`.

- [ ] **Step 2: Run** `./gradlew :kmpuiviews:feature:translation:jvmTest --tests "*Bergamot*"`. Expected: compile failure.

- [ ] **Step 3: Restore `LanguagePair.kt` and `BergamotIndex.kt`; implement `BergamotModelStore`**, reusing the old `installPair`, `fetch`, `fileFor`, `modelFiles`, `readDisk` logic. The index loads on the first `route`/`missing`/`targets` call, never in the constructor.

- [ ] **Step 4: Run the same command.** Expected: PASS.

- [ ] **Step 5: Commit** `feat(desktop-translation): bergamot model index and direction store with english pivot`.

---

### Task 5: Engine kind, default and migration

**Files:**
- Modify: `.../translation/TranslationEngine.kt` (`enum class EngineKind { Bergamot, Ollama, Custom }`)
- Modify: `.../translation/DesktopTranslationSettings.kt`
- Modify: `.../translation/DesktopTranslationHandler.kt` (`selectedEngine()` uses `settings.engineKind()`)
- Modify: `.../translation/ui/DesktopTranslationViewModel.kt` (`engineFlow` = `settings.engineKindFlow()`; default state `EngineKind.Bergamot`)
- Test: `.../DesktopTranslationSettingsTest.kt`, `.../DesktopTranslationHandlerTest.kt`

**Interfaces:**
- Consumes: `bergamotPlatformKey`, `pinnedBergamotLibraries` (Task 3).
- Produces:
  ```kotlin
  class DesktopTranslationSettings(bergamotSupported: () -> Boolean = { bergamotPlatformKey() in pinnedBergamotLibraries }) {
      val engine: DataStoreHandler<String>            // key "translationEngine", default EngineKind.Bergamot.name
      val engineDefaultMigrated: DataStoreHandler<Boolean>   // key "translationEngineBergamotDefault", default false
      suspend fun engineKind(): EngineKind            // runs the one-time migration (Mutex; no-op after), then parses; unknown reads as Bergamot
      fun engineKindFlow(): Flow<EngineKind>          // migration first, then engine.asFlow() parsed, distinctUntilChanged
      suspend fun isEngineConfigured(): Boolean       // Bergamot -> bergamotSupported(); Ollama/Custom unchanged
  }
  ```
  Migration, once: read the raw stored engine with `DataStoreHandlerNullable(stringPreferencesKey("translationEngine"))` as `stored`. `keep = (stored ?: "Ollama") == "Ollama" && ollamaModel.isNotBlank() || stored == "Custom" && customServerModel.isNotBlank()`. Write `engine = if (keep) (stored ?: "Ollama") else "Bergamot"`, then `engineDefaultMigrated = true`.

- [ ] **Step 1: Write the failing tests** in `DesktopTranslationSettingsTest`. Replace `unknown stored engine reads as Ollama` with:
  - `fresh install is Bergamot` (and `isEngineConfigured()` true)
  - `absent engine with an ollama model stays Ollama`: only `ollamaModel = "qwen2.5:7b"` stored → `Ollama`, and `engine.get() == "Ollama"` is written
  - `ollama without a model becomes Bergamot`
  - `custom with a server model stays Custom`
  - `custom without a server model becomes Bergamot`
  - `stored Bergamot reads as Bergamot`
  - `migration runs once`: after migration, `engine.set("Ollama")` with no model → `engineKind() == Ollama`
  - `unsupported platform is not configured`: `bergamotSupported = { false }` with Bergamot → `isEngineConfigured()` false
  - Keep the 3 existing Ollama/Custom tests; each sets `engineDefaultMigrated = true` first.
  
  In `DesktopTranslationHandlerTest`, add `bergamot engine is selected by default`.

- [ ] **Step 2: Run** `./gradlew :kmpuiviews:feature:translation:jvmTest --tests "*DesktopTranslationSettingsTest" --tests "*DesktopTranslationHandlerTest"`. Expected: FAIL.

- [ ] **Step 3: Implement.** Replace every `runCatching { EngineKind.valueOf(...) }.getOrDefault(EngineKind.Ollama)` in handler, settings and VM with `engineKind()` / `engineKindFlow()`. Update the KDoc that says unknown values read as Ollama. Add a `when` branch for `EngineKind.Bergamot` in the VM's `storageBytes`/`storageLabel` returning `null` / `""`; Task 7 fills them in. Until Task 6 binds `named("bergamot")`, the handler treats a missing Bergamot engine as `TranslationUnavailable` rather than crashing.

- [ ] **Step 4: Run the whole module** `./gradlew :kmpuiviews:feature:translation:jvmTest`. Expected: PASS, including `DesktopTranslationViewModelTest`; fix its expectations only where they assumed an Ollama default.

- [ ] **Step 5: Commit** `feat(desktop-translation): bergamot is the default engine, keep working ollama/custom setups`.

---

### Task 6: Bergamot engine, download planner and DI

**Files:**
- Create: `.../translation/bergamot/BergamotDownloads.kt`
- Create: `.../translation/bergamot/BergamotEngine.kt`
- Modify: `.../translation/TranslationEngine.kt` (`TranslationUnavailable` becomes `open class`)
- Modify: `kmpuiviews/shell/src/jvmMain/kotlin/com/programmersbox/kmpuiviews/di/AppModule.jvm.kt` (bindings next to Ollama/Custom, around line 113)
- Test: `.../bergamot/BergamotEngineTest.kt`, `.../bergamot/BergamotDownloadsTest.kt` (a `FakeRuntime` implementing `BergamotRuntime`, with `installed` and an `install` counter; its translate returns `"[$text|${model.key}]"`)

**Interfaces:**
- Consumes: `BergamotRuntime` (Task 3), `BergamotModelStore`, `BergamotIndexUnavailable` (Task 4), `EngineKind.Bergamot` (Task 5).
- Produces:
  ```kotlin
  sealed interface BergamotDownload {
      val bytes: Long
      val label: String                                   // "Offline translator", "Japanese → English model"
      data class Library(override val bytes: Long) : BergamotDownload
      data class Direction(val pair: BergamotPair) : BergamotDownload
  }
  class BergamotNoRoute(source: String, target: String) : TranslationUnavailable(
      "No offline model for <Source> → <Target>. Pick Ollama or Custom in Settings → Translation.")
  class BergamotDownloads(runtime: BergamotRuntime, store: BergamotModelStore) {
      /** Library first (if not installed), then missing directions in route order. Throws BergamotNoRoute / BergamotIndexUnavailable. */
      suspend fun missing(source: String, target: String): List<BergamotDownload>
      suspend fun download(item: BergamotDownload, onBytes: (done: Long, total: Long) -> Unit)
  }
  class BergamotEngine(downloads: BergamotDownloads, store: BergamotModelStore, runtime: BergamotRuntime, notifier: InAppNotifier) : TranslationEngine
  ```
  - `BergamotEngine.translate` first downloads whatever `missing` returns (the user asked to translate: first use, which covers descriptions and AnimeWorld), showing `notifier.progress("Downloading offline translator", "<label> · <done> of <total> MB")` and dismissing it after. Then it folds `runtime.translate` over `store.filesFor(...)`. Unsupported runtime → `TranslationUnavailable("The offline translator doesn't run on this computer. Pick Ollama or Custom in Settings → Translation.")`.
  - `targets()` returns `store.targets()`, or `emptyList()` when the index is unavailable.
  - Koin:
    - `single { BergamotJniRuntime(File(userData, "translation/bergamot-runtime")) } bind BergamotRuntime::class`
    - `single { val dir = File(userData, "translation/bergamot"); val client = HttpClient { installBergamotTimeouts() }; BergamotModelStore(BergamotIndex(client, File(dir, "index.json")), dir, client, release = get<BergamotRuntime>()::release) }`
    - `singleOf(::BergamotDownloads)`
    - `single<TranslationEngine>(named("bergamot")) { BergamotEngine(get(), get(), get(), get()) }`
    - no index refresh and no library load at startup

- [ ] **Step 1: Write the failing tests.**
  - `missing lists library then directions`: runtime not installed, ja→es by pivot → labels `["Offline translator", "Japanese → English model", "English → Spanish model"]`, bytes = pinned size and pair sizes.
  - `nothing missing when all installed`.
  - `no route is a non-retryable unavailable`: `tl`→`en` → `BergamotNoRoute`, message contains "Pick Ollama or Custom".
  - `engine downloads on first use then translates through the chain`: ja→es output `"[[text|ja-en]|en-es]"`; library installed once; a progress banner opens then closes.
  - `engine does not download when ready`: second call makes no HTTP requests.
  - `unsupported runtime is unavailable`.

- [ ] **Step 2: Run** `./gradlew :kmpuiviews:feature:translation:jvmTest --tests "*BergamotEngineTest" --tests "*BergamotDownloadsTest"`. Expected: FAIL.

- [ ] **Step 3: Implement both classes and the Koin bindings.** Labels use `TranslationLanguages.byCode(code)?.englishName ?: code`. MB is `bytes / 1_000_000.0` with one decimal.

- [ ] **Step 4: Run** `./gradlew :kmpuiviews:feature:translation:jvmTest :kmpuiviews:shell:jvmTest :mangaworld:desktop:compileKotlinJvm :animeworld:desktop:compileKotlinJvm`. Expected: PASS, including any Koin `verify()`/`checkModules` test in `:kmpuiviews:shell`.

- [ ] **Step 5: Commit** `feat(desktop-translation): bergamot engine downloads on first use`.

---

### Task 7: Settings page: Bergamot card and model management

**Files:**
- Modify: `.../translation/ui/DesktopTranslationViewModel.kt`
- Modify: `.../translation/ui/DesktopTranslationScreen.kt` (`engineInfo`: Bergamot first)
- Modify: `.../translation/ui/EnginePanels.kt` (add `BergamotPanel`; the old removed one is a layout reference only)
- Modify: `kmpuiviews/shell/src/jvmMain/kotlin/com/programmersbox/kmpuiviews/di/ViewModelModule.jvm.kt` (`store = get(), runtime = get()`)
- Test: `.../ui/DesktopTranslationViewModelTest.kt`

**Interfaces:**
- Consumes: `BergamotModelStore.installed`/`installedBytes`/`delete` (Task 4); `BergamotRuntime.isSupported`/`isInstalled`/`uninstall`/`libraryBytes` (Task 3).
- Produces (UI state only):
  ```kotlin
  data class BergamotDirectionUi(val key: String, val from: String, val to: String, val bytes: Long)
  // added to DesktopTranslationState:
  val bergamotSupported: Boolean, val libraryInstalled: Boolean, val libraryBytes: Long?, val directions: List<BergamotDirectionUi>
  fun bergamotDeleteId(key: String) = "bergamot:$key"; const val BERGAMOT_LIBRARY_ID = "bergamot:library"
  ```
  - Bergamot `storageBytes` = (library bytes if installed) + `installedBytes`; `storageLabel` "Offline translator and models".
  - `confirmDelete()` routes `bergamot:library` to `runtime.uninstall()` and `bergamot:<key>` to `store.delete(key)`.
  - Engine card: title "Built-in"; description "Firefox's offline translator. Downloads once per language pair, then works without internet."; tags `["~55 MB per pair", "Fast", "Offline"]`.
  - Panel: a library row ("Offline translator", size, Delete when installed, else "Downloads on first use"); one `ConfirmableRow` per installed direction ("Japanese → English", size, Delete); with none, the note "Nothing downloaded yet. Models download the first time you translate."; unsupported, the note "The offline translator doesn't run on this computer. Pick Ollama or Custom."
  - Deleting the library notes "Removed. Restart the app to free its memory." only when it was loaded this run (Windows keeps the file until restart).

- [ ] **Step 1: Write the failing VM tests,** with fakes from Tasks 4 and 6:
  - `bergamot state lists installed directions with sizes`
  - `deleting a direction removes it`
  - `deleting the library uninstalls it`
  - `storage counts library and models`
  - `opening the page downloads nothing`: no HTTP requests and no library load after init.

- [ ] **Step 2: Run** `./gradlew :kmpuiviews:feature:translation:jvmTest --tests "*DesktopTranslationViewModelTest"`. Expected: FAIL.

- [ ] **Step 3: Implement the VM state and actions, the card, and the panel,** matching the Ollama and Custom cards' style.

- [ ] **Step 4: Run** `./gradlew :kmpuiviews:feature:translation:jvmTest :mangaworld:desktop:compileKotlinJvm`. Expected: PASS.

- [ ] **Step 5: Commit** `feat(desktop-translation): built-in engine card with downloaded pairs and delete`.

---

### Task 8: Page translation: library and model downloads as the pack step

**Files:**
- Modify: `mangaworld/pagetranslate/src/commonMain/kotlin/com/programmersbox/manga/pagetranslate/LanguagePacks.kt`
- Modify: `mangaworld/pagetranslate/src/commonMain/kotlin/com/programmersbox/manga/pagetranslate/PageStage.kt:16`
- Modify: `mangaworld/pagetranslate/src/commonMain/kotlin/com/programmersbox/manga/pagetranslate/PagePipeline.kt` (`translateAndLetter` pack loop ~line 304, `PACK_TIMEOUT`, `Throwable.failed()`)
- Modify: `mangaworld/pagetranslate/src/commonMain/kotlin/com/programmersbox/manga/pagetranslate/reader/PageTranslationController.kt` (`failedPacks` / `stage.language` ~lines 429, 800-804; `SetupNeed.FirstRun` line 64 and its builder ~line 408)
- Modify: `mangaworld/pagetranslate/src/commonMain/kotlin/com/programmersbox/manga/pagetranslate/chapter/ChapterTranslator.kt:169`
- Modify: `mangaworld/src/main/java/com/programmersbox/mangaworld/MlKitLanguagePacks.kt`
- Modify: `mangaworld/shared/src/commonMain/kotlin/com/programmersbox/manga/shared/reader/translate/TranslateChip.kt:97`
- Modify: `mangaworld/shared/src/commonMain/kotlin/com/programmersbox/manga/shared/reader/translate/TranslateSetupSheet.kt`
- Create: `mangaworld/desktop/src/jvmMain/kotlin/com/programmersbox/desktop/BergamotLanguagePacks.kt`
- Modify: `mangaworld/desktop/src/jvmMain/kotlin/com/programmersbox/desktop/main.kt` (bind `LanguagePacks` near `pageTranslateModule`, ~line 187)
- Test: `mangaworld/pagetranslate/src/jvmTest/.../PagePipelineTest.kt` (or the existing pipeline/controller test that covers packs), `mangaworld/shared/src/jvmTest/.../translate/TranslateChipTest.kt`, `mangaworld/desktop/src/jvmTest/kotlin/com/programmersbox/desktop/BergamotLanguagePacksTest.kt`

**Interfaces:**
- Consumes: `BergamotDownloads.missing`/`download`, `BergamotDownload.label`/`bytes`, `BergamotNoRoute`, `BergamotIndexUnavailable` (Tasks 4, 6); `DesktopTranslationSettings.engineKind()` (Task 5).
- Today: `LanguagePacks.missing(source, target): List<String>` (codes), `download(code)`, `missingOf(codes)`; `PageStage.DownloadingPack(language: String)`; `PACK_TIMEOUT = 3.minutes` over the whole download; `packTimeoutMessage(code)` (Wi-Fi wording). Android binds `MlKitLanguagePacks`; desktop binds nothing (`NoLanguagePacks`).
- Produces:
  ```kotlin
  data class TranslatorPack(val id: String, val label: String, val bytes: Long? = null)   // ML Kit: (code, "Japanese pack", null)
  interface LanguagePacks {
      suspend fun missing(source: String, target: String): List<TranslatorPack>
      suspend fun download(pack: TranslatorPack, onBytes: (done: Long) -> Unit = {})
      suspend fun missingOf(codes: List<String>): Set<String>     // unchanged; Bergamot returns emptySet()
  }
  class TranslatorPackUnavailable(message: String, val retryable: Boolean) : Exception(message)
  data class DownloadingPack(val pack: TranslatorPack, val doneBytes: Long? = null) : PageStage
  internal fun packTimeoutMessage(pack: TranslatorPack): String
  class BergamotLanguagePacks(downloads: BergamotDownloads, settings: DesktopTranslationSettings) : LanguagePacks
  // SetupNeed.FirstRun gains: val packs: List<TranslatorPack> = emptyList()
  ```
  - `PACK_TIMEOUT` (3 minutes) now counts **stalls**: it restarts on every `onBytes`. With no byte reports (ML Kit) that is the whole download, as before.
  - `packTimeoutMessage(pack)`: `pack.bytes == null` keeps today's Wi-Fi text with `pack.label`'s language; otherwise `"Couldn't download the ${pack.label}. Check your connection and retry."`.
  - `Throwable.failed()` maps `TranslatorPackUnavailable` to `PageStage.Failed(message, retryable)`.
  - The controller's `failedPacks` matching and `ChapterTranslator` use `stage.pack.id` where they used `stage.language`.
  - `BergamotLanguagePacks.missing` returns `emptyList()` unless `settings.engineKind() == EngineKind.Bergamot`; otherwise maps `BergamotDownload` to `TranslatorPack(id = "library" | pair key, label, bytes)`. `BergamotNoRoute` → `TranslatorPackUnavailable(msg, retryable = false)`; `BergamotIndexUnavailable` and other `IOException` → `retryable = true`.
  - Chip: `"Downloading ${pack.label}"`, plus `" · <done> of <total> MB"` (one decimal) when both are known, with the Translate segment filled `done / total`; otherwise indeterminate as today.
  - Setup sheet: `FirstRun.packs` rows with sizes listed under the page models; the sheet's total MB includes them. The controller fills `packs` from `missing(source, target)` when it builds `FirstRun` (empty on failure). Downloads still happen in the chip step on the first page, not in the sheet.

- [ ] **Step 1: Write the failing tests.**
  - Pipeline, `pack bytes flow into DownloadingPack`: a fake pack (bytes 55_000_000) reports 27_000_000 then 55_000_000 → stages include `DownloadingPack(pack, 27_000_000)` then `Translating(done = 0, …)`.
  - Pipeline, `each missing pack is its own step in order`: library, ja-en, en-es.
  - Pipeline, `a progressing pack does not time out`: virtual time, byte reports every 60 s for 10 minutes, then success → no Failed.
  - Pipeline, `a stalled pack times out`: no bytes for 3 minutes → Failed with `packTimeoutMessage(pack)`, retryable.
  - Pipeline, `pack failure maps to its message and retryable flag`: `TranslatorPackUnavailable("No offline model for Tagalog → English. …", false)` → Failed with that message, `retryable = false`; `TranslatorPackUnavailable("Couldn't load the offline model list. Check your connection and retry.", true)` → `retryable = true`.
  - Existing ML Kit pack tests keep passing with `TranslatorPack(code, "<Language> pack")`.
  - Chip, `DownloadingPack with bytes shows MB`: `DownloadingPack(TranslatorPack("library", "Offline translator", 7_700_000), 3_850_000)` → text `"Downloading Offline translator · 3.9 of 7.7 MB"`, Translate step fill 0.5.
  - Chip, `DownloadingPack without bytes is indeterminate`: `"Downloading Japanese pack"`.
  - `BergamotLanguagePacksTest`: `empty when engine is not Bergamot`; `lists library and directions with bytes`; `no route maps to non-retryable`; `offline index maps to retryable`.

- [ ] **Step 2: Run** `./gradlew :mangaworld:pagetranslate:jvmTest :mangaworld:shared:jvmTest :mangaworld:desktop:jvmTest`. Expected: FAIL.

- [ ] **Step 3: Implement** per the Produces block. `MlKitLanguagePacks` maps codes to `TranslatorPack(code, "${packLanguageName(code)} pack")`. Desktop `main.kt` adds `single<LanguagePacks> { BergamotLanguagePacks(get(), get()) }` in the module that includes `pageTranslateModule`.

- [ ] **Step 4: Run** `./gradlew :mangaworld:pagetranslate:jvmTest :mangaworld:shared:jvmTest :mangaworld:desktop:jvmTest :mangaworld:desktop:compileKotlinJvm :mangaworld:assembleNoFirebaseDebug`. Expected: PASS. If a module dependency changed, run `CI=true ./gradlew ciModuleGraph` and commit `ci/module-graph.json`.

- [ ] **Step 5: Commit** `feat(pagetranslate): offline translator downloads as the pack step with MB progress`.

---

### Task 9: Licences screen credits (with model licence gate)

**Files:**
- Create: `kmpuiviews/src/jvmMain/kotlin/com/programmersbox/kmpuiviews/about/DesktopCredits.kt`
- Modify: `kmpuiviews/src/jvmMain/kotlin/com/programmersbox/kmpuiviews/Platform.jvm.kt:168` (`AboutLibraryBuilder.buildLibs()` returns `Libs` built from `desktopCredits`; today it returns `null`)
- Test: `kmpuiviews/src/jvmTest/kotlin/com/programmersbox/kmpuiviews/about/DesktopCreditsTest.kt`

**Interfaces:**
- Consumes: nothing.
- Produces: `val desktopCredits: List<com.mikepenz.aboutlibraries.entity.Library>`. `AboutLibrariesScreen` already appends its Backdrop entry to `buildLibs()` output; no screen change.

- [ ] **Step 1: Check the model licence (gate).** Read the licence of `mozilla/firefox-translations-models` (repo LICENSE and README licence section) and the trained-model licence statement in `mozilla/translations`. Allowed if it permits downloading the models from Mozilla's CDN and running them in a free desktop app, with attribution; we don't rehost them. **If it doesn't, or is unclear, STOP and report to the user** with the licence text and the clause in question. Record the licence name and URL.

- [ ] **Step 2: Write the failing test** `desktop credits name bergamot and the firefox models`: `uniqueId`s contain `"mozilla:bergamot-translator"` and `"mozilla:firefox-translations-models"`; the first entry's licences include `"Mozilla Public License 2.0"` and `"MIT License"`; the second's licence equals the Step 1 result. Run `./gradlew :kmpuiviews:jvmTest --tests "*DesktopCreditsTest"`. Expected: FAIL.

- [ ] **Step 3: Implement `desktopCredits` and `buildLibs()`.** Website and SCM: `https://github.com/mozilla/translations` and the models' repo URL. Run the same command. Expected: PASS.

- [ ] **Step 4: Run** `./gradlew :mangaworld:desktop:compileKotlinJvm :animeworld:desktop:compileKotlinJvm`. Expected: PASS.

- [ ] **Step 5: Commit** `docs(about): credit bergamot translator and firefox translation models on desktop`, then `git push`.

---

**Final check (after Task 9):**
- `./gradlew :kmpuiviews:feature:translation:jvmTest :kmpuiviews:jvmTest :mangaworld:pagetranslate:jvmTest :mangaworld:shared:jvmTest :mangaworld:desktop:jvmTest` is green.
- `gh release list --limit 20` shows one new `bergamot-jni-0.1.0` pre-release and no `bergamot-jni-test*`.
- Hands-on desktop checks (first translate on a raw page, settings card, delete) need the user's OK first.
