# Set up extra features

The apps work as soon as you install them. Some features need a helper program or an AI model
first. Pick your app to see what it can use and how to set each feature up.

## What each app can set up

| App                                 | Feature                                                    | Where               | Needs                                   |
|-------------------------------------|------------------------------------------------------------|---------------------|-----------------------------------------|
| [AnimeWorld](animeworld.md)         | [Generate subtitles](animeworld.md#generate-subtitles)    | Desktop             | ffmpeg, whisper.cpp, a speech model     |
| [AnimeWorld](animeworld.md)         | [Export videos](animeworld.md#export-videos)              | Desktop             | ffmpeg                                  |
| [AnimeWorld](animeworld.md)         | [AI features](animeworld.md#ai-features)                  | Android and desktop | Android: Gemini Nano or a model file. Desktop: Ollama |
| [AnimeWorld TV](animeworld-tv.md)   | [Link your phone](animeworld-tv.md#link-your-phone)       | Android TV          | AnimeWorld on an Android phone, on the same Wi-Fi |
| [AnimeWorld TV](animeworld-tv.md)   | [Link your computer](animeworld-tv.md#from-your-computer) | Android TV and desktop | AnimeWorld for Desktop, on the same network |
| [AnimeWorld TV](animeworld-tv.md)   | [AI features](animeworld-tv.md#ai-features)               | Android TV          | A TV with 4 GB of memory, and an AI model |
| [MangaWorld](mangaworld.md)         | [Translate titles and descriptions](mangaworld.md#translate-titles-and-descriptions) | Android and desktop | Android: the full build. Desktop: nothing (built-in), or Ollama or your own server |
| [MangaWorld](mangaworld.md)         | [AI features](mangaworld.md#ai-features)                  | Android and desktop | Android: Gemini Nano or a model file. Desktop: Ollama |
| [NovelWorld](novelworld.md)         | [Chapter recaps](novelworld.md#chapter-recaps)            | Android and desktop | An AI model                             |
| [OtakuWorld](otakuworld.md)         | [Install extensions](otakuworld.md#install-extensions)    | Android and desktop | Nothing extra                           |

## What each tool is for

You don't need any of these. They unlock extra features.

| Tool                                      | Used by                                  | Can the app install it?                                                    |
|-------------------------------------------|------------------------------------------|----------------------------------------------------------------------------|
| [ffmpeg](../tools/ffmpeg.md)              | AnimeWorld (subtitles and export)        | **Yes**, on every desktop                                                  |
| [whisper.cpp](../tools/whisper.md)        | AnimeWorld (subtitles)                   | **Yes** on Windows, and on Macs with Homebrew. **No** on Linux or on Macs without Homebrew |
| [Ollama](../tools/ollama.md)              | AI features, and optional translation on desktop | **No**, install it yourself                                                |
| [AI model file](../tools/model-files.md)  | AI features on Android                   | **Yes**, download it in the app, or add your own file                      |

The video player is built in. You don't need to install VLC.
