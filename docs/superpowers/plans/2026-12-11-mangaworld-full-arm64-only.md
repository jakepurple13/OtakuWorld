# MangaWorld `full` arm64-only Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** The MangaWorld `full` release APK ships `arm64-v8a` only. `noFirebase` keeps `arm64-v8a` and `armeabi-v7a`.

**Architecture:** `-PreleaseAbis` moves from `defaultConfig` to per-flavor ABI filters in `mangaworld/build.gradle.kts`. `full` gets the list with `armeabi-v7a` removed.

**Tech Stack:** Gradle Kotlin DSL, AGP flavors.

**Spec:** `docs/superpowers/specs/2026-12-11-mangaworld-full-arm64-only-design.md`

## Global Constraints

- One APK per flavor. No ABI splits.
- Builds without `-PreleaseAbis` keep every ABI.
- Only `mangaworld/build.gradle.kts` changes. AnimeWorld, NovelWorld and the CI workflow stay as they are.
- Never commit `mangaworld/google-services.json`.

## Review Focus

- AGP merges `defaultConfig` and flavor `abiFilters`. A filter left on `defaultConfig` would bring `armeabi-v7a` back into `full`. Expect `full` to contain arm64 only.
- A `releaseAbis` value with spaces, such as `arm64-v8a, armeabi-v7a`: trim each entry.

---

### Task 1: Per-flavor ABI filters

**Files:**
- Modify: `mangaworld/build.gradle.kts`, the `defaultConfig` block (lines 15-21) and the `android` block.

- [ ] **Step 1: Record today's baseline**

  Run `./gradlew :mangaworld:assembleFullRelease -PreleaseAbis=arm64-v8a,armeabi-v7a`. Then run `unzip -l mangaworld/build/outputs/apk/full/release/*.apk | grep '^.*lib/' | awk '{print $4}' | cut -d/ -f2 | sort -u`.

  Expected: `arm64-v8a` and `armeabi-v7a`. This shows the bug.

- [ ] **Step 2: Move the filter to the flavors**

  1. Remove the `releaseAbis` block from `defaultConfig`.
  2. Add `productFlavors { getByName("noFirebase") { … } getByName("full") { … } }`.
     - Each block reads `providers.gradleProperty("releaseAbis")`, splits on `,` and trims each entry.
     - Each block sets `ndk.abiFilters`. `full` filters out `"armeabi-v7a"`.
  3. Keep the existing comment, updated to: "Published APKs pass -PreleaseAbis to drop emulator ABIs; `full` also drops 32-bit ARM. Local builds keep them all."

- [ ] **Step 3: Verify each APK's ABIs**

  1. Run `./gradlew :mangaworld:assembleFullRelease :mangaworld:assembleNoFirebaseRelease -PreleaseAbis=arm64-v8a,armeabi-v7a`. Check both APKs with the `unzip -l` pipeline from Step 1.
     - Expected for `full`: `arm64-v8a` only.
     - Expected for `noFirebase`: `arm64-v8a` and `armeabi-v7a`.
  2. Run `./gradlew :mangaworld:assembleNoFirebaseDebug` with no property.
     - Expected: all four ABIs (`arm64-v8a`, `armeabi-v7a`, `x86`, `x86_64`).
  3. Record the APK sizes before and after.
  4. If `assembleFullRelease` can't build locally because `google-services.json` is missing, say so. Then verify `full` with `./gradlew :mangaworld:assembleFullDebug -PreleaseAbis=arm64-v8a,armeabi-v7a` instead.

- [ ] **Step 4: Commit**

  ```bash
  git add mangaworld/build.gradle.kts docs/superpowers/specs/2026-12-11-mangaworld-full-arm64-only-design.md docs/superpowers/plans/2026-12-11-mangaworld-full-arm64-only.md
  git commit -m "build(mangaworld): full APK ships arm64 only"
  ```

  End the commit message with `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`.
