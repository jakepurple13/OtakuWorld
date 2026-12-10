# Desktop built-in offline translator (Bergamot) — design

Status: approved in conversation 2026-12-10. Prior work: Bergamot was built and then removed in November 2026.
- Spike notes: `git show 7928f22e1^:docs/superpowers/notes/2026-11-06-bergamot-runtime.md`
- Code removed in: `7928f22e1`
- Pinned builds: `518e986c9`
- CMake 4 fix: `770ec3b59`

## Why

The desktop app's translation (page translation in MangaWorld, descriptions in both apps) needs Ollama or a custom OpenAI-compatible server today. The user wants desktop to work **with no extra AI assistant**: pick a target language, download once, translate offline. That is what Android has with ML Kit.

## Goals

- A built-in offline engine on desktop: Mozilla's Bergamot (Firefox Translations), the native `translator-cli` plus Firefox's models.
- It works on **macOS (arm64, x64), Linux x64 and Windows x64 from day one**.
- **Bergamot is the default engine.** Users who already set up Ollama or Custom keep their choice:
  - The stored engine stays as it is when it is Ollama with a model set, or Custom with a server model set.
  - Otherwise Bergamot becomes the engine.
  - The old stored value "Bergamot", which reads as Ollama today, reads as Bergamot again.
- Downloads happen on first use and their sizes are shown:
  - the translator program for this OS (once)
  - the model files for each language direction
- The page-translation setup sheet shows these downloads as steps. The four-step chip shows a download step with an MB count, the same as the Android language-pack step.
- The desktop Translation settings page:
  - gets a Bergamot engine card again
  - lists the downloaded directions with their sizes
  - lets the user delete any direction, and the program

## Non-goals

- Running Bergamot as WASM in the JVM. The Chicory route was tried and rejected; the spike notes say why.
- Android: it keeps ML Kit.
- A long-running translator process or a C++ driver. One process per call is fine for now (see Speed).
- Translation quality tuning, or glossaries.

## Anti-goals (failure even if it "works")

- Windows ships without the built-in engine, or with a "not available" message.
- The app downloads models before the user asks to translate.
- A user's working Ollama or Custom setup is silently switched to Bergamot.
- The translator program is used without its sha256 checked against a pinned value.

## Constraints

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

## Approaches considered

1. **Bergamot native CLI per OS** — **chosen.** It gives the best ja/zh/ko → en quality for its size: about 55 MB per direction, and 0.1–0.4 s per call. The cost is that we maintain native builds, and Windows is unproven.
2. Opus-MT ONNX models on the ONNX Runtime we already ship. No native build, but bigger (75–150 MB per direction), weaker ja/ko → en, and it needs a tokenizer and a decoder written in Kotlin.
3. A small LLM such as Gemma on LiteRT-LM. Best at slang and context, but a 1–3 GB download and slower.

## Decided

- Approach 1.
- Windows on day one.
- Bergamot is the default engine, with the migration rule under Goals.
- One `translator-cli` process per bubble. This keeps the approved per-bubble progress badges.
- English pivot for pairs that have no direct model.
- Shrink the Linux build (try ruy SGEMM in place of static OpenBLAS; it is 38 MB today).

## Order and gates

1. **Windows build first.**
   - Restore the CI workflow, then get the windows-x64 leg to compile, link and translate ja → en, smoke-tested on the Windows runner.
   - If MSVC fails, try clang-cl, then MinGW-w64.
   - **Gate:** if no toolchain gives a working Windows binary, stop and report back before any other task.
2. Publish `bergamot-cli-<next>` with all 4 platforms (and the smaller Linux build), then pin them.
3. Restore the runtime, the model store with pivot routing and the engine, using the spike code from git history as the base.
4. Engine card, default and migration, and model management on the settings page.
5. Page-translation setup: download steps for the program and the models, with an MB count in the chip.
6. Licences screen.

## Branch and publishing (user answered 2026-12-10)

- **Branch:** a separate branch stacked on `worktree-lemon-mtl`. It needs the four-step chip (`835726744`) and the setup sheet. Its PR goes up after the page-translation PR. *(Claude's call.)*
- **The user approved:**
  - pushing the Bergamot branch and `bergamot-cli-*` tags to GitHub
  - letting CI create the pre-releases
  - cleaning up test pre-releases and tags afterwards, keeping only the final pinned `bergamot-cli-<version>`

  The builder runs CI and publishes. It doesn't stop at "workflow ready".

## Left to the builder

- How to restore the November code from history: cherry-pick or rewrite onto the current module layout. The code moved during the kmpuiviews split.
- Timeouts per call.
- The cache layout under the app data directory.
- The copy on the engine card. Match the existing Ollama and Custom cards.
- Whether a `bergamot-cli` version bump re-downloads the program automatically. Proposed: yes, when the pinned sha256 changes.
