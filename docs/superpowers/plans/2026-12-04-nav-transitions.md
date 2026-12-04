# Navigation Transitions Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Give each group of screens its own Navigation3 transition: pager slide for top-level tabs, cover dive into Details, title hand-off into settings sub-pages, sheet rise for full-screen flows, container transform for list-to-item, slide up for utility screens.

**Architecture:** Entries declare a motion *kind* as plain metadata (`navMotion(NavMotionKind.X)`), not their own `transitionSpec`. Nav3's global `transitionSpec` / `popTransitionSpec` / `predictivePopTransitionSpec` call one pure function, `selectMotion(...)`, which picks the pager slide whenever the change switched tabs and otherwise uses the entering (push) or leaving (pop) scene's kind. Tab switches cannot be read from the back stack (switching tabs is neither a push nor a pop, and the scene on top may be Details), so `TopLevelBackStack` records each `topLevelKey` change as a `TabSwitch`.

**Tech Stack:** Kotlin Multiplatform, Compose Multiplatform, AndroidX Navigation3 1.2 (`NavDisplay`, `Scene.metadata` = last entry's metadata), material3-adaptive-navigation3 1.3, Koin navigation3 DSL.

**Spec:** Mockup https://claude.ai/artifact/XgsTwtk1fJZmLiX2uP2G8g (the "Suggested" option per group, except tabs) plus the decisions under Global Constraints, agreed in chat 2026-12-04.

## Global Constraints

- Tabs: **pager slide**. Full-width push, direction from tab order: Android Recent = 0, any middle-slot screen = 1, Settings = 2; `OnboardingScreen` is not a tab.
- Switching between two screens with the same rank (two middle-slot screens, e.g. Favorites → All): slide **from the right** (direction +1).
- Axis: horizontal with the bottom bar (`NavigationBarType.Bottom`), **vertical** with the nav rail (`NavigationBarType.Rail`) and the desktop Home sidebar.
- Back across tabs (leaving a tab root with Back, including predictive back) plays the pager slide in the reverse direction.
- Wide layouts: when an entry opens inside a list-detail pane, keep the adaptive scaffold's own pane animation. No `paneAnimation` metadata.
- **Excluded:** `GlobalSearchScreen`, `SourceSearchScreen` (they animate themselves), `ScanQrCodeScreen` (already a `dialogEntry`), reader/player entries (`ChapterOpenMotion` metadata stays as is).
- Every screen without a kind keeps today's shared axis X (`Nav3View.kt:134-146`), unchanged.
- Groups → kind:
  - CoverDive: `DetailsScreen.Details`
  - SheetRise: `BackupWizard`, `RestoreWizard`, `OnboardingScreen`, `ImportListScreen`, `ImportFullListScreen`, `DownloadInstallScreen`
  - ContainerTransform: `NotesScreen.Detail`, `DictionaryScreen.Detail`, `CustomListScreen.CustomListItem`, `ExtensionListScreen.Catalog`
  - SlideUp: `WebViewScreen`, `UrlOpener`, `DebugScreen.NavMap`, `ExceptionScreen`, `TipsScreen`, `IncognitoScreen`, `PrereleaseScreen`
  - Title hand-off: settings sub-pages keep shared axis X (no kind). Only the row label → page title shared bounds is added.
- Durations/easing from the mockup: pager uses `motion.defaultSpatialSpec()`; cover dive list `scaleOut` to 0.94 and `fadeOut(targetAlpha = 0.5f)`, details `fadeIn(tween(160, delayMillis = 40))`, sections stagger 40 ms apart starting at 130 ms; sheet rise `tween(500, EmphasizedDecelerate)`, background `scaleOut` to 0.93 with `fadeOut(targetAlpha = 0.55f)`; slide up `tween(450, EmphasizedDecelerate)`, background `fadeOut(targetAlpha = 0.6f)`; container transform fallback `fadeIn(tween(220, delayMillis = 60))`.
- Test command: `./gradlew :kmpuiviews:jvmTest --tests "<class>"`. Android compile: `./gradlew :mangaworld:assembleNoFirebaseDebug`. Desktop: `./gradlew :mangaworld:desktop:run`.

## Review Focus

1. Switching to a tab whose own stack has Details (or WebView) on top must play the pager, not cover dive or slide up. Covered by the `selectMotion` "tab switch wins" test in Task 2.
2. Predictive back from a tab root (e.g. Settings with nothing pushed) must preview the reverse pager before the stack changes. Covered by the `peekBackTabSwitch` tests in Task 1.
3. Settings title shared bounds on a two-pane layout: the list row and the page title are on screen together, so the key must be null there or Compose reports duplicate visible keys. Covered by Task 5's `settingsTitleKey` returning null for Expanded width.
4. A container-transform entry opened without its source row on screen (deep link, quick action, desktop "page unavailable") must still appear, by fading in, not pop in or stay invisible. Covered by the fallback `fadeIn` in Task 3 and the hand check in Task 7.
5. A non-pager change straight after a tab switch must not replay the pager: `add()` and same-tab pops reset `lastTabSwitch`. Covered by Task 1's "push clears the switch" test.

---

### Task 1: Record tab switches in `TopLevelBackStack`

**Files:**
- Modify: `kmpuiviews/src/commonMain/kotlin/com/programmersbox/kmpuiviews/presentation/navactions/Navigation3Actions.kt` (class `TopLevelBackStack`, ~line 307 onward)
- Test: `kmpuiviews/src/jvmTest/kotlin/com/programmersbox/kmpuiviews/presentation/navactions/TabSwitchTrackingTest.kt`

**Interfaces:**
- Produces: `data class TabSwitch(val from: NavKey, val to: NavKey)` (same file, top level); on `TopLevelBackStack`: `var lastTabSwitch: TabSwitch?` (public get, private set, plain var: not snapshot state) and `fun peekBackTabSwitch(): TabSwitch?`.

- [ ] **Step 1: Write the failing tests** (style of `Navigation3ActionsTest`, using `Navigation3Actions()` and `actions.navBackStack`)

```kotlin
@Test fun `switching tabs records from and to`() {
    val a = Navigation3Actions(); a.settings()
    assertEquals(TabSwitch(Screen.RecentScreen, Screen.Settings), a.navBackStack.lastTabSwitch)
}
@Test fun `push clears the switch`() {
    val a = Navigation3Actions(); a.settings(); a.appearance()
    assertNull(a.navBackStack.lastTabSwitch)
}
@Test fun `same tab again is not a switch`() {
    val a = Navigation3Actions(); a.settings(); a.settings()
    assertNull(a.navBackStack.lastTabSwitch)
}
@Test fun `back out of a tab root records the switch`() {
    val a = Navigation3Actions(); a.homeScreenNavigate(Screen.FavoriteScreen); a.popBackStack()
    assertEquals(TabSwitch(Screen.FavoriteScreen, Screen.RecentScreen), a.navBackStack.lastTabSwitch)
}
@Test fun `back inside a tab is not a switch`() {
    val a = Navigation3Actions(); a.settings(); a.appearance(); a.popBackStack()
    assertNull(a.navBackStack.lastTabSwitch)
}
@Test fun `peek back from a tab root predicts the switch`() {
    val a = Navigation3Actions(); a.settings()
    assertEquals(TabSwitch(Screen.Settings, Screen.RecentScreen), a.navBackStack.peekBackTabSwitch())
}
@Test fun `peek back with a pushed page predicts none`() {
    val a = Navigation3Actions(); a.settings(); a.appearance()
    assertNull(a.navBackStack.peekBackTabSwitch())
}
@Test fun `peek back on the root predicts none`() {
    assertNull(Navigation3Actions().navBackStack.peekBackTabSwitch())
}
@Test fun `popTo across tabs records the switch`() {
    val a = Navigation3Actions(); a.settings(); a.popBackStack(Screen.RecentScreen, false)
    assertEquals(TabSwitch(Screen.Settings, Screen.RecentScreen), a.navBackStack.lastTabSwitch)
}
```

- [ ] **Step 2: Run and confirm they fail**

Run: `./gradlew :kmpuiviews:jvmTest --tests "com.programmersbox.kmpuiviews.presentation.navactions.TabSwitchTrackingTest"`
Expected: compile failure, `TabSwitch` unresolved.

- [ ] **Step 3: Implement**

In every mutator, capture `val before = topLevelKey` first. Before `updateBackStack()`, set `lastTabSwitch = if (before != topLevelKey) TabSwitch(before, topLevelKey) else null`. This covers `addTopLevel`, `removeLast`, `popTo`, `replaceStack` and `removeTopLevel`. `add()` sets it to null. `peekBackTabSwitch()` returns `TabSwitch(topLevelKey, <the key before it in topLevelStacks.keys>)` only when the current top-level stack has exactly one entry and `topLevelKey != startKey`. Otherwise it returns null.

- [ ] **Step 4: Run the tests plus the existing nav tests**

Run: `./gradlew :kmpuiviews:jvmTest --tests "com.programmersbox.kmpuiviews.presentation.navactions.*" --tests "com.programmersbox.kmpuiviews.tabs.*"`
Expected: all PASS.

- [ ] **Step 5: Commit** `feat(nav): record top-level tab switches on the back stack`

---

### Task 2: Motion selection core

**Files:**
- Create: `kmpuiviews/src/commonMain/kotlin/com/programmersbox/kmpuiviews/presentation/navigation/NavMotion.kt`
- Test: `kmpuiviews/src/jvmTest/kotlin/com/programmersbox/kmpuiviews/presentation/navigation/NavMotionTest.kt`

**Interfaces:**
- Consumes: `TabSwitch` (Task 1).
- Produces:
  - `enum class NavMotionKind { CoverDive, SheetRise, ContainerTransform, SlideUp }`
  - `fun navMotion(kind: NavMotionKind): Map<String, Any>`: key `"otaku.navMotion"`
  - `fun Scene<*>.navMotionKind(): NavMotionKind?`
  - `enum class TabAxis { Horizontal, Vertical }`
  - `class TabMotion(val axis: TabAxis, val order: (NavKey) -> Int?)`
  - `val LocalTabMotion: ProvidableCompositionLocal<TabMotion?>` (`staticCompositionLocalOf { null }`)
  - `val AndroidTabOrder: (NavKey) -> Int?`: Recent 0, Settings 2, OnboardingScreen null, any other key 1
  - `fun tabDirection(switch: TabSwitch?, order: ((NavKey) -> Int?)?): Int?`: +1 / -1. Equal ranks give +1. Null when the switch, the order or either rank is null.
  - `sealed interface NavMotion { data class Pager(val direction: Int) : NavMotion; data class Of(val kind: NavMotionKind) : NavMotion; data object Default : NavMotion }`
  - `fun selectMotion(tabDirection: Int?, isPop: Boolean, entering: NavMotionKind?, leaving: NavMotionKind?): NavMotion`: Pager if `tabDirection != null`, else `Of(if (isPop) leaving else entering)` when that kind is non-null, else `Default`

- [ ] **Step 1: Write the failing tests**

```kotlin
@Test fun recentToSettingsGoesForward() = assertEquals(1, tabDirection(TabSwitch(Screen.RecentScreen, Screen.Settings), AndroidTabOrder))
@Test fun settingsToRecentGoesBack() = assertEquals(-1, tabDirection(TabSwitch(Screen.Settings, Screen.RecentScreen), AndroidTabOrder))
@Test fun middleToMiddleSlidesFromRight() = assertEquals(1, tabDirection(TabSwitch(Screen.FavoriteScreen, Screen.AllScreen), AndroidTabOrder))
@Test fun onboardingIsNotATab() = assertNull(tabDirection(TabSwitch(Screen.OnboardingScreen, Screen.RecentScreen), AndroidTabOrder))
@Test fun noOrderNoPager() = assertNull(tabDirection(TabSwitch(Screen.RecentScreen, Screen.Settings), null))
@Test fun tabSwitchWinsOverKind() = assertEquals(NavMotion.Pager(1), selectMotion(1, isPop = false, entering = NavMotionKind.CoverDive, leaving = null))
@Test fun pushUsesEnteringKind() = assertEquals(NavMotion.Of(NavMotionKind.SheetRise), selectMotion(null, false, NavMotionKind.SheetRise, NavMotionKind.SlideUp))
@Test fun popUsesLeavingKind() = assertEquals(NavMotion.Of(NavMotionKind.SlideUp), selectMotion(null, true, NavMotionKind.SheetRise, NavMotionKind.SlideUp))
@Test fun noKindIsDefault() = assertEquals(NavMotion.Default, selectMotion(null, false, null, null))
```

- [ ] **Step 2: Run and confirm they fail**: `./gradlew :kmpuiviews:jvmTest --tests "com.programmersbox.kmpuiviews.presentation.navigation.NavMotionTest"`. Expect unresolved references.
- [ ] **Step 3: Implement the interfaces above in `NavMotion.kt`.** No Compose animation code here.
- [ ] **Step 4: Rerun.** Expect PASS.
- [ ] **Step 5: Commit** `feat(nav): motion kinds and selection for navigation transitions`

---

### Task 3: Wire the transitions into `Nav3` and provide tab motion

**Files:**
- Create: `kmpuiviews/src/commonMain/kotlin/com/programmersbox/kmpuiviews/presentation/navigation/NavTransitions.kt`
- Modify: `kmpuiviews/src/commonMain/kotlin/com/programmersbox/kmpuiviews/presentation/navigation/Nav3View.kt:132-146`
- Modify: `kmpuiviews/src/commonMain/kotlin/com/programmersbox/kmpuiviews/presentation/HomeNav.kt` (around the `Nav3(` call at ~line 263, where `navType` is in scope)
- Modify: `kmpuiviews/src/jvmMain/kotlin/com/programmersbox/kmpuiviews/tabs/HomeTab.kt:91-99` (around `TabContent`)

**Interfaces:**
- Consumes: everything Task 2 produces, `TopLevelBackStack.lastTabSwitch` / `peekBackTabSwitch()`.
- Produces: `fun NavMotion.contentTransform(motion: MotionScheme, axis: TabAxis, pop: Boolean): ContentTransform` and `fun NavMotion.predictiveTransform(motion: MotionScheme, axis: TabAxis): ContentTransform` in `NavTransitions.kt`. `Default` returns today's three specs verbatim, moved from `Nav3View.kt`. Also `@Composable fun Modifier.staggerIn(index: Int): Modifier`. It applies `animateEnterExit(enter = slideInVertically(tween(260, delayMillis = 130 + index * 40, easing = EmphasizedDecelerate)) { it / 4 } + fadeIn(tween(260, delayMillis = 130 + index * 40)), exit = ExitTransition.None)` via `LocalNavigationAnimatedScope`, and is a no-op when that local is null.

Transforms per motion (push; pop mirrors; predictive = pop):
- `Pager(d)`: horizontal `slideInHorizontally { it * d } togetherWith slideOutHorizontally { -it * d }`, vertical uses `slideInVertically`/`slideOutVertically`, all with `motion.defaultSpatialSpec()`. `pop` is ignored: `d` already comes from tab ranks, so mirroring again would flip it.
- `CoverDive`: `fadeIn(tween(160, delayMillis = 40)) togetherWith (scaleOut(motion.defaultSpatialSpec(), targetScale = 0.94f) + fadeOut(targetAlpha = 0.5f))`. Pop: `(scaleIn(initialScale = 0.94f) + fadeIn(initialAlpha = 0.5f)) togetherWith fadeOut(tween(200))`.
- `SheetRise`: `slideInVertically(tween(500, easing = EmphasizedDecelerate)) { it } togetherWith (scaleOut(tween(500), targetScale = 0.93f) + fadeOut(targetAlpha = 0.55f))`. Pop: `(scaleIn(initialScale = 0.93f) + fadeIn(initialAlpha = 0.55f)) togetherWith slideOutVertically(tween(350, easing = EmphasizedAccelerate)) { it }`.
- `ContainerTransform`: `fadeIn(tween(220, delayMillis = 60)) togetherWith ExitTransition.KeepUntilTransitionsFinished`. Pop: `EnterTransition.None togetherWith fadeOut(tween(220))`. The shared bounds carry the motion.
- `SlideUp`: `slideInVertically(tween(450, easing = EmphasizedDecelerate)) { it } togetherWith fadeOut(targetAlpha = 0.6f)`. Pop: `fadeIn(initialAlpha = 0.6f) togetherWith slideOutVertically(tween(300, easing = EmphasizedAccelerate)) { it }`.
- For every non-Default motion, push sets nothing extra. `NavDisplay` already raises the z-index on push and lowers it on pop.

- [ ] **Step 1: Write `NavTransitions.kt`** with the two functions and `staggerIn` above. Reuse `ChapterOpenMotion.Emphasized` for EmphasizedEasing. Add `EmphasizedDecelerate = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)` and `EmphasizedAccelerate = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)` as private vals there.
- [ ] **Step 2: Replace the three spec lambdas in `Nav3View.kt`.** Read `val tabMotion = LocalTabMotion.current` in composition. Each lambda calls `selectMotion(...)`:
  - push: `tabDirection(stack.lastTabSwitch, tabMotion?.order)`, `isPop = false`, `entering = targetState.navMotionKind()`, `leaving = initialState.navMotionKind()`
  - pop: same with `isPop = true`
  - predictive: `tabDirection(stack.peekBackTabSwitch(), ...)` with `isPop = true`

  Here `stack = navigation3Actions.navBackStack`. Then call `.contentTransform(...)` or `.predictiveTransform(...)` with `tabMotion?.axis ?: TabAxis.Horizontal`.
- [ ] **Step 3: Provide tab motion.**
  - `HomeNav.kt`: wrap the `Nav3(` call with `CompositionLocalProvider(LocalTabMotion provides remember(navType) { TabMotion(if (navType == NavigationBarType.Rail) TabAxis.Vertical else TabAxis.Horizontal, AndroidTabOrder) })`.
  - `HomeTab.kt`: wrap `TabContent(...)` with `LocalTabMotion provides TabMotion(TabAxis.Vertical) { k -> homeItems.indexOfFirst { it.key == k }.takeIf { it >= 0 } }`, remembered on `homeItems`.
- [ ] **Step 4: Compile both targets.** Run `./gradlew :kmpuiviews:jvmTest :mangaworld:assembleNoFirebaseDebug`. Expect BUILD SUCCESSFUL with existing tests green.
- [ ] **Step 5: Hand check tabs on the emulator** (5× animator scale + `screenrecord`, per the motion-testing notes):
  - Recent → Settings slides in from the right. Settings → Recent slides in from the left.
  - The middle tab sits between them.
  - Two middle screens switch from the right.
  - Predictive back from Settings peeks Recent from the left.
  - Open Details on Recent, switch to Settings, then switch back. Both switches must be pager slides.
  - Every other push still uses shared axis X.
- [ ] **Step 6: Commit** `feat(nav): pager slide between top-level tabs`

---

### Task 4: Cover dive into Details

**Files:**
- Modify: `kmpuiviews/src/commonMain/kotlin/com/programmersbox/kmpuiviews/presentation/navigation/Nav3Graph.kt:110-120`
- Modify: `kmpuiviews/src/commonMain/kotlin/com/programmersbox/kmpuiviews/presentation/details/DetailsPortrait.kt`, `DetailsLandscape.kt`

**Interfaces:**
- Consumes: `navMotion(NavMotionKind.CoverDive)`, `Modifier.staggerIn(index)`.

- [ ] **Step 1:** Replace the Details entry's three `NavDisplay.*TransitionSpec` metadata with `metadata = navMotion(NavMotionKind.CoverDive)`. Keep the comment's intent: the shared cover carries the motion.
- [ ] **Step 2:** In Portrait and Landscape, apply `Modifier.staggerIn(i)` to the first top-level blocks below the header. In order: action buttons, description/TL;DR, chapter-list heading, then the first 3 chapter rows (index 0–5). Never apply it to the cover, the title, or anything already carrying `customSharedElement`.
- [ ] **Step 3:** Run `./gradlew :mangaworld:assembleNoFirebaseDebug`, then hand check on the emulator:
  - Opening from Recent, Favorites and History: the cover flies, the list shrinks and dims, the sections rise in turn.
  - Back reverses the motion.
  - Predictive back previews it.
  - Desktop opening into a tab still works.
- [ ] **Step 4: Commit** `feat(details): cover dive transition with staggered sections`

---

### Task 5: Settings title hand-off

**Files:**
- Modify: `kmpuiviews/src/commonMain/kotlin/com/programmersbox/kmpuiviews/presentation/settings/SettingsScaffold.kt:25-50`
- Modify: `kmpuiviews/src/commonMain/kotlin/com/programmersbox/kmpuiviews/presentation/settings/SettingScreen.kt` (the `segmentedListItem` rows that open `Screen.Settings.*`, ~lines 150-205)
- Modify: each matching sub-screen's `SettingsScaffold(` call (`settings/appearance/AppearanceScreen.kt` etc.: Library, Discover, Sources, Integrations, Ai, Translation, Appearance, Behavior, Layout, ContentReading, PrivacySecurity, Data, About, Diagnostics, Developer, as present)
- Test: `kmpuiviews/src/jvmTest/kotlin/com/programmersbox/kmpuiviews/presentation/settings/SettingsTitleKeyTest.kt`

**Interfaces:**
- Produces: `fun settingsTitleKey(screen: Screen, widthSizeClass: WindowWidthSizeClass): OtakuSharedElement?` in `SettingsScaffold.kt`. It returns `OtakuTitleElement(SharedItemKey(url = screen.route, source = "settings"))`, or null when `widthSizeClass == WindowWidthSizeClass.Expanded` (two panes on screen).
- `SettingsScaffold` gains `titleKey: OtakuSharedElement? = null`, applied as `Modifier.customSharedElement(titleKey)` on the default `TopAppBar` title `Text`.

- [ ] **Step 1: Failing tests:** `compactGivesKey` (non-null, `item.url == Screen.Settings.Appearance.route`), `expandedGivesNull`.
- [ ] **Step 2: Run and see them fail.** `./gradlew :kmpuiviews:jvmTest --tests "*SettingsTitleKeyTest"`
- [ ] **Step 3:** Implement `settingsTitleKey`. Add `Modifier.customSharedElement(settingsTitleKey(<screen>, LocalWindowSizeClass.current.widthSizeClass))` to each row's `Text`, and pass the same key as `titleKey` in each sub-screen.
- [ ] **Step 4:** Tests pass. Then hand check on a phone: the row label grows into the page title over today's shared axis X, and Back reverses it. On a tablet in two-pane, no duplicate-key warning appears in logcat and the panes animate as before.
- [ ] **Step 5: Commit** `feat(settings): hand the row label off to the sub-page title`

---

### Task 6: Sheet rise and slide up kinds

**Files:**
- Modify: `kmpuiviews/src/commonMain/kotlin/com/programmersbox/kmpuiviews/presentation/navigation/Nav3Graph.kt` (entries listed in Global Constraints for SheetRise and SlideUp; `detailEntry` / `twoPaneEntry` helpers at the end of the file)

**Interfaces:**
- Consumes: `navMotion(kind)`.
- Change `detailEntry` and `twoPaneEntry` to take `extraMetadata: Map<String, Any> = emptyMap()` and pass `ListDetailSceneStrategy.detailPane() + extraMetadata` (and `extraPane()` respectively).

- [ ] **Step 1:** Add `metadata = navMotion(NavMotionKind.SheetRise)` to `OnboardingScreen`, `ImportListScreen`, `ImportFullListScreen` and `DownloadInstallScreen`, and `extraMetadata = navMotion(NavMotionKind.SheetRise)` to `BackupWizard` and `RestoreWizard`.
- [ ] **Step 2:** Add `navMotion(NavMotionKind.SlideUp)` to `WebViewScreen`, `UrlOpener`, `DebugScreen.NavMap`, `TipsScreen`, `IncognitoScreen` and `PrereleaseScreen`, and through `twoPaneEntry` to `ExceptionScreen`.
- [ ] **Step 3:** Run `./gradlew :mangaworld:assembleNoFirebaseDebug`, then hand check on a phone:
  - Data → Back up now: the wizard rises and the app scales back. Close drops it down. Predictive back drags it down.
  - About → source code link: the web view slides up and Back slides it down.
  - Tablet two-pane: the wizard still opens in the pane with the default pane animation.
- [ ] **Step 4: Commit** `feat(nav): sheet rise for flows, slide up for utility screens`

---

### Task 7: Container transform for list-to-item

**Files:**
- Modify: `Nav3Graph.kt` (entries `NotesScreen.Detail`, `DictionaryScreen.Detail`, `CustomListScreen.CustomListItem`, `ExtensionListScreen.Catalog`)
- Modify: `presentation/dictionary/DictionaryListScreen.kt` (~line 158 row), `presentation/dictionary/DictionaryDetailScreen.kt` (root container)
- Modify: `presentation/settings/lists/OtakuListView.kt` (list card), `OtakuCustomListScreenStandAlone`'s root
- Modify: `presentation/settings/extensions/BrowsePane.kt:98` ("See all" catalog header), `ExtensionListScreen.kt:132` source, `ExtensionCatalogScreen.kt` root

**Interfaces:**
- Consumes: `navMotion(NavMotionKind.ContainerTransform)`, existing `customSharedElement` + `OtakuContainerElement`.
- Produces keys, same pattern as `noteSharedKey` (`NoteDetailScreen.kt:34`): `dictionarySharedKey(id: Long)`, `customListSharedKey(uuid: String)`, `catalogSharedKey(name: String)`, each `OtakuContainerElement(SharedItemKey(url = <id>, source = "<dictionary|customList|catalog>"))`, declared next to its detail screen.

- [ ] **Step 1:** Add the kind to the four entries. Use `extraMetadata` for the `detailEntry` ones. `CustomListItem` uses an inline `ListDetailSceneStrategy.detailPane() + navMotion(...)`.
- [ ] **Step 2:** Add `customSharedElement(<key>)` to each source row/card and to each destination root, mirroring `NotesScreen.kt:96` / `NoteDetailScreen.kt:93`.
- [ ] **Step 3:** Run `./gradlew :mangaworld:assembleNoFirebaseDebug`, then hand check on a phone:
  - Each of the four opens grows from its row and Back shrinks it back.
  - Notes behaves as before or better.
  - Opening a dictionary detail with no row on screen (from the reader's dictionary lookup, if present) fades in.
  - Tablet two-pane is unchanged.
- [ ] **Step 4: Commit** `feat(nav): container transform from list rows into their pages`

---

### Task 8: Whole-app verification and PR

- [ ] **Step 1:** Run `./gradlew :kmpuiviews:jvmTest :mangaworld:assembleNoFirebaseDebug :animeworld:assembleNoFirebaseDebug :novelworld:assembleNoFirebaseDebug`. Expect BUILD SUCCESSFUL.
- [ ] **Step 2: Desktop.** Run `./gradlew :mangaworld:desktop:run`. Check:
  - Home sidebar Recent → Favorites slides vertically.
  - Non-home tabs push with shared axis X.
  - Details cover dive works inside a tab.
  - "Page unavailable" entries still show.
- [ ] **Step 3: Regression checks.**
  - Reader and player chapter-open motion is unchanged.
  - Global and source search are unchanged.
  - The QR scan dialog is unchanged.
  - Onboarding first launch has no transition.
  - With animations turned off on the device, every switch is instant.
- [ ] **Step 4:** Push the branch and open a PR to `develop`. List the per-group motions and the hand checks done and not done.
