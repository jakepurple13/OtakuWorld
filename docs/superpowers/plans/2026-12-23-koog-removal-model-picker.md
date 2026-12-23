# Koog Removal and AI Model Picker Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Remove Koog completely and let people pick Qwen3, Qwen3 Light, their own file or Gemini Nano on one AI page, without a model crash ever trapping the app.

**Architecture:** Engines keep the existing `SummaryEngine` interface; `DefaultAiText` stays the only caller. Android's file-based models all run through one `LocalEngine` on a `LocalModelRunner`, which talks to LiteRT-LM behind an `LlmRuntime` interface. Everything that decides (health, picking, downloading, moving old settings) is plain JVM code in `:kmpuiviews` `usesJvmMain` or `commonMain`, so `jvmTest` covers it; Android classes only wire it up. Desktop calls Ollama over HTTP.

**Tech Stack:** Kotlin Multiplatform, Compose Multiplatform, Koin, DataStore, WorkManager, Ktor, LiteRT-LM 0.21.0.

**Spec:** `docs/superpowers/specs/2026-12-23-koog-removal-model-picker-design.md`

**Two pull requests:** Part 1 (Tasks 1 to 4) removes Koog. Part 2 (Tasks 5 to 13) adds the picker. Do not cut a release between them: after Part 1 Android can only import a file, not download one.

## Global Constraints

- Android runtime: `com.google.ai.edge.litertlm:litertlm-android:0.21.0`, in `androidMain` only. Its classes are Java 25 bytecode and tests run on 21, so no test and no `usesJvmMain` file may reference `com.google.ai.edge.litertlm`.
- Every conversation passes `ThinkingConfig(false)`. Engines use `maxNumTokens = 4096`, `maxOutputToken = 512`, the values the phone test used.
- Model files download from the pinned revision, never `main`. Exact values are in Task 5.
- Features never depend on each other or on shell. Models, workers and repositories go in core (`:kmpuiviews`).
- User-visible text goes in `kmpuiviews/src/commonMain/composeResources/values/strings.xml`. Say "fast mode" and "slower mode", never GPU or CPU.
- Lazy items use `Modifier.animateItem()`.
- Use `noFirebase` builds. Ask the user before any hands-on phone, emulator or desktop test.
- Paths below: `CORE` = `kmpuiviews/src`, `DAILY` = `kmpuiviews/feature/dailyoverview/src`, `SET` = `kmpuiviews/feature/settings/src`, `SHELL` = `kmpuiviews/shell/src`, `PKG` = `kotlin/com/programmersbox/kmpuiviews`.
- Commit messages end with `Co-Authored-By: Claude Opus 5.6 <noreply@anthropic.com>`. Run `/verify` right before each code commit.

## Review Focus

1. The model crashes the app during the check after a download. WorkManager restarts the job on the next start: it must not check again by itself, or the app crashes in a loop. (Task 8)
2. The user picks a model, then its file disappears (storage cleaned, backup restored on a new phone). AI must fall back to another ready model or show "Not set up", never throw. (Task 7)
3. The user cancels an answer, or leaves the screen while the model loads. That must not count as a crash. (Task 7)
4. The download server ignores the resume request and sends the whole file again, or the file on disk is already longer than expected. The result must not be a corrupt file. (Task 8)
5. An old backup is restored after the update, and the user has since imported a Gemma file again. Old settings move over, but that file must survive. (Task 10)

---

# Part 1: Koog out

### Task 1: Desktop talks to Ollama directly

**Files:**
- Move: `kmpuiviews/feature/translation/src/jvmMain/.../translation/ollama/OllamaClient.kt` to `CORE/jvmMain/PKG/ollama/OllamaClient.kt` (features cannot share it otherwise)
- Rewrite: `DAILY/jvmMain/PKG/dailyoverview/OllamaEngine.kt`
- Create: `CORE/commonMain/PKG/domain/aitext/OllamaModels.kt`, `CORE/jvmMain/PKG/ollama/DefaultOllamaModels.kt`, `SET/commonMain/PKG/presentation/settings/ai/OllamaPanel.kt`
- Modify: `datastore/.../DataStoreHandling.kt`, `CORE/jvmMain/.../PlatformAutomaticOrder.jvm.kt`, `AiSettingsScreen.kt`, `AiSettingsViewModel.kt`, `SHELL/jvmMain/PKG/di/AppModule.jvm.kt`
- Delete: `DAILY/jvmMain/.../LocalModelEngine.kt` and its test, the `litertlm-jvm` dependency (three build files and `gradle/desktop.versions.toml`), `KoogEnginesTest.kt`, the desktop file drop in `ModelFileDrop*.kt`
- Test: `DAILY/jvmTest/PKG/dailyoverview/OllamaEngineTest.kt`, the moved client's existing tests

**Interfaces:**
- Produces: `class OllamaClient(http: HttpClient, baseUrl: suspend () -> String)` with the existing methods plus `fun chatStream(model: String, system: String, user: String): Flow<String>`
- Produces: `DataStoreHandling.aiOllamaModel` (string key `"aiOllamaModel"`, default `""`)
- Produces:
```kotlin
data class OllamaChoice(val name: String, val sizeBytes: Long)
sealed interface OllamaModelsState {
    data object Loading : OllamaModelsState
    data class NotRunning(val url: String) : OllamaModelsState
    data class Running(val url: String, val models: List<OllamaChoice>, val selected: String?) : OllamaModelsState
}
interface OllamaModels { val state: StateFlow<OllamaModelsState>; suspend fun refresh(); suspend fun select(name: String) }
```

- [ ] **Step 1: Write `OllamaEngineTest` with a Ktor `MockEngine`**

```kotlin
@Test fun `server down asks for setup`()            // status() is NeedsSetup(do_setup_ollama_not_running)
@Test fun `no model picked asks for one`()          // aiOllamaModel "" -> NeedsSetup(do_setup_pick_ollama_model)
@Test fun `picked model without tag matches latest`() // "llama3.2" picked, "llama3.2:latest" installed -> Ready
@Test fun `picked model was deleted asks for one`() // picked not in /api/tags -> NeedsSetup(do_setup_pick_ollama_model)
@Test fun `streams deltas in order`()               // two NDJSON lines "Hel","lo" -> toList() == listOf("Hel", "lo")
@Test fun `error line fails the flow`()             // {"error":"boom"} -> throws with message "boom"
@Test fun `uses the address set for translation`()  // baseUrl "http://box:1234" -> request host is "box"
```

- [ ] **Step 2: Run `./gradlew :kmpuiviews:feature:dailyoverview:jvmTest --tests "*OllamaEngineTest"`.** Expected: compile failure.
- [ ] **Step 3: Move the client and add `chatStream`.** POST `/api/chat` with `"stream": true`, one JSON object per line, emit `message.content`, fail on `error`, same timeouts as `chat`. Translation's DI passes `{ settings.ollamaUrl.get() }`.
- [ ] **Step 4: Rewrite `OllamaEngine(client: OllamaClient, dataStore: DataStoreHandling)`.** No Koog imports. `platformAutomaticOrder` on JVM becomes `listOf(SummaryEngineId.Ollama)`.
- [ ] **Step 5: Add `OllamaPanel`** as in the approved mockup's Desktop view: "Ollama", running state, address with "same address as translation", a radio row per model with its size, Try it, Refresh. `NotRunning` and an empty list keep today's strings. `AiSettingsViewModel` takes `ollama: OllamaModels? = null`; the screen shows the panel instead of `EngineCard` when it is not null.
- [ ] **Step 6: Carry over the old choice.** In `DefaultOllamaModels`, before the first read: when `aiOllamaModel` is blank and the stored string `koogCompany` is `"Ollama"`, copy `koogModel` into it. Test: `old AI Helper Ollama model carries over` and `a cloud company is not copied`.
- [ ] **Step 7: Delete the desktop LiteRT files and dependency.** `git grep -n litertlm -- '*.kts' '*.toml'` prints nothing.
- [ ] **Step 8: Run** `./gradlew :kmpuiviews:jvmTest :kmpuiviews:feature:dailyoverview:jvmTest :kmpuiviews:feature:settings:jvmTest :kmpuiviews:feature:translation:jvmTest :mangaworld:desktop:compileKotlinJvm`. Expected: BUILD SUCCESSFUL.
- [ ] **Step 9: Commit** `feat: desktop AI talks to Ollama directly`.

### Task 2: Android runs LiteRT-LM without Koog

**Files:**
- Create: `CORE/usesJvmMain/PKG/domain/aimodel/LlmRuntime.kt`, `CORE/usesJvmMain/PKG/domain/aimodel/LocalModelRunner.kt`, `DAILY/androidMain/PKG/dailyoverview/LiteRtRuntime.kt`, `DAILY/usesJvmMain/PKG/dailyoverview/LocalEngine.kt`
- Modify: `SummaryEngine.kt`, `PlatformAutomaticOrder.android.kt`, `KmpOtakuApp.kt`, `AppModule.android.kt`, `gradle/android.versions.toml`, `DAILY/../build.gradle.kts`, `CORE/androidMain/AndroidManifest.xml`
- Delete: `GemmaEngine.kt`
- Test: `CORE/jvmTest/PKG/domain/aimodel/LocalModelRunnerTest.kt`, `DAILY/jvmTest/PKG/dailyoverview/LocalEngineTest.kt`

**Interfaces:**
- Produces:
```kotlin
interface LlmRuntime { suspend fun open(file: File, fast: Boolean): LlmSession } // throws when it cannot start
interface LlmSession { fun generate(system: String, user: String): Flow<String>; suspend fun close() }

class LocalModelRunner(runtime: LlmRuntime, scope: CoroutineScope, idle: Duration = 60.seconds) {
    fun generate(file: File, fast: Boolean, system: String, user: String, onSlowFallback: suspend () -> Unit = {}): Flow<String>
    suspend fun check(file: File, fast: Boolean)   // loads, asks "Say OK.", throws on failure
    suspend fun unload()
    fun setBackground(inBackground: Boolean)       // true: unload now, or right after the running answer
}
```
- Produces: `@SerialName("Gemma") Local` replaces `Gemma` in `SummaryEngineId`, so cached summaries still load

- [ ] **Step 1: Write `LocalModelRunnerTest` with a fake runtime that records opens and closes, on virtual time**

```kotlin
@Test fun `second answer within 60 seconds reuses the session`()        // opens == 1
@Test fun `session closes 60 seconds after the last answer`()           // open at 59 s, closed at 61 s
@Test fun `a different file closes the old session first`()             // events == [open a, close a, open b]
@Test fun `fast mode that fails to open falls back once and reports it`() // opens == [a fast, a slow]; onSlowFallback called once
@Test fun `fast mode that fails on the first answer falls back`()       // OpenCL errors arrive there, not at open
@Test fun `failure after some text is not retried`()                    // text was shown: rethrow
@Test fun `cancelling an answer closes the session exactly once`()
@Test fun `going to the background unloads when idle`()
@Test fun `going to the background waits for the running answer`()
```

- [ ] **Step 2: Run `./gradlew :kmpuiviews:jvmTest --tests "*LocalModelRunnerTest"`.** Expected: compile failure.
- [ ] **Step 3: Implement the runner.** One `Mutex` guards the session; the idle timer is a job restarted after each answer. Run the tests: PASS.
- [ ] **Step 4: Implement `LiteRtRuntime(context)`.** One single-thread dispatcher owns every engine call. `EngineConfig(modelPath, if (fast) Backend.GPU() else Backend.CPU(), maxNumTokens = 4096, cacheDir = File(context.cacheDir, "models").path)`. Store the engine only after `initialize()` returns; never call `close()` on one whose `initialize()` threw. One new conversation per `generate`; on cancellation call `cancelProcess()` and wait for the flow to end before closing it.
- [ ] **Step 5: Implement `LocalEngine(modelsDir: File, runner: LocalModelRunner)`**, id `Local`, running the newest `.litertlm` file in slower mode for now. It implements the existing `LocalModel` interface so import keeps working. Test: `no file asks for setup`, `newest file is used`, `files inside .import are ignored`, `"Gemma" in a cached summary decodes to Local`.
- [ ] **Step 6: Manifest.** In `CORE/androidMain/AndroidManifest.xml` add both `uses-native-library` lines (`libvndksupport.so`, `libOpenCL.so`, `android:required="false"`) and the permissions `FOREGROUND_SERVICE` and `FOREGROUND_SERVICE_DATA_SYNC` (NovelWorld has neither today).
- [ ] **Step 7: Unload hooks in `KmpOtakuApp`.** The existing `ProcessLifecycleOwner` observer calls `setBackground(true)` in `onStop` and `false` in `onStart`; override `onTrimMemory` and call `unload()` for every level except `TRIM_MEMORY_UI_HIDDEN`, unless an answer is running.
- [ ] **Step 8: Run** `./gradlew :kmpuiviews:jvmTest :kmpuiviews:feature:dailyoverview:jvmTest :mangaworld:assembleNoFirebaseDebug`. Expected: BUILD SUCCESSFUL.
- [ ] **Step 9: Commit** `feat: run LiteRT-LM directly on Android`.

### Task 3: Delete Koog, the chat, the scraper and the Summary engine screen

**Files:**
- Delete: `kmpuiviews/koogintegration/` (both modules), `ProviderEngine.kt`, `KoogSummaryEngine.kt`, `SummaryEngineScreen.kt`, `AiHelperRoutes*.kt`, `KmpModule.usesJvm.kt`'s Koog include, the commented Koog code in `GenericMangaDesktop.kt`, the Koog entries in `navgraph/overrides/common.navgraph`, `settings.gradle.kts`, `gradle/common.versions.toml` and `.idea/`
- Delete: the "Koog" row in Discover with its `discoverPaths` expect/actual (the row is all it holds). Discover itself stays: it has URL Opener and Tips & Gestures
- Create: `CORE/commonMain/PKG/domain/aimodel/AiNotices.kt`, `CORE/commonMain/PKG/domain/aimodel/AiSettingsMigration.kt`, `SHELL/commonMain/PKG/presentation/AiNoticeEffect.kt`
- Modify: `DailyOverviewSettings.kt`, `DailyOverviewSettingsViewModel.kt`, `DailyOverviewSettingsScreen.kt`, `DailyOverviewScreen.kt`, `AiSettingsScreen.kt`, `Screen.kt`, `Nav3Graph.kt`, `Backup.kt`, `HomeNav.kt`, `DesktopAppEffects.kt`, `ci/module-graph.json`, `docs/CI.md`
- Test: `CORE/jvmTest/PKG/domain/aimodel/AiSettingsMigrationTest.kt`, updates to `DailyOverviewSettingsTest`, `GenerateDailySummaryTest`, `DailyOverviewSettingsViewModelTest`

**Interfaces:**
- Produces:
```kotlin
@Serializable sealed interface AiNotice {
    @Serializable data object ProviderRemoved : AiNotice
}
class AiNotices(dataStore: DataStoreHandling) { val pending: Flow<List<AiNotice>>; suspend fun add(n: AiNotice); suspend fun shown(n: AiNotice) }
class AiSettingsMigration(dataStore, encrypted: EncryptedDataStoreHandling, aiSettings: AiSettings, notices: AiNotices) { suspend fun run() }
```
- `AiNotices` is stored as a string set (`"aiNotices"`, one JSON object per entry). The settings backup does not include string sets, so a restore cannot bring old messages back.
- `DailyOverviewPrefs.engine`, `SummaryEngineChoice.Provider`, `Screen.DailyOverview.Engine` and `SummaryEngineId.Provider` are gone. `effectiveEngine` is `Template` when AI or its Daily overview switch is off, else `Automatic`.

- [ ] **Step 1: Write `AiSettingsMigrationTest`**

```kotlin
@Test fun `numbers only turns the daily overview switch off`()  // "Template" -> AiToggle.DailyOverview in disabled
@Test fun `cloud provider shows one notice`()                   // "Provider" -> pending == [ProviderRemoved]
@Test fun `running twice adds nothing`()                        // user turned the switch back on in between: it stays on
@Test fun `api key is deleted`()                                // encrypted "koogApiKey" is absent afterwards
@Test fun `restoring an old backup moves it again`()            // write "Template" + key, run() -> switch off, key gone
@Test fun `cached summary written by Provider is ignored, not a crash`()
```

- [ ] **Step 2: Run `./gradlew :kmpuiviews:jvmTest --tests "*AiSettingsMigrationTest"`.** Expected: compile failure.
- [ ] **Step 3: Implement.** After handling `dailyOverviewEngine`, reset it to `"Automatic"`, so `run()` acts only when a restore writes an old value back. Call it at app start (Android and desktop) and at the end of `Backup.restoreBackup`. AI text must wait for the first run to finish.
- [ ] **Step 4: Show notices.** `AiNoticeEffect()` sits beside both `InAppBannerHost()` calls in shell. It sends each pending notice through `InAppNotifier.info` with key `"ai-notice"` and an "Open AI settings" action to `Screen.Settings.Ai` (use the existing AI page key), then calls `shown`. Text: "Cloud AI was removed. Pick an on-device model to keep AI summaries."
- [ ] **Step 5: Delete everything in the list.** Remove each workaround only after checking it: the jansi exclude in `mangaworld/build.gradle.kts` (`./gradlew :mangaworld:dependencies --configuration noFirebaseReleaseRuntimeClasspath | grep jansi` prints nothing) and the jackson comments in `gradle/android.versions.toml` and `source_utilities/cloudstream/VENDORED.md` (keep the version rule unless the resolved version is unchanged without it).
- [ ] **Step 6: Run** `git grep -Iil koog -- ':!docs/superpowers' ':!CHANGELOG.md' ':!*baseline-prof.txt' ':!*startup-prof.txt' ':!docs/mockups'`. Expected: only `AiSettingsMigration.kt`, `DefaultOllamaModels.kt`, their tests, the release-notes fixture and docs handled in Task 12.
- [ ] **Step 7: Run** `CI=true ./gradlew ciModuleGraph`, then `./gradlew :navgraph:test :kmpuiviews:jvmTest :kmpuiviews:shell:jvmTest :kmpuiviews:feature:dailyoverview:jvmTest :kmpuiviews:feature:settings:jvmTest`. Expected: BUILD SUCCESSFUL.
- [ ] **Step 8: Commit** `refactor: remove Koog, the AI Helper chat and the custom scraper`.

### Task 4: Delete saved recommendations, then open the first pull request

**Files:**
- Delete: `Recommendations.kt`, `RecommendationDaoTest.kt`, its entry in `DatabaseUtils.kt`, `RecommendationsBackupProcessor.kt`, the statistic in `DiscoveryStatisticsProvider.kt`, both Koin bindings
- Modify: `DatabaseBuilder.kt` and its three platform files, `AccountInfoViewModelTest.kt`
- Test: `CORE/jvmTest/.../ZipperUnknownEntryTest.kt`, `favoritesdatabase/src/jvmTest/.../DeleteDatabaseTest.kt`

**Interfaces:**
- Produces: `DatabaseBuilder.delete(name: String)` (expect/actual), removing the file plus `-wal`, `-shm`, `-journal` and `.lck`

- [ ] **Step 1: Write the tests:** `delete removes the database and its side files`, `delete of a missing database does nothing`, `restoring a backup with recommendations.json restores the rest without an error`.
- [ ] **Step 2: Run them.** Expected: FAIL.
- [ ] **Step 3: Implement**, calling `delete("recommendations.db")` once per start next to `AiSettingsMigration.run()`. Leave the unused Supabase table alone and say so in the pull request.
- [ ] **Step 4: Run in the background** `./gradlew jvmTest testAndroidHostTest :mangaworld:assembleNoFirebaseDebug :animeworld:assembleNoFirebaseDebug :novelworld:assembleNoFirebaseDebug :mangaworld:desktop:jvmJar :animeworld:desktop:jvmJar :novelworld:desktop:jvmJar --continue`. Expected: BUILD SUCCESSFUL.
- [ ] **Step 5: Commit** `refactor: delete saved AI recommendations`, then ask the user before pushing and opening the pull request.

---

# Part 2: the model picker

### Task 5: Model list and recommendation

**Files:**
- Create: `CORE/commonMain/PKG/domain/aimodel/ModelCatalog.kt`, `CORE/androidMain/PKG/domain/aimodel/AndroidDeviceSpecs.kt`
- Test: `CORE/jvmTest/PKG/domain/aimodel/ModelCatalogTest.kt`

**Interfaces:**
- Produces:
```kotlin
enum class AiModelId { Nano, Qwen3, Qwen3Light, Own } // tile order, which is also the fallback order
enum class RunMode { Fast, Slow }
data class ModelSpec(
    val id: AiModelId, val repo: String, val revision: String, val fileName: String,
    val sizeBytes: Long, val sha256: String, val fastFirst: Boolean, val factsChecked: Boolean,
) { val url: String }
object ModelCatalog { val qwen3: ModelSpec; val qwen3Light: ModelSpec; fun spec(id: AiModelId): ModelSpec? }
data class DeviceSpecs(val totalMemoryBytes: Long, val runsLocalModels: Boolean)
data class Recommendation(val id: AiModelId?, val mayNotRun: Boolean)
fun recommend(device: DeviceSpecs, hasNano: Boolean): Recommendation
```

| | `qwen3` | `qwen3Light` |
|---|---|---|
| repo | `litert-community/Qwen3-1.7B` | `litert-community/Qwen3-0.6B` |
| revision | `3e71fdc616e563401dead2e0992fbf39c79390f6` | `8d42ab5f1db14cad987fac57aeb17d070f9e180d` |
| fileName | `Qwen3-1.7B_dynamic_wi4b32_afp32.litertlm` | `Qwen3-0.6B_dynamic_wi4b32_afp32.litertlm` |
| sizeBytes | `977184032` | `343490560` |
| sha256 | `2a72330b504a6596d53a2c00923c57173b10f1b83e6a541213ffec08d1fc5de8` | `bf1aba9ce8d963124407353c6aa4cbf72eba78db21ae133de983eac672ce83e0` |
| fastFirst | `true` | `false` |
| factsChecked | `false` until Task 13 | `false` until Task 13 |

- [ ] **Step 1: Write the tests**

```kotlin
assertEquals("https://huggingface.co/litert-community/Qwen3-1.7B/resolve/3e71fdc616e563401dead2e0992fbf39c79390f6/Qwen3-1.7B_dynamic_wi4b32_afp32.litertlm", ModelCatalog.qwen3.url)
assertEquals(Recommendation(AiModelId.Qwen3, false), recommend(DeviceSpecs(7_000_000_000, true), hasNano = false))
assertEquals(Recommendation(AiModelId.Qwen3Light, false), recommend(DeviceSpecs(6_999_999_999, true), false))
assertEquals(Recommendation(AiModelId.Qwen3Light, false), recommend(DeviceSpecs(4_000_000_000, true), false))
assertEquals(Recommendation(AiModelId.Qwen3Light, true), recommend(DeviceSpecs(3_999_999_999, true), false))
assertEquals(Recommendation(AiModelId.Nano, false), recommend(DeviceSpecs(3_000_000_000, false), true))
assertEquals(Recommendation(null, false), recommend(DeviceSpecs(8_000_000_000, false), false)) // 32-bit
```

- [ ] **Step 2: Run them.** Expected: compile failure.
- [ ] **Step 3: Implement.** `AndroidDeviceSpecs` reads `ActivityManager.MemoryInfo.totalMem`; `runsLocalModels` is `Process.is64Bit()`.
- [ ] **Step 4: Run them.** Expected: PASS. **Commit** `feat: add the Qwen3 model list and recommendation`.

### Task 6: Crash markers and model health

**Files:**
- Create: `CORE/usesJvmMain/PKG/domain/aimodel/ModelHealth.kt`, `CORE/androidMain/PKG/domain/aimodel/AndroidExitReasons.kt`
- Test: `CORE/jvmTest/PKG/domain/aimodel/ModelHealthTest.kt`

**Interfaces:**
- Consumes: `AiModelId`, `RunMode`, `ModelSpec.fastFirst`, `AiNotice`
- Produces:
```kotlin
enum class Stage { Check, Use }
enum class ExitKind { Crash, LowMemory, Other, Unknown }
fun interface ExitReasons { fun kindOf(pid: Int, sinceMillis: Long): ExitKind }
@Serializable data class Health(val checked: Boolean = false, val mode: RunMode, val checkCrashed: Boolean = false, val turnedOff: Boolean = false)

class ModelHealthStore(dir: File, exits: ExitReasons, versionCode: Long, pid: Int, now: () -> Long) {
    val changes: StateFlow<Map<AiModelId, Health>>
    val waitsForTap: StateFlow<Boolean>
    suspend fun settle(): List<AiNotice>                      // once per start, before any model runs
    fun begin(id: AiModelId, mode: RunMode, stage: Stage)     // written and synced to disk before returning
    fun end()                                                 // answer finished, failed normally or was cancelled
    suspend fun passed(id: AiModelId, mode: RunMode)
    suspend fun useSlowMode(id: AiModelId); suspend fun tryFastAgain(id: AiModelId); suspend fun forget(id: AiModelId)
    suspend fun userStarted()                                 // clears waitsForTap
}
```
- Adds to `AiNotice`: `CheckCrashed(id)`, `NowSlower(id)`, `TurnedOff(id, switchedTo: AiModelId?)`, `OwnFileCrashed`, `TryLight`

- [ ] **Step 1: Write one test per rule.** Each writes a marker with one store, then settles with a second store on the same folder.

```kotlin
@Test fun `no marker changes nothing`()
@Test fun `crash in the check after a download`()   // checkCrashed, mode Slow, not turned off; [CheckCrashed(Qwen3)]
@Test fun `crash in fast mode while in use`()       // mode Slow, still checked; [NowSlower(Qwen3)]; waitsForTap
@Test fun `crash in slower mode turns it off`()     // turnedOff; [TurnedOff(Qwen3, null)]
@Test fun `Light starts in slower mode, so its first crash turns it off`()
@Test fun `crash while checking an imported file keeps the old one`() // Own health unchanged; [OwnFileCrashed]
@Test fun `swipe away is never a crash`()           // ExitKind.Other -> nothing, waitsForTap false
@Test fun `no exit reason counts as a crash`()      // ExitKind.Unknown, Android 10 and older
@Test fun `second low memory kill suggests Light once`() // 1st: [], 2nd: [TryLight], 3rd: []; mode unchanged
@Test fun `low memory kill of Light suggests nothing`()
@Test fun `app update clears turned off`()          // new versionCode: turnedOff false, mode Slow kept
@Test fun `settling twice reports once`()
@Test fun `broken health file starts fresh`()       // garbage json -> defaults, no exception
@Test fun `finished answer leaves no marker`()
```

- [ ] **Step 2: Run them.** Expected: compile failure.
- [ ] **Step 3: Implement.** Two files in `dir`: `attempt.json` (id, mode, stage, pid, startedAt), written through `FileOutputStream` with `fd.sync()`; `health.json`, written to a temp file and moved. `dir` is `File(context.noBackupFilesDir, "ai")`, so no backup carries it. A turned-off model is retried in slower mode.
- [ ] **Step 4: Implement `AndroidExitReasons`** over `ActivityManager.getHistoricalProcessExitReasons`, matched by pid and a timestamp after `sinceMillis`. Below API 30 or without a match: `Unknown`.

| Reason | Kind |
|---|---|
| `REASON_CRASH_NATIVE`; `REASON_SIGNALED` with SIGSEGV, SIGABRT, SIGBUS or SIGILL | `Crash` |
| `REASON_LOW_MEMORY`; `REASON_SIGNALED` with SIGKILL when `isLowMemoryKillReportSupported()` is false | `LowMemory` |
| Everything else, `REASON_CRASH` (a Kotlin crash) included | `Other` |

- [ ] **Step 5: Run them.** Expected: PASS. **Commit** `feat: remember which AI models crash this phone`.

### Task 7: Which model runs

**Files:**
- Create: `CORE/usesJvmMain/PKG/domain/aimodel/LocalModels.kt`, `CORE/commonMain/PKG/domain/dailyoverview/EngineTraits.kt`
- Modify: `AiSettings.kt`, `DefaultAiText.kt`, `SummaryEngine.kt`, `AiFeature.kt`, `GenerateDailySummary.kt`, `DailyOverviewViewModel.kt`, `LocalEngine.kt`, `DataStoreHandling.kt`, `InMemoryAiSettings.kt`, `TelemetryController.kt`, `AppModule.android.kt`, `novelworld/shared/.../reader/ChapterRecapBar.kt`
- Test: `CORE/jvmTest/PKG/domain/aimodel/LocalModelsTest.kt`, updates to `DefaultAiTextTest`, `AiSettingsTest`, `GenerateDailySummaryTest`, `LocalEngineTest`, `TelemetryControllerTest`

**Interfaces:**
- Consumes: Tasks 2, 5 and 6
- Produces:
```kotlin
enum class PromptStyle { Standard, Qwen3, Small } // Small: Qwen3 Light and the user's own file
data class EngineTraits(val promptStyle: PromptStyle = PromptStyle.Standard, val factsChecked: Boolean = true, val waitsForTap: Boolean = false)
// SummaryEngine gains: suspend fun traits() = EngineTraits(); suspend fun userStarted() = Unit
// AiFeature gains: open val automatic = false; open val needsFacts = false

data class InstalledModel(val id: AiModelId, val file: File, val mode: RunMode)
class LocalModels(modelsDir: File, cacheDir: File, dataStore, health: ModelHealthStore, notices: AiNotices, runner: LocalModelRunner, nanoReady: suspend () -> Boolean) {
    suspend fun start()                      // settle health, then reconcile; every other call waits for it
    suspend fun ready(): List<InstalledModel>    // file exists, checked, not turned off; tile order
    suspend fun active(): InstalledModel?        // the picked one when ready, else the first ready one
    fun generate(system: String, user: String): Flow<String>
    suspend fun check(id: AiModelId, file: File, mode: RunMode)
    suspend fun remove(id: AiModelId)
    suspend fun reconcile()
}
```
- `AiEnginePreference` is replaced: `AiSettings.pickedModel: Flow<AiModelId?>` and `setPickedModel(id: AiModelId?)`, key `"aiModel"`; the own file's name is `"aiOwnModelFile"`. `null` means the first ready model.
- `fun engineOrder(picked: AiModelId?, platform: List<SummaryEngineId>): List<SummaryEngineId>`: Nano or null keeps the platform order; a local pick puts `Local` first.

- [ ] **Step 1: Write the tests**

```kotlin
// LocalModelsTest
@Test fun `picked model whose file is missing falls back to the next ready one`()
@Test fun `nothing ready means active is null, and generate fails normally`()
@Test fun `removing the picked model switches to the first ready one in tile order`()
@Test fun `removing the last model clears the pick`()
@Test fun `turned off model hands over and the notice names the new one`() // TurnedOff(Qwen3, switchedTo = Qwen3Light)
@Test fun `cancelling while loading leaves no crash marker`()
@Test fun `ordinary error leaves no crash marker`()
@Test fun `fast mode that cannot start is remembered as slower mode`()     // no notice: nothing crashed
@Test fun `removing deletes the weight cache too`()
@Test fun `removing waits for the running answer`()
// DefaultAiTextTest
@Test fun `picked local model runs before Nano`()
@Test fun `long text skips Nano and uses the local model`()
@Test fun `update summary is hidden for a model that failed the fact check`() // engineFor == null even when Nano is also ready
@Test fun `automatic features wait for a tap after a crash`()              // UpdateSummary null, Tldr not null
@Test fun `a tapped feature ends the wait`()                               // run(Tldr), then UpdateSummary not null
// GenerateDailySummaryTest
@Test fun `daily overview is numbers only for a model that failed the fact check`()
@Test fun `daily overview is numbers only while waiting for a tap`()       // and it is not cached
```

- [ ] **Step 2: Run them.** Expected: compile failure.
- [ ] **Step 3: Implement.**
  - `generate` wraps `begin`/`end` around the load and the first answer only, as the design says.
  - `automatic`: `UpdateSummary` and `SuggestedListMoods`. Opening the daily overview or its worker is automatic; Regenerate is a tap. `Recap` is not automatic, but `ChapterRecapBar` also requests one when Android restores an expanded bar. Change that: a bar restored without a tap, whose recap state is `Idle`, collapses instead of calling `onRequest`.
  - `needsFacts`: `UpdateSummary`. The user's own file has `factsChecked = true`: the design does not check it.
  - Telemetry's `ai_engine` becomes `automatic`, `nano`, `qwen3`, `qwen3light` or `own`. The own file's name is never sent.
- [ ] **Step 4: Run** `./gradlew :kmpuiviews:jvmTest :kmpuiviews:feature:dailyoverview:jvmTest :kmpuiviews:shell:jvmTest`. Expected: PASS. **Commit** `feat: pick one AI model and fall back safely`.

### Task 8: Downloads

**Files:**
- Create: `CORE/usesJvmMain/PKG/domain/aimodel/ModelDownloader.kt`, `CORE/commonMain/PKG/domain/aimodel/ModelDownloads.kt`, `CORE/androidMain/PKG/workers/ModelDownloadWorker.kt`, `CORE/androidMain/PKG/workers/WorkManagerModelDownloads.kt`
- Modify: `WorkerModule.kt`, `KmpWorkerDisplays.kt`, `ModelImporter.kt`, `AppModule.android.kt`
- Test: `CORE/jvmTest/PKG/domain/aimodel/ModelDownloaderTest.kt`, `ModelImporterTest`

**Interfaces:**
- Produces:
```kotlin
sealed interface DownloadState {
    data object WaitingForWifi : DownloadState
    data class Running(val done: Long, val total: Long) : DownloadState
    data object Checking : DownloadState
    data class Failed(val reason: DownloadError) : DownloadState
}
enum class DownloadError { NoSpace, Network, BadFile, WontLoad }
interface ModelDownloads {
    val state: StateFlow<Map<AiModelId, DownloadState>>
    fun start(id: AiModelId, allowMetered: Boolean); fun cancel(id: AiModelId); fun dismiss(id: AiModelId)
    fun isMetered(): Boolean
}
class ModelDownloader(http: HttpClient, modelsDir: File, models: LocalModels, health: ModelHealthStore, usableSpace: (File) -> Long) {
    suspend fun install(spec: ModelSpec, onState: (DownloadState) -> Unit): Boolean
    fun discard(spec: ModelSpec)
}
```

- [ ] **Step 1: Write `ModelDownloaderTest` with `MockEngine` and a small fake spec**

```kotlin
@Test fun `downloads, checks and becomes ready`()
@Test fun `resumes from the partial file`()              // 40 of 100 bytes on disk -> Range "bytes=40-", 206
@Test fun `server that ignores the range starts over`()  // 200 -> final bytes equal the source
@Test fun `partial file longer than the model starts over`() // also when the server answers 416
@Test fun `wrong hash is BadFile and deletes the file`()
@Test fun `not enough space is NoSpace before any request`() // needs remaining bytes + 200 MB
@Test fun `lost connection keeps the partial file`()     // Failed(Network)
@Test fun `cancel through discard deletes the partial file`()
@Test fun `finished file is not downloaded twice`()      // valid file on disk -> zero requests
@Test fun `a crash in the last check is not repeated without a tap`() // checkCrashed -> returns false, check never called
@Test fun `first model becomes the one in use, a second one replaces it after its check`()
@Test fun `failed check keeps the old model in use`()
```

- [ ] **Step 2: Run them.** Expected: compile failure.
- [ ] **Step 3: Implement.** Partial files live in `models/.download/<fileName>.part`. After the hash matches, move the file into `models/` with `checked = false`, then `models.check(...)`, then `setPickedModel`. `ModelImporter` keeps `.import`; its check goes through `LocalModels.check(Own, file, Slow)`, and success stores `aiOwnModelFile` and picks `Own`. This replaces the `LocalModel` interface from the old import flow; delete it.
- [ ] **Step 4: Implement the worker.** Unique work `"ai-model-<id>"`, policy `KEEP`; network constraint `UNMETERED`, or `CONNECTED` after the user confirmed. Follow `EpisodeDownloadWorker` for the foreground notification, and keep going when `setForeground` is refused. `Failed(Network)` returns `retry()`. Cancel waits for the worker to stop, then calls `discard`.
- [ ] **Step 5: Run the tests and** `./gradlew :mangaworld:assembleNoFirebaseDebug`. Expected: PASS. **Commit** `feat: download Qwen3 models in the background`.

### Task 9: Prompts for small models

**Files:**
- Modify: `AiFeature.kt`, `DefaultAiText.kt`, `AiTask.kt`, `SummaryPrompt.kt`, `UpdateSummaries.kt`, `LocalEngine.kt`, `MoodRepository.kt`, `ListMoodRepository.kt`
- Test: `AiFeatureTest`, `SummaryPromptTest`, `AiTaskTest`, the update summary tests

**Interfaces:**
- Consumes: `PromptStyle`
- Produces: `open fun systemFor(style: PromptStyle): String`, `open fun userPromptFor(style: PromptStyle, input: I, prepared: String): String` and `open fun finish(raw: String, input: I): String` on `AiFeature`, each defaulting to today's behavior; `SummaryPrompt.plainSystem()` and `plainUser(facts: DailyFacts)`; `UpdateSummary` input becomes `List<UpdateLine>` with `data class UpdateLine(val title: String, val text: String, val unit: UpdateUnit)`

| Feature | `Qwen3` | `Small` |
|---|---|---|
| Moods (all three features) | reworded | reworded |
| List names | today's prompt | reworded |
| Update summary, daily overview | reworded | reworded |
| Everything else | today's prompt | today's prompt |

Use the system prompts from the design's appendix word for word, without its example replies.

- [ ] **Step 1: Write the tests**

```kotlin
assertEquals(AiFeature.ListNames.system, AiFeature.ListNames.systemFor(PromptStyle.Qwen3))
assertEquals("Blue Lock got 4 new chapters.\nFrieren got 1 new chapter.", updatePrompt) // most first, 25 titles at most
assertEquals("Solo Leveling 2 got 3 new chapters.", promptForTitleWithNumber)           // the title's own number is not the count
assertEquals("Quiet Journeys", AiFeature.ListNames.finish("frieren\nQuiet Journeys", listOf("Frieren")))
assertEquals(
    "Read 9 chapters in total.\nBlue Lock: read 7 chapters, Chapter 320 to Chapter 326. Not caught up yet.\n" +
        "Frieren: read 2 chapters, Chapter 147 to Chapter 148. Caught up.\nNew chapters are out for One Piece and Dandadan.",
    SummaryPrompt.plainUser(sampleFacts),
)
@Test fun `one chapter is singular and has no range`()  // "Frieren: read 1 chapter, Chapter 147. Caught up."
@Test fun `fourteen moods are cut to three`()
@Test fun `Nano and Ollama prompts did not change`()    // compare with today's literal strings
```

- [ ] **Step 2: Run them.** Expected: FAIL.
- [ ] **Step 3: Implement.** The new-chapter count is the first number in `text` after the title is removed and before the `": "` that starts the chapter range; without one, send `text` as it is. Drop suggested list names that equal a title, ignoring case.
- [ ] **Step 4: Run** `./gradlew :kmpuiviews:jvmTest :kmpuiviews:feature:notifications:jvmTest :kmpuiviews:feature:settings:jvmTest`. Expected: PASS. **Commit** `feat: plain prompts for small on-device models`.

### Task 10: Move existing files and settings over

**Files:**
- Create: `CORE/usesJvmMain/PKG/domain/aimodel/ModelFileMigration.kt`
- Modify: `AiSettingsMigration.kt`, `AiNotices.kt`, `LocalModels.kt`, `DataStoreHandling.kt`, `AppModule.jvm.kt`
- Test: `CORE/jvmTest/PKG/domain/aimodel/ModelFileMigrationTest.kt`, `AiSettingsMigrationTest`

**Interfaces:**
- Produces: `class ModelFileMigration(modelsDir, cacheDir, dataStore, notices) { suspend fun run(nanoReady: Boolean) }`, `class UnusedModelFiles(dirs: List<File>, inUse: suspend () -> Set<String>) { suspend fun list(): List<File>; suspend fun removeAll() }`, `AiNotice.GemmaRemoved`, `DataStoreHandling.aiGemmaFilesDeleted` (Boolean)

- [ ] **Step 1: Write the tests**

```kotlin
@Test fun `gemma files and their weight cache are deleted, any case`() // "Gemma3-1B.litertlm", "gemma-4-E2B-it.litertlm"
@Test fun `gemma was the only model shows one notice`()                // [GemmaRemoved]; none when Nano or another file is ready
@Test fun `a gemma file imported later survives restarts and restores`()
@Test fun `another file becomes the own model and stays in use`()      // checked = true, mode Slow: it already worked
@Test fun `several files keep the one AI Helper used, else the newest`() // koogModel holds the file name
@Test fun `leftover files are listed as unused with their size`()      // partial downloads and .import are not
@Test fun `prefer Nano picks Nano, prefer Gemma picks the remaining file, else nothing`()
@Test fun `automatic picks Nano when ready, else the existing file`()
@Test fun `restored old settings never replace a working pick with a missing file`()
```

- [ ] **Step 2: Run them.** Expected: compile failure.
- [ ] **Step 3: Implement.** Order at start: `AiSettingsMigration`, `ModelFileMigration`, `LocalModels.start()`. After a restore run the same three; file deletion is skipped once `aiGemmaFilesDeleted` is true. Reset `aiEnginePreference` after moving it. Desktop only builds `UnusedModelFiles` over its `models` and `models-cache` folders.
- [ ] **Step 4: Run them.** Expected: PASS. **Commit** `feat: move existing AI models and settings over`.

### Task 11: The picker

**Files:**
- Create in `SET/commonMain/PKG/presentation/settings/ai/`: `ModelPicker.kt` (tiles and panel), `ModelPickerState.kt`
- Create: `CORE/commonMain/PKG/domain/aimodel/ModelPickerActions.kt`, `CORE/usesJvmMain/PKG/domain/aimodel/DefaultModelPickerActions.kt`
- Modify: `AiSettingsScreen.kt`, `AiSettingsViewModel.kt`, `AiNoticeEffect.kt`, `strings.xml`
- Delete: `EngineCard`, `LocalModelImport.kt` parts the panel replaces, the "Prefer" strings
- Test: `AiSettingsViewModelTest`, `SET/jvmTest/PKG/presentation/settings/ai/ModelPickerTest.kt`

**Interfaces:**
- Produces:
```kotlin
sealed interface TileState {
    data object NotSetUp : TileState; data object Unsupported : TileState; data object WaitingForWifi : TileState
    data class Downloading(val done: Long, val total: Long) : TileState
    data object Checking : TileState
    data object SettingUp : TileState // Nano still downloading through Android
    data class ImportFailed(val reason: ImportError) : TileState
    data class NeedsCheck(val crashed: Boolean) : TileState
    data class Ready(val slower: Boolean) : TileState
    data object TurnedOff : TileState
    data class Failed(val reason: DownloadError) : TileState
}
data class ModelTile(val id: AiModelId, val name: String, val sizeBytes: Long?, val state: TileState, val inUse: Boolean, val recommended: Boolean, val mayNotRun: Boolean)
interface ModelPickerActions { // null where there is no picker (desktop, iOS)
    val tiles: Flow<List<ModelTile>>; val unusedBytes: Flow<Long>
    fun download(id: AiModelId, allowMetered: Boolean); fun cancel(id: AiModelId); fun isMetered(): Boolean
    suspend fun use(id: AiModelId); suspend fun remove(id: AiModelId); suspend fun check(id: AiModelId, mode: RunMode); suspend fun removeUnused()
    fun import(file: PlatformFile); fun dismissError(id: AiModelId)
}
```

- [ ] **Step 1: Write the view model tests:** `an import shows copying, checking, then ready on the own tile` (`ImportState.Copying` maps to `Downloading`); `replacing the own file keeps the old one until the new one passes`; `opens on the model in use, else the recommended one`; `tapping a tile only changes the panel`; `metered download asks first, then starts`; `feature switches need a ready model`; `removing the model in use shows the next one as in use`; `Nano tile only on phones that have it`; `32-bit phones show Unsupported for all three file tiles`; `try fast mode again checks in fast mode`.
- [ ] **Step 2: Write the Compose tests:** three tiles put "Your own model" at full width, four tiles make two rows; each `TileState` shows the actions below; tiles expose `Role.RadioButton` and `selected`.

| State | Actions |
|---|---|
| NotSetUp | Download · size, or Choose file and "Which model should I pick?" (opens the docs page) |
| WaitingForWifi | "Use mobile data", Cancel |
| Downloading | progress, Cancel |
| NeedsCheck(crashed) | "Test slower mode", Remove. Not crashed: "Check model", Remove |
| Ready | "Use this model" or "Try it"; "Try fast mode again" when slower; Replace for the own file; Remove except for Nano |
| TurnedOff | "Try again anyway", Remove, and "Get Qwen3 Light" when nothing else is ready |
| SettingUp | "Android is downloading Gemini Nano", no actions |
| Failed | the reason, "Try again" |
| ImportFailed | today's import error texts, "Choose another file" |

- [ ] **Step 3: Run them.** Expected: FAIL.
- [ ] **Step 4: Build it from the approved mockups** (whole page: https://claude.ai/artifact/QLPvzHJ4QrtN9GaVfbAbfX, crash states: https://claude.ai/artifact/7kcpDWkFKGutLemVoWQ3Cd). Panel text per model: Qwen3 "About 2.3 GB" memory, good at moods, list names and grammar, weak at exact facts and speed; Light "About 1.6 GB", good at fast grammar fixes, weak at following exact instructions. For Nano show only "Built in" and "Managed by Android": it was not tested, so make no claims. Tile corners use `MaterialTheme.motionScheme.defaultSpatialSpec()`, clamped to 0 dp or more; the panel uses `AnimatedContent` keyed by id and state type (not by progress) with `animateContentSize`.
- [ ] **Step 5: Banner text for every `AiNotice`,** all with an "Open AI settings" action:

| Notice | Text |
|---|---|
| `CheckCrashed` | "Qwen3 closed the app while it was being tested. You can test slower mode." |
| `NowSlower` | "Qwen3 closed the app. It will use slower mode from now on." |
| `TurnedOff`, switched | "Qwen3 was turned off after closing the app twice. Switched to Qwen3 Light." |
| `TurnedOff`, nothing else | "Qwen3 was turned off after closing the app twice." |
| `OwnFileCrashed` | "That model file closed the app, so it wasn't added." |
| `TryLight` | "Your phone ran out of memory twice while using AI. Qwen3 Light needs less." |
| `GemmaRemoved` | "Gemma was removed because it's too heavy for most phones. Pick a new model." |

- [ ] **Step 6: Run** `./gradlew :kmpuiviews:feature:settings:jvmTest :kmpuiviews:shell:jvmTest :mangaworld:assembleNoFirebaseDebug :mangaworld:desktop:compileKotlinJvm`. Expected: PASS. **Commit** `feat: new AI model picker`.

### Task 12: Docs

**Files:** `docs/tools/model-files.md`, `docs/ai.md`, `docs/tools/ollama.md`, `docs/setup/{index,mangaworld,animeworld,novelworld}.md`, `README.md`, `README-zh.md`, `TELEMETRY.md`, `CHANGELOG.md` under `[Unreleased]`

- [ ] **Step 1:** Add "Which model should I pick?" to `model-files.md`: the design's results table with phone and date, one good at / weak at line per model, and the memory advice from Task 5. Say it is one run on one phone. Remove the Gemma 3 1B and desktop import steps.
- [ ] **Step 2:** Update every other mention. The changelog says plainly that the AI Helper chat, cloud providers, saved recommendations and Gemma files are removed.
- [ ] **Step 3:** `git grep -niE 'koog|AI Helper|gemma' -- README.md README-zh.md TELEMETRY.md docs ':!docs/superpowers' ':!docs/mockups'` prints only lines about the removal. **Commit** `docs: which AI model to pick`.

### Task 13: Phone check and final verification

**Files:** `ModelCatalog.kt` (`factsChecked`), the design doc (results), `docs/tools/model-files.md`

- [ ] **Step 1:** Run the full build and test command from Task 4, Step 4, plus `./gradlew :mangaworld:assembleNoFirebaseRelease`, which catches R8 stripping LiteRT-LM's JNI classes. Expected: BUILD SUCCESSFUL.
- [ ] **Step 2: Ask the user** before using the Nothing phone. Install with `adb -s 002113547000373` only.
- [ ] **Step 3: Fact check.** Five sample days and five update sets per Qwen model, run through the app's real prompts, answers saved. One wrong fact keeps `factsChecked = false` for that model; otherwise set it to `true`. Record the answers' verdicts in the design doc.
- [ ] **Step 4: Walk through** download, cancel, lost connection and resume, switch, remove, import, an upgrade from a build with an existing file, and a swipe-away during an answer. For crashes, use a debug-only action that calls `Process.sendSignal(Process.myPid(), 11)` during a check, in fast mode and in slower mode, and compare each result with the crash mockup.
- [ ] **Step 5: Desktop.** Ask the user to check the Ollama panel, or for permission to do it.
- [ ] **Step 6:** Uninstall `com.programmersbox.qwentest` from the phone. Commit the results, then ask before pushing and opening the second pull request.
