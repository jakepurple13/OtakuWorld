# MangaWorld Page Editor Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Pick a page in the MangaWorld reader (Android + desktop), crop / draw / blur / add text, then save it to a user-picked location or share it.

**Architecture:** A new `pageeditor` package in `mangaworld/shared` commonMain. Edits are a list of `EditOp`s in image-pixel space held by a plain `PageEditorState`; one `DrawScope.drawEdits` function draws them both on screen and into an off-screen `ImageBitmap` for export. Platform code is limited to encoding (`expect fun encodePageImage`) and sharing (`expect` composable sharer). The reader opens the editor as a full-screen overlay; entry points hook the existing `zoomableWithScroll` modifier and `ReaderKeys`.

**Tech Stack:** Compose Multiplatform (Canvas, `CanvasDrawScope`, `TextMeasurer`), Kamel (`loadImageBitmapResource`), FileKit 0.17.0 (`rememberFileSaverLauncher`, `PlatformFile.write`), Skia (JVM/iOS encode), `android.graphics.Bitmap.compress`, AWT clipboard, `InAppNotifier` banners.

**Spec:** `docs/superpowers/specs/2026-11-30-page-editor-design.md` (mockup: `docs/superpowers/specs/2026-11-30-page-editor-mockup.html`)

## Global Constraints

- Performance first: nothing new may run per scroll frame or per recomposition of the reader. Page resolution for the editor reads `layoutInfo` / pager state only inside the click / key / long-press callback.
- All new code in `mangaworld/shared`; package `com.programmersbox.manga.shared.pageeditor`.
- Decode with Kamel `loadImageBitmapResource` collected inside `withContext(Dispatchers.Default)` (Kamel decodes on the collector). Encoding and file writes on `Dispatchers.Default` / `IO`, never Main.
- Colors exactly: `#111111 #FFFFFF #FF4D4F #FFB020 #2ECC71 #3B82F6 #B56CFF`; default `#FF4D4F`; size range 2–20 default 6; marker alpha 0.38 width ×4; eraser width ×4; blur block 14 px; default text "NO WAY".
- Aspect presets exactly `Free, Page, 1:1, 4:5, 16:9`; min crop side 80 px.
- Every lazy item gets `Modifier.animateItem()` (project rule) if any lazy list is added.
- Tests: JVM (`./gradlew :mangaworld:shared:jvmTest`). ViewModel-free; no sleeps, no raised timeouts.
- iOS is opt-in: iOS actuals must compile with `-Potaku.includeIos=true` but are not run.
- Local builds use `noFirebase` (`:mangaworld:assembleNoFirebaseDebug`). Install with `adb -s <serial> install`, not Gradle install. Debug package id `com.programmersbox.mangaworld.noFirebase.debug`.
- Out of scope: the Panpf image loader (it has no container `zoomableWithScroll`, so long-press / right-click do nothing there; pencil and `E` still work). Desktop "Share…" and "Drag image out" from the mockup are dropped; desktop share = Copy image.

## Review Focus

1. Very tall webtoon pages (e.g. 800×12000): editor must fit-to-view and export at full size without OOM-ing the preview; preview rendering uses the display size, not the source size. → test in Task 2 (`render_tall_image_keeps_full_size`).
2. Page image fails to load (network error, expired headers): editor must not open blank — show an error banner and stay in the reader. → test in Task 7 (`openEditor_load_failure_shows_error_and_no_editor`).
3. Long-press / right-click on a chapter-transition card or between pages in List mode: no menu (not a crash, not the wrong page). → test in Task 7 (`pageAt_returns_null_for_transition_and_gap`).
4. Undo after crop while in Crop tool, and Save pressed with an un-applied crop draft: crop draft is applied before export. → tests in Task 1 (`undo_in_crop_mode_discards_draft`) and Task 6 (`save_applies_pending_crop`).
5. User cancels the system save dialog (`file == null`): nothing written, editor stays open, no banner. → test in Task 6 (`cancelled_picker_keeps_editor_open`).

---

### Task 1: Edit model, crop math, editor state

**Files:**
- Create: `mangaworld/shared/src/commonMain/kotlin/com/programmersbox/manga/shared/pageeditor/EditOp.kt`
- Create: `mangaworld/shared/src/commonMain/kotlin/com/programmersbox/manga/shared/pageeditor/CropMath.kt`
- Create: `mangaworld/shared/src/commonMain/kotlin/com/programmersbox/manga/shared/pageeditor/PageEditorState.kt`
- Test: `mangaworld/shared/src/jvmTest/kotlin/com/programmersbox/manga/shared/pageeditor/CropMathTest.kt`
- Test: `mangaworld/shared/src/jvmTest/kotlin/com/programmersbox/manga/shared/pageeditor/PageEditorStateTest.kt`

**Interfaces:**
- Produces:
  ```kotlin
  enum class EditorTool { Crop, Pen, Marker, Eraser, Text, Arrow, Blur }
  enum class CropAspect(val label: String) { Free("Free"), Page("Page"), Square("1:1"), Portrait("4:5"), Wide("16:9") }
  enum class CropCorner { TopLeft, TopRight, BottomLeft, BottomRight }
  sealed interface EditOp {
      data class Stroke(val tool: EditorTool /* Pen|Marker|Eraser */, val color: Color, val size: Float, val points: List<Offset>) : EditOp
      data class Arrow(val start: Offset, val end: Offset, val color: Color, val size: Float) : EditOp
      data class Text(val position: Offset, val text: String, val color: Color, val size: Float) : EditOp
      data class Blur(val rect: Rect) : EditOp      // normalized (positive width/height)
      data class Crop(val rect: Rect) : EditOp
  }
  val EditorColors: List<Color>   // the 7 spec colors in order
  fun CropAspect.ratio(imageSize: IntSize): Float?            // Free -> null, Page -> w/h
  fun centeredCrop(imageSize: IntSize, ratio: Float?): Rect   // largest centered rect; null -> full image
  fun moveCrop(start: Rect, delta: Offset, imageSize: IntSize): Rect
  fun dragCropCorner(start: Rect, corner: CropCorner, pointer: Offset, imageSize: IntSize, ratio: Float?, minSize: Float = 80f): Rect
  @Stable class PageEditorState(val imageSize: IntSize) {
      val ops: List<EditOp>; val canUndo: Boolean; val canRedo: Boolean; val editCount: Int  // editCount = ops.size
      var tool: EditorTool; var color: Color; var size: Float; var text: String
      var aspect: CropAspect; var cropDraft: Rect?   // non-null only while tool == Crop
      val crop: Rect                                  // last Crop op or full image
      val inProgress: EditOp?
      fun selectTool(tool: EditorTool)                 // leaving Crop applies draft; entering sets draft = crop
      fun selectAspect(aspect: CropAspect)             // non-Free sets draft = centeredCrop
      fun resetCrop(); fun applyCrop()                 // applyCrop pushes Crop op only if draft differs from crop by > 1px total
      fun begin(point: Offset); fun extend(point: Offset); fun end()   // gesture → in-progress op, end() commits (Blur < 6px either side discarded)
      fun placeText(point: Offset)
      fun undo(); fun redo()                          // any new commit clears redo
  }
  ```

- [ ] **Step 1: Write failing `CropMathTest`**

```kotlin
private val img = IntSize(800, 1200)
@Test fun centered_square_crop() = assertEquals(Rect(0f, 200f, 800f, 1000f), centeredCrop(img, 1f))
@Test fun centered_wide_crop() = assertEquals(Rect(0f, 375f, 800f, 825f), centeredCrop(img, 16f / 9f))
@Test fun null_ratio_is_full() = assertEquals(Rect(0f, 0f, 800f, 1200f), centeredCrop(img, null))
@Test fun move_is_clamped() = assertEquals(Rect(400f, 800f, 800f, 1200f), moveCrop(Rect(100f, 100f, 500f, 500f), Offset(1000f, 1000f), img))
@Test fun corner_drag_respects_min_size() {
    val r = dragCropCorner(Rect(100f, 100f, 500f, 500f), CropCorner.BottomRight, Offset(110f, 110f), img, null)
    assertEquals(80f, r.width); assertEquals(80f, r.height); assertEquals(Offset(100f, 100f), r.topLeft)
}
@Test fun corner_drag_locks_ratio() {
    val r = dragCropCorner(Rect(0f, 0f, 400f, 400f), CropCorner.BottomRight, Offset(600f, 300f), img, 1f)
    assertEquals(600f, r.width); assertEquals(600f, r.height)
}
@Test fun top_left_drag_anchors_bottom_right() {
    val r = dragCropCorner(Rect(100f, 100f, 500f, 500f), CropCorner.TopLeft, Offset(-50f, 200f), img, null)
    assertEquals(Rect(0f, 200f, 500f, 500f), r)
}
```

- [ ] **Step 2: Run, expect compile failure** — `./gradlew :mangaworld:shared:jvmTest --tests "*CropMathTest"` → FAIL (unresolved references).

- [ ] **Step 3: Implement `EditOp.kt` and `CropMath.kt`.** Corner drag: anchor = opposite corner of `start`; width/height = distance from anchor clamped to `[minSize, space to image edge]`; with a ratio, height = width / ratio, and if that exceeds the space, height = space and width = height × ratio.

- [ ] **Step 4: Write failing `PageEditorStateTest`**

```kotlin
private fun state() = PageEditorState(IntSize(800, 1200))
@Test fun stroke_commits_and_undoes() { val s = state(); s.begin(Offset(1f,1f)); s.extend(Offset(5f,5f)); s.end()
    assertEquals(1, s.editCount); assertTrue(s.canUndo); s.undo(); assertEquals(0, s.editCount); assertTrue(s.canRedo) }
@Test fun new_edit_clears_redo() { val s = state(); s.placeText(Offset(1f,1f)); s.undo(); s.placeText(Offset(2f,2f)); assertFalse(s.canRedo) }
@Test fun tiny_blur_is_discarded() { val s = state(); s.selectTool(EditorTool.Blur); s.begin(Offset(10f,10f)); s.extend(Offset(13f,40f)); s.end(); assertEquals(0, s.editCount) }
@Test fun blur_rect_is_normalized() { val s = state(); s.selectTool(EditorTool.Blur); s.begin(Offset(100f,100f)); s.extend(Offset(20f,30f)); s.end()
    assertEquals(Rect(20f,30f,100f,100f), (s.ops.single() as EditOp.Blur).rect) }
@Test fun leaving_crop_applies_draft() { val s = state(); s.selectTool(EditorTool.Crop); s.selectAspect(CropAspect.Square); s.selectTool(EditorTool.Pen)
    assertEquals(Rect(0f,200f,800f,1000f), s.crop); assertEquals(1, s.editCount); assertNull(s.cropDraft) }
@Test fun unchanged_crop_adds_no_op() { val s = state(); s.selectTool(EditorTool.Crop); s.applyCrop(); assertEquals(0, s.editCount) }
@Test fun undo_in_crop_mode_discards_draft() { val s = state(); s.placeText(Offset(1f,1f)); s.selectTool(EditorTool.Crop); s.selectAspect(CropAspect.Wide); s.undo()
    assertEquals(0, s.editCount); assertEquals(Rect(0f,0f,800f,1200f), s.crop) }
@Test fun crop_is_undoable() { val s = state(); s.selectTool(EditorTool.Crop); s.selectAspect(CropAspect.Square); s.applyCrop(); s.undo(); assertEquals(Rect(0f,0f,800f,1200f), s.crop) }
@Test fun defaults_match_spec() { val s = state(); assertEquals(EditorTool.Pen, s.tool); assertEquals(Color(0xFFFF4D4F), s.color); assertEquals(6f, s.size); assertEquals("NO WAY", s.text) }
```

- [ ] **Step 5: Run, expect FAIL**, then **implement `PageEditorState`** with `mutableStateListOf` for ops/redo and `mutableStateOf` for the rest. `undo()` while in Crop: drop the draft and switch tool to Pen before popping.

- [ ] **Step 6: Run** `./gradlew :mangaworld:shared:jvmTest --tests "*pageeditor*"` → PASS.

- [ ] **Step 7: Commit** `feat(page-editor): edit model, crop math and editor state`

---

### Task 2: Rendering edits (screen + export)

**Files:**
- Create: `mangaworld/shared/src/commonMain/kotlin/com/programmersbox/manga/shared/pageeditor/EditRenderer.kt`
- Test: `mangaworld/shared/src/jvmTest/kotlin/com/programmersbox/manga/shared/pageeditor/EditRendererTest.kt`

**Interfaces:**
- Consumes: `EditOp`, `PageEditorState.crop` (Task 1).
- Produces:
  ```kotlin
  /** Draws [image] with [ops] (Crop ops ignored) into this scope, mapping image-space [src] onto the scope's full size. */
  fun DrawScope.drawEdits(image: ImageBitmap, ops: List<EditOp>, src: Rect, textMeasurer: TextMeasurer)
  /** Full-resolution export of the cropped, edited page. */
  fun renderEdited(image: ImageBitmap, ops: List<EditOp>, crop: Rect, textMeasurer: TextMeasurer, density: Density): ImageBitmap
  ```

- [ ] **Step 1: Write failing tests** (use `rememberTextMeasurer` inside `runComposeUiTest { setContent { ... } }` or `TextMeasurer(createFontFamilyResolver(), Density(1f), LayoutDirection.Ltr)`; build source images with `ImageBitmap(w, h)` + `Canvas(it).drawRect(...)`; read pixels with `toPixelMap()`):

```kotlin
@Test fun export_size_equals_crop() { val out = renderEdited(white(800,1200), emptyList(), Rect(0f,200f,800f,1000f), tm, Density(1f)); assertEquals(IntSize(800,800), IntSize(out.width,out.height)) }
@Test fun pen_stroke_colors_pixels() { val out = renderEdited(white(100,100), listOf(EditOp.Stroke(EditorTool.Pen, Color.Red, 10f, listOf(Offset(10f,50f), Offset(90f,50f)))), full, tm, d)
    assertEquals(Color.Red, out.toPixelMap()[50,50]) }
@Test fun eraser_removes_marks_not_page() { val ops = listOf(stroke(Color.Red), EditOp.Stroke(EditorTool.Eraser, Color.Unspecified, 10f, sameLine))
    assertEquals(Color.White, renderEdited(white(100,100), ops, full, tm, d).toPixelMap()[50,50]) }
@Test fun blur_pixelates_region() { /* checkerboard 1px source; after Blur(Rect(0f,0f,28f,28f)) pixels [0,0] and [1,0] are equal */ }
@Test fun marker_is_translucent() { /* red marker over white → pixel alpha-blended, red channel 1f, green channel ≈ 0.62f ± 0.02 */ }
@Test fun render_tall_image_keeps_full_size() { val out = renderEdited(white(800,12000), emptyList(), Rect(0f,0f,800f,12000f), tm, d); assertEquals(12000, out.height) }
```

- [ ] **Step 2: Run, expect FAIL.**

- [ ] **Step 3: Implement.** `drawEdits`: scale = `size.width / src.width`; `translate(-src.left*scale, -src.top*scale)` + `scale(scale)`; draw image; apply Blur ops by drawing a downscaled copy (block 14 px, `FilterQuality.None`) over each rect; then marks inside `drawContext.canvas.saveLayer(bounds, Paint())` so Eraser uses `BlendMode.Clear` against marks only. Stroke paths use quadratic smoothing between midpoints (as in the mockup); Marker `alpha = .38f`, `StrokeCap.Butt`, width ×4; Eraser width ×4; Arrow head length `max(18f, size*4)`, half-angle 0.45 rad; Text font size `size*6` sp-in-px, bold, with a 1.2×size outline in white (black when the text color is white). `renderEdited`: `ImageBitmap(crop.width, crop.height)` + `CanvasDrawScope().draw(density, Ltr, Canvas(bitmap), size) { drawEdits(image, ops, crop, tm) }`.

- [ ] **Step 4: Run tests → PASS.**

- [ ] **Step 5: Commit** `feat(page-editor): render edits to screen and full-size export`

---

### Task 3: Encoding and file name

**Files:**
- Create: `mangaworld/shared/src/commonMain/kotlin/com/programmersbox/manga/shared/pageeditor/PageImageEncoding.kt`
- Create: `mangaworld/shared/src/androidMain/kotlin/com/programmersbox/manga/shared/pageeditor/PageImageEncoding.android.kt`
- Create: `mangaworld/shared/src/jvmMain/kotlin/com/programmersbox/manga/shared/pageeditor/PageImageEncoding.jvm.kt`
- Create: `mangaworld/shared/src/iosMain/kotlin/com/programmersbox/manga/shared/pageeditor/PageImageEncoding.ios.kt`
- Test: `mangaworld/shared/src/jvmTest/kotlin/com/programmersbox/manga/shared/pageeditor/PageImageEncodingTest.kt`

**Interfaces:**
- Produces:
  ```kotlin
  enum class PageImageFormat(val label: String, val extension: String, val mimeType: String) {
      Png("PNG", "png", "image/png"), Jpeg("JPEG", "jpg", "image/jpeg"), Webp("WebP", "webp", "image/webp") }
  expect fun encodePageImage(image: ImageBitmap, format: PageImageFormat, quality: Int = 92): ByteArray
  fun pageFileName(title: String, chapterName: String?, pageIndex: Int, edited: Boolean): String  // no extension
  fun estimateBytes(width: Int, height: Int, format: PageImageFormat): Long  // w*h*0.42 / 0.12 / 0.08
  ```
- `pageFileName`: slug = runs of non `[A-Za-z0-9]` → `-`, trimmed of `-`, each part capped at 40 chars; result `"${slug(title)}_${slug(chapter)}_p${pageIndex+1}"` (chapter part omitted when null/blank), `_edit` appended when edited; empty title → `"page"`.

- [ ] **Step 1: Failing tests**

```kotlin
@Test fun png_magic() = assertContentEquals(byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte()), encodePageImage(img, PageImageFormat.Png).copyOf(4))
@Test fun jpeg_magic() = assertContentEquals(byteArrayOf(0xFF.toByte(), 0xD8.toByte()), encodePageImage(img, PageImageFormat.Jpeg).copyOf(2))
@Test fun webp_magic() { val b = encodePageImage(img, PageImageFormat.Webp); assertEquals("RIFF", b.decodeToString(0,4)); assertEquals("WEBP", b.decodeToString(8,12)) }
@Test fun file_name() = assertEquals("Hollow-Lantern_Chapter-112-The-Lantern_p14", pageFileName("Hollow Lantern", "Chapter 112: The Lantern", 13, false))
@Test fun file_name_edit_and_no_chapter() = assertEquals("Hollow-Lantern_p1_edit", pageFileName("Hollow Lantern!", null, 0, true))
@Test fun file_name_empty_title() = assertEquals("page_p3", pageFileName("  ", "", 2, false))
```

- [ ] **Step 2: Run, expect FAIL.**
- [ ] **Step 3: Implement.** JVM + iOS: `image.asSkiaBitmap()` → `org.jetbrains.skia.Image.makeFromBitmap(..)` → `encodeToData(EncodedImageFormat.PNG|JPEG|WEBP, quality)!!.bytes`. Android: `asAndroidBitmap().compress(PNG | JPEG | if (SDK_INT >= 30) WEBP_LOSSY else WEBP, quality, ByteArrayOutputStream)`.
- [ ] **Step 4: Run → PASS.** Also `./gradlew :mangaworld:shared:compileAndroidMain` (or the module's Android compile task) succeeds.
- [ ] **Step 5: Commit** `feat(page-editor): encode PNG/JPEG/WebP and build file names`

---

### Task 4: Platform share / copy

**Files:**
- Create: `mangaworld/shared/src/commonMain/kotlin/com/programmersbox/manga/shared/pageeditor/PageImageSharer.kt`
- Create: `.../androidMain/.../pageeditor/PageImageSharer.android.kt`
- Create: `.../jvmMain/.../pageeditor/PageImageSharer.jvm.kt`
- Create: `.../iosMain/.../pageeditor/PageImageSharer.ios.kt`
- Test: `mangaworld/shared/src/jvmTest/kotlin/com/programmersbox/manga/shared/pageeditor/ImageTransferableTest.kt`

**Interfaces:**
- Produces:
  ```kotlin
  interface PageImageSharer {
      /** "Share" on Android (system sheet), "Copy image" on desktop. */
      val shareLabel: String
      suspend fun share(image: ImageBitmap, fileName: String)
  }
  @Composable expect fun rememberPageImageSharer(): PageImageSharer
  // jvmMain, internal for the test:
  internal class ImageTransferable(val image: java.awt.Image) : Transferable
  ```
- Android: encode PNG on `Dispatchers.Default`, write to `context.filesDir/shared_pages/<fileName>.png` (delete older files in that folder first), URI via `FileProvider.getUriForFile(context, "${context.packageName}.provider", file)` (covered by `files-path name="internal_files" path="."` in `UIViews/src/main/res/xml/provider_paths.xml`), `ACTION_SEND` type `image/png`, `EXTRA_STREAM`, `FLAG_GRANT_READ_URI_PERMISSION`, `Intent.createChooser`. `shareLabel = "Share"`.
- JVM: `Toolkit.getDefaultToolkit().systemClipboard.setContents(ImageTransferable(image.toAwtImage()), null)` on `Dispatchers.IO`. `shareLabel = "Copy image"`.
- iOS: `shareLabel = "Share"`, `share` is a no-op (TODO comment).

- [ ] **Step 1: Failing test**: `ImageTransferable(BufferedImage(2,2,TYPE_INT_ARGB))` → `transferDataFlavors` contains `DataFlavor.imageFlavor`; `isDataFlavorSupported(DataFlavor.stringFlavor)` is false; `getTransferData(imageFlavor)` returns the same image; other flavor throws `UnsupportedFlavorException`.
- [ ] **Step 2: Run, expect FAIL. Step 3: Implement all actuals. Step 4: Run → PASS; Android compile passes.**
- [ ] **Step 5: Commit** `feat(page-editor): share on Android, copy image on desktop`

---

### Task 5: Editor UI

**Files:**
- Create: `mangaworld/shared/src/commonMain/kotlin/com/programmersbox/manga/shared/pageeditor/PageEditor.kt` (screen scaffold, top bar, discard dialog, keys)
- Create: `mangaworld/shared/src/commonMain/kotlin/com/programmersbox/manga/shared/pageeditor/EditorCanvas.kt` (fit-to-view canvas, gestures, crop overlay)
- Create: `mangaworld/shared/src/commonMain/kotlin/com/programmersbox/manga/shared/pageeditor/EditorTools.kt` (tool bar/rail, options strip/panel)
- Test: `mangaworld/shared/src/jvmTest/kotlin/com/programmersbox/manga/shared/pageeditor/PageEditorUiTest.kt`

**Interfaces:**
- Consumes: Tasks 1–2.
- Produces:
  ```kotlin
  @Composable fun PageEditor(
      image: ImageBitmap,
      pageNumber: Int,                 // 1-based, for the title "Page N"
      onSave: (PageEditorState) -> Unit,
      onShare: (PageEditorState) -> Unit,
      shareLabel: String,
      onClose: () -> Unit,
      modifier: Modifier = Modifier,
      state: PageEditorState = remember(image) { PageEditorState(IntSize(image.width, image.height)) },
  )
  ```
  Sizes shown are the decoded image's own pixels.
- Test tags: `"editor_close"`, `"editor_undo"`, `"editor_redo"`, `"editor_save"`, `"editor_share"`, `"editor_canvas"`, `"tool_<EditorTool.name>"`, `"aspect_<CropAspect.name>"`, `"crop_apply"`, `"crop_reset"`, `"discard_confirm"`, `"discard_keep"`.

Behavior (from spec; values in Global Constraints):
- Layout: `BoxWithConstraints` — width < 840.dp → Column(top bar, canvas weight 1, options strip, bottom tool row); else Row(left tool rail, canvas, 240.dp options panel). Same composables for both.
- Title "Page N"; subtitle "No edits" or "K edit(s) · W×H" from `state.crop`.
- Canvas: computes `src = if (tool == Crop) full else state.crop`, fits it into the available box, draws via `drawEdits` (Task 2) with `rememberTextMeasurer()`. Gestures via one `pointerInput(state.tool)`: Crop tool → corner handles (24.dp touch target) and move; Text → tap calls `placeText`; others → drag calls `begin/extend/end`. Pointer → image coords: `src.left + x / viewWidth * src.width`. Crop overlay: 62% black scrim outside, white 2.dp border, thirds grid, size label `"W × H"`.
- Options: Crop → aspect chips + Reset + Apply; Pen/Marker/Arrow → color swatches + size slider; Text → text field + swatches + slider; Eraser → note "Erases your marks only, never the page." + slider; Blur → note "Drag over a spoiler or a face to pixelate it."
- Close: no edits → `onClose()`; edits → `AlertDialog` "Discard edits?" / "Your K edit(s) on page N won't be kept." / Keep editing / Discard.
- Save/Share buttons call `state.applyCrop()` first (if in Crop), then `onSave(state)` / `onShare(state)`.
- Keys (`onPreviewKeyEvent` on the root, focus requested on open): C P M X T A B → tools; Cmd/Ctrl+Z undo; Cmd/Ctrl+Shift+Z redo; Cmd/Ctrl+S save; Enter apply crop; Esc close (same discard rule). Put the key → action mapping in a pure `fun editorKeyAction(key: Key, meta: Boolean, shift: Boolean): EditorKeyAction?` in `PageEditor.kt` and unit-test it.
- Back gesture: `BackHandler`-equivalent via `NavigationEventHandler` / existing reader pattern → same as Close.

- [ ] **Step 1: Failing UI tests** (`runComposeUiTest`, 200×300 white `ImageBitmap`):
  - `undo_disabled_until_edit`: undo `assertIsNotEnabled`; drag across `editor_canvas` (`performTouchInput { swipe(...) }`); undo `assertIsEnabled`; subtitle shows "1 edit".
  - `close_without_edits_calls_onClose_directly`.
  - `close_with_edits_asks_then_discards`: after a stroke, click close → `discard_confirm` exists; click it → onClose called once.
  - `keep_editing_keeps_edits`.
  - `crop_aspect_square_then_apply_updates_subtitle`: tool_Crop → aspect_Square → crop_apply → subtitle contains "200×200".
  - `editorKeyAction_maps_spec_keys` (pure): `Key.X` → Eraser, `(Key.Z, meta=true, shift=true)` → Redo, `Key.Enter` → ApplyCrop, `(Key.S, meta=true)` → Save, `Key.Q` → null.
- [ ] **Step 2: Run, expect FAIL. Step 3: Implement. Step 4: Run → PASS.**
- [ ] **Step 5: Commit** `feat(page-editor): editor screen with tools, crop overlay and keys`

---

### Task 6: Save and share flow

**Files:**
- Modify: `mangaworld/shared/build.gradle.kts` (commonMain: `implementation(commonLibs.filekit.core)`, `implementation(commonLibs.filekit.dialogs.compose)`)
- Create: `mangaworld/shared/src/commonMain/kotlin/com/programmersbox/manga/shared/pageeditor/SavePageSheet.kt`
- Create: `mangaworld/shared/src/commonMain/kotlin/com/programmersbox/manga/shared/pageeditor/PageExport.kt`
- Test: `mangaworld/shared/src/jvmTest/kotlin/com/programmersbox/manga/shared/pageeditor/PageExportTest.kt`

**Interfaces:**
- Consumes: Tasks 2–5.
- Produces:
  ```kotlin
  /** Renders and encodes off Main. */
  suspend fun exportPage(image: ImageBitmap, ops: List<EditOp>, crop: Rect, format: PageImageFormat, textMeasurer: TextMeasurer, density: Density): ByteArray
  /** Format sheet → system save dialog → write. [onSaved] gets the chosen file name; cancel leaves everything as is. */
  @Composable fun SavePageSheet(
      preview: ImageBitmap, edited: Boolean, editCount: Int, suggestedName: String,
      encode: suspend (PageImageFormat) -> ByteArray,
      onSaved: (fileName: String) -> Unit, onDismiss: () -> Unit,
      saveTo: suspend (bytes: ByteArray, file: PlatformFile) -> Unit = { b, f -> f.write(b) },
  )
  ```
- Sheet: `ModalBottomSheet(sheetState = rememberModalBottomSheetState(true))` under 840.dp, `AlertDialog`-style `Dialog` otherwise. Contents: preview (max 110.dp tall), `"W × H"`, `"<FORMAT> · about <size>"` from `estimateBytes` (KB, or MB with one decimal over 1024 KB), "K edit(s) baked in" / "Original, no edits", format chips PNG/JPEG/WebP (PNG default), note "Next you pick the folder and file name.", Cancel / **Choose location…**.
- Choose location → `rememberFileSaverLauncher(FileKitDialogSettings.createDefault())`, `launch(suggestedName = suggestedName, defaultExtension = format.extension)`. On non-null file: `encode(format)` on Default, `saveTo` on IO, then `onSaved(file.name)`. On null: write nothing and keep the sheet open so the user can retry or cancel. On write failure: `InAppNotifier.error("Couldn't save page", subtitle = message)`.
- Test tags: `"format_<PageImageFormat.name>"`, `"choose_location"`, `"save_cancel"`.

- [ ] **Step 1: Failing tests**
  - `exportPage_png_has_crop_size`: decode bytes back with `org.jetbrains.skia.Image.makeFromEncoded` → width/height equal crop.
  - `save_applies_pending_crop` (state-level): state in Crop with Square draft → the editor's save handler (extract as `fun PageEditorState.prepareExport(): Pair<List<EditOp>, Rect>` in `PageExport.kt`, which calls `applyCrop()` when tool == Crop) returns crop `Rect(0f,50f,200f,250f)` for a 200×300 image.
  - `estimate_label`: `sizeLabel(estimateBytes(1080, 1620, Png))` == `"about 718 KB"` and for `Webp` == `"about 137 KB"` (put `fun sizeLabel(bytes: Long): String` in `SavePageSheet.kt`).
  - `cancelled_picker_keeps_editor_open`: drive the post-picker handler directly — extract `suspend fun handlePickedFile(file: PlatformFile?, ...)`: with `null`, `saveTo` and `onSaved` are never called.
- [ ] **Step 2: Run, expect FAIL. Step 3: Implement. Step 4: Run → PASS.**
- [ ] **Step 5:** `CI=true ./gradlew ciModuleGraph --check` (external deps only; expect no change). If it reports a diff, regenerate and commit `ci/module-graph.json`.
- [ ] **Step 6: Commit** `feat(page-editor): save via system dialog, PNG/JPEG/WebP`

---

### Task 7: Reader entry points

**Files:**
- Create: `mangaworld/shared/src/commonMain/kotlin/com/programmersbox/manga/shared/reader/PageEditorEntry.kt` (page resolution, `PageActionsSheet`, `PageContextMenu`, `PageEditorHost` loading + overlay + save/share wiring)
- Modify: `mangaworld/shared/src/commonMain/kotlin/com/programmersbox/manga/shared/reader/ReaderCompose.kt:690-697` (add `onLongPress` to `zoomableWithScroll`; add secondary-click `pointerInput` on the same container; host state), `:441-480` (`ReaderKeyAction.EditPage`)
- Modify: `mangaworld/shared/src/commonMain/kotlin/com/programmersbox/manga/shared/reader/ReaderKeys.kt` (`EditPage` action on `Key.E`; `ReaderPlatformActions.showEditPageButton: Boolean`)
- Modify: `ReaderKeys.jvm.kt` (`showEditPageButton = true`; add `ShortcutEntry(listOf("E"), "Edit page")`), `ReaderKeys.android.kt` / `ReaderKeys.ios.kt` (`false`)
- Modify: `mangaworld/shared/src/commonMain/kotlin/com/programmersbox/manga/shared/reader/AppBars.kt:92-135` (`ReaderTopBar` gains `onEditPageClick: (() -> Unit)? = null`; pencil `Icons.Default.Edit`, contentDescription "Edit page", shown when non-null)
- Test: `mangaworld/shared/src/jvmTest/kotlin/com/programmersbox/manga/shared/reader/PageEditorEntryTest.kt`
- Test: `mangaworld/shared/src/jvmTest/kotlin/com/programmersbox/manga/shared/reader/ReaderKeysTest.kt` (add case)

**Interfaces:**
- Consumes: `PageEditor`, `SavePageSheet`, `exportPage`, `rememberPageImageSharer`, `pageFileName` (Tasks 3–6); `ReadViewModel.pageItems`, `.headers`, `.title`, `.chapterName(index)`; `listState`, `pagerState`, `curlState`.
- Produces:
  ```kotlin
  data class VisibleItem(val index: Int, val offset: Int, val size: Int)
  /** Index of the item under [y] (container px), or null over a gap. */
  fun itemIndexAt(y: Float, items: List<VisibleItem>, viewportStartOffset: Int): Int?
  /** Item with the most visible pixels; ties → first. */
  fun mostVisibleIndex(items: List<VisibleItem>, viewportStart: Int, viewportEnd: Int): Int?
  /** pageItems[index] as a Page, or null for transitions / out of range. */
  fun List<PageItem>.pageAt(index: Int?): PageItem.Page?
  enum class PageMenuStyle { Sheet, Menu }
  data class PageMenuRequest(val page: PageItem.Page, val anchor: Offset, val style: PageMenuStyle)
  data class PageEditRequest(val page: PageItem.Page, val origin: TransformOrigin, val mode: PageEditMode)
  enum class PageEditMode { Edit, SaveOriginal, ShareOriginal, CopyOriginal }
  ```
- Resolution (inside callbacks only): List → `itemIndexAt(pos.y, listState.layoutInfo.visibleItemsInfo.map { VisibleItem(it.index, it.offset, it.size) }, listState.layoutInfo.viewportStartOffset)` for press/right-click, `mostVisibleIndex(...)` for pencil/`E`; Pager/Flip → `pagerState.currentPage` mapped through the same list the view uses (Pager: `pageItems`; Flip/Curl: current-chapter `PageItem.Page`s in order); Curl → `curlState.current`. In container px, item `i` covers `[offset - viewportStartOffset, offset - viewportStartOffset + size)`. If the zoom scale is not 1, use `mostVisibleIndex` instead of `itemIndexAt`.
- Long-press (`zoomableWithScroll(onLongPress = …)`) → `PageMenuRequest(style = Sheet)`. Secondary press (`awaitPointerEventScope`, `PointerEventPass.Initial`, `event.type == Press && event.buttons.isSecondaryPressed`) → `style = Menu`, consumed. `E` key / pencil → `PageEditRequest(mode = Edit, origin = Center)` directly.
- Sheet: `ModalBottomSheet(rememberModalBottomSheetState(true))` with 54×81.dp Kamel thumbnail, "Page N of M", "<title> · <chapter>", actions **Edit & save** (filled), **Share page**, **Save original**. Menu: `DropdownMenu` at the anchor offset with **Edit page…** (`E`), **Save page as…**, **Copy image** — Copy only on desktop (`platformActions.showEditPageButton`); on Android the menu shows **Share page** instead.
- `PageEditorHost(request, vm, onDone)`: loads the page with Kamel `loadImageBitmapResource(url, config with vm.headers)` inside `withContext(Dispatchers.Default)`; while loading shows a centered `CircularWavyProgressIndicator` over a 40% scrim; on `Resource.Failure` → `InAppNotifier.error("Couldn't open page N", subtitle = message)` and `onDone()`. On success per mode: Edit → `AnimatedVisibility(scaleIn(transformOrigin = request.origin, initialScale = .85f) + fadeIn, exit = scaleOut(...) + fadeOut)` around `PageEditor`; SaveOriginal → `SavePageSheet` with no ops; Share/CopyOriginal → `sharer.share(image, name)` then `onDone()`. Saved → close editor, `InAppNotifier.success("Saved $fileName")`. Desktop copy → `success("Copied page N")`.
- Reader keys must not fire while the editor is open: `onReaderKey` returns false when a request is active.

- [ ] **Step 1: Failing tests**
  - `itemIndexAt_picks_item_under_pointer`: items `[(0,0,500),(1,520,500)]`, start 0 → y=10 → 0; y=600 → 1.
  - `pageAt_returns_null_for_transition_and_gap`: y=510 (gap) → `itemIndexAt` null; `listOf(ChapterTransition(1,0)).pageAt(0)` → null; `pageAt(null)` → null; `pageAt(99)` → null.
  - `itemIndexAt_accounts_for_content_padding`: start offset −100 (top padding 100), items `[(0,0,500)]` → y=50 → null, y=150 → 0.
  - `mostVisibleIndex_prefers_larger_visible_part`: viewport 0..1000, items `[(0,-400,500),(1,120,500),(2,640,500)]` → 1.
  - `readerKeyAction_E_is_EditPage` in `ReaderKeysTest`; and Cmd+E → null.
  - `openEditor_load_failure_shows_error_and_no_editor`: `PageEditorHost` with an injected `load: suspend (String) -> Result<ImageBitmap>` returning failure and a fake `InAppNotifier` → `onDone` called once, an error banner recorded, `editor_canvas` does not exist. (Give `PageEditorHost` a `load` parameter defaulting to the Kamel loader for this.)
- [ ] **Step 2: Run, expect FAIL. Step 3: Implement. Step 4: Run** `./gradlew :mangaworld:shared:jvmTest` → all PASS (whole module, to catch reader regressions).
- [ ] **Step 5: Commit** `feat(reader): open the page editor from long-press, right-click, pencil and E`

---

### Task 8: Build and hands-on verification

**Files:** none new (fixes only, each committed with what it fixes).

- [ ] **Step 1:** `./gradlew :mangaworld:assembleNoFirebaseDebug :mangaworld:desktop:compileKotlinJvm` → BUILD SUCCESSFUL.
- [ ] **Step 2: Android device check** (`adb devices -l`; ask the user which serial if more than one). Install with `adb -s <serial> install -r mangaworld/build/outputs/apk/noFirebase/debug/*.apk`. Before installing, diff Room versions with the main checkout (worktree DB-version rule). Open any chapter, then verify and screenshot (`adb -s <serial> exec-out screencap -p > …`): tap toggles bars; hold → sheet; Edit & save → editor; draw, crop 1:1, blur, text, undo/redo; Close → discard dialog; Save → format sheet → SAF picker → pick a folder → banner; file exists (`adb shell ls` the chosen folder); Share page → chooser shows the image; Save original.
- [ ] **Step 3: Desktop check** `./gradlew :mangaworld:desktop:run`: right-click → menu at pointer; Copy image (paste into an image app); pencil and `E` in List mode open the most visible page; editor keys C P M X T A B, ⌘Z/⇧⌘Z, ⌘S, Enter, Esc; Save → native dialog → file written; window narrower than 840 dp switches to the bottom tool layout.
- [ ] **Step 4: Performance check**: before installing the new APK in Step 2, on the existing install run `adb -s <serial> shell dumpsys gfxinfo com.programmersbox.mangaworld.noFirebase.debug reset`, scroll a chapter in List mode for ~10 s, then `dumpsys gfxinfo …` and note "Janky frames". Repeat on the new build with the same chapter. Janky-frame percentage must not rise by more than 1 point.
- [ ] **Step 5: Commit** any fixes; report results with screenshots to the user.
