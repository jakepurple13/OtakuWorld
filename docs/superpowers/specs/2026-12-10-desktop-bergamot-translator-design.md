# Desktop built-in offline translator (Bergamot) — design

Status: approved in conversation 2026-12-10. **Revised 2026-12-14:** the engine is a JNI library loaded in-process, not a `translator-cli` program (user: no CLI). The glue is a C++ shim, and the library is downloaded on first use.

Prior work: Bergamot was built and then removed in November 2026.
- Spike notes: `git show 7928f22e1^:docs/superpowers/notes/2026-11-06-bergamot-runtime.md`
- Code removed in: `7928f22e1`
- Pinned builds: `518e986c9`
- CMake 4 fix: `770ec3b59`

## Why

The desktop app's translation (page translation in MangaWorld, descriptions in both apps) needs Ollama or a custom OpenAI-compatible server today. The user wants desktop to work **with no extra AI assistant**: pick a target language, download once, translate offline. That is what Android has with ML Kit.

The user does not want a separate command-line program for this. The engine runs inside the app through JNI.

## Goals

- A built-in offline engine on desktop: Mozilla's Bergamot (Firefox Translations), as a native library called through JNI, plus Firefox's models.
- It works on **macOS (arm64, x64), Linux x64 and Windows x64 from day one**.
- **Bergamot is the default engine.** Users who already set up Ollama or Custom keep their choice:
  - The stored engine stays as it is when it is Ollama with a model set, or Custom with a server model set.
  - Otherwise Bergamot becomes the engine.
  - The old stored value "Bergamot", which reads as Ollama today, reads as Bergamot again.
- Downloads happen on first use and their sizes are shown:
  - the Bergamot library for this OS (once)
  - the model files for each language direction
- The page-translation setup sheet shows these downloads as steps. The four-step chip shows a download step with an MB count, the same as the Android language-pack step.
- The desktop Translation settings page:
  - gets a Bergamot engine card again
  - lists the downloaded directions with their sizes
  - lets the user delete any direction, and the library

## Non-goals

- A command-line program (`translator-cli`) or any other separate process.
- A Rust wrapper. The glue is C++.
- Bundling the library in the installers.
- Running Bergamot as WASM in the JVM. The Chicory route was tried and rejected; the spike notes say why.
- Java's FFM API. The desktop apps run on JDK 21, where FFM is not final.
- Android: it keeps ML Kit.
- Translation quality tuning, or glossaries.

## Anti-goals (failure even if it "works")

- Windows ships without the built-in engine, or with a "not available" message.
- The app downloads models before the user asks to translate.
- A user's working Ollama or Custom setup is silently switched to Bergamot.
- The library is loaded without its sha256 checked against a pinned value.
- A bad model file, bad input or a C++ exception crashes the app. Errors cross JNI as Java exceptions.

## Constraints

- **Source:**
  - `mozilla/translations` at a pinned commit, `inference/` (Bergamot v0.6.0 or later).
  - Use its C++ API (`TranslationModel`, `BlockingService` or the current equivalent). `inference/src/app/translator_cli.cpp` shows how to drive it.
  - Patches from the spike must stay or be re-checked: zlib `fdopen`, sentencepiece `constexpr`, marian `-Wno-error`, arm64 defines at the root, `CMAKE_POLICY_VERSION_MINIMUM=3.5` as an env var, and `-DUSE_DOXYGEN=OFF`.
- **JNI shim:**
  - One C++ file (plus its CMake target) in the repo, built in the same CMake job as Bergamot.
  - It produces one shared library per platform: `libbergamot_jni.dylib`, `libbergamot_jni.so`, `bergamot_jni.dll`.
  - All of Bergamot's dependencies are linked statically. The download is a single file with no other DLLs or dylibs beside it.
  - Small surface: load a model for a direction from its files, translate a string, free a model.
  - Every entry point catches C++ exceptions and throws a Java exception instead.
  - The Kotlin side declares the matching `external` functions and loads the library with `System.load` from the app data directory.
- **Builds:**
  - Built in our CI (`.github/workflows/bergamot-jni.yml`, based on the old `bergamot-cli.yml`).
  - CI smoke test on every platform: load the library from a JVM and translate ja → en.
  - Published as a pre-release tagged `bergamot-jni-<version>`, created with `--prerelease --latest=false`.
  - The app pins a URL, sha256 and size per platform. The pre-release filters (`isToolRelease`, `selectStable`, `selectNightly`) must also ignore these tags.
- **Loading:**
  - The library loads once per app run. A new pinned sha256 downloads the new library; it is used from the next launch, because a loaded JNI library cannot be unloaded.
  - macOS: the app has no hardened runtime today, so a downloaded dylib loads. If signing with hardened runtime is ever turned on, it needs `com.apple.security.cs.disable-library-validation`.
- **Models:**
  - Index: Firefox Remote Settings `translations-models` (`https://firefox-settings-attachments.cdn.mozilla.net/` + `attachment.location`). Use the highest `version` per pair, and check each file against `attachment.hash`.
  - Each direction has a model, a lex, and either one shared vocab or a src/trg vocab pair.
  - Loaded models stay in memory between calls. Keep at most 2 directions loaded, so a pivot pair stays warm, and free the least recently used one.
- **Pairs:** any → any goes through English when there is no direct model, for example ja → es is ja → en, then en → es.
- **Text handling:** keep the `spaceBetweenSentences()` fix for glued sentences after `。`, along with its unit tests.
- **Calls and cancellation:**
  - One translate call per bubble, which keeps the approved per-bubble progress badges.
  - Native calls run on a background dispatcher, never on Main.
  - A native call cannot be stopped part way. Cancellation is checked before each call, and the result of a cancelled call is dropped.
- **Licences:**
  - The engine is MPL-2.0, with MIT parts; credit it on the licences screen.
  - Check the Firefox models' licence before shipping, and credit it too. If the licence doesn't allow this use, stop and tell the user.
- **Module:** `:kmpuiviews:feature:translation`, `jvmMain`. It is shared by the MangaWorld and AnimeWorld desktop apps. Page translation's `engineReady` check comes from `DesktopTranslationSettings.isEngineConfigured()`, which must count Bergamot.

## Approaches considered

### Engine

1. **Bergamot** — **chosen.** It gives the best ja/zh/ko → en quality for its size: about 55 MB per direction, and 0.1–0.4 s per call. The cost is that we maintain native builds, and Windows is unproven.
2. Opus-MT ONNX models on the ONNX Runtime we already ship. No native build, but bigger (75–150 MB per direction), weaker ja/ko → en, and it needs a tokenizer and a decoder written in Kotlin.
3. A small LLM such as Gemma on LiteRT-LM. Best at slang and context, but a 1–3 GB download and slower.

The user looked at Bergamot alternatives and wrappers on 2026-12-14 and kept Bergamot.

### How the app calls Bergamot

1. `translator-cli`, one process per call. This was the first design. The user rejected it: no CLI.
2. **JNI with a C++ shim** — **chosen.** It uses Bergamot's own C++ API with one toolchain. Models stay loaded between calls. The cost: a native crash would take the app down, so the shim must turn every error into a Java exception.
3. JNI with a Rust wrapper. It needs cargo and a cxx bridge on 4 platforms on top of the C++ build that is still needed, for little gain.

### How the library reaches users

1. **Downloaded on first use, sha256 pinned** — **chosen.** This matches the whisper-cli installer and the setup sheet's download step. Installers stay the same size for users of Ollama or Custom.
2. Bundled in every installer. No download step, but every MangaWorld and AnimeWorld installer grows by about 15–40 MB. CI packaging would also need the Bergamot build in all 4 OS legs.

## Decided

- Bergamot, called in-process through a C++ JNI shim (user, 2026-12-14).
- The library is downloaded on first use (user, 2026-12-14).
- Windows on day one.
- Bergamot is the default engine, with the migration rule under Goals.
- One translate call per bubble.
- English pivot for pairs that have no direct model.
- Shrink the Linux build (try ruy SGEMM in place of static OpenBLAS; it is 38 MB today).

## Order and gates

1. **Windows build first.**
   - Write the shim and the workflow. Then get the windows-x64 leg to compile, link, load from a JVM and translate ja → en on the Windows runner.
   - If MSVC fails, try clang-cl, then MinGW-w64.
   - **Gate:** if no toolchain gives a working Windows library, stop and report back before any other task.
2. Publish `bergamot-jni-<next>` with all 4 platforms (and the smaller Linux build), then pin them.
3. Restore the model store with pivot routing and the engine, using the spike code from git history as the base. The engine calls the JNI functions in place of the process runner.
4. Engine card, default and migration, and model management on the settings page.
5. Page-translation setup: download steps for the library and the models, with an MB count in the chip.
6. Licences screen.

## Branch and publishing

- **Branch:** a new branch from `develop`. The page-translation work it needs (four-step chip, setup sheet) is merged. *(Claude's call, 2026-12-14; the old note said to stack on `worktree-lemon-mtl`.)*
- **The user approved (2026-12-10, still holds for the renamed tags):**
  - pushing the Bergamot branch and its release tags to GitHub
  - letting CI create the pre-releases
  - cleaning up test pre-releases and tags afterwards, keeping only the final pinned `bergamot-jni-<version>`

  The builder runs CI and publishes. It doesn't stop at "workflow ready".

## Left to the builder

- How to restore the November code from history: cherry-pick or rewrite onto the current module layout. The code moved during the kmpuiviews split.
- The exact JNI function signatures, and how a model handle is passed (a `long` pointer is fine).
- The cache layout under the app data directory.
- The copy on the engine card. Match the existing Ollama and Custom cards.
- Whether the macOS library is one universal dylib or one per arch.
