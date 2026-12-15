# Custom Reader Bar Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Let MangaWorld readers choose, order and style the buttons on the reader's floating bar, per device, through a drag-and-drop settings screen.

**Architecture:** Layouts live in the `MangaSettings` proto (one optional `ReaderBarLayout` per device; unset = default). Pure Kotlin rules (`ReaderBarEditor`) own every edit. One `ReaderBar` composable renders a layout in three styles and is used by the reader, the editor, Reader Settings and onboarding. The editor screen adds custom shared drag and drop on top of the rules.

**Tech Stack:** Kotlin Multiplatform, Compose Multiplatform 1.13 (Material 3 expressive: `HorizontalFloatingToolbar`, `animateBounds`), Wire proto3 + DataStore, Navigation3 + Koin, `kotlin.test` + Compose `runComposeUiTest` on JVM.

**Spec:** `docs/superpowers/specs/2026-12-15-custom-reader-bar-design.md` (mockup `docs/mockups/custom-reader-bar.html`)

## Global Constraints

- Bar cap: **6** counted items. `Gap` and `Divider` never count.
- At most **one Gap** per layout; any number of Dividers. Neither may be in `more`.
- `moreMenuOff = true` means no ⋯ and an empty `more`.
- Devices: Android app = `[Phone, Tablet]` (Compact width or Compact height = Phone, else Tablet); desktop app = `[Desktop]` at any size.
- Default layout: `[Previous, Next, Chapters, Pages, Translate]`; minus `Pages` when `hidePageNumberInBar`; minus `Translate` on Desktop. The Default preset and Reset return exactly the default for that device.
- Presets: Default, Minimal, Divided, Translator, Split, Right hand, Left hand (contents as in the mockup's `PRESETS`).
- An item on the bar or (More on) in `more` is not shown in the top bar.
- Layouts are in backup/restore (already, via `MangaNewSettingsBackupProcessor`); no cloud sync work.
- All new code in `mangaworld/shared` (`commonMain`) except proto/handling in `datastore/mangasettings`. No new module.
- Every lazy item / sticky header gets `Modifier.animateItem()`; reordering rows use `Modifier.animateBounds(lookaheadScope)`.
- Run tests with `./gradlew :mangaworld:shared:jvmTest --tests "<class>"`.

## Review Focus

1. **Old settings with FAB mode on** (field 9 = true): reader shows the default bar, no crash. → Task 6 test `oldSettingsWithFloatingFabDecode`.
2. **Restored layout from another platform** (desktop backup with `EditPage` on Android): live bar hides it; editor keeps its slot. → Task 3 test `hidesItemsPlatformLacks`.
3. **Empty bar with More off**: reader draws no empty pill; keyboard shortcuts still work. → Task 3 test `emptyLayoutDrawsNothing`.
4. **Corrupt or hand-edited layout** (8 counted items, two Gaps, a Divider in `more`): normalized to 6 on the bar (rest to More if on), first Gap kept, separators dropped from `more`. → Task 1 test `normalizesBadLayouts`.
5. **Foldable opened mid-read**: the reader switches from the Phone to the Tablet layout without losing reader state. → Task 2 test `deviceForWidthClass` plus Task 5 hand check.

---

### Task 1: Proto, defaults and settings handling

**Files:**
- Modify: `datastore/mangasettings/src/commonMain/proto/manga_settings.proto`
- Create: `datastore/mangasettings/src/commonMain/kotlin/com/programmersbox/mangasettings/ReaderBarLayouts.kt`
- Modify: `datastore/mangasettings/src/commonMain/kotlin/com/programmersbox/mangasettings/MangaNewSettingsHandling.kt`
- Test: `mangaworld/shared/src/jvmTest/kotlin/com/programmersbox/manga/shared/reader/bar/ReaderBarSettingsTest.kt`

**Interfaces:**
- Produces: proto `ReaderBarItem`, `ReaderBarStyle`, `ReaderBarShape`, `ReaderBarAlign`, `ReaderBarLayout` exactly as in the spec's Data section; `MangaSettings.phoneBar = 15`, `tabletBar = 16`, `desktopBar = 17`.
- Produces: `enum class ReaderBarDevice { Phone, Tablet, Desktop }`
- Produces: `const val MaxBarItems = 6`; `val ReaderBarItem.isSeparator: Boolean` (Gap or Divider)
- Produces: `fun defaultReaderBarLayout(device: ReaderBarDevice, hidePages: Boolean): ReaderBarLayout`
- Produces: `fun ReaderBarLayout.normalized(): ReaderBarLayout`
- Produces: `fun MangaSettings.readerBarLayout(device: ReaderBarDevice): ReaderBarLayout` (stored layout normalized, or the default)
- Produces on `MangaNewSettingsHandling`: `fun readerBarLayout(device): Flow<ReaderBarLayout>`, `@Composable fun rememberReaderBarLayout(device): State<ReaderBarLayout>`, `suspend fun updateReaderBarLayout(device, transform: (ReaderBarLayout) -> ReaderBarLayout)`

- [ ] **Step 1: Write the failing tests** (temp-file `MangaNewSettingsHandling` as in `ReaderSetupStepTest.handling()`)

```kotlin
@Test fun unsetLayoutIsDefault() {
    val s = MangaNewSettingsSerializer.defaultValue
    assertEquals(listOf(Previous, Next, Chapters, Pages, Translate), s.readerBarLayout(ReaderBarDevice.Phone).items)
    assertEquals(listOf(Previous, Next, Chapters, Pages, Translate), s.readerBarLayout(ReaderBarDevice.Tablet).items)
    assertEquals(listOf(Previous, Next, Chapters, Pages), s.readerBarLayout(ReaderBarDevice.Desktop).items)
}
@Test fun hiddenPagesCarriesOver() {
    val s = MangaNewSettingsSerializer.defaultValue.copy(hidePageNumberInBar = true)
    assertEquals(listOf(Previous, Next, Chapters, Translate), s.readerBarLayout(ReaderBarDevice.Phone).items)
}
@Test fun layoutsAreSeparatePerDevice() = runBlocking {
    val h = handling()
    h.updateReaderBarLayout(ReaderBarDevice.Tablet) { it.copy(items = listOf(Pages)) }
    assertEquals(listOf(Pages), h.readerBarLayout(ReaderBarDevice.Tablet).first().items)
    assertEquals(5, h.readerBarLayout(ReaderBarDevice.Phone).first().items.size)
}
@Test fun normalizesBadLayouts() {
    val bad = ReaderBarLayout(
        items = listOf(Previous, Gap, Next, Chapters, Gap, Pages, Translate, Bookmark, Settings, Divider),
        more = listOf(Divider, Gap, Compare),
    ).normalized()
    assertEquals(listOf(Previous, Gap, Next, Chapters, Pages, Translate, Bookmark, Divider), bad.items)
    assertEquals(listOf(Settings, Compare), bad.more)
    assertEquals(emptyList(), bad.copy(moreMenuOff = true).normalized().more)
}
@Test fun layoutRoundTripsThroughProto() {
    val s = MangaSettings(phoneBar = ReaderBarLayout(items = listOf(Divider, Pages, Divider), style = ReaderBarStyle.Split, compact = true))
    assertEquals(s.phoneBar, MangaSettings.ADAPTER.decode(s.encode()).phoneBar)
}
```

- [ ] **Step 2: Run** `./gradlew :mangaworld:shared:jvmTest --tests "*ReaderBarSettingsTest"` → FAIL (unresolved `ReaderBarLayout`).
- [ ] **Step 3: Add the proto messages and fields, then `ReaderBarLayouts.kt` and the three handling functions.** `normalized()` order of rules: drop separators from `more`; keep first Gap only; cap counted items at `MaxBarItems`, appending the overflow to the front of `more`; clear `more` when `moreMenuOff`. Leave `useFloatingReaderBottomBar` untouched here (Task 6 removes it).
- [ ] **Step 4: Run the tests** → PASS.
- [ ] **Step 5: Commit** `feat(reader-bar): per-device bar layouts in manga settings`

---

### Task 2: Editing rules, presets and device choice

**Files:**
- Create: `mangaworld/shared/src/commonMain/kotlin/com/programmersbox/manga/shared/reader/bar/ReaderBarEditor.kt`
- Create: `mangaworld/shared/src/commonMain/kotlin/com/programmersbox/manga/shared/reader/bar/ReaderBarPresets.kt`
- Modify: `mangaworld/shared/src/commonMain/kotlin/com/programmersbox/manga/shared/reader/ReaderKeys.kt` (`ReaderPlatformActions`) and its three actuals (`ReaderKeys.android.kt`, `.jvm.kt`, `.ios.kt`)
- Test: `mangaworld/shared/src/jvmTest/kotlin/com/programmersbox/manga/shared/reader/bar/ReaderBarEditorTest.kt`

**Interfaces:**
- Consumes: Task 1 types, `MaxBarItems`, `isSeparator`, `normalized()`, `defaultReaderBarLayout`.
- Produces: `enum class BarZone { Bar, More }`; `data class EditOutcome(val layout: ReaderBarLayout, val full: Boolean = false)`
- Produces in `object ReaderBarEditor`:
  - `insert(layout, item, zone: BarZone, index: Int): EditOutcome`
  - `move(layout, from: BarZone, fromIndex: Int, to: BarZone, toIndex: Int): EditOutcome` (`toIndex` counts in the target list after the source is removed)
  - `remove(layout, zone: BarZone, index: Int): ReaderBarLayout`
  - `tapAdd(layout, item): EditOutcome`
  - `setMoreMenu(layout, on: Boolean): ReaderBarLayout`
  - `setPages(layout, shown: Boolean): ReaderBarLayout` (shown = `tapAdd(Pages)` when absent; hidden = remove every Pages)
  - `available(layout, editPageSupported: Boolean): List<ReaderBarItem>` (enum order, unused only, EditPage only if supported, Gap only if unused, Divider always)
  - `hiddenFromTopBar(layout): Set<ReaderBarItem>` (items ∪ more-if-on, intersected with `TopBarItems = setOf(Bookmark, EditPage, Translate, Compare, Bubbles, Reload, Dictionary, Settings)`)
- Produces: `data class ReaderBarPreset(val name: String, val layout: ReaderBarLayout)`; `fun readerBarPresets(device: ReaderBarDevice, hidePages: Boolean): List<ReaderBarPreset>` (first is "Default" = `defaultReaderBarLayout(device, hidePages)`)
- Produces: `fun readerBarDevice(width: WindowWidthSizeClass, devices: List<ReaderBarDevice>): ReaderBarDevice`
- Produces: `ReaderPlatformActions.barDevices: List<ReaderBarDevice>` (android `[Phone, Tablet]`, jvm `[Desktop]`, ios `[Phone, Tablet]`)

- [ ] **Step 1: Write the failing tests**

```kotlin
private val today = defaultReaderBarLayout(ReaderBarDevice.Phone, hidePages = false)
@Test fun seventhItemRefused() {
    val six = today.copy(items = today.items + Bookmark)
    val r = ReaderBarEditor.insert(six, Settings, BarZone.Bar, 0)
    assertTrue(r.full); assertEquals(six, r.layout)
    assertFalse(ReaderBarEditor.insert(six, Divider, BarZone.Bar, 2).full)
}
@Test fun reorderWithinBarIsNeverFull() {
    val six = today.copy(items = today.items + Bookmark)
    assertEquals(listOf(Next, Previous, Chapters, Pages, Translate, Bookmark),
        ReaderBarEditor.move(six, BarZone.Bar, 0, BarZone.Bar, 1).layout.items)
}
@Test fun separatorsStayOutOfMore() {
    assertEquals(today, ReaderBarEditor.insert(today, Divider, BarZone.More, 0).layout)
    val withGap = ReaderBarEditor.insert(today, Gap, BarZone.Bar, 2).layout
    assertEquals(withGap, ReaderBarEditor.insert(withGap, Gap, BarZone.Bar, 0).layout)
}
@Test fun tapAddFallsBackToMoreThenFull() {
    val six = today.copy(items = today.items + Bookmark)
    assertEquals(listOf(Settings), ReaderBarEditor.tapAdd(six, Settings).layout.more)
    assertTrue(ReaderBarEditor.tapAdd(six.copy(moreMenuOff = true), Settings).full)
}
@Test fun moreOffClearsMore() {
    assertEquals(emptyList(), ReaderBarEditor.setMoreMenu(today.copy(more = listOf(Bookmark)), on = false).more)
}
@Test fun availableListsUnusedAndAlwaysDivider() {
    val a = ReaderBarEditor.available(today, editPageSupported = false)
    assertFalse(Previous in a); assertFalse(EditPage in a); assertTrue(Divider in a); assertTrue(Gap in a)
    assertTrue(EditPage in ReaderBarEditor.available(today, editPageSupported = true))
}
@Test fun topBarLosesActionsOnBarOrInMore() {
    val l = today.copy(items = today.items + Bookmark, more = listOf(Settings))
    assertEquals(setOf(Translate, Bookmark, Settings), ReaderBarEditor.hiddenFromTopBar(l))
    assertEquals(setOf(Translate, Bookmark), ReaderBarEditor.hiddenFromTopBar(l.copy(moreMenuOff = true, more = emptyList())))
}
@Test fun desktopDefaultPresetMatchesDefault() {
    assertEquals(defaultReaderBarLayout(ReaderBarDevice.Desktop, false), readerBarPresets(ReaderBarDevice.Desktop, false).first().layout)
    assertEquals(listOf("Default", "Minimal", "Divided", "Translator", "Split", "Right hand", "Left hand"), readerBarPresets(ReaderBarDevice.Phone, false).map { it.name })
}
@Test fun deviceForWidthClass() {
    val android = listOf(ReaderBarDevice.Phone, ReaderBarDevice.Tablet)
    assertEquals(ReaderBarDevice.Phone, readerBarDevice(WindowWidthSizeClass.Compact, android))
    assertEquals(ReaderBarDevice.Tablet, readerBarDevice(WindowWidthSizeClass.Medium, android))
    assertEquals(ReaderBarDevice.Tablet, readerBarDevice(WindowWidthSizeClass.Expanded, android))
    assertEquals(ReaderBarDevice.Desktop, readerBarDevice(WindowWidthSizeClass.Compact, listOf(ReaderBarDevice.Desktop)))
}
```

- [ ] **Step 2: Run** `--tests "*ReaderBarEditorTest"` → FAIL.
- [ ] **Step 3: Implement.** Every function returns `layout.normalized()` results. `move` within the same zone never reports `full`. Preset contents come from the mockup's `PRESETS` (Divided = `[Previous, Next, Divider, Chapters, Pages, Divider, Translate]` + more `[Bookmark]`; Split = style `Split`, labels hidden; Right/Left hand = style `Toolbar`, labels hidden, align `End`/`Start`).
- [ ] **Step 4: Run** → PASS.
- [ ] **Step 5: Commit** `feat(reader-bar): editing rules, presets and device choice`

---

### Task 3: `ReaderBar` composable

**Files:**
- Create: `mangaworld/shared/src/commonMain/kotlin/com/programmersbox/manga/shared/reader/bar/ReaderBar.kt`
- Modify: `mangaworld/shared/src/commonMain/kotlin/com/programmersbox/manga/shared/reader/AppBars.kt` (make `FloatingNavigationBar` internal for reuse; `FloatingBottomBar` stays until Task 5)
- Test: `mangaworld/shared/src/jvmTest/kotlin/com/programmersbox/manga/shared/reader/bar/ReaderBarUiTest.kt`

**Interfaces:**
- Consumes: Task 1 types.
- Produces:
```kotlin
data class ReaderBarState(
    val chapterNumber: String, val chapterCount: String,
    val currentPage: Int, val pages: Int,
    val previousEnabled: Boolean, val nextEnabled: Boolean,
    val translateOn: Boolean?,          // null hides Translate
    val translateLabel: String? = null,
    val compareOn: Boolean? = null,     // null hides Compare
    val bubblePanelOpen: Boolean? = null, // null hides Bubbles
    val isBookmarked: Boolean = false, val allowBookmark: Boolean = true,
    val editPageSupported: Boolean = false,
)
class ReaderBarActions(
    val onPrevious: () -> Unit = {}, val onNext: () -> Unit = {}, val onChapters: () -> Unit = {},
    val onPages: () -> Unit = {}, val onTranslate: () -> Unit = {}, val onTranslateOptions: () -> Unit = {},
    val translateOptions: @Composable () -> Unit = {}, val onBookmark: (Boolean) -> Unit = {},
    val onSettings: () -> Unit = {}, val onEditPage: () -> Unit = {}, val onCompare: () -> Unit = {},
    val onBubbles: () -> Unit = {}, val onReload: () -> Unit = {}, val onDictionary: () -> Unit = {},
    val onExit: () -> Unit = {},
)
@Composable fun ReaderBar(
    layout: ReaderBarLayout, state: ReaderBarState, actions: ReaderBarActions,
    showBlur: Boolean, isAmoledMode: Boolean, modifier: Modifier = Modifier,
    surfaceModifier: Modifier = Modifier, // blur, applied per surface (each island in Split)
    itemModifier: @Composable (index: Int, item: ReaderBarItem) -> Modifier = { _, _ -> Modifier }, // Task 8 hooks drag here
)
object ReaderBarTags { fun item(i: ReaderBarItem, index: Int) = "reader_bar_${i.name}_$index"; const val More = "reader_bar_more"; const val Surface = "reader_bar_surface" }
```

- [ ] **Step 1: Write the failing UI tests** (`runComposeUiTest`, `MaterialExpressiveTheme`, `LocalReducedMotionOverride provides true`)
  - `showsItemsInOrder`: default layout → tags for Previous..Translate exist, left-to-right x order matches.
  - `hidesLabelsWhenAsked`: `hideLabels = true` → `onNodeWithText("Previous")` does not exist; node with content description "Previous" exists.
  - `moreMenuOpensWithItems`: `more = [Bookmark, Settings]` → click `More`, text "Settings" shown; click it → `onSettings` called once. `moreMenuOff = true` → no `More` node.
  - `hidesItemsPlatformLacks`: layout `[EditPage, Compare, Pages]`, state `editPageSupported = false, compareOn = null` → only Pages shown.
  - `emptyLayoutDrawsNothing`: `items = []`, `moreMenuOff = true` → no `Surface` node.
  - `splitMakesTwoSurfaces`: `[Previous, Gap, Next]` style Split → `onAllNodesWithTag(Surface)` count 2; Bar style → 1.
  - `translateHoldOpensOptions`: long-press Translate → `onTranslateOptions` called.
- [ ] **Step 2: Run** `--tests "*ReaderBarUiTest"` → FAIL.
- [ ] **Step 3: Implement.** Bar = `FloatingNavigationBar` + `NavigationBarItem` (today's colors, Lemon for Translate on, reuse `TranslateAnchor`, `onHold`, `TRANSLATE_BUTTON_TAG`, `PageIndicator`). Toolbar = `HorizontalFloatingToolbar(expanded = true)` wrapped, placed with `Alignment` from `align`. Split = one surface per Gap side. Shapes: `PillShape` `extraLarge`, Soft `large`, Square `small`. Height 80 dp / 64 dp. Divider = 1 dp line at 40% height; Gap = `weight(1f)` (Bar, Split) or 20 dp (Toolbar). ⋯ = `DropdownMenu`. Bar items use `animateBounds` in a `LookaheadScope`; style change `animateContentSize()`, labels `AnimatedVisibility`.
- [ ] **Step 4: Run** → PASS.
- [ ] **Step 5: Commit** `feat(reader-bar): ReaderBar composable with Bar, Toolbar and Split styles`

---

### Task 4: Top bar takes a hidden set

**Files:**
- Modify: `mangaworld/shared/src/commonMain/kotlin/com/programmersbox/manga/shared/reader/AppBars.kt` (`ReaderTopBar`)
- Test: `mangaworld/shared/src/jvmTest/kotlin/com/programmersbox/manga/shared/reader/bar/ReaderTopBarHiddenTest.kt`

**Interfaces:**
- Consumes: `ReaderBarEditor.hiddenFromTopBar` (Task 2).
- Produces: new last parameter on `ReaderTopBar`: `hidden: Set<ReaderBarItem> = emptySet()`; each top-bar action is skipped when its `ReaderBarItem` is in `hidden` (Bookmark, EditPage, Translate, Compare, Bubbles, Reload, Dictionary, Settings).

- [ ] **Step 1: Failing test** `hiddenActionsLeaveTopBar`: `ReaderTopBar(..., onEditPageClick = {}, hidden = setOf(Settings, EditPage))` → no node with description "Edit page"; settings icon gone; "Add to Dictionary" present. Give the settings and refresh `Icon`s content descriptions "Settings" / "Reload" so they are findable.
- [ ] **Step 2: Run** → FAIL.
- [ ] **Step 3: Implement** the `hidden` checks.
- [ ] **Step 4: Run** → PASS, and `--tests "*ReaderKeysTest"` still passes.
- [ ] **Step 5: Commit** `feat(reader-bar): top bar drops actions that moved to the floating bar`

---

### Task 5: Reader uses the layout; FAB mode removed

**Files:**
- Modify: `mangaworld/shared/src/commonMain/kotlin/com/programmersbox/manga/shared/reader/ReaderCompose.kt` (around 386–392, 772–880)
- Modify: `mangaworld/shared/src/commonMain/kotlin/com/programmersbox/manga/shared/reader/AppBars.kt` (delete `FloatingBottomBar`, `FloatingFloatingActionButton`, `PreviousIconButton`, `GoBackIconButton`, `NextIconButton`; leave `BottomBar`, `GoBackButton`, `PreviousButton`, `NextButton` untouched)
- Test: `mangaworld/shared/src/jvmTest/kotlin/com/programmersbox/manga/shared/reader/bar/ReaderBarWiringTest.kt`

**Interfaces:**
- Consumes: Tasks 1–4. Device = `readerBarDevice(LocalWindowSizeClass.current.widthSizeClass, platformActions.barDevices)`; layout = `mangaSettingsHandling.rememberReaderBarLayout(device)`.
- Produces: `@Composable internal fun ReaderBars(layout: ReaderBarLayout, state: ReaderBarState, actions: ReaderBarActions, topBar: @Composable (hidden: Set<ReaderBarItem>) -> Unit, showItems: Boolean, showBlur: Boolean, isAmoledMode: Boolean)`, the reader's top-bar and floating-bar slot contents pulled out of `ReaderCompose` so they can be tested.

- [ ] **Step 1: Failing test** `ReaderBarWiringTest.desktopTranslateStaysInTopBarByDefault` and `translateMovesWhenPlacedOnBar`: compose the reader's bar+top-bar pair through a small `internal @Composable fun ReaderBars(layout, state, actions, topBarHidden …)` extracted from `ReaderCompose` (the `topBar`/`bottomBar` slot contents), with `translateInToolbar = true` and the desktop default layout → 文A in top bar only; with `Translate` added to the layout → 文A on the floating bar only.
- [ ] **Step 2: Run** → FAIL.
- [ ] **Step 3: Implement.** Replace the `bottomBar`/`floatingActionButton` branches with one `AnimatedVisibility` (existing enter/exit specs) around `ReaderBar`; map actions to today's callbacks (`loadPreviousChapter`, `drawerState.open()`, `showBottomSheet = true` for Pages and PageGrid, `translation?.toggle()`, `toggleCompare`, `bubblePanelOpen`, `viewModel::toggleBookmark`, `navActions.dictionaryForm(null)`, `settingsPopup = true`, `editCurrentPage`, `navController.popBackStack()` for Exit, Reload = the top bar's existing refresh callback). Translate on the floating bar: `translateButtonState(translation, alwaysShow = platformActions.translateInToolbar)`; on the top bar only when not in `hidden`. Pass `hidden = ReaderBarEditor.hiddenFromTopBar(layout)` to `ReaderTopBar`. Remove the `floatingBottomBar` read.
- [ ] **Step 4: Run** the new test plus `--tests "*Reader*"` → PASS.
- [ ] **Step 5: Commit** `feat(reader-bar): reader renders the user's layout; drop FAB mode`

---

### Task 6: Retire the old switch; Pages toggles edit the layout

**Files:**
- Modify: `datastore/mangasettings/src/commonMain/proto/manga_settings.proto` (`reserved 9;` with comment "was useFloatingReaderBottomBar (replaced by reader bar layouts)")
- Modify: `datastore/mangasettings/src/commonMain/kotlin/com/programmersbox/mangasettings/MangaNewSettingsHandling.kt` (remove `rememberUseFloatingReaderBottomBar`, serializer default line; `rememberShowPageNumberInBar` removed in favour of the layout)
- Modify: `mangaworld/shared/src/commonMain/kotlin/com/programmersbox/manga/shared/reader/Sheets.kt:163-172` (switch → `PreferenceSetting` "Reader bar" navigating to `ReaderBarSettingsRoute`)
- Modify: `mangaworld/shared/src/commonMain/kotlin/com/programmersbox/manga/shared/settings/ReaderSettings.kt` (switch → same row; preview uses `ReaderBar` with the current device's layout)
- Modify: `mangaworld/shared/src/commonMain/kotlin/com/programmersbox/manga/shared/reader/PageIndicatorPicker.kt:292` and `onboarding/OnboardingItems.kt:146-147` (drop floating toggle; Pages switch = `ReaderBarEditor.setPages` on the current device's layout; onboarding preview uses `ReaderBar`)
- Modify: `mangaworld/shared/src/jvmTest/kotlin/com/programmersbox/manga/shared/onboarding/ReaderSetupStepTest.kt` (remove floating-bar cases at 95/104)
- Test: `ReaderBarSettingsTest` (Task 1 file)

**Interfaces:**
- Consumes: Task 1 handling, Task 2 `setPages`, Task 3 `ReaderBar`. `ReaderBarSettingsRoute` comes from Task 7; until then the row's `onClick` takes a lambda so this task compiles alone (Task 7 passes `navigationActions.navigate(ReaderBarSettingsRoute)`).

- [ ] **Step 1: Failing tests** in `ReaderBarSettingsTest`:
  - `oldSettingsWithFloatingFabDecode`: bytes of a `MangaSettings` written with field 9 = true (build them with a Wire `ProtoWriter` writing tag 9 varint 1, then `MangaSettings.ADAPTER.decode`) → decodes; `readerBarLayout(Phone)` is the default.
  - `pagesSwitchEditsCurrentLayout`: `updateReaderBarLayout(Phone) { ReaderBarEditor.setPages(it, false) }` → Phone items lack Pages; Tablet unchanged.
  And in `ReaderSetupStepTest`: `pagesSwitchRemovesPagesFromBar` (toggle the onboarding Pages switch → Phone layout lacks Pages).
- [ ] **Step 2: Run** → FAIL.
- [ ] **Step 3: Implement** the removals and rewires above.
- [ ] **Step 4: Run** `./gradlew :mangaworld:shared:jvmTest` (whole module) and `./gradlew :mangaworld:assembleNoFirebaseDebug :mangaworld:desktop:compileKotlinJvm` → PASS / BUILD SUCCESSFUL.
- [ ] **Step 5: Commit** `refactor(reader-bar): retire floating-bar switch; Pages toggles edit the layout`

---

### Task 7: Reader bar settings screen (no drag yet)

**Files:**
- Create: `mangaworld/shared/src/commonMain/kotlin/com/programmersbox/manga/shared/settings/readerbar/ReaderBarSettingsScreen.kt`
- Modify: `mangaworld/shared/src/commonMain/kotlin/com/programmersbox/manga/shared/MangaModule.kt` (`navigation<ReaderBarSettingsRoute>`) and `GenericSharedManga.kt` `settingsNav3Setup()` (`navGraph.entry<ReaderBarSettingsRoute>`)
- Modify: the two rows from Task 6 to navigate here
- Test: `mangaworld/shared/src/jvmTest/kotlin/com/programmersbox/manga/shared/settings/ReaderBarSettingsScreenTest.kt`

**Interfaces:**
- Consumes: Tasks 1–3, `ReaderPlatformActions.barDevices`, `showEditPageButton`.
- Produces: `@Serializable data object ReaderBarSettingsRoute : NavKey`; `@Composable fun ReaderBarSettings(mangaSettingsHandling: MangaNewSettingsHandling)`; internal stateless `ReaderBarSettingsContent(device, devices, layout, onDeviceChange, onLayoutChange: (ReaderBarLayout) -> Unit, onFull: () -> Unit, editPageSupported, hidePages)` for tests; tags in `object ReaderBarSettingsTags { const val Count = "rb_count"; const val MoreSwitch = "rb_more_switch"; fun chip(i: ReaderBarItem) = "rb_chip_${i.name}"; fun device(d: ReaderBarDevice) = "rb_device_${d.name}"; fun preset(n: String) = "rb_preset_$n" }`.

- [ ] **Step 1: Failing UI tests**
  - `onlyUsableDevicesShown`: devices `[Desktop]` → no `device(Phone)` node, text "Desktop layout" shown; `[Phone, Tablet]` → both device nodes.
  - `tapChipAdds`: tap `chip(Bookmark)` → layout items end with Bookmark; count text "6 / 6".
  - `fullBarSendsToMoreOrRefuses`: at 6, tap `chip(Settings)` → in `more`; with More off → `onFull` called, layout unchanged.
  - `moreSwitchOffClears`: toggle `MoreSwitch` → `moreMenuOff` true, `more` empty, the More drop area not displayed.
  - `presetAndResetApply`: click `preset("Split")` → style Split; click Reset (app bar) → equals `defaultReaderBarLayout(device, hidePages)`.
  - `customActionsMoveItems`: on the bar item Next, `performSemanticsAction` custom action "Move left" → Next before Previous; "Remove" → Next back in Available; on `chip(Settings)` "Move to More" → in `more`.
  - `positionOnlyForToolbarAndSplit`: style Bar → Position buttons disabled.
- [ ] **Step 2: Run** `--tests "*ReaderBarSettingsScreenTest"` → FAIL.
- [ ] **Step 3: Implement** the screen in the mockup's order (device picker, preview bar over a dimmed page with count "n / 6", More switch + `AnimatedVisibility(expandVertically + fadeIn)` area, Available `FlowRow` of `AssistChip`s, Look `SingleChoiceSegmentedButtonRow`s, presets row, Reset in the `TopAppBar`). Copy: "Reader bar", "More menu", "Shown behind ⋯ at the end of the bar. Off: no ⋯, only what fits on the bar.", "Available", "Look", "Start from", "Drag here · drag off to remove", "Desktop layout". Save on every change via `updateReaderBarLayout`. Full feedback: shake the preview (`Animatable` keyframes on `translationX`) and turn the count `error` color.
- [ ] **Step 4: Run** → PASS.
- [ ] **Step 5: Commit** `feat(reader-bar): reader bar settings screen`

---

### Task 8: Drag and drop

**Files:**
- Create: `mangaworld/shared/src/commonMain/kotlin/com/programmersbox/manga/shared/settings/readerbar/BarDragState.kt`
- Modify: `ReaderBarSettingsScreen.kt` (zones report bounds; ghost overlay; `itemModifier` on the preview `ReaderBar`)
- Test: `mangaworld/shared/src/jvmTest/kotlin/com/programmersbox/manga/shared/settings/BarDragMathTest.kt`, extend `ReaderBarSettingsScreenTest`

**Interfaces:**
- Consumes: Task 2 `insert`/`move`/`remove`, Task 3 `itemModifier`, Task 7 screen.
- Produces:
  - `enum class DragZone { Bar, More, Available }`
  - `internal fun insertionIndex(itemBounds: List<Rect>, pointer: Offset, horizontalOnly: Boolean): Int` (bar: count of centres left of `pointer.x`; chip areas: first item where `y < top` or (`y <= bottom` and `x < centerX`), else size)
  - `class BarDragState { var dragging: DragSource?; var pointer: Offset; fun zoneAt(p: Offset): DragZone?; fun registerZone(zone, bounds: Rect); fun registerItem(zone, index, bounds: Rect) }` with `data class DragSource(val item: ReaderBarItem, val zone: DragZone, val index: Int)`
  - `fun Modifier.barDraggable(state: BarDragState, source: DragSource, onDrop: (DragSource, DragZone?, Int) -> Unit): Modifier` — touch: `detectDragGesturesAfterLongPress`; mouse (`PointerType.Mouse`): `detectDragGestures` (starts after touch slop).

- [ ] **Step 1: Failing tests**
  - `BarDragMathTest`: three 50-wide boxes at x 0/50/100 → pointer x 10 → 0, x 60 → 1, x 140 → 3; two rows of chips → pointer left half of the first chip on row 2 → that chip's index; below all → size.
  - Screen test `dragChipOntoBar` (mouse `performMouseInput { press; moveTo; release }`) from `chip(Bookmark)` to the bar between Previous and Next → items `[Previous, Bookmark, Next, …]`.
  - `dragOffBarRemoves`: drag Pages from the bar to outside every zone → Pages in Available.
  - `dragSeventhRefused`: full bar, drag `chip(Settings)` onto the bar → layout unchanged, `onFull` called once.
- [ ] **Step 2: Run** → FAIL.
- [ ] **Step 3: Implement.** Ghost = the chip drawn in a root `Box` overlay at `pointer`, `graphicsLayer { scaleX = scaleY = lift }` with `lift` from `animateFloatAsState(1.08f)` and shadow; the source item shows at 30% alpha; the hovered slot opens through the zone's `animateBounds`. Drop: `Animatable<Offset>` `spring(dampingRatio = 0.7f)` to the slot, then commit via `ReaderBarEditor` and clear. Outside every zone the ghost tints `errorContainer` and shows "Remove". Gap/Divider over More count as outside. Haptic `LongPress` on pickup (Android).
- [ ] **Step 4: Run** `--tests "*BarDrag*"` and `--tests "*ReaderBarSettingsScreenTest"` → PASS.
- [ ] **Step 5: Commit** `feat(reader-bar): drag and drop in the reader bar editor`

---

### Task 9: Full verification and hand checks

- [ ] **Step 1:** `./gradlew :mangaworld:shared:jvmTest :mangaworld:assembleNoFirebaseDebug :mangaworld:desktop:compileKotlinJvm` → all green.
- [ ] **Step 2:** `CI=true ./gradlew ciModuleGraph` → no diff expected (no module deps changed); commit the JSON only if it changed.
- [ ] **Step 3: Ask the user before any device or desktop run.** Then hand-check: Android phone (drag with long-press, scroll still works, More off, presets, top bar dedupe, Translate hold), tablet or unfolded emulator (Tablet layout applies; rotate/fold switches layouts mid-chapter without losing page), desktop (mouse drag, Desktop label instead of picker, 文A stays in the top bar by default, keyboard shortcuts), backup → restore round trip keeps all three layouts.
- [ ] **Step 4:** Update memory `project_custom_reader_bar.md` with results.
