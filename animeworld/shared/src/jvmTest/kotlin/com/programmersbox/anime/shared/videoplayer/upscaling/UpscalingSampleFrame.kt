package com.programmersbox.anime.shared.videoplayer.upscaling

import org.jetbrains.skia.Canvas
import org.jetbrains.skia.Font
import org.jetbrains.skia.FontMgr
import org.jetbrains.skia.FontStyle
import org.jetbrains.skia.Image
import org.jetbrains.skia.Paint
import org.jetbrains.skia.PaintMode
import org.jetbrains.skia.PaintStrokeCap
import org.jetbrains.skia.PaintStrokeJoin
import org.jetbrains.skia.Path
import org.jetbrains.skia.PathBuilder
import org.jetbrains.skia.Rect
import org.jetbrains.skia.Surface
import org.jetbrains.skia.TextLine
import org.jetbrains.skia.Typeface
import kotlin.math.sin

/** Sample anime-style frame (same composition as the settings mockup's `scene()`), 192x108 units. */
object UpscalingSampleFrame {
    private const val UNITS_W = 192f
    private const val UNITS_H = 108f

    fun draw(width: Int = 320, height: Int = 180): Image {
        val surface = Surface.makeRasterN32Premul(width, height)
        val canvas = surface.canvas
        canvas.scale(width / UNITS_W, height / UNITS_H)
        Scene(canvas).draw()
        return surface.makeImageSnapshot()
    }

    private class Scene(val c: Canvas) {
        val ink = 0xFF1B2030.toInt()

        fun lerp(a: Int, b: Int, t: Float): Int {
            fun ch(sh: Int) = (((a shr sh) and 0xFF) + ((((b shr sh) and 0xFF) - ((a shr sh) and 0xFF)) * t)).toInt()
            return (0xFF shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
        }

        fun fill(color: Int) = Paint().apply { this.color = color; isAntiAlias = true }
        fun line(w: Float) = Paint().apply {
            color = ink; mode = PaintMode.STROKE; strokeWidth = w; isAntiAlias = true
            strokeJoin = PaintStrokeJoin.ROUND; strokeCap = PaintStrokeCap.ROUND
        }

        fun shape(path: Path, color: Int, w: Float? = 1f) {
            c.drawPath(path, fill(color))
            if (w != null) c.drawPath(path, line(w))
        }

        fun rect(x: Float, y: Float, w: Float, h: Float, color: Int, lw: Float = 1f) {
            val r = Rect.makeXYWH(x, y, w, h)
            c.drawRect(r, fill(color))
            c.drawRect(r, line(lw))
        }

        fun wire(x0: Float, y0: Float, cx: Float, cy: Float, x1: Float, y1: Float, w: Float) {
            val p = PathBuilder().moveTo(x0, y0).quadTo(cx, cy, x1, y1).detach()
            c.drawPath(p, line(w))
        }

        fun draw() {
            // sky gradient as thin strips (Skia's gradient API differs across skiko versions)
            var sy = 0f
            while (sy < UNITS_H) {
                val t = (sy / 80f).coerceIn(0f, 1f)
                c.drawRect(Rect.makeXYWH(0f, sy, UNITS_W, UNITS_H - sy), fill(lerp(0xFF79C6F5.toInt(), 0xFFE4F5FF.toInt(), t)))
                sy += 0.25f
            }
            // clouds
            listOf(
                floatArrayOf(38f, 20f, 15f, 6f), floatArrayOf(56f, 15f, 11f, 6f),
                floatArrayOf(150f, 24f, 18f, 7f), floatArrayOf(168f, 19f, 9f, 5f),
            ).forEach { (x, y, rx, ry) ->
                val r = Rect.makeLTRB(x - rx, y - ry, x + rx, y + ry)
                c.drawOval(r, fill(0xFFFFFFFF.toInt()))
                c.drawOval(r, line(0.7f))
            }
            // birds
            listOf(92f to 18f, 100f to 14f, 106f to 20f).forEach { (x, y) ->
                val p = PathBuilder().moveTo(x - 3, y - 1.5f).quadTo(x - 1.4f, y - 1.6f, x, y).quadTo(x + 1.4f, y - 1.6f, x + 3, y - 1.5f).detach()
                c.drawPath(p, line(0.6f))
            }
            // mountains
            val mountains = PathBuilder().moveTo(0f, 70f).lineTo(30f, 44f).lineTo(55f, 60f).lineTo(85f, 36f).lineTo(118f, 62f)
                .lineTo(150f, 46f).lineTo(192f, 66f).lineTo(192f, 108f).lineTo(0f, 108f).closePath().detach()
            shape(mountains, 0xFF8AA6D8.toInt())
            val snow = PathBuilder().moveTo(85f, 36f).lineTo(78f, 44f).lineTo(84f, 42f).lineTo(90f, 45f).lineTo(93f, 42f).closePath().detach()
            shape(snow, 0xFFF2F6FF.toInt(), 0.7f)
            // hill
            val hill = PathBuilder().moveTo(0f, 82f).quadTo(90f, 66f, 192f, 76f).lineTo(192f, 108f).lineTo(0f, 108f).closePath().detach()
            shape(hill, 0xFF76C473.toInt())
            val hill2 = PathBuilder().moveTo(0f, 96f).quadTo(100f, 86f, 192f, 94f).lineTo(192f, 108f).lineTo(0f, 108f).closePath().detach()
            shape(hill2, 0xFF5EAE5F.toInt(), null)
            var x = 4f
            while (x < 120f) {
                val y = 82f - x * 0.12f + sin(x.toDouble()).toFloat() * 0.6f
                val p = PathBuilder().moveTo(x, y + 4).lineTo(x + 1.2f, y + 0.5f).moveTo(x + 2, y + 4).lineTo(x + 2.6f, y + 1.5f).detach()
                c.drawPath(p, line(0.5f))
                x += 7f
            }
            // torii
            val red = 0xFFD8433A.toInt()
            rect(136f, 44f, 4f, 52f, red); rect(164f, 44f, 4f, 52f, red)
            rect(130f, 50f, 44f, 3.5f, red)
            val top = PathBuilder().moveTo(122f, 39f).quadTo(152f, 43f, 182f, 39f).lineTo(180f, 44.5f).quadTo(152f, 47f, 124f, 44.5f).closePath().detach()
            shape(top, red)
            rect(150f, 44.5f, 4f, 5.5f, 0xFF2A2A33.toInt(), 0.6f)
            // pole + power lines
            val wood = 0xFF7A6250.toInt()
            rect(55f, 28f, 2.4f, 62f, wood); rect(50f, 32f, 12.5f, 1.8f, wood)
            wire(0f, 38f, 28f, 42f, 51f, 33f, 0.55f)
            wire(61.5f, 33f, 128f, 44f, 192f, 36f, 0.55f)
            wire(0f, 44f, 30f, 48f, 52f, 34f, 0.45f)
            wire(61f, 34f, 128f, 50f, 192f, 42f, 0.45f)
            // sign
            rect(37f, 61f, 2f, 22f, 0xFF8B6C52.toInt())
            rect(26f, 48f, 24f, 13.5f, 0xFFFFF6E2.toInt())
            val typeface: Typeface = FontMgr.default.matchFamilyStyle(null, FontStyle.BOLD) ?: Typeface.makeEmpty()
            val line = TextLine.make("EP 3", Font(typeface, 8.2f))
            c.drawTextLine(line, 38f - line.width / 2f, 55f + line.capHeight / 2f, fill(ink))
        }
    }
}
