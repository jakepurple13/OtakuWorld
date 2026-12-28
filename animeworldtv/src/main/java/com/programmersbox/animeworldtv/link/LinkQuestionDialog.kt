package com.programmersbox.animeworldtv.link

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.programmersbox.animeworldtv.setup.TvFront
import com.programmersbox.animeworldtv.ui.OkKeys
import com.programmersbox.animeworldtv.ui.TvButton
import com.programmersbox.animeworldtv.ui.TvPanelFrame
import com.programmersbox.animeworldtv.ui.rememberWhile
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlin.time.Duration.Companion.seconds

/** Whatever the user presses then was meant for what the question covers. */
private val QUIET = 1.seconds

/** The keys that answer, or lead to another answer. */
private val AnswerKeys = OkKeys + setOf(Key.DirectionUp, Key.DirectionDown, Key.DirectionLeft, Key.DirectionRight, Key.Tab, Key.Back)

/**
 * Shows the question that waits, over every page. Never over a video or an open text field: when one comes, that is a no,
 * unless the user has answered before.
 */
@Composable
internal fun LinkQuestionHost(questions: StateFlow<LinkQuestion?>, front: TvFront) {
    val question by questions.collectAsState()
    val isBusy = front.isBusy
    LaunchedEffect(question, isBusy) { if (isBusy) question?.answer(link = false) }
    // The last one still has to slide away
    val shown = rememberWhile(question != null, question) ?: return
    // Nothing of the one before may stay: neither its focus nor its answer
    key(shown) { LinkQuestionDialog(shown, shown::answer, visible = question != null && !isBusy) }
}

/** Asks whether the computer may be linked. After a yes it stays until the [question] is gone, because the computer has to confirm too. */
@Composable
fun LinkQuestionDialog(question: LinkQuestion, onAnswer: (Boolean) -> Unit, visible: Boolean = true) {
    // One that is still here after it was answered waits for the computer
    var answer by remember { mutableStateOf(if (question.decision.isCompleted) true else null) }
    // From the second frame on, so that it slides in
    var isOpen by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { isOpen = true }
    val isShown = isOpen && visible && answer != false

    val guard = remember(isShown) { PressGuard() }
    LaunchedEffect(guard) {
        delay(QUIET)
        guard.isQuiet = false
    }
    val waiting = remember { FocusRequester() }

    fun answer(link: Boolean) {
        // Here too: an air mouse has no keys, and Android 16 doesn't pass on that of Back
        if (guard.isQuiet || answer != null) return
        answer = link
        // Before the buttons go, or focus would fall back to the page
        if (link) waiting.requestFocus()
        onAnswer(link)
    }

    TvPanelFrame(visible = isShown, title = "Link this computer?", subtitle = null, onDismiss = { answer(link = false) }) {
        val bodyColor = MaterialTheme.colorScheme.onSurfaceVariant
        Column(
            Modifier
                .fillMaxWidth()
                .onPreviewKeyEvent { it.key in AnswerKeys && !guard.lets(it) }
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

/** Stops all presses at first, and after that those that began before. */
private class PressGuard {
    var isQuiet = true
    private val pressed = mutableSetOf<Key>()

    fun lets(event: KeyEvent): Boolean {
        if (event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount == 0 && !isQuiet) pressed += event.key
        return event.key in pressed
    }
}
