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

## After (nucleusOptimization on, built on d1f40c33e)

- Packaged runtime is now JDK 27 (`lastJdk`), previously 21.0.7. Single `flattened.jar` (singleJar) instead of ~630 jars; `.cfg` gets `-XX:+UseSerialGC -Xms32m -XX:MaxRAMPercentage=25` plus the idleGc / partialRedraw / mallocArenaMax flags. No app sets `javaHome`, `jvmArgs` or a GC, so no knob is disabled.
- Package size: Manga 645 MB (was 649), Anime 702 (708), Novel 640 (644).
- `META-INF/services` union across all jars: identical before and after in all three apps (50/50, 58/58, 50/50 implementations, 0 missing). Native libs (skiko, Nucleus `.dylib`s, `libsqliteJni`, AnimeWorld `resources/vlc`) present.
- Launch + 30 s idle with stdout/stderr captured: no UnsatisfiedLinkError, ServiceConfigurationError, OutOfMemoryError, ClassNotFound/NoClassDefFound or SQLite/Room errors. New JDK prints a `sun.misc.Unsafe::arrayBaseOffset` deprecation WARNING (datastore protobuf), harmless.
- The machine was heavily loaded by other sessions during these runs (load average 12-24), so the table below (first pass, measure.sh as in Method) is much noisier than the "before" runs and its startup column is not comparable. Footprint is.

First pass, 5 runs, median (min-max). MangaWorld run 1 crashed (see below), so its footprint/RSS are 4 runs.

| app | startup ms | idle footprint MB | idle RSS MB (ps) |
|---|---|---|---|
| MangaWorld | 8081 (5590-12477) | 382 (370-428) | 419 (175-482) |
| AnimeWorld | 8874 (6361-9607) | 468 (354-478) | 379 (192-391) |
| NovelWorld | 8399 (5559-11544) | 302 (283-331) | 357 (174-381) |

Raw startup ms: Manga 12477 6961 9289 8081 5590; Anime 8874 6361 8960 6518 9607; Novel 11544 6218 9150 5559 8399.

Because of the load, startup was re-measured as interleaved A/B pairs, 5 each, same machine state: before = copy of the packaged "before" app (JDK 21, no pack), after = the packaged pack build. Startup only (no idle wait), one process killed by PID after every run, zero leftover instances checked between runs. Median (raw runs).

| app | before ms | after ms |
|---|---|---|
| MangaWorld | 6325 (6690 6151 6045 6325 6667) | 6445 (6445 7762 6049 6014 7499) |
| AnimeWorld | 6021 (6149 5856 6021 5926 7804) | 6197 (5895 6454 5744 6197 6541) |
| NovelWorld | 6163 (8536 6666 6076 5809 6163) | 6009 (6065 5741 5704 7560 6009) |

Verdicts (gate = medians, a delta inside the before spread is not a regression):

- MangaWorld: startup unchanged (6325 vs 6445, inside spread); idle footprint 470 -> 382 MB (-19%, inside the before 432-553 band at its low end but consistent with the other apps).
- AnimeWorld: startup unchanged (6021 vs 6197); footprint 475 -> 468 MB, no change.
- NovelWorld: startup unchanged (6163 vs 6009); footprint 596 -> 302 MB (-49%).

Caveats:

- MangaWorld crashed natively (SIGABRT inside Skia software raster, `SkDevice::drawShadow` / `SkAAClipBlitter::blitMask`) 2 times in about 11 launches of the pack build while the machine was at load 16+. Crash reports in `~/Library/Logs/DiagnosticReports` from launches of the other scratch copies (before, partialRedraw-off) show the same Skia frames, and 12 consecutive launches of each of before / pack / pack-with-partialRedraw=false (load lower) all stayed alive 18 s. Not attributable to the pack; no override added. Worth watching.
- Windows and Linux unverified (macOS only). Interactive checks (2 min 1080p stream + mini player, reader, downloads, litertlm model load, background download) not done by the agent.
