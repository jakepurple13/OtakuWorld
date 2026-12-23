# AI model files

On Android, the AI features run on **Gemini Nano** or on a model file stored inside the app. The
app downloads the file for you, or you can use your own. No model comes with the app.

Desktop apps don't use model files. They use [Ollama](ollama.md).

## Which model should I pick?

Start with the model the app marks **Recommended**. It depends on your phone:

- **Your phone has Gemini Nano:** use it. You don't download anything yourself, but Android may
  still be downloading it. The AI page tells you.
- **8 GB of memory or more:** **Qwen3**.
- **Less than 8 GB:** **Qwen3 Light**.
- **Less than 4 GB:** **Qwen3 Light**, but the app warns **May not run on this phone**. You can
  still download it.
- **32-bit phones:** model files are **Not supported on this phone**.

The 8 GB line is an estimate from tests on one phone.

| Model       | Download | Space on the phone | Memory while running | Good at                   | Weak at                      |
|-------------|----------|--------------------|----------------------|---------------------------|------------------------------|
| Qwen3       | 977 MB   | About 1.9 GB       | About 2.3 GB         | Moods, list names, grammar | Exact facts, speed           |
| Qwen3 Light | 343 MB   | About 0.7 GB       | About 1.6 GB         | Fast grammar fixes        | Following exact instructions |

A model takes more space than its download because the phone saves a prepared copy next to it when it
first runs. In slower mode, Qwen3 takes about 2 GB. The app checks that there is room for both before
it downloads. Your own model file needs extra space, too.

For now, Qwen3 and Qwen3 Light don't write the update summary on the Notifications screen, and the
daily overview shows only numbers with them. Both got facts wrong in [our test](#fact-test). We keep
these two features off until a model passes it. Gemini Nano and your own model file aren't held back
this way.

### Test results

All tests ran on **one phone**: a Nothing A001 (MT6878 chip, 7.6 GB of memory, Android 16), on
2026-12-23. Your phone will differ. Gemini Nano wasn't tested.

#### First run: ten app prompts

This run was made to choose the models, before they were in the app. The memory numbers in the table
at the top are from it.

|                  | Qwen3 Light (slower mode) | Qwen3 (fast mode) | Qwen3 (slower mode) |
|------------------|---------------------------|-------------------|---------------------|
| Time to load     | 4.2 s                     | 12.9 s            | 7.4 s               |
| Time per answer  | 1.3 to 5.6 s              | 3.9 to 11.5 s     | 7.5 to 31.9 s       |
| Peak memory used | 1.65 GB                   | 2.29 GB           | 2.41 GB             |

- **Qwen3** followed instructions for moods and list names. It still got facts wrong in the update
  summary and the daily overview.
- **Qwen3 Light** sometimes returned too many moods (up to 14) and repeated titles.

#### Second run: inside the app

This run used the finished app. The space on the phone is from it.

|                            | Qwen3 Light (slower mode) | Qwen3 (fast mode) | Qwen3 (slower mode) |
|----------------------------|---------------------------|-------------------|---------------------|
| **Try it**, model not loaded yet | About 9 s           | About 19 s        | About 50 s          |
| Peak memory used           | 1.68 GB                   | 2.39 to 2.49 GB   | 2.49 GB             |
| Extra space after it ran   | 339 MB                    | 865 MB            | 974 MB              |

#### Fact test

Also inside the app: five made-up reading days and five made-up sets of updates for each model. One
wrong number, title or claim makes an answer wrong.

- **Qwen3** (fast mode) got facts wrong in **3 of 10** answers.
- **Qwen3 Light** (slower mode) got facts wrong in **8 of 10** answers.

Both also suggested list names that didn't fit a list of sports manga.

## Download a model in the app

1. Open **Settings → Integrations → AI**.
2. Under **Model**, tap **Qwen3** or **Qwen3 Light**. Tapping only shows its details.
3. Tap **Download**. On a connection that may charge for data, the app asks first: **Use mobile
   data** or **Wait for Wi-Fi**.
4. The download goes on if you leave the app. When it finishes, the app checks the model, then
   starts using it.

The files come from [Hugging Face](https://huggingface.co/litert-community). You don't need an
account.

You can keep more than one model. To switch, tap a ready one, then **Use this model**. **Try it**
runs a sample with the model in use.

## Use your own model file

Any LiteRT-LM text model (`.litertlm`) can work. `.task` and `.tflite` files are a different
format.

1. Download the file to your phone.
2. Open **Settings → Integrations → AI** and tap **Your own model**.
3. Tap **Choose file** and pick it. The app copies the file and checks that it loads. A copy that
   doesn't load is deleted.

The app holds one file of your own. **Replace** swaps it. It always runs in slower mode.

## Slower mode and crashes

Qwen3 starts in fast mode, which uses the phone's graphics chip. Slower mode uses the processor
instead: answers take longer. Qwen3 Light and your own file always use slower mode.

If a model closes the app, the app tells you the next time you open it, and AI doesn't start again
until you tap.

- **Qwen3 closed the app while being checked after a download:** the app doesn't switch models by
  itself. The AI page offers **Test slower mode**.
- **A model crashed in fast mode later:** it uses slower mode from now on. **Try fast mode again**
  switches back.
- **A model crashed in slower mode:** it's turned off. If it was the model in use and another one
  is ready, the app switches to that one. **Try again anyway** turns it back on. An app update also
  gives it another chance.

## Updating from an older version

On Android, the first start after the update:

- **Deletes Gemma model files** (files whose name starts with "gemma"). Gemma was too heavy for
  most phones. You can add a Gemma file again as your own model.
- Keeps another model file you imported, as **Your own model**. If you had several, it keeps one.
  32-bit phones can't run model files, so there it's listed as unused instead.
- Lists any other model files as **Unused model files**, with their size and a **Remove** button.

The AI model choice isn't part of a backup. Pick it again after you restore on a new phone.

On desktop, a model file you imported before is no longer used. It shows as **Unused model files**.

## Removing a model

Tap a downloaded model or your own on the AI page, then **Remove**. Clearing the app's storage in Android settings also
removes it.
