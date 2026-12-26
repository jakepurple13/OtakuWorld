package com.programmersbox.animeworldtv.ui

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.ui.graphics.asImageBitmap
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
        // 1.05 / (0.1 + 0.05) is a contrast of 7:1
        assertTrue("${colors.wash.luminance()}", colors.wash.luminance() <= .1f)
        assertTrue(colors.wash.red > colors.wash.blue)
    }
}
