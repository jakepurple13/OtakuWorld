# Nucleus 3 Step 3: Native Share Sheet Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Desktop share opens the native share sheet in four places, falling back to today's clipboard + notification when it can't.

**Architecture:** One JVM helper `DesktopShare` wraps `ShareSheet.share {}` with the fallback rule. `QrCodeRepository.jvm` (`shareUrl`, `shareImage`), `PageImageSharer.jvm` and the update-check sharer call it. Details share icon gets a desktop branch.

**Tech Stack:** `dev.nucleusframework:nucleus.share:3.0.1`, FileKit cache dir, Koin.

**Spec:** `docs/superpowers/specs/2026-12-03-nucleus-3-design.md` (Step 3). Requires Steps 1-2 merged.

## Global Constraints

- Spots: Details top-bar share icon, chapter row share, MangaWorld page editor share, update-check error report. No others.
- Fallback: `ShareSheet.isSupported == false` or `ShareException` (any `ShareError`) → clipboard + `DesktopNotifier` toast as today. User cancel is not reported by Nucleus, so nothing to special-case.
- Update-check: Share returns `false` when sheet shown (no "Copied"); Copy button stays beside Share and posts "Copied".
- Details: desktop share icon → sheet (`title` + `url`); "QR code" moves into the Details overflow menu on desktop only. Android unchanged.
- Shared images: PNG temp file in app cache dir `share/`; files older than 24 h deleted on next share.

## Review Focus

1. Share pressed twice fast: second call must not crash (`AlreadyOpen` → fallback or ignore). → Task 1 test.
2. Title with characters illegal in file names (`/`, `:`) for image temp file. → Task 1 test.
3. Very long chapter URLs / non-http source URLs (`InvalidItem`) → fallback copies. → Task 1 test.
4. Cache dir missing/unwritable → `Io` → fallback copies image to clipboard. → Task 1 test.
5. Linux without portal: `NoHandler` → fallback. → Task 1 test (same path as any `ShareException`).

---

### Task 1: `DesktopShare` helper with fallback

**Files:**
- Create: `sharedcomponents/src/jvmMain/kotlin/com/programmersbox/sharedcomponents/share/DesktopShare.kt`
- Modify: `sharedcomponents/build.gradle.kts` (jvmMain `nucleus.share`), `gradle/desktop.versions.toml`
- Test: `sharedcomponents/src/jvmTest/kotlin/com/programmersbox/sharedcomponents/share/DesktopShareTest.kt`

**Interfaces:**
- Consumes: `DesktopNotifier` (Step 1).
- Produces:
  ```kotlin
  class DesktopShare(
      private val notifier: DesktopNotifier,
      private val cacheDir: File,
      private val sheet: suspend (ShareRequest) -> Unit = { ShareSheet.share(it) },
      private val supported: () -> Boolean = { ShareSheet.isSupported },
      private val copyText: (String) -> Unit = ::awtCopyText,
      private val copyImage: (BufferedImage) -> Unit = ::awtCopyImage,
  ) {
      /** true = sheet shown; false = fell back to clipboard. */
      suspend fun shareUrl(url: String, title: String): Boolean
      suspend fun shareText(text: String, subject: String?): Boolean
      suspend fun shareImage(image: BufferedImage, title: String): Boolean
  }
  internal fun safeFileName(title: String): String
  ```
  Koin: `single { DesktopShare(get(), <app cache dir>/share) }`.

- [ ] **Step 1: Write failing tests**
  - `shareUrl uses sheet when supported` – fake sheet records request with one `Url` item and `title`; returns true; nothing copied.
  - `shareUrl falls back on ShareException` – sheet throws `ShareException(ShareError.NoHandler)`; returns false; `copyText` got url; notifier got "Url Copied!".
  - `unsupported falls back without calling sheet`.
  - `second call while first open falls back` – sheet throws `AlreadyOpen` → false, no crash.
  - `shareImage writes png under cacheDir/share with safe name` – title `"a/b:c"` → file name has no `/` or `:`; file exists; item mime `image/png`.
  - `shareImage falls back when cacheDir unwritable` – read-only dir → `copyImage` called, false.
  - `old share files are pruned` – file with mtime 25 h ago deleted, 1 h ago kept.
- [ ] **Step 2:** Run `./gradlew :sharedcomponents:jvmTest --tests "*DesktopShareTest"` → FAIL.
- [ ] **Step 3:** Implement. Build requests with `shareRequest { title = …; url(…) / text(…); subject = … / file(path, "image/png") }`.
- [ ] **Step 4:** Run → PASS.
- [ ] **Step 5:** Commit `feat(desktop-share): DesktopShare helper with clipboard fallback`.

### Task 2: Wire chapter row, page editor and update-check report

**Files:**
- Modify: `sharedcomponents/.../qrcode/QrCodeRepository.jvm.kt` (`shareUrl`, `shareImage` → `DesktopShare`), `mangaworld/shared/src/jvmMain/.../pageeditor/PageImageSharer.jvm.kt` (`shareLabel` = "Share", `share` → `shareImage`), `kmpuiviews/src/jvmMain/.../updatecheck/UpdateCheckReportSharer.jvm.kt` (new `DesktopUpdateCheckReportSharer` using `shareText`; returns `!shown`), its Koin binding, the update-check errors screen (add Copy button on desktop next to Share), `UpdateCheckErrorsViewModel` (`fun copy()` → clipboard + `Copied`)
- Test: `kmpuiviews/src/jvmTest/.../updatecheck/UpdateCheckErrorsViewModelTest.kt`

**Interfaces:**
- Consumes: `DesktopShare` (Task 1).
- Produces: `UpdateCheckErrorsViewModel.copy()`; `interface UpdateCheckReportSharer { fun share(...): Boolean; fun copy(text: String) }` — add `copy` with default clipboard impls on each platform (Android/iOS keep behaviour; Copy button shown only where `hasShareSheet`-style flag says desktop).

- [ ] **Step 1: Write failing tests** in `UpdateCheckErrorsViewModelTest`: `share when sheet shown posts no Copied`; `share fallback posts Copied`; `copy posts Copied and copies text`.
- [ ] **Step 2:** Run → FAIL.
- [ ] **Step 3:** Implement wiring above. `UpdateCheckReportSharer.share` is non-suspend today: make it `suspend` (update Android/iOS actuals mechanically) since `DesktopShare` suspends.
- [ ] **Step 4:** Run `./gradlew :kmpuiviews:jvmTest --tests "*UpdateCheck*" :mangaworld:shared:jvmTest :sharedcomponents:jvmTest` and `./gradlew :kmpuiviews:testDebugUnitTest --tests "*UpdateCheck*"` → PASS.
- [ ] **Step 5:** Commit `feat(desktop-share): share sheet for chapters, page editor, update report`.

### Task 3: Details share icon + QR in overflow (desktop)

**Files:**
- Modify: `kmpuiviews/src/commonMain/.../details/DetailsUtils.kt` (`ShareButton`, overflow menu ~L178-200), create `kmpuiviews/src/commonMain/.../details/DetailsShare.kt` with `expect val detailsShareOpensSheet: Boolean` + actuals (`android`/`ios` = false, `jvm` = true)
- Test: `kmpuiviews/src/jvmTest/.../details/DetailsShareTest.kt`

**Interfaces:**
- Consumes: `QrCodeRepository.shareUrl(url, title)` (now sheet on desktop).
- Produces: `ShareButton(info, onShare: () -> Unit)`; overflow item "QR code" shown when `detailsShareOpensSheet`.

- [ ] **Step 1: Write failing tests** (compose ui-test, JVM): `share icon calls shareUrl with info url and title`; `overflow has QR code item and it opens ShareViaQrCode`.
- [ ] **Step 2:** Run → FAIL.
- [ ] **Step 3:** Implement; on desktop the icon calls `qrCodeRepository.shareUrl(info.url, info.title)` + `shareAnalytics.log(ItemShared(ItemShared.LINK))`; QR dialog moves behind the overflow item. Reuse existing `Res.string` for "QR code" if present, else add one string.
- [ ] **Step 4:** Run `./gradlew :kmpuiviews:jvmTest --tests "*DetailsShareTest"` → PASS.
- [ ] **Step 5:** macOS hand-check all four spots in MangaWorld (+ Details in AnimeWorld). Commit `feat(desktop-share): Details share opens native sheet, QR in overflow`; PR noting Linux/Windows unverified.
