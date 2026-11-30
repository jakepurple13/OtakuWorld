# Download read marking — design

Mockup: https://claude.ai/artifact/VwhJXmHzft9RGCjrifbXaZ

Apps: MangaWorld and AnimeWorld (Android + desktop). NovelWorld has no downloads.

## Goals

1. A setting that marks a chapter/episode read when its download finishes, or keeps today's
   behavior (download leaves it unread).
2. Reading a downloaded chapter, or watching a downloaded episode, marks it read/watched.
3. Streamed AnimeWorld episodes are marked watched too (today nothing in AnimeWorld marks an
   episode watched; only manual marks and the TV app do).
4. The per-download metadata file never piles up.

## Decisions

- Mark-on-download happens when the download **finishes**, never on enqueue. A failed download
  never marks.
- An episode counts as watched once playback passes **90%** of its duration. Checked once per
  episode per playback session.
- Downloads made before this change have no sidecar and are **skipped**. No matching by folder
  name.
- Orphan sidecars are removed by delete paths, a weekly Android worker and a desktop startup
  sweep.

## Setting

- `datastore/src/commonMain/proto/settings.proto`: new `bool markReadOnDownload` (default false).
- `SettingsHandling.kt`: `ProtoStoreHandler` + `rememberMarkReadOnDownload()`.
- `GeneralSettings.kt`: segmented setting "When downloading" under "Show download button":
  "Keep unread" / "Mark as read" ("Mark as watched" in AnimeWorld).

## Sidecar file

Written by the download worker on success only.

- Manga: `<root>/<title>/<chapter>/.otaku.json`
- Anime: `<folder>/<video base name>.otaku.json`

```json
{ "version": 1, "chapterUrl": "…", "chapterName": "…", "itemUrl": "…", "source": "…" }
```

Plumbing: `MangaDownloadManager.downloadChapter(s)` (expect + android/jvm/ios) and
`EpisodeDownloadRequest` gain the title URL; `GenericSharedManga` / `GenericAnime` /
`GenericAnimeDesktop` pass `infoModel.url`. Worker input data carries chapter URL, chapter name,
title URL and source name.

## Marking

| Trigger | Where | Call |
|---|---|---|
| Download finishes, setting on | Manga `DownloadChapterWorker` + jvm manager; anime episode download worker + desktop download | `addWatched(..., stampReadTime = false)` |
| Downloaded chapter reaches its end | `ReadViewModel` downloaded-paths / direct-path mode, reading the sidecar | `addWatched(..., stampReadTime = true)` at the end-of-chapter transition or when moving to the next chapter |
| Downloaded episode passes 90% | `VideoViewModel` (Android) + desktop player, reading the sidecar | `addWatched(..., stampReadTime = true)` |
| Streamed episode passes 90% | Same players, using the episode they were opened with | `addWatched(..., stampReadTime = true)` |

`addWatched` already skips incognito sources. No Room migration.

## Cleanup

Delete paths:

- Manga delete from Details: covered (`deleteRecursively()`).
- Manga Downloads screen, Android ≤ 10: covered (folder removed when only dot-files remain).
- Manga Downloads screen, Android 11+: **new** — after the MediaStore delete, remove the chapter
  folder once only dot-files remain.
- Anime (Downloads screen, Free up space): **new** — include `<base>.otaku.json` in
  `OfflineSubtitles.deleteFor` (Android) and `OfflineSubtitles.sidecarFiles` (desktop).

Sweep — `sweepOrphanSidecars(roots: List<File>)` in each app's shared module (`java.io.File`,
Android + JVM):

- Manga orphan: chapter folder with `.otaku.json`, no page images, no `.incomplete` marker. Delete
  the sidecar, then the folder if only dot-files remain.
- Anime orphan: `<base>.otaku.json` with no sibling `<base>.*` video.

Runs from:

- Android: `OrphanSidecarWorker` (`CoroutineWorker`), `enqueueUniquePeriodicWork(KEEP)` weekly,
  idle + battery-not-low, registered at app start. Returns success without work when storage
  access is missing (AnimeWorld without `MANAGE_EXTERNAL_STORAGE`).
- Desktop: each app's `main.kt` launches one sweep on `Dispatchers.IO` a few seconds after the
  window opens. Failures are logged only.

## Tests (jvmTest)

- Download success writes the sidecar; with the setting on it writes `ChapterWatched` without a
  read time; with it off, nothing.
- Downloaded-paths reader writes `ChapterWatched` at chapter end; missing sidecar writes nothing.
- 90% rule marks once; below 90% does not.
- Each delete path leaves no sidecar.
- Sweep deletes orphans, keeps sidecars with media, skips `.incomplete`, removes dot-only folders.
