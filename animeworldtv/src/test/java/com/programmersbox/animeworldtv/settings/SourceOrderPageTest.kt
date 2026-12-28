package com.programmersbox.animeworldtv.settings

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.programmersbox.animeworldtv.WithNotifier
import com.programmersbox.animeworldtv.press
import com.programmersbox.animeworldtv.pressBack
import com.programmersbox.animeworldtv.runUntil
import com.programmersbox.animeworldtv.ui.TvTheme
import com.programmersbox.favoritesdatabase.ItemDao
import com.programmersbox.favoritesdatabase.SourceOrder
import com.programmersbox.kmpmodels.KmpApiService
import com.programmersbox.kmpmodels.KmpSourceInformation
import com.programmersbox.kmpmodels.SourceRepository
import com.programmersbox.kmpuiviews.repository.combineSources
import java.lang.reflect.Proxy
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(
    application = Application::class,
    sdk = [34],
    qualifiers = "w960dp-h540dp-land-television-notouch",
)
class SourceOrderPageTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private class Source(name: String, override val language: String? = null) : KmpApiService {
        override val baseUrl = "https://$name.example"
        override val serviceName = name + language.orEmpty()
        override val displayName = if (language == null) name else "$name ($language)"
    }

    private val sources = SourceRepository()
    private val stored = MutableStateFlow(emptyList<SourceOrder>())
    private var isBroken = false

    private val itemDao = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(ItemDao::class.java)) { self, method, args ->
        when (method.name) {
            "getSourceOrder" -> stored.map { rows -> rows.sortedBy { it.order } }
            // As the real one, it leaves a row alone that is there
            "insertSourceOrder" -> stored.update { rows ->
                val new = args[0] as SourceOrder
                if (rows.any { it.source == new.source }) rows else rows + new
            }

            "updateSourceOrder" -> {
                if (isBroken) error("disk")
                stored.update { rows -> rows.map { if (it.source == args[0]) it.copy(order = args[1] as Int) else it } }
            }

            "equals" -> self === args[0]
            else -> error(method.name)
        }
    } as ItemDao

    private var shown by mutableStateOf(true)

    private fun show(count: Int = 4) {
        val names = listOf("Ame", "Beni", "Cha", "Dango") + List((count - 4).coerceAtLeast(0)) { "Source $it" }
        install(names.take(count).map { Source(it) })
        stored.value = names.take(count).mapIndexed { index, name -> SourceOrder("package.$name", name, index) }
        compose.setContent { WithNotifier { TvTheme { if (shown) SourceOrderPage(sources, itemDao) } } }
        waitForFocus("Ame")
    }

    private fun install(installed: List<Source>) =
        sources.setSources(installed.map { KmpSourceInformation(it, it.displayName, null, "package.${it.displayName.substringBefore(" (")}") })

    private fun waitForFocus(text: String) = compose.runUntil {
        compose.onAllNodes(hasText(text) and isFocused()).fetchSemanticsNodes().isNotEmpty()
    }

    /** From top to bottom. */
    private fun rows(vararg names: String) = names.sortedBy { compose.onNode(hasText(it) and hasClickAction()).getBoundsInRoot().top.value }

    /** What Browse goes by. */
    private fun order() = runBlocking { combineSources(sources, itemDao).first() }.map { it.apiService.serviceName }
    private fun ok() = compose.press(Key.DirectionCenter)

    @Test
    fun source_order() {
        show()
        ok()
        compose.onNode(isFocused()).assertIsSelected()
        compose.onNodeWithText("Up and Down move it", substring = true, useUnmergedTree = true).assertExists()

        // It can't go past the top, nor to the side
        compose.press(Key.DirectionUp)
        compose.press(Key.DirectionLeft)
        compose.press(Key.DirectionRight)
        waitForFocus("Ame")
        compose.press(Key.DirectionDown, times = 2)
        waitForFocus("Ame")
        assertEquals(listOf("Beni", "Cha", "Ame", "Dango"), rows("Ame", "Beni", "Cha", "Dango"))
        // Not stored before it is put down
        assertEquals(listOf("Ame", "Beni", "Cha", "Dango"), order())

        compose.press(Key.DirectionUp)
        ok()
        compose.runUntil { order() == listOf("Beni", "Ame", "Cha", "Dango") }
        compose.onNode(isSelected()).assertDoesNotExist()
        waitForFocus("Ame")
        assertEquals(listOf("Beni", "Ame", "Cha", "Dango"), rows("Ame", "Beni", "Cha", "Dango"))

        // Up and Down move the focus again
        compose.press(Key.DirectionDown)
        waitForFocus("Cha")
    }

    @Test
    fun back_puts_it_where_it_was() {
        show()
        ok()
        compose.press(Key.DirectionDown, times = 3)
        assertEquals(listOf("Beni", "Cha", "Dango", "Ame"), rows("Ame", "Beni", "Cha", "Dango"))
        compose.pressBack()
        assertEquals(listOf("Ame", "Beni", "Cha", "Dango"), rows("Ame", "Beni", "Cha", "Dango"))
        waitForFocus("Ame")
        compose.onNode(isSelected()).assertDoesNotExist()
        assertEquals(listOf("Ame", "Beni", "Cha", "Dango"), order())

        // The page is gone with one in hand
        ok()
        compose.press(Key.DirectionDown)
        shown = false
        compose.waitForIdle()
        shown = true
        waitForFocus("Ame")
        assertEquals(listOf("Ame", "Beni", "Cha", "Dango"), rows("Ame", "Beni", "Cha", "Dango"))
        assertEquals(listOf("Ame", "Beni", "Cha", "Dango"), order())
    }

    @Test
    fun far_down_it_stays_on_screen() {
        show(count = 40)
        ok()
        compose.press(Key.DirectionDown, times = 39)
        waitForFocus("Ame")
        val place = compose.onNode(isFocused()).getBoundsInRoot()
        assert(place.top.value >= 0 && place.bottom.value <= 540) { "$place" }
        ok()
        compose.runUntil { order().last() == "Ame" }
    }

    @Test
    fun what_is_not_stored_yet_can_be_moved_and_a_package_is_one_row() {
        show()
        install(listOf(Source("Ame"), Source("Beni"), Source("Yuki", "en"), Source("Yuki", "ja")))
        waitForFocus("Ame")
        compose.runUntil { compose.onAllNodes(hasText("Yuki")).fetchSemanticsNodes().size == 1 }
        // As in Browse, one without a place is among the first
        assertEquals(listOf("Ame", "Yukien", "Yukija", "Beni"), order())
        assertEquals(listOf("Ame", "Yuki", "Beni"), rows("Ame", "Beni", "Yuki"))
        compose.press(Key.DirectionDown)
        waitForFocus("Yuki")
        ok()
        compose.press(Key.DirectionUp)
        ok()
        compose.runUntil { order() == listOf("Yukien", "Yukija", "Ame", "Beni") }
        // What isn't installed now has its place when it comes back
        assertEquals(setOf("package.Ame", "package.Beni", "package.Yuki", "package.Cha", "package.Dango"), stored.value.map { it.source }.toSet())
    }

    @Test
    fun a_source_that_arrives_during_a_move() {
        show()
        ok()
        compose.press(Key.DirectionDown)
        install(listOf("Ame", "Beni", "Cha", "Dango", "Egao").map { Source(it) })
        compose.runUntil { compose.onAllNodes(hasText("Egao")).fetchSemanticsNodes().isNotEmpty() }
        waitForFocus("Ame")
        compose.press(Key.DirectionDown, times = 3)
        assertEquals(listOf("Beni", "Cha", "Dango", "Egao", "Ame"), rows("Ame", "Beni", "Cha", "Dango", "Egao"))
        ok()
        compose.runUntil { order() == listOf("Beni", "Cha", "Dango", "Egao", "Ame") }
        assertEquals(5, stored.value.size)
    }

    @Test
    fun a_source_that_goes_while_it_is_picked_up() {
        show()
        ok()
        compose.press(Key.DirectionDown)
        install(listOf("Beni", "Cha", "Dango").map { Source(it) })
        compose.runUntil { compose.onAllNodes(hasText("Ame")).fetchSemanticsNodes().isEmpty() }
        compose.onNode(isSelected()).assertDoesNotExist()
        compose.runUntil { compose.onAllNodes(isFocused()).fetchSemanticsNodes().isNotEmpty() }
        compose.press(Key.DirectionUp, times = 3)
        waitForFocus("Beni")
        compose.press(Key.DirectionDown)
        waitForFocus("Cha")
        assertEquals(listOf("Beni", "Cha", "Dango"), order())
    }

    @Test
    fun a_picked_up_source_stays_inside_the_safe_area() {
        show()
        val before = compose.onNode(isFocused()).getBoundsInRoot()
        ok()
        val after = compose.onNode(isFocused()).getBoundsInRoot()
        assertEquals(before.right.value, after.right.value, .5f)
        assert(after.left > before.left) { "$before $after" }
    }

    @Test
    fun an_order_that_is_not_stored_is_not_shown() {
        show()
        isBroken = true
        ok()
        compose.press(Key.DirectionDown)
        ok()
        compose.runUntil { rows("Ame", "Beni") == listOf("Ame", "Beni") }
        waitForFocus("Ame")
    }
}
