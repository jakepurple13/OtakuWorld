package com.programmersbox.animeworldtv.ui

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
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
import androidx.tv.material3.Switch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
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
    qualifiers = "w960dp-h540dp-land-television-notouch",
)
class TvSwitchTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @Composable
    private fun EveryState(tag: String, switch: @Composable (checked: Boolean, enabled: Boolean) -> Unit) = Column(Modifier.testTag(tag)) {
        for (checked in listOf(true, false)) for (enabled in listOf(true, false)) switch(checked, enabled)
    }

    /** As one of the library that never had other colors. */
    @Test
    fun follows_the_theme() {
        val blue = tvColors(TvThemeColor.Blue, Color.Black, amoled = true)
        var colors by mutableStateOf(tvColors(TvThemeColor.Green, Color.Black, amoled = false))
        compose.setContent {
            Row {
                TvTheme(colors) { EveryState("ours") { checked, enabled -> TvSwitch(checked, enabled) } }
                TvTheme(blue) { EveryState("new") { checked, enabled -> Switch(checked, onCheckedChange = null, enabled = enabled) } }
            }
        }
        fun pixels(tag: String) = compose.onNodeWithTag(tag).captureToImage().toPixelMap().let { map ->
            (0 until map.height).flatMap { y -> (0 until map.width).map { x -> map[x, y] } }
        }
        assertNotEquals(pixels("new"), pixels("ours"))
        colors = blue
        compose.waitForIdle()
        assertEquals(pixels("new").toSet(), pixels("ours").toSet())
        assertEquals(pixels("new"), pixels("ours"))
    }
}
