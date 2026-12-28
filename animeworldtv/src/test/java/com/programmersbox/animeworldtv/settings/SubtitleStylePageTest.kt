package com.programmersbox.animeworldtv.settings

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.unit.dp
import androidx.media3.ui.SubtitleView
import com.programmersbox.anime.shared.subtitles.InMemorySubtitleSettingsRepository
import com.programmersbox.anime.shared.subtitles.SubtitleColor
import com.programmersbox.anime.shared.subtitles.SubtitleEdge
import com.programmersbox.anime.shared.subtitles.SubtitleFont
import com.programmersbox.anime.shared.subtitles.SubtitleStyle
import com.programmersbox.animeworldtv.WithNotifier
import com.programmersbox.animeworldtv.press
import com.programmersbox.animeworldtv.pressBack
import com.programmersbox.animeworldtv.ui.TvSizes
import com.programmersbox.animeworldtv.ui.TvTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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
class SubtitleStylePageTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val repository = InMemorySubtitleSettingsRepository()
    private fun style() = runBlocking { repository.style.first() }

    private fun show() {
        compose.setContent { WithNotifier { TvTheme { SubtitleStylePage(repository) } } }
        compose.waitForIdle()
    }

    private fun row(text: String) = compose.onNode(hasText(text) and hasClickAction())
    /** The one in the panel. The row that opened it shows the choice too. */
    private fun option(text: String) = compose.onAllNodes(hasText(text) and hasClickAction()).onLast()
    private fun hasFocus(text: String) = compose.onAllNodes(isFocused() and hasText(text)).fetchSemanticsNodes().isNotEmpty()

    /** Moves down to the row with [text]. */
    private fun goTo(text: String) {
        repeat(12) { if (!hasFocus(text)) compose.press(Key.DirectionDown) }
        compose.onNode(isFocused()).assert(hasText(text))
    }

    /** Chooses [option] in the panel behind [title]. Focus has to be back on the row after that. */
    private fun pick(title: String, option: String) {
        goTo(title)
        compose.press(Key.DirectionCenter)
        repeat(8) { compose.press(Key.DirectionUp) }
        goTo(option)
        compose.press(Key.DirectionCenter)
        row(title).assertIsFocused().assert(hasText(option))
    }

    private fun View.find(): SubtitleView? = this as? SubtitleView
        ?: (this as? ViewGroup)?.let { group -> (0 until group.childCount).firstNotNullOfOrNull { group.getChildAt(it).find() } }

    /** The pixels of the line alone, without what is behind it. */
    private fun line(): List<Int> = compose.runOnIdle {
        val view = compose.activity.window.decorView.find()!!
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        IntArray(view.width * view.height).also { bitmap.getPixels(it, 0, view.width, 0, 0, view.width, view.height) }.asList()
    }

    @Test
    fun every_style_option() {
        show()
        row("Size").assertIsFocused().assert(hasText("100%"))
        compose.press(Key.DirectionRight, times = 2)
        compose.press(Key.DirectionLeft)
        row("Size").assert(hasText("110%"))
        pick("Font", "Serif")
        pick("Text color", "Yellow")
        pick("Edge", "Raised")
        goTo("Background")
        row("Background").assert(hasText("Off"))
        compose.press(Key.DirectionRight, times = 3)
        row("Background").assert(hasText("15%"))
        goTo("Raise from bottom")
        compose.press(Key.DirectionLeft)
        row("Raise from bottom").assert(hasText("5%"))
        goTo("Use styles from file")
        row("Use styles from file").assertIsOff()
        compose.press(Key.DirectionCenter)
        row("Use styles from file").assertIsOn()
        goTo("Turn on by itself")
        compose.press(Key.DirectionCenter)
        goTo("Preferred languages")
        compose.press(Key.DirectionCenter)
        goTo("Japanese")
        compose.press(Key.DirectionCenter)
        compose.pressBack()
        row("Preferred languages").assertIsFocused().assert(hasText("Japanese"))
        goTo("Skip signs and songs")
        compose.press(Key.DirectionCenter)

        assertEquals(
            SubtitleStyle(
                sizePercent = 110,
                font = SubtitleFont.Serif,
                textColor = SubtitleColor.Yellow,
                edge = SubtitleEdge.Raised,
                backgroundPercent = 15,
                raisePercent = 5,
                useEmbeddedStyles = true,
                autoEnable = false,
                preferredLanguages = listOf("ja"),
                skipSignsAndSongs = false,
            ),
            style(),
        )

        goTo("Reset")
        compose.press(Key.DirectionCenter)
        // A second OK by mistake changes nothing
        compose.press(Key.DirectionCenter)
        row("Reset").assertIsFocused()
        assertEquals(110, style().sizePercent)
        compose.press(Key.DirectionCenter)
        compose.press(Key.DirectionDown)
        compose.press(Key.DirectionCenter)
        assertEquals(SubtitleStyle(), style())
        row("Reset").assertIsFocused()
    }

    @Test
    fun preview_follows() {
        show()
        val changes = listOf<(SubtitleStyle) -> SubtitleStyle>(
            { it.copy(sizePercent = 150) },
            { it.copy(font = SubtitleFont.Mono) },
            { it.copy(textColor = SubtitleColor.Pink) },
            { it.copy(edge = SubtitleEdge.None) },
            { it.copy(backgroundPercent = 60) },
            { it.copy(raisePercent = 25) },
            { it.copy(useEmbeddedStyles = true) },
        )
        val seen = mutableListOf(line())
        assertTrue(seen[0].any { it != 0 })
        changes.forEachIndexed { index, change ->
            runBlocking { repository.update(change) }
            compose.waitForIdle()
            val now = line()
            assertFalse("change $index", now in seen)
            seen += now
        }
    }

    @Test
    fun the_preview_shows_a_press_at_once() {
        show()
        val before = line()
        compose.press(Key.DirectionRight)
        assertFalse(before == line())
    }

    @Test
    fun the_preview_is_on_the_right_and_beside_the_rows() {
        show()
        val preview = compose.onNodeWithContentDescription("Preview").getBoundsInRoot()
        val size = row("Size").getBoundsInRoot()
        assertTrue(preview.left > size.right)
        assertTrue(size.left >= TvSizes.RailClosed)
        assertEquals(960.dp - TvSizes.SafeX, preview.right)
        assertTrue(preview.top >= TvSizes.SafeY && preview.bottom <= 540.dp - TvSizes.SafeY)
    }

    @Test
    fun several_languages_in_an_order() {
        show()
        goTo("Preferred languages")
        row("Preferred languages").assert(hasText("Device language"))
        compose.press(Key.DirectionCenter)
        listOf("English", "Spanish", "German").forEach {
            goTo(it)
            compose.press(Key.DirectionCenter)
            // It stays where it is
            option(it).assertIsFocused()
        }
        assertEquals(listOf("en", "es", "de"), style().preferredLanguages)
        option("German").assertIsOn().assert(hasText("3rd choice"))

        compose.press(Key.DirectionLeft, times = 2)
        assertEquals(listOf("de", "en", "es"), style().preferredLanguages)
        option("German").assertIsFocused().assert(hasText("1st choice"))
        compose.press(Key.DirectionLeft)
        compose.press(Key.DirectionRight)
        assertEquals(listOf("en", "de", "es"), style().preferredLanguages)

        compose.press(Key.DirectionCenter)
        option("German").assertIsFocused().assertIsOff()
        // It has no place to change
        compose.press(Key.DirectionRight)
        assertEquals(listOf("en", "es"), style().preferredLanguages)
        compose.pressBack()
        row("Preferred languages").assertIsFocused().assert(hasText("English, then Spanish"))
    }

    @Test
    fun a_language_that_is_not_in_the_list_can_be_removed() {
        runBlocking { repository.update { it.copy(preferredLanguages = listOf("nl")) } }
        show()
        goTo("Preferred languages")
        compose.press(Key.DirectionCenter)
        goTo("nl")
        compose.press(Key.DirectionCenter)
        assertEquals(emptyList<String>(), style().preferredLanguages)
    }

    @Test
    fun the_panel_begins_on_what_is_stored() {
        runBlocking { repository.update { it.copy(textColor = SubtitleColor.Green) } }
        show()
        goTo("Text color")
        compose.press(Key.DirectionCenter)
        option("Green").assertIsFocused().assertIsSelected()
    }
}
