package com.programmersbox.animeworldtv.link

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import androidx.navigationevent.compose.rememberNavigationEventDispatcherOwner
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.programmersbox.anime.shared.link.TypingField
import com.programmersbox.animeworldtv.setup.TvFront
import com.programmersbox.animeworldtv.ui.LocalIsTopPage
import com.programmersbox.animeworldtv.ui.LocalTvFocusTracker
import com.programmersbox.animeworldtv.ui.OkKeys
import com.programmersbox.animeworldtv.ui.TvButton
import com.programmersbox.animeworldtv.ui.TvFocusTracker
import com.programmersbox.animeworldtv.ui.TvPanelFrame
import com.programmersbox.animeworldtv.ui.rememberWhile
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/** Whatever the user presses then was meant for what the question covers. */
private val QUIET = 1.seconds

/** OK that comes so soon after the question went by itself was meant for the question. */
private val QUIET_AFTER = 500.milliseconds

/** The keys that answer, or lead to another answer. */
private val AnswerKeys = OkKeys + setOf(Key.DirectionUp, Key.DirectionDown, Key.DirectionLeft, Key.DirectionRight, Key.Tab, Key.Back)

/**
 * Whether the user does something that a question mustn't cover.
 *
 * @param field the one that is being typed in. That of the search has no text panel, so the rest doesn't know it.
 */
internal fun TvFront.isBusy(field: TypingField?) = isBusy || field != null

/**
 * Shows the question that waits over [content], which is all of the app. Never over a video or an open text field: when one
 * comes, that is a no, unless the user has said yes before.
 */
@Composable
internal fun LinkQuestionHost(
    questions: StateFlow<LinkQuestion?>,
    front: TvFront,
    typing: LinkTyping,
    content: @Composable () -> Unit,
) {
    val afterwards = remember { PressGuard(isQuiet = false) }
    var ends by remember { mutableIntStateOf(0) }
    LaunchedEffect(ends) {
        delay(QUIET_AFTER)
        afterwards.isQuiet = false
    }
    CoveredContent(Modifier.onPreviewKeyEvent { ends > 0 && it.key in OkKeys && !afterwards.lets(it) }, content)

    val question by questions.collectAsState()
    val field by typing.field.collectAsState()
    // As soon as the question is there it takes the focus from a field, and then nobody knows of that anymore
    val isBusy = front.isBusy(field)
    LaunchedEffect(question, isBusy) { if (isBusy && question?.isAccepted == false) question?.answer(link = false) }
    // The last one still has to slide away
    val shown = rememberWhile(question != null, question) ?: return
    // Nothing of the one before may stay: neither its focus nor its answer
    key(shown) {
        LinkQuestionDialog(
            question = shown,
            onAnswer = shown::answer,
            visible = question != null && !isBusy,
            onEnd = {
                // Now, because the next press can come before the next frame
                afterwards.restart()
                ends++
            },
        )
    }
}

/** While something covers it, nothing in here gets a click or Back, whatever opens meanwhile. The tracker keeps focus out. */
@Composable
private fun CoveredContent(modifier: Modifier, content: @Composable () -> Unit) {
    val isCovered = LocalTvFocusTracker.current.isCovered
    // A dispatcher of its own: the last handler comes first, and that could be of something that opened under the question
    val back = rememberNavigationEventDispatcherOwner()
    // Not with its parameter, which counts only some time after the frame. A quick second Back would leave the app then.
    SideEffect { back.navigationEventDispatcher.isEnabled = !isCovered }
    CompositionLocalProvider(LocalNavigationEventDispatcherOwner provides back) {
        Box(modifier.fillMaxSize()) { content() }
    }
    // The question lets go of Back a frame before the app gets it again
    BackHandler(enabled = isCovered) { }
    // An air mouse could click there
    if (isCovered) Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { } })
}

/**
 * Asks whether the computer may be linked. After a yes it stays until the [question] is gone, because the computer has to
 * confirm too. Back takes the yes back.
 *
 * @param onEnd it goes, and not because of the user's no
 */
@Composable
fun LinkQuestionDialog(question: LinkQuestion, onAnswer: (Boolean) -> Unit, visible: Boolean = true, onEnd: () -> Unit = {}) {
    // One that is still here after a yes waits for the computer
    var answer by remember { mutableStateOf(if (question.isAccepted) true else null) }
    // From the second frame on, so that it slides in
    var isOpen by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { isOpen = true }
    val isShown = isOpen && visible && answer != false

    val guard = remember(isShown) { PressGuard(isQuiet = true) }
    LaunchedEffect(guard) {
        delay(QUIET)
        guard.isQuiet = false
    }
    val waiting = remember { FocusRequester() }

    fun answer(link: Boolean) {
        // Here too: an air mouse has no keys, and Android 16 doesn't pass on that of Back
        if (guard.isQuiet || answer == false || answer == link) return
        answer = link
        // Before the buttons go, or focus would fall back to the page
        if (link) waiting.requestFocus()
        onAnswer(link)
    }

    val covered = LocalTvFocusTracker.current
    val currentOnEnd by rememberUpdatedState(onEnd)
    if (isShown) DisposableEffect(covered) {
        covered.cover()
        onDispose {
            if (answer != false) currentOnEnd()
            covered.uncover()
        }
    }
    CompositionLocalProvider(
        // Its own, so that nothing that opens under it can come before it
        LocalTvFocusTracker provides remember { TvFocusTracker() },
        // It lets go of focus as soon as it covers nothing anymore
        LocalIsTopPage provides remember(covered) { { covered.isCovered } },
    ) {
        TvPanelFrame(visible = isShown, title = "Link this computer?", subtitle = null, onDismiss = { answer(link = false) }) {
            val bodyColor = MaterialTheme.colorScheme.onSurfaceVariant
            Column(
                Modifier
                    .fillMaxWidth()
                    .onPreviewKeyEvent { it.key in AnswerKeys && !guard.lets(it) }
                    .ignoreEarlyClicks(guard)
                    .focusRequester(waiting)
                    .focusProperties { canFocus = answer == true }
                    .focusable()
            ) {
                Text("A computer named", style = MaterialTheme.typography.bodyMedium, color = bodyColor)
                // The computer chooses it. On a line of its own, so that it can't pass for a part of the question or for the number.
                Text(
                    "“${question.name}”",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    // Some marks are drawn far above or below their line
                    modifier = Modifier.clipToBounds(),
                )
                Text("wants to play and type here. Does it show this number?", style = MaterialTheme.typography.bodyMedium, color = bodyColor)
                Text(
                    question.number,
                    style = MaterialTheme.typography.displayMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(vertical = 24.dp),
                )
                if (answer == true) {
                    Text("Now confirm on the computer.", style = MaterialTheme.typography.bodyMedium)
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        // First, because focus starts there
                        TvButton("Don't link", onClick = { answer(link = false) })
                        TvButton("Link", onClick = { answer(link = true) })
                    }
                }
            }
        }
    }
}

/** Those that begin while the [guard] is quiet, however long they take. */
private fun Modifier.ignoreEarlyClicks(guard: PressGuard) = pointerInput(guard) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        // Without its beginning, the rest is no click
        if (guard.isQuiet) down.consume()
    }
}

/** Stops all presses while it [isQuiet], and after that those that began before. */
private class PressGuard(var isQuiet: Boolean) {
    private val pressed = mutableSetOf<Key>()

    fun restart() {
        isQuiet = true
        pressed.clear()
    }

    fun lets(event: KeyEvent): Boolean {
        if (event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount == 0 && !isQuiet) pressed += event.key
        return event.key in pressed
    }
}
