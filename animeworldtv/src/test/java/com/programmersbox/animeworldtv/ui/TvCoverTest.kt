package com.programmersbox.animeworldtv.ui

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class TvCoverTest {

    private fun cover(color: Int) = Bitmap.createBitmap(32, 48, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }

    @Test
    fun a_bright_cover_still_gives_a_background_that_white_text_reads_on() = runBlocking {
        val colors = cover(0xFFFFD24A.toInt()).asImageBitmap().coverColors()!!
        // 1.05 / (0.05 + 0.05) is a contrast of 10:1
        assertTrue("${colors.wash.luminance()}", colors.wash.luminance() <= .0501f)
        assertTrue(colors.wash.red > colors.wash.blue)
    }

    /** What is behind the text at the worst place of the page: the middle of the glow, with all of the wash below it. */
    @Test
    fun every_text_reads_on_the_colors_of_every_cover() = runBlocking {
        val covers = listOf(0xFFFFFFFF, 0xFFFFFF00, 0xFF00FFFF, 0xFF00FF00, 0xFFFFD24A, 0xFFFF0000, 0xFF8888FF, 0xFF000000)
        val looks = everyLook()
        var checked = 0
        for (color in covers) {
            // Some have no colors to take, and leave the page as it is
            val (wash, glow) = cover(color.toInt()).asImageBitmap().coverColors() ?: continue
            checked++
            val behind = glow.copy(alpha = GLOW_ALPHA).compositeOver(wash)
            for ((name, colors) in looks) {
                val row = Color.White.copy(alpha = .07f).compositeOver(behind)
                val button = Color.White.copy(alpha = .14f).compositeOver(behind)
                val chip = Color.White.copy(alpha = .1f).compositeOver(behind)
                val texts = listOf(
                    colors.onSurface to button,
                    colors.onSurface to chip,
                    colors.onBackground to behind,
                    colors.onSurfaceVariant to behind,
                    colors.onSurface to row,
                    colors.onSurface.copy(alpha = .75f).compositeOver(row) to row,
                )
                texts.forEachIndexed { index, (text, place) ->
                    val contrast = contrast(text, place)
                    assertTrue("${color.toString(16)}, $name, $index: $contrast", contrast >= 4.5f)
                }
            }
        }
        assertTrue("$checked", checked >= 5)
    }
}
