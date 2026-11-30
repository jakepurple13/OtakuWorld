package com.programmersbox.manga.shared.pageeditor

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class EditRendererTest {
    private lateinit var tm: TextMeasurer
    private val d = Density(1f)
    private val full = Rect(0f, 0f, 100f, 100f)
    private val sameLine = listOf(Offset(10f, 50f), Offset(90f, 50f))

    private fun white(w: Int, h: Int): ImageBitmap = ImageBitmap(w, h).also {
        Canvas(it).drawRect(0f, 0f, w.toFloat(), h.toFloat(), Paint().apply { color = Color.White })
    }

    private fun withMeasurer(body: () -> Unit) = runComposeUiTest {
        setContent { tm = rememberTextMeasurer() }
        waitForIdle()
        body()
    }

    private fun stroke(color: Color) = EditOp.Stroke(EditorTool.Pen, color, 10f, sameLine)

    @Test
    fun fractional_crop_exports_exact_source_pixels() = withMeasurer {
        val checker = ImageBitmap(200, 200).also { bmp ->
            val c = Canvas(bmp)
            for (x in 0 until 200) for (y in 0 until 200) {
                val color = if ((x + y) % 2 == 0) Color.Black else Color.White
                c.drawRect(x.toFloat(), y.toFloat(), x + 1f, y + 1f, Paint().apply { this.color = color })
            }
        }
        val state = PageEditorState(IntSize(200, 200))
        state.selectTool(EditorTool.Crop)
        state.cropDraft = Rect(10.4f, 20.6f, 110.7f, 120.3f)
        val (ops, crop) = state.prepareExport()
        assertEquals(Rect(10f, 21f, 110f, 121f), crop)
        val out = renderEdited(checker, ops, crop, tm, d).toPixelMap()
        val src = checker.toPixelMap()
        assertEquals(IntSize(100, 100), IntSize(out.width, out.height))
        for (x in 0 until 100) for (y in 0 until 100) {
            assertEquals(src[10 + x, 21 + y], out[x, y], "pixel $x,$y")
        }
    }

    @Test
    fun export_size_equals_crop() = withMeasurer {
        val out = renderEdited(white(800, 1200), emptyList(), Rect(0f, 200f, 800f, 1000f), tm, d)
        assertEquals(IntSize(800, 800), IntSize(out.width, out.height))
    }

    @Test
    fun pen_stroke_colors_pixels() = withMeasurer {
        val out = renderEdited(white(100, 100), listOf(stroke(Color.Red)), full, tm, d)
        assertEquals(Color.Red, out.toPixelMap()[50, 50])
    }

    @Test
    fun eraser_removes_marks_not_page() = withMeasurer {
        val ops = listOf(stroke(Color.Red), EditOp.Stroke(EditorTool.Eraser, Color.Unspecified, 10f, sameLine))
        val out = renderEdited(white(100, 100), ops, full, tm, d).toPixelMap()
        assertEquals(Color.White, out[50, 50])
    }

    @Test
    fun blur_pixelates_region() = withMeasurer {
        val checker = ImageBitmap(100, 100).also { bmp ->
            val c = Canvas(bmp)
            for (x in 0 until 100) for (y in 0 until 100) {
                val color = if ((x + y) % 2 == 0) Color.Black else Color.White
                c.drawRect(x.toFloat(), y.toFloat(), x + 1f, y + 1f, Paint().apply { this.color = color })
            }
        }
        val before = checker.toPixelMap()
        assertNotEquals(before[0, 0], before[1, 0])
        val out = renderEdited(checker, listOf(EditOp.Blur(Rect(0f, 0f, 28f, 28f))), full, tm, d).toPixelMap()
        assertEquals(out[0, 0], out[1, 0])
    }

    @Test
    fun marker_is_translucent() = withMeasurer {
        val op = EditOp.Stroke(EditorTool.Marker, Color.Red, 10f, sameLine)
        val p = renderEdited(white(100, 100), listOf(op), full, tm, d).toPixelMap()[50, 50]
        assertEquals(1f, p.red, 0.02f)
        assertEquals(0.62f, p.green, 0.02f)
        assertTrue(p.alpha > 0.99f)
    }

    @Test
    fun render_tall_image_keeps_full_size() = withMeasurer {
        val out = renderEdited(white(800, 12000), emptyList(), Rect(0f, 0f, 800f, 12000f), tm, d)
        assertEquals(12000, out.height)
    }

    private fun fill(w: Int, h: Int, color: Color, rect: Rect? = null, base: ImageBitmap? = null): ImageBitmap =
        (base ?: ImageBitmap(w, h)).also {
            val r = rect ?: Rect(0f, 0f, w.toFloat(), h.toFloat())
            Canvas(it).drawRect(r.left, r.top, r.right, r.bottom, Paint().apply { this.color = color })
        }

    private fun drawInto(
        image: ImageBitmap, ops: List<EditOp>, src: Rect, w: Int, h: Int, cache: BlurCache? = null,
    ): PixelMap {
        val out = ImageBitmap(w, h)
        CanvasDrawScope().draw(d, LayoutDirection.Ltr, Canvas(out), Size(w.toFloat(), h.toFloat())) {
            drawEdits(image, ops, src, tm, cache)
        }
        return out.toPixelMap()
    }

    @Test
    fun preview_scales_larger_src_into_smaller_scope() = withMeasurer {
        val img = fill(200, 300, Color.White)
        fill(200, 300, Color.Blue, Rect(100f, 0f, 200f, 300f), img)
        val out = drawInto(img, emptyList(), Rect(0f, 0f, 200f, 300f), 100, 150)
        assertEquals(Color.Blue, out[75, 75])
        assertEquals(Color.White, out[25, 75])
    }

    @Test
    fun crop_offset_shows_only_cropped_region() = withMeasurer {
        val img = fill(200, 200, Color.Blue)
        fill(200, 200, Color.Red, Rect(50f, 50f, 150f, 150f), img)
        val out = drawInto(img, emptyList(), Rect(50f, 50f, 150f, 150f), 100, 100)
        for ((x, y) in listOf(0 to 0, 99 to 0, 0 to 99, 99 to 99, 50 to 50)) assertEquals(Color.Red, out[x, y])
    }

    @Test
    fun arrow_and_text_render_their_color() = withMeasurer {
        val arrow = EditOp.Arrow(Offset(10f, 50f), Offset(90f, 50f), Color.Red, 6f)
        assertEquals(Color.Red, drawInto(white(100, 100), listOf(arrow), full, 100, 100)[50, 50])
        val text = EditOp.Text(Offset(10f, 10f), "H", Color.Red, 6f)
        val px = drawInto(white(100, 100), listOf(text), full, 100, 100)
        val found = (0 until 100).any { y -> (0 until 100).any { x -> px[x, y].let { it.red > 0.9f && it.green < 0.4f } } }
        assertTrue(found, "expected a red text pixel")
    }

    @Test
    fun blur_cache_reuses_entry() = withMeasurer {
        val img = white(100, 100)
        val cache = BlurCache()
        val ops = listOf(EditOp.Blur(Rect(0f, 0f, 28f, 28f)))
        drawInto(img, ops, full, 100, 100, cache)
        val first = cache.getOrCreate(img, Rect(0f, 0f, 28f, 28f)) { null }
        drawInto(img, ops, full, 100, 100, cache)
        assertEquals(1, cache.size)
        assertTrue(first === cache.getOrCreate(img, Rect(0f, 0f, 28f, 28f)) { null })
    }
}
