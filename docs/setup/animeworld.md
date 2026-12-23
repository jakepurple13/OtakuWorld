# AnimeWorld setup

AnimeWorld plays and downloads episodes with nothing extra. These features need a little setup.

## What you need

| Feature                                      | Where               | Needs                                                                                       |
|----------------------------------------------|---------------------|---------------------------------------------------------------------------------------------|
| [Generate subtitles](#generate-subtitles)    | Desktop             | [ffmpeg](../tools/ffmpeg.md), [whisper.cpp](../tools/whisper.md), and a speech model (the app downloads it) |
| [Export videos](#export-videos)              | Desktop             | [ffmpeg](../tools/ffmpeg.md)                                                                |
| [Upscaling](#upscaling)                      | Android and desktop | A phone or computer that can run it (the app checks)                                        |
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

## Upscaling

Upscaling makes low-resolution video look sharper while it plays. It is off by default.

Open **Settings › Behavior › Content & Reading › Player › Upscaling**. On desktop, it is in the Player group of the Play settings. Pick one mode:

- **Off** plays video at its own resolution. No extra GPU work.
- **FSR** is light. It sharpens edges after scaling and works on any video.
- **Anime4K** is heavy. It rebuilds line art for anime and works best on 720p video and lower.

The setting has a sample picture with a divider. Drag the divider to compare the original with the upscaled look.

Anime4K uses more battery on phones and can drop frames on older ones. If playback stutters, switch to FSR or Off.

### Change it while you watch

Tap the sparkle button in the top bar of the player. A small panel lists the three modes. Pick one and the new picture wipes in. On a phone, if the episode started with upscaling Off, turning it on restarts the player at the same spot instead: the video rebuffers for a moment, with no wipe. Tap **Upscaling settings** to open the full setting without leaving the video. Your place in the episode is kept.

On desktop you can also:

- Press `U` to switch to the next mode. A message on the video shows the mode.
- Right-click the video and open **Upscaling** in the menu.

Press `?` in the player to see all shortcuts. The list includes `U` ("Change upscaling").

### Why it can be greyed out

AnimeWorld checks what your phone or computer can do.

- If it can't run upscaling, the setting is greyed out and stays Off. The sparkle button is hidden.
- On some phones, only Anime4K is unavailable. FSR still works.
- HDR video plays without upscaling.

Your choice is saved. If you later use a device that can run it, your saved choice applies.

## AI features

TL;DR summaries, note writing tools, mood suggestions, and update summaries use an AI model on
your own device. The setup is the same for every app:

- **Android:** phones with Gemini Nano need nothing. Other phones need an
  [AI model file](../tools/model-files.md): download one, or add your own, in
  **Settings › Integrations › AI**.
- **Desktop:** install [Ollama](../tools/ollama.md).

On Android, update summaries need Gemini Nano or your own model file for now.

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
