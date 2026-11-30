# MangaWorld setup

MangaWorld reads and downloads chapters with nothing extra. These features need a little setup.

## What you need

| Feature                                                                   | Where   | Needs                                                                 |
|---------------------------------------------------------------------------|---------|-----------------------------------------------------------------------|
| [Translate titles and descriptions](#translate-titles-and-descriptions)  | Android | The full build (`-release.apk`)                                       |
| [Translate titles and descriptions](#translate-titles-and-descriptions)  | Desktop | [Ollama](../tools/ollama.md), or your own AI server                   |
| [AI features](#ai-features)                                               | Android and desktop | An AI model                                               |

## Translate titles and descriptions

=== "Android"

    Translation runs on your phone and works offline once a language is downloaded.

    1. Make sure you installed the full build, `mangaworld-release.apk`. The no-firebase build
       can't translate. See [Download & install](../install.md).
    2. Open **Settings › Integrations › View Translation Models** and pick the language to translate into.
    3. Download the languages you want for offline use. A language you haven't downloaded
       downloads on Wi-Fi the first time you need it.

=== "Desktop"

    The desktop app translates with an AI model running on your computer.

    1. Install [Ollama](../tools/ollama.md) and download a model, or start your own
       OpenAI-compatible server (such as LM Studio, llama.cpp, or vLLM).
    2. Open **Settings › Integrations › View Translation Models**.
    3. Pick **Ollama** or **Custom**, then pick the model and the language to translate into.
    4. Type something in the test box and click **Translate** to check it works.

## AI features

TL;DR summaries, note writing tools, mood suggestions, and update summaries use an AI model on
your own device. The setup is the same for every app:

- **Android:** phones with Gemini Nano need nothing. Other phones can import an
  [AI model file](../tools/model-files.md).
- **Desktop:** import an [AI model file](../tools/model-files.md), or install
  [Ollama](../tools/ollama.md).

See [On-device AI](../ai.md) for more.

## Problems

!!! warning "There's no translate option on Android"
    You have the no-firebase build. Translation only works in the full build. The two builds are
    separate apps, so make a backup in **Settings › Backup & Restore** before you switch.

!!! warning "Translation on desktop does nothing"
    Make sure Ollama (or your own server) is running, then try the test box in
    **Settings › Integrations › View Translation Models**.
