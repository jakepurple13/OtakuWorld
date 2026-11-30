# ffmpeg

A free program that reads and converts video and audio. Used by AnimeWorld on desktop only.

## What it does

| App                  | Feature                                                                            |
|----------------------|------------------------------------------------------------------------------------|
| AnimeWorld (desktop) | Reads the audio for [Generate subtitles](../setup/animeworld.md#generate-subtitles) |
| AnimeWorld (desktop) | Converts videos for [Export](../setup/animeworld.md#export-videos)                 |

## Let the app install it

When a feature needs ffmpeg and can't find it, AnimeWorld offers to install it:

- **Generate subtitles:** the setup checklist's **Install everything** button.
- **Export:** the **Download ffmpeg** button on the Export screen.
- **Settings › Subtitles › ffmpeg location:** **Download now**.

The download buttons fetch a copy (about 30–90 MB, depending on your computer) into the app's own
folder. The ffmpeg location row then says **downloaded by AnimeWorld**. On a Mac with Homebrew,
the setup checklist installs ffmpeg with Homebrew instead.

## Install it yourself

=== "macOS"

    ```bash
    brew install ffmpeg
    ```

    !!! note "Burning subtitles into exports"
        Homebrew's plain `ffmpeg` can't draw subtitles onto the picture. Install `ffmpeg-full`
        instead if you want burned-in subtitles:

        ```bash
        brew install ffmpeg-full
        ```

=== "Windows"

    ```powershell
    winget install Gyan.FFmpeg
    ```

    Restart AnimeWorld afterwards.

=== "Linux"

    ```bash
    sudo apt install ffmpeg
    ```

    Fedora: `sudo dnf install ffmpeg`. Arch: `sudo pacman -S ffmpeg`.

## Use your own copy

In **Settings › Subtitles**, click **Choose…** next to **ffmpeg location** and pick the program.
Export and subtitles both use it. **Use automatic** goes back to finding it by itself.
