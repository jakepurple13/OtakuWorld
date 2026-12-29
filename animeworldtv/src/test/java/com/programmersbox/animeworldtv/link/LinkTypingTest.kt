package com.programmersbox.animeworldtv.link

import android.app.Application
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.text.input.KeyboardType
import com.programmersbox.anime.shared.link.LinkMessage
import com.programmersbox.anime.shared.link.LinkStatus
import com.programmersbox.anime.shared.link.LinkedTvs
import com.programmersbox.anime.shared.link.MAX_TYPED
import com.programmersbox.anime.shared.link.OpenTv
import com.programmersbox.anime.shared.link.TvFinder
import com.programmersbox.anime.shared.link.TvLink
import com.programmersbox.anime.shared.link.TypeText
import com.programmersbox.anime.shared.link.Typing
import com.programmersbox.anime.shared.link.TypingField
import com.programmersbox.animeworldtv.details.WriteNotePanel
import com.programmersbox.animeworldtv.extensions.RepoLinkPanel
import com.programmersbox.animeworldtv.player.TestPreferences
import com.programmersbox.animeworldtv.press
import com.programmersbox.animeworldtv.pressBack
import com.programmersbox.animeworldtv.titles.ListNamePanel
import com.programmersbox.animeworldtv.ui.TvButton
import com.programmersbox.animeworldtv.ui.TvTextPanel
import com.programmersbox.animeworldtv.ui.TvTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLog
import java.time.Duration
import java.util.concurrent.CopyOnWriteArrayList

private const val HINT = "Or type on a linked device"

/** The TV's fields and real connections of phones. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34], qualifiers = "w960dp-h540dp-land-television-notouch")
class LinkTypingTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val server = LinkServer(LinkedPhones(TestPreferences().let { store -> { store } }), "Living room")
    private val typing by lazy { LinkTyping(server) }

    private var visible by mutableStateOf(false)
    private val done = mutableListOf<String>()

    private inner class Phone(name: String) {
        val link = TvLink(
            LinkedTvs(TestPreferences().let { store -> { store } }),
            object : TvFinder { override val open = flowOf(emptyList<OpenTv>()) },
            scope, { name }, localAddress = { it },
        )
        val heard = CopyOnWriteArrayList<LinkMessage>()
        val typings get() = heard.filterIsInstance<Typing>()

        init {
            scope.launch(start = CoroutineStart.UNDISPATCHED) { link.messages.collect(heard::add) }
            link.setForeground(true)
            runBlocking {
                link.pair(server.invite()!!).getOrThrow()
                link.status.first { it is LinkStatus.Connected }
            }
            waitUntil { typings.isNotEmpty() }
        }

        fun type(id: Int, text: String?, isDone: Boolean = false, change: Int = 0) = runBlocking {
            assertTrue(link.send(TypeText(id, text, isDone, change)))
        }
    }

    @After
    fun tearDown() {
        scope.cancel()
        server.stop()
    }

    /** Lets the time of the main thread pass, which throttles what is sent. */
    private fun waitUntil(condition: () -> Boolean) = compose.waitUntil(20_000) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(20))
        compose.waitForIdle()
        condition()
    }

    private fun startServer() {
        typing
        server.start("127.0.0.1")
    }

    private fun show(panel: @Composable () -> Unit) {
        typing
        compose.setContent {
            CompositionLocalProvider(LocalLinkTyping provides typing) {
                TvTheme {
                    Box(Modifier.fillMaxSize()) {
                        TvButton("Opener", onClick = { visible = true })
                        panel()
                    }
                }
            }
        }
        control("Opener").requestFocus()
        assertNull(typing.field.value)
        compose.press(Key.DirectionCenter)
        field().assertIsFocused()
    }

    @Composable
    private fun Panel(
        initial: String = "",
        singleLine: Boolean = true,
        keyboard: KeyboardType = KeyboardType.Text,
        onDone: suspend (String) -> String? = { done += it; null },
    ) = TvTextPanel(
        visible = visible,
        title = "Rename",
        subtitle = null,
        initial = initial,
        button = "Save",
        singleLine = singleLine,
        keyboard = keyboard,
        onDone = onDone,
        onDismiss = { visible = false },
    )

    private fun control(text: String) = compose.onNode(hasText(text) and hasClickAction() and !hasSetTextAction())
    private fun field() = compose.onNode(hasSetTextAction())
    private fun shown() = field().fetchSemanticsNode().config.getOrNull(SemanticsProperties.EditableText)?.text
    private val open get() = checkNotNull(typing.field.value)
    private fun isThere(text: String) = compose.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty()

    private fun type(id: Int, text: String, isDone: Boolean = false) {
        compose.runOnUiThread { typing.type(TypeText(id, text, isDone)) }
        compose.waitForIdle()
    }

    private fun offersItself(label: String, text: String = "") {
        assertEquals(label, open.label)
        assertEquals(text, open.text)
        assertFalse(open.isPassword)
        val id = open.id
        compose.press(Key.DirectionDown)
        assertNull(typing.field.value)
        compose.press(Key.DirectionUp)
        // Somebody else may have typed for the old one
        assertNotEquals(id, open.id)
        compose.pressBack()
        assertNull(typing.field.value)
    }

    @Test
    fun a_repo_link_offers_itself() {
        show { RepoLinkPanel(visible, addRepo = { null }, onDismiss = { visible = false }) }
        assertTrue(open.isSingleLine)
        assertTrue(open.isLink)
        offersItself("Add a repo link")
    }

    @Test
    fun a_list_name_offers_itself() {
        show { ListNamePanel(visible, "New list", "", "Create", Icons.Default.Add, onName = {}, onDismiss = { visible = false }) }
        offersItself("New list")
    }

    @Test
    fun a_note_offers_itself() {
        show { WriteNotePanel(visible, "Show", "One\nTwo", onSave = {}, onDismiss = { visible = false }) }
        assertFalse(open.isSingleLine)
        assertFalse(open.isLink)
        offersItself("Note", "One\nTwo")
    }

    @Test
    fun text_arrives() {
        show { Panel("Rainy") }
        type(open.id, "Rainy days")
        assertEquals("Rainy days", shown())
        assertEquals("Rainy days", open.text)
        field().assertIsFocused()
        field().performTextInput("!")
        compose.waitForIdle()
        assertEquals("Rainy days!", open.text)
        type(open.id, "Snowy days")
        assertEquals("Snowy days", shown())
        assertEquals(emptyList<String>(), done)

        compose.runOnUiThread { repeat(2) { typing.type(TypeText(open.id, "Snow", done = true)) } }
        compose.waitForIdle()
        assertEquals(listOf("Snow"), done)
        assertNull(typing.field.value)
        control("Opener").assertIsFocused()
    }

    @Test
    fun new_text_cancels_a_check_and_its_error_goes() {
        val asked = mutableListOf<String>()
        show {
            Panel(onDone = {
                asked += it
                if (it == "slow") awaitCancellation() else "Not this one"
            })
        }
        type(open.id, "bad", isDone = true)
        assertTrue(isThere("Not this one"))
        // The same text asks again
        type(open.id, "bad", isDone = true)
        assertTrue(isThere("Not this one"))
        type(open.id, "slow", isDone = true)
        assertFalse(isThere("Not this one"))
        type(open.id, "slow2")
        type(open.id, "slow2", isDone = true)
        assertTrue(isThere("Not this one"))
        assertEquals(listOf("bad", "bad", "slow", "slow2"), asked)
        field().assertIsFocused()
    }

    @Test
    fun only_text_that_fits_the_field() {
        show { Panel() }
        type(open.id, "a\u0000b\r\nc\u001b\td\u2028e")
        assertEquals("ab cd e", shown())
        type(open.id, "x".repeat(MAX_TYPED + 100))
        assertEquals(MAX_TYPED, shown()?.length)
    }

    @Test
    fun a_note_keeps_its_lines() {
        show { Panel(singleLine = false) }
        type(open.id, "One\r\nTwo\u0007")
        assertEquals("One\nTwo", shown())
    }

    // The phone would cut the end off
    @Test
    fun a_text_that_is_too_long_for_the_phone_is_not_offered() {
        startServer()
        val phone = Phone("Pixel 9")
        show { Panel("x".repeat(MAX_TYPED), singleLine = false) }
        waitUntil { isThere(HINT) }
        val id = open.id
        field().performTextInput("y")
        compose.waitForIdle()
        assertNull(typing.field.value)
        assertFalse(isThere(HINT))

        compose.press(Key.Backspace)
        // What was typed before may still come
        assertNotEquals(id, open.id)
        waitUntil { isThere(HINT) && phone.typings.last().field == open }
        type(id, "late")
        assertEquals(MAX_TYPED, shown()?.length)
        type(open.id, "short")
        assertEquals("short", shown())
    }

    @Test
    fun late_text_is_dropped() {
        show { Panel() }
        val old = open.id
        compose.pressBack()
        type(old, "late", isDone = true)
        compose.press(Key.DirectionCenter)
        assertEquals("Rename", open.label)
        type(old, "late", isDone = true)
        assertEquals("", shown())
        assertEquals(emptyList<String>(), done)
    }

    @Test
    fun the_tv_says_so() {
        startServer()
        show { Panel() }
        assertFalse(isThere(HINT))
        val place = control("Save").getBoundsInRoot()

        val phone = Phone("Pixel 9")
        waitUntil { isThere(HINT) }
        field().assertIsFocused()
        assertEquals(place, control("Save").getBoundsInRoot())

        // The button takes no text
        compose.press(Key.DirectionDown)
        control("Save").assertIsFocused()
        waitUntil { !isThere(HINT) }
        compose.press(Key.DirectionUp)
        field().assertIsFocused()
        waitUntil { isThere(HINT) }

        phone.link.setForeground(false)
        waitUntil { !isThere(HINT) }
        field().assertIsFocused()
        assertEquals(place, control("Save").getBoundsInRoot())
    }

    @Test
    fun phones_hear_about_the_field_and_type() {
        startServer()
        val early = Phone("Early")
        assertTrue(early.typings.all { it.field == null })
        show { Panel("Rainy") }
        waitUntil { early.typings.last().field == open }
        // It is told when it joins
        val late = Phone("Late")
        waitUntil { late.typings.last().field == open }

        early.type(open.id, "Snowy", change = 3)
        waitUntil { late.typings.last().field?.text == "Snowy" }
        assertEquals("Snowy", shown())
        // Its own text doesn't come back
        assertEquals("Rainy", early.typings.last().field?.text)

        // What the TV says after that has the number of the change it knows
        field().performTextInput("!")
        waitUntil { early.typings.last().field?.text == "Snowy!" }
        assertEquals(3, early.typings.last().seen)
        waitUntil { late.typings.last().field?.text == "Snowy!" }
        assertEquals(0, late.typings.last().seen)

        late.type(open.id, "Sunny", isDone = true, change = 1)
        waitUntil { early.typings.last().field == null && late.typings.last().field == null }
        assertEquals(listOf("Sunny"), done)
    }

    @Test
    fun a_phone_that_comes_back_hears_it_again() {
        startServer()
        show { Panel("Rainy") }
        val phone = Phone("Pixel 9")
        phone.type(open.id, "Snowy", change = 5)
        waitUntil { shown() == "Snowy" }
        phone.heard.clear()
        runBlocking {
            val before = phone.link.status.value
            phone.link.pair(server.invite()!!).getOrThrow()
            phone.link.status.first { it is LinkStatus.Connected && it !== before }
        }
        waitUntil { phone.typings.isNotEmpty() }
        // It counts from the start again
        assertEquals(Typing(open, seen = 0), phone.typings.last())
        assertEquals("Snowy", open.text)
    }

    @Test
    fun changes_wait_for_each_other() {
        startServer()
        // `waitForIdle` waits two seconds for content when there is none
        compose.setContent {}
        val phone = Phone("Pixel 9")
        val input = typing.newInput(onText = {}, onDone = {})
        val before = phone.typings.size
        repeat(200) { n ->
            compose.runOnUiThread { typing.show(input, TypingField(input.id, "Name", "$n", isPassword = false)) }
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(5))
        }
        waitUntil { phone.typings.last().field?.text == "199" }
        // In one second
        val messages = phone.typings.size - before
        assertTrue("$messages messages", messages in 5..12)
    }

    @Test
    fun done_without_a_text_leaves_what_is_there() {
        startServer()
        show { Panel("hidden-old", keyboard = KeyboardType.Password) }
        val phone = Phone("Pixel 9")
        waitUntil { phone.typings.last().field != null }
        phone.type(open.id, null, isDone = true, change = 1)
        waitUntil { done.isNotEmpty() }
        assertEquals(listOf("hidden-old"), done)
    }

    @Test
    fun passwords_stay_hidden() {
        startServer()
        show { Panel("hidden-old", keyboard = KeyboardType.Password) }
        val phone = Phone("Pixel 9")
        waitUntil { phone.typings.last().field != null }
        assertTrue(open.isPassword)
        assertEquals("", open.text)
        field().performTextInput("hidden-tv")
        phone.type(open.id, "hidden-phone")
        // On the TV too
        waitUntil { shown() == "•".repeat("hidden-phone".length) }
        assertEquals("", open.text)
        field().performTextInput("hidden-more")
        phone.type(open.id, "hidden-last", isDone = true)
        waitUntil { phone.typings.last().field == null }
        assertEquals(listOf("hidden-last"), done)
        assertNotNull(phone.typings.firstOrNull { it.field != null })
        assertTrue(phone.typings.all { it.field?.text.isNullOrEmpty() })
        assertFalse(ShadowLog.getLogs().any { "hidden-" in "${it.msg}${it.throwable}" })
    }
}
