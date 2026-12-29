package com.programmersbox.animeworldtv.link

import android.app.Application
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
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
import com.programmersbox.animeworldtv.player.LoadingButton
import com.programmersbox.animeworldtv.player.LoadingLayout
import com.programmersbox.animeworldtv.player.LoadingPage
import com.programmersbox.animeworldtv.ui.TvButton
import com.programmersbox.animeworldtv.ui.TvPanelFrame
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
    private val typing by lazy { LinkTyping(LinkServer(LinkedPhones { error("unused") }, "Living room")) }
    private val questions = MutableStateFlow<LinkQuestion?>(null)
    private var pagePresses = 0

    /** Every button of the page that got focus. */
    private val pageFocus = mutableListOf<String>()
    private var isRecreated by mutableStateOf(false)

    /** One that the page opens by itself. */
    private var isPanelOpen by mutableStateOf(false)

    /** As while a title from a phone opens. */
    private var isLoading by mutableStateOf(false)

    /** As the one of the search, which has no text panel. */
    private val field = FocusRequester()

    private var isTyping by mutableStateOf(false)

    /** How often the page handled Back. Null while it doesn't. */
    private var pageBacks by mutableStateOf<Int?>(null)

    private fun question(name: String = "MacBook", number: String = "482 913") = LinkQuestion(name, number)

    /** What the user said, or null. */
    private val LinkQuestion.said get() = if (decision.isCompleted) decision.getCompleted() else true.takeIf { isAccepted }

    /** A page with three buttons, on the second one. */
    private fun showPage() {
        activity.lifecycle.currentState = Lifecycle.State.RESUMED
        compose.setContent {
            // Android keeps this one
            val memory = rememberTvFocusMemory()
            key(isRecreated) {
                TvTheme {
                    LinkQuestionHost(questions, front, typing) {
                        BackHandler(enabled = pageBacks != null) { pageBacks = pageBacks!! + 1 }
                        Box {
                            CompositionLocalProvider(LocalLinkTyping provides typing) {
                                Box(
                                    Modifier
                                        .size(10.dp)
                                        .typedFromPhone("Search", "", onText = {}, onDone = {})
                                        .focusRequester(field)
                                        .focusProperties { canFocus = isTyping }
                                        .focusable()
                                )
                            }
                            val keys = listOf("one", "two", "three")
                            Row {
                                keys.forEach {
                                    TvButton(
                                        text = it,
                                        onClick = { pagePresses++ },
                                        modifier = Modifier.focusMemory(memory, it).onFocusChanged { state -> if (state.hasFocus) pageFocus += it },
                                    )
                                }
                            }
                            RestoreFocus(memory, keys, "one")
                            TvPanelFrame(isPanelOpen, "Panel", null, onDismiss = { isPanelOpen = false }) {
                                TvButton("in the panel", onClick = { pagePresses++ })
                            }
                            LoadingPage(Unit.takeIf { isLoading }) {
                                LoadingLayout(null, emptyMap(), "Hoshi", null, null, true, listOf(LoadingButton("Cancel") { pagePresses++ }))
                            }
                        }
                    }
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
        compose.press(Key.DirectionCenter)
        assertEquals(true, question.said)
        // In every frame, or a press could go elsewhere right after the buttons are gone
        repeat(10) {
            compose.onNode(isFocused() and hasAnyDescendant(hasText("482 913"))).assertExists()
            compose.mainClock.advanceTimeByFrame()
        }
        compose.passTime(400)
        fun assertWaiting() {
            compose.onNode(hasText(WAITING)).assertIsDisplayed()
            compose.onNode(hasText("482 913")).assertIsDisplayed()
            assertFalse(isShown("Link"))
            assertFalse(isShown("Don't link"))
            // Not the title, which only gets it once nothing else has it
            compose.onNode(hasAnyDescendant(hasText(WAITING)) and isFocused()).assertExists()
        }
        assertWaiting()

        // Nothing that is pressed now reaches the page
        listOf(Key.DirectionCenter, Key.DirectionLeft, Key.DirectionCenter).forEach(::press)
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
    fun backTakesTheLinkBack() {
        showPage()
        val question = askAndWait()
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        assertEquals(true, question.said)
        compose.pressBack()
        assertEquals(false, question.said)
        compose.passTime(800)
        assertFalse(isShown(WAITING))
        button("two").assertIsFocused()

        // The link is being made already
        questions.value = null
        val late = askAndWait()
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        late.confirm()
        compose.pressBack()
        assertEquals(true, late.said)
        compose.passTime(800)
        assertFalse(isShown(WAITING))
        button("two").assertIsFocused()
    }

    @Test
    fun aPanelThatOpensUnderItWaits() {
        showPage()
        askAndWait()
        compose.runOnUiThread { isPanelOpen = true }
        compose.passTime(800)
        button("Don't link").assertIsFocused()
        press(Key.DirectionRight)
        button("Link").assertIsFocused()

        // Back is for the question, although the panel came later
        compose.pressBack()
        questions.value = null
        compose.passTime(800)
        assertTrue(isPanelOpen)
        button("in the panel").assertIsFocused()
        assertEquals(0, pagePresses)
        compose.pressBack()
        compose.passTime(800)
        assertFalse(isPanelOpen)
        button("two").assertIsFocused()
    }

    @Test
    fun anOpenPanelGetsItsFocusBack() {
        showPage()
        compose.runOnUiThread { isPanelOpen = true }
        compose.waitForIdle()
        button("in the panel").assertIsFocused()
        askAndWait()
        button("Don't link").assertIsFocused()
        // An air mouse
        button("one").performTouchInput { click() }
        press(Key.DirectionCenter)
        questions.value = null
        compose.passTime(800)
        button("in the panel").assertIsFocused()
        assertEquals(0, pagePresses)
    }

    @Test
    fun noPressReachesThePageOnceItIsThere() {
        showPage()
        compose.mainClock.autoAdvance = false
        questions.value = question()
        var shownFrames = 0
        repeat(12) {
            compose.runOnUiThread { Snapshot.sendApplyNotifications() }
            compose.mainClock.advanceTimeByFrame()
            val before = pagePresses
            val isThere = isShown("Don't link")
            compose.press(Key.DirectionCenter)
            if (isThere) {
                shownFrames++
                assertEquals(before, pagePresses)
            }
        }
        assertTrue(shownFrames > 0)
    }

    // The server asked just before that whether it may
    @Test
    fun neverOverAFieldThatIsBeingTypedIn() {
        fun type() = compose.runOnUiThread {
            isTyping = true
            Snapshot.sendApplyNotifications()
        }
        showPage()
        type()
        compose.waitForIdle()
        compose.runOnUiThread { field.requestFocus() }
        compose.waitForIdle()
        assertTrue(typing.field.value != null)
        val first = ask()
        assertFalse(isShown("Link this computer?"))
        assertEquals(false, first.said)
        // The field never lost its focus
        assertTrue(typing.field.value != null)
        questions.value = null
        compose.runOnUiThread { isTyping = false }
        compose.passTime(400)
        assertEquals(null, typing.field.value)

        ask()
        button("Don't link").assertIsFocused()
    }

    @Test
    fun aClickThatBeganInTheFirstSecondDoesNothing() {
        showPage()
        val question = ask()
        button("Link").performTouchInput { down(center) }
        compose.passTime(1_000)
        button("Link").performTouchInput { up() }
        compose.passTime(80)
        assertEquals(null, question.said)

        button("Link").performTouchInput { click() }
        compose.passTime(80)
        assertEquals(true, question.said)
    }

    @Test
    fun aQuickSecondBackDoesNotLeaveTheApp() {
        showPage()
        pageBacks = 0
        askAndWait()
        // The first one answers
        repeat(12) {
            compose.pressBack()
            assertFalse("Back $it", compose.activity.isFinishing)
            compose.runOnUiThread { Snapshot.sendApplyNotifications() }
            compose.mainClock.advanceTimeByFrame()
        }
        assertFalse(isShown("Don't link") && pageBacks == 0)
        compose.passTime(800)
        val before = pageBacks!!
        compose.pressBack()
        assertEquals(before + 1, pageBacks)
    }

    @Test
    fun okThatWasMeantForItDoesNothingOnceItIsGone() {
        showPage()
        askAndWait()
        questions.value = null
        // Each press takes some time too
        repeat(7) {
            compose.runOnUiThread { Snapshot.sendApplyNotifications() }
            compose.mainClock.advanceTimeByFrame()
            compose.press(Key.DirectionCenter)
        }
        assertEquals(0, pagePresses)
        compose.passTime(500)
        button("two").assertIsFocused()
        press(Key.DirectionCenter)
        assertEquals(1, pagePresses)

        // Held over the end of the question
        askAndWait()
        send(KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.ACTION_DOWN)
        questions.value = null
        repeat(20) { send(KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.ACTION_DOWN, repeat = it + 1) }
        send(KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.ACTION_UP)
        assertEquals(1, pagePresses)
        press(Key.DirectionCenter)
        assertEquals(2, pagePresses)
    }

    // Such as one whose beginning went to a dialog of Android
    @Test
    fun okIsLeftAloneBeforeTheFirstQuestion() {
        showPage()
        send(KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.ACTION_DOWN, repeat = 1)
        send(KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.ACTION_UP)
        assertEquals(1, pagePresses)
    }

    @Test
    fun okWorksAtOnceAfterAnAnswer() {
        showPage()
        askAndWait()
        press(Key.DirectionCenter)
        assertFalse(isShown("Don't link") && pageFocus.last() != "two")
        press(Key.DirectionCenter)
        assertEquals(1, pagePresses)
    }

    @Test
    fun nothingUnderItCanTakeFocus() {
        showPage()
        askAndWait()
        compose.onNode(hasText("three") and hasClickAction()).performSemanticsAction(SemanticsActions.RequestFocus)
        compose.passTime(80)
        button("Don't link").assertIsFocused()
    }

    @Test
    fun aLoadingPageGetsItsFocusBack() {
        showPage()
        compose.runOnUiThread { isLoading = true }
        compose.waitForIdle()
        button("Cancel").assertIsFocused()
        askAndWait()
        button("Don't link").assertIsFocused()
        press(Key.DirectionCenter)
        questions.value = null
        compose.passTime(800)
        button("Cancel").assertIsFocused()
        assertEquals(0, pagePresses)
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
