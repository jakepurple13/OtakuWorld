package com.programmersbox.animeworldtv.ui

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.programmersbox.animeworldtv.press
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    application = Application::class,
    sdk = [34],
    qualifiers = "w960dp-h540dp-land-television-xhdpi-notouch",
)
class TvCardBorderTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    /** How many pixels at the left edge of the focused card are pure white, halfway down its cover. */
    private fun borderWidth(coverHeight: Float): Int {
        val card = compose.onNode(isFocused()).getBoundsInRoot()
        val pixels = compose.onRoot().captureToImage().toPixelMap()
        val density = compose.density.density
        val y = ((card.top.value + coverHeight / 2) * density).toInt()
        val edge = (card.left.value * density).toInt()
        return (edge - 30..edge + 30).count { x -> pixels[x, y].run { red == 1f && green == 1f && blue == 1f } }
    }

    @Test
    fun both_kinds_of_card_have_the_same_white_border() {
        compose.setContent {
            TvTheme {
                Row(Modifier.padding(60.dp)) {
                    TvCoverCard("", "", emptyMap(), onClick = {}, onHold = {}, modifier = Modifier.padding(end = 60.dp))
                    TvWideCard("", "", "", emptyMap(), progress = null, onClick = {}, onHold = {})
                }
            }
        }
        compose.press(Key.DirectionRight)
        val cover = borderWidth(TvCardSize.Normal.cover.height.value)
        compose.press(Key.DirectionRight)
        val wide = borderWidth(TvCardSize.Normal.wide.height.value)

        // 2.5 dp, which is 5 pixels, and what growing adds
        assertEquals("cover", 5f, cover.toFloat(), 1f)
        assertEquals("wide", cover.toFloat(), wide.toFloat(), 1f)
    }
}
