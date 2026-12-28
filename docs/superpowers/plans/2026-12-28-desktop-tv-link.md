# Desktop to TV link: implementation plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** The AnimeWorld desktop app finds the TV app, links to it by a number both show, plays on it, controls it and types
for it.

**Architecture:** The phone's link code moves to `jvmAndroidShared`, which both targets compile. The link's opening gets a
third way in, with a key exchange and a number to compare. The desktop adds what is its own: finding TVs with jmDNS, its
network address, its storage and its UI.

**Tech stack:** Kotlin, Compose Desktop, Compose for TV, Ktor client (CIO), jmDNS 3.6.5, `java.security` (EC P-256), Koin.

**Spec:** `docs/superpowers/specs/2026-12-28-desktop-tv-link-design.md`

## Global constraints

- `LINK_VERSION` stays 1. Phones that link with the QR code, and phones that are linked, work as before.
- No new module, no new Supabase table. Nothing about TVs in `kmpuiviews`, MangaWorld or NovelWorld.
- The only new library is `org.jmdns:jmdns:3.6.5`.
- `toString` and logs never show a key, secret, token, number, or what somebody watches or types.
- Texts exactly as in the spec. Android builds use `noFirebase`.
- After a dependency change: `CI=true ./gradlew ciModuleGraph`, and commit `ci/module-graph.json`.
- Nothing is installed on or run on the user's devices, emulator or desktop without asking.

Paths: `SHARED` = `animeworld/shared/src`, `PKG` = `kotlin/com/programmersbox/anime/shared`,
`TV` = `animeworldtv/src/main/java/com/programmersbox/animeworldtv`.

## Review focus

1. An OK press on the TV at the moment the question appears must not link anything (Task 4).
2. The computer is on a VPN or has virtual interfaces: the TV is still found and can still load a downloaded episode (Task 6).
3. The computer sleeps, or changes Wi-Fi, while linked: the search starts again on the new address (Task 6).
4. Two windows are open: one chip state, one banner, one remote (Tasks 9 and 10).
5. The TV is switched off while the desktop app quits: quitting takes at most a second longer (Task 7).

---

### Task 1: Share the phone's link and cast code with the desktop

No change in behavior.

**Files:**
- Move from `SHARED/androidMain/PKG` to `SHARED/jvmAndroidShared/PKG`: `link/TvLink.kt`, `link/LinkedTvs.kt`,
  `link/TypeOnTv.kt`, `cast/TvLinkPlayer.kt`, `cast/CastMediaServer.kt`, the `RemotePlayer` interface, and from `link/TvFinder.kt`
  the `TvFinder` interface, `OpenTv` and `localAddress`
- Create: `SHARED/jvmAndroidShared/PKG/cast/CastTypes.kt` (`CastRequest`, `CastResult`, `errorMessage`, `about`, from
  `CastController.kt`)
- Create: `SHARED/androidMain/PKG/Log.android.kt`, `SHARED/jvmMain/PKG/Log.jvm.kt`
- Stay in `androidMain`: `phoneName(Context)`, `wifiIpv4(Context)`, `NsdTvFinder`, `LinkStore`
- Modify: `animeworld/shared/build.gradle.kts` (`ktorCio` for `jvmMain`), `ci/module-graph.json` if it changes
- Test: move `CastMediaServerTest`, `LinkedTvsTest`, `TvLinkTest`, `TestTv` and `TvLinkPlayerTest` to
  `SHARED/jvmAndroidSharedTest/PKG` where they need no Android; a test that does stays and is named in the commit message

**Interfaces produced:**

```kotlin
// Same signature in androidMain and jvmMain, so the shared folder can call it
internal fun logDebug(tag: String, message: String)
internal fun logWarning(tag: String, message: String, error: Throwable? = null)

class TvLinkPlayer(
    link: TvLink,
    server: CastMediaServer,
    isIncognito: suspend (String) -> Boolean,
    scope: CoroutineScope,
    /** Told when a session starts, with the TV's name, and with null when it ends. Android keeps its service alive with it. */
    onSession: (String?) -> Unit,
    // the parameters with defaults stay
)
```

- [ ] Run the tests first: `./gradlew :animeworld:shared:testAndroidHostTest :animeworldtv:testNoFirebaseDebugUnitTest`. Expected: PASS.
- [ ] Move the files with `git mv`, and replace `android.util.Log` and the calls of `CastSessionService`. `CastModule.kt` passes
      `onSession`, which starts and stops `CastSessionService`.
- [ ] Run the same tests, `:animeworld:shared:jvmTest`, `:animeworld:assembleNoFirebaseDebug` and
      `:animeworld:desktop:jvmTest`. Expected: PASS, and no test fewer than before.
- [ ] Commit: `refactor(anime): share the TV link with the desktop app`

### Task 2: The key exchange and the number

**Files:**
- Create: `SHARED/jvmAndroidShared/PKG/link/LinkMatch.kt`
- Modify: `link/LinkCrypto.kt` (`directionKey` takes a `LinkMode`), `link/LinkChannel.kt`, `link/LinkMessages.kt`
- Test: `SHARED/jvmAndroidSharedTest/PKG/link/LinkMatchTest.kt`, `LinkChannelTest.kt`

**Interfaces produced:**

```kotlin
/** In the hello as its ordinal. */
enum class LinkMode { Login, Pair, Match }

/** What both sides know after the exchange. Doesn't print anything. */
class LinkMatch(val number: String, val baseKey: ByteArray, val secret: String)

suspend fun openAsPhone(transport: LinkTransport, phoneId: String, mode: LinkMode, baseKey: ByteArray?): OpenResult?
suspend fun openAsTv(transport: LinkTransport, answer: suspend (phoneId: String, mode: LinkMode) -> TvAnswer): OpenResult?

object TvAnswer.Match : TvAnswer                       // goes on with the exchange
class OpenResult.Open(val channel: LinkChannel, val phoneId: String, val match: LinkMatch? = null)

// New messages, desktop to TV
@SerialName("MatchRequest") data class MatchRequest(val name: String) : LinkMessage   // the first message
@SerialName("MatchConfirmed") data object MatchConfirmed : LinkMessage

// At the end, because it goes over the network as its ordinal
enum class LinkRefusal { PhoneTooOld, TvTooOld, NotPaired, CodeExpired, Busy, InUse }
```

`number` has six digits without the space. The bytes and labels are in the spec. For `Match`, `directionKey` uses the mode's
ordinal where the boolean was, so 0 and 1 give the same keys as today.

- [ ] Write the failing tests:
  - `bothSidesGetTheSameNumberAndKeys`
  - `knownKeysGiveAKnownNumber`: fixed keys and random bytes, with the number worked out separately in the test from the spec's
    formula, not with the code under test
  - `loginAndPairingKeysAreUnchanged`: `directionKey` for modes 0 and 1 equals byte arrays recorded before the change
  - `aRelayedConnectionShowsTwoNumbers`: a test relay that runs its own exchange with each side; the numbers differ
  - `aChangedCommitmentEndsIt`, `aChangedNonceEndsIt`, `aPointOffTheCurveEndsIt`, `anEmptyOrShortKeyEndsIt`
  - `everyConnectionHasNewKeys`: two exchanges with the same device ID give different base keys and secrets
  - `theFirstMessageMustBeAMatchRequest`
  - `toStringShowsNothing`
- [ ] Run `./gradlew :animeworld:shared:jvmTest --tests "*LinkMatchTest" --tests "*LinkChannelTest"`. Expected: FAIL.
- [ ] Implement. Check the point against the curve equation in this code rather than relying on the provider, because Android
      and the JDK have different ones.
- [ ] Run them, and `:animeworld:shared:testAndroidHostTest`. Expected: PASS.
- [ ] Commit: `feat(anime): agree on a link key by comparing a number`

### Task 3: The TV answers a computer

**Files:**
- Modify: `TV/link/LinkServer.kt`
- Test: `animeworldtv/src/test/java/com/programmersbox/animeworldtv/link/LinkServerTest.kt`

**Interfaces produced:**

```kotlin
/** A computer that wants to be linked. */
class LinkQuestion(val name: String, val number: String) {
    /** Null until the computer said that the numbers match. */
    val isConfirmed: StateFlow<Boolean>
    fun answer(link: Boolean)
}

// LinkServer
val question: StateFlow<LinkQuestion?>
/** Whether a question may be shown now. Asked on the server's threads. */
@Volatile var mayAsk: () -> Boolean
```

The exchange and the `MatchRequest` have to arrive within `patience`; the answer has 60 s. The device is saved with `link(...)` as
after a QR code, with `LinkMatch.secret`, once both have confirmed.

The limits are checked, and the only place for a computer is taken, inside `openAsTv`'s `answer` callback, before
`TvAnswer.Match` starts the exchange. `mayAsk()` false gives `InUse`. A place that is taken, an address that has to wait (after "Don't
link" or no answer), and three failures in a row give `Busy`. A failure is every exchange that was started and didn't end in a
link, whatever ended it and however early. Otherwise somebody in the middle could repeat exchanges, unseen, until the TV's number
is the one the computer shows. A link sets the count back, and so does opening the app again, but not a server that starts
anew because the network changed.

- [ ] Write the failing tests: `linksWhenBothConfirm` in both orders, then a login with the new secret and token works;
      `notWithoutTheComputersConfirmation`; `notWithoutTheTvs`; `decliningClosesAndSavesNothing`;
      `noAnswerInAMinuteClosesAndSavesNothing`; `theQuestionGoesWhenTheComputerHangsUp`; `aSecondComputerIsBusy`;
      `theSameAddressWaitsAMinute`; `afterThreeNobodyMayAsk`; `exchangesThatEndBeforeTheQuestionCount` (hanging up right after the
      TV's last frame, three times, then `Busy` from any address, and no question was shown); `exchangesAtTheSameTimeCannotPassTheLimit`;
      `aLinkSetsTheCountBack`; `aRestartForgetsThem`; `inUseWhileItMayNotAsk`;
      `theNameIsCleaned` (control characters, 40 characters at most); `qrCodesStillWork`
- [ ] Run `./gradlew :animeworldtv:testNoFirebaseDebugUnitTest --tests "*LinkServerTest"`. Expected: FAIL.
- [ ] Implement, then run it again. Expected: PASS.
- [ ] Commit: `feat(tv): let a computer ask to be linked`

### Task 4: The question on the TV

**Files:**
- Create: `TV/link/LinkQuestionDialog.kt`
- Modify: `TV/shell/TvRoot.kt` (shows it over every page), `TV/GenericAnimeTv.kt` (`mayAsk = { front.isFree }`), and
  `TV/link/LinkedPhonesScreen.kt` with the places that name it ("Linked devices")
- Test: `animeworldtv/src/test/java/com/programmersbox/animeworldtv/link/LinkQuestionDialogTest.kt`

**Interfaces produced:** `@Composable fun LinkQuestionDialog(question: LinkQuestion, onAnswer: (Boolean) -> Unit)`

Texts: "Link this computer?", "A computer named “MacBook” wants to play and type here. Does it show this number?", the number
as `482 913`, **Link**, **Don't link**. After Link, until the computer has confirmed too: "Now confirm on the computer."

- [ ] Write the failing tests: `focusStartsOnDontLink`; `pressesInTheFirstSecondDoNothing`; `backMeansDontLink`;
      `linkWaitsForTheComputer`; `itGoesWhenTheQuestionDoes`, and the focus is back where it was; `neverOverAVideo`
- [ ] Run them. Expected: FAIL. Implement. Run the whole module's tests. Expected: PASS.
- [ ] Commit: `feat(tv): ask before a computer is linked`

### Task 5: The desktop's side of linking

**Files:**
- Modify: `SHARED/jvmAndroidShared/PKG/link/TvLink.kt`
- Test: `SHARED/jvmAndroidSharedTest/PKG/link/TvLinkTest.kt`, with `TestTv` able to match

**Interfaces produced:**

```kotlin
/** TVs that are open and not linked yet. Whoever collects it keeps a search going. */
val newTvs: StateFlow<List<OpenTv>>

/**
 * Links [tv]. [compare] gets the number once both sides have it, and returns whether the user says it matches.
 * Fails with a [LinkException]. Cancelling hangs up.
 */
suspend fun match(tv: OpenTv, compare: suspend (number: String) -> Boolean): Result<LinkedTv>
```

The search now also runs without a linked TV, but only while `newTvs` is collected. The phone doesn't collect it, so nothing
changes there. The texts come from the spec's table; a connection that ends right after the hello means "Update AnimeWorld on the
TV first."

- [ ] Write the failing tests: `matchLinksAndConnects`; `nothingIsSavedWhenTheUserSaysNo`; `nothingIsSavedWhenTheTvDeclines`;
      `aFakeTvThatWelcomesTooEarlyIsNotSaved`; `cancellingHangsUp`; `anOldTvSaysUpdate`; `inUseSaysBusy`; `busySaysToWaitOrReopen`;
      `withoutCollectorsAndLinkedTvsItDoesNotSearch`; `aLinkedTvIsNotInNewTvs`
- [ ] Run them. Expected: FAIL. Implement. Expected: PASS, with the phone's tests.
- [ ] Commit: `feat(anime): link a TV by comparing a number`

### Task 6: Finding TVs and storing links on the desktop

**Files:**
- Create in `SHARED/jvmMain/PKG/link/`: `JmdnsTvFinder.kt`, `LanAddress.kt`, `DesktopLinkStore.kt`
- Modify: `gradle/desktop.versions.toml`, `animeworld/shared/build.gradle.kts` (jmDNS and `datastoreTink` for `jvmMain`),
  `ci/module-graph.json`
- Test: `SHARED/jvmTest/PKG/link/JmdnsTvFinderTest.kt`, `LanAddressTest.kt`, `DesktopLinkStoreTest.kt`

**Interfaces produced:**

```kotlin
class JmdnsTvFinder(private val addresses: Flow<List<InetAddress>> = lanAddresses()) : TvFinder

/** The private IPv4 addresses of this computer that a TV can reach. Again every 5 s while collected, and only when they change. */
fun lanAddresses(): Flow<List<InetAddress>>
internal fun List<NetInterface>.reachable(): List<InetAddress>

/** This computer's address in the network of [tv]. Null without one. */
fun lanAddressFor(tv: String?): String?

/** Encrypted, in the app's own folder. A file that can't be read is started anew. */
fun desktopLinkStore(folder: File): DataStore<Preferences>

/** What the user called this computer, without ".local", or "Computer". */
fun computerName(): String
```

`NetInterface` is a small data class made from `java.net.NetworkInterface`, so the choice can be tested. Names to skip: `utun`,
`tun`, `tap`, `ppp`, `wg`, `ipsec`, `vEthernet`, `docker`, `vboxnet`, `vmnet`, `bridge`. If only skipped ones are left, there is no
address. The store uses `EncryptedDataStoreFactory`'s way of keeping its key, in files of its own that only the user can read
(`rw-------` where the system has such permissions).

- [ ] Write the failing tests: `skipsVpnsAndVirtualOnes`; `prefersTheTvsNetwork`; `noAddressWithoutALocalNetwork`;
      `findsAnAnnouncedTv` with a second `JmDNS` on loopback; `aTvThatLeavesIsGone`; `startsAgainOnANewAddress`;
      `endsWhenNobodyCollects`, with no thread of jmDNS left; `savesAndReadsLinks`; `aBrokenFileStartsAnew`;
      `onlyTheUserCanReadTheKey`
- [ ] Run them. Expected: FAIL. Implement. Expected: PASS.
- [ ] Commit: `feat(desktop): find TVs on the network`

### Task 7: Playing on the TV from the desktop

**Files:**
- Create in `SHARED/jvmMain/PKG/cast/`: `DesktopTv.kt`, `DesktopCastRequest.kt`
- Modify: `animeworld/desktop/.../main.kt` (Koin), `GenericAnimeDesktop.kt` (`playOrCast`, Videos route)
- Test: `SHARED/jvmTest/PKG/cast/DesktopTvTest.kt`, `animeworld/desktop/.../GenericAnimeDesktopTest.kt`

**Interfaces produced:**

```kotlin
/** The one place that the desktop's UI asks about TVs. */
class DesktopTv(val link: TvLink, val player: TvLinkPlayer, private val notifier: InAppNotifier, private val scope: CoroutineScope) {
    val state: StateFlow<CastUiState>
    val isCasting: Boolean
    /** True once the TV has it. Says why if not. A second call while one is under way does nothing. */
    suspend fun play(tvId: String?, request: CastRequest): Boolean
    /** Each window tells whether it has the focus. */
    fun windowFocus(window: Any, focused: Boolean)
    /** For the shutdown hook: Stop to the TV, 1 s at most. */
    fun stopOnQuit()
}

fun streamCastRequest(storage: KmpStorage, screen: VideoScreen, showTitle: String, posterUrl: String?, positionMs: Long, subtitle: Int?): CastRequest
fun downloadCastRequest(file: File, sidecar: DownloadSidecar?, positionMs: Long): CastRequest
```

`stopOnQuit` sends the message with `runBlocking` and a timeout, without the main thread, which is gone by then. It is registered
beside `stopToolProcessesOnExit`. Headers of a stream go through the same functions as on the phone (`castSourceHeaders`,
`playerHeaders`).

- [ ] Write the failing tests: `aStreamKeepsItsHeadersAndPosition`; `aDownloadIsServedWithItsSubtitles`;
      `playGoesToTheTvWhileItPlays`; `playOpensThePlayerOtherwise`; `aFailureSaysWhy`; `aDoublePressPlaysOnce`;
      `inFrontWhileAnyWindowHasTheFocus`; `quittingSendsStop`; `quittingTakesASecondAtMost` with a TV that doesn't answer
- [ ] Run them. Expected: FAIL. Implement. Expected: PASS.
- [ ] Commit: `feat(desktop): play on a linked TV`

### Task 8: The cast button, the list and the number

**Files:**
- Create in `SHARED/jvmMain/PKG/cast/`: `CastButton.kt`, `TvPicker.kt`
- Modify: `videoplayer/DesktopPlayerScreen.kt` (`topActions`, between Upscaling and Subtitles), `videoplayer/PlayerContextMenu.kt`
  ("Play on TV…")
- Test: `SHARED/jvmTest/PKG/cast/TvPickerTest.kt`

**Interfaces produced:**

```kotlin
@Composable fun CastButton(tv: DesktopTv, onPlay: suspend (tvId: String?) -> Boolean, onOpenChange: (Boolean) -> Unit)
@Composable fun TvPicker(tv: DesktopTv, onPick: (LinkedTv) -> Unit, onDismiss: () -> Unit)
```

States as in the mockup: searching, list ("AnimeWorld TV" or "AnimeWorld TV, not linked yet"), number, no TV found, no local
network. With the number: "Check that the TV shows this number.", **It matches**, **Cancel**; then "Now press Link on the TV." A TV
that was just linked plays the episode at once. The local player pauses first and stays paused after a failure.

- [ ] Write the failing tests: one for each state with its exact text; `itMatchesThenWaitsForTheTv`; `cancelHangsUp`;
      `closingTheListHangsUp`; `linkingPlaysTheEpisode`; `thePlayerClosesOnlyWhenTheTvHasIt`; `theOnlyPageOfATabClosesTheTab`;
      `aConnectedTvPlaysWithoutTheList`
- [ ] Run them. Expected: FAIL. Implement. Expected: PASS. Compare rendered pictures with the mockup.
- [ ] Commit: `feat(desktop): pick and link a TV in the player`

### Task 9: The chip and the remote

**Files:**
- Create in `SHARED/jvmMain/PKG/cast/`: `TvChip.kt` (a `ToolbarExtra`), `TvRemote.kt`
- Modify: `animeworld/desktop/.../main.kt` (`single<ToolbarExtra>(named("tv"))`)
- Test: `SHARED/jvmTest/PKG/cast/TvChipTest.kt`, `TvRemoteTest.kt`

`ToolbarExtra` exists, so `kmpuiviews` doesn't change. The chip is there only while a TV plays for this computer. Under 720 dp of
window width it shows only the ring. In the remote, Space plays and pauses, and the left and right arrows jump 10 s. The
position moves between the TV's messages without redrawing the toolbar.

If the remote shows a picture, it is the desktop's own poster of the title. The address that the TV sends is not loaded: a bad TV
could make the computer ask any address in the home network.

- [ ] Write the failing tests: `noChipWithoutATv`; `theRemoteDoesWhatItsButtonsSay`; `noVolumeIfTheTvDoesNotAllowIt`;
      `draggingTheTimelineSeeksOnce`; `spaceInATextFieldTypesASpace`; `aLostConnectionSaysSo`; `everyWindowShowsTheSame`;
      `mangaWorldHasNoChip` (its Koin graph has no such entry)
- [ ] Run them. Expected: FAIL. Implement. Expected: PASS. Compare with the mockup.
- [ ] Commit: `feat(desktop): control the TV from the toolbar`

### Task 10: Typing, and Settings › TV

**Files:**
- Create in `SHARED/jvmMain/PKG/link/`: `TypeOnTvPanel.kt`, `DesktopTvScreen.kt` (`@Serializable data object DesktopTvRoute : NavKey`)
- Modify: `animeworld/desktop/.../GenericAnimeDesktop.kt` (row under Videos, search entry "TV", `DialogSetups`), `main.kt` (route,
  `NavKeySerializers`, `AnimeTabKeyProvider`: a Settings page)
- Test: `SHARED/jvmTest/PKG/link/TypeOnTvPanelTest.kt`, `DesktopTvScreenTest.kt`, `animeworld/desktop/.../AnimeTabKeyProviderTest.kt`

`TypeOnTv` is reused, with the banner. `isWatching` is about the page of the focused window. The panel is only in the window where
**Type** was pressed. Removing a TV asks first.

- [ ] Write the failing tests: `typingArrivesOnTheTv`; `aPasswordIsHidden`; `enterMeansDone`; `noBannerOverAVideo`;
      `theBannerIsInOneWindow`; `theListSaysOpenOrNot`; `removeAsksFirst`; `linkAnotherTvOpensTheList`;
      `aSavedTabWithThisPageOpensAgain`
- [ ] Run them. Expected: FAIL. Implement. Expected: PASS. Compare with the mockup.
- [ ] Commit: `feat(desktop): type on the TV and manage linked TVs`

### Task 11: The packaged app, the guide and the whole check

**Files:**
- Modify: `animeworld/desktop/build.gradle.kts` (macOS `Info.plist`: `NSLocalNetworkUsageDescription` = "AnimeWorld looks for your
  TV on your network, to play and type on it.", `NSBonjourServices` = `_animeworld._tcp`; Java modules, if jlink needs more),
  `docs/setup/animeworld-tv.md` (a part "From your computer"), `CHANGELOG.md`

- [ ] Look up how Nucleus adds entries to `Info.plist`, and build the app without installing it:
      `./gradlew :animeworld:desktop:createReleaseDistributable`. Read the entries in
      the result. Expected: both are there, and jmDNS and the EC keys work with the packaged Java runtime (a start with a test
      argument is only done with the user's OK).
- [ ] Run everything: `./gradlew :animeworld:shared:jvmTest :animeworld:shared:testAndroidHostTest :animeworld:desktop:jvmTest
      :animeworldtv:testNoFirebaseDebugUnitTest :animeworld:assembleNoFirebaseDebug :animeworldtv:assembleNoFirebaseDebug
      :mangaworld:desktop:jvmTest`. Expected: PASS.
- [ ] Commit: `docs: explain how a computer links to the TV`
- [ ] A security review of Tasks 2 to 5 by a fresh reviewer, against the spec's part "Linking".
- [ ] Ask the user before the hand check: computer and TV on the same Wi-Fi; link, wrong number, stream with headers, download
      with subtitles, two windows, typing, sleep and wake, VPN on, quit.

### Task 12: Run the TV app's tests in PR CI

Added on the user's request, 2026-12-28. Done right after Task 1, so that CI runs the tests of Tasks 3 and 4.

**Files:**
- Modify: `buildSrc/src/main/kotlin/CiModuleGraph.kt`, `ci/module-graph.json` (generated), `scripts/ci/affected_targets.py`,
  `scripts/ci/test_affected_targets.py`, `docs/CI.md`

The module graph lists `testNoFirebaseDebugUnitTest` (platform `android`) under `:animeworldtv`, with the modules on
`noFirebaseDebugUnitTestRuntimeClasspath`. Only this module gets it, by name, as `ciTargets` does it. The script then picks the task
by the rules it has. A full PR build runs `jvmTest testAndroidHostTest :animeworldtv:testNoFirebaseDebugUnitTest`.

The default of `TASKS` in `unit_tests.yaml` stays as it is: releases and nightlies use it, and a failing TV test must not hold
up the release of the other apps.

- [ ] Write the failing tests in `test_affected_targets.py`: `test_animeworldtv_runs_its_tests` (a file in `src/main`, and one in
      `src/test`, which builds no app), `test_shared_android_code_runs_the_tv_tests` (`animeworld/shared/src/androidMain`,
      `jvmAndroidShared`, `kmpuiviews/src/androidMain`), `test_desktop_and_other_apps_do_not_run_the_tv_tests`
      (`animeworld/shared/src/jvmMain`, `mangaworld/shared`, `animeworld/src/main`), `test_a_full_build_runs_the_tv_tests`
- [ ] Run `python3 scripts/ci/test_affected_targets.py`. Expected: FAIL.
- [ ] Implement, then run `CI=true ./gradlew ciModuleGraph` and `CI=true ./gradlew ciModuleGraph --check`. Expected: only the new
      entry is added to the JSON.
- [ ] Run the script's tests again, and `./gradlew :animeworldtv:testNoFirebaseDebugUnitTest`. Expected: PASS.
- [ ] Update `docs/CI.md`: the sentence that CI doesn't run these tests, and the parts that name the test tasks.
- [ ] Commit: `ci: run the TV app's tests when a PR affects it`

In Task 11, before the PR is opened: `python3 scripts/ci/affected_targets.py --base origin/develop --explain`, and
`CI=true ./gradlew ciModuleGraph --check`. In the PR, check that the TV's tests ran, and how long the job took.

### Task 13: Make the TV app's tests faster

Added on the user's request, 2026-12-28. Done right after Task 3. Measured before: 1989 tests in 124 classes, 10.4 minutes, in one
process. `TvAppearanceTest` takes 139 s for 15 tests, then `TvRootTest` 78 s, `SyncSignInTest` 73 s, `DataStepTest` 54 s,
`LookStepTest` 40 s, `DoneStepTest` 37 s.

**Files:**
- Modify: `animeworldtv/build.gradle.kts`, the slow tests, and `docs/CI.md` if it names a duration

- [ ] Find out what the tests of `TvAppearanceTest` wait for, with a profile or thread dumps rather than a guess. Look at the other
      five for the same cause. Fix the cause in the tests: no test or assertion is removed or weakened, and production code
      changes only if it is the real cause, which is then reported first.
- [ ] Run the test classes in up to 4 processes: `maxParallelForks` = half of the available processors, at least 1 and at most 4.
      It holds for this module only. Check what the processes share: files, ports, Robolectric's downloads.
- [ ] Run the whole suite 3 times with `--rerun`. Expected: the same number of tests as before, 0 failures each time. Note the
      times.
- [ ] Run it once with 2 processes, which is what a small CI machine gets. Expected: PASS.
- [ ] Commit: `test(tv): run the tests in parallel and stop needless waiting`

### Task 14: What a linked computer may do

Added after the security review of the linking part, 2026-12-28. Done right after Task 8.

**Files:**
- Modify: `TV/link/LinkServer.kt`, `TV/link/LinkSocket.kt`, the TV's `LinkedPhone`, `SHARED/jvmAndroidShared/PKG/link/TvLink.kt`,
  `SHARED/commonMain/PKG/link/LinkMessages.kt`, `SHARED/jvmAndroidShared/PKG/cast/CastMediaServer.kt`
- Test: `LinkServerTest`, `TvLinkToServerTest`, `TvLinkTest`, `CastMediaServerTest`

The spec has no setup and no backup from a computer, and the TV's question says "play and type". Today only the desktop app keeps to
that; the TV has to.

- [ ] `LinkedPhone` gets `isComputer: Boolean = false`, true for one linked by number; entries saved before stay phones. The TV drops
      `SetupStart`, `SetupData`, `SetupEnd`, `SetupPassword` and `BackupReply` from a computer, and never offers it as a place for a
      backup, whatever its login says. The desktop logs in with `takesBackups = false`. Test: a computer links, logs in again and
      sends a whole setup; nothing arrives, and it isn't offered for a backup. A phone still can do both.
- [ ] The TV refuses a WebSocket with an `Origin` header, which only web pages send. Test: refused with one; phone and desktop
      clients still connect.
- [ ] `Welcome` gets `tvId: String? = null`. After a match the desktop saves that ID, once its form is checked, rather than the one
      of the announcement. An old TV without it: the announced one, as today. Tests for both, and for a wrong form.
- [ ] `CastMediaServer` answers at most 32 connections at once and closes any more, on phone and desktop. Test: a flood of open
      connections leaves the server working once they close, and seeking in a video still works.
- [ ] Commit: `fix(tv): let a linked computer only play and type`
