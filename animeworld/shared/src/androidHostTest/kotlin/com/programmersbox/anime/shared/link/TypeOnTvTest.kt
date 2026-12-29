package com.programmersbox.anime.shared.link

import android.content.ComponentName
import android.os.Bundle
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextInputSelection
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.test.platform.app.InstrumentationRegistry
import com.programmersbox.sharedcomponents.notifier.DefaultInAppNotifier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLog
import java.time.Duration
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds

/** The phone's side, over a real connection to a stand-in for the TV. */
@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class, sdk = [34], qualifiers = "w411dp-h891dp")
class TypeOnTvTest {

    private val compose = createAndroidComposeRule<ComponentActivity>()

    @get:Rule
    val rules: RuleChain = RuleChain.outerRule(object : ExternalResource() {
        override fun before() {
            // The manifest of a library has none
            val app = RuntimeEnvironment.getApplication()
            shadowOf(app.packageManager).addActivityIfNotPresent(ComponentName(app, ComponentActivity::class.java))
        }
    }).around(compose)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val main = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val tvs = LinkedTvs(TestPreferences().let { store -> { store } })
    private val finder = FakeFinder()
    private val link = TvLink(tvs, finder, scope, { "Pixel 9" }, retryAfter = listOf(1.milliseconds), localAddress = { it })
    private val tv = TestTv(scope)
    private val notifier = DefaultInAppNotifier(main)
    private var isWatching by mutableStateOf(false)
    private val typeOnTv by lazy { TypeOnTv(link, notifier, main) { isWatching } }

    @After
    fun tearDown() {
        main.cancel()
        scope.cancel()
        tv.stop()
    }

    private fun idle(millis: Long = 20) {
        Snapshot.sendApplyNotifications()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(millis))
        compose.waitForIdle()
    }

    private fun waitUntil(condition: () -> Boolean) = compose.waitUntil(20_000) {
        idle()
        condition()
    }

    private fun connect() {
        typeOnTv
        tv.start()
        runBlocking { tvs.add(tv.linked) }
        finder.tvs.value = listOf(tv.open)
        link.setForeground(true)
        waitUntil { link.status.value is LinkStatus.Connected && tv.phones.value.isNotEmpty() }
    }

    private fun comeBack() {
        waitUntil { link.status.value is LinkStatus.Connected && tv.phones.value.size == 1 }
    }

    private fun say(field: TypingField?, seen: Int = 0) = runBlocking { tv.phones.value.last().send(Typing(field, seen)) }

    /** Returns once the phone has heard what was said before. */
    private fun settle() {
        var heard = false
        val listening = main.launch { link.messages.collect { if (it == SetupEnd) heard = true } }
        idle()
        runBlocking { tv.phones.value.last().send(SetupEnd) }
        waitUntil { heard }
        listening.cancel()
        // Longer than changes wait
        idle(500)
    }

    private fun field(id: Int = 1, text: String = "", isPassword: Boolean = false, isSingleLine: Boolean = true) =
        TypingField(id, "Repo link", text, isPassword, isSingleLine)

    private val banners get() = notifier.banners.value
    private fun received(): TypeText? = tv.received.tryReceive().getOrNull() as TypeText?
    private fun awaitText(): TypeText {
        var text: TypeText? = null
        waitUntil { received()?.also { text = it } != null }
        return text!!
    }

    private fun openSheet() {
        waitUntil { banners.isNotEmpty() }
        compose.runOnUiThread { notifier.performAction(banners.single().id) }
        waitUntil { typeOnTv.sheet.value != null && isThere("Repo link") }
    }

    private fun showSheet() = compose.setContent { MaterialTheme { TypeOnTvSheet(typeOnTv) } }
    private fun isThere(text: String) = compose.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty()
    private fun input() = compose.onNode(hasSetTextAction())
    private fun shown() = input().fetchSemanticsNode().config.getOrNull(SemanticsProperties.EditableText)?.text

    @Test
    fun the_phone_offers_it() {
        connect()
        say(field())
        waitUntil { banners.isNotEmpty() }
        assertEquals("Living room is waiting for text", banners.single().title)
        assertEquals("Type", banners.single().action)

        // Once per field
        compose.runOnUiThread { notifier.dismissAll() }
        say(field(text = "a"))
        settle()
        assertEquals(emptyList(), banners)

        say(field(id = 2))
        waitUntil { banners.isNotEmpty() }
        say(null)
        waitUntil { banners.isEmpty() }
        assertNull(typeOnTv.sheet.value)
    }

    @Test
    fun never_over_the_player() {
        isWatching = true
        connect()
        say(field())
        settle()
        assertEquals(emptyList(), banners)
        // It is still open when the player closes
        isWatching = false
        waitUntil { banners.isNotEmpty() }
        isWatching = true
        waitUntil { banners.isEmpty() }
        isWatching = false
        settle()
        assertEquals(emptyList(), banners)
    }

    // While it plays on the TV, the link stays on
    @Test
    fun nothing_in_the_background() {
        connect()
        link.keep(true)
        link.setForeground(false)
        say(field())
        settle()
        assertEquals(emptyList(), banners)
        link.setForeground(true)
        waitUntil { banners.isNotEmpty() }
    }

    @Test
    fun the_sheet_types_and_closes_with_the_field() {
        connect()
        showSheet()
        say(field(text = "https://"))
        openSheet()
        assertEquals("https://", shown())
        settle()
        assertNull(received())

        input().performTextInput("repo.example")
        assertEquals(TypeText(1, "https://repo.example", done = false, change = 1), awaitText())
        compose.onNodeWithText("Done").performClick()
        assertEquals(TypeText(1, "https://repo.example", done = true, change = 2), awaitText())
        settle()
        assertNull(received())
        // The TV may have something to say about it
        assertNotNull(typeOnTv.sheet.value)

        say(null)
        waitUntil { !isThere("Repo link") }
        assertNull(typeOnTv.sheet.value)
    }

    @Test
    fun changes_wait_for_each_other() {
        connect()
        say(field())
        openSheetWithoutPage()
        val field = typeOnTv.sheet.value!!
        repeat(50) {
            compose.runOnUiThread { field.text.edit { append("$it,") } }
            Snapshot.sendApplyNotifications()
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(10))
        }
        val all = generateSequence { awaitText() }.takeWhileInclusive { !it.text!!.endsWith("49,") }.toList()
        assertTrue(all.size in 2..7, "${all.size} messages")
        assertEquals(all.map { it.change }.sorted(), all.map { it.change })
        settle()
        assertNull(received())
    }

    private fun <T> Sequence<T>.takeWhileInclusive(goesOn: (T) -> Boolean) = sequence {
        for (item in this@takeWhileInclusive) {
            yield(item)
            if (!goesOn(item)) break
        }
    }

    private fun openSheetWithoutPage(): TvTextField {
        waitUntil { banners.isNotEmpty() }
        compose.runOnUiThread { notifier.performAction(banners.single().id) }
        waitUntil { typeOnTv.sheet.value != null }
        return typeOnTv.sheet.value!!
    }

    private fun press(field: TvTextField) {
        compose.runOnUiThread { field.done() }
        Snapshot.sendApplyNotifications()
    }

    private fun type(field: TvTextField, text: String) {
        compose.runOnUiThread { field.text.replaceText(text) }
        Snapshot.sendApplyNotifications()
    }

    @Test
    fun both_type() {
        connect()
        showSheet()
        say(field(text = "Rainy"))
        openSheet()
        input().performTextInputSelection(TextRange(0))
        say(field(text = "Rainy days"))
        waitUntil { shown() == "Rainy days" }
        // The cursor stays where it was
        input().performTextInput("A ")
        assertEquals("A Rainy days", shown())
        val sent = awaitText()
        assertEquals("A Rainy days", sent.text)

        // Sent before the TV had it
        say(field(text = "Rainy days!"), seen = 0)
        settle()
        assertEquals("A Rainy days", shown())
        // Sent after that
        say(field(text = "A Rainy days?"), seen = sent.change)
        waitUntil { shown() == "A Rainy days?" }
        // Nothing of that goes back
        settle()
        assertNull(received())
    }

    @Test
    fun only_text_that_fits_the_field() {
        connect()
        showSheet()
        say(field())
        openSheet()
        input().performTextInput("a\nb\u0007c")
        assertEquals("a bc", shown())
        assertEquals("a bc", awaitText().text)
        input().performTextInput("x".repeat(MAX_TYPED))
        assertEquals("a bc", shown())

        say(field(id = 2, isSingleLine = false))
        openSheet()
        input().performTextInput("a\nb")
        waitUntil { shown() == "a\nb" }
    }

    @Test
    fun passwords_stay_hidden() {
        connect()
        showSheet()
        say(field(isPassword = true))
        openSheet()
        input().performTextReplacement("hidden-password")
        waitUntil { shown() == "•".repeat(15) }
        assertEquals("hidden-password", awaitText().text)
        assertEquals(Unit, input().fetchSemanticsNode().config.getOrNull(SemanticsProperties.Password))
        // The TV never tells what is in it
        say(field(isPassword = true), seen = 9)
        settle()
        assertEquals("•".repeat(15), shown())

        val saved = Bundle()
        compose.runOnUiThread { InstrumentationRegistry.getInstrumentation().callActivityOnSaveInstanceState(compose.activity, saved) }
        assertFalse("hidden-password" in "$saved")
        assertFalse("hidden-password" in "${typeOnTv.sheet.value}")
        assertFalse(ShadowLog.getLogs().any { "hidden-password" in "${it.msg}${it.throwable}" })
    }

    @Test
    fun done_leaves_a_password_that_nobody_typed_here() {
        connect()
        say(field(isPassword = true))
        val field = openSheetWithoutPage()
        press(field)
        assertEquals(TypeText(1, null, done = true, change = 1), awaitText())
        type(field, "hidden")
        assertEquals(TypeText(1, "hidden", done = false, change = 2), awaitText())
        // Deleted on purpose
        type(field, "")
        press(field)
        assertEquals(TypeText(1, "", done = true, change = 3), awaitText())
    }

    @Test
    fun a_second_press_does_not_wait_for_the_next_letter() {
        connect()
        say(field(text = "Rainy"))
        val field = openSheetWithoutPage()
        settle()
        press(field)
        idle(20)
        press(field)
        settle()
        val presses = generateSequence(::received).toList()
        assertTrue(presses.isNotEmpty() && presses.all { it.done && it.text == "Rainy" }, "$presses")
        type(field, "Rainy days")
        assertFalse(awaitText().done)
        press(field)
        assertTrue(awaitText().done)
    }

    @Test
    fun a_letter_and_done_at_once() {
        connect()
        say(field())
        val field = openSheetWithoutPage()
        settle()
        type(field, "a")
        idle(20)
        type(field, "ab")
        press(field)
        // The sheet has gone before the pause is over
        compose.runOnUiThread { typeOnTv.close() }
        assertEquals(TypeText(1, "a", done = false, change = 1), awaitText())
        assertEquals(TypeText(1, "ab", done = true, change = 2), awaitText())
        type(field, "abc")
        assertEquals("abc", awaitText().text)
    }

    @Test
    fun a_letter_that_is_taken_back_while_the_tv_types() {
        connect()
        say(field(text = "A"))
        val field = openSheetWithoutPage()
        settle()
        // Starts the pause
        type(field, "B")
        type(field, "A")
        waitUntil { typeOnTv.sheet.value === field && field.text.text.toString() == "A" }
        settle()
        val seen = generateSequence(::received).lastOrNull()?.change ?: 0
        // Between two looks at the text
        compose.runOnUiThread {
            field.text.replaceText("AX")
            field.update("T", seen)
            field.text.replaceText("A")
        }
        assertEquals("A", awaitText().text)
        assertEquals("A", field.text.text.toString())
    }

    @Test
    fun a_link_is_not_corrected() {
        val connection = LinkStatus.Connected(LinkedTv("tv", "Living room", "token", "secret"))
        fun options(field: TypingField) = TvTextField(connection, field).keyboardOptions
        val link = options(field().copy(isLink = true))
        assertEquals(KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done), link)
        assertEquals(KeyboardOptions(imeAction = ImeAction.Done), options(field()))
        assertEquals(KeyboardOptions(imeAction = ImeAction.Default), options(field(isSingleLine = false)))
    }

    // Such as to copy a link in the browser
    @Test
    fun the_sheet_is_there_again_after_a_trip_to_another_app() {
        connect()
        showSheet()
        say(field())
        openSheet()
        link.setForeground(false)
        waitUntil { typeOnTv.sheet.value == null && tv.phones.value.isEmpty() }
        link.setForeground(true)
        comeBack()
        say(field())
        waitUntil { typeOnTv.sheet.value != null }
        assertEquals(emptyList(), banners)

        // Closed by the user, so it stays closed
        compose.runOnUiThread { typeOnTv.close() }
        link.setForeground(false)
        waitUntil { tv.phones.value.isEmpty() }
        link.setForeground(true)
        comeBack()
        say(field())
        settle()
        assertNull(typeOnTv.sheet.value)
        assertEquals(emptyList(), banners)
    }

    @Test
    fun a_banner_nobody_answered_comes_back_with_the_connection() {
        connect()
        say(field())
        waitUntil { banners.isNotEmpty() }
        link.setForeground(false)
        waitUntil { banners.isEmpty() && tv.phones.value.isEmpty() }
        link.setForeground(true)
        comeBack()
        say(field())
        waitUntil { banners.isNotEmpty() }
    }

    @Test
    fun replacing_text_keeps_the_cursor() {
        fun cursor(text: String, at: Int, new: String): Int {
            val state = TextFieldState(text, TextRange(at))
            state.replaceText(new)
            assertEquals(new, state.text.toString())
            return state.selection.start
        }
        assertEquals(2, cursor("Rainy", 2, "Rainy days"))
        assertEquals(7, cursor("Rainy", 5, "A Rainy"))
        assertEquals(10, cursor("Rainy", 5, "Rainy days"))
        assertEquals(0, cursor("Rainy", 5, ""))
    }
}
