# whisper.cpp

A free program that turns speech into text on your own computer. Used by AnimeWorld on desktop
only, for [Generate subtitles](../setup/animeworld.md#generate-subtitles). The part AnimeWorld runs
is called **whisper-cli**.

## What it needs

- **whisper-cli**, the program itself.
- **A speech model**. AnimeWorld downloads it for you. Pick one in **Settings › Subtitles ›
  Generated subtitles**. Bigger models are more accurate but slower and take more disk space.
- **[ffmpeg](ffmpeg.md)**, to read the audio out of the video.

## Let the app install it

The setup checklist in **Generate subtitles…** (or **Settings › Subtitles › Generated subtitles ›
Set up…**) installs whisper-cli on:

- **Windows:** AnimeWorld downloads the official whisper.cpp build into its own folder. You can
  also click **Download now** next to **whisper-cli location** in **Settings › Subtitles**.
- **Macs with Homebrew:** AnimeWorld runs `brew install whisper-cpp` for you.

On **Linux** and on **Macs without Homebrew**, the app can't install it. Install it yourself
(below).

## Install it yourself

=== "macOS"

    1. Install [Homebrew](https://brew.sh) if you don't have it.
    2. Open Terminal and run:

        ```bash
        brew install whisper-cpp
        ```

=== "Windows"

    Download `whisper-bin-x64.zip` from the
    [whisper.cpp releases](https://github.com/ggml-org/whisper.cpp/releases) and unzip it
    anywhere.

=== "Linux"

    ```bash
    git clone https://github.com/ggml-org/whisper.cpp
    cd whisper.cpp
    cmake -B build
    cmake --build build -j --config Release
    ```

    The program is `build/bin/whisper-cli`.

Back in AnimeWorld, click **Check again**.

## Use your own copy

In **Settings › Subtitles**, click **Choose…** next to **whisper-cli location** and pick the
program. **Use automatic** goes back to finding it by itself.

You can also add your own whisper.cpp model file (`.bin`) with **Add model file…** in the same
section.

## Good to know

- whisper can only translate into English. To get subtitles in the spoken language, set **To** to
  that language (or **Same as spoken**).
- Nothing is uploaded. Everything runs on your computer, so long videos take a while on older
  computers.
