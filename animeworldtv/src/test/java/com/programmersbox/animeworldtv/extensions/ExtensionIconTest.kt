package com.programmersbox.animeworldtv.extensions

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.tv.material3.LocalContentColor
import com.programmersbox.animeworldtv.ui.TvTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, sdk = [34], qualifiers = "w960dp-h540dp-land-television-notouch")
class ExtensionIconTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private fun has(color: Color): Boolean {
        val pixels = compose.onNodeWithTag("icon").captureToImage().toPixelMap()
        return (0 until pixels.width).any { x -> (0 until pixels.height).any { y -> pixels[x, y] == color } }
    }

    // Nothing is behind this address
    @Test
    fun an_icon_that_does_not_load_has_the_color_of_the_row() {
        var color by mutableStateOf(Color.Red)
        compose.setContent {
            TvTheme {
                CompositionLocalProvider(LocalContentColor provides color) {
                    Box(Modifier.testTag("icon")) { ExtensionIcon("file:///nowhere/icon.png") }
                }
            }
        }
        compose.waitUntil(10_000) { has(Color.Red) }
        // As when the row gets focus
        color = Color.Blue
        compose.waitUntil(10_000) { has(Color.Blue) }
        assertTrue(!has(Color.Red))
    }
}
