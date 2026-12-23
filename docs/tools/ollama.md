# Ollama

A free program that runs AI models on your own computer. MangaWorld, AnimeWorld, and NovelWorld
use it on desktop for the AI features and for translation. Nothing is sent to a cloud service.

## What it does

| Feature                                                                      | Apps            |
|------------------------------------------------------------------------------|-----------------|
| [AI features](../ai.md) (TL;DR, note writing tools, recaps, and more)        | All apps, desktop |
| [Translation](../setup/mangaworld.md#translate-titles-and-descriptions)      | All apps, desktop |

On Android, use Gemini Nano or an [AI model file](model-files.md) instead. On desktop, Ollama is
the only way to run the AI features.

## Install it

The app can't install Ollama for you.

1. Download Ollama from [ollama.com](https://ollama.com/download) and install it.
2. Download a model. Open Terminal (or PowerShell on Windows) and run, for example:

    ```bash
    ollama pull qwen3
    ```

    Bigger models give better results but need more memory and run slower.

3. Leave Ollama running. The apps can only use it while it's running.

## Use it in the app

- **AI features:** open **Settings › Integrations › AI**. It lists your installed models with
  their sizes. Pick one. If you install a model while the page is open, click **Refresh**. The app
  uses the same Ollama address as translation.
- **Translation:** open **Settings › Integrations › View Translation Models**, pick **Ollama**,
  then pick the model. The app looks for Ollama at `http://localhost:11434`, its usual address.

## Problems

!!! warning "\"Ollama isn't running\""
    Start the Ollama app, then go back to the settings page.
