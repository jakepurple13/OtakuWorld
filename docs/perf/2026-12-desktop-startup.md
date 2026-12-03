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
