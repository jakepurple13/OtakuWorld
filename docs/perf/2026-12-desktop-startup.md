# Desktop startup baseline

- Machine: Apple M5 Pro, 48 GB RAM, macOS 27.0
- JDK bundled in the package: 21.0.7 (jlinked runtime inside the .app)
- Packaging task: `./gradlew :<app>:desktop:createDistributable` (output `<app>/desktop/build/compose/binaries/main/app/<App>.app`, run in place, not installed)
- Nucleus 3.0.1, `nucleusOptimization` off.

## Method

Cold start = launching the .app's executable until its first on-screen layer-0 window larger than 200x200 appears
(polled every 10 ms via `CGWindowListCopyWindowInfo`; skips the hidden quit-helper window). Idle RSS = `ps -o rss=` of
the app pid 30 s after the window shows. 3 runs per app, app fully killed between runs, one app at a time.
First launch may show onboarding; runs 2-3 reuse that state. No product code change.

Per-run loop: `pkill -f <bundle path>`, run `firstwin <bundle>/Contents/MacOS/<App>`, wait 30 s, `ps -o rss= -p <pid>`, `pkill -f <bundle path>`.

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

## Before (optimization off, f07349255)

| app | run1 ms | run2 ms | run3 ms | median ms | idle RSS MB (run1 / run2 / run3, median) |
|---|---|---|---|---|---|
| MangaWorld | 6559 | 5892 | 6016 | 6016 | 565 / 568 / 705, 568 |
| AnimeWorld | 5995 | 5515 | 6374 | 5995 | 419 / 292 / 139, 292 |
| NovelWorld | 7004 | 6015 | 5749 | 6015 | 206 / 392 / 387, 387 |

RSS at 30 s is noisy (heap not settled); compare medians with care.
