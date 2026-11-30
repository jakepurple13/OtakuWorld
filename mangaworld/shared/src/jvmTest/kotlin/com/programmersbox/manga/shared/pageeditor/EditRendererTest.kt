package com.programmersbox.manga.shared.pageeditor

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.toPixelMap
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
}
