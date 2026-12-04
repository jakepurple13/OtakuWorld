# Desktop startup baseline

- Machine: Apple M5 Pro, 48 GB RAM, macOS 27.0
- JDK bundled in the package: 21.0.7 (jlinked runtime inside the .app)
- Packaging task: `./gradlew :<app>:desktop:createDistributable` (output `<app>/desktop/build/compose/binaries/main/app/<App>.app`)
- Nucleus 3.0.1, `nucleusOptimization` off.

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

## Before (optimization off, f07349255)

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


(The "Before" above is the Task 1 baseline, historical context. Machine load differed from the same-code comparison below, so compare only within a table.)

## Before vs After (same code, 466b56a83)

- Both builds from the same commit: "before" = `nucleusOptimization` line removed, "after" = pack on. Interleaved A/B per run (before, after, before, ...), one app at a time, 5 runs each. Startup = first visible window >200x200 (same poller as Method); footprint = `footprint -p` 30 s after the window shows. One process per run, killed by PID, zero leftover instances checked before and after every run. Machine load average 6-12 during the runs (other sessions), so absolute startup is ~1 s above the Task 1 table; the interleaving keeps the pairs comparable.
- Packaged runtime: before = JDK 21.0.7, ~600 jars; after = JDK 27 (`lastJdk`), single `flattened.jar` (`singleJar`), `.cfg` adds `-XX:+UseSerialGC -Xms32m -XX:MaxRAMPercentage=25 -Dnucleus.optimization.mallocArenaMax=2`. No app sets `javaHome`, `jvmArgs` or a GC, so no knob is disabled. Package size: Manga 649 -> 645 MB, Anime 708 -> 702, Novel 644 -> 640.

Median (min-max), 5 runs:

| app | startup before ms | startup after ms | footprint before MB | footprint after MB |
|---|---|---|---|---|
| MangaWorld | 7207 (6945-7324) | 6787 (6629-6866) | 694 (675-830) | 584 (548-606) |
| AnimeWorld | 7242 (6932-7640) | 7030 (6702-9468) | 651 (533-655) | 478 (455-487) |
| NovelWorld | 7004 (6765-7388) | 6708 (6563-9610) | 602 (562-622) | 273 (270-285) |

Raw startup ms, before / after per run (1-5):

| app | before | after |
|---|---|---|
| MangaWorld | 6945 7092 7207 7324 7295 | 6786 6787 6866 6838 6629 |
| AnimeWorld | 7640 6932 7310 7242 7128 | 9468 6774 7030 7244 6702 |
| NovelWorld | 7388 6898 6765 7245 7004 | 9610 6563 6682 6732 6708 |

Raw footprint MB, before / after per run (1-5):

| app | before | after |
|---|---|---|
| MangaWorld | 694 830 691 675 751 | 584 557 548 587 606 |
| AnimeWorld | 648 653 651 533 655 | 478 460 455 487 486 |
| NovelWorld | 562 616 602 591 622 | 273 274 270 285 271 |

Verdict (gate = medians; a delta inside the before spread is not a regression): startup is flat to slightly faster (-6% Manga, -3% Anime, -4% Novel, all inside the before spread), idle footprint drops 16% Manga, 27% Anime, 55% Novel, outside the spread. The only slow after runs are the first launch of AnimeWorld (9468) and NovelWorld (9610), the first run of the new bundle on disk (cold file cache for the new runtime), not repeated. No knob was toggled.

Automated checks on the pack build (macOS only):

- `META-INF/services` union across all jars: identical before and after in all three apps (50/50, 58/58, 50/50 implementations, 0 missing); `MainDispatcherFactory`, `HttpClientEngineContainer`, `CoroutineExceptionHandler` present.
- Natives present: `libskiko-macos-arm64.dylib`, Nucleus `.dylib`s, `natives/osx_arm64/libsqliteJni.dylib` inside `flattened.jar`, AnimeWorld `resources/vlc` (libvlc, libvlccore).
- Launch + 30 s idle with stdout/stderr captured (Manga 10 launches, Anime 1, Novel 1): no UnsatisfiedLinkError, ServiceConfigurationError, OutOfMemoryError, ClassNotFound/NoClassDefFound, SQLite/Room driver errors or "Unhandled exception on the Tao main thread". JDK 27 prints a `sun.misc.Unsafe::arrayBaseOffset` deprecation WARNING (datastore protobuf), harmless.
- Early exit: the stopped run's MangaWorld "process gone before 30 s" did not reproduce. All 10 extra pack-on launches (plus all 5 A/B launches) were alive at 30 s. The earlier SIGABRT in Skia software raster was seen under load 16+ and also with non-pack builds; not attributed to the pack, no override added.

Not verified by the agent: Windows and Linux, interactive checks (2 min 1080p stream + mini player, reader, downloads, litertlm model load, background download).
