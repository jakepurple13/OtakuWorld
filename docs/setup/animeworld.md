# AnimeWorld setup

AnimeWorld plays and downloads episodes with nothing extra. These features need a little setup.

## What you need

| Feature                                      | Where               | Needs                                                                                       |
|----------------------------------------------|---------------------|---------------------------------------------------------------------------------------------|
| [Generate subtitles](#generate-subtitles)    | Desktop             | [ffmpeg](../tools/ffmpeg.md), [whisper.cpp](../tools/whisper.md), and a speech model (the app downloads it) |
| [Export videos](#export-videos)              | Desktop             | [ffmpeg](../tools/ffmpeg.md)                                                                |
| [AI features](#ai-features)                  | Android and desktop | An AI model                                                                                 |

## Generate subtitles

AnimeWorld can write subtitles for any video in your library, downloaded or not. It runs on your
computer, so nothing is uploaded.

1. Open **Downloads**, click **⋮** on a video, and choose **Generate subtitles…**
2. If something is missing, the dialog shows a setup checklist. Click **Install everything**.
   If the app can't install one of the items on your computer, that item shows a
   **How to install** link instead. See [Install it yourself](#install-it-yourself) below.
3. Pick the spoken language (**From**) and the subtitle language (**To**), then click
   **Generate**. A bar under the video shows progress. Long movies take a while on older
   computers.

The first time, AnimeWorld also downloads the speech model. You can pick a different model in
**Settings › Subtitles**. Bigger models are more accurate but slower.

!!! tip
    You can do this setup ahead of time in **Settings › Subtitles › Generated subtitles ›
    Set up…**

### Install it yourself

If the app can't install something on your computer, or you'd rather do it yourself:

=== "macOS"

    1. Install [Homebrew](https://brew.sh) if you don't have it.
    2. Open Terminal and run:

        ```bash
        brew install ffmpeg whisper-cpp
        ```

    3. Back in AnimeWorld, click **Check again**.

=== "Windows"

    1. Open PowerShell and install ffmpeg:

        ```powershell
        winget install Gyan.FFmpeg
        ```

    2. Download `whisper-bin-x64.zip` from the
       [whisper.cpp releases](https://github.com/ggml-org/whisper.cpp/releases) and unzip it.
    3. Back in AnimeWorld, click **Check again**. If whisper-cli still isn't found, open
       **Settings › Subtitles**, click **Choose…** next to **whisper-cli location**, and pick
       `whisper-cli.exe`.

=== "Linux"

    1. Install ffmpeg:

        ```bash
        sudo apt install ffmpeg
        ```

    2. Build whisper.cpp:

        ```bash
        git clone https://github.com/ggml-org/whisper.cpp
        cd whisper.cpp
        cmake -B build
        cmake --build build -j --config Release
        ```

    3. Back in AnimeWorld, click **Check again**, or open **Settings › Subtitles**, click
       **Choose…** next to **whisper-cli location**, and pick `build/bin/whisper-cli`.

More detail: [ffmpeg](../tools/ffmpeg.md) · [whisper.cpp](../tools/whisper.md)

## Export videos

Export turns a downloaded episode into a normal video file, with subtitles inside or burned in.
Open **Downloads**, click **⋮** on an episode, and choose **Export…**

Export needs [ffmpeg](../tools/ffmpeg.md). If it isn't found, the Export screen offers
**Download ffmpeg**.

## Mark downloads as watched

Open **Settings › Behavior › Content & Reading › Details** and find **When downloading**, below **Show Download Button**.

- **Keep unread** (the default) leaves an episode alone when you download it.
- **Mark as watched** marks an episode watched when its download finishes. A download that fails is never marked. An episode you already watched keeps its watched time.

AnimeWorld marks an episode watched once 90% of it has played, whether you stream it or play the download, on Android and desktop.

Sources you use in incognito are never marked.

Downloads made before this update aren't marked. They don't have the small `.otaku.json` file that links a download to its episode. AnimeWorld removes that file with the download and cleans up any leftovers on its own (weekly on Android, at launch on desktop).

## AI features

TL;DR summaries, note writing tools, mood suggestions, and update summaries use an AI model on
your own device. The setup is the same for every app:

- **Android:** phones with Gemini Nano need nothing. Other phones can import an
  [AI model file](../tools/model-files.md).
- **Desktop:** import an [AI model file](../tools/model-files.md), or install
  [Ollama](../tools/ollama.md).

See [On-device AI](../ai.md) for more.

## Problems

!!! warning "\"ffmpeg not found\" after installing it"
    Restart AnimeWorld so it finds the new program, or set its location in
    **Settings › Subtitles › ffmpeg location**.

!!! warning "Subtitles are in the wrong language"
    Set **From** to the spoken language instead of **Detect automatically**. whisper can only
    translate into English.

!!! warning "The app can't install whisper-cli"
    On Linux, and on Macs without Homebrew, you have to install it yourself. Follow
    [Install it yourself](#install-it-yourself).
