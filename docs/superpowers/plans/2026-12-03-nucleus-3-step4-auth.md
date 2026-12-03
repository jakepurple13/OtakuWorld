# Nucleus 3 Step 4: Authentication Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Desktop lock prompts use Nucleus `authentication`, fail closed everywhere, and the per-item lock toggle shows on desktop only where a prompt can work.

**Architecture:** `BiometricPrompting` jvm actual calls an injectable `DesktopAuthenticator` wrapper over `Authenticator`. `PlatformRepository.jvm.hasBiometric()` reads a cached availability computed at startup. Polkit actions declared per app in Gradle.

**Tech Stack:** `dev.nucleusframework:nucleus.authentication:3.0.1`, Nucleus Gradle plugin polkit DSL, coroutines.

**Spec:** `docs/superpowers/specs/2026-12-03-nucleus-3-design.md` (Step 4). Requires Steps 1-3 merged.

## Global Constraints

- Policy `AuthenticationPolicy.DeviceOwner`.
- Fail closed: any exception, `Unsupported`, `Unavailable`, missing Linux action → `onAuthenticationFailed`. Never succeed without a prompt.
- Callbacks delivered on `Dispatchers.Main`.
- `hasBiometric()` false on Linux AppImage/Flatpak (detect `APPIMAGE` or `FLATPAK_ID` env, or Nucleus `ExecutableRuntime` format check if it exposes one).
- Linux action ids: `com.programmersbox.mangaworld.unlock`, `com.programmersbox.animeworld.unlock`, `com.programmersbox.novelworld.unlock` (from each app's `bundleID`).
- Remove `ksafe-biometrics` from `gradle/desktop.versions.toml` and `kmpuiviews/build.gradle.kts`.
- Device checks only on a test list the agent creates; never user data.

## Review Focus

1. Prompt cancelled by closing the window mid-prompt (coroutine cancelled): item stays locked, no callback after dispose. → Task 1 test.
2. Two lock prompts requested at once (double click): second waits or fails; never both succeed silently. → Task 1 test.
3. `availability()` throws or hangs at startup: `hasBiometric()` false, startup not blocked (timeout 2 s). → Task 2 test.
4. Windows Hello disabled by policy (`DisabledByPolicy`) → denied + toggle hidden. → Task 1/2 tests (same mapping).
5. Item already locked on an AppImage build: still locked, unlock fails closed (accepted, documented). → Task 2 test.

---

### Task 1: `DesktopAuthenticator` and `BiometricPrompting` actual

**Files:**
- Create: `kmpuiviews/src/jvmMain/kotlin/com/programmersbox/kmpuiviews/utils/DesktopAuthenticator.kt`
- Modify: `kmpuiviews/src/jvmMain/kotlin/com/programmersbox/kmpuiviews/utils/BiometricUtils.jvm.kt`, `kmpuiviews/build.gradle.kts`, `gradle/desktop.versions.toml`, `di/AppModule.jvm.kt`
- Test: `kmpuiviews/src/jvmTest/kotlin/com/programmersbox/kmpuiviews/utils/BiometricPromptingTest.kt`

**Interfaces:**
- Produces:
  ```kotlin
  class DesktopAuthenticator(
      val linuxActionId: String,
      private val auth: suspend (AuthenticationPrompt) -> Unit = { Authenticator.authenticate(it) },
      private val available: suspend () -> Boolean = { Authenticator.availability().isAvailable },
  ) {
      /** true only on a real successful prompt. */
      suspend fun authenticate(title: String, reason: String, cancelLabel: String): Boolean
      suspend fun isAvailable(): Boolean
  }
  actual class BiometricPrompting(private val authenticator: DesktopAuthenticator, private val scope: CoroutineScope)
  ```
  `rememberBiometricPrompting()` builds it with `koinInject<DesktopAuthenticator>()` and `rememberCoroutineScope()`. Koin: `single { DesktopAuthenticator(linuxActionId = "${appConfig bundle id}.unlock") }` — pass the id from each app's `desktopSetup` (add a `linuxAuthActionId: String` param).
- Removes: `KSafeBiometrics` usage.

- [ ] **Step 1: Write failing tests** (fake `auth`)
  - `success calls onAuthenticationSucceeded on Main`
  - `AuthenticationException UserCanceled calls onAuthenticationFailed`
  - `Unsupported or Unavailable fails closed`
  - `any other exception fails closed`
  - `cancelled scope delivers no callback` (Review Focus 1)
  - `two concurrent prompts: only one auth call in flight` – second request while first suspended → second fails closed without calling `auth` (Review Focus 2)
- [ ] **Step 2:** Run `./gradlew :kmpuiviews:jvmTest --tests "*BiometricPromptingTest"` → FAIL.
- [ ] **Step 3:** Implement. Prompt: `AuthenticationPrompt(reason = "$title\n$subtitle", title = title, cancelLabel = negativeButtonText, linuxActionId = linuxActionId)`. Use `LocalNucleusWindow.current.authenticate(...)` path when composed in a window (parent on Windows) by passing it into `auth`.
- [ ] **Step 4:** Remove ksafe dependency and catalog entry.
- [ ] **Step 5:** Run → PASS.
- [ ] **Step 6:** Commit `feat(desktop-auth): Nucleus authentication, fail closed`.

### Task 2: `hasBiometric()` on desktop + polkit actions

**Files:**
- Modify: `kmpuiviews/src/jvmMain/.../repository/PlatformRepository.jvm.kt`, its Koin binding, three `desktop/build.gradle.kts` (`nativeDistributions { linux { polkitActions { action("<id>") { message = "Authentication is required to unlock a locked list in <App>" } } } }`), `docs/` desktop security page (AppImage/Flatpak note)
- Test: `kmpuiviews/src/jvmTest/.../repository/PlatformRepositoryTest.kt` (replace `hasBiometric is false on jvm`)

**Interfaces:**
- Consumes: `DesktopAuthenticator.isAvailable()`.
- Produces: `actual class PlatformRepository(private val availability: StateFlow<Boolean>)`; `hasBiometric() = availability.value`; startup job `refreshAvailability()` with 2 s timeout, false on timeout/exception, forced false when `env["APPIMAGE"] != null || env["FLATPAK_ID"] != null` on Linux.

- [ ] **Step 1: Write failing tests**
  - `hasBiometric true when available`
  - `hasBiometric false when availability throws` and `…times out after 2s` (virtual time) (Review Focus 3)
  - `hasBiometric false on Linux AppImage even if available` (inject os + env) (Review Focus 5)
- [ ] **Step 2:** Run → FAIL.
- [ ] **Step 3:** Implement; inject os/env readers for tests.
- [ ] **Step 4:** Run `./gradlew :kmpuiviews:jvmTest --tests "*PlatformRepositoryTest" --tests "*BiometricPromptingTest"` → PASS; `./gradlew :mangaworld:desktop:packageDeb` builds (policy file present in package if plugin task exists on macOS host; else note CI-only).
- [ ] **Step 5:** macOS hand-check on an agent-created test list: lock toggle visible in OptionsSheet, Touch ID/password unlocks, cancel stays locked. Commit `feat(desktop-auth): show lock toggle where a prompt works, polkit actions`; PR noting Windows/Linux unverified.
