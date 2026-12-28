package com.programmersbox.animeworldtv.link

import android.app.Application
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import com.programmersbox.anime.shared.VideoScreen
import com.programmersbox.anime.shared.episodeload.EpisodeLoader
import com.programmersbox.animeworldtv.home.TvHome
import com.programmersbox.animeworldtv.isCutOff
import com.programmersbox.animeworldtv.passTime
import com.programmersbox.animeworldtv.press
import com.programmersbox.animeworldtv.pressBack
import com.programmersbox.animeworldtv.setup.TvFront
import com.programmersbox.animeworldtv.ui.RestoreFocus
import com.programmersbox.animeworldtv.ui.TvButton
import com.programmersbox.animeworldtv.ui.TvTheme
import com.programmersbox.animeworldtv.ui.focusMemory
import com.programmersbox.animeworldtv.ui.rememberTvFocusMemory
import com.programmersbox.kmpuiviews.presentation.navactions.Navigation3Actions
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val WAITING = "Now confirm on the computer."

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(
    application = Application::class,
    sdk = [34],
    qualifiers = "w960dp-h540dp-land-television-notouch",
)
class LinkQuestionDialogTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val navigation = Navigation3Actions(TvHome)
    private val activity = object : LifecycleOwner {
        override val lifecycle = LifecycleRegistry(this)
    }
    private val front = TvFront(navigation, EpisodeLoader()).also { it.follow(activity.lifecycle) }
    private val questions = MutableStateFlow<LinkQuestion?>(null)
    private var pagePresses = 0

    /** Every button of the page that got focus. */
    private val pageFocus = mutableListOf<String>()
    private var isRecreated by mutableStateOf(false)

    private fun question(name: String = "MacBook", number: String = "482 913") = LinkQuestion(name, number)

    /** What the user said, or null. */
    private val LinkQuestion.said get() = if (decision.isCompleted) decision.getCompleted() else null

    /** A page with three buttons, on the second one. */
    private fun showPage() {
        activity.lifecycle.currentState = Lifecycle.State.RESUMED
        compose.setContent {
            TvTheme {
                Box {
                    val memory = rememberTvFocusMemory()
                    val keys = listOf("one", "two", "three")
                    Row {
                        keys.forEach { TvButton(it, onClick = { pagePresses++ }, modifier = Modifier.focusMemory(memory, it).onFocusChanged { state -> if (state.hasFocus) pageFocus += it }) }
                    }
                    RestoreFocus(memory, keys, "one")
                    key(isRecreated) { LinkQuestionHost(questions, front) }
                }
            }
        }
        compose.press(Key.DirectionRight)
        button("two").assertIsFocused()
    }

    /** Stops the clock, so that the first second doesn't pass by itself. */
    private fun ask(question: LinkQuestion = question()): LinkQuestion {
        compose.mainClock.autoAdvance = false
        questions.value = question
        compose.passTime(400)
        return question
    }

    private fun askAndWait(question: LinkQuestion = question()) = ask(question).also { compose.passTime(1_000) }

    private fun button(text: String): SemanticsNodeInteraction = compose.onNode(hasText(text) and hasClickAction())
    private fun isShown(text: String) = compose.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty()

    private fun press(key: Key) {
        compose.press(key)
        compose.passTime(80)
    }

    private fun send(keyCode: Int, action: Int, repeat: Int = 0) {
        compose.runOnUiThread { compose.activity.dispatchKeyEvent(KeyEvent(0, 0, action, keyCode, repeat)) }
        compose.passTime(80)
    }

    private fun fontSize(text: String): Float {
        val results = mutableListOf<TextLayoutResult>()
        compose.onNode(hasText(text)).fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!.invoke(results)
        return results.single().layoutInput.style.fontSize.value
    }

    @Test
    fun focusStartsOnDontLink() {
        showPage()
        val question = askAndWait()
        button("Don't link").assertIsFocused()
        listOf(
            "Link this computer?", "A computer named", "“MacBook”", "wants to play and type here. Does it show this number?", "482 913",
        ).forEach { compose.onNode(hasText(it)).assertIsDisplayed() }

        press(Key.DirectionCenter)
        assertEquals(false, question.said)
        assertEquals(0, pagePresses)
    }

    @Test
    fun pressesInTheFirstSecondDoNothing() {
        showPage()
        val question = ask()
        button("Don't link").assertIsFocused()
        // Nor may focus move to Link
        press(Key.DirectionRight)
        button("Don't link").assertIsFocused()
        press(Key.DirectionCenter)
        compose.pressBack()
        // An air mouse
        button("Link").performClick()
        compose.passTime(80)
        assertEquals(null, question.said)

        compose.passTime(1_000)
        press(Key.DirectionRight)
        button("Link").assertIsFocused()
        press(Key.DirectionCenter)
        assertEquals(true, question.said)
    }

    @Test
    fun aHeldKeyDoesNotAnswerWhenTheSecondEnds() {
        showPage()
        val question = ask()
        val held = listOf(KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_BACK)
        held.forEach { send(it, KeyEvent.ACTION_DOWN) }
        compose.passTime(1_000)
        // A real remote repeats a key until it is let go
        held.forEach { send(it, KeyEvent.ACTION_DOWN, repeat = 20) }
        held.forEach { send(it, KeyEvent.ACTION_UP) }
        assertEquals(null, question.said)
        button("Don't link").assertIsFocused()

        press(Key.DirectionCenter)
        assertEquals(false, question.said)
    }

    @Test
    fun backMeansDontLink() {
        showPage()
        val question = askAndWait()
        press(Key.DirectionRight)
        button("Link").assertIsFocused()
        compose.pressBack()
        assertEquals(false, question.said)
        assertFalse(compose.activity.isFinishing)
    }

    @Test
    fun linkWaitsForTheComputer() {
        showPage()
        val question = askAndWait()
        press(Key.DirectionRight)
        assertFalse(isShown(WAITING))
        press(Key.DirectionCenter)
        assertEquals(true, question.said)
        compose.passTime(400)
        fun assertWaiting() {
            compose.onNode(hasText(WAITING)).assertIsDisplayed()
            compose.onNode(hasText("482 913")).assertIsDisplayed()
            assertFalse(isShown("Link"))
            assertFalse(isShown("Don't link"))
        }
        assertWaiting()

        // Nothing that is pressed now reaches the page, nor does it take the answer back
        listOf(Key.DirectionCenter, Key.DirectionLeft, Key.DirectionCenter).forEach(::press)
        compose.pressBack()
        compose.passTime(400)
        assertEquals(0, pagePresses)
        assertEquals(listOf("one", "two"), pageFocus)
        assertWaiting()

        // As when Android makes the activity again
        compose.runOnUiThread { isRecreated = true }
        compose.passTime(400)
        assertWaiting()

        questions.value = null
        compose.passTime(800)
        assertFalse(isShown(WAITING))
        button("two").assertIsFocused()
    }

    @Test
    fun itGoesWhenTheQuestionDoes() {
        showPage()
        val question = askAndWait()
        press(Key.DirectionRight)
        questions.value = null
        compose.passTime(800)
        assertFalse(isShown("Link this computer?"))
        assertEquals(null, question.said)
        button("two").assertIsFocused()
        press(Key.DirectionCenter)
        assertEquals(1, pagePresses)
    }

    @Test
    fun aNewQuestionStartsOver() {
        showPage()
        val old = askAndWait()
        press(Key.DirectionRight)
        button("Link").assertIsFocused()

        // The one before never seems to end
        val new = ask(question("Other", "000 007"))
        assertFalse(isShown("482 913"))
        compose.onNode(hasText("000 007")).assertIsDisplayed()
        button("Don't link").assertIsFocused()
        press(Key.DirectionCenter)
        assertEquals(listOf(null, null), listOf(old.said, new.said))
        compose.passTime(1_000)
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        assertEquals(listOf(null, true), listOf(old.said, new.said))

        // Also after an answer
        val last = askAndWait(question("Last", "111 111"))
        assertFalse(isShown(WAITING))
        button("Don't link").assertIsFocused()
        press(Key.DirectionCenter)
        assertEquals(false, last.said)
        questions.value = null
        compose.passTime(800)
        button("two").assertIsFocused()
    }

    @Test
    fun neverOverAVideo() {
        val video = VideoScreen("https://videos.example/1.mp4", "Part 1", true, "")
        showPage()
        // Such as one that a phone starts
        val interrupted = askAndWait()
        compose.runOnUiThread { navigation.navigate(video) }
        compose.passTime(800)
        assertFalse(isShown("Link this computer?"))
        assertEquals(false, interrupted.said)
        questions.value = null

        // It began just before the question came
        val late = ask()
        assertFalse(isShown("Link this computer?"))
        assertEquals(false, late.said)
        questions.value = null
        compose.runOnUiThread { navigation.popBackStack() }
        compose.passTime(400)

        // After Link the computer may still confirm
        val answered = askAndWait()
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        compose.runOnUiThread { navigation.navigate(video) }
        compose.passTime(800)
        assertFalse(isShown(WAITING))
        assertEquals(true, answered.said)
    }

    @Test
    fun neverOverATextField() {
        showPage()
        val question = askAndWait()
        compose.runOnUiThread { front.textPanels++ }
        compose.passTime(800)
        assertFalse(isShown("Link this computer?"))
        assertEquals(false, question.said)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun aNameCannotPassForTheNumber() {
        showPage()
        val name = "Mac 482 913 is the number that you look for"
        askAndWait(question(name, "000 007"))
        assertTrue(compose.isCutOff("“$name”"))
        assertFalse(compose.isCutOff("000 007"))
        assertTrue(fontSize("000 007") > 2 * fontSize("“$name”"))
        val nameBounds = compose.onNode(hasText("“$name”")).getBoundsInRoot()
        val numberBounds = compose.onNode(hasText("000 007")).getBoundsInRoot()
        assertTrue(numberBounds.top - nameBounds.bottom > 24.dp)
        compose.onNode(isFocused() and hasText("Don't link")).assertIsDisplayed()
    }
}
