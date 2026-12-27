package com.programmersbox.animeworldtv.search

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.delete
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SpaceBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.utf16CodePoint
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.programmersbox.anime.shared.link.replaceText
import com.programmersbox.animeworldtv.link.typedFromPhone
import com.programmersbox.animeworldtv.ui.OkKeys
import com.programmersbox.animeworldtv.ui.TvFocusMemory
import com.programmersbox.animeworldtv.ui.TvKey
import com.programmersbox.animeworldtv.ui.WatchedBar
import com.programmersbox.animeworldtv.ui.focusMemory

private const val COLUMNS = 6
private val KeyboardWidth = 270.dp
private val KeyGap = 7.dp

private val Characters = (('a'..'z') + ('0'..'9')).map { it.toString() }

private const val SPACE = "key:space"
private const val DELETE = "key:delete"
private const val VOICE = "key:voice"

private fun characterKey(character: String) = "key:$character"

/** The focus keys of [SearchKeyboard], in order. */
internal fun keyboardKeys(hasVoice: Boolean): List<String> =
    Characters.map(::characterKey) + listOfNotNull(SPACE, DELETE, VOICE.takeIf { hasVoice })

/** How many of the sources answered. [total] is 0 until the sources are known. */
data class SearchProgress(val answered: Int, val failed: Int, val total: Int, val searching: Boolean)

/**
 * What is typed, the keys, and how far the search is.
 *
 * @param onVoice null when nothing on this TV can listen
 */
@Composable
internal fun SearchKeyboard(
    text: TextFieldState,
    memory: TvFocusMemory,
    progress: SearchProgress?,
    onVoice: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    Column(modifier.width(KeyboardWidth)) {
        TypedText(text)
        Spacer(Modifier.height(12.dp))
        Column(verticalArrangement = Arrangement.spacedBy(KeyGap)) {
            Characters.chunked(COLUMNS).forEach { row ->
                Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                    row.forEach { character ->
                        TvKey(
                            text = character,
                            onClick = { text.type(character) },
                            modifier = Modifier.size(38.dp).focusMemory(memory, characterKey(character)),
                        )
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(KeyGap), modifier = Modifier.padding(top = 2.dp)) {
                TvKey(
                    icon = Icons.Default.SpaceBar,
                    onClick = { text.type(" ") },
                    modifier = Modifier.weight(1f).semantics { contentDescription = "Space" }.focusMemory(memory, SPACE),
                )
                TvKey(
                    icon = Icons.AutoMirrored.Filled.Backspace,
                    onClick = text::deleteLast,
                    modifier = Modifier
                        .weight(1f)
                        .semantics { contentDescription = "Delete" }
                        .focusMemory(memory, DELETE)
                        .whileOkIsDown(text::deleteLast),
                )
                if (onVoice != null) {
                    TvKey(
                        icon = Icons.Default.Mic,
                        onClick = onVoice,
                        modifier = Modifier.weight(1f).semantics { contentDescription = "Search by voice" }.focusMemory(memory, VOICE),
                    )
                }
            }
        }
        if (progress != null) Progress(progress, Modifier.padding(top = 14.dp))
    }
}

/** Lets a phone type while the focus is in [keyboard]. On its own, so that a letter doesn't recompose that. */
@Composable
internal fun TypedFromPhone(text: TextFieldState, onDone: () -> Unit, keyboard: @Composable () -> Unit) = Box(
    Modifier.typedFromPhone(label = "Search", text = text.text.toString(), onText = text::replaceText, onDone = onDone)
) { keyboard() }

/** On its own, so that a letter recomposes nothing else. */
@Composable
private fun TypedText(text: TextFieldState) {
    val typed = text.text.toString()
    val dim = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .height(46.dp)
            .background(Color.White.copy(alpha = .12f), CircleShape)
            .padding(horizontal = 18.dp),
    ) {
        Icon(Icons.Default.Search, contentDescription = null, tint = dim, modifier = Modifier.size(20.dp))
        Text(
            typed.ifEmpty { "Title" },
            style = MaterialTheme.typography.bodyLarge,
            color = if (typed.isEmpty()) dim else MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            // The end is what is being typed
            overflow = TextOverflow.StartEllipsis,
        )
    }
}

@Composable
private fun Progress(progress: SearchProgress, modifier: Modifier) {
    val (answered, failed, total) = progress
    val finished = if (total == 0) 0f else (answered + failed).toFloat() / total
    Column(modifier, verticalArrangement = Arrangement.spacedBy(5.dp)) {
        val sources = if (total == 1) "source" else "sources"
        Text(
            when {
                progress.searching && answered + failed == 0 -> "Searching…"
                failed == 0 -> "$answered of $total $sources answered"
                else -> "$answered of $total $sources answered, $failed failed"
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        WatchedBar(finished, Modifier.semantics { progressBarRangeInfo = ProgressBarRangeInfo(finished, 0f..1f) })
    }
}

/** Runs [action] when OK goes down, and again for as long as the remote repeats it. */
private fun Modifier.whileOkIsDown(action: () -> Unit) = onPreviewKeyEvent {
    if (it.key !in OkKeys) return@onPreviewKeyEvent false
    if (it.type == KeyEventType.KeyDown) action()
    true
}

/**
 * Types into [text] with a real keyboard, whatever has focus in here. Space counts as OK on a TV, so a focused button
 * must not get it. Enter still presses that button.
 *
 * @param isTopPage while false, another page covers this one and the keys do nothing
 */
internal fun Modifier.typeInto(text: TextFieldState, isTopPage: () -> Boolean) = onPreviewKeyEvent {
    val edit: () -> Unit = when {
        it.key == Key.Spacebar -> ({ text.type(" ") })
        it.key == Key.Backspace -> text::deleteLast
        it.isCtrlPressed || it.isAltPressed || it.isMetaPressed -> return@onPreviewKeyEvent false
        // Zero for the keys of a remote, and negative for an accent that waits for its letter
        it.utf16CodePoint <= 0 || Character.isISOControl(it.utf16CodePoint) -> return@onPreviewKeyEvent false
        else -> ({ text.type(String(Character.toChars(it.utf16CodePoint))) })
    }
    if (it.type == KeyEventType.KeyDown && isTopPage()) edit()
    true
}

private fun TextFieldState.type(typed: String) = edit { append(typed) }

private fun TextFieldState.deleteLast() {
    if (text.isEmpty()) return
    val start = Character.offsetByCodePoints(text, text.length, -1)
    edit { delete(start, length) }
}

/**
 * Starts the TV's speech recognizer, which is another app. Null when there is none.
 *
 * @param onText gets what it understood
 * @param onFailure runs when it doesn't start
 */
@Composable
internal fun rememberVoiceSearch(onText: (String) -> Unit, onFailure: () -> Unit): (() -> Unit)? {
    val context = LocalContext.current
    val intent = remember {
        Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        // The most likely text comes first
        val heard = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (result.resultCode == Activity.RESULT_OK && !heard.isNullOrBlank()) onText(heard)
    }
    val canListen = remember(context) { intent.resolveActivity(context.packageManager) != null }
    if (!canListen) return null
    return {
        try {
            launcher.launch(intent)
        } catch (_: ActivityNotFoundException) {
            // Uninstalled since then
            onFailure()
        } catch (_: SecurityException) {
            // It may not be open to other apps
            onFailure()
        }
    }
}
