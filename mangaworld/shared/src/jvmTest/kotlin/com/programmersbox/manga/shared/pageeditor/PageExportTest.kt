package com.programmersbox.manga.shared.pageeditor

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class PageExportTest {
    private fun white(w: Int, h: Int): ImageBitmap = ImageBitmap(w, h).also {
        Canvas(it).drawRect(0f, 0f, w.toFloat(), h.toFloat(), Paint().apply { color = Color.White })
    }

    @Test
    fun exportPage_png_has_crop_size() = runComposeUiTest {
        lateinit var tm: TextMeasurer
        setContent { tm = rememberTextMeasurer() }
        waitForIdle()
        val bytes = runBlocking {
            exportPage(white(800, 1200), emptyList(), Rect(0f, 200f, 800f, 1000f), PageImageFormat.Png, tm, Density(1f))
        }
        val decoded = org.jetbrains.skia.Image.makeFromEncoded(bytes)
        assertEquals(800, decoded.width)
        assertEquals(800, decoded.height)
    }

    @Test
    fun save_applies_pending_crop() {
        val s = PageEditorState(IntSize(200, 300))
        s.selectTool(EditorTool.Crop)
        s.selectAspect(CropAspect.Square)
        val (_, crop) = s.prepareExport()
        assertEquals(Rect(0f, 50f, 200f, 250f), crop)
    }

    @Test
    fun estimate_label() {
        assertEquals("about 718 KB", sizeLabel(estimateBytes(1080, 1620, PageImageFormat.Png)))
        assertEquals("about 137 KB", sizeLabel(estimateBytes(1080, 1620, PageImageFormat.Webp)))
    }

    @Test
    fun cancelled_picker_keeps_editor_open() = runTest {
        var called = false
        val saved = handlePickedFile(
            file = null,
            format = PageImageFormat.Png,
            encode = { called = true; ByteArray(0) },
            saveTo = { _, _ -> called = true },
            onSaved = { called = true },
        )
        assertFalse(saved)
        assertFalse(called)
    }

    @Test
    fun picked_file_encodes_saves_then_reports() = runTest {
        val file = java.io.File.createTempFile("page", ".png")
        val events = mutableListOf<String>()
        val saved = handlePickedFile(
            file = io.github.vinceglb.filekit.PlatformFile(file),
            format = PageImageFormat.Png,
            encode = { events += "encode"; byteArrayOf(1) },
            saveTo = { _, _ -> events += "save" },
            onSaved = { events += "saved:$it" },
        )
        assertTrue(saved)
        assertEquals(listOf("encode", "save", "saved:${file.name}"), events)
        file.delete()
    }

    @Test
    fun failing_save_propagates_without_onSaved() = runTest {
        val file = java.io.File.createTempFile("page", ".png")
        var reported = false
        assertFailsWith<IllegalStateException> {
            handlePickedFile(
                file = io.github.vinceglb.filekit.PlatformFile(file),
                format = PageImageFormat.Png,
                encode = { byteArrayOf(1) },
                saveTo = { _, _ -> error("disk full") },
                onSaved = { reported = true },
            )
        }
        assertFalse(reported)
        file.delete()
    }

    @Test
    fun size_label_megabytes() {
        assertEquals("about 1.9 MB", sizeLabel(2_000_000))
    }
}
