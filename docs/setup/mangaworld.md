# MangaWorld setup

MangaWorld reads and downloads chapters with nothing extra. These features need a little setup.

## What you need

| Feature                                                                   | Where   | Needs                                                                 |
|---------------------------------------------------------------------------|---------|-----------------------------------------------------------------------|
| [Translate titles and descriptions](#translate-titles-and-descriptions)  | Android | The full build (`-release.apk`)                                       |
| [Translate titles and descriptions](#translate-titles-and-descriptions)  | Desktop | Nothing: the built-in translator downloads on first use. Or [Ollama](../tools/ollama.md), or your own AI server |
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

    The desktop app has a built-in offline translator (Firefox's translation engine). It is
    the default and needs no setup.

    - The first time you translate, the app downloads the translator (about 7–12 MB) and the
      models for that language pair (about 55 MB per pair). After that it works without internet.
    - Pairs without a direct model go through English, for example Japanese → Spanish uses
      Japanese → English, then English → Spanish.
    - See and delete what's downloaded in **Settings › Integrations › View Translation Models**,
      on the **Built-in** card.

    To use an AI model instead:

    1. Install [Ollama](../tools/ollama.md) and download a model, or start your own
       OpenAI-compatible server (such as LM Studio, llama.cpp, or vLLM).
    2. Open **Settings › Integrations › View Translation Models**.
    3. Pick **Ollama** or **Custom**, then pick the model and the language to translate into.
    4. Type something in the test box and click **Translate** to check it works.

    If you already had Ollama with a model, or Custom with a server model, the app keeps using it.

## Mark downloads as read

Open **Settings › Behavior › Content & Reading › Details** and find **When downloading**, below **Show Download Button**.

- **Keep unread** (the default) leaves a chapter alone when you download it.
- **Mark as read** marks a chapter read when its download finishes. A download that fails is never marked. A chapter you already read keeps its read time.

A downloaded chapter you open from **Downloads** is also marked read when you reach its end or move to the next chapter.

Sources you use in incognito are never marked.

Downloads made before this update aren't marked. They don't have the small `.otaku.json` file that links a download to its chapter. MangaWorld removes that file with the download and cleans up any leftovers on its own (weekly on Android, at launch on desktop).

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

!!! warning "There's no translate option on Android"
    You have the no-firebase build. Translation only works in the full build. The two builds are
    separate apps, so make a backup in **Settings › Backup & Restore** before you switch.

!!! warning "Translation on desktop does nothing"
    With **Ollama** or **Custom**, make sure Ollama (or your own server) is running, then try the
    test box in **Settings › Integrations › View Translation Models**.

!!! warning "\"The offline translator couldn't start on this computer\""
    The built-in translator runs on macOS (Apple silicon and Intel), Windows x64, and Linux x64.
    If it can't start, pick **Ollama** or **Custom** in
    **Settings › Integrations › View Translation Models**.

!!! warning "The first translation is slow or fails offline"
    The built-in translator downloads itself and the language pair's models the first time.
    Connect to the internet once, then it works offline. Retry if the download stopped.
