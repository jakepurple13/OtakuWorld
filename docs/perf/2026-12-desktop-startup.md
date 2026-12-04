# Desktop startup: Nucleus optimization pack

- Machine: Apple M5 Pro, 48 GB RAM, macOS 27.0
- JDK bundled in the package: 21.0.7 (jlinked runtime inside the .app)
- Packaging task: `./gradlew :<app>:desktop:createDistributable` (output `<app>/desktop/build/compose/binaries/main/app/<App>.app`)
- Nucleus 3.0.1. The Task 1 baseline below was measured with `nucleusOptimization` off; the pack-on numbers are in "Before vs After".

## Method

- Metric: launch to first visible window (>200x200), a proxy for first frame (a Skiko window can map before the first Compose paint). The hidden quit-helper window is skipped by the size filter.
- The executable (`<App>.app/Contents/MacOS/<App>`) is run directly from the build output, not via `open`, not installed. Poller: `CGWindowListCopyWindowInfo` every 10 ms for a layer-0 window owned by the launched pid.
- Runs are "fresh process, warm disk cache" (no `purge`). 5 runs per app, one app at a time, the app is killed (`pkill -f <bundle path>`) before and after each run.
- Idle memory, 30 s after the window shows: `ps -o rss=` (under-reports on macOS: compressed/swapped pages are not counted, and it varied up to 3x between runs in a first 3-run pass) and `footprint -p <pid>` (phys_footprint, includes compressed). Use footprint for any memory gate.
- App state: the per-app data dirs already existed (`~/Library/Application Support/<App>` from earlier use), so the data was not fresh. Whether onboarding showed on run 1 was not inspected. Keep the same state for the "After" runs.
- Single process per app (no child java). No product code change.

<details><summary>firstwin.swift (build: swiftc -O firstwin.swift -o firstwin)</summary>

```swift
import Foundation
import CoreGraphics

// usage: firstwin <path-to-executable>
// Launches the executable, prints "<pid> <elapsed_ms>" when its first layer-0 window (>200x200) is on screen.
let exe = CommandLine.arguments[1]
let p = Process()
p.executableURL = URL(fileURLWithPath: exe)
p.standardOutput = FileHandle.nullDevice
p.standardError = FileHandle.nullDevice
let t0 = DispatchTime.now().uptimeNanoseconds
try p.run()
let pid = p.processIdentifier
let deadline = t0 + 120_000_000_000
while DispatchTime.now().uptimeNanoseconds < deadline {
    if let list = CGWindowListCopyWindowInfo(.optionOnScreenOnly, kCGNullWindowID) as? [[String: Any]] {
        for w in list {
            guard let owner = w[kCGWindowOwnerPID as String] as? Int, owner == Int(pid),
                  let layer = w[kCGWindowLayer as String] as? Int, layer == 0,
                  let b = w[kCGWindowBounds as String] as? [String: Any],
                  let ww = b["Width"] as? Double, let hh = b["Height"] as? Double,
                  ww > 200, hh > 200 else { continue }
            let ms = Double(DispatchTime.now().uptimeNanoseconds - t0) / 1e6
            print("\(pid) \(Int(ms.rounded()))")
            fflush(stdout)
            exit(0)
        }
    }
    usleep(10_000)
}
print("\(pid) TIMEOUT")
exit(1)
```

</details>

<details><summary>measure.sh (usage: measure.sh MangaWorld /path/to/MangaWorld.app [runs=5]; needs `firstwin` next to it)</summary>

```bash
#!/bin/bash
S="$(cd "$(dirname "$0")" && pwd)"
NAME=$1; APP=$2; RUNS=${3:-5}
for i in $(seq 1 "$RUNS"); do
  pkill -f "$APP"; sleep 3
  if pgrep -f "$APP" >/dev/null; then pkill -9 -f "$APP"; sleep 2; fi
  OUT=$("$S/firstwin" "$APP/Contents/MacOS/$NAME")   # prints "<pid> <ms>"
  PID=${OUT%% *}; MS=${OUT##* }
  sleep 30
  RSS=$(ps -o rss= -p "$PID" | tr -d ' ')
  FP=$(footprint -p "$PID" 2>&1 | grep -i -E 'phys_footprint:|Footprint:' | head -1)
  echo "$NAME run$i ms=$MS pid=$PID rss_kb=$RSS footprint='$FP'"
  pkill -f "$APP"; sleep 4
  pkill -9 -f "$APP"; sleep 1
done
```

</details>

## Task 1 baseline (optimization off, f07349255)

Cells: median (min-max), 5 runs.

| app | startup ms | idle footprint MB | idle RSS MB (ps) |
|---|---|---|---|
| MangaWorld | 6282 (5931-6339) | 470 (432-553) | 449 (376-463) |
| AnimeWorld | 6192 (5765-6835) | 475 (431-518) | 415 (349-511) |
| NovelWorld | 5949 (5460-6092) | 596 (520-621) | 428 (392-456) |

Raw startup ms per run:

| app | run1 | run2 | run3 | run4 | run5 |
|---|---|---|---|---|---|
| MangaWorld | 6322 | 5931 | 6282 | 6161 | 6339 |
| AnimeWorld | 5765 | 6192 | 6679 | 6835 | 5893 |
| NovelWorld | 5706 | 5955 | 6092 | 5460 | 5949 |



(The Task 1 baseline above was measured earlier at a different machine load and on an older commit. Compare numbers only within one table below.)

## Before vs After (same code, 466b56a83)

Both builds come from the same commit: "before" = `nucleusOptimization` line removed, "after" = pack on. Interleaved A/B per run (before, after, before, ...), one app at a time, 5 runs each. Startup = first visible window >200x200 (same poller as Method); footprint = `footprint -p` 30 s after the window shows. One process per run, killed by PID, zero leftover instances checked before and after every run.

- Packaged runtime: before = JDK 21.0.7, ~600 jars; after = JDK 27 (`lastJdk`), single `flattened.jar` (`singleJar`), `.cfg` adds `-XX:+UseSerialGC -Xms32m -XX:MaxRAMPercentage=25 -Dnucleus.optimization.mallocArenaMax=2`. No app sets `javaHome`, `jvmArgs` or a GC, so no knob is disabled. Package size: Manga 649 -> 645 MB, Anime 708 -> 702, Novel 644 -> 640.
- Heap flags: `MaxRAMPercentage=25` equals the JVM ergonomic default (a quarter of RAM), so the max-heap cap is unchanged. The real changes are `-XX:+UseSerialGC` (stop-the-world pauses instead of concurrent collection) and `-Xms32m` (small initial heap, more early resizing). Watch the player hand check for jank, not OOM. The packaged `MangaWorld.cfg` shows `java-options=-XX:+UseSerialGC`, `-Xms32m`, `-XX:MaxRAMPercentage=25`, `-Dnucleus.optimization.idleGc=true`, `-Dnucleus.optimization.mallocArenaMax=2`.
- singleJar drops `Multi-Release`: `Contents/app/flattened.jar` has a manifest of only `Manifest-Version: 1.0` (no `Multi-Release: true`) but holds 79 `META-INF/versions/*` entries, so JDK 27 reads base classes only. Example: jsoup's `HttpClientExecutor` and `RequestAuthHandler` exist only under `versions/11`. Smoke test (JDK 27 from the Nucleus cache, `-cp flattened.jar`, `Jsoup.connect("https://example.com").get().title()`): plain jar -> `Class.forName("org.jsoup.helper.HttpClientExecutor")` throws `ClassNotFoundException`, fetch succeeds (`Example Domain`, falls back to `HttpURLConnection`); same jar repacked with `Multi-Release: true` -> `HttpClientExecutor` loads, fetch succeeds. So it only degrades (older code paths, no JDK 11+ HTTP client for jsoup), it does not fail; the build is not changed (`singleJar` stays on). Follow-up: report upstream to Nucleus (singleJar should keep `Multi-Release: true`). Other libraries with versioned classes were not audited.
- Machine load: other sessions kept the 1-min load average at 5-7 and it never dropped below 4 (polled 20 min), so the runs below were taken at load 5-7.

### Pass 2 (Manga and Anime, load 5-7), median (min-max), 5 runs

| app | startup before ms | startup after ms | footprint before MB | footprint after MB |
|---|---|---|---|---|
| MangaWorld | 6923 (6847-7164) | 6554 (6455-6771) | 690 (688-860) | 606 (564-617) |
| AnimeWorld | 6905 (6829-7085) | 6629 (6539-6731) | 647 (549-683) | 479 (471-500) |

MangaWorld after run 3 died ~7 s after launch (see Native crash below), so its after stats are 4 runs for footprint (5 for startup).

### Pass 1 (all three apps, load 6-12), median (min-max), 5 runs

| app | startup before ms | startup after ms | footprint before MB | footprint after MB |
|---|---|---|---|---|
| MangaWorld | 7207 (6945-7324) | 6787 (6629-6866) | 694 (675-830) | 584 (548-606) |
| AnimeWorld | 7242 (6932-7640) | 7030 (6702-9468) | 651 (533-655) | 478 (455-487) |
| NovelWorld | 7004 (6765-7388) | 6708 (6563-9610) | 602 (562-622) | 273 (270-285) |

NovelWorld was measured only in pass 1. The Anime/Novel after runs of 9468/9610 ms were each app's first launch of the new bundle, likely a cold file cache for the new runtime; not repeated.

### What the data supports

- Startup: flat to slightly faster (-5% Manga, -4% Anime in pass 2). In pass 2 every after max is below the before min (Manga 6771 < 6847, Anime 6731 < 6829). In pass 1 this holds only for Manga (6866 < 6945); the Anime/Novel after maxima are the cold-cache first launches. So: a small, consistent speed-up, measured under load (1-min load 5-7 in pass 2, 6-12 in pass 1), not a large one.
- Footprint, same-code A/B: the pack build is lower in every paired run (Manga -12%, Anime -26% in pass 2; Manga -16%, Anime -27%, Novel -55% in pass 1). The direction is consistent; the absolute size of the win is not pinned down.
- Comparison with Task 1: the same-code "before" here (Manga 690, Anime 647 MB) is much higher than the Task 1 baseline (Manga 470, Anime 475 MB), while the pack build (Manga 606, Anime 479 MB) lands at or above the Task 1 numbers. So against the Task 1 baseline, the pack gives no footprint reduction for AnimeWorld (479 vs 475) and none for MangaWorld (606 vs 470). Likely reasons for the higher "before" today: machine load (5-12 vs lower before) and commits merged since f07349255, but this was not isolated. Treat the footprint reduction as a relative result under today's conditions, not as "-X% vs Task 1".
- The same-code A/B and the Task 1 baseline disagree on absolute memory; do not quote a percentage without rerunning both on an idle machine.

### Automated checks on the pack build (macOS only)

- `META-INF/services` union across all jars: identical before and after in all three apps (50/50, 58/58, 50/50 implementations, 0 missing); `MainDispatcherFactory`, `HttpClientEngineContainer`, `CoroutineExceptionHandler` present.
- Natives in `flattened.jar`: `libskiko-macos-arm64.dylib`, Nucleus `.dylib`s, `natives/osx_arm64/libsqliteJni.dylib`, `com/google/ai/edge/litertlm/jni/darwin-aarch64/liblitertlm_jni.so` (65.8 MB, identical sha256 to the one in the pre-pack litertlm jar; all three apps), AnimeWorld `resources/vlc` (libvlc, libvlccore).
- litertlm native load: extracted `liblitertlm_jni.so` and ran `System.load` on a full JDK 27 (the one the plugin provisioned, `~/.gradle/nucleus/jdk/openjdk-27-macos-aarch64`): `LOADED 27`, no error. The packaged jlinked runtime ships no `java` binary, so this uses the same JDK build the runtime is jlinked from. Loading a model and running inference were not tested.
- Launch + 30 s idle with stdout/stderr captured (Manga 10 launches, Anime 1, Novel 1): no UnsatisfiedLinkError, ServiceConfigurationError, OutOfMemoryError, ClassNotFound/NoClassDefFound, SQLite/Room driver errors or "Unhandled exception on the Tao main thread". JDK 27 prints a `sun.misc.Unsafe::arrayBaseOffset` deprecation WARNING (datastore protobuf), harmless.

### Native crash in MangaWorld (reproduced, not caused by the pack)

Trigger: Compose Desktop `TabHoverPreviewKt.reducedPicture`, reached through our `workspace.captureThumbnail` call in `kmpuiviews/.../tabs/NucleusTabWindows.kt` (~line 217). A fix is in progress on branch `fix/tab-thumbnail-crash`.

MangaWorld sometimes dies a few seconds after the window appears with a native SIGSEGV/SIGABRT inside Skiko's software raster (`libskiko`: `skif::FilterResult::draw`, `SkAAClipBlitter::blitAntiH`, `SkAAClip::quickContains`, `SkCanvas::drawTextBlob`). It was reproduced: 1 of 5 pack-on launches in pass 2 (crash report pid 72605, frames in `skif::FilterResult::draw` from `SkCanvas::internalRestore`). A follow-up of 20 interleaved launches per variant (alive check at 15 s) gave 2 exits out of 20 on the pre-pack JDK 21 build (hs_err: `SkAAClip::quickContains`, `SkAAClipBlitter::blitAntiH`) and 1 out of 20 on the pack JDK 27 build (`SkCanvas::drawTextBlob`). The crash exists with and without the pack, in the same native library; the pack does not visibly change its rate (counts too small to rank). No override added. Pass 1 and the 12 captured-log launches had no early exit.

### Not affected by the heap / JDK knobs

Subtitle generation runs an external `whisper-cli` process (spawned with `ProcessBuilder` in `animeworld/shared/src/jvmMain/.../subtitlegen/DesktopSubtitleGenerator.kt`: the `exec(whisperArgs(whisper.path, ...), "whisper-cli")` call at line ~244 goes through the `ProcessBuilder(args)` runner at line ~42). It is a separate native process, so `-Xms`/`MaxRAMPercentage`, SerialGC and the JDK version do not apply to it, and its memory is not part of the JVM numbers above.

### CI: where JDK 27 comes from

`lastJdk` is provisioned by the Nucleus plugin itself, not by Gradle toolchains or `setup-java`: the 3.0.1 plugin (`NucleusJdkToolchainProvisioner`, with `downloadUrl` / `installationId = openjdk-27-...`) downloads a JDK 27 archive into `~/.gradle/nucleus/jdk/openjdk-27-macos-aarch64/` (created Dec 3 here, with a `.nucleus-provisioned` marker), and `NUCLEUS_JDK_HOME` overrides it. `.github/workflows/desktop_release.yaml` uses `setup-nucleus@v3.0.1` with `java-version: '21'` and runs `packageDistributionForCurrentOS`; the 21 only runs Gradle, and the plugin should download its own JDK 27 on the runner, so no workflow change is expected to be required (needs network access to the download host and extra download time on a clean runner). Not run on CI; evidence is the plugin bytecode plus the local cache.

Not verified by the agent: Windows and Linux (on Linux, `mallocArenas` = `MALLOC_ARENA_MAX=2` is untested; check libVLC decoding), interactive checks (2 min 1080p stream + mini player, reader, downloads, litertlm model load, background download).
