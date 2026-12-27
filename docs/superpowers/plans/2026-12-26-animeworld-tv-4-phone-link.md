# AnimeWorld TV, plan 4 of 5: Phone link

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** The phone app can set up the TV app, play episodes on it, control it and type for it, while the TV app is open.

**Architecture:** The TV hosts a small Ktor server with one WebSocket. Every message on it is encrypted with a key that starts from a secret in a QR code on the TV. The phone gets one interface, `RemotePlayer`, over both Chromecast and a linked TV, so the picker, mini bar and remote work with either. Setup sends an ordinary backup plus the extension list and sync account over the same socket.

**Tech Stack:** Kotlin, Ktor 3.6.3 (server CIO, client CIO, WebSockets), kotlinx.serialization, `javax.crypto` (HMAC-SHA256, AES-GCM), Android NSD, Compose for TV (`androidx.tv:tv-material` 1.1.0), Media3 1.11.1, Koin 4.2.2, Robolectric 4.18.1.

**Spec:** `docs/superpowers/specs/2026-12-26-animeworld-tv-design.md` (Phone link, Supabase sync, Testing). Visual reference: https://claude.ai/artifact/L1T4bzNuDz6nzCEjuPAVCG (First run, Open on phone).

**Starts from:** the end of plan 3. If plan 3 changed a name used here, the ledger of this plan records the new one before Task 1.

## Global Constraints

- No new Gradle module. Build and test with `noFirebase`. minSdk 28.
- Messages and their serialization live in `:animeworld:shared` commonMain, the client in its androidMain, the server in `:animeworldtv`.
- New dependencies use the existing `ktorVersion`.
- The server runs only while the TV app is in the foreground, on the local network address, on a free port. It announces itself as `_animeworld._tcp`.
- A pairing code is valid for 5 minutes and for one phone. Unpaired devices can do nothing except pair with a valid code.
- Nothing secret is sent in the clear: not the token, a password, a title or a link. The only exception is a file downloaded on the phone, which `CastMediaServer` serves as it does today.
- The account password is never stored or logged on either device. The phone's session token is never sent.
- Chromecast behaves exactly as before. A phone without a linked TV sees one new row, "Link a TV".
- MangaWorld, NovelWorld and the desktop apps look and behave exactly as before.
- No database version changes, and no new Supabase tables. The TV syncs under the app ID `animeworld`.
- TV screens use `androidx.tv.material3`, imported class by class. No `androidx.compose.material3` components on a TV screen.
- Dark only. No blur. Safe area 48 dp left and right, 28 dp top and bottom.
- Every TV screen sets a first focus, and Back restores focus to the item that opened the screen. No first-run step needs typing.
- Lazy items use `Modifier.animateItem()` and unique keys.
- Locked lists (`useBiometric`) never appear on the TV: neither their names nor their titles.
- Ask the user before any emulator or device session, and use `adb -s <serial>`.
- End commit messages with the session's attribution lines. Run `/verify` before commits that contain code.
- After each task, report the remaining time estimate and the clock time.

## Decisions the spec leaves open

These are the author's calls. The user can change any of them while reviewing this plan.

| Decision | Why |
|---|---|
| Pairing, setup, playback and typing all use one WebSocket. There are no other addresses on the server. | One place to check the key |
| The phone connects by itself while its app is in the foreground and a linked TV is open. Nothing plays there until the TV is chosen in the cast picker. | Typing and setup need a connection without casting |
| Several phones may be linked and connected. The last command wins, and all of them see the state. | A living room has more than one phone |
| Only one phone at a time can run setup | Two restores at once would mix |
| App settings aren't sent in setup | They are for touch, and would replace the TV's own. Repos, source order and skipped sources are sent |
| Sources marked incognito are always sent along with the other parts | Otherwise the TV would record what the phone doesn't |
| Locked lists are sent like other lists. The TV hides them. | Sync would bring them anyway |
| What the phone plays on the TV moves the TV's history and Continue watching, not the phone's | As with Chromecast. With sync, watched episodes reach the phone |
| The TV waits up to 5 s for the show's episode list, then plays without Up next | The video matters more |
| The phone's volume keys change the TV's volume if the TV allows it | Many TVs have a fixed volume. Then the slider is hidden and the keys change the phone |
| The TV plays on when the phone leaves | The phone only started it |
| "Open on phone" shows a code for the AnimeWorld scanner, with "Website" as a second code for any camera | Phone cameras can't open the app's own code |
| Notes and the error report are shared as plain text codes, cut at 1,200 characters | A bigger code can't be scanned from a sofa |
| Incognito: a title or source marked incognito is not recorded and is hidden on Home and in History, but nothing is deleted | Turning it off brings the rows back |
| Continue watching keeps the 50 newest shows | The table had no limit |
| Covers that need special headers keep showing the placeholder in Continue watching | Storing headers needs a new database version |
| The player-style step of first run waits for plan 5 | The styles are built there |

## What waits for a later plan

| Piece | Plan | Why |
|---|---|---|
| "Pick a player style" in first run | 5 | The styles are built there |
| Linked phones and Account inside Settings | 5 | Until then Linked phones opens from Extensions |
| Typing the sync account with the remote | 5 | The Account page is built there |
| Sending a backup from the TV to the phone | 5 | Belongs to Data in Settings |

## Review Focus

1. **Someone else is on the Wi-Fi.** A device that records everything, repeats old messages, guesses, or sends garbage must learn nothing, change nothing and crash nothing. (Tasks 1, 2)
2. **The connection drops halfway through setup**, on either side. What was restored stays, the TV says what is missing, and running setup again makes no duplicates. (Tasks 8, 10)
3. **Android's install prompt covers the TV app** and stops the server in the middle of the extension step. The steps go on where they were. (Task 9)
4. **The TV gets a new address, or its app restarts, while an episode plays.** The phone finds it again by its device ID and shows the right state, not the old one. (Tasks 3, 7)
5. **A stream link needs headers, has expired, or belongs to a source the TV doesn't have.** It plays, or says why it can't. It never leaves the loading page open. (Task 6)

## File map

`S` is `animeworld/shared/src`, in the package `com.programmersbox.anime.shared.link`. TV files are under `animeworldtv/src/main/java/com/programmersbox/animeworldtv/`, tests in the same package under `src/test`. Phone files are under `animeworld/src/main/java/com/programmersbox/animeworld/`.

| File | Responsibility |
|---|---|
| `S/commonMain/link/LinkMessages.kt`, `LinkInvite.kt` | All messages, the protocol version, the QR code's content |
| `S/jvmAndroidShared/link/LinkCrypto.kt`, `LinkChannel.kt` | Keys, encryption, the opening handshake for both sides |
| `S/androidMain/link/{LinkedTvs,TvFinder,TvLink}.kt` | The phone's paired TVs, finding them, the connection |
| `S/androidMain/link/{LinkTvScreen,SetupSheet}.kt` | The phone's page for linked TVs, choosing what to send |
| `S/androidMain/cast/{RemotePlayer,PlaybackTargets,TvLinkPlayer}.kt` | One interface over Chromecast and TV |
| TV `link/{LinkServer,LinkHost,LinkedPhones}.kt` | The server, when it runs, the phones it knows |
| TV `link/{PairScreen,LinkedPhonesScreen}.kt` | QR code page, list of phones |
| TV `link/{PlayerRemote,PlayFromPhone,LinkTyping}.kt` | Playing, state and typing |
| TV `setup/{SetupReceiver,InstallPlan,SyncSignIn}.kt`, `setup/{WelcomeScreen,SetupScreen}.kt` | Setup and first run |
| TV `ui/TvQrPanel.kt` | "Open on phone" |
| `kmpuiviews` `ScanQrCode.kt` | Accepts one extra kind of code from the app |

---

### Task 1: The language of the link

**Files:**
- Create: `S/commonMain/link/{LinkMessages,LinkInvite}.kt`, `S/jvmAndroidShared/link/{LinkCrypto,LinkChannel}.kt`
- Test: `S/commonTest/link/{LinkMessagesTest,LinkInviteTest}.kt`, `S/jvmAndroidSharedTest/link/{LinkCryptoTest,LinkChannelTest}.kt`

**Interfaces — Produces:**

```kotlin
const val LINK_VERSION = 1

/** What the TV's QR code says. */
data class LinkInvite(val address: String, val port: Int, val deviceId: String, val tvName: String, val code: String, val secret: String) {
    fun encode(): String                              // animeworld-tv://link?v=1&a=…&p=…&d=…&n=…&c=…&s=…
    companion object { fun decode(text: String): LinkInvite? }
}

@Serializable sealed interface LinkMessage
// Phone to TV
data class PairRequest(val code: String, val phoneName: String) : LinkMessage
data class Login(val token: String) : LinkMessage
data class Play(val request: LinkPlayRequest) : LinkMessage
data class Control(val action: LinkAction, val positionMs: Long? = null, val trackId: Long? = null, val volume: Float? = null) : LinkMessage
enum class LinkAction { TogglePlay, SeekTo, SelectTrack, SetVolume, Stop }
data class TypeText(val fieldId: Int, val text: String, val done: Boolean) : LinkMessage
data class SetupStart(val offer: SetupOffer) : LinkMessage
class SetupData(val bytes: ByteArray) : LinkMessage            // at most 64 KiB, in order
data object SetupEnd : LinkMessage
// TV to phone
data class Welcome(val tvName: String, val token: String? = null) : LinkMessage    // token only after PairRequest
data class PlayerState(val state: LinkPlayerState?) : LinkMessage                  // null: nothing plays
data class PlayFailed(val message: String) : LinkMessage
data class Typing(val field: TypingField?) : LinkMessage
data class TypingField(val id: Int, val label: String, val text: String, val isPassword: Boolean)
data class SetupProgress(val steps: List<SetupStep>) : LinkMessage
data class SetupStep(val kind: SetupKind, val status: SetupStatus, val detail: String? = null)
enum class SetupKind { Backup, Continue, Extensions, Sync }
enum class SetupStatus { Waiting, Running, Done, NeedsYou, Failed }

enum class LinkRefusal { PhoneTooOld, TvTooOld, NotPaired, CodeExpired, Busy }

/** The encrypted connection, the same on both sides. A damaged, repeated or late message ends it. */
class LinkChannel { suspend fun send(message: LinkMessage); val incoming: Flow<LinkMessage>; suspend fun close() }
sealed interface OpenResult { class Open(val channel: LinkChannel, val phoneId: String); class Refused(val why: LinkRefusal) }
```

`LinkPlayRequest` holds what `CastRequest` holds, except `localFile`, plus `itemUrl`, `episodeUrl`, `source` and `incognito`. `LinkPlayerState` holds the fields of `CastUiState` except `connection` and `deviceName`, plus `canSetVolume`. `SetupOffer` is defined in Task 8.

**The opening,** the only plain text on the socket:

1. TV: protocol version and 32 random bytes.
2. Phone: protocol version, its random phone ID, 32 random bytes, and whether it wants to pair.
3. Both derive two keys, one per direction: HKDF-SHA256 over the base key, with both random values as salt. The base key is the QR secret while pairing, and `HKDF(secret, token)` afterwards.
4. Each message is AES-256-GCM. Its nonce is a counter from 0 per direction. The phone's first message must be `PairRequest` or `Login`.

- [ ] **Step 1: Write the failing tests.**

| Test | Asserts |
|---|---|
| `every_message_survives_the_trip` | one of each kind, with a title in Japanese, headers and an empty list, is equal after encoding and decoding |
| `an_unknown_message_is_skipped` | a newer kind of message decodes to null and the channel stays open |
| `invite_round_trip` | a TV name with `&`, `#` and an emoji; other text, a missing part or port 70000 decodes to null |
| `known_answer` | HKDF against RFC 5869 test case 1 |
| `both_sides_understand_each_other` | messages in both directions over an in-memory pair |
| `recorded_traffic_is_useless` | replaying one side's bytes against a new opening ends the channel before any message arrives |
| `a_changed_byte_ends_it`, `a_repeated_message_ends_it` | the channel closes and `incoming` completes without an exception reaching the collector |
| `nothing_readable_is_sent` | the raw bytes contain neither the token, the password nor the title |
| `versions` | an older phone gets `PhoneTooOld`, a newer one `TvTooOld` |

- [ ] **Step 2: Run** `./gradlew :animeworld:shared:jvmTest`. Expected: FAIL to compile.
- [ ] **Step 3: Implement.** Random bytes come from `SecureRandom`. `toString()` of messages that carry a token, password or text doesn't print it.
- [ ] **Step 4: Run** `./gradlew :animeworld:shared:jvmTest :animeworld:shared:testAndroidHostTest`. Expected: PASS.
- [ ] **Step 5: Commit.** `feat(anime): add the TV link's messages and encryption`

---

### Task 2: The TV's server

**Files:**
- Create: TV `link/{LinkServer,LinkHost,LinkedPhones}.kt`
- Modify: `gradle/common.versions.toml` (`ktorServerCio`, `ktorServerWebsockets`), `animeworldtv/build.gradle.kts`, `AndroidManifest.xml` (`ACCESS_LOCAL_NETWORK`, `CHANGE_WIFI_MULTICAST_STATE`), `GenericAnimeTv.kt`, `MainActivity.kt`, `datastore/…/DataStoreHandling.kt` (`deviceOnlyKeys`)
- Test: TV `link/{LinkServerTest,LinkedPhonesTest,LinkHostTest}.kt`

**Interfaces — Produces:**

```kotlin
@Serializable data class LinkedPhone(val id: String, val name: String, val token: String, val secret: String, val linkedAt: Long)
class LinkedPhones(…) { val phones: Flow<List<LinkedPhone>>; suspend fun add(phone: LinkedPhone); suspend fun remove(id: String); suspend fun find(id: String): LinkedPhone? }

class LinkServer(phones: LinkedPhones, clock: Clock, …) {
    val port: Int?                                    // null while stopped
    val connected: StateFlow<Set<String>>             // phone IDs
    val messages: SharedFlow<FromPhone>               // class FromPhone(val phoneId: String, val message: LinkMessage)
    fun start(address: String); fun stop()
    fun invite(): LinkInvite                          // a new code; the one before stops working
    suspend fun send(message: LinkMessage, phoneId: String? = null)   // null: all
}

/** Runs the server and its announcement while the app is in the foreground and has a network address. */
class LinkHost(…) { val address: StateFlow<String?>; val tvName: String }
```

- [ ] **Step 1: Write the failing tests** against a real server on `127.0.0.1` and a client made of `LinkChannel`.

| Test | Asserts |
|---|---|
| `pairing_gives_a_token_that_works` | pair, disconnect, log in with the token |
| `a_code_works_once`, `a_code_expires` | the second phone, and any phone after 5 minutes, gets `CodeExpired` |
| `a_new_code_replaces_the_old` | `invite()` twice: the first is refused |
| `strangers_get_nothing` | an unknown ID gets `NotPaired`; a known ID with a wrong token is disconnected; neither appears in `messages` |
| `garbage_is_ignored` | plain HTTP, random bytes, a 10 MB frame and a client that never speaks (10 s) are closed; a good phone still connects |
| `removing_a_phone_disconnects_it` | at once, and its token no longer works |
| `two_phones_get_the_state` | `send` without an ID reaches both |
| `follows_the_app` | started on `ON_START` with an address, stopped on `ON_STOP`, restarted on the new address after a network change |
| `phones_are_not_in_backups` | the key is in `deviceOnlyKeys` |

- [ ] **Step 2: Run** `./gradlew :animeworldtv:testNoFirebaseDebugUnitTest`. Expected: FAIL to compile.
- [ ] **Step 3: Implement.** Bind to the address of `wifiIpv4(context)`, never to all addresses. The NSD entry has the TV's name and device ID and nothing else. The TV's name is `Settings.Global.DEVICE_NAME`, or the model. A frame may be at most 128 KiB.
- [ ] **Step 4: Run the TV tests.** Expected: PASS.
- [ ] **Step 5: Commit.** `feat(tv): host the phone link while the app is open`

---

### Task 3: The phone's side

**Files:**
- Create: `S/androidMain/link/{LinkedTvs,TvFinder,TvLink}.kt`
- Modify: `animeworld/shared/build.gradle.kts` (`ktorCio`), phone `GenericAnime.kt` (Koin)
- Test: `S/androidHostTest/link/{TvLinkTest,LinkedTvsTest}.kt`

**Interfaces — Produces:**

```kotlin
@Serializable data class LinkedTv(val deviceId: String, val name: String, val token: String, val secret: String)
class LinkedTvs(…) { val tvs: Flow<List<LinkedTv>>; val phoneId: String; suspend fun add(tv: LinkedTv); suspend fun remove(deviceId: String) }

class OpenTv(val deviceId: String, val name: String, val address: String, val port: Int)
interface TvFinder { val open: Flow<List<OpenTv>> }                   // NsdTvFinder; collected only while someone looks

sealed interface LinkStatus { data object Off; class Connecting(val tv: LinkedTv); class Connected(val tv: LinkedTv); class Lost(val tv: LinkedTv); class Refused(val tv: LinkedTv?, val why: LinkRefusal) }

class TvLink(tvs: LinkedTvs, finder: TvFinder, scope: CoroutineScope, …) {
    val openTvs: StateFlow<List<LinkedTv>>            // linked and open now
    val status: StateFlow<LinkStatus>
    val messages: SharedFlow<LinkMessage>
    suspend fun pair(invite: LinkInvite): Result<LinkedTv>
    fun setForeground(foreground: Boolean)
    fun keep(on: Boolean)                             // stay connected in the background, while playing
    suspend fun send(message: LinkMessage): Boolean   // false: not connected
}
```

- [ ] **Step 1: Write the failing tests** with a fake finder and a small server made of `LinkChannel`.

| Test | Asserts |
|---|---|
| `pairs_and_remembers` | `LinkedTvs` has the TV; pairing the same TV again replaces its entry |
| `no_linked_tv_no_search` | with an empty list, the finder is never collected |
| `connects_in_the_foreground_only` | connected after `setForeground(true)`, closed after `false`, still open with `keep(true)` |
| `finds_a_moved_tv` | the server stops and starts on another port with the same device ID: `Lost`, then `Connected` |
| `a_tv_that_forgot_this_phone` | `Refused(NotPaired)`: no more tries until the app comes back or the user links again |
| `wrong_version` | `Refused(PhoneTooOld)` and `Refused(TvTooOld)` reach the status |
| `an_unreachable_tv_gives_up_in_time` | pairing with a dead address fails within 10 s with "Couldn't reach the TV. Are both on the same Wi-Fi?" |

- [ ] **Step 2: Run** `./gradlew :animeworld:shared:testAndroidHostTest`. Expected: FAIL to compile.
- [ ] **Step 3: Implement.** Tokens go into a preferences file of their own that no backup part reads, excluded from Android's cloud backup. Tries to reconnect wait 1, 2, 4, then 8 s. Search on Android 17 needs `ACCESS_LOCAL_NETWORK`, which the phone already asks for.
- [ ] **Step 4: Run the tests.** Expected: PASS.
- [ ] **Step 5: Commit.** `feat(anime): connect the phone to a linked TV`

---

### Task 4: Linking a phone and a TV

**Files:**
- Create: TV `link/{PairScreen,LinkedPhonesScreen}.kt`, `S/androidMain/link/LinkTvScreen.kt`
- Modify: `kmpuiviews/feature/settings/…/qrcode/ScanQrCode.kt`, `sharedcomponents/…/qrcode/ScanQrCode.kt`, TV `extensions/ExtensionsScreen.kt` (button "Linked phones"), `shell/TvNavGraph.kt`, `animeworldtv/build.gradle.kts` (`commonLibs.qrose`), phone `GenericAnime.kt` (row "Link a TV")
- Test: TV `link/{PairScreenTest,LinkedPhonesScreenTest}.kt`; `kmpuiviews/feature/settings/src/jvmTest/…/ScanQrCodeTest.kt`

**Interfaces — Produces:**

```kotlin
/** In kmpuiviews core. An app that understands another kind of QR code registers one. */
interface ExtraQrCode { val hint: String; fun accepts(text: String): Boolean; fun open(text: String, navController: NavigationActions) }

@Serializable data object PairPhone : NavKey          // TV
@Serializable data object LinkedPhonesKey : NavKey    // TV
@Serializable data class LinkTv(val invite: String? = null) : NavKey    // phone
```

- [ ] **Step 1: Write the failing tests.**

| Test | Asserts |
|---|---|
| `shows_a_code_and_how_to_scan_it` | the code decodes to the host's address; "Scan with AnimeWorld on your phone"; "Quick actions, then Scan QR code. Both devices must be on the same Wi-Fi."; focus on "Use remote instead" |
| `the_code_is_renewed` | after 5 minutes a new code shows by itself |
| `no_network` | "Connect the TV to your network first." and "Network settings"; no code |
| `asks_for_the_local_network` | on Android 17 without the permission: a button that asks for it |
| `a_linked_phone_moves_on` | "Linked with Pixel 9", then the page's `onLinked` |
| `phones_can_be_removed` | OK on a row opens "Remove this phone"; focus lands on the next row, or on "Link a phone" |
| `extra_codes_go_to_the_app` | a code that `ExtraQrCode` accepts opens it; without one, the scanner says what it says today |

- [ ] **Step 2: Run the tests of the three modules.** Expected: FAIL to compile.
- [ ] **Step 3: Implement.** The QR code is 280 dp, dark on white with a white border, through qrose. The phone's page lists linked TVs with their state, "Set up this TV", "Remove", and "Scan the code on your TV". With no TV it explains where to find the code. The row's text is "Link a TV" with the subtitle "Set up, play and type on AnimeWorld TV".
- [ ] **Step 4: Run the tests.** Expected: PASS. Also run `:kmpuiviews:shell:jvmTest` for the nav graph checks.
- [ ] **Step 5: Commit.** `feat: link a phone and a TV with a QR code`

---

### Task 5: One remote for both

**Files:**
- Create: `S/androidMain/cast/{RemotePlayer,PlaybackTargets}.kt`
- Modify: `S/androidMain/cast/{CastController,CastDevicePicker,CastMiniBar,CastRemoteScreen}.kt`, `S/commonMain/cast/CastState.kt`, `S/androidMain/videoplayer/VideoPlayerCompose.android.kt`, phone `GenericAnime.kt`, `MainActivity.kt`
- Test: `S/androidHostTest/cast/PlaybackTargetsTest.kt`

**Interfaces — Produces:**

```kotlin
/** What the picker, mini bar and remote need. `CastController` has all of it already. */
interface RemotePlayer {
    val state: StateFlow<CastUiState>
    val playbackErrors: SharedFlow<String>
    suspend fun cast(request: CastRequest): CastResult
    fun togglePlay(); fun seekBy(deltaMs: Long); fun seekTo(ms: Long); fun selectTrack(id: Long?); fun setVolume(v: Float); fun stop()
}

/** The one everything uses: the linked TV while it is chosen, otherwise Chromecast. */
class PlaybackTargets(chromecast: RemotePlayer, tv: TvTarget, scope: CoroutineScope) : RemotePlayer {
    val openTvs: StateFlow<List<LinkedTv>>
    fun chooseTv(deviceId: String)                    // ends a Chromecast session first
}
interface TvTarget : RemotePlayer { val openTvs: StateFlow<List<LinkedTv>>; fun choose(deviceId: String) }
```

`CastUiState` gains `canSetVolume: Boolean = true`. `CastRequest` gains `itemUrl: String? = null`, `episodeUrl: String? = null`, `source: String? = null`.

- [ ] **Step 1: Write the failing tests** with two fake players.

| Test | Asserts |
|---|---|
| `without_a_tv_it_is_chromecast` | every state and call goes to and from the Chromecast fake unchanged, in the same order |
| `an_open_tv_shows_the_cast_button` | Chromecast `Unavailable` or `NoDevices`, one open TV: `Disconnected` |
| `choosing_a_tv_ends_chromecast` | `stop()` on the Chromecast first, then `choose` |
| `stopping_the_tv_goes_back` | after `stop()` the state is Chromecast's again |
| `one_error_once` | an error of the player that isn't chosen isn't shown |

- [ ] **Step 2: Run** `./gradlew :animeworld:shared:testAndroidHostTest`. Expected: FAIL to compile.
- [ ] **Step 3: Implement.** `CastController` only gains `: RemotePlayer` and `override`. Everything that asked Koin for `CastController` asks for `RemotePlayer`, and `TvTarget` is an empty one until Task 7. The hardware volume keys go to the player only while `canSetVolume`.
- [ ] **Step 4: Run the tests, and** `./gradlew :animeworld:assembleNoFirebaseDebug`. Expected: PASS.
- [ ] **Step 5: Commit.** `refactor(anime): put one interface over the cast controller`

---

### Task 6: The TV plays what the phone sends

**Files:**
- Create: TV `link/{PlayerRemote,PlayFromPhone}.kt`
- Modify: TV `player/{TvPlayerViewModel,PlayerScreen}.kt`, `GenericAnimeTv.kt`, `shell/TvRoot.kt`
- Test: TV `link/{PlayerRemoteTest,PlayFromPhoneTest}.kt`

**Interfaces — Produces:**

```kotlin
/** The player that is open, for whoever controls it from outside. */
class PlayerRemote { val state: Flow<LinkPlayerState?>; fun attach(player: TvPlayerViewModel); fun detach(player: TvPlayerViewModel); fun control(message: Control) }

class PlayFromPhone(…) { suspend fun play(request: LinkPlayRequest, navController: NavigationActions) }
```

- [ ] **Step 1: Write the failing tests.**

| Test | Asserts |
|---|---|
| `plays_with_everything` | link, headers, MIME type, subtitles with their headers, the chosen subtitle and the position reach the player |
| `finds_the_show` | a source that is installed: `nowPlaying` has the show and the episode, so Up next and history work |
| `without_the_source` | plays, `nowPlaying` is null, no Up next |
| `a_slow_source_doesnt_hold_it_up` | no answer in 5 s: plays without Up next |
| `replaces_what_plays` | the old episode's position is saved, one player page is on the stack |
| `opens_over_any_page` | also over an open panel and the loading page; Back returns to the page before |
| `a_dead_link_says_so` | the player's error reaches the phone as `PlayFailed`; the TV shows its normal error |
| `state_once_a_second_and_on_change` | with a test clock: one state a second while playing, one at once after pause, none while nothing changes in pause, `null` after leaving the player |
| `every_control_works` | toggle, seek within 0 and the duration, subtitle on and off, volume, stop leaves the player |
| `incognito_leaves_no_trace` | `incognito = true`: no history, no Continue watching, no position |

- [ ] **Step 2: Run the TV tests.** Expected: FAIL to compile.
- [ ] **Step 3: Implement.** The phone's position is written under the episode's resume key before the player opens, because the player reads it from there. The state's cue is the player's current subtitle text. Volume is the TV's music volume; `AudioManager.isVolumeFixed` sets `canSetVolume`.
- [ ] **Step 4: Run the TV tests.** Expected: PASS.
- [ ] **Step 5: Commit.** `feat(tv): play and control episodes from the phone`

---

### Task 7: The TV in the phone's cast picker

**Files:**
- Create: `S/androidMain/cast/TvLinkPlayer.kt`
- Modify: `S/androidMain/cast/{CastDevicePicker,CastRemoteScreen,CastMiniBar,CastSessionService}.kt`, `S/androidMain/videoplayer/VideoViewModel.kt` (`castRequest`), phone `GenericAnime.kt`, `MainActivity.kt`
- Test: `S/androidHostTest/cast/{TvLinkPlayerTest,CastDevicePickerTest}.kt`

**Interfaces — Produces:** `class TvLinkPlayer(link: TvLink, server: CastMediaServer, …) : TvTarget`.

- [ ] **Step 1: Write the failing tests.**

| Test | Asserts |
|---|---|
| `sends_the_original_link` | the source's own link and headers, not the phone's address |
| `serves_a_download` | a `localFile` becomes an address of `CastMediaServer`, with its subtitles |
| `nothing_is_blocked` | a stream that Chromecast can't play (`CastCompat.Blocked`) is sent |
| `follows_the_tv` | `PlayerState` becomes the same `CastUiState`; between two of them the position moves on by itself while playing |
| `a_lost_tv` | "Disconnected from TV" once, the remote stays open and grey; after reconnecting it shows the TV's current state |
| `the_tv_stopped_by_itself` | someone presses Back on the TV: the remote closes |
| `tvs_come_first` | in the picker, open TVs above Chromecast devices, with "AnimeWorld TV" below the name |

- [ ] **Step 2: Run** `./gradlew :animeworld:shared:testAndroidHostTest`. Expected: FAIL to compile.
- [ ] **Step 3: Implement.** While something from the phone plays on the TV, `CastSessionService` runs as for Chromecast ("Casting to Living room") and the link is kept. The volume row hides without `canSetVolume`. `playOrCast` fills the item URL, episode URL and source from what it already has.
- [ ] **Step 4: Run the tests and build the phone app.** Expected: PASS.
- [ ] **Step 5: Commit.** `feat(anime): cast to a linked AnimeWorld TV`

---

### Task 8: Sending the setup

**Files:**
- Create: `S/commonMain/link/SetupOffer.kt`, `S/androidMain/link/{SetupSender,SetupSheet}.kt`, TV `setup/SetupReceiver.kt`
- Modify: `favoritesdatabase/…/HistoryDatabase.kt` (`HistoryDao` queries only), phone `LinkTvScreen.kt`
- Test: `S/androidHostTest/link/SetupSenderTest.kt`, TV `setup/SetupReceiverTest.kt`

**Interfaces — Produces:**

```kotlin
@Serializable data class SetupOffer(
    val backupKeys: Set<String>, val backupBytes: Long,
    val continueWatching: List<ContinueRow>, val repos: List<String>, val extensions: List<LinkExtension>, val sync: LinkSync?,
)
/** A `ContinueWatching` row without its database types. */
@Serializable data class ContinueRow(val itemUrl: String, val source: String, val title: String, val imageUrl: String, val episodeUrl: String,
                                     val episodeName: String, val positionMs: Long, val durationMs: Long, val time: Long)
@Serializable data class LinkExtension(val packageName: String, val name: String)
@Serializable data class LinkSync(val projectUrl: String, val anonKey: String, val pollIntervalMs: Long, …, val email: String, val password: String)

class SetupReceiver(…) {
    val state: StateFlow<SetupState?>                 // null: no setup has come in
    val fromPhone: StateFlow<Boolean>                 // data is still on its way
}
class SetupState(val steps: List<SetupStep>, val extensions: List<LinkExtension>, …)
```

The phone's sheet has four switches, all on, with counts:

| Switch | Sends |
|---|---|
| Extensions and repos | installed extensions, `customUrls`, `source_order.json`, `skipped_update_sources.json` |
| Favorites, lists and notes | `favorites.json`, `lists.json`, `notes.json`, `bookmarks.json`, `notifications.json` |
| Watch history and positions | `chapters_watched.json`, `recently_viewed.json`, `history.json`, `heat_map.json`, Continue watching |
| Your sync account | shown only when signed in; asks for the account password in the sheet |

`incognito_sources.json` goes with any of the first three. `settings`, `backupsettings.json`, `encrypted_backupsettings.json`, `activity.json` and the dictionary are never sent.

- [ ] **Step 1: Write the failing tests.**

| Test | Asserts |
|---|---|
| `only_what_was_chosen` | the backup has exactly the keys of the chosen switches |
| `a_big_backup_arrives_whole` | 5 MB in pieces of 64 KiB, equal at the other end; the phone never holds the whole file in memory |
| `everything_is_there_after` | favorites, lists with their titles, notes, watched episodes, Continue watching rows |
| `twice_makes_no_duplicates` | the same setup again: the same number of rows in every table, and one entry per repo |
| `newer_positions_win` | a Continue watching row on the TV that is newer than the phone's stays |
| `cut_off_halfway` | the connection ends before `SetupEnd`: nothing is restored, the temporary file is gone, the step says "The phone left. Try again from the phone." |
| `one_damaged_part` | one unreadable part is `Failed` with its name; the others are restored |
| `a_second_phone_waits` | gets `Busy` |
| `no_password_no_sync` | the sheet can't send the sync account with an empty password |

- [ ] **Step 2: Run the tests of both modules.** Expected: FAIL to compile.
- [ ] **Step 3: Implement.** Backups go through `Backup.createBackup` and `restoreBackup` with a file in the cache folder, deleted afterwards on both sides. If a restore isn't repeatable because of a shared processor, fix it in the receiver by checking first, not in the processor. Order: restore, Continue watching, repos (`addRepoLink`), then the steps of Task 9.
- [ ] **Step 4: Run the tests.** Expected: PASS.
- [ ] **Step 5: Commit.** `feat: send favorites, history and repos to the TV`

---

### Task 9: Extensions and the sync account

**Files:**
- Create: TV `setup/{InstallPlan,SyncSignIn}.kt`
- Modify: TV `setup/SetupReceiver.kt`, `GenericAnimeTv.kt`
- Test: TV `setup/{InstallPlanTest,SyncSignInTest}.kt`

**Interfaces — Produces:**

```kotlin
/** What to do for each extension the phone has. */
class InstallPlan(val installed: List<LinkExtension>, val automatic: List<KmpRemoteSources>, val confirm: List<KmpRemoteSources>, val missing: List<LinkExtension>)
fun installPlan(wanted: List<LinkExtension>, catalogs: Collection<CatalogUi>, installed: Set<String>): InstallPlan

class SyncSignIn(…) { suspend fun signIn(sync: LinkSync): String? }    // null, or what went wrong
```

- [ ] **Step 1: Write the failing tests.**

| Test | Asserts |
|---|---|
| `sorts_the_extensions` | installed, CloudStream (automatic), APK (confirm), in no repo (missing) |
| `waits_for_the_repos` | the plan is made when all repos have loaded or failed; a failed repo's extensions are missing, with the repo's name |
| `one_prompt_at_a_time` | the next APK starts after the last one was installed or refused |
| `goes_on_after_a_prompt` | the app was stopped and started again during a prompt: the list and its state are the same |
| `refused_is_not_failed` | an install that was refused says "Skipped" and can be tried again |
| `signs_in_after_the_restore` | order: restore, save credentials, sign in, first sync |
| `a_wrong_password_asks_again` | the phone gets `NeedsYou` with "Wrong email or password"; a new password continues without sending the backup again |
| `the_password_is_gone` | not in the credential store, any preference file or the logs; the TV's Credential Manager is never asked |
| `the_right_data_set` | `SupabaseAppId` is `animeworld` |

- [ ] **Step 2: Run the TV tests.** Expected: FAIL to compile.
- [ ] **Step 3: Implement.** Installing goes through the existing `ExtensionListViewModel`. `AuthManager.signInWithEmail` offers the password to Credential Manager, so the TV registers a `CredentialSignIn` that does nothing. The steps are held outside any screen, so a page that closes doesn't stop them.
- [ ] **Step 4: Run the TV tests.** Expected: PASS.
- [ ] **Step 5: Commit.** `feat(tv): install the phone's extensions and sign in to sync`

---

### Task 10: First run

**Files:**
- Create: TV `setup/{WelcomeScreen,SetupScreen}.kt`
- Modify: TV `shell/{TvRoot,TvNavGraph}.kt`, `link/PairScreen.kt`, `extensions/ExtensionsScreen.kt`, phone `LinkTvScreen.kt`
- Test: TV `setup/{WelcomeScreenTest,SetupScreenTest}.kt`, `shell/TvRootTest.kt`

**Flow.** Welcome, "Set up with phone", code, linked, the phone's sheet opens by itself, progress on the TV, the extensions that need OK, Home. Or Welcome, "Set up with remote", Extensions with "Add a repo link" and "Next", Home.

- [ ] **Step 1: Write the failing tests.**

| Test | Asserts |
|---|---|
| `starts_with_welcome` | `hasGoneThroughOnboarding` false: "AnimeWorld, on the big screen", focus on "Set up with phone" |
| `not_twice` | after either way ends, the next start is Home |
| `with_the_remote` | Extensions first, then Home, without typing |
| `with_the_phone` | the steps show their state; focus follows to the first extension that needs OK; "Done" goes Home |
| `missing_extensions_are_listed` | "Not in any repo" with their names |
| `back_doesnt_trap` | Back from the code goes to Welcome, Back from Welcome leaves the app, Back during the steps asks nothing and keeps them running |
| `a_cut_connection` | "The phone left. Try again from the phone." with "Show the code again" and "Go on without it" |
| `an_existing_user` | a TV with an installed source or a favorite never sees Welcome |
| `set_up_again_later` | "Set up this TV" on the phone opens the same steps over any page |

- [ ] **Step 2: Run the TV tests.** Expected: FAIL.
- [ ] **Step 3: Implement.** Texts are the mockup's. The setting is only written when a way ends.
- [ ] **Step 4: Run the TV tests.** Expected: PASS.
- [ ] **Step 5: Commit.** `feat(tv): set the TV up with a phone or the remote`

---

### Task 11: Typing from the phone

**Files:**
- Create: TV `link/LinkTyping.kt`, `S/androidMain/link/TypeOnTv.kt`
- Modify: TV `ui/TvTextPanel.kt`, `search/{SearchScreen,SearchKeyboard}.kt`, phone `MainActivity.kt`
- Test: TV `link/LinkTypingTest.kt`, `S/androidHostTest/link/TypeOnTvTest.kt`

**Interfaces — Produces:**

```kotlin
class LinkTyping { val field: StateFlow<TypingField?>; fun type(message: TypeText) }
/** While this has focus, a linked phone can fill it. */
@Composable fun Modifier.typedFromPhone(label: String, text: String, isPassword: Boolean = false, onText: (String) -> Unit, onDone: () -> Unit): Modifier
```

- [ ] **Step 1: Write the failing tests.**

| Test | Asserts |
|---|---|
| `every_field_offers_itself` | Search, repo link, list name, note: `field` has the right label while focused and is null after |
| `text_arrives` | each `TypeText` replaces the field's text; `done` presses the panel's button, or searches |
| `late_text_is_dropped` | a `TypeText` for a field that has closed changes nothing |
| `the_tv_says_so` | with a phone connected, a text panel shows "Or type on your phone" |
| `the_phone_offers_it` | an in-app banner "Living room is waiting for text" with "Type", once per field, and never over the player |
| `passwords_stay_hidden` | a password field is hidden on the phone and its text is never sent to the phone |

- [ ] **Step 2: Run the tests of both modules.** Expected: FAIL to compile.
- [ ] **Step 3: Implement.** The phone's sheet has one field with the TV's text in it, sends changes at most every 100 ms, and closes with the TV's field.
- [ ] **Step 4: Run the tests.** Expected: PASS.
- [ ] **Step 5: Commit.** `feat: type on the TV with the phone`

---

### Task 12: Open on phone

**Files:**
- Create: TV `ui/TvQrPanel.kt`
- Modify: TV `titles/TitlePanel.kt`, `details/` (action and note panel), `updates/` (errors page)
- Test: TV `ui/TvQrPanelTest.kt`

**Interfaces — Produces:**

```kotlin
class QrChoice(val label: String, val hint: String, val text: String)
/** One code, or a choice of codes above it. Done has the focus. */
@Composable fun TvQrPanel(visible: Boolean, title: String, choices: List<QrChoice>, onDismiss: () -> Unit)
fun cutForQr(text: String): String                    // at most 1,200 characters, ends with "…" if cut
```

- [ ] **Step 1: Write the failing tests.**

| Test | Asserts |
|---|---|
| `a_title_opens_in_the_app` | the first code is the phone's `QrCodeInfo` for that title, "Scan with AnimeWorld" |
| `or_its_website` | the second is its web address, "Scan with any camera"; left out when the source has none |
| `from_every_cover` | "Open on phone" in Details and in the hold menus |
| `the_error_report` | the errors page has "Send to phone" with the titles and their errors, cut on a whole line |
| `a_long_note_is_cut` | 5,000 characters become 1,200, never in the middle of an emoji |

- [ ] **Step 2: Run the TV tests.** Expected: FAIL to compile.
- [ ] **Step 3: Implement.** The code is 230 dp. Moving between the choices changes the code at once.
- [ ] **Step 4: Run the TV tests.** Expected: PASS.
- [ ] **Step 5: Commit.** `feat(tv): open titles, notes and errors on the phone`

---

### Task 13: One rule for incognito, and a limit for Continue watching

**Files:**
- Modify: `kmpuiviews/…/repository/FavoritesRepository.kt` (one read-only flow), `S/commonMain/ContinueWatchingLog.kt`, `favoritesdatabase/…/HistoryDatabase.kt` (`HistoryDao` query only), TV `home/HomeViewModel.kt`, `library/` (History)
- Test: `S/jvmTest/ContinueWatchingLogTest.kt`, TV `home/HomeViewModelTest.kt`, `library/` History test

**Interfaces — Produces:** `fun FavoritesRepository.incognitoNames(): Flow<Set<String>>`: the marked source names, package names and title URLs.

- [ ] **Step 1: Write the failing tests.**

| Test | Asserts |
|---|---|
| `hidden_when_marked_later` | a title in Continue watching and History disappears when its title or its source becomes incognito, and is back when it isn't |
| `keeps_fifty` | the 51st show removes the oldest row |
| `the_phone_still_writes_as_before` | the log's existing tests pass unchanged |

- [ ] **Step 2: Run the tests.** Expected: FAIL.
- [ ] **Step 3: Implement.** History on the phone isn't changed.
- [ ] **Step 4: Run the tests.** Expected: PASS.
- [ ] **Step 5: Commit.** `feat(tv): hide incognito titles that were watched before`

---

### Task 14: Check the whole

- [ ] **Step 1: Run everything.** `./gradlew jvmTest testAndroidHostTest :animeworldtv:testNoFirebaseDebugUnitTest --continue`, the debug builds of all apps, `:mangaworld:desktop:compileKotlinJvm`, and `CI=true ./gradlew ciModuleGraph --check`. Expected: all pass. If the module graph changed, commit it.
- [ ] **Step 2: Build the TV app's release** (`:animeworldtv:assembleNoFirebaseRelease`) and open the server once in it. It isn't shrunk until plan 5. Expected: the log shows the port.
- [ ] **Step 3: Ask the user** for a session with the TV emulator and a phone. The emulator's network hides it from the phone, so forward the port with `adb -s <serial> forward`, or use a real TV.
- [ ] **Step 4: With their OK, check by hand:** link, first run with the phone, one Aniyomi and one CloudStream extension, playing with Up next, a downloaded episode, the remote and mini bar, leaving Wi-Fi and coming back, typing in Search, "Open on phone", removing the phone. Then a Chromecast, if there is one, to see that nothing changed. Use only test titles.
- [ ] **Step 5: Changelog.** Under Unreleased: set up AnimeWorld TV from the phone, play and control episodes there, and type on it.
- [ ] **Step 6: Commit.** `docs: add the TV phone link to the changelog`
