package com.programmersbox.animeworldtv.link

import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import com.programmersbox.anime.shared.link.MAX_TYPED
import com.programmersbox.anime.shared.link.TypeText
import com.programmersbox.anime.shared.link.Typing
import com.programmersbox.anime.shared.link.TypingField
import com.programmersbox.anime.shared.link.cleanTyped
import com.programmersbox.animeworldtv.ui.LocalIsTopPage
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.launch
import kotlin.random.Random
import kotlin.time.Duration.Companion.milliseconds

private val TellEvery = 100.milliseconds

/** Null where no phone can type. */
val LocalLinkTyping = staticCompositionLocalOf<LinkTyping?> { null }

/**
 * Offers the text field with the focus to every linked phone, and types what they send. Begins to listen at once. For the
 * main thread only.
 */
class LinkTyping(private val server: LinkServer) {
    /** A field for as long as it has the focus. The next time it gets another [id], so that late text finds nothing. */
    internal class Input(var id: Int, val onText: (String) -> Unit, val onDone: () -> Unit)

    private class Phone {
        /** What it shows, as far as the TV knows. */
        var told: TypingField? = null
        var last: TypeText? = null
    }

    private val quietly = CoroutineExceptionHandler { _, e -> Log.e("LinkTyping", "Failed: ${e::class.simpleName}") }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + quietly)
    private val phones = mutableMapOf<String, Phone>()
    private var input: Input? = null

    // Not the same ones after a new start of the app
    private var lastId = Random.nextInt()

    private val _field = MutableStateFlow<TypingField?>(null)

    /** Without the text if that is a password. */
    val field: StateFlow<TypingField?> = _field.asStateFlow()

    /** The phones that hear about [field]. */
    val phoneIds: StateFlow<Set<String>> get() = server.connected

    init {
        scope.launch {
            server.messages.collect { from -> (from.message as? TypeText)?.let { receive(from.phoneId, it) } }
        }
        scope.launch {
            server.joined.collect { id ->
                phones[id] = Phone()
                // Also that there is none: the phone may still show the one from before
                tell(id, always = true)
            }
        }
        scope.launch {
            combine(_field, server.connected) { _, _ -> }.conflate().collect {
                val connected = server.connected.value
                phones.keys.retainAll(connected)
                connected.forEach { tell(it) }
                delay(TellEvery)
            }
        }
    }

    internal fun newInput(onText: (String) -> Unit, onDone: () -> Unit) = Input(++lastId, onText, onDone)

    /** The ID of the [field] is that of the [input]. */
    internal fun show(input: Input, field: TypingField) {
        this.input = input
        if (field.text.length <= MAX_TYPED) {
            _field.value = field.copy(id = input.id).withText(field.text)
        } else if (_field.value != null) {
            // The phone would cut the end off. Once it fits again, it is a new field.
            input.id = ++lastId
            _field.value = null
        }
    }

    internal fun close(input: Input) {
        // Another one may have the focus by now
        if (this.input !== input) return
        this.input = null
        _field.value = null
    }

    /** Does nothing if the field it is for has closed. */
    fun type(message: TypeText) {
        val input = input ?: return
        val field = _field.value?.takeIf { it.id == message.fieldId } ?: return
        message.text?.let {
            val text = cleanTyped(it, field.isSingleLine)
            // At once, and not with the next frame, or the phone could get the old text back
            _field.value = field.withText(text)
            input.onText(text)
        }
        if (message.done) input.onDone()
    }

    private fun receive(phoneId: String, message: TypeText) {
        val phone = phones.getOrPut(phoneId, ::Phone)
        phone.last = message
        val field = _field.value?.takeIf { it.id == message.fieldId }
        val text = message.text
        if (field != null && text != null) phone.told = field.withText(cleanTyped(text, field.isSingleLine))
        type(message)
    }

    private suspend fun tell(phoneId: String, always: Boolean = false) {
        val phone = phones.getOrPut(phoneId, ::Phone)
        val field = _field.value
        if (phone.told == field && !always) return
        phone.told = field
        server.send(Typing(field, seen = phone.last?.takeIf { it.fieldId == field?.id }?.change ?: 0), phoneId)
    }

    private fun TypingField.withText(text: String) = copy(text = if (isPassword) "" else text)
}

/**
 * While this, or something in it, has the focus, a linked phone can fill it.
 *
 * @param text what is in it now. For a password it never leaves the TV.
 * @param onText gets the new text, without line breaks if it [isSingleLine]
 * @param onDone does what the button next to it does
 */
@Composable
fun Modifier.typedFromPhone(
    label: String,
    text: String,
    isPassword: Boolean = false,
    isSingleLine: Boolean = true,
    isLink: Boolean = false,
    onText: (String) -> Unit,
    onDone: () -> Unit,
): Modifier {
    val typing = LocalLinkTyping.current ?: return this
    val currentOnText by rememberUpdatedState(onText)
    val currentOnDone by rememberUpdatedState(onDone)
    var hasFocus by remember { mutableStateOf(false) }
    // A page that fades out keeps the focus for a moment
    val isOpen = hasFocus && LocalIsTopPage.current()
    val input = remember(typing, isOpen) {
        if (isOpen) typing.newInput(onText = { currentOnText(it) }, onDone = { currentOnDone() }) else null
    }
    if (input != null) {
        SideEffect { typing.show(input, TypingField(input.id, label, text, isPassword, isSingleLine, isLink)) }
        DisposableEffect(input) { onDispose { typing.close(input) } }
    }
    return onFocusChanged { hasFocus = it.hasFocus }
}
