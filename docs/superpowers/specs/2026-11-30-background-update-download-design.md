# Background update downloads (desktop)

Mockup: `background-updates-mockup.html` (artifact QMjDopCX8ccKMTed6xnaoz).

## Why

Desktop users have to answer the launch "Update available" dialog and wait for the download. Users who
want to stay current should get new versions without being asked, and keep full control over when the
app restarts.

## Goals

- New setting **Download in the background** (desktop only, all three apps).
- When on: check GitHub on launch and every 6 hours while the app is open. A found version downloads
  silently. When the download is ready, show a banner and a toolbar chip; restart only when the user
  says so.
- Toolbar chip shows download progress, then "Restart to update".

## Non-goals

- Installing on quit. The updater only does install-and-restart; restart is the only way to install.
- Any Android change.
- Changing anything for users who don't turn the setting on.

## Anti-goals

- A restart without the user's click.
- Pop-ups during a background check or download (errors included).

## Decisions (user)

- **Setting placement: variant A.** A "Download in the background" switch row sits under "Check
  automatically" in `UpdatesSettingsGroup`, indented, disabled when "Check automatically" is off.
  Variant B (single Off / Notify me / Download choice) was rejected.
- **Default off.** Existing behavior stays: "Check automatically" alone is still launch-only and still
  shows the launch dialog.
- **Toolbar chip: yes.**
- **No install on quit.**

## Behavior

1. Setting on, app launches: `checkOnLaunch` runs silently. If a version is found and it is not the
   skipped version, download starts at once. The launch dialog is not shown.
2. Every 6 hours while open (timer starts at launch; a manual Check now restarts the count): same
   silent check plus download. The timer runs only when both switches are on; toggling either takes
   effect without a restart.
3. Up to date: nothing visible beyond the Settings row status.
4. Downloading: Settings row shows progress (as today). Toolbar chip shows a progress ring and
   "34.0 · 42%". Clicking the chip opens Settings › Updates.
5. Ready: in-app banner via `InAppNotifier` ("MangaWorld 34.0 is ready", action Restart). Chip changes
   to a restart icon + "Restart to update"; clicking it opens the existing Restart dialog. Timer checks
   stop until restart. Dismissing the banner keeps the chip.
6. Error (check or download): Settings row error state only, no banner, no dialog. Retry happens at the
   next 6-hour tick.
7. Skipped version: never auto-downloaded. A newer one is.
8. Unsupported (running from Gradle): switch disabled, no timer, no chip (as today).
9. Manual controls (Check now, Download, Cancel, Restart, Download from GitHub) work as today. A user
   Cancel of a background download returns to Available; the next tick may start it again.

## Shape of the change

- `Platform.jvm.kt` (`MangaDesktopSettings`): new `downloadUpdatesInBackground` boolean, default false.
- `UpdatePrefs`: add `downloadInBackground()` (and a flow or re-read per tick so toggles apply live).
- `DesktopUpdater`: a periodic loop (6 h, injectable interval/clock for tests); background checks call
  `download()` instead of raising the launch dialog; a `background` flag so a background download's
  Ready state fires the banner instead of the dialog; skip timer checks while Downloading/Ready.
- `UpdatesSettingsGroup`: new sub-row; count goes 4 → 5.
- `TabToolbar`: update chip before the search icon, visible in Downloading and Ready.
- Ready banner via `InAppNotifier` (one-liner send API).
- Tests: extend `DesktopUpdaterTest` with fakes: launch with setting on downloads without dialog; tick
  checks after 6 h; skipped version not downloaded; Ready pauses ticks; error shows no dialog; setting
  off keeps today's behavior.

## Left to the builder

- Exact chip styling (follow mockup: primary-container pill, 16 dp ring).
- How the timer is started (Koin singleton scope already exists in `DesktopUi.kt`).
- Whether the banner fires once per Ready or again on each app focus (my call: once).
