package com.programmersbox.anime.shared.subtitlegen

const val SUBTITLE_SETUP_DOCS_URL = "https://jakepurple13.github.io/OtakuWorld/setup/animeworld/#generate-subtitles"

/** One step of the install guide; [command] gets a Copy button. */
data class GuideStep(val text: String, val command: String?)

val GuideOs.label: String
    get() = when (this) {
        GuideOs.Mac -> "macOS"
        GuideOs.Windows -> "Windows"
        GuideOs.Linux -> "Linux"
    }

/** How to install ffmpeg and whisper-cli by hand on [os]. */
fun installGuide(os: GuideOs): List<GuideStep> = when (os) {
    GuideOs.Mac -> listOf(
        GuideStep(
            "Install Homebrew if you don't have it. Open Terminal and paste:",
            "/bin/bash -c \"\$(curl -fsSL https://raw.githubusercontent.com/Homebrew/install/HEAD/install.sh)\""
        ),
        GuideStep("Install ffmpeg and whisper.cpp:", "brew install ffmpeg whisper-cpp"),
        GuideStep("Come back here and press Check again. AnimeWorld downloads the speech model itself.", null),
    )

    GuideOs.Windows -> listOf(
        GuideStep("Open PowerShell and install ffmpeg:", "winget install Gyan.FFmpeg"),
        GuideStep(
            "Download whisper-bin-x64.zip from the whisper.cpp releases page and unzip it anywhere.",
            "https://github.com/ggml-org/whisper.cpp/releases"
        ),
        GuideStep("Press Check again. If whisper-cli isn't found, use Choose… in Settings › Subtitles and pick whisper-cli.exe.", null),
    )

    GuideOs.Linux -> listOf(
        GuideStep("Install ffmpeg with your package manager:", "sudo apt install ffmpeg"),
        GuideStep(
            "Build whisper.cpp:",
            "git clone https://github.com/ggml-org/whisper.cpp\ncd whisper.cpp\ncmake -B build\ncmake --build build -j --config Release"
        ),
        GuideStep("Press Check again, or pick build/bin/whisper-cli with Choose… in Settings › Subtitles.", null),
    )
}
