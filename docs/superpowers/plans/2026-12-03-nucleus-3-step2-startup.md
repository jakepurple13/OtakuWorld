# Nucleus 3 Step 2: Startup Optimization Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Turn on the Nucleus `nucleusOptimization` pack for all three desktop apps without regressing cold start or breaking native libraries.

**Architecture:** Gradle-only change in each app's `nucleus.application {}`; per-app knob overrides only where a measured failure requires one.

**Tech Stack:** Nucleus 3.0.1 Gradle plugin, OpenJDK 27 (`lastJdk`).

**Spec:** `docs/superpowers/specs/2026-12-03-nucleus-3-design.md` (Step 2). Requires Step 1 merged.

## Global Constraints

- `nucleusOptimization = true` in `mangaworld/desktop`, `animeworld/desktop`, `novelworld/desktop` build files.
- Overrides only from a measured failure: `compactHeap = false` (or explicit `-XX:MaxRAMPercentage`) for heap; `lastJdk = false` for native-lib load failure.
- Not in scope: AOT cache, GraalVM native image.
- Success: packaged-app cold start (median of 3) not slower than before; idle RSS not higher.

## Review Focus

1. AnimeWorld playing a 1080p stream for 2 min with `MaxRAMPercentage=25`: no OOM/GC thrash. → Task 2 Step 2.
2. On-device model load (litertlm) in OtakuWorld AI features on desktop under compact heap. → Task 2 Step 2.
3. `singleJar` breaking `ServiceLoader` lookups (Room driver, extension loaders, Ktor engine). → Task 2 Step 2.
4. JDK 27: libVLC, SQLite bundled driver, Skiko, litertlm natives load. → Task 2 Step 2.
5. Idle GC firing while a download runs in background (window unfocused): download continues. → Task 2 Step 2.

---

### Task 1: Baseline measurement

**Files:** Create `docs/perf/2026-12-desktop-startup.md` (numbers only)

- [ ] **Step 1:** On `develop` (Step 1 merged), package each app for macOS (`./gradlew :<app>:desktop:packageDmg` or the current mac task) and install.
- [ ] **Step 2:** Measure cold start to first frame, 3 runs each, median: launch with `open -W` timing from launch to first frame log line (add none if a first-frame log already exists; else use the existing splash-hide log). Record idle RSS after 30 s (`ps -o rss`).
- [ ] **Step 3:** Commit `docs(perf): desktop startup baseline`.

### Task 2: Enable the pack and verify

**Files:** Modify three `desktop/build.gradle.kts` (`nucleus.application {}`), `docs/perf/2026-12-desktop-startup.md`

- [ ] **Step 1:** Add `nucleusOptimization = true` to each app. Leave `garbageCollector`/`javaHome`/`jvmArgs` the pack must not override as they are; if any app sets `javaHome`, note that it disables `lastJdk`.
- [ ] **Step 2:** For each app, packaged build, check Review Focus 1-5 by hand (AnimeWorld: stream + mini player; MangaWorld: reader + downloads; NovelWorld: reader). Any failure → add the narrowest override (`nucleusOptimization { compactHeap = false }` / `lastJdk = false` / `singleJar = false`) for that app only, with a one-line comment naming the failure.
- [ ] **Step 3:** Re-measure as in Task 1; append numbers. If slower, find the knob responsible (toggle one at a time) and override it.
- [ ] **Step 4:** Run `./gradlew :mangaworld:desktop:jvmTest :animeworld:desktop:jvmTest :novelworld:desktop:jvmTest` → PASS.
- [ ] **Step 5:** Commit `build(desktop): enable Nucleus startup optimization pack`; PR with before/after table, Windows/Linux unverified.
