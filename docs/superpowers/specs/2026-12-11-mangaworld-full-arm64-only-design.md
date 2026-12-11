# MangaWorld `full` APK: 64-bit ARM only (short design)

Status: approved in conversation 2026-12-11. This replaces the planned plan 5, a custom slimmer ONNX Runtime build.

## Why

Page translation adds ONNX Runtime 1.32.0 to the APK, which made the release APK about 25 MiB bigger. The native library ships for two ABIs:

- `arm64-v8a`: 36 MB uncompressed
- `armeabi-v7a`: 26 MB uncompressed

A custom build with only the operators we use would break user-brought readers (plan 4), and ONNX Runtime's minimal build can't load `.onnx` files at all. Splitting the APK per ABI would mean more files for people to choose from on the release page; the user rejected that. So the `full` flavor drops 32-bit ARM, and `noFirebase` keeps it.

## Goals

- The MangaWorld `full` release APK contains `arm64-v8a` only.
- The MangaWorld `noFirebase` release APK keeps `arm64-v8a` and `armeabi-v7a`, as today.
- Each flavor is still one APK. No ABI splits.
- Local builds, which don't pass `-PreleaseAbis`, keep every ABI, emulators included.

## Non-goals

- AnimeWorld, NovelWorld and the companion app: they don't ship ONNX Runtime and stay as they are.
- A custom or reduced ONNX Runtime build.
- Hiding page translation on 32-bit devices: `noFirebase` 32-bit users keep it.

## Anti-goals

- More APKs per release.
- Changing what the `noFirebase` APK contains.

## Approaches considered

1. Custom reduced-op ONNX Runtime. Rejected: it breaks user readers, and it needs native CI builds.
2. Per-ABI APK splits. Rejected: too many artifacts to choose from.
3. Leave ONNX Runtime out of `armeabi-v7a` only, and turn translation off there. Not chosen.
4. **Per-flavor ABI filter: `full` is arm64 only. Chosen.**

## Design

- In `mangaworld/build.gradle.kts`, the `-PreleaseAbis` list now applies per flavor:
  - `noFirebase` gets the list as given.
  - `full` gets the list without `armeabi-v7a`.
- The CI command stays `-PreleaseAbis=arm64-v8a,armeabi-v7a`.
- Users on 32-bit-only phones who use `full` can no longer update in-app. Their path is the `noFirebase` APK. It has a different app ID, so it installs separately and does not carry over their data. The next release notes say so in one line. (Claude's call; the user did not ask for a message in the update screen.)

## Verification

- Build both release variants with `-PreleaseAbis=arm64-v8a,armeabi-v7a`.
- Check each APK's `lib/` folder with `unzip -l`:
  - `full`: `arm64-v8a` only.
  - `noFirebase`: both ABIs.
- A build without the property keeps all four ABIs.

## Left to the builder

- How to express the per-flavor filter: a flavor `ndk.abiFilters` block, or an equivalent. AGP merges `defaultConfig` and flavor filters, so don't leave a filter on `defaultConfig` as well.
