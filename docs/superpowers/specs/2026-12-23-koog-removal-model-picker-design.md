# Koog removal and AI model picker

Date: 2026-12-23. Mockup: https://claude.ai/artifact/PUQ1jVSBGbBbZpxY4VCWV1 (layout C).

## Why

- The Gemma 4 models the app offers (2.5 GB and up) are too heavy for most phones.
- JetBrains stopped developing Koog on 2026-12-03, and it has no direct replacement.
- The current picker is two dropdowns, both labelled "Select AI Provider", plus one API key shared by
  every provider.

## Goals

- On-device AI that runs on an ordinary 8 GB phone, with a lighter choice below that.
- No Koog code or dependency anywhere in the repo.
- One clear screen for choosing a model: Qwen3, Qwen3 Light, your own file, or Gemini Nano.
- A docs page that says which model to pick, with measured numbers.

Non-goals: cloud providers, a replacement chat, more than one imported file, NPU model builds, iOS.

It would be a failure if a phone that uses AI today silently loses it on update, or if a crash while
loading a model makes the app crash again every time.

## Decided by the user

- Drop the AI Helper chat and the custom scraper.
- Layout C: tiles on top, one details panel below.
- Models: Qwen3 1.7B recommended, Qwen3 0.6B as "Light", plus the user's own `.litertlm` file.
- Model stats and advice go on the docs site.

The user asked whether desktop LiteRT-LM can go too. The answer was yes, and this design removes it.

## Approaches considered

| Choice | Options | Picked |
|---|---|---|
| AI Helper chat | Rewrite its tools, memory and structured replies without Koog; or drop it | Drop. The rewrite was the largest part of the work |
| Picker | A: cards on the AI page. B: row and sheet. C: tiles and details | C. Best for comparing size and memory |
| Phone model | Qwen3 0.6B, Qwen3.5 0.8B, Qwen3 1.7B | 1.7B, with 0.6B as Light. 0.8B got facts wrong even with reworded prompts |
| Desktop | Keep LiteRT-LM and move to Java 25; or Ollama only | Ollama only |

## Test results behind the choice

Nothing A001 (MT6878, 7.6 GB RAM, Android 16), LiteRT-LM 0.21.0, thinking off, 2026-12-23. One run of
ten app prompts per column.

| | 0.6B int4, CPU | 1.7B int4, CPU | 1.7B int4, GPU |
|---|---|---|---|
| Load | 4.2 s | 7.4 s | 12.9 s |
| Time per answer | 1.3 to 5.6 s | 7.5 to 31.9 s | 3.9 to 11.5 s |
| Peak memory (VmHWM) | 1.65 GB | 2.41 GB | 2.29 GB |

0.6B on the GPU: load 6.1 s, peak 2.05 GB, no better text, so it stays on the CPU.

- 1.7B follows instructions for moods and list names. 0.6B returned up to 14 moods and repeated titles.
- 1.7B still got facts wrong in the update summary and daily overview on the GPU.
- Reworded prompts fixed those facts for 1.7B on a Mac CPU (two runs). On the phone they
  were not enough, see the release check below.

## Phone check of the finished app

Nothing A001, Android 16, 2026-12-23, MangaWorld noFirebase debug at 2e982df21. This is a different run from the
one above, so the numbers differ.

| | Load | First word | Full "Try it" answer | Peak memory | Weight cache |
|---|---|---|---|---|---|
| Qwen3, fast mode | about 9 s | 2 to 4 s when loaded | about 19 s from cold | 2.39 to 2.49 GB | 865 MB |
| Qwen3, slower mode | part of the first word | 18 to 20 s from cold | about 50 s | 2.49 GB | 974 MB |
| Qwen3 Light, slower mode | 3 to 4 s | not noted | about 9 s from cold | 1.68 GB | 339 MB |
| Own file (0.8B), slower mode | about 3 s | not noted | about 10 s | 1.77 GB | not noted |

LiteRT-LM writes the weight cache next to the model. Qwen3 takes 1.84 GB with the cache of fast mode, and took
2.82 GB with both caches. The app now counts the cache in its space check and deletes the cache of the mode a model
no longer uses.

### Release check of facts

2026-12-23, same phone. Five sample days and five sample update sets per model, one wrong fact fails an answer.

| | Wrong answers | Failed samples | Time per answer |
|---|---|---|---|
| Qwen3, fast mode | 3 of 10 | day 4, updates 3, updates 4 | 3.6 to 22.3 s |
| Qwen3 Light, slower mode | 8 of 10 | all but day 2 and updates 3 | 1.5 to 9 s |

- Both fail, so both use the numbers-only daily overview and hide the update summary.
- Two more samples with anime: each model got the day wrong and the updates right.
- Qwen3 gave the same text, letter for letter, in a second run. Qwen3 Light ran once.
- Updates 4 has a single update, which the app never sends to a model. Without it, Qwen3 still fails.
- Moods worked, but the app dropped some because of an "and" or a full stop. That is fixed.
- List names were poor with both models for a list of sports manga.

### Not tested

- Mobile data (the phone had no SIM), and too little storage for the weight cache.
- A real low-memory kill, and the notice that suggests Qwen3 Light after it.
- An automatic AI feature after a crash. Only the stored flag was checked.
- Picking a file by hand, and Cancel in the download notification.
- A phone with Gemini Nano, AnimeWorld, NovelWorld, and a release build while it runs.
- A backup from a real older version, and an app update that clears a turned-off model.
- The fixes made after this check.

## Android

### Models

| | Qwen3 (recommended) | Qwen3 Light |
|---|---|---|
| Repo | `litert-community/Qwen3-1.7B` | `litert-community/Qwen3-0.6B` |
| File | `Qwen3-1.7B_dynamic_wi4b32_afp32.litertlm` | `Qwen3-0.6B_dynamic_wi4b32_afp32.litertlm` |
| Size | 977,184,032 bytes | 343,490,560 bytes |
| Revision | `3e71fdc616e563401dead2e0992fbf39c79390f6` | `8d42ab5f1db14cad987fac57aeb17d070f9e180d` |
| SHA-256 | `2a72330b504a6596d53a2c00923c57173b10f1b83e6a541213ffec08d1fc5de8` | `bf1aba9ce8d963124407353c6aa4cbf72eba78db21ae133de983eac672ce83e0` |
| Backend | GPU, then CPU | CPU |

Both are Apache 2.0 and need no sign-in. Download from the pinned revision, not `main`, because these
repos replace files under the same name.

Your own model runs on the CPU, as imported files do today, so a working setup meets no new crash path.

Runtime: `com.google.ai.edge.litertlm:litertlm-android:0.21.0`, used directly, behind an interface: its classes are
Java 25 bytecode and unit tests run on 21. It ships only `arm64-v8a` and `x86_64` libraries, so on 32-bit installs the
three file-based tiles say "Not supported on this phone" and offer no download. Every conversation passes
`ThinkingConfig(false)`. The manifest declares `libvndksupport.so` and `libOpenCL.so` as optional native
libraries.

### Which model is recommended

- Total memory of 7,000,000,000 bytes or more: Qwen3. This matches phones sold as 8 GB (the test phone
  reports 7.76 billion).
- Below that: Qwen3 Light.
- Below 4,000,000,000 bytes: Light, with the "May not run on this phone" warning. Download stays possible.
- A phone with Gemini Nano: Nano is in use from the start and nothing needs downloading.

The 8 GB line is an estimate from one phone.

### Picker

Approved mockup of the whole page: https://claude.ai/artifact/QLPvzHJ4QrtN9GaVfbAbfX

It replaces the Engine card on Settings › Integrations › AI. The feature switches below it stay the same, but are dimmed
until a model is ready. The "Summary engine" row under Daily overview goes away.

- Tiles: Gemini Nano (only on phones that have it), Qwen3, Qwen3 Light, Your own model. Each shows its name,
  size and state. Tiles sit two per row. With three tiles, "Your own model" takes the full width of the second row.
- Tapping a tile selects it for viewing only. The details panel shows type, download size, memory while
  running, what it is good and weak at, and its actions.
- Actions by state: Download or Choose file; progress with Cancel; checking; Use this model, Try it, Remove
  (and Replace for the user's file); error with a way to retry.
- One model is in use at a time. Several can stay on the phone.
- A new model becomes the one in use only after it passes a load check. Until then the old one keeps working.
- Removing the model in use switches to another ready one, or to none.
- The "Prefer" buttons go away. The picked model is the preference. If it stops being ready, the first ready
  one runs instead, in tile order.
- Motion: spring on tile corner shape, `AnimatedContent` in the panel, `animateContentSize` for its height.

### Downloads

- WorkManager job with a progress notification, so it survives leaving the app.
- Resumes a partial file. Checks free space first (rest of the download, weight cache and reserve), then SHA-256, then loads the model once.
- On a metered connection, confirm first and show the size.
- Uses its own staging folder, never listed as a model. The importer deletes its `.import` folder on every start and
  after every import, which would destroy a partial download.

### Running a model

- Keep the loaded engine for 60 seconds after the last answer. Unload it sooner when the app goes to the
  background or Android reports memory pressure.
- If the GPU fails to start, use the CPU and remember that for the model.
- A native crash cannot be caught. Write a marker before each GPU load and clear it after the first answer. If
  the marker is still there at the next load, use the CPU. If the CPU load also left a marker, mark the model
  as not working on this phone and stop loading it until the user taps Try it.
  On Android 11 and later, check the process exit reason first: a swipe-away or low-memory kill is not a model crash.
- One generation at a time, as today.

### What the user sees after a crash

Approved mockup: https://claude.ai/artifact/7kcpDWkFKGutLemVoWQ3Cd

- The app says "fast mode" for GPU and "slower mode" for CPU.
- One in-app banner per crash, the next time the app opens. It never blocks the screen.
- AI never starts by itself after a crash. It waits for a tap.
- Crash in the check after a download: the AI page offers "Test slower mode".
- Crash in fast mode later: the banner says the model will use slower mode from now on. The panel shows "Running in slower
  mode" with "Try fast mode again".
- Crash in slower mode too: the model is turned off. If another model is ready, the app switches to it and says so.
  Otherwise the AI page offers Qwen3 Light, "Try again anyway" and Remove.
- Killed for low memory: the model is not blamed. After the second time, suggest Qwen3 Light once.
- An app update clears the turned-off state.

### Prompts

- Nano and Ollama keep their current prompts.
- LiteRT-LM models, the user's own file included, get reworded prompts for moods, list names, update summary and daily overview: plain
  sentences instead of JSON, a hard limit, and facts already worked out by the app.
- Do not use worked examples that the model can copy. 0.6B returned the example answers word for word.
- The app keeps only moods from its list, at most 3, and drops suggested list names that match a title.
- Release check, on the Nothing phone: five sample days and five sample update sets per Qwen model. If any
  answer states a wrong fact, that model uses the numbers-only text for the daily overview and hides the
  update summary. The user's own file is not checked, so both features stay available with it, as today.

## Desktop

- Ollama is the only AI engine, called directly over HTTP. The Local model engine and file import go away.
- This also removes a likely v34.0.0 bug: LiteRT-LM 0.20.1 needs Java 25 and the desktop apps build on 21. It
  crashed that way in a test runner; it was not reproduced in the released app.
- The AI page lists the installed Ollama models with their sizes, one selectable. It keeps today's messages for
  "not running" and "no model".
- It uses the Ollama address already set for translation. The AI model choice stays separate from translation's.

## Removed

- `:kmpuiviews:koogintegration` and `:kmpuiviews:koogintegration:customscraper`, with their DI, routes, settings
  search entries, the "Koog" settings row, Langfuse keys and version catalog entries.
- `ProviderEngine` and the Summary engine screen. The daily overview uses the model in use, or numbers only when
  its AI switch is off.
- `AiHelperRoutes`, the navgraph entries and the commented-out Koog code in `GenericMangaDesktop.kt`.
- Build workarounds that exist only for Koog (the jansi excludes, the jackson notes). Check each one before
  removing it.

## Moving existing users over

- Gemma files already on the device (`.litertlm` files whose name starts with "gemma", imported ones included, plus their
  weight cache) are deleted on first start. The user decided this: Gemma barely runs on most phones.
- If that leaves no ready model, a one-time banner says Gemma was removed and opens the AI page. Importing a Gemma file
  again afterwards still works.
- Any other existing `.litertlm` file becomes "Your own model" and stays in use. With several, use the one selected in AI
  Helper, else the newest.
- Any other model files, and desktop's old imported file, show as "Unused model files" with their size and a
  Remove button.
- "Prefer Nano" becomes Nano. "Prefer Gemma" becomes the remaining file, if any. Automatic becomes Nano if ready, else the
  existing file.
- Daily overview's separate engine choice is dropped. "Numbers only" turns its AI switch off, so nobody gets AI text
  they had declined. A Nano or Gemma choice there is ignored in favor of the AI page's choice.
- Someone who used a cloud provider there gets a one-time banner saying it was removed, with a button to the AI page.
- Restoring an old backup writes the old settings and API key back, so run the same move and key deletion after every
  restore. A picked model whose file is missing counts as not ready.
- Desktop: if AI Helper used Ollama, its model carries over.
- The stored provider API key is deleted on first start, since nothing can use or show it any more.
- Stored values named `Gemma` (engine preference, cached daily summary) must still load.
- Saved AI recommendations are deleted, with their database, DAO, backup section and account statistic. The user decided
  this, since only the chat could show them. Restoring an old backup skips that section without an error.

## Docs

- `docs/tools/model-files.md`: new "Which model should I pick?" section with the results table, a good at / weak at
  line per model, advice by phone memory, and the test phone and date. Remove the Gemma 3 1B advice and desktop import.
- `docs/ai.md`, `docs/tools/ollama.md`, setup pages, both READMEs, `TELEMETRY.md` and `CHANGELOG.md`: update every
  mention of AI Helper, Koog, Gemma and desktop import.
- Ships with the app change, so the steps match the screen.

## Done when

- No Koog reference remains outside old specs, plans, changelog history and generated baseline profiles.
- All three Android apps and all three desktop apps build, and unit tests pass.
- `ci/module-graph.json` is regenerated.
- On the Nothing phone: download, cancel, resume, switch, remove, import, GPU fallback and the upgrade from an
  existing file all work, and the prompt release check has a result for both Qwen models.

## Left to the builder

Class names and module placement (features must not depend on each other), how the picked model is stored, how many
pull requests, and exact wording. Unit tests cover model recommendation, migration, crash markers and fallback order.

## Appendix: reworded prompts from the Mac test

Starting points, not final text. Two of them used worked examples, which 0.6B copied; the final versions must not. The
sample inputs were written by hand, so code that turns the app's data into these sentences is still needed.

**Moods** (system)

```text
You pick moods for a story. Choose the 3 moods that fit best, using only words from the list. Reply with exactly 3 lines and nothing else.
```

The input is the title, description and mood list, ending with `The 3 best moods:`. The test version added an example
reply (`dark`, `tense`, `epic`).

**List names** (system)

```text
You invent a short name for a reader's collection. Describe the theme. Never use a title from the list. Reply with 3 names, one per line.
```

The test version added an example with sports titles and names. For 1.7B the current app prompt gave better names than
this one, so keep the current prompt there.

**Update summary** (system, then input)

```text
You tell a reader about new chapters. Write 2 short sentences. First say which title got the most new chapters. Then mention the others by name.
```

```text
Blue Lock got 4 new chapters.
Dandadan got 2 new chapters.
One Piece got 1 new chapter.
Frieren got 1 new chapter.
```

**Daily overview** (system, then input)

```text
You write a friendly recap of what someone read yesterday. Write 2 sentences, starting with "You". Use only the facts given.
```

```text
Read 9 chapters in total.
Blue Lock: read 7 chapters, Chapter 320 to Chapter 326. Not caught up yet.
Frieren: read 2 chapters, Chapter 147 to Chapter 148. Caught up.
New chapters are out for One Piece and Dandadan.
```
