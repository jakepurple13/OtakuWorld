package com.programmersbox.anime.shared.link

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldBuffer
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.programmersbox.sharedcomponents.notifier.BannerId
import com.programmersbox.sharedcomponents.notifier.InAppNotifier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes

private val SEND_EVERY = 100.milliseconds
private const val BANNER_KEY = "typeOnTv"

/** The user is busy with the TV, so the usual few seconds are too short. */
private val BANNER_TIME = 1.minutes

/** A text field of the TV, as this phone knows it. Its [text] can be a password, so it is never saved with a page. */
class TvTextField internal constructor(internal val connection: LinkStatus.Connected, internal val field: TypingField) {
    val tvName get() = connection.tv.name
    val label get() = field.label
    val isPassword get() = field.isPassword
    val isSingleLine get() = field.isSingleLine
    val isLink get() = field.isLink
    val text = TextFieldState(field.text)

    /** The text that the TV has too. Null if that isn't known, and then the TV gets the one from here. */
    private var settled by mutableStateOf<String?>(field.text)
    private var changes = 0

    /** Counted, because a second press while the first one still waits must not look like nothing new. */
    private var presses by mutableIntStateOf(0)
    private var sentPresses = 0

    /** Does what the button on the TV does. */
    fun done() {
        presses++
    }

    /** Emits when [nextMessage] may have something. */
    internal val edits = snapshotFlow { Triple(text.text.toString(), presses, settled == null) }

    /** What the TV has to know. Null if there is nothing new. */
    internal fun nextMessage(): TypeText? {
        val now = text.text.toString()
        val isDone = presses != sentPresses
        if (now == settled && !isDone) return null
        // The phone doesn't know a password that was typed on the TV, and must not replace it with nothing
        val new = now.takeUnless { isPassword && it == settled }
        settled = now
        sentPresses = presses
        return TypeText(field.id, new, isDone, ++changes)
    }

    /** Takes over what was typed on the TV, unless something was typed here since then. */
    internal fun update(new: String, seen: Int) {
        if (isPassword || seen < changes) return
        if (text.text.toString() == settled) {
            text.replaceText(new)
            settled = new
        } else {
            settled = null
        }
    }
}

/**
 * Offers to type into the text field that has the focus on the connected TV: first with a banner, then in [TypeOnTvSheet].
 *
 * @param scope on the main thread
 * @param isWatching whether a video is in front, which no banner may cover. Reads snapshot state.
 * @param onComputer then nothing opens by itself when the connection is back, because the user can be typing somewhere else by then.
 * There is a banner again, with all of its text: a window gives it less room than it needs
 */
class TypeOnTv(
    private val link: TvLink,
    private val notifier: InAppNotifier,
    private val scope: CoroutineScope,
    private val onComputer: Boolean = false,
    private val isWatching: () -> Boolean,
) {
    private val _sheet = MutableStateFlow<TvTextField?>(null)

    /** The field to type into. Null while the sheet is closed. */
    val sheet: StateFlow<TvTextField?> = _sheet.asStateFlow()

    private var connection: LinkStatus.Connected? = null
    private var field: TvTextField? = null
    private var sending: Job? = null
    private var banner: BannerId? = null

    /** The last field that there was a banner for, by its TV and its ID. */
    private var offered: Pair<String, Int>? = null

    /** The field whose sheet was open when the connection ended. */
    private var interrupted: Pair<String, Int>? = null

    init {
        // From right now, because what is said before that is lost, and the main thread can be busy
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            link.messages.collect {
                if (it !is Typing) return@collect
                // It can come before the status it belongs to
                followConnection()
                receive(it)
            }
        }
        scope.launch { link.status.collect { followConnection() } }
        scope.launch { combine(snapshotFlow(isWatching), link.inForeground) { _, _ -> }.collect { offer() } }
    }

    fun close() {
        _sheet.value = null
    }

    private fun followConnection() {
        val now = link.status.value as? LinkStatus.Connected
        if (now === connection) return
        connection = now
        val lost = field ?: return
        if (_sheet.value != null) {
            // The user leaves the app to copy a link, for example, and wants to go on here
            if (onComputer) offered = null else interrupted = lost.key
        }
        // Nobody has answered it yet
        if (isBannerOpen) offered = null
        show(null)
    }

    private fun receive(message: Typing) {
        val connection = connection ?: return
        val new = message.field
        val old = field
        if (new != null && new.id == old?.field?.id) {
            old.update(new.text, message.seen)
        } else {
            show(new?.let { TvTextField(connection, it) })
            interrupted = null
        }
    }

    private fun show(new: TvTextField?) {
        sending?.cancel()
        _sheet.value = null
        field = new
        sending = new?.let {
            scope.launch {
                it.edits.collect { _ ->
                    it.nextMessage()?.let { message -> link.send(message, it.connection) }
                    delay(SEND_EVERY)
                }
            }
        }
        offer()
    }

    private fun offer() {
        val field = field
        if (field == null || isWatching()) {
            // Nobody has answered it, so a computer asks again after the video. A phone doesn't
            if (onComputer && isBannerOpen) offered = null
            banner?.let(notifier::dismiss)
            banner = null
            return
        }
        if (!link.inForeground.value) return
        if (field.key == interrupted) {
            interrupted = null
            _sheet.value = field
        } else if (field.key != offered) {
            offered = field.key
            banner = notifier.info(
                title = "${field.tvName} is waiting for text",
                icon = Icons.Default.Tv,
                action = "Type",
                key = BANNER_KEY,
                durationMillis = BANNER_TIME.inWholeMilliseconds,
                fullText = onComputer,
            ) { if (this.field === field) _sheet.value = field }
        }
    }

    private val isBannerOpen get() = notifier.banners.value.any { it.id == banner }

    private val TvTextField.key get() = connection.tv.deviceId to field.id
}

/** The TV's text field, for as long as it is open there. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TypeOnTvSheet(typeOnTv: TypeOnTv) {
    val shown by typeOnTv.sheet.collectAsStateWithLifecycle()
    val field = shown ?: return
    key(field) {
        ModalBottomSheet(
            onDismissRequest = typeOnTv::close,
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        ) {
            val focus = remember { FocusRequester() }
            LaunchedEffect(focus) { focus.requestFocus() }
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .imePadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp, vertical = 8.dp),
            ) {
                Text("Type on ${field.tvName}", style = MaterialTheme.typography.titleLarge)
                TvInput(field, Modifier.fillMaxWidth().focusRequester(focus)) { Text(field.label) }
                Button(onClick = field::done, modifier = Modifier.align(Alignment.End)) { Text("Done") }
            }
        }
    }
}

@Composable
internal fun TvInput(field: TvTextField, modifier: Modifier, readOnly: Boolean = false, label: @Composable () -> Unit) {
    if (field.isPassword) {
        // Not the one with a TextFieldState: it hands the real text to the screen reader
        OutlinedTextField(
            value = field.text.text.toString(),
            onValueChange = { field.text.replaceText(cleanTyped(it, isSingleLine = true)) },
            readOnly = readOnly,
            label = label,
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = field.keyboardOptions,
            keyboardActions = KeyboardActions(onDone = { field.done() }),
            modifier = modifier,
        )
    } else {
        OutlinedTextField(
            state = field.text,
            readOnly = readOnly,
            label = { label() },
            inputTransformation = remember(field) { InputTransformation { keepWhatFits(field.isSingleLine) } },
            lineLimits = if (field.isSingleLine) TextFieldLineLimits.SingleLine else TextFieldLineLimits.MultiLine(maxHeightInLines = 8),
            keyboardOptions = field.keyboardOptions,
            onKeyboardAction = { default -> if (field.isSingleLine) field.done() else default() },
            modifier = modifier,
        )
    }
}

internal val TvTextField.keyboardOptions
    get() = KeyboardOptions(
        autoCorrectEnabled = if (isPassword || isLink) false else null,
        keyboardType = when {
            isPassword -> KeyboardType.Password
            isLink -> KeyboardType.Uri
            else -> KeyboardType.Unspecified
        },
        // With more lines this key starts a new one
        imeAction = if (isSingleLine) ImeAction.Done else ImeAction.Default,
    )

/** The TV does the same to what it gets. */
private fun TextFieldBuffer.keepWhatFits(isSingleLine: Boolean) =
    if (length > MAX_TYPED) revertAllChanges() else replaceText(cleanTyped(asCharSequence(), isSingleLine))

/** Changes only what differs, so that the cursor keeps its place in the rest. */
fun TextFieldState.replaceText(new: String) = edit { replaceText(new) }

private fun TextFieldBuffer.replaceText(new: String) {
    val old = asCharSequence()
    if (old.contentEquals(new)) return
    val start = old.commonPrefixWith(new).length
    val end = old.commonSuffixWith(new).length.coerceAtMost(minOf(old.length, new.length) - start)
    replace(start, old.length - end, new.substring(start, new.length - end))
}
