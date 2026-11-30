# Background Work Screen Redesign

Approved mockup: `docs/superpowers/specs/2026-11-30-worker-screen-mockup.html`
(live: https://claude.ai/artifact/5MvfmsELtbPWYHcCpFs3fW). Approved 2026-11-30.

Replaces `WorkerInfoScreen` (title "Worker Info", grouped `ListItem`s with a bare cancel X).

## Screen (top to bottom)

1. **Running now (hero)**: one card per running worker. Title, progress label (e.g. source
   name), "started Xm ago", big `current / max` count + percent and a wavy progress bar when
   progress is known, otherwise an indeterminate bar. Run-now runs carry a "Run now" tag.
   ⋮ opens an inline stop confirm. "Details" expands the same detail block a card has.
   When nothing runs: one row "Nothing running · next: <title> in <countdown>" (no "next"
   part when nothing is scheduled).
2. **Timeline**: always visible, never collapses. Window = 2 h back to 22 h ahead. One lane per
   live worker (scheduled, waiting, running). Filled dot per future run (repeat interval),
   running work = bar from start to now, waiting work = dashed line to next run, red "now"
   line. Tap a lane: running → expand its hero Details; otherwise select filter All, expand
   and scroll to its card, flash it.
3. **Filter chips**: All, Scheduled, Waiting, Done, Failed, each with a count. Failed count is
   red when > 0. Running work is never in the list (the hero owns it). "Expand all /
   Collapse all" text button beside the "All work" label.
4. **Cards**: icon, title, one-line status ("Next run in 2h 14m" / waiting reason / last
   result), state chip, chevron. Expanded: description, schedule chip ("Repeats every 3
   hours" / "One time"), next/last-run chip, **Recent runs strip**, key/value details
   (schedule, next/last run, worker, id, tags, progress map), actions: Copy details,
   Run now (when allowed and scheduled), Cancel… with inline confirm.
5. **Top bar**: "Background work", action "Clear finished work" (`WorkRepository.pruneWork()`).

### Recent runs strip
Header "Recent runs" + "<ok>/<total> succeeded". Bars oldest → newest, newest outlined.
Green = succeeded (100% height), red = failed (62%), amber = stopped (40%: constraints not
met, retry, cancelled, app closed mid-run). Tap a bar → snackbar
"<weekday time> · <result message> · took <duration>". Bars grow in (staggered) only when
the card opens, not on every recomposition.

### Copy
| Key | Text |
|---|---|
| worker_screen_title | Background work |
| worker_running_now | Running now |
| worker_today | Today |
| worker_all_work | All work |
| worker_nothing_running | Nothing running |
| worker_next_in | next: %1$s in %2$s |
| worker_expand_all / worker_collapse_all | Expand all / Collapse all |
| worker_filter_all/scheduled/waiting/done/failed | All / Scheduled / Waiting / Done / Failed |
| worker_empty_filter | No %1$s work right now. |
| worker_recent_runs | Recent runs |
| worker_succeeded_count | %1$d/%2$d succeeded |
| worker_run_now | Run now |
| worker_run_now_started | %1$s started. Your schedule is unchanged. |
| worker_run_now_already | %1$s is already running |
| worker_copy_details / worker_details_copied | Copy details / Details copied |
| worker_cancel / worker_cancel_confirm_periodic | Cancel… / It won't run again until the app reschedules it on next launch. |
| worker_cancel_confirm_once | This can't be undone. |
| worker_stop_confirm_periodic | Stop this? Work done so far keeps its results. It runs again at its next scheduled time. |
| worker_stop_confirm_run_now | Stop this? Your scheduled run is not affected. |
| worker_keep_running / worker_stop / worker_keep / worker_cancel_work | Keep running / Stop / Keep / Cancel work |
| worker_clear_finished / worker_cleared | Clear finished work / Cleared finished work |
| worker_repeats_every_hours / worker_repeats_daily / worker_one_time | Repeats every %1$d hours / Repeats every day / One time |

## Data

### All workers (Android)
List every WorkManager work item in any state:
`workManager.getWorkInfosFlow(WorkQuery.fromStates(*WorkInfo.State.entries.toTypedArray()))`.
Friendly title, description and icon come from a `WorkerDisplay` registry keyed by worker
class name (`SomeWorker::class.java.name`, so R8 renames stay consistent). Modules contribute
entries through Koin. Unknown workers fall back to the class simple name.

### Run now
A separate `OneTimeWorkRequest` of the same worker class, tag `runNow`, unique name
`runNow_<workerKey>`, `ExistingWorkPolicy.KEEP`, no input data. The scheduled periodic request
is never touched. Only offered for workers whose display entry allows it. Desktop: runs the
task in-app (existing manual check path for `sync`).

### Run history (both platforms)
New Room database `work_runs.db` (separate from `ItemDatabase`). Row per run: worker key,
work id, started at, ended at, result (Succeeded / Failed / Stopped), message.
- Trim to the newest **20 runs per worker** on every insert.
- Weekly cleanup (at most once per **7 days**): delete runs older than **30 days** (this also
  drops history of workers that no longer exist) and close open runs older than 1 day as
  Stopped. Android runs it from `AppCleanupWorker`; desktop on app start.

Recording, Android = **hybrid**:
- An app-wide watcher observes all WorkInfo and records start (first seen RUNNING) and end
  (RUNNING → SUCCEEDED/FAILED/CANCELLED, or RUNNING → ENQUEUED for periodic work). Periodic
  RUNNING → ENQUEUED is Succeeded unless the stop reason is a constraint (Stopped, "Waiting for
  <constraint>") or runAttemptCount > 0 (Stopped, "Will retry").
- Our own periodic kmpuiviews workers (UpdateFlowWorker, SourceUpdateChecker, AppCheckWorker,
  DailyOverviewWorker, AppCleanupWorker) report failures with a message explicitly, because
  they swallow exceptions and return success.

Recording, desktop: `SyncCheckWorker`, `BackupWorker`, `RestoreWorker` record their own runs
(they run either in-app or in the scheduler's headless process, both write the same DB).

### Desktop
`DesktopTaskScheduler.getAllTasks()` (`TaskInfo`: state, lastRunMs, nextRunMs, runCount,
lastResult) polled every 3 s while the screen is open, plus the in-app manual-check tracker
for live progress, plus run history (re-queried on each poll because the scheduler process
writes it). Layout at ≥ two-pane width: hero + timeline across the top, chips + list left,
selected task's detail right. Desktop detail adds run count, last result and owner
("launchd/systemd/Task Scheduler (OS scheduler)" or "In-app runner").
