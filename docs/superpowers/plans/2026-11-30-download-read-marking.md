# Download Read Marking Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** A setting that marks chapters/episodes read when their download finishes, read/watched
marking for downloaded chapters and episodes (and streamed episodes), and cleanup of the
`.otaku.json` sidecar that links a download to its chapter.

**Architecture:** Shared pieces live in `kmpuiviews`: the `DownloadSidecar` model (commonMain),
file IO and the orphan sweep (`usesJvmMain` = Android + JVM), and `DownloadReadMarker` /
`WatchProgressTracker` (commonMain). Each app's download path writes the sidecar on success and
calls the marker; readers and players read the sidecar and call the marker. Android schedules a
weekly sweep worker; desktop apps sweep once at launch.

**Tech Stack:** Kotlin Multiplatform, Compose Multiplatform, Koin, WorkManager, proto DataStore,
kotlinx.serialization, Room (`ChapterWatched`, no schema change), kotlin.test (jvmTest).

**Spec:** `docs/superpowers/specs/2026-11-30-download-read-marking-design.md`

## Global Constraints

- Setting default is **off** ("Keep unread"); field `bool markReadOnDownload = 48;` in `settings.proto`. If `origin/develop` has taken 48 by execution time, use the next free number.
- Mark-on-download happens **only when the download finishes successfully**, never on enqueue.
- Mark-on-download uses `addWatched(..., stampReadTime = false)`; reading/watching uses `stampReadTime = true`.
- Episode counts as watched once position ≥ **90%** of a known, positive duration; once per playback.
- Downloads without a sidecar are never marked. No folder-name matching.
- Sidecar names: manga `<chapter folder>/.otaku.json`; anime `<video base name>.otaku.json` beside the video.
- Sidecar JSON: `{ "version": 1, "chapterUrl", "chapterName", "itemUrl", "source" }`.
- No Room migration.
- Every lazy item uses `Modifier.animateItem()` (project rule) if any list is touched.
- Android builds: `noFirebase` variants only. Install to one device with `adb -s <serial> install`, not `installDebug`.

## Review Focus

1. **Already-read chapter finishes downloading with the setting on** — expected: existing read row (with its read time) is left untouched. Test in Task 2.
2. **Incognito source** — expected: no marking from downloads, reader or player. Test in Task 2.
3. **Unknown or zero duration, seeking past 90% and back** — expected: no mark while duration ≤ 0; exactly one mark per playback. Test in Task 2.
4. **Corrupt sidecar JSON or missing/unreadable sweep root** — expected: `read` returns null, sweep skips, nothing throws. Test in Task 1.
5. **Episode requests queued before the update** (request file JSON without `sidecar`) — expected: still decode and download. Test in Task 5.

---

### Task 1: Sidecar model, file IO and orphan sweep

**Files:**
- Create: `kmpuiviews/src/commonMain/kotlin/com/programmersbox/kmpuiviews/downloads/DownloadSidecar.kt`
- Create: `kmpuiviews/src/usesJvmMain/kotlin/com/programmersbox/kmpuiviews/downloads/DownloadSidecars.kt`
- Test: `kmpuiviews/src/jvmTest/kotlin/com/programmersbox/kmpuiviews/downloads/DownloadSidecarsTest.kt`

**Interfaces:**
- Produces:
  - `@Serializable data class DownloadSidecar(val version: Int = 1, val chapterUrl: String, val chapterName: String, val itemUrl: String, val source: String)`
  - `fun interface DownloadSidecarRoots { fun roots(): List<String> }` (commonMain, same file)
  - `object DownloadSidecars` with:
    - `const val CHAPTER_FILE = ".otaku.json"`
    - `fun chapterFile(chapterFolder: File): File`
    - `fun videoFile(video: File): File` → `File(video.parentFile, video.nameWithoutExtension + ".otaku.json")`
    - `fun write(target: File, sidecar: DownloadSidecar)` (write to `target.name + ".tmp"`, then rename)
    - `fun read(target: File): DownloadSidecar?` (null on missing or bad JSON; `Json { ignoreUnknownKeys = true }`)
    - `fun sweep(roots: List<File>): Int` (returns files deleted)

Sweep rules (walk each existing root, max depth 3, skip unreadable dirs):
- File named exactly `.otaku.json` → orphan when its folder has no non-dot file and no `.incomplete`. Delete it, then delete the folder if only dot-files remain.
- File named `<base>.otaku.json` (base non-empty) → orphan when no sibling `f` has `f.nameWithoutExtension == base`. Delete it.

- [ ] **Step 1: Write failing tests**

```kotlin
@Test fun `write then read round trips`()            // read(write(x)) == x
@Test fun `read returns null for corrupt json`()      // file text "{nope" -> null
@Test fun `read ignores unknown keys`()               // extra "foo":1 -> decodes
@Test fun `sweep deletes chapter sidecar with no pages`()       // folder/.otaku.json only -> sidecar + folder gone, returns 1
@Test fun `sweep keeps chapter sidecar with pages`()            // folder/000.png + .otaku.json -> both remain, returns 0
@Test fun `sweep skips incomplete chapter folder`()             // .incomplete + .otaku.json -> both remain
@Test fun `sweep deletes video sidecar with no video`()         // "Ep 1.otaku.json" alone -> deleted
@Test fun `sweep keeps video sidecar beside its video`()        // "Ep 1.mp4" + "Ep 1.otaku.json" -> kept
@Test fun `sweep does not treat subtitles as the video`()       // "Ep 1.en.srt" + "Ep 1.otaku.json" -> sidecar deleted
@Test fun `sweep ignores missing root`()                        // sweep(listOf(File("/nope"))) == 0, no throw
```
Use `kotlin.io.path.createTempDirectory()` per test.

- [ ] **Step 2: Run tests, expect FAIL** — `./gradlew :kmpuiviews:jvmTest --tests "*DownloadSidecarsTest"` → unresolved references.
- [ ] **Step 3: Implement the two files above.**
- [ ] **Step 4: Run tests, expect PASS** (same command).
- [ ] **Step 5: Commit** — `feat(downloads): add download sidecar file and orphan sweep`

---

### Task 2: Setting, read marker and 90% tracker

**Files:**
- Modify: `datastore/src/commonMain/proto/settings.proto` (field 48)
- Modify: `datastore/src/commonMain/kotlin/com/programmersbox/datastore/SettingsHandling.kt` (handler next to `translationLastUsed`)
- Modify: `kmpuiviews/src/commonMain/kotlin/com/programmersbox/kmpuiviews/presentation/settings/general/GeneralSettings.kt` (below `ShowDownloadSettings`)
- Modify: `kmpuiviews/src/commonMain/composeResources/values/strings.xml` (new strings)
- Create: `kmpuiviews/src/commonMain/kotlin/com/programmersbox/kmpuiviews/downloads/DownloadReadMarker.kt`
- Create: `kmpuiviews/src/commonMain/kotlin/com/programmersbox/kmpuiviews/downloads/WatchProgressTracker.kt`
- Modify: `kmpuiviews/src/commonMain/kotlin/com/programmersbox/kmpuiviews/di/RepositoryModule.kt` (`singleOf(::DownloadReadMarker)`)
- Test: `kmpuiviews/src/jvmTest/kotlin/com/programmersbox/kmpuiviews/downloads/DownloadReadMarkerTest.kt`, `WatchProgressTrackerTest.kt`

**Interfaces:**
- Consumes: `DownloadSidecar` (Task 1)
- Produces:
  - `NewSettingsHandling.markReadOnDownload: ProtoStoreHandler<Boolean, …>` (default `false`)
  - `class DownloadReadMarker(favoritesRepository: FavoritesRepository, settings: NewSettingsHandling)`
    - `suspend fun onDownloadFinished(sidecar: DownloadSidecar)` — no-op when setting off, source incognito, or chapter already read; else `addWatched(ChapterWatched(chapterUrl, chapterName, itemUrl), stampReadTime = false)`
    - `suspend fun onFinishedReading(sidecar: DownloadSidecar)` — no-op when incognito; else `addWatched(..., stampReadTime = true)`
  - `class WatchProgressTracker(private val threshold: Float = 0.9f, private val onReached: () -> Unit)`
    - `fun onProgress(positionMs: Long, durationMs: Long)` — calls `onReached` once, the first time `durationMs > 0 && positionMs >= durationMs * threshold`

Incognito check: `favoritesRepository.isIncognito(sidecar.source)`. Already-read check: `favoritesRepository.getChaptersLocal(sidecar.itemUrl).first().any { it.url == sidecar.chapterUrl }`.

Setting UI: `segmentedListItem`-style two-choice row titled "When downloading", options "Keep unread" / "Mark as read". The AnimeWorld label is "Mark as watched": read `KmpGenericInfo.sourceType` or add `open val readVerb` — pick whichever an existing string already varies on; if none, add `val markReadLabel: String get() = "Mark as read"` to `KmpGenericInfo` and override in `GenericSharedAnime`.

- [ ] **Step 1: Write failing tests** (real Room DB via `createTestItemDatabase()`, settings via `createTestNewSettingsHandling()`, repository built as in `FavoritesRepositoryTest`)

```kotlin
@Test fun `download finished does nothing with setting off`()        // no ChapterWatched row
@Test fun `download finished marks without read time when on`()      // row exists, createdAt == 0
@Test fun `download finished keeps an existing read row`()           // pre-insert with stampReadTime=true; createdAt unchanged
@Test fun `download finished skips incognito source`()
@Test fun `finished reading marks with read time`()                  // createdAt > 0
@Test fun `finished reading skips incognito source`()

@Test fun `tracker fires once at 90 percent`()        // 899/1000 no; 900/1000 yes; 950 and 1000 no second call
@Test fun `tracker ignores unknown duration`()        // (5000, 0) and (5000, -1) never fire
@Test fun `tracker fires once after seeking back`()   // 950 -> 100 -> 960 : one call
```

- [ ] **Step 2: Run, expect FAIL** — `./gradlew :kmpuiviews:jvmTest --tests "*DownloadReadMarkerTest" --tests "*WatchProgressTrackerTest"`
- [ ] **Step 3: Add proto field, handler, setting UI, marker, tracker, Koin binding.**
- [ ] **Step 4: Run, expect PASS** (same command), then `./gradlew :mangaworld:assembleNoFirebaseDebug` compiles.
- [ ] **Step 5: Commit** — `feat(downloads): add mark-read-on-download setting and read marker`

---

### Task 3: MangaWorld downloads write the sidecar and mark on finish

**Files:**
- Modify: `mangaworld/shared/src/commonMain/kotlin/com/programmersbox/manga/shared/downloads/MangaDownloadManager.kt` (expect signatures)
- Modify: `mangaworld/shared/src/androidMain/.../downloads/MangaDownloadManager.android.kt`, `DownloadChapterWorker.kt`
- Modify: `mangaworld/shared/src/jvmMain/.../downloads/MangaDownloadManager.jvm.kt`
- Modify: `mangaworld/shared/src/iosMain/.../downloads/MangaDownloadManager.ios.kt`
- Modify: `mangaworld/shared/src/commonMain/.../GenericSharedManga.kt` (pass `infoModel.url`)
- Modify: `mangaworld/desktop/src/jvmMain/kotlin/com/programmersbox/desktop/main.kt:123` (constructor arg)
- Modify: `mangaworld/desktop/src/jvmMain/kotlin/com/programmersbox/desktop/GenericMangaDesktop.kt` if it calls `downloadChapter`

**Interfaces:**
- Consumes: `DownloadSidecars.write/chapterFile` (Task 1), `DownloadReadMarker.onDownloadFinished` (Task 2)
- Produces:
  - `expect class MangaDownloadManager { fun downloadChapter(chapter: KmpChapterModel, mangaTitle: String, itemUrl: String); fun downloadChapters(chapters: List<KmpChapterModel>, mangaTitle: String, itemUrl: String); suspend fun readSidecar(chapterFolder: String): DownloadSidecar? }` (iOS: no-op / `null`)
  - Worker input keys `KEY_ITEM_URL = "itemUrl"`, `KEY_SOURCE = "source"`

Android: `DownloadChapterWorker` becomes a `KoinComponent`. After the `.incomplete` marker is deleted on success, and only when `itemUrl` is present (older queued work lacks it): `DownloadSidecars.write(chapterFile(destDir), …)`, include the sidecar in the existing `MediaScannerConnection.scanFile` call, then `get<DownloadReadMarker>().onDownloadFinished(sidecar)`. Same order in the JVM manager after `INCOMPLETE_MARKER` delete; JVM `DownloadRequest` gains `itemUrl` and `source`; JVM actual constructor gains `readMarker: DownloadReadMarker`.

- [ ] **Step 1: Write failing test** in `mangaworld/shared/src/jvmTest/.../downloads/DownloadCoreTest.kt`: if `executeDownload` can be driven with a fake client there already, add `` `successful download writes sidecar` ``; otherwise skip the unit test for this task and rely on Step 4.
- [ ] **Step 2: Implement plumbing and success hooks.**
- [ ] **Step 3: Build** — `./gradlew :mangaworld:assembleNoFirebaseDebug :mangaworld:desktop:compileKotlinJvm` succeed; `./gradlew :mangaworld:shared:jvmTest` passes.
- [ ] **Step 4: Device check** — download a chapter of the test title (memory: Helmut) with the setting on; `adb -s <serial> shell cat "/sdcard/Download/MangaWorld/<title>/<chapter>/.otaku.json"` shows the JSON; Details row shows read. Setting off: JSON present, row unread.
- [ ] **Step 5: Commit** — `feat(manga): write download sidecar and mark on finish`

---

### Task 4: MangaWorld reader marks downloaded chapters; Android 11+ delete cleanup

**Files:**
- Modify: `mangaworld/shared/src/commonMain/kotlin/com/programmersbox/manga/shared/reader/ReadViewModel.kt`
- Modify: `mangaworld/shared/src/androidMain/kotlin/com/programmersbox/manga/shared/downloads/DownloadedMediaHandler.android.kt:66-85`

**Interfaces:**
- Consumes: `MangaDownloadManager.readSidecar` (Task 3), `DownloadReadMarker.onFinishedReading` (Task 2)

ReadViewModel: add constructor param `downloadReadMarker: DownloadReadMarker` (Koin `viewModelOf` resolves it). Add `private fun markDownloadedRead(folder: String)` → launch, `readSidecar(folder)?.let { onFinishedReading(it) }`. Call it:
- in `chapterRead` / `onTransitionReached` when `isDownloadedPathsMode`, with `downloadedPaths[item.fromChapterListIndex]`;
- in `appendDownloadedChapter` for `downloadedPaths[fromChapterListIndex]`;
- in `loadChapter` paths-mode branch for the chapter being left (`downloadedPaths[old currentChapter]`) — mirrors list mode, which marks on navigation;
- in direct-path mode (`loadDirectFromPath`) when the `ChapterTransition(0, -1)` end is reached, with `mangaReader.filePath`.

Downloaded-mode chapters must not also go through the list-mode `addWatched` (those paths use `list`, empty here — confirm no double write).

DownloadedMediaHandler (API ≥ R branch): after `contentResolver.delete`, run the same check as the pre-R branch: if `File(downloadedChapters.chapterFolder).list().orEmpty().all { it.startsWith(".") }` then `deleteRecursively()`.

- [ ] **Step 1: Build** — `./gradlew :mangaworld:assembleNoFirebaseDebug` and `:mangaworld:shared:jvmTest` pass.
- [ ] **Step 2: Device check (Android 11+)** — unmark the downloaded test chapter in Details, open it from Downloads, scroll to the end; Details shows it read. Delete it from Downloads; `adb -s <serial> shell ls "/sdcard/Download/MangaWorld/<title>/"` no longer lists the chapter folder.
- [ ] **Step 3: Commit** — `feat(manga): mark downloaded chapters read and clean up their folder`

---

### Task 5: AnimeWorld downloads write the sidecar, mark on finish, delete it with the video

**Files:**
- Modify: `animeworld/shared/src/jvmAndroidShared/kotlin/com/programmersbox/anime/shared/downloads/EpisodeDownloader.kt` (`EpisodeDownloadRequest.sidecar`, write after success)
- Modify: `animeworld/shared/src/androidMain/.../downloads/EpisodeDownloadWorker.kt` (marker call after success)
- Modify: `animeworld/src/main/java/com/programmersbox/animeworld/GenericAnime.kt:376-390` (build sidecar)
- Modify: `animeworld/shared/src/jvmMain/.../downloads/AnimeDownloadManager.kt` (`EpisodeDownloadQueue.download` gains `sidecar: DownloadSidecar?`; manager gains `readMarker: DownloadReadMarker?` and calls it after success)
- Modify: `animeworld/desktop/src/jvmMain/kotlin/com/programmersbox/desktop/GenericAnimeDesktop.kt:133-140`, `main.kt:170`
- Modify: `animeworld/shared/src/androidMain/.../downloads/OfflineSubtitles.kt` (`deleteFor` also deletes `DownloadSidecars.videoFile(video)`)
- Modify: `animeworld/shared/src/jvmMain/.../downloads/OfflineSubtitles.kt` (`sidecarFiles` includes it)
- Modify: `animeworld/desktop/src/jvmTest/.../GenericAnimeDesktopTest.kt:44` (lambda arity)
- Test: `animeworld/shared/src/jvmAndroidSharedTest/...` (existing EpisodeDownloader tests), `animeworld/shared/src/jvmTest/.../videos/VideoLibrarySourceTest.kt`

**Interfaces:**
- Consumes: Task 1 (`write`, `videoFile`), Task 2 (`onDownloadFinished`)
- Produces: `EpisodeDownloadRequest(..., val sidecar: DownloadSidecar? = null)`; `fun interface EpisodeDownloadQueue { fun download(storage: KmpStorage, referer: String?, animeTitle: String, episodeName: String, sidecar: DownloadSidecar?): String }`

`EpisodeDownloader.download` writes `DownloadSidecars.videoFile(video)` after the video is complete and before returning. Android worker includes the sidecar path in its `MediaScannerConnection.scanFile` call.

- [ ] **Step 1: Write failing tests**

```kotlin
@Test fun `download writes video sidecar when request has one`()   // progressive fake server -> "<base>.otaku.json" == request.sidecar
@Test fun `download writes no sidecar when request has none`()
@Test fun `request without sidecar field still decodes`()          // readRequestFile on JSON lacking "sidecar" -> sidecar == null
@Test fun `deleteWithSidecars removes the otaku sidecar`()          // VideoLibrarySourceTest
```

- [ ] **Step 2: Run, expect FAIL** — `./gradlew :animeworld:shared:jvmTest :animeworld:desktop:jvmTest`
- [ ] **Step 3: Implement.**
- [ ] **Step 4: Run, expect PASS**; `./gradlew :animeworld:assembleNoFirebaseDebug` builds.
- [ ] **Step 5: Commit** — `feat(anime): write episode download sidecar and mark on finish`

---

### Task 6: AnimeWorld players mark episodes watched at 90%

**Files:**
- Modify: `animeworld/shared/src/commonMain/kotlin/com/programmersbox/anime/shared/VideoScreen.kt` (add `itemUrl: String? = null`, `episodeName: String? = null`, `source: String? = null`)
- Modify: `animeworld/src/main/java/com/programmersbox/animeworld/GenericAnime.kt:265-273` and `animeworld/desktop/.../GenericAnimeDesktop.kt:101-107` (fill them; desktop also passes `episodeUrl = model.url`)
- Modify: `animeworld/shared/src/androidMain/.../videoplayer/VideoViewModel.kt`, `VideoPlayerCompose.android.kt`
- Modify: `animeworld/shared/src/jvmMain/.../videoplayer/VideoPlayerUi.jvm.kt` (where `DesktopPlayer.state` is collected)
- Test: `animeworld/shared/src/jvmTest/.../videoplayer/WatchTargetTest.kt`

**Interfaces:**
- Consumes: `WatchProgressTracker`, `DownloadReadMarker.onFinishedReading`, `DownloadSidecars.read/videoFile`
- Produces: `fun VideoScreen.watchTarget(localVideo: File?): DownloadSidecar?` in `animeworld/shared/src/jvmAndroidShared` — downloads (`downloadOrStream`) → `DownloadSidecars.read(videoFile(localVideo))`; streams → `DownloadSidecar(chapterUrl = episodeUrl, chapterName = episodeName, itemUrl = itemUrl, source = source)` when all non-null; else null.

Android: `VideoViewModel` resolves the target once (`localFile` already exists), holds a `WatchProgressTracker` whose `onReached` launches `onFinishedReading(target)`; `VideoPlayerCompose` feeds it from the existing `WithVideoInfo` position/duration (a `LaunchedEffect` keyed on whole seconds). Desktop: collect `player.state` (`positionMs`, `durationMs`) into a tracker in `VideoPlayerUi.jvm.kt`.

- [ ] **Step 1: Write failing tests**

```kotlin
@Test fun `stream target built from screen fields`()
@Test fun `stream without item url has no target`()
@Test fun `download target read from sidecar`()          // temp video + sidecar
@Test fun `download without sidecar has no target`()
```

- [ ] **Step 2: Run, expect FAIL** — `./gradlew :animeworld:shared:jvmTest --tests "*WatchTargetTest"`
- [ ] **Step 3: Implement.**
- [ ] **Step 4: Run, expect PASS**; build `:animeworld:assembleNoFirebaseDebug` and `:animeworld:desktop:compileKotlinJvm`.
- [ ] **Step 5: Emulator check** (memory: `civit_ci_repro`, port 5584) — stream an episode, seek to 91%, back out; Details shows it watched. Same for a downloaded episode opened from Videos.
- [ ] **Step 6: Commit** — `feat(anime): mark episodes watched at 90 percent`

---

### Task 7: Orphan sweep — Android worker and desktop startup

**Files:**
- Create: `kmpuiviews/src/androidMain/kotlin/com/programmersbox/kmpuiviews/workers/OrphanSidecarWorker.kt`
- Modify: `kmpuiviews/src/androidMain/kotlin/com/programmersbox/kmpuiviews/repository/BackgroundWorkHandlerImpl.kt` (`setupPeriodicCheckers`)
- Modify: `mangaworld/src/main/java/com/programmersbox/mangaworld/GenericManga.kt` (bind roots: `Downloads/MangaWorld`)
- Modify: `animeworld/src/main/java/com/programmersbox/animeworld/GenericAnime.kt` (bind roots: `context.folderLocation`)
- Modify: `mangaworld/desktop/src/jvmMain/kotlin/com/programmersbox/desktop/main.kt`, `animeworld/desktop/src/jvmMain/kotlin/com/programmersbox/desktop/main.kt`

**Interfaces:**
- Consumes: `DownloadSidecarRoots`, `DownloadSidecars.sweep` (Task 1)

Worker: `CoroutineWorker`, `KoinComponent`; `getKoin().getOrNull<DownloadSidecarRoots>()` → null means `Result.success()`; sweep inside `runCatching`, always `Result.success()`; set crash key `"last_worker"` to `"OrphanSidecarWorker"` like `AppCleanupWorker`. Missing storage access shows up as unreadable dirs, which the sweep skips.

Schedule in `setupPeriodicCheckers`: `enqueueUniquePeriodicWork("orphanSidecars", ExistingPeriodicWorkPolicy.KEEP, PeriodicWorkRequestBuilder<OrphanSidecarWorker>(7, TimeUnit.DAYS)` with `setRequiresDeviceIdle(true)` and `setRequiresBatteryNotLow(true)`.

Desktop: in each `main.kt`, after the window is shown, `scope.launch(Dispatchers.IO) { delay(5.seconds); runCatching { DownloadSidecars.sweep(roots) }.onFailure { it.printStackTrace() } }` with roots from the manga `rootDir` setting / `animeDesktopSettings.downloadsDirectory.get()`.

- [ ] **Step 1: Build** — `./gradlew :mangaworld:assembleNoFirebaseDebug :animeworld:assembleNoFirebaseDebug :mangaworld:desktop:compileKotlinJvm :animeworld:desktop:compileKotlinJvm`
- [ ] **Step 2: Device check** — create an orphan: `adb -s <serial> shell 'mkdir -p "/sdcard/Download/MangaWorld/Helmut/Orphan" && echo {} > "/sdcard/Download/MangaWorld/Helmut/Orphan/.otaku.json"'`; force a run with `adb -s <serial> shell cmd jobscheduler run -f <package> <jobId>` (find the id with `adb shell dumpsys jobscheduler | grep -A3 OrphanSidecar`); folder gone.
- [ ] **Step 3: Desktop check** — same orphan under `~/Downloads/MangaWorld`, run `./gradlew :mangaworld:desktop:run`, folder gone after ~5 s.
- [ ] **Step 4: Commit** — `feat(downloads): sweep orphan download sidecars`

---

### Task 8: Docs

**Files:**
- Modify: the docs-site page covering downloads (find with `grep -ril download docs/` under the MkDocs content dir)

- [ ] **Step 1:** Add the "When downloading" setting and the read/watched behavior for downloads and streams (90%).
- [ ] **Step 2: Commit** — `docs: describe download read marking`
