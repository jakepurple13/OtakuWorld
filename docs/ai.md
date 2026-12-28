# On-device AI

Some features use an AI model that runs on your own device: TL;DR summaries, note writing
tools, mood suggestions, update summaries, and novel chapter recaps. Nothing is sent to a cloud
service.

- **Android:** uses Gemini Nano on phones that have it (such as recent Pixels). Otherwise, download
  Qwen3 or Qwen3 Light, or add your own model file, in **Settings › Integrations › AI**.
- **Desktop:** uses Ollama. Install it, then pick a model in **Settings › Integrations › AI**.
- **AnimeWorld TV:** on TVs with 4 GB of memory, download a model in **Settings › AI and
  translation**. See [AI features](setup/animeworld-tv.md#ai-features).

On Android, update summaries and the daily overview's AI text need Gemini Nano or your own model
file for now. Qwen3 and Qwen3 Light don't write them.

If no AI is set up, the AI buttons simply don't appear. You can turn every AI feature off in
**Settings › Integrations › AI**.

To choose a model on Android, see
[Which model should I pick?](tools/model-files.md#which-model-should-i-pick). For Ollama, see
[Ollama](tools/ollama.md). Each app's [setup page](setup/index.md) lists what its AI features need.
