# Notification Settings Screen Redesign

Approved mockup: `docs/superpowers/specs/2026-12-02-notification-settings-mockup.html`
(live: https://claude.ai/artifact/8ep62rf2yRvjYR3XygEp8q, version 2). Approved 2026-12-02.
Picked from proposals A–D (https://claude.ai/artifact/CCp5sgDsH1mVystMchsGep): A's hero card
on top of everything from B except B's delete row.

Replaces the body of `NotificationSettings` in
`kmpuiviews/src/commonMain/.../presentation/settings/notifications/NotificationSettingsScreen.kt`.
Same entry points (Nav3 settings entry, `NotificationSettingsActivity`). Android and desktop.

## Screen (top to bottom)

1. **Hero card** (from A). Container `primaryContainer` when checks are on, `surfaceContainerHighest`
   when off; color animates. Contents:
   - Bell icon in a rounded square. It wiggles once when checks turn on.
   - Headline: "Checking every N h" (on) / "Update checks off" (off). While a check runs:
     "Checking now". The text rolls vertically when it changes.
   - Subline: "Next check at <time>" (time only, no date) (on, time known), "Waiting for the next check" (on, time
     unknown), "You won't get update notifications" (off). While a check runs: the source
     label of the running work plus "<progress> of <max>" when known.
   - Main switch (the old "Check for periodic updates"). Turning it off keeps today's
     "Are you sure you want to stop checking?" confirm dialog. Turning it on needs no confirm.
   - Wavy progress bar while a check runs (determinate when progress and max are known,
     otherwise indeterminate).
   - Two stats from the last report: **new** (`updatedCount`) and **sources failed** (number of
     distinct sources in `sourceFailures` plus `itemFailures`). "–" for both when there is no
     report. Numbers roll when they change.
   - Buttons: **Check now** (filled, `checkManually()`, disabled while a check runs) and
     **View errors** (tonal, badge with the failed-source count; navigates to
     `Screen.UpdateCheckErrors`; disabled when there is no report).
2. **Schedule** section (from B). Collapses (expand + fade) when checks are off.
   - **24-hour dial**: ring with hour labels 6 / 12 / 18 / 24. One dot per check in the next
     24 hours, starting at the next check time (or now, when unknown) and stepping by the
     interval. The first dot is larger and filled. Centre: checks per day ("4" / "checks a day",
     singular "check a day" for 1). Dots pop in staggered when the interval changes. While a
     check runs an arc sweeps clockwise from the first dot by `progress / max` of one interval.
   - **Stepper**: − / + around "every N hours". Steps: 1, 2, 3, 4, 6, 8, 12, 24. A stored
     value between steps (the old slider allowed any 1–24) is shown as is; − moves to the
     next lower step, + to the next higher. − disabled at 1, + disabled at 24.
   - **Condition tiles** (three in a row): Network, Charging, Battery. "On" tiles use
     `tertiaryContainer` and a rounder corner (shape morph).
     - Network: tap cycles Any → Wi‑Fi → Mobile → Any (`Connected` → `Unmetered` → `Metered`).
       Tile reads as "on" when not Any. Sublabel: Any / Wi‑Fi / Mobile.
     - Charging: toggles `requiresCharging`. Sublabel: Required / Not needed.
     - Battery: toggles `requiresBatteryNotLow`. Sublabel: Not low / Any level.
3. **Activity** (from B). A short log built from the last report and the next check:
   - Summary entry (time = report finish): "N updates" + "X checked · Y failed".
   - One entry per failed source, at most 3: source name + `failureMessage(kind, httpCode)`.
     Tapping it opens `Screen.UpdateCheckErrors`.
   - "Stopped early" entry when `stoppedEarly != null`, also opening the errors screen.
   - "Next check" entry (time = next check) when checks are on and the time is known.
   - No report: one entry "No update check yet" (existing `uc_no_report`).
   - New entries slide in from above (the screen is a scrolling `Column` in `SettingsScaffold`,
     not a lazy list, so this is `AnimatedVisibility` per entry keyed by entry, plus
     `animateContentSize()` on the group).
4. **Settings rows**: **Restore after restart** switch (`notifyOnReboot`, today's "Notify on Boot")
   and **Reset update queue** (today's "Clear update queue": `pruneWork()` +
   `restartUpdateChecks()` + success notifier). Reset is hidden when `canPruneWork` is false
   (desktop).

## Removed

- "Delete saved notifications" row, its dialog and the saved-notification count. The
  ViewModel no longer reads `getAllNotificationCount()` or calls `cancelGroup()`.
- "Last update check time" row (start/end text) — replaced by the hero and Activity.
- Separate "Update check errors" row — replaced by View errors and Activity entries.
- Per-WorkInfo "Manual Check:" / "Scheduled Check:" rows — replaced by hero progress and
  the Next check entry.
- Interval slider and network list dialog — replaced by stepper and tile.

## Next check time

1. Android: `nextScheduleTimeMillis` of the first `allWorkCheck` item whose state is
   `ENQUEUED`, if it is in the future.
2. Otherwise `updateCheckingStart + interval hours`, if in the future.
3. Otherwise unknown.

## Running check

A check is running when any `manualCheck` or `allWorkCheck` item has state `RUNNING`; manual
wins when both. Progress and max come from that item.

## Copy

| Key | Text |
|---|---|
| `ns_headline_on` | Checking every %1$d h |
| `ns_headline_off` | Update checks off |
| `ns_headline_running` | Checking now |
| `ns_next_at` | Next check at %1$s |
| `ns_next_unknown` | Waiting for the next check |
| `ns_off_sub` | You won't get update notifications |
| `ns_running_progress` | %1$s · %2$d of %3$d |
| `ns_stat_new` | new last check |
| `ns_stat_failed` | sources failed |
| `ns_check_now` | Check now |
| `ns_view_errors` | View errors |
| `ns_schedule` | Schedule |
| `ns_every_hours` (plural) | every %1$d hour / every %1$d hours |
| `ns_checks_per_day` (plural) | check a day / checks a day |
| `ns_check_more_often` | Check more often |
| `ns_check_less_often` | Check less often |
| `ns_network` / `ns_network_any` / `ns_network_wifi` / `ns_network_mobile` | Network / Any / Wi‑Fi / Mobile |
| `ns_charging` / `ns_charging_on` / `ns_charging_off` | Charging / Required / Not needed |
| `ns_battery` / `ns_battery_on` / `ns_battery_off` | Battery / Not low / Any level |
| `ns_activity` | Activity |
| `ns_activity_checked` | %1$d checked · %2$d failed |
| `ns_activity_stopped` | Stopped early |
| `ns_activity_next` | Next check |
| `ns_restore_title` | Restore after restart |
| `ns_restore_summary` | Repost saved notifications after a reboot or app update |
| `ns_reset_title` | Reset update queue |
| `ns_reset_summary` | Cancel stuck checks and schedule again |

Reused: `uc_summary_updates`, `uc_no_report`, `are_you_sure_stop_checking`, `yes`, `no`,
`cleared`, `notification_settings`. Strings that become unused (`delete_saved_notifications_title`,
`delete_notifications_summary`, `are_you_sure_delete_notifications`, `deleted_notifications`,
`last_update_check_time`, `check_for_periodic_updates`, `clear_update_queue`,
`clear_update_queue_summary`) are removed only if no other code references them.

## Motion

| Moment | Compose |
|---|---|
| Hero color on/off | `animateColorAsState` |
| Bell wiggle on turn-on | `Animatable` rotation keyframes |
| Headline / stat rolls | `AnimatedContent` + `slideInVertically` / `slideOutVertically` |
| Schedule collapse | `AnimatedVisibility(expandVertically() + fadeIn())` |
| Dial dots pop in staggered | per-dot `Animatable` scale, spring, 40 ms delay per index |
| Dial arc while checking | `animateFloatAsState` sweep in `Canvas.drawArc` |
| Hero progress | `LinearWavyProgressIndicator` |
| Tile shape morph | `animateDpAsState` corner radius |
| Activity entries | `AnimatedVisibility(slideInVertically + fadeIn)` per entry, `animateContentSize()` on the group |

Specs come from `MaterialTheme.motionScheme` where one fits.
