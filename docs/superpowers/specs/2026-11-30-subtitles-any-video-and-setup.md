# Subtitles for any video + one-step setup (AnimeWorld desktop)

Approved 2026-11-30 from two mockups:
- App: https://claude.ai/artifact/6or5UTaToYEcsQSpjfJoUT (v2)
- Docs site: https://claude.ai/artifact/EhRd5HpEDekhbqyvwVx8qi

Builds on the 2026-11-05 subtitle generation feature (PR #2671).

## 1. Generate subtitles on every library row

- "Generate subtitles…" shows in the ⋮ menu of every row in the Downloads/Videos screen, including
  "Other videos on this computer". Today it is hidden unless `item.isDownload`.
- Other videos show their subtitle labels (CC tag) like downloads. The player already reads
  sidecars for any local file through `OfflineSubtitles.find`.
- The generated track is saved next to the video. If that folder can't be written to, it is saved
  in AnimeWorld's own folder (`<userData>/generated-subtitles/<hash of video path>/`) and found
  from there by the library, player, and export.
- The dialog shows where the file goes: downloads say "Saved with the download, beside its other
  subtitles."; other videos say "Saved next to the video. If that folder is read-only, AnimeWorld
  keeps it in its own subtitle folder instead."

## 2. Setup checklist (in the Generate dialog and in Settings)

Three items, in this order: **ffmpeg** ("Reads the audio track"), **whisper-cli** ("Turns speech
into text"), **<selected model name> model** ("Speech model").

Each item has an install method decided by the computer:

| Computer | ffmpeg | whisper-cli | Model |
|---|---|---|---|
| macOS with Homebrew | Homebrew `brew install ffmpeg` | Homebrew `brew install whisper-cpp` | Download |
| macOS without Homebrew | Download (pinned zip) | Manual | Download |
| Windows | Download (pinned zip) | Download (existing pinned b5454 zip) | Download |
| Linux | Download (pinned zip) | Manual | Download |

- When anything is missing, the dialog shows the checklist with a button: "Install everything"
  when every missing item can be installed, else "Install N of M". Items install one after
  another. A failed item shows its error and the rest still install.
- Manual items show a "How to install" link. "Show me how instead" opens the guide.
- Generate is enabled only when ffmpeg and whisper-cli are ready. The model may still download on
  the first run, as today.
- When everything is ready the card reads "Ready to generate subtitles".

## 3. Install guide

- Tabs for macOS, Windows, Linux; starts on the running OS. Each command has a Copy button.
  - macOS: install Homebrew (`/bin/bash -c "$(curl -fsSL https://raw.githubusercontent.com/Homebrew/install/HEAD/install.sh)"`), then `brew install ffmpeg whisper-cpp`, then Check again.
  - Windows: `winget install Gyan.FFmpeg`; download `whisper-bin-x64.zip` from
    https://github.com/ggml-org/whisper.cpp/releases and unzip; Check again, or Choose… in
    Settings › Subtitles.
  - Linux: `sudo apt install ffmpeg`; build whisper.cpp
    (`git clone https://github.com/ggml-org/whisper.cpp` / `cd whisper.cpp` / `cmake -B build` /
    `cmake --build build -j --config Release`); Check again, or choose `build/bin/whisper-cli`.
- The live checklist sits under the steps. "Check again" looks the tools up again. "← Install from
  the app" goes back. A "Full guide" link opens
  https://jakepurple13.github.io/OtakuWorld/setup/animeworld/#generate-subtitles

## 4. Settings › Subtitles

- At the top of "Generated subtitles": a status card. Not ready: "Subtitle generation isn't set
  up" + "N of 3 missing" + "Set up…" (opens the checklist/guide in a dialog). Ready: "Ready to
  generate subtitles".
- An "ffmpeg location" row next to the existing "whisper-cli location" row, editing the existing
  `ffmpegPath` setting (shared with Export): Choose…, Use automatic, Download now, and shows
  "downloaded by AnimeWorld" for the app's copy.
- The Export screen's "ffmpeg wasn't found" card gets a "Download ffmpeg" button.

## 5. Docs site

New nav sections between "Using the apps" and "Cloud sync":
- **Set up**: Setup overview, AnimeWorld, MangaWorld, NovelWorld, OtakuWorld. Each app page has a
  "What you need" table, steps, OS tabs, and a Problems section.
- **Tools**: ffmpeg, whisper.cpp, Ollama, AI model files. App pages link here.
- `desktop-addons.md` is replaced by these pages; `small-model.md` becomes Tools › AI model files.
