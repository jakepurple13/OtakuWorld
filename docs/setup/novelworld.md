# NovelWorld setup

NovelWorld reads chapters with nothing extra, once you have an extension. On Android and
desktop it also runs plugins made for LNReader. See [LNReader plugins](../extensions.md#lnreader-plugins).

These features need a little setup.

## What you need

| Feature                           | Where               | Needs       |
|-----------------------------------|---------------------|-------------|
| [Chapter recaps](#chapter-recaps) | Android and desktop | An AI model |
| [AI features](#ai-features)       | Android and desktop | An AI model |

## Chapter recaps

A chapter recap is a short "Previously" bar at the top of each chapter that reminds you what
happened before.

1. Set up an AI model (see [AI features](#ai-features) below).
2. Open a chapter. The recap shows at the top.
3. To turn it off, open the reader's settings and switch off **Chapter recap**.

## AI features

Chapter recaps, TL;DR summaries, note writing tools, and update summaries use an AI model on your
own device. The setup is the same for every app:

=== "Android"

    Phones with Gemini Nano (such as recent Pixels) need nothing. On other phones, download an
    [AI model file](../tools/model-files.md), or add your own, in **Settings › Integrations › AI**.

    Update summaries need Gemini Nano or your own model file for now.

=== "Desktop"

    Install [Ollama](../tools/ollama.md), then pick a model in **Settings › Integrations › AI**.

See [On-device AI](../ai.md) for more.

## Problems

!!! warning "There's no Chapter recap switch"
    No AI model is ready yet. Check **Settings › Integrations › AI**.
