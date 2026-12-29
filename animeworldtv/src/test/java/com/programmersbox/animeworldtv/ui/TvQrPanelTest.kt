package com.programmersbox.animeworldtv.ui

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.ReaderException
import com.google.zxing.Result
import com.google.zxing.ResultMetadataType
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import com.programmersbox.anime.shared.link.LinkInvite
import com.programmersbox.animeworldtv.link.readQrCode
import com.programmersbox.animeworldtv.press
import com.programmersbox.animeworldtv.pressBack
import com.programmersbox.animeworldtv.runUntil
import com.programmersbox.animeworldtv.titles.TitleCard
import com.programmersbox.animeworldtv.titles.qrChoices
import com.programmersbox.kmpuiviews.presentation.components.QrCodeInfo
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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
    qualifiers = "w960dp-h540dp-land-television-xhdpi-notouch",
)
class TvQrPanelTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private var open by mutableStateOf(false)
    private var isTopPage by mutableStateOf(true)
    private var choices by mutableStateOf(emptyList<QrChoice>())

    private fun card(url: String = "https://hoshi.example/lantern?id=7", image: String = "https://hoshi.example/l.jpg") = TitleCard(
        key = "favorites:$url",
        title = "Lantern “Road” 灯籠",
        description = "Not in the code",
        url = url,
        imageUrl = image,
        sourceName = "hoshi",
        source = null,
        headers = mapOf("Cookie" to "secret"),
    )

    private fun show(vararg shown: QrChoice) {
        choices = shown.toList()
        compose.setContent {
            TvTheme {
                CompositionLocalProvider(LocalIsTopPage provides { isTopPage }) {
                    Box {
                        val memory = rememberTvFocusMemory()
                        Row {
                            listOf("One", "Two").forEach {
                                TvButton(it, onClick = { open = true }, modifier = Modifier.focusMemory(memory, it))
                            }
                        }
                        RestoreFocus(memory, listOf("One", "Two"), "One")
                        TvQrPanel(open, "Open on phone", choices, onDismiss = { open = false })
                    }
                }
            }
        }
        compose.press(Key.DirectionRight)
        compose.press(Key.DirectionCenter)
    }

    private fun control(text: String) = compose.onNode(hasText(text) and hasClickAction())
    private fun assertFocused(text: String) = control(text).assertIsFocused()
    private fun hasCode() = compose.onAllNodesWithContentDescription("QR code").fetchSemanticsNodes().isNotEmpty()
    private fun plain(text: String) = QrChoice("Note", "Scan with any camera", text)

    // region What is in a code

    // As the scanner of the phone does
    private fun scan(choice: QrChoice) = Json.decodeFromString<QrCodeInfo>(choice.text)

    @Test
    fun a_title_opens_in_the_app() {
        val inApp = card().qrChoices().first()
        assertEquals("Scan with AnimeWorld", inApp.hint)
        assertEquals(
            QrCodeInfo("Lantern “Road” 灯籠", "https://hoshi.example/lantern?id=7", "https://hoshi.example/l.jpg", "hoshi"),
            scan(inApp),
        )
        // The other kind of code that scanner takes
        assertNull(LinkInvite.decode(inApp.text))
    }

    @Test
    fun or_its_website() {
        val website = card().qrChoices().last()
        assertEquals("Scan with any camera", website.hint)
        assertEquals("https://hoshi.example/lantern?id=7", website.text)
        assertEquals(listOf("In the app", "Website"), card().qrChoices().map { it.label })

        listOf("", "/lantern", "lantern", "{\"id\":7}", "https://", "https:///lantern", "ftp://hoshi.example/a", "file:///sdcard/a.mp4",
            "javascript:alert(1)", "https://hoshi.example/a b", "https://hoshi.example{\"id\":7}")
            .forEach { assertEquals(it, listOf("In the app"), card(it).qrChoices().map { choice -> choice.label }) }
    }

    // A cut one would open nothing
    @Test
    fun a_title_that_is_too_long_for_a_code_only_has_its_website() {
        val long = card(image = "https://hoshi.example/" + "a".repeat(2_000))
        assertEquals(listOf("Website"), long.qrChoices().map { it.label })
        assertEquals(emptyList<QrChoice>(), card("https://hoshi.example/" + "a".repeat(2_000)).qrChoices())
    }

    @Test
    fun a_long_note_is_cut() {
        val letters = cutForQr("abcde".repeat(1_000))
        assertEquals(1_200, letters.length)
        assertTrue(letters.endsWith("e…") || letters.endsWith("d…"))

        // With an odd letter before them, some cut would be in the middle of each
        listOf("😀", "👨‍👩‍👧‍👦", "🇯🇵", "👍🏽", "é").forEach { emoji ->
            repeat(5) { before ->
                val cut = cutForQr("x".repeat(before) + emoji.repeat(1_000))
                assertTrue(cut.length <= 1_200 && fitsInQr(cut))
                assertEquals("$emoji after $before", "", cut.drop(before).removeSuffix("…").replace(emoji, ""))
            }
        }
        assertEquals("a".repeat(1_200), cutForQr("a".repeat(1_200)))
        assertEquals("Short 😀\n", cutForQr("Short 😀\n"))
    }

    @Test
    fun what_a_cut_leaves_whole() {
        // 1,199 characters are left beside the "…"
        val start = "a".repeat(1_198)
        assertEquals("$start…", cutForQr(start + "\r\n" + "b".repeat(10)))
        assertEquals("${start.drop(1)}\r\n…", cutForQr(start.drop(1) + "\r\n" + "b".repeat(10)))

        // Half an emoji, which a source or an old cut can leave behind
        listOf("\uD83D", "\uDE00").forEach { half ->
            listOf(start + half + "b".repeat(10), start.dropLast(1) + half + "b".repeat(10), half.repeat(5_000)).forEach { text ->
                val cut = cutForQr(text)
                assertTrue(fitsInQr(cut) && cut.endsWith("…"))
                assertTrue(text.startsWith(cut.dropLast(1)))
            }
        }
    }

    @Test
    fun half_an_emoji_can_be_in_a_code() {
        show(plain("a\uD83Db"))
        assertEquals("a?b", compose.readQrCode())
    }

    @Test
    fun a_cut_text_says_so() {
        val whole = textForPhone("Note", "Short", cut = "Short")
        assertEquals("Scan with any camera" to "Short", whole.hint to whole.text)
        val cut = textForPhone("Note", "A long one", cut = "A lo…")
        assertEquals("Scan with any camera. The end is cut off." to "A lo…", cut.hint to cut.text)
    }

    // endregion

    // region The panel

    @Test
    fun shows_the_code_of_the_choice() {
        show(QrChoice("In the app", "Scan with AnimeWorld", "first"), QrChoice("Website", "Scan with any camera", "second"))
        assertFocused("Done")
        assertEquals("first", compose.readQrCode())
        compose.onNodeWithText("Scan with AnimeWorld").assertIsDisplayed()
        val code = compose.onNodeWithContentDescription("QR code").getBoundsInRoot()
        assertEquals(230.dp, code.width)
        assertEquals(230.dp, code.height)
        // It grows with focus
        fun done() = control("Done").getBoundsInRoot().let { (it.left + it.right) / 2 to (it.top + it.bottom) / 2 }
        val done = done()

        // To the one that is shown, not to the nearest
        compose.press(Key.DirectionUp)
        assertFocused("In the app")
        compose.press(Key.DirectionRight)
        assertFocused("Website")
        control("Website").assertIsSelected()
        assertEquals("second", compose.readQrCode())
        compose.onNodeWithText("Scan with any camera").assertIsDisplayed()
        assertEquals(code, compose.onNodeWithContentDescription("QR code").getBoundsInRoot())
        assertEquals(done, done())

        compose.press(Key.DirectionDown)
        assertFocused("Done")
        compose.press(Key.DirectionUp)
        assertFocused("Website")
    }

    @Test
    fun nothing_moves_while_a_code_is_made() {
        show(plain("first"))
        compose.press(Key.DirectionCenter)
        compose.mainClock.autoAdvance = false
        fun done() = control("Done").getBoundsInRoot().let { (it.top + it.bottom) / 2 }
        fun isShown(text: String) = compose.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty()
        compose.runOnUiThread { open = true }
        repeat(10) { if (!isShown("Done")) compose.mainClock.advanceTimeByFrame() }
        assertFalse(hasCode())
        val before = done()
        compose.mainClock.autoAdvance = true
        compose.runUntil(::hasCode)
        assertEquals(before, done())
    }

    @Test
    fun done_and_back_return_to_what_opened_it() {
        show(plain("first"))
        assertFocused("Done")
        compose.press(Key.DirectionCenter)
        assertFalse(open)
        assertFocused("Two")

        compose.press(Key.DirectionCenter)
        assertFocused("Done")
        compose.pressBack()
        assertFalse(open)
        assertFocused("Two")
    }

    @Test
    fun opens_on_the_first_choice_again() {
        show(QrChoice("In the app", "Scan with AnimeWorld", "first"), QrChoice("Website", "Scan with any camera", "second"))
        compose.press(Key.DirectionUp)
        compose.press(Key.DirectionRight)
        compose.pressBack()
        compose.press(Key.DirectionCenter)
        assertFocused("Done")
        assertEquals("first", compose.readQrCode())
    }

    // Such as the steps of a setup
    @Test
    fun a_page_that_opens_over_it() {
        show(plain("first"))
        isTopPage = false
        compose.waitForIdle()
        isTopPage = true
        compose.waitForIdle()
        assertFocused("Done")
        compose.press(Key.DirectionCenter)
        assertFalse(open)
        assertFocused("Two")
    }

    @Test
    fun one_code_has_no_choice() {
        show(plain("first"))
        control("Note").assertDoesNotExist()
        compose.press(Key.DirectionUp)
        assertFocused("Done")
    }

    @Test
    fun a_code_that_cannot_be_made() {
        // More than any code holds
        show(plain("a".repeat(5_000)))
        assertFocused("Done")
        compose.runUntil { compose.onAllNodes(hasText("This code couldn't be made")).fetchSemanticsNodes().isNotEmpty() }
        assertFalse(hasCode())
        compose.press(Key.DirectionCenter)
        assertFocused("Two")
    }

    @Test
    fun nothing_fits_in_a_code() {
        show()
        assertFocused("Done")
        compose.onNodeWithText("This is too long for a code").assertIsDisplayed()
        compose.pressBack()
        assertFocused("Two")
    }

    // endregion

    // region The longest texts

    /** The scanner of the phone is ML Kit, which doesn't read codes that name their charset. */
    @Test
    fun a_code_does_not_name_its_charset() {
        show(plain("第三話"))
        compose.runUntil(::hasCode)
        val code = compose.onNodeWithContentDescription("QR code").captureToImage().asAndroidBitmap()
        val result = checkNotNull(code.photographed(scale = 1f, turn = 0f))
        assertEquals("第三話", result.text)
        assertEquals("]Q1", result.resultMetadata[ResultMetadataType.SYMBOLOGY_IDENTIFIER])
    }

    /** The code as a camera sees it: in another size, not quite straight, and a little out of focus. Null if it can't be read. */
    private fun Bitmap.photographed(scale: Float, turn: Float): Result? {
        val size = (width * scale).toInt()
        val border = size / 5
        val photo = Bitmap.createBitmap(size + border * 2, size + border * 2, Bitmap.Config.ARGB_8888)
        Canvas(photo).apply {
            drawColor(Color.WHITE)
            rotate(turn, photo.width / 2f, photo.height / 2f)
            drawBitmap(this@photographed, null, Rect(border, border, border + size, border + size), Paint(Paint.FILTER_BITMAP_FLAG))
        }
        val pixels = IntArray(photo.width * photo.height).also { photo.getPixels(it, 0, photo.width, 0, 0, photo.width, photo.height) }
        val source = RGBLuminanceSource(photo.width, photo.height, pixels)
        return try {
            QRCodeReader().decode(BinaryBitmap(HybridBinarizer(source)), mapOf(DecodeHintType.TRY_HARDER to true))
        } catch (_: ReaderException) {
            null
        }
    }

    /** A scanner takes many pictures and needs one. */
    private fun assertCanBeRead(text: String) {
        val cut = cutForQr(text)
        show(plain(cut))
        compose.runUntil(::hasCode)
        val code = compose.onNodeWithContentDescription("QR code").captureToImage().asAndroidBitmap()
        val photos = listOf(1f, 1.15f, 1.3f, 1.5f, 1.7f).flatMap { scale -> listOf(0f, 1f, 2f, 3f, 5f).map { code.photographed(scale, it)?.text } }
        assertEquals(setOf(cut), photos.filterNotNull().toSet())
        assertTrue("${photos.count { it == cut }} of ${photos.size}", photos.count { it == cut } * 2 >= photos.size)
        assertTrue(control("Done").getBoundsInRoot().bottom <= 540.dp - TvSizes.SafeY)
    }

    @Test
    fun the_longest_text_can_be_read() = assertCanBeRead("The lantern goes out at the end of part 3. ".repeat(100))

    @Test
    fun the_longest_japanese_text_can_be_read() = assertCanBeRead("第三話の終わりに灯籠が消える。".repeat(300))

    @Test
    fun the_longest_text_of_emoji_can_be_read() = assertCanBeRead("👨‍👩‍👧‍👦😀🇯🇵".repeat(300))

    @Test
    @Config(qualifiers = "w960dp-h540dp-land-television-tvdpi-notouch")
    fun the_longest_text_can_be_read_on_a_720p_tv() = assertCanBeRead("第三話の終わりに灯籠が消える。".repeat(300))

    // endregion
}
