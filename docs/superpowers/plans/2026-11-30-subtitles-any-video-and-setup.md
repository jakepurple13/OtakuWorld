# Subtitles for Any Video + One-Step Setup Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Let AnimeWorld desktop generate subtitles for every library video, and install everything generation needs (ffmpeg, whisper-cli, model) from inside the app or via a per-OS guide, with matching docs pages.

**Architecture:** A common `SubtitleSetup` model (tools, states, install methods) is exposed by `SubtitleGenerator.setup`. The JVM `DesktopSubtitleSetup` decides methods per OS and drives three installers: a new `FfmpegInstaller` (pinned zip, sharing download code with `WhisperCliInstaller`), a new `Homebrew` runner, and the existing model store. A shared `SubtitleSetupPanel` composable (checklist ⇄ guide) is used by the Generate dialog and Settings. Generated sidecars fall back to an app folder when the video's folder is read-only.

**Tech Stack:** Kotlin Multiplatform, Compose Multiplatform, Koin, OkHttp + mockwebserver3 (tests), java.util.zip, Zensical docs.

**Spec:** `docs/superpowers/specs/2026-11-30-subtitles-any-video-and-setup.md`

## Global Constraints

- Desktop (JVM) only. Android behavior unchanged (`rememberSubtitleGenerator()` stays null there).
- Every downloaded binary is pinned to an exact URL + sha256; mismatch fails the install.
- No new Gradle dependencies (zip via `java.util.zip`; no `.tar.xz`).
- UI copy is verbatim from the spec (sections 1–4).
- Docs URL constant: `https://jakepurple13.github.io/OtakuWorld/setup/animeworld/#generate-subtitles`.
- Every lazy item gets `Modifier.animateItem()`.
- Test command base: `./gradlew :animeworld:shared:jvmTest` (filter with `--tests`).
- Commit after each task. Branch: `worktree-desktop-subtitles`.

## Review Focus

1. Video folder is read-only (e.g. a mounted share) → track saved to the fallback folder and shown on the row, in the player and in Export. Test in Task 2.
2. User clicks "Install everything" twice, or opens the dialog again while installing → one install run, not two. Test in Task 5.
3. Downloaded ffmpeg on macOS/Linux lacks the execute bit → installer sets it; lookup finds it. Test in Task 3.
4. GUI app's PATH lacks `/opt/homebrew/bin` → `brew` found by absolute path. Test in Task 4.
5. One install fails (brew locked, HTTP 404) → that item shows Failed with the last output line; later items still install; retry works. Test in Task 5.

---

### Task 1: Generate on every library row

**Files:**
- Modify: `animeworld/shared/src/commonMain/kotlin/com/programmersbox/anime/shared/videos/DownloadRows.kt:165` (drop `&& item.isDownload`)
- Modify: `animeworld/shared/src/jvmMain/kotlin/com/programmersbox/anime/shared/videos/VideoLibrarySource.jvm.kt:190` (labels for all videos)
- Test: `animeworld/shared/src/jvmTest/kotlin/com/programmersbox/anime/shared/videos/VideoLibrarySourceTest.kt`

**Interfaces:**
- Produces: `SharedVideoContent.subtitleLabels` filled for `isDownload = false` rows too.

- [ ] **Step 1: Write the failing test** `otherVideoListsItsSidecarLabels`: an "other" folder holding `Movie.mkv` and `Movie.0.English.vtt` scans to a row with `isDownload == false` and `subtitleLabels == listOf("English")`. Follow the existing fixtures in this test file.
- [ ] **Step 2: Run** `./gradlew :animeworld:shared:jvmTest --tests "*VideoLibrarySourceTest*"`. Expected: FAIL (labels empty).
- [ ] **Step 3: Implement**: `subtitleLabels = OfflineSubtitles.find(file).map { it.lang }` for every row; remove `&& item.isDownload` from the menu condition.
- [ ] **Step 4: Run** the test again. Expected: PASS.
- [ ] **Step 5: Commit** `feat(anime): generate subtitles for any library video`.

### Task 2: Fallback folder for read-only video folders

**Files:**
- Create: `animeworld/shared/src/jvmMain/kotlin/com/programmersbox/anime/shared/subtitlegen/SubtitleFallbackDirs.kt`
- Modify: `.../downloads/OfflineSubtitles.kt`, `.../subtitlegen/GeneratedSidecars.kt`, `.../subtitlegen/DesktopSubtitleGenerator.kt`, `.../videos/VideoLibrarySource.jvm.kt`, `.../videoplayer/VideoPlayerUi.jvm.kt:124`, `.../videoexport/VideoExportManager.kt:85`, `animeworld/desktop/src/jvmMain/kotlin/com/programmersbox/desktop/main.kt` (Koin)
- Modify: `.../commonMain/.../subtitlegen/GenerateSubtitlesDialog.kt` (save-to line)
- Test: `animeworld/shared/src/jvmTest/kotlin/com/programmersbox/anime/shared/subtitlegen/GeneratedSidecarsTest.kt`

**Interfaces:**
- Produces: `class SubtitleFallbackDirs(root: File) { fun forVideo(video: File): File }` — `root/<sha256 of video.absolutePath, first 16 hex chars>`.
- Produces: `OfflineSubtitles.find(video: File, extraFolder: File? = null): List<KmpSubtitle>` — sidecars next to the video, then those for the same base name in `extraFolder`.
- Produces: `GeneratedSidecars.add(video: File, vtt: File, language: WhisperLanguage, fallbackFolder: File? = null): File` — writes next to the video when its folder is writable, else into `fallbackFolder` (created on demand); throws when neither works.
- Produces: `GenerateSubtitlesDialog(..., isDownload: Boolean, ...)` new param for the save-to line.

- [ ] **Step 1: Write the failing tests** in `GeneratedSidecarsTest`: `readOnlyFolderSavesToFallback` (video folder `setWritable(false)`; returned file's parent is the fallback; `OfflineSubtitles.find(video, fallback).map { it.lang } == listOf("English (generated)")`; restore writable in `finally`) and `writableFolderIgnoresFallback` (file lands next to the video; fallback dir not created).
- [ ] **Step 2: Run** `./gradlew :animeworld:shared:jvmTest --tests "*GeneratedSidecarsTest*"`. Expected: FAIL (no such parameter).
- [ ] **Step 3: Implement** the three interfaces. Decide writability with `folder.canWrite()` and also catch `IOException` from the move to retry in the fallback. Refactor `OfflineSubtitles` lookups to take `(folder, base)` so the fallback folder reuses them.
- [ ] **Step 4: Wire it**: Koin `single { SubtitleFallbackDirs(File(get<AppDirs>().getUserDataDir(), "generated-subtitles")) }`; pass `fallback.forVideo(file)` from the generator, library scan, player (`koinInject`) and `VideoExportManager.subtitlesFor`. In the dialog show the spec section 1 copy based on `isDownload`; pass `item.isDownload` from `ViewVideoScreen`.
- [ ] **Step 5: Run** `./gradlew :animeworld:shared:jvmTest --tests "*subtitlegen*" --tests "*videos*" --tests "*videoexport*"`. Expected: PASS.
- [ ] **Step 6: Commit** `feat(anime): save generated subtitles in the app folder when the video folder is read-only`.

### Task 3: FfmpegInstaller with shared pinned download

**Files:**
- Create: `animeworld/shared/src/jvmMain/kotlin/com/programmersbox/anime/shared/subtitlegen/PinnedDownload.kt`
- Create: `animeworld/shared/src/jvmMain/kotlin/com/programmersbox/anime/shared/subtitlegen/FfmpegInstaller.kt`
- Modify: `.../subtitlegen/WhisperCliInstaller.kt` (use `PinnedDownload.kt`), `.../videoexport/VideoExportManager.kt:58` (lookup order), `desktop/.../main.kt`
- Test: `animeworld/shared/src/jvmTest/kotlin/com/programmersbox/anime/shared/subtitlegen/FfmpegInstallerTest.kt`

**Interfaces:**
- Produces (PinnedDownload.kt): `suspend fun downloadVerified(client: OkHttpClient, url: String, part: File, onFraction: (Float) -> Unit): String` (returns sha256 hex, throttled progress as today) and `suspend fun moveIntoPlace(tmp: File, target: File, rename: (File, File) -> Boolean)` (current retry logic). `WhisperCliInstaller` keeps its public API; `WhisperCliInstallerTest` must pass unchanged.
- Produces: `data class FfmpegAsset(val url: String, val sha256: String, val version: String, val sizeLabel: String, val exeName: String)`; `fun ffmpegAsset(osName: String, arch: String): FfmpegAsset?`.
- Produces: `class FfmpegInstaller(installRoot: File, client: OkHttpClient, scope: CoroutineScope, asset: FfmpegAsset? = ffmpegAsset(os.name, os.arch))` with `val state: StateFlow<CliInstall>`, `fun install()`, `fun delete()`, `val asset`. Installs to `installRoot/<version>/<exeName>`; extracts the one zip entry whose last path segment equals `exeName`; calls `setExecutable(true)`.
- Produces: `VideoExportManager(..., installer: FfmpegInstaller? = null)`; `ffmpeg()` order: configured → Homebrew `ffmpeg-full` → installer's Ready file → PATH and usual dirs.

Pinned assets (resolve the redirect once, download, `shasum -a 256`, hard-code the versioned URL):
- Windows (any arch; x64 runs under emulation on arm64): `https://github.com/GyanD/codexffmpeg/releases/download/7.1.1/ffmpeg-7.1.1-essentials_build.zip`, `exeName = "ffmpeg.exe"`.
- macOS arm64 / x86_64, Linux amd64 / aarch64: the versioned URL that `https://ffmpeg.martin-riedl.de/redirect/latest/<macos|linux>/<arm64|amd64>/release/ffmpeg.zip` redirects to (e.g. `/download/macos/arm64/1795207104_9.1/ffmpeg.zip`), `exeName = "ffmpeg"`. If a combination has no build, return null (Manual).

- [ ] **Step 1: Write the failing tests** (mockwebserver3, zip built in the test like `testWhisperZip()`): `installsAndMarksExecutable` (zip entry `ffmpeg-7.1.1-essentials_build/bin/ffmpeg`; state ends `Ready`, file `canExecute()`), `checksumMismatchFails` (state `Failed("Download failed: checksum mismatch")`, no files left), `retryAfterFailureSucceeds`, `deleteReturnsToMissing`, and `assetTable` (`ffmpegAsset("Windows 11","aarch64")!!.exeName == "ffmpeg.exe"`, `ffmpegAsset("Mac OS X","aarch64")!!.exeName == "ffmpeg"`, `ffmpegAsset("SunOS","sparc") == null`).
- [ ] **Step 2: Run** `./gradlew :animeworld:shared:jvmTest --tests "*FfmpegInstallerTest*"`. Expected: FAIL (unresolved).
- [ ] **Step 3: Extract** `PinnedDownload.kt` from `WhisperCliInstaller`; run `--tests "*WhisperCliInstallerTest*"`. Expected: PASS unchanged.
- [ ] **Step 4: Implement** `FfmpegInstaller` and the asset table; wire Koin `single { FfmpegInstaller(File(userData, "ffmpeg"), OkHttpClient.Builder().followSslRedirects(false).build(), CoroutineScope(Dispatchers.IO + SupervisorJob())) }` and pass it to `VideoExportManager`.
- [ ] **Step 5: Run** `--tests "*FfmpegInstallerTest*" --tests "*WhisperCliInstallerTest*" --tests "*videoexport*"`. Expected: PASS.
- [ ] **Step 6: Commit** `feat(anime): download a pinned ffmpeg build`.

### Task 4: Homebrew runner

**Files:**
- Create: `animeworld/shared/src/jvmMain/kotlin/com/programmersbox/anime/shared/subtitlegen/Homebrew.kt`
- Test: `animeworld/shared/src/jvmTest/kotlin/com/programmersbox/anime/shared/subtitlegen/HomebrewTest.kt`

**Interfaces:**
- Consumes: `CommandRunner` (`DesktopSubtitleGenerator.kt:32`).
- Produces: `fun findBrew(candidates: List<File> = listOf(File("/opt/homebrew/bin/brew"), File("/usr/local/bin/brew"))): File?` (first executable) and `class Homebrew(val brew: File, private val runner: CommandRunner = ProcessCommandRunner) { suspend fun install(formula: String): Result<Unit> }` — runs `listOf(brew.path, "install", formula)`; non-zero exit → `Result.failure(IOException(<last non-blank line> ?: "brew exited with code N"))`.

- [ ] **Step 1: Write the failing tests**: `findsBrewByAbsolutePath` (temp file with exec bit in the second candidate is returned; non-executable file ignored), `installRunsBrewInstall` (fake runner records `["<brew>","install","ffmpeg"]`, returns 0 → success), `failureCarriesLastLine` (runner emits "Error: Another active Homebrew process is already in progress.", returns 1 → failure message equals that line).
- [ ] **Step 2: Run** `--tests "*HomebrewTest*"`. Expected: FAIL.
- [ ] **Step 3: Implement** `Homebrew.kt`.
- [ ] **Step 4: Run** `--tests "*HomebrewTest*"`. Expected: PASS.
- [ ] **Step 5: Commit** `feat(anime): run brew install for subtitle tools`.

### Task 5: Setup model + DesktopSubtitleSetup

**Files:**
- Create: `animeworld/shared/src/commonMain/kotlin/com/programmersbox/anime/shared/subtitlegen/SubtitleSetup.kt`
- Create: `animeworld/shared/src/jvmMain/kotlin/com/programmersbox/anime/shared/subtitlegen/DesktopSubtitleSetup.kt`
- Modify: `SubtitleGenerator.kt` (add `val setup: SubtitleSetup`), `DesktopSubtitleGenerator.kt` (constructor param `setup`), `desktop/.../main.kt`
- Test: `animeworld/shared/src/jvmTest/kotlin/com/programmersbox/anime/shared/subtitlegen/DesktopSubtitleSetupTest.kt`

**Interfaces:**
- Produces (common):
  ```kotlin
  enum class SetupTool { Ffmpeg, WhisperCli, Model }
  sealed interface InstallMethod {
      data class Download(val sizeLabel: String) : InstallMethod
      data class Homebrew(val formula: String) : InstallMethod
      data object Manual : InstallMethod
  }
  sealed interface ToolState {
      data object Missing : ToolState
      data class Installing(val fraction: Float?) : ToolState   // null = indeterminate (brew)
      data class Ready(val location: String) : ToolState
      data class Failed(val message: String) : ToolState
  }
  data class ToolStatus(val tool: SetupTool, val name: String, val state: ToolState, val method: InstallMethod)
  enum class GuideOs { Mac, Windows, Linux }
  interface SubtitleSetup {
      val tools: StateFlow<List<ToolStatus>>   // always Ffmpeg, WhisperCli, Model in that order
      val os: GuideOs
      fun installAll()
      fun recheck()
  }
  val List<ToolStatus>.canGenerate: Boolean    // Ffmpeg and WhisperCli are Ready
  ```
- Produces (jvm): `class DesktopSubtitleSetup(scope: CoroutineScope, os: GuideOs, brew: Homebrew?, findFfmpeg: suspend () -> File?, ffmpegInstaller: FfmpegInstaller?, findWhisper: suspend () -> File?, whisperInstaller: WhisperCliInstaller?, model: StateFlow<ModelSummary>, downloadModel: suspend ((Float) -> Unit) -> Unit) : SubtitleSetup`. Method rules are the spec section 2 table (brew present + Mac → Homebrew for ffmpeg `"ffmpeg"` and whisper `"whisper-cpp"`; else installer asset non-null → Download(asset.sizeLabel); else Manual; model always Download(model.sizeLabel)). Model `name` = `"${summary.name} model"`.
- `installAll()` installs non-Ready, non-Manual tools in order, one at a time; a call while a run is active does nothing; a failure sets that tool `Failed` and continues; ends with `recheck()`. Koin wires `findFfmpeg = { get<VideoExportManager>().ffmpeg() }`, `findWhisper = { resolveWhisperCli(get(), get()) }`, `downloadModel = { get<WhisperModelStore>().ensureSelected(it) }`.

- [ ] **Step 1: Write the failing tests** with fake lambdas/installers (mockwebserver3 for installers, fake `CommandRunner` for brew): `macWithBrewUsesHomebrew`, `macWithoutBrewMarksWhisperManual`, `windowsDownloadsBoth`, `linuxMarksWhisperManual`, `installAllRunsInOrderAndSkipsManual` (records order `ffmpeg, model`), `installAllTwiceRunsOnce` (second call during run doesn't start a second brew/download), `failureContinuesToNextTool` (ffmpeg brew exits 1 → `Failed(<last line>)`, model still installs), `recheckFlipsToReady` (find lambda starts returning a file), `canGenerateNeedsFfmpegAndWhisper`.
- [ ] **Step 2: Run** `--tests "*DesktopSubtitleSetupTest*"`. Expected: FAIL.
- [ ] **Step 3: Implement** `SubtitleSetup.kt`, `DesktopSubtitleSetup.kt`, add `setup` to `SubtitleGenerator`/`DesktopSubtitleGenerator`, wire Koin (`GuideOs` from `os.name`; `brew = if (Mac) findBrew()?.let(::Homebrew) else null`).
- [ ] **Step 4: Run** `--tests "*subtitlegen*"`. Expected: PASS (existing generator tests updated only for the new constructor param).
- [ ] **Step 5: Commit** `feat(anime): subtitle setup checklist model`.

### Task 6: Setup panel UI + Generate dialog

**Files:**
- Create: `animeworld/shared/src/commonMain/kotlin/com/programmersbox/anime/shared/subtitlegen/SubtitleSetupPanel.kt`
- Create: `animeworld/shared/src/commonMain/kotlin/com/programmersbox/anime/shared/subtitlegen/InstallGuide.kt`
- Modify: `GenerateSubtitlesDialog.kt`, `.../videos/ViewVideoScreen.kt:173-192`
- Test: `animeworld/shared/src/commonTest/kotlin/com/programmersbox/anime/shared/subtitlegen/InstallGuideTest.kt`, `.../SetupButtonLabelTest.kt`

**Interfaces:**
- Consumes: Task 5 types.
- Produces: `data class GuideStep(val text: String, val command: String?)`; `fun installGuide(os: GuideOs): List<GuideStep>` (spec section 3, verbatim commands); `const val SUBTITLE_SETUP_DOCS_URL = "https://jakepurple13.github.io/OtakuWorld/setup/animeworld/#generate-subtitles"`.
- Produces: `fun setupButtonLabel(tools: List<ToolStatus>): String?` — null when nothing installable is missing; "Install everything" when all missing items are installable; else "Install N of M".
- Produces: `@Composable fun SubtitleSetupPanel(tools: List<ToolStatus>, os: GuideOs, onInstallAll: () -> Unit, onRecheck: () -> Unit, modifier: Modifier = Modifier)` — internal state toggles checklist ⇄ guide (`AnimatedContent`, slide+fade). Checklist rows: status dot (ring Missing, dashed Manual, spinner/progress Installing, check Ready), name, one-line description or state, trailing method label or "How to install". All ready → "✓ Ready to generate subtitles". Guide: OS `SecondaryTabRow`, steps with Copy (`LocalClipboard`), the checklist, "← Install from the app", "Check again", "Full guide" (`LocalUriHandler` → docs URL).
- Dialog: new params `setup: List<ToolStatus>, os: GuideOs, onInstallAll: () -> Unit, onRecheck: () -> Unit`; shows the panel when `!setup.all { it.state is ToolState.Ready }`; confirm button enabled only when `setup.canGenerate`.

- [ ] **Step 1: Write the failing tests**: `InstallGuideTest` — mac contains command `"brew install ffmpeg whisper-cpp"`, windows contains `"winget install Gyan.FFmpeg"`, linux contains a command starting `"git clone https://github.com/ggml-org/whisper.cpp"`. `SetupButtonLabelTest` — all missing & installable → "Install everything"; whisper Manual + ffmpeg/model missing → "Install 2 of 3"; only Manual missing → null.
- [ ] **Step 2: Run** `./gradlew :animeworld:shared:jvmTest --tests "*InstallGuideTest*" --tests "*SetupButtonLabelTest*"`. Expected: FAIL.
- [ ] **Step 3: Implement** the files above and pass `generator.setup` state/callbacks from `ViewVideoScreen`.
- [ ] **Step 4: Run** the tests. Expected: PASS. Then `./gradlew :animeworld:desktop:compileKotlinJvm`. Expected: BUILD SUCCESSFUL.
- [ ] **Step 5: Commit** `feat(anime): setup checklist and install guide in the generate dialog`.

### Task 7: Settings status card, ffmpeg row, Export download

**Files:**
- Modify: `animeworld/shared/src/jvmMain/kotlin/com/programmersbox/anime/shared/subtitlegen/GeneratedSubtitlesSettings.jvm.kt`
- Modify: `animeworld/shared/src/jvmMain/kotlin/com/programmersbox/anime/shared/videoexport/VideoExportScreen.kt:373-385`

**Interfaces:**
- Consumes: `SubtitleGenerator.setup` (Koin), `FfmpegInstaller`, `SubtitleSetupPanel`, `AnimeDesktopSettings.ffmpegPath`.

- [ ] **Step 1: Status card** at the top of the section with spec section 4 copy; "Set up…" opens an `AlertDialog` hosting `SubtitleSetupPanel` (Close button).
- [ ] **Step 2: ffmpeg location row** modeled on the whisper-cli row (lines 166–230): shows the resolved path, " · downloaded by AnimeWorld" for the installer's file, progress while installing, Choose… / Use automatic / Download now; after any change call `setup.recheck()`.
- [ ] **Step 3: Export card**: add `Button("Download ffmpeg")` → `installer.install()`, show progress, bump `ffmpegLookup` when state becomes `Ready`.
- [ ] **Step 4: Run** `./gradlew :animeworld:desktop:compileKotlinJvm :animeworld:shared:jvmTest`. Expected: BUILD SUCCESSFUL, tests PASS.
- [ ] **Step 5: Commit** `feat(anime): subtitle setup in settings and ffmpeg download in export`.

### Task 8: Docs site Set up + Tools sections

**Files:**
- Create: `docs/setup/index.md`, `docs/setup/animeworld.md`, `docs/setup/mangaworld.md`, `docs/setup/novelworld.md`, `docs/setup/otakuworld.md`, `docs/tools/ffmpeg.md`, `docs/tools/whisper.md`, `docs/tools/ollama.md`
- Move: `docs/small-model.md` → `docs/tools/model-files.md` (`git mv`, fix links)
- Delete: `docs/desktop-addons.md` (fold its table into `setup/index.md`)
- Modify: `zensical.toml` (nav + `pymdownx.tabbed.alternate_style = true`), links in `docs/ai.md`, `docs/install.md`, `docs/faq.md`, `docs/index.md`

**Interfaces:**
- Produces: heading `## Generate subtitles` in `docs/setup/animeworld.md` (anchor `generate-subtitles` used by the app).

- [ ] **Step 1: Nav**: insert after "Using the apps": `{ "Set up" = [ Setup overview, AnimeWorld, MangaWorld, NovelWorld, OtakuWorld ] }`, `{ "Tools" = [ ffmpeg, whisper.cpp, Ollama, AI model files ] }`; remove "Desktop add-ons" and "Use a small AI model".
- [ ] **Step 2: Write pages** following the docs mockup: app pages = lead, "What you need" table, numbered steps, `=== "macOS"` tabs, `!!! tip`/`!!! warning` Problems. Facts come from existing docs (`ai.md`, `extensions.md`, `sync.md`, `install.md`) and spec section 3; MangaWorld translation: Android needs the full build (noFirebase lacks ML Kit), desktop uses Ollama or a custom server. Non-technical voice, no in-app wiring details. ffmpeg and whisper.cpp appear only on the AnimeWorld page and their own Tools pages (each says "Used by AnimeWorld on desktop only"); the MangaWorld, NovelWorld and OtakuWorld pages never mention them (no code in those apps uses either tool). The overview's tool table lists only AnimeWorld under "Used by" for both.
- [ ] **Step 3: Build** `pip install zensical==0.1.4 && zensical build --strict` (or the command in `.github/workflows/docs.yml`). Expected: no broken-link warnings.
- [ ] **Step 4: Commit** `docs: per-app setup and tools pages`.

### Task 9: Hand verification

- [ ] **Step 1:** `./gradlew :animeworld:desktop:run`. Check: ⋮ on an "Other videos" row shows Generate; dialog checklist on this Mac (brew present → Homebrew labels); Install everything completes; Generate produces a CC tag; player shows "English (generated)"; Settings card and ffmpeg row; Export "Download ffmpeg".
- [ ] **Step 2:** Read-only folder: `chmod a-w` a test folder with a short video, generate, confirm the track plays; `chmod u+w` after.
- [ ] **Step 3:** Report remaining unverified items (Windows, Linux, Intel Mac) to the user.
